package com.eelam.tototwende.core.mode

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** How this install is used (notes 07 §1.2). Chosen at first launch. */
enum class AppMode {
    /** Nothing chosen, or a procedure did not finish: show the chooser. */
    UNSET,

    /** A parent's or guardian's phone, signed in by SMS code. */
    PARENT,

    /** A school bus tablet, enrolled with a code from the school dashboard. */
    BUS,
}

private val Context.modeDataStore by preferencesDataStore(name = "mode")

/**
 * The current mode, read before any navigation. Written only when a procedure succeeds
 * (OTP verified, or enrolment accepted), so an unfinished one returns to the chooser.
 * Not a security boundary: the server authorises by token type (contract, intro).
 */
@Singleton
class ModeStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val key = stringPreferencesKey("mode")

    val mode: Flow<AppMode> = context.modeDataStore.data.map { prefs ->
        prefs[key]?.let { stored -> AppMode.entries.firstOrNull { it.name == stored } } ?: AppMode.UNSET
    }

    suspend fun current(): AppMode = mode.first()

    suspend fun set(mode: AppMode) {
        context.modeDataStore.edit { it[key] = mode.name }
    }
}
