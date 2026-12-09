package com.monochrome.annas.data

import java.io.ByteArrayOutputStream
import java.io.File

/**
 * A MOBI / AZW / AZW3 book, unpacked: the book's markup as one string and its
 * image records (index 0 is image record 1, as `recindex` and `kindle:embed`
 * count them; null where a record isn't an image).
 */
internal class MobiBook(
    val title: String,
    val html: String,
    val kf8: Boolean,
    val images: List<ByteArray?>,
)

/**
 * Reader for unencrypted Mobipocket containers: classic MOBI, AZW and KF8
 * (AZW3). Handles no compression, PalmDOC LZ77 and HUFF/CDIC text.
 */
internal object Mobi {
    private const val MAX_BYTES = 200L * 1024 * 1024

    fun read(file: File): MobiBook {
        if (file.length() > MAX_BYTES) throw IllegalStateException("This book is too large to open in the reader.")
        val data = file.readBytes()
        if (data.size < 86) bad()
        val type = String(data, 60, 8, Charsets.ISO_8859_1)
        if (type != "BOOKMOBI" && type != "TEXtREAd") bad()
        val count = u16(data, 76)
        if (count < 2 || 78 + count * 8 > data.size) bad()
        val offsets = IntArray(count) { u32(data, 78 + it * 8).toInt() }
        fun record(i: Int): ByteArray {
            if (i !in 0 until count) bad()
            val start = offsets[i]
            val end = if (i + 1 < count) offsets[i + 1] else data.size
            if (start < 0 || end > data.size || start > end) bad()
            return data.copyOfRange(start, end)
        }

        val r0 = record(0)
        if (r0.size < 16) bad()
        val compression = u16(r0, 0)
        val textLength = u32(r0, 4).toInt()
        val textRecords = u16(r0, 8)
        if (u16(r0, 12) != 0) {
            throw IllegalStateException("This book is DRM-protected, so it can't be opened. Try another copy.")
        }
        val isMobi = r0.size >= 24 && String(r0, 16, 4, Charsets.ISO_8859_1) == "MOBI"
        val headerLen = if (isMobi) u32(r0, 20).toInt() else 0
        fun field(offset: Int): Long = if (isMobi && r0.size >= offset + 4) u32(r0, offset) else -1L
        val charset = if (field(0x1C) == 65001L) Charsets.UTF_8 else charset("windows-1252")
        val version = field(0x24)
        val firstImage = field(0x6C).toInt()
        val huffRecord = field(0x70).toInt()
        val huffCount = field(0x74).toInt()
        val extraFlags = if (isMobi && headerLen >= 0xE4 && r0.size >= 0xF4) u16(r0, 0xF2) else 0
        val exth = if (isMobi && (field(0x80) and 0x40L) != 0L) exth(r0, 16 + headerLen) else emptyMap()

        val huff = if (compression == 17480) {
            if (huffRecord <= 0 || huffCount <= 0) bad()
            HuffCdic(record(huffRecord), (1 until huffCount).map { record(huffRecord + it) })
        } else null

        val out = ByteArrayOutputStream(maxOf(textLength, 0).coerceAtMost(64 * 1024 * 1024))
        for (i in 1..textRecords) {
            if (i >= count) break
            val raw = record(i)
            val rec = raw.copyOf(raw.size - trailingSize(raw, extraFlags))
            when (compression) {
                1 -> out.write(rec)
                2 -> out.write(palmDoc(rec))
                17480 -> out.write(huff!!.unpack(rec))
                else -> throw IllegalStateException("This book uses a compression the reader doesn't support.")
            }
        }
        var bytes = out.toByteArray()
        if (textLength in 1 until bytes.size) bytes = bytes.copyOf(textLength)
        var html = String(bytes, charset)
        // KF8 keeps its stylesheets as extra flows after the last document.
        if (version == 8L) {
            val end = html.lastIndexOf("</html>", ignoreCase = true)
            if (end > 0) html = html.substring(0, end + 7)
        }

        val images = mutableListOf<ByteArray?>()
        if (firstImage in 1 until count) {
            for (i in firstImage until count) {
                val rec = record(i)
                images.add(if (imageType(rec) != null) rec else null)
            }
        }

        val fullName = run {
            val off = field(0x54).toInt()
            val len = field(0x58).toInt()
            if (off > 0 && len > 0 && off + len <= r0.size) String(r0, off, len, charset).trim() else ""
        }
        val title = exth[503]?.let { String(it, charset).trim() }?.takeIf { it.isNotBlank() }
            ?: fullName.takeIf { it.isNotBlank() }
            ?: String(data, 0, 32, Charsets.ISO_8859_1).trimEnd('\u0000').replace('_', ' ').trim()
        return MobiBook(title, html, version == 8L, images)
    }

