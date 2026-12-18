package it.officina.kernel.domain.production

import it.officina.kernel.api.model.GcodeDiffKind
import it.officina.kernel.api.model.GcodeDiffLine

/**
 * Pure domain Strategy (Refactoring.Guru): computes an exact line-by-line LCS diff
 * between two Part-Program G-code revisions (`older` vs `newer`, e.g. Office vs `FROM_CNC`).
 */
object GcodeDiffCalculator {

    fun diff(olderContent: String, newerContent: String): List<GcodeDiffLine> {
        val left = normalizeLines(olderContent)
        val right = normalizeLines(newerContent)
        val n = left.size
        val m = right.size

        // Guard against pathological sizes while keeping typical CNC programs (< 2500 lines) exact
        if (n * m > 4_000_000) {
            return fallbackLinearDiff(left, right)
        }

        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (left[i] == right[j]) {
                    1 + dp[i + 1][j + 1]
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val result = ArrayList<GcodeDiffLine>(n + m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                left[i] == right[j] -> {
                    result += GcodeDiffLine(GcodeDiffKind.UNCHANGED, i + 1, j + 1, right[j])
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    result += GcodeDiffLine(GcodeDiffKind.REMOVED, i + 1, null, left[i])
                    i++
                }
                else -> {
                    result += GcodeDiffLine(GcodeDiffKind.ADDED, null, j + 1, right[j])
                    j++
                }
            }
        }
        while (i < n) {
            result += GcodeDiffLine(GcodeDiffKind.REMOVED, i + 1, null, left[i])
            i++
        }
        while (j < m) {
            result += GcodeDiffLine(GcodeDiffKind.ADDED, null, j + 1, right[j])
            j++
        }
        return result
    }

    private fun normalizeLines(raw: String): List<String> =
        raw.replace("\r\n", "\n")
            .replace("\r", "\n")
            .trimEnd('\n')
            .let { if (it.isEmpty()) emptyList() else it.split('\n') }

    private fun fallbackLinearDiff(left: List<String>, right: List<String>): List<GcodeDiffLine> {
        val out = mutableListOf<GcodeDiffLine>()
        val max = maxOf(left.size, right.size)
        for (idx in 0 until max) {
            val l = left.getOrNull(idx)
            val r = right.getOrNull(idx)
            when {
                l != null && l == r -> out += GcodeDiffLine(GcodeDiffKind.UNCHANGED, idx + 1, idx + 1, l)
                else -> {
                    if (l != null) out += GcodeDiffLine(GcodeDiffKind.REMOVED, idx + 1, null, l)
                    if (r != null) out += GcodeDiffLine(GcodeDiffKind.ADDED, null, idx + 1, r)
                }
            }
        }
        return out
    }
}
