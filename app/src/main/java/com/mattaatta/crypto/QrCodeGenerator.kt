package com.mattaatta.crypto

/**
 * Pure-Kotlin QR Code generator (Byte mode, Error Correction Level L, Versions 1..15)
 * with zero external dependencies.
 */
object QrCodeGenerator {

    data class QrMatrix(val size: Int, val modules: BooleanArray) {
        fun get(x: Int, y: Int): Boolean = modules[y * size + x]
    }

    // Total codewords, EC codewords per block, and block counts for EC Level L (Versions 1..15)
    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecPerBlock: Int,
        val g1Blocks: Int,
        val g1Data: Int,
        val g2Blocks: Int = 0,
        val g2Data: Int = 0
    ) {
        val totalDataCodewords: Int get() = g1Blocks * g1Data + g2Blocks * g2Data
    }

    private val VERSIONS_L = listOf(
        VersionSpec(1, 26, 7, 1, 19),
        VersionSpec(2, 44, 10, 1, 34),
        VersionSpec(3, 70, 15, 1, 55),
        VersionSpec(4, 100, 20, 1, 80),
        VersionSpec(5, 134, 26, 1, 108),
        VersionSpec(6, 172, 18, 2, 68),
        VersionSpec(7, 196, 20, 2, 78),
        VersionSpec(8, 242, 24, 2, 97),
        VersionSpec(9, 292, 30, 2, 116),
        VersionSpec(10, 346, 18, 2, 68, 2, 69),
        VersionSpec(11, 404, 20, 4, 81),
        VersionSpec(12, 466, 24, 2, 92, 2, 93),
        VersionSpec(13, 532, 26, 4, 107),
        VersionSpec(14, 581, 30, 3, 115, 1, 116),
        VersionSpec(15, 655, 22, 5, 87, 1, 88)
    )

    private val ALIGNMENT_POSITIONS = mapOf(
        1 to intArrayOf(),
        2 to intArrayOf(6, 18),
        3 to intArrayOf(6, 22),
        4 to intArrayOf(6, 26),
        5 to intArrayOf(6, 30),
        6 to intArrayOf(6, 34),
        7 to intArrayOf(6, 22, 38),
        8 to intArrayOf(6, 24, 42),
        9 to intArrayOf(6, 26, 46),
        10 to intArrayOf(6, 28, 50),
        11 to intArrayOf(6, 30, 54),
        12 to intArrayOf(6, 32, 58),
        13 to intArrayOf(6, 34, 62),
        14 to intArrayOf(6, 26, 46, 66),
        15 to intArrayOf(6, 26, 48, 70)
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    private fun gfMul(a: Int, b: Int): Int =
        if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            val factor = GF_EXP[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], factor)
            }
            poly = next
        }
        return poly
    }

    private fun rsRemainder(data: IntArray, ecLen: Int): IntArray {
        val gen = rsGeneratorPoly(ecLen)
        val res = IntArray(ecLen)
        for (b in data) {
            val factor = b xor res[0]
            System.arraycopy(res, 1, res, 0, ecLen - 1)
            res[ecLen - 1] = 0
            if (factor != 0) {
                for (i in 0 until ecLen) {
                    res[i] = res[i] xor gfMul(gen[i + 1], factor)
                }
            }
        }
        return res
    }

    fun encode(content: String): QrMatrix? {
        val bytes = content.toByteArray(Charsets.UTF_8)
        val spec = VERSIONS_L.firstOrNull { v ->
            val countBits = if (v.version < 10) 8 else 16
            val neededBits = 4 + countBits + bytes.size * 8
            neededBits <= v.totalDataCodewords * 8
        } ?: return null

        val bits = mutableListOf<Boolean>()
        fun pushBits(value: Int, count: Int) {
            for (i in (count - 1) downTo 0) {
                bits.add(((value ushr i) and 1) != 0)
            }
        }

        // Byte mode = 0100
        pushBits(0b0100, 4)
        val countBits = if (spec.version < 10) 8 else 16
        pushBits(bytes.size, countBits)
        for (b in bytes) {
            pushBits(b.toInt() and 0xFF, 8)
        }

        val capBits = spec.totalDataCodewords * 8
        val termLen = minOf(4, capBits - bits.size)
        pushBits(0, termLen)
        while (bits.size % 8 != 0) bits.add(false)
        var padByte = 0xEC
        while (bits.size < capBits) {
            pushBits(padByte, 8)
            padByte = if (padByte == 0xEC) 0x11 else 0xEC
        }

        val dataCodewords = IntArray(spec.totalDataCodewords) { i ->
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or (if (bits[i * 8 + b]) 1 else 0)
            }
            v
        }

        // Split into blocks + compute RS EC
        val dataBlocks = mutableListOf<IntArray>()
        val ecBlocks = mutableListOf<IntArray>()
        var offset = 0
        repeat(spec.g1Blocks) {
            val blk = dataCodewords.copyOfRange(offset, offset + spec.g1Data)
            offset += spec.g1Data
            dataBlocks.add(blk)
            ecBlocks.add(rsRemainder(blk, spec.ecPerBlock))
        }
        repeat(spec.g2Blocks) {
            val blk = dataCodewords.copyOfRange(offset, offset + spec.g2Data)
            offset += spec.g2Data
            dataBlocks.add(blk)
            ecBlocks.add(rsRemainder(blk, spec.ecPerBlock))
        }

        val interleaved = mutableListOf<Int>()
        val maxDataLen = dataBlocks.maxOf { it.size }
        for (i in 0 until maxDataLen) {
            for (blk in dataBlocks) {
                if (i < blk.size) interleaved.add(blk[i])
            }
        }
        for (i in 0 until spec.ecPerBlock) {
            for (ec in ecBlocks) {
                interleaved.add(ec[i])
            }
        }

        val size = spec.version * 4 + 17
        val modules = BooleanArray(size * size)
        val isFunction = BooleanArray(size * size)

        fun setFn(x: Int, y: Int, black: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y * size + x] = black
                isFunction[y * size + x] = true
            }
        }

        fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    val x = cx + dx
                    val y = cy + dy
                    if (x in 0 until size && y in 0 until size) {
                        setFn(x, y, dist != 2 && dist != 4)
                    }
                }
            }
        }

        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        // Timing patterns
        for (i in 8 until size - 8) {
            setFn(i, 6, i % 2 == 0)
            setFn(6, i, i % 2 == 0)
        }

        // Alignment patterns
        val alignPos = ALIGNMENT_POSITIONS[spec.version] ?: intArrayOf()
        for (cy in alignPos) {
            for (cx in alignPos) {
                if ((cx <= 8 && cy <= 8) || (cx >= size - 9 && cy <= 8) || (cx <= 8 && cy >= size - 9)) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        setFn(cx + dx, cy + dy, dist != 1)
                    }
                }
            }
        }

        // Reserve format info + dark module
        for (i in 0..8) {
            if (i != 6) {
                setFn(8, i, false)
                setFn(i, 8, false)
            }
        }
        for (i in 0 until 8) {
            setFn(size - 1 - i, 8, false)
            setFn(8, size - 1 - i, false)
        }
        setFn(8, size - 8, true)

        // Version info (v >= 7)
        if (spec.version >= 7) {
            var rem = spec.version
            for (i in 0 until 12) {
                rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
            }
            val verBits = (spec.version shl 12) or rem
            for (i in 0 until 18) {
                val bit = ((verBits ushr i) and 1) != 0
                val a = size - 11 + (i % 3)
                val b = i / 3
                setFn(a, b, bit)
                setFn(b, a, bit)
            }
        }

        // Place data bits
        val allBits = BooleanArray(interleaved.size * 8)
        for (i in interleaved.indices) {
            val cw = interleaved[i]
            for (b in 0 until 8) {
                allBits[i * 8 + b] = ((cw ushr (7 - b)) and 1) != 0
            }
        }

        var bitIdx = 0
        var upward = true
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right--
            for (vert in 0 until size) {
                val y = if (upward) size - 1 - vert else vert
                for (j in 0 until 2) {
                    val x = right - j
                    if (!isFunction[y * size + x]) {
                        val bit = if (bitIdx < allBits.size) allBits[bitIdx++] else false
                        modules[y * size + x] = bit
                    }
                }
            }
            upward = !upward
            right -= 2
        }

        // Use Mask 0 ((x + y) % 2 == 0) + format info for EC Level L (01)
        val mask = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (!isFunction[y * size + x] && ((x + y) % 2 == 0)) {
                    modules[y * size + x] = !modules[y * size + x]
                }
            }
        }

        val data = (0b01 shl 3) or mask
        var rem = data
        for (i in 0 until 10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        val fmtBits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) {
            val bit = ((fmtBits ushr i) and 1) != 0
            modules[i * size + 8] = bit
        }
        modules[7 * size + 8] = ((fmtBits ushr 6) and 1) != 0
        modules[8 * size + 8] = ((fmtBits ushr 7) and 1) != 0
        modules[8 * size + 7] = ((fmtBits ushr 8) and 1) != 0
        for (i in 9 until 15) {
            val bit = ((fmtBits ushr i) and 1) != 0
            modules[8 * size + (14 - i)] = bit
        }
        for (i in 0 until 8) {
            val bit = ((fmtBits ushr i) and 1) != 0
            modules[8 * size + (size - 1 - i)] = bit
        }
        for (i in 8 until 15) {
            val bit = ((fmtBits ushr i) and 1) != 0
            modules[(size - 15 + i) * size + 8] = bit
        }

        return QrMatrix(size, modules)
    }
}
