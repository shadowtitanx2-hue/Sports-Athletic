package com.example.util

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code encoder (Byte mode, Error Correction Level M, versions 1–6).
 * Generates a square boolean matrix (`true` = dark module) with NO external dependency.
 * Callers should render a 4-module light quiet zone around the returned matrix.
 */
object QrCodeMatrixEncoder {

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val ecPerBlock: Int,
        val numBlocks: Int,
        val alignmentCenters: IntArray
    )

    // ISO/IEC 18004 Table 9 — Error Correction Level M (versions 1..6)
    private val SPECS = listOf(
        VersionSpec(1, 21, 16, 10, 1, intArrayOf()),
        VersionSpec(2, 25, 28, 16, 1, intArrayOf(6, 18)),
        VersionSpec(3, 29, 44, 26, 1, intArrayOf(6, 22)),
        VersionSpec(4, 33, 64, 18, 2, intArrayOf(6, 26)),
        VersionSpec(5, 37, 86, 24, 2, intArrayOf(6, 30)),
        VersionSpec(6, 41, 108, 16, 4, intArrayOf(6, 34))
    )

    // GF(256) with primitive polynomial x^8 + x^4 + x^3 + x^2 + 1 (0x11d)
    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11d
        }
        for (i in 255 until 512) GF_EXP[i] = GF_EXP[i - 255]
    }

    private fun gfMul(a: Int, b: Int): Int =
        if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

    private fun rsGenerator(degree: Int): IntArray {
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
        val gen = rsGenerator(ecLen)
        val result = IntArray(ecLen)
        for (b in data) {
            val factor = (b and 0xFF) xor result[0]
            System.arraycopy(result, 1, result, 0, ecLen - 1)
            result[ecLen - 1] = 0
            for (j in 0 until ecLen) {
                result[j] = result[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return result
    }

    fun encode(text: String): Array<BooleanArray> {
        val bytes = text.toByteArray(Charsets.UTF_8)
        // Byte mode header for v1..v6 is 4 (mode) + 8 (count) = 12 bits -> max payload = dataCodewords - 2
        val spec = SPECS.firstOrNull { bytes.size + 2 <= it.dataCodewords }
            ?: throw IllegalArgumentException("Contenido QR demasiado largo (${bytes.size} bytes, máx. 106).")

        val codewords = buildCodewords(bytes, spec)
        val size = spec.size
        val base = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun setFn(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                base[r][c] = dark
                isFunction[r][c] = true
            }
        }

        // Finder patterns + separators
        fun drawFinder(top: Int, left: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = top + dr
                    val c = left + dc
                    if (r !in 0 until size || c !in 0 until size) continue
                    val inOuter = dr in 0..6 && dc in 0..6
                    val dark = inOuter && (
                        dr == 0 || dr == 6 || dc == 0 || dc == 6 ||
                            (dr in 2..4 && dc in 2..4)
                        )
                    setFn(r, c, dark)
                }
            }
        }
        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        // Timing patterns
        for (i in 8 until size - 8) {
            val dark = (i % 2 == 0)
            setFn(6, i, dark)
            setFn(i, 6, dark)
        }

        // Alignment patterns
        for (r in spec.alignmentCenters) {
            for (c in spec.alignmentCenters) {
                if ((r == 6 && c == 6) || (r == 6 && c == size - 7) || (r == size - 7 && c == 6)) continue
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dark = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc)) != 1
                        setFn(r + dr, c + dc, dark)
                    }
                }
            }
        }

        // Reserve format info areas (written after choosing mask)
        reserveFormatBits(size, ::setFn)

        // Dark module (always dark per ISO/IEC 18004 §7.9)
        setFn(4 * spec.version + 9, 8, true)

        // Place interleaved data + EC bits in standard upward/downward zigzag
        var bitIdx = 0
        val totalBits = codewords.size * 8
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right--
            for (vert in 0 until size) {
                val upward = ((right + 1) and 2) == 0
                val r = if (upward) size - 1 - vert else vert
                for (j in 0..1) {
                    val c = right - j
                    if (!isFunction[r][c] && bitIdx < totalBits) {
                        val dark = ((codewords[bitIdx ushr 3] ushr (7 - (bitIdx and 7))) and 1) != 0
                        base[r][c] = dark
                        bitIdx++
                    }
                }
            }
            right -= 2
        }

        // Choose mask 0..7 minimizing ISO/IEC 18004 penalty score
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestMatrix = base
        for (mask in 0..7) {
            val candidate = Array(size) { r -> base[r].clone() }
            for (r in 0 until size) {
                for (c in 0 until size) {
                    if (!isFunction[r][c] && maskBit(mask, r, c)) {
                        candidate[r][c] = !candidate[r][c]
                    }
                }
            }
            writeFormatBits(candidate, mask)
            val p = penalty(candidate)
            if (p < bestPenalty) {
                bestPenalty = p
                bestMask = mask
                bestMatrix = candidate
            }
        }
        writeFormatBits(bestMatrix, bestMask)
        return bestMatrix
    }

    private fun buildCodewords(bytes: ByteArray, spec: VersionSpec): IntArray {
        val bits = ArrayList<Int>(spec.dataCodewords * 8)
        fun push(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
        }
        push(0b0100, 4) // Byte mode
        push(bytes.size, 8)
        for (b in bytes) push(b.toInt() and 0xFF, 8)
        val capacityBits = spec.dataCodewords * 8
        val term = minOf(4, capacityBits - bits.size)
        repeat(term) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)
        val data = IntArray(spec.dataCodewords)
        var idx = 0
        while (idx * 8 < bits.size) {
            var v = 0
            for (b in 0..7) v = (v shl 1) or bits[idx * 8 + b]
            data[idx++] = v
        }
        var pad = 0xEC
        while (idx < spec.dataCodewords) {
            data[idx++] = pad
            pad = if (pad == 0xEC) 0x11 else 0xEC
        }

        val blockDataLen = spec.dataCodewords / spec.numBlocks
        val dataBlocks = Array(spec.numBlocks) { b ->
            data.copyOfRange(b * blockDataLen, (b + 1) * blockDataLen)
        }
        val ecBlocks = Array(spec.numBlocks) { b ->
            rsRemainder(dataBlocks[b], spec.ecPerBlock)
        }
        val out = IntArray(spec.dataCodewords + spec.numBlocks * spec.ecPerBlock)
        var pos = 0
        for (i in 0 until blockDataLen) {
            for (b in 0 until spec.numBlocks) out[pos++] = dataBlocks[b][i]
        }
        for (i in 0 until spec.ecPerBlock) {
            for (b in 0 until spec.numBlocks) out[pos++] = ecBlocks[b][i]
        }
        return out
    }

    private fun reserveFormatBits(size: Int, setFn: (Int, Int, Boolean) -> Unit) {
        for (i in 0..5) setFn(8, i, false)
        setFn(8, 7, false); setFn(8, 8, false); setFn(7, 8, false)
        for (i in 9..14) setFn(14 - i, 8, false)
        for (i in 0..7) setFn(size - 1 - i, 8, false)
        for (i in 8..14) setFn(8, size - 15 + i, false)
    }

    private fun writeFormatBits(m: Array<BooleanArray>, mask: Int) {
        // EC Level M = 0b00
        val data = mask and 0x7
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412
        val size = m.size
        for (i in 0..5) m[8][i] = ((bits ushr (14 - i)) and 1) != 0
        m[8][7] = ((bits ushr 8) and 1) != 0
        m[8][8] = ((bits ushr 7) and 1) != 0
        m[7][8] = ((bits ushr 6) and 1) != 0
        for (i in 9..14) m[14 - i][8] = ((bits ushr (14 - i)) and 1) != 0
        for (i in 0..6) m[size - 1 - i][8] = ((bits ushr (14 - i)) and 1) != 0
        for (i in 0..7) m[8][size - 8 + i] = ((bits ushr (7 - i)) and 1) != 0
    }

    private fun maskBit(mask: Int, r: Int, c: Int): Boolean = when (mask) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> (r / 2 + c / 3) % 2 == 0
        5 -> (r * c) % 2 + (r * c) % 3 == 0
        6 -> ((r * c) % 2 + (r * c) % 3) % 2 == 0
        7 -> ((r + c) % 2 + (r * c) % 3) % 2 == 0
        else -> false
    }

    private fun penalty(m: Array<BooleanArray>): Int {
        val n = m.size
        var score = 0
        // Adjacent modules in row/col
        for (r in 0 until n) {
            var run = 1
            for (c in 1 until n) {
                if (m[r][c] == m[r][c - 1]) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score++
                } else run = 1
            }
        }
        for (c in 0 until n) {
            var run = 1
            for (r in 1 until n) {
                if (m[r][c] == m[r - 1][c]) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score++
                } else run = 1
            }
        }
        // 2x2 same-color blocks
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val v = m[r][c]
                if (v == m[r][c + 1] && v == m[r + 1][c] && v == m[r + 1][c + 1]) score += 3
            }
        }
        // Balance of dark modules
        var dark = 0
        for (r in 0 until n) for (c in 0 until n) if (m[r][c]) dark++
        val total = n * n
        val k = kotlin.math.abs(dark * 20 - total * 10) / total
        score += k * 10
        return score
    }
}
