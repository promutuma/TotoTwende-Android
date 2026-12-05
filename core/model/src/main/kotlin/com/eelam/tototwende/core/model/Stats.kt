package com.eelam.tototwende.core.model

import kotlin.math.ceil

object Stats {
    /** Nearest-rank percentile (p in 0..100) of [values]; null when empty. */
    fun percentile(values: List<Double>, p: Double): Double? {
        require(p in 0.0..100.0) { "Percentile out of range: $p" }
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val rank = ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }
}
