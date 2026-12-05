package com.eelam.tototwende.core.location

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class LocationModule {
    @Binds
    abstract fun locationSource(impl: FusedLocationSource): LocationSource

    @Binds
    abstract fun locationHardware(impl: AndroidLocationHardware): LocationHardware
}
