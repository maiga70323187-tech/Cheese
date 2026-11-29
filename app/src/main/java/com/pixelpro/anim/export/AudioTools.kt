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

    /** Son décodé en PCM 16 bits entrelacé. */
    class Pcm(val data: ShortArray, val rate: Int, val ch: Int) {
        val frames: Int get() = data.size / max(1, ch)
    }

    /** Une piste à mixer : son, décalage (µs, positif = commence plus tard), volume. */
    class TrackIn(val pcm: Pcm, val offsetUs: Long, val volume: Float)

    fun decodePcm(file: File): Pcm {
        val chunks = ArrayList<ShortArray>()
        var rate = 44100; var ch = 2
        decode(file) { s, sr, c, _ -> rate = sr; ch = c; chunks.add(s) }
        val out = ShortArray(chunks.sumOf { it.size })
        var o = 0
        for (c in chunks) { System.arraycopy(c, 0, out, o, c.size); o += c.size }
        return Pcm(out, rate, ch)
    }

    /**
     * Mixe plusieurs pistes en stéréo à `rate` Hz sur `durationUs` : rééchantillonnage linéaire,
     * décalage et volume par piste, écrêtage doux. Fonction pure (testable sans codec).
     */
    fun mix(tracks: List<TrackIn>, durationUs: Long, rate: Int = 44100): ShortArray {
        val n = (durationUs * rate / 1_000_000L).toInt().coerceAtLeast(0)
        val acc = FloatArray(n * 2)
        for (t in tracks) {
            val src = t.pcm
            if (src.frames < 2) continue
            val ratio = src.rate.toDouble() / rate
            val off = t.offsetUs * rate / 1_000_000L
            for (f in 0 until n) {
                val pos = (f - off) * ratio
                if (pos < 0 || pos >= src.frames - 1) continue
                val i = pos.toInt()
                val fr = (pos - i).toFloat()
                for (c in 0 until 2) {
                    val sc = min(c, src.ch - 1)
                    val a = src.data[i * src.ch + sc].toFloat()
                    val b = src.data[(i + 1) * src.ch + sc].toFloat()
                    acc[f * 2 + c] += (a + (b - a) * fr) * t.volume
                }
            }
        }
        return ShortArray(acc.size) { acc[it].roundToIntClamp() }
    }

    private fun Float.roundToIntClamp(): Short = kotlin.math.round(this).coerceIn(-32768f, 32767f).toInt().toShort()

    /** Exporte le mixage de toutes les pistes en WAV. */
    fun exportMixWav(tracks: List<TrackIn>, durationUs: Long, out: File) {
        val pcm = mix(tracks, durationUs)
        val bb = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in pcm) bb.putShort(v)
        writeWav(out, bb.array(), 44100, 2)
    }

    /** Ancienne signature (une piste) conservée pour compatibilité. */
    fun muxWithVideo(video: File, audio: File, out: File, offsetUs: Long, durationUs: Long, volume: Float) =
        muxTracks(video, listOf(TrackIn(decodePcm(audio), offsetUs, volume)), out, durationUs)

    /** Mixe les pistes, encode en AAC et les ajoute à la vidéo muette. */
    fun muxTracks(video: File, tracks: List<TrackIn>, out: File, durationUs: Long) {
        val rate = 44100
        val pcm = mix(tracks, durationUs, rate)
        val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32_768)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
        val samples = ArrayList<Sample>()
        var encFormat: MediaFormat? = null
        val info = MediaCodec.BufferInfo()
        fun drain(eos: Boolean) {
            var tries = 0
            while (true) {
                val o = enc.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_TRY_AGAIN_LATER -> { if (!eos || ++tries > 300) return }
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> encFormat = enc.outputFormat
                    o >= 0 -> {
                        val b = enc.getOutputBuffer(o)
                        if (b != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            b.position(info.offset); b.limit(info.offset + info.size)
                            val arr = ByteArray(info.size); b.get(arr)
                            samples.add(Sample(arr, info.presentationTimeUs, info.flags))
                        }
                        enc.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }
        try {
            var pos = 0
            while (pos < pcm.size) {
                val i = enc.dequeueInputBuffer(10_000)
                if (i < 0) { drain(false); continue }
                val buf = enc.getInputBuffer(i)!!
                buf.clear()
                val n = min(pcm.size - pos, buf.capacity() / 2) and 1.inv()
                buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm, pos, n)
                enc.queueInputBuffer(i, 0, n * 2, (pos / 2).toLong() * 1_000_000L / rate, 0)
                pos += n
                drain(false)
            }
            val i = enc.dequeueInputBuffer(50_000)
            if (i >= 0) enc.queueInputBuffer(i, 0, 0, (pcm.size / 2).toLong() * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
        } finally {
            runCatching { enc.stop() }
            enc.release()
        }
        val af = encFormat ?: throw IOException("Encodage audio impossible sur cet appareil")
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
            for (sm in samples) {
                bi.set(0, sm.data.size, sm.ptsUs, sm.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                muxer.writeSampleData(aTrack, ByteBuffer.wrap(sm.data), bi)
            }
            muxer.stop()
        } finally {
            muxer.release()
            vex.release()
        }
    }
}
