package com.eelam.tototwende.core.nfc

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class NfcModule {
    @Binds
    abstract fun nfcReader(impl: AndroidNfcReader): NfcReader
}
