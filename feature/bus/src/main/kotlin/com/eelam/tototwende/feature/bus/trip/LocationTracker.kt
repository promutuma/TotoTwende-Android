package com.eelam.tototwende.feature.bus.trip

import com.eelam.tototwende.core.model.LocationFix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** The latest fix and whether the bus is moving (N8). */
data class TrackerState(val lastFix: LocationFix? = null, val moving: Boolean = false)

/**
 * Recent fixes during a trip, fed by [TripService]. Each tap takes the best fix of the
 * last 10 s (lowest accuracy value, notes 07 §2.5); the movement lock comes from speed.
 */
@Singleton
class LocationTracker @Inject constructor() {
    private val recent = ArrayDeque<LocationFix>()
    private val lock = MovementLock()

    private val _state = MutableStateFlow(TrackerState())
    val state: StateFlow<TrackerState> = _state.asStateFlow()

    @Synchronized
    fun onFix(fix: LocationFix, nowMillis: Long = System.currentTimeMillis()) {
        recent.addLast(fix)
        while (recent.isNotEmpty() && nowMillis - recent.first().timeEpochMillis > KEEP_MS) recent.removeFirst()
        _state.value = TrackerState(fix, lock.update(fix.speedMps, nowMillis))
    }

    /** Best fix within [withinMs], or null (the tap is then recorded without location). */
    @Synchronized
    fun bestFix(nowMillis: Long = System.currentTimeMillis(), withinMs: Long = 10_000): LocationFix? = recent
        .filter { nowMillis - it.timeEpochMillis in 0..withinMs }
        .minByOrNull { it.accuracyM ?: Double.MAX_VALUE }

    @Synchronized
    fun reset() {
        recent.clear()
        _state.value = TrackerState()
    }

    private companion object {
        const val KEEP_MS = 30_000L
    }
}
