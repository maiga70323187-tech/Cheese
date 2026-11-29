package com.pixelpro.anim.export

import java.io.OutputStream

/**
 * Encodeur GIF89a animé autonome (aucune bibliothèque) :
 * palette locale de 256 couleurs par image (quantification par popularité 15 bits),
 * transparence optionnelle, boucle infinie, compression LZW.
 */
class GifEncoder(private val out: OutputStream, private val w: Int, private val h: Int, private val delayCs: Int) {

    init {
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        short(w); short(h)
        out.write(0x00) // pas de palette globale
        out.write(0); out.write(0)
        // Boucle infinie (extension NETSCAPE2.0)
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))
    }

    private fun short(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }

    /** @param argb pixels w×h. */
    fun addFrame(argb: IntArray, transparent: Boolean) {
        val reserve = if (transparent) 1 else 0
        // 1. Histogramme 15 bits
        val hist = IntArray(32768)
        for (c in argb) if (!transparent || (c ushr 24) >= 128) hist[key(c)]++
        val bins = hist.indices.filter { hist[it] > 0 }.sortedByDescending { hist[it] }.take(256 - reserve)
        val pal = IntArray(256)
        bins.forEachIndexed { i, k ->
            val r = ((k shr 10) and 31) shl 3 or 4
            val g = ((k shr 5) and 31) shl 3 or 4
            val b = (k and 31) shl 3 or 4
            pal[i + reserve] = (r shl 16) or (g shl 8) or b
        }
        val used = bins.size + reserve
        // 2. Indexation (plus proche couleur, avec cache)
        val cache = IntArray(32768) { -1 }
        val idx = ByteArray(argb.size)
        for (i in argb.indices) {
            val c = argb[i]
            if (transparent && (c ushr 24) < 128) { idx[i] = 0; continue }
            val k = key(c)
            var p = cache[k]
            if (p < 0) { p = nearest(pal, reserve, used, c); cache[k] = p }
            idx[i] = p.toByte()
        }
        // 3. Contrôle graphique (délai, transparence)
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04))
        out.write(if (transparent) (2 shl 2) or 1 else (1 shl 2))
        short(delayCs)
        out.write(0)
        out.write(0)
        // 4. Descripteur d'image + palette locale (256 entrées)
        out.write(0x2C)
        short(0); short(0); short(w); short(h)
        out.write(0x80 or 7)
        for (c in pal) { out.write((c shr 16) and 0xFF); out.write((c shr 8) and 0xFF); out.write(c and 0xFF) }
        lzw(idx)
    }

    fun finish() {
        out.write(0x3B)
        out.flush()
    }

    private fun key(c: Int) = (((c shr 19) and 31) shl 10) or (((c shr 11) and 31) shl 5) or ((c shr 3) and 31)

    private fun nearest(pal: IntArray, from: Int, to: Int, c: Int): Int {
        val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
        var best = from
        var bd = Int.MAX_VALUE
        for (i in from until to) {
            val p = pal[i]
            val dr = r - ((p shr 16) and 0xFF); val dg = g - ((p shr 8) and 0xFF); val db = b - (p and 0xFF)
            val d = 2 * dr * dr + 4 * dg * dg + 3 * db * db
            if (d < bd) { bd = d; best = i }
        }
        return best
    }

    // ---- LZW (variante classique de l'encodeur GIF)

    private val block = ByteArray(256)
    private var blockLen = 0
    private var acc = 0
    private var accBits = 0

    private fun lzw(data: ByteArray) {
        val initBits = 9
        val clear = 256
        val eoi = 257
        out.write(8)
        var nBits = initBits
        var maxCode = (1 shl nBits) - 1
        var free = clear + 2
        var clearFlag = false
        val dict = HashMap<Int, Int>(8192)
        acc = 0; accBits = 0; blockLen = 0

        fun output(code: Int) {
            acc = acc or (code shl accBits)
            accBits += nBits
            while (accBits >= 8) { byteOut(acc and 0xFF); acc = acc ushr 8; accBits -= 8 }
            if (free > maxCode || clearFlag) {
                if (clearFlag) { nBits = initBits; maxCode = (1 shl nBits) - 1; clearFlag = false }
                else { nBits++; maxCode = if (nBits == 12) 4096 else (1 shl nBits) - 1 }
            }
        }

        output(clear)
        if (data.isEmpty()) { output(eoi); flushBits(); return }
        var prefix = data[0].toInt() and 0xFF
        for (i in 1 until data.size) {
            val k = data[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            val c = dict[key]
            if (c != null) { prefix = c; continue }
            output(prefix)
            prefix = k
            if (free < 4096) {
                dict[key] = free++
            } else {
                dict.clear()
                free = clear + 2
                clearFlag = true
                output(clear)
            }
        }
        output(prefix)
        output(eoi)
        flushBits()
    }

    private fun byteOut(b: Int) {
        block[blockLen++] = b.toByte()
        if (blockLen == 255) { out.write(255); out.write(block, 0, 255); blockLen = 0 }
    }

    private fun flushBits() {
        if (accBits > 0) { byteOut(acc and 0xFF); acc = 0; accBits = 0 }
        if (blockLen > 0) { out.write(blockLen); out.write(block, 0, blockLen); blockLen = 0 }
        out.write(0)
    }
}
