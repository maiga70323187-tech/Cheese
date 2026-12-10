package com.pixelpro.anim.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.model.Project
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** Rendu d'une image du projet dans un bitmap aux dimensions demandées. */
object FrameRenderer {
    fun render(p: Project, frame: Int, w: Int, h: Int, transparent: Boolean, r: Renderer = Renderer(), reuse: Bitmap? = null): Bitmap {
        val bmp = reuse ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0)
        val c = Canvas(bmp)
        c.scale(w / p.width.toFloat(), h / p.height.toFloat())
        c.clipRect(0f, 0f, p.width.toFloat(), p.height.toFloat())
        r.renderFrame(c, p, frame, Renderer.Options(drawBackground = !transparent))
        // Étalonnage du film (courbe des tons, saturation, température)
        p.grade.apply(bmp)
        return bmp
    }
}

/** Encodage H.264 / MP4 natif (MediaCodec + MediaMuxer), sans bibliothèque externe. */
object VideoExporter {

    fun export(p: Project, out: File, w: Int, h: Int, progress: (Int, Int) -> Unit) {
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val format = MediaFormat.createVideoFormat(mime, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * 5).coerceIn(1_500_000, 16_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, p.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(mime)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (e: Exception) {
            codec.release()
            throw e
        }
        codec.start()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var started = false
        val info = MediaCodec.BufferInfo()
        val renderer = Renderer()
        var bmp: Bitmap? = null
        val px = IntArray(w * h)
        val frameUs = 1_000_000L / p.fps

        fun drain(eos: Boolean) {
            var tries = 0
            while (true) {
                val idx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!eos) return
                        if (++tries > 300) return
                    }
                    idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        started = true
                    }
                    idx >= 0 -> {
                        val buf = codec.getOutputBuffer(idx)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (buf != null && info.size > 0 && started) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            muxer.writeSampleData(track, buf, info)
                        }
                        codec.releaseOutputBuffer(idx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        fun nextInput(): Int {
            while (true) {
                val i = codec.dequeueInputBuffer(10_000)
                if (i >= 0) return i
                drain(false)
            }
        }

        try {
            for (f in 0 until p.frameCount) {
                bmp = FrameRenderer.render(p, f, w, h, transparent = false, r = renderer, reuse = bmp)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                val idx = nextInput()
                val capacity = runCatching { codec.getInputBuffer(idx)?.capacity() }.getOrNull() ?: (w * h * 3 / 2)
                val img = codec.getInputImage(idx)
                    ?: throw IOException("Cet appareil ne fournit pas d'image d'entrée à l'encodeur vidéo")
                writeYuv(img, px, w, h)
                codec.queueInputBuffer(idx, 0, capacity, f * frameUs, 0)
                drain(false)
                progress(f + 1, p.frameCount)
            }
            val idx = nextInput()
            codec.queueInputBuffer(idx, 0, 0, p.frameCount * frameUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
        } finally {
            runCatching { codec.stop() }
            codec.release()
            if (started) runCatching { muxer.stop() }
            muxer.release()
            bmp?.recycle()
        }
        if (!started) throw IOException("L'encodeur n'a produit aucune image")
    }

    private fun writeYuv(img: Image, px: IntArray, w: Int, h: Int) {
        val planes = img.planes
        val yb = planes[0].buffer
        val ub = planes[1].buffer
        val vb = planes[2].buffer
        val yr = planes[0].rowStride
        val ys = planes[0].pixelStride
        val ur = planes[1].rowStride
        val us = planes[1].pixelStride
        val vr = planes[2].rowStride
        val vs = planes[2].pixelStride
        for (j in 0 until h) {
            val ro = j * yr
            val po = j * w
            for (i in 0 until w) {
                val c = px[po + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                yb.put(ro + i * ys, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte())
            }
        }
        for (j in 0 until h / 2) {
            val po = 2 * j * w
            for (i in 0 until w / 2) {
                val c = px[po + 2 * i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                ub.put(j * ur + i * us, (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte())
                vb.put(j * vr + i * vs, (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte())
            }
        }
    }
}

/** Enregistrement dans la galerie (Films / Images) — Android 10+ via MediaStore, sans permission. */
object MediaSaver {
    const val FOLDER = "PixelProAnim"

    class Saved(val uri: Uri?, val location: String)

    fun saveVideo(ctx: Context, src: File, displayName: String): Saved {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val cr = ctx.contentResolver
            val uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Impossible de créer la vidéo dans la galerie")
            cr.openOutputStream(uri)?.use { o -> src.inputStream().use { it.copyTo(o) } }
                ?: throw IOException("Écriture impossible")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            cr.update(uri, values, null, null)
            return Saved(uri, "Films/$FOLDER/$displayName")
        }
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), FOLDER).apply { mkdirs() }
        val f = File(dir, displayName)
        src.copyTo(f, overwrite = true)
        MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), null, null)
        return Saved(null, f.absolutePath)
    }

    fun savePng(ctx: Context, bmp: Bitmap, subFolder: String, displayName: String, jpeg: Boolean = false): Saved {
        if (Build.VERSION.SDK_INT >= 29) {
            val rel = Environment.DIRECTORY_PICTURES + "/" + FOLDER + (if (subFolder.isNotEmpty()) "/$subFolder" else "")
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, if (jpeg) "image/jpeg" else "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val cr = ctx.contentResolver
            val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Impossible de créer l'image dans la galerie")
            cr.openOutputStream(uri)?.use { writePng(bmp, it, jpeg) } ?: throw IOException("Écriture impossible")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            cr.update(uri, values, null, null)
            return Saved(uri, "Images/$FOLDER" + (if (subFolder.isNotEmpty()) "/$subFolder" else ""))
        }
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES), FOLDER + "/" + subFolder).apply { mkdirs() }
        val f = File(dir, displayName)
        f.outputStream().use { writePng(bmp, it, jpeg) }
        MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), null, null)
        return Saved(null, dir.absolutePath)
    }

    /** Copie un fichier image déjà encodé (GIF…) dans Images/PixelProAnim. */
    fun saveToPictures(ctx: Context, src: File, displayName: String, mime: String): Saved {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val cr = ctx.contentResolver
            val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Impossible de créer l'image dans la galerie")
            cr.openOutputStream(uri)?.use { o -> src.inputStream().use { it.copyTo(o) } } ?: throw IOException("Écriture impossible")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            cr.update(uri, values, null, null)
            return Saved(uri, "Images/$FOLDER/$displayName")
        }
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES), FOLDER).apply { mkdirs() }
        val f = File(dir, displayName)
        src.copyTo(f, overwrite = true)
        MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), null, null)
        return Saved(null, f.absolutePath)
    }

    /** Copie un fichier dans Téléchargements/PixelProAnim (sauvegarde ou partage d'un projet .ppa). */
    fun saveDownload(ctx: Context, src: File, displayName: String, mime: String = "application/octet-stream"): Saved {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val cr = ctx.contentResolver
            val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Impossible de créer le fichier dans Téléchargements")
            cr.openOutputStream(uri)?.use { o -> src.inputStream().use { it.copyTo(o) } }
                ?: throw IOException("Écriture impossible")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            cr.update(uri, values, null, null)
            return Saved(uri, "Téléchargements/$FOLDER/$displayName")
        }
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), FOLDER).apply { mkdirs() }
        val f = File(dir, displayName)
        src.copyTo(f, overwrite = true)
        return Saved(null, f.absolutePath)
    }

    private fun writePng(bmp: Bitmap, o: OutputStream, jpeg: Boolean = false) {
        val ok = if (jpeg) bmp.compress(Bitmap.CompressFormat.JPEG, 92, o) else bmp.compress(Bitmap.CompressFormat.PNG, 100, o)
        if (!ok) throw IOException("Compression de l'image impossible")
    }
}
