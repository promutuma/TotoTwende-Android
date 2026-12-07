package com.eelam.tototwende.core.mode

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Demo mode: parent or bus mode running on made-up data answered inside the app (the
 * network's DemoServer), for showing TotoTwende to schools and funders without a server.
 * Shown everywhere by a "Demo" strip; leaving it erases everything the demo created.
 * Only offered in builds that allow it (the chooser's demo link).
 */
@Singleton
class DemoMode @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("demo_mode", Context.MODE_PRIVATE)
    private val _on = MutableStateFlow(prefs.getBoolean(KEY_ON, false))

    val on: StateFlow<Boolean> = _on.asStateFlow()

    val isOn: Boolean get() = _on.value

    fun set(on: Boolean) {
        prefs.edit().putBoolean(KEY_ON, on).apply()
        _on.value = on
    }

    private companion object {
        const val KEY_ON = "on"
    }
}
