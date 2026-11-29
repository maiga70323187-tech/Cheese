package com.pixelpro.anim.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Analyse (forme d'onde) et mixage audio dans le MP4 exporté, avec les codecs natifs Android. */
object AudioTools {

    class Analysis(val peaks: FloatArray, val durationMs: Long)

    /** Décode le fichier en PCM 16 bits et rappelle `onPcm(samples entrelacés, fréquence, canaux, pts µs)`. */
    private fun decode(file: File, onPcm: (ShortArray, Int, Int, Long) -> Unit) {
        val ex = MediaExtractor()
        ex.setDataSource(file.absolutePath)
        val track = (0 until ex.trackCount).firstOrNull {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: run { ex.release(); throw IOException("Aucune piste audio dans ce fichier") }
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        val dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        dec.configure(fmt, null, null, 0)
        dec.start()
        var sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val info = MediaCodec.BufferInfo()
        var inEos = false
        var outEos = false
        var guard = 0
        try {
            while (!outEos && guard++ < 2_000_000) {
                if (!inEos) {
                    val i = dec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = dec.getInputBuffer(i)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inEos = true
                        } else {
                            dec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) {
                    val ob = dec.getOutputBuffer(o)
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val arr = ShortArray(sb.remaining())
                        sb.get(arr)
                        onPcm(arr, sr, ch, info.presentationTimeUs)
                    }
                    dec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outEos = true
                } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = dec.outputFormat
                    sr = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
        } finally {
            runCatching { dec.stop() }
            dec.release()
            ex.release()
        }
    }

    /** Niveaux crête toutes les 10 ms (pour la forme d'onde et le lip-sync automatique). */
    fun analyze(file: File): Analysis {
        val peaks = ArrayList<Float>()
        var cur = 0f
        var count = 0
        var total = 0L
        var rate = 44100
        decode(file) { s, sr, ch, _ ->
            rate = sr
            val win = max(1, sr / 100)
            var i = 0
            while (i + ch - 1 < s.size) {
                var m = 0
                for (c in 0 until ch) m += abs(s[i + c].toInt())
                cur = max(cur, m / ch / 32768f)
                count++
                total++
                if (count >= win) { peaks.add(cur); cur = 0f; count = 0 }
                i += ch
            }
        }
        if (count > 0) peaks.add(cur)
        return Analysis(peaks.toFloatArray(), total * 1000 / max(1, rate))
    }

    /** Exporte la piste son (volume appliqué) en WAV PCM 16 bits. */
    fun exportWav(audio: File, out: File, volume: Float) {
        val pcm = java.io.ByteArrayOutputStream()
        var rate = 44100
        var chans = 2
        decode(audio) { s, sr, ch, _ ->
            rate = sr; chans = ch
            val bb = ByteBuffer.allocate(s.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (v in s) bb.putShort((v * volume).toInt().coerceIn(-32768, 32767).toShort())
            pcm.write(bb.array())
        }
        writeWav(out, pcm.toByteArray(), rate, chans)
    }

    fun writeWav(out: File, data: ByteArray, rate: Int, chans: Int) {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt(36 + data.size); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(chans.toShort())
        h.putInt(rate); h.putInt(rate * chans * 2); h.putShort((chans * 2).toShort()); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(data.size)
        out.outputStream().use { it.write(h.array()); it.write(data) }
    }

    private class Sample(val data: ByteArray, val ptsUs: Long, val flags: Int)

    /**
     * Ajoute la piste son à une vidéo muette : décodage → volume, décalage et coupe → AAC → multiplexage.
     * @param offsetUs décalage du son (positif = le son commence plus tard).
     */
    fun muxWithVideo(video: File, audio: File, out: File, offsetUs: Long, durationUs: Long, volume: Float) {
        // 1. Encodage AAC en mémoire
        var enc: MediaCodec? = null
        var encFormat: MediaFormat? = null
        val samples = ArrayList<Sample>()
        val info = MediaCodec.BufferInfo()
        var writtenFrames = 0L
        var encRate = 44100
        var encCh = 2

        fun drain(eos: Boolean) {
            val e = enc ?: return
            var tries = 0
            while (true) {
                val o = e.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_TRY_AGAIN_LATER -> { if (!eos || ++tries > 200) return }
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> encFormat = e.outputFormat
                    o >= 0 -> {
                        val b = e.getOutputBuffer(o)
                        if (b != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            b.position(info.offset); b.limit(info.offset + info.size)
                            val arr = ByteArray(info.size); b.get(arr)
                            samples.add(Sample(arr, info.presentationTimeUs, info.flags))
                        }
                        e.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        fun feed(pcm: ShortArray, eos: Boolean) {
            val e = enc ?: return
            var pos = 0
            do {
                val i = e.dequeueInputBuffer(10_000)
                if (i < 0) { drain(false); continue }
                val buf: ByteBuffer = e.getInputBuffer(i)!!
                buf.clear()
                val n = min((pcm.size - pos), buf.capacity() / 2)
                buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm, pos, n)
                val pts = max(0L, offsetUs) + writtenFrames * 1_000_000L / encRate
                writtenFrames += n / encCh
                pos += n
                val last = eos && pos >= pcm.size
                e.queueInputBuffer(i, 0, n * 2, pts, if (last) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                drain(false)
            } while (pos < pcm.size)
        }

        val maxFrames = { sr: Int -> (durationUs - max(0L, offsetUs)).coerceAtLeast(0L) * sr / 1_000_000L }
        try {
            decode(audio) { s, sr, ch, ptsUs ->
                if (enc == null) {
                    encRate = sr
                    encCh = min(2, ch)
                    val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, encCh).apply {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                        setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32_768)
                    }
                    enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also {
                        it.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        it.start()
                    }
                }
                // Coupe du début si décalage négatif, et fin à la durée de la vidéo
                val startSkipFrames = if (offsetUs < 0) (-offsetUs) * sr / 1_000_000L else 0L
                val firstFrame = ptsUs * sr / 1_000_000L
                val frames = s.size / ch
                val outList = ArrayList<Short>()
                for (k in 0 until frames) {
                    val absFrame = firstFrame + k
                    if (absFrame < startSkipFrames) continue
                    if (writtenFrames + outList.size / encCh >= maxFrames(sr)) break
                    for (c in 0 until encCh) {
                        val v = (s[k * ch + c] * volume).toInt().coerceIn(-32768, 32767)
                        outList.add(v.toShort())
                    }
                }
                if (outList.isNotEmpty()) feed(outList.toShortArray(), false)
            }
            enc?.let {
                val i = it.dequeueInputBuffer(50_000)
                if (i >= 0) it.queueInputBuffer(i, 0, 0, max(0L, offsetUs) + writtenFrames * 1_000_000L / encRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                drain(true)
            }
        } finally {
            enc?.let { runCatching { it.stop() }; it.release() }
        }
        val af = encFormat ?: throw IOException("Encodage audio impossible sur cet appareil")

        // 2. Multiplexage vidéo + audio
        val vex = MediaExtractor()
        vex.setDataSource(video.absolutePath)
        val vt = (0 until vex.trackCount).first { vex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
        vex.selectTrack(vt)
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val vTrack = muxer.addTrack(vex.getTrackFormat(vt))
            val aTrack = muxer.addTrack(af)
            muxer.start()
            val buf = ByteBuffer.allocate(4 * 1024 * 1024)
            val bi = MediaCodec.BufferInfo()
            while (true) {
                val n = vex.readSampleData(buf, 0)
                if (n < 0) break
                bi.set(0, n, vex.sampleTime, if (vex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(vTrack, buf, bi)
                vex.advance()
            }
            for (s in samples) {
                val bb = ByteBuffer.wrap(s.data)
                bi.set(0, s.data.size, s.ptsUs, s.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                muxer.writeSampleData(aTrack, bb, bi)
            }
            muxer.stop()
        } finally {
            muxer.release()
            vex.release()
        }
    }
}