    /** File extension for an image record, or null when the record isn't an image. */
    fun imageType(rec: ByteArray): String? = when {
        rec.size > 3 && rec[0] == 0xFF.toByte() && rec[1] == 0xD8.toByte() && rec[2] == 0xFF.toByte() -> "jpg"
        rec.size > 4 && rec[0] == 0x89.toByte() && rec[1] == 'P'.code.toByte() && rec[2] == 'N'.code.toByte() -> "png"
        rec.size > 4 && rec[0] == 'G'.code.toByte() && rec[1] == 'I'.code.toByte() && rec[2] == 'F'.code.toByte() -> "gif"
        rec.size > 2 && rec[0] == 'B'.code.toByte() && rec[1] == 'M'.code.toByte() -> "bmp"
        else -> null
    }

    private fun bad(): Nothing = throw IllegalStateException("This MOBI file looks damaged.")

    private fun u16(b: ByteArray, o: Int): Int =
        if (o + 2 > b.size || o < 0) 0 else ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private fun u32(b: ByteArray, o: Int): Long {
        if (o + 4 > b.size || o < 0) return 0
        var v = 0L
        for (k in 0 until 4) v = (v shl 8) or (b[o + k].toLong() and 0xFF)
        return v
    }

    /** Big-endian 64 bits from [o], reading past the end as zeros. */
    private fun u64(b: ByteArray, o: Int): Long {
        var v = 0L
        for (k in 0 until 8) {
            val i = o + k
            v = (v shl 8) or (if (i in b.indices) b[i].toLong() and 0xFF else 0L)
        }
        return v
    }

    private fun exth(r0: ByteArray, start: Int): Map<Int, ByteArray> {
        if (start + 12 > r0.size || String(r0, start, 4, Charsets.ISO_8859_1) != "EXTH") return emptyMap()
        val records = u32(r0, start + 8).toInt()
        val map = mutableMapOf<Int, ByteArray>()
        var p = start + 12
        repeat(records) {
            if (p + 8 > r0.size) return map
            val type = u32(r0, p).toInt()
            val len = u32(r0, p + 4).toInt()
            if (len < 8 || p + len > r0.size) return map
            map.putIfAbsent(type, r0.copyOfRange(p + 8, p + len))
            p += len
        }
        return map
    }

    /** Bytes of trailing entries (multibyte overlap, indexing data) to strip from a text record. */
    private fun trailingSize(rec: ByteArray, flags: Int): Int {
        var num = 0
        var f = flags ushr 1
        while (f != 0) {
            if (f and 1 != 0) num += backwardVarInt(rec, rec.size - num)
            f = f ushr 1
        }
        if (flags and 1 != 0) {
            val at = rec.size - num - 1
            if (at >= 0) num += (rec[at].toInt() and 0x3) + 1
        }
        return num.coerceIn(0, rec.size)
    }

    private fun backwardVarInt(rec: ByteArray, end: Int): Int {
        var bitPos = 0
        var result = 0
        var p = end
        while (p > 0 && p <= rec.size) {
            val v = rec[p - 1].toInt() and 0xFF
            result = result or ((v and 0x7F) shl bitPos)
            bitPos += 7
            p--
            if (v and 0x80 != 0 || bitPos >= 28) break
        }
        return result
    }

