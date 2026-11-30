package com.aprivity.quickdict.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

object Spelling {
    private val valid = Regex("[a-z][a-z' -]{0,63}")

    fun normalize(text: String): String =
        text.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun isValid(key: String): Boolean = valid.matches(key)

    fun signatures(key: String): Set<String> {
        val prefix = key.take(6)
        return buildSet {
            add(prefix)
            for (i in prefix.indices) add(prefix.removeRange(i, i + 1))
        }
    }

    /** Optimal string alignment edit distance, including adjacent transposition. */
    fun distance(a: String, b: String): Int {
        if (abs(a.length - b.length) > 1) return 2
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1)
                }
            }
        }
        return d[a.length][b.length]
    }
}
