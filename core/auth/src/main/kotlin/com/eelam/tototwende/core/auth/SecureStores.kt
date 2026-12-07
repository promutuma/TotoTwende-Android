package com.eelam.tototwende.core.auth

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One [SecureStore] per mode, so a mode switch can destroy the other mode's secrets in
 * one call (notes 07 §1.3: parent data is erased before bus mode starts, and the other
 * way round on a wipe).
 */
@Singleton
class SecureStores @Inject constructor(@ApplicationContext private val context: Context) {
    /** Device token, database passphrase, card UID hash key, coordinator PIN hash. */
    val bus: SecureStore by lazy { SecureStore(context, "bus") }

    /** Parent refresh token. The access token stays in memory only. */
    val parent: SecureStore by lazy { SecureStore(context, "parent") }
}