    /** PalmDOC LZ77. Back-references only reach into this record's own output. */
    internal fun palmDoc(src: ByteArray): ByteArray {
        var buf = ByteArray(maxOf(4096, src.size * 2))
        var o = 0
        fun ensure(k: Int) {
            if (o + k > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, o + k))
        }
        var i = 0
        while (i < src.size) {
            val c = src[i++].toInt() and 0xFF
            when {
                c in 1..8 -> {
                    val k = minOf(c, src.size - i)
                    ensure(k)
                    System.arraycopy(src, i, buf, o, k)
                    o += k
                    i += k
                }
                c < 0x80 -> { ensure(1); buf[o++] = c.toByte() }
                c >= 0xC0 -> { ensure(2); buf[o++] = ' '.code.toByte(); buf[o++] = (c xor 0x80).toByte() }
                else -> {
                    if (i >= src.size) break
                    val m = ((c shl 8) or (src[i++].toInt() and 0xFF)) and 0x3FFF
                    val dist = m shr 3
                    val len = (m and 7) + 3
                    if (dist == 0 || dist > o) continue
                    ensure(len)
                    repeat(len) { buf[o] = buf[o - dist]; o++ }
                }
            }
        }
        return buf.copyOf(o)
    }

    /** Huffman + dictionary compression used by some Kindle-made books. */
    private class HuffCdic(huff: ByteArray, cdics: List<ByteArray>) {
        private val len1 = IntArray(256)
        private val term1 = BooleanArray(256)
        private val max1 = LongArray(256)
        private val minCode = LongArray(33)
        private val maxCode = LongArray(33)
        private val dictionary = ArrayList<ByteArray>()
        private val expanded = ArrayList<Boolean>()

        init {
            if (huff.size < 16 || String(huff, 0, 4, Charsets.ISO_8859_1) != "HUFF") bad()
            val off1 = u32(huff, 8).toInt()
            val off2 = u32(huff, 12).toInt()
            for (i in 0 until 256) {
                val v = u32(huff, off1 + i * 4)
                val codeLen = (v and 0x1F).toInt()
                len1[i] = codeLen
                term1[i] = (v and 0x80) != 0L
                max1[i] = (((v ushr 8) + 1) shl (32 - codeLen)) - 1
            }
            minCode[0] = 0
            maxCode[0] = (1L shl 32) - 1
            for (codeLen in 1..32) {
                val lo = u32(huff, off2 + (codeLen - 1) * 8)
                val hi = u32(huff, off2 + (codeLen - 1) * 8 + 4)
                minCode[codeLen] = lo shl (32 - codeLen)
                maxCode[codeLen] = ((hi + 1) shl (32 - codeLen)) - 1
            }
            for (cdic in cdics) {
                if (cdic.size < 16 || String(cdic, 0, 4, Charsets.ISO_8859_1) != "CDIC") continue
                val phrases = u32(cdic, 8).toInt()
                val bits = u32(cdic, 12).toInt().coerceIn(0, 30)
                val n = minOf(1 shl bits, phrases - dictionary.size)
                for (j in 0 until n) {
                    val off = u16(cdic, 16 + j * 2)
                    val blen = u16(cdic, 16 + off)
                    val start = 18 + off
                    val end = (start + (blen and 0x7FFF)).coerceAtMost(cdic.size)
                    dictionary.add(if (start <= end) cdic.copyOfRange(start, end) else ByteArray(0))
                    expanded.add(blen and 0x8000 != 0)
                }
            }
        }

        fun unpack(data: ByteArray, depth: Int = 0): ByteArray {
            if (depth > 32) bad()
            val out = ByteArrayOutputStream(data.size * 4)
            var bitsLeft = data.size.toLong() * 8
            var pos = 0
            var x = u64(data, 0)
            var n = 32
            while (true) {
                if (n <= 0) {
                    pos += 4
                    x = u64(data, pos)
                    n += 32
                }
                val code = (x ushr n) and 0xFFFFFFFFL
                val idx = (code ushr 24).toInt()
                var codeLen = len1[idx]
                var max = max1[idx]
                if (codeLen == 0) bad()
                if (!term1[idx]) {
                    while (codeLen < 32 && code < minCode[codeLen]) codeLen++
                    max = maxCode[codeLen]
                }
                n -= codeLen
                bitsLeft -= codeLen
                if (bitsLeft < 0) break
                val r = ((max - code) ushr (32 - codeLen)).toInt()
                if (r !in dictionary.indices) bad()
                if (!expanded[r]) {
                    dictionary[r] = unpack(dictionary[r], depth + 1)
                    expanded[r] = true
                }
                out.write(dictionary[r])
            }
            return out.toByteArray()
        }
    }
}
