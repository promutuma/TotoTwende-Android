package com.eelam.tototwende.core.location

import com.eelam.tototwende.core.model.LocationFix
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface LocationSource {
    /** True when ACCESS_FINE_LOCATION is granted. */
    fun hasPermission(): Boolean

    /** True when the device's location setting is on. */
    fun isLocationEnabled(): Boolean

    /**
     * Emits whenever the device's location setting is switched on or off, so screens can read
     * [isLocationEnabled] again without waiting for a resume. Cold: listens while collected.
     */
    fun settingChanges(): Flow<Unit> = emptyFlow()

    /**
     * High-accuracy fixes at roughly [intervalMillis]. Cold: starts updates on collect,
     * stops on cancel. Fails with [SecurityException] if permission is missing.
     */
    fun fixes(intervalMillis: Long): Flow<LocationFix>
}

interface LocationHardware {
    /** The device has a GNSS (GPS) receiver, not just network location. */
    fun hasGnss(): Boolean

    /** Google Play services is installed and usable (fused location, FCM). */
    fun hasPlayServices(): Boolean
}
