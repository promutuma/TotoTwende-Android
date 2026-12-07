package com.eelam.tototwende.demo

import com.eelam.tototwende.core.mode.AppMode
import com.eelam.tototwende.core.mode.DemoMode
import com.eelam.tototwende.core.mode.ModeStore
import com.eelam.tototwende.core.network.demo.DemoServer
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.parent.session.ParentSession
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Starts and ends a demo. A demo is offered only from the chooser (mode unset), so it never
 * mixes with a real parent phone or bus tablet; leaving erases what it created exactly as
 * signing out or a school wipe would, then returns to the chooser.
 */
@Singleton
class DemoController @Inject constructor(
    private val demo: DemoMode,
    private val modes: ModeStore,
    private val bus: BusSession,
    private val parent: ParentSession,
) {
    val on: StateFlow<Boolean> get() = demo.on

    fun start() {
        DemoServer.reset()
        demo.set(true)
    }

    suspend fun leave() {
        when (modes.current()) {
            AppMode.BUS -> bus.wipe(revoked = false)
            AppMode.PARENT -> parent.erase()
            AppMode.UNSET -> Unit
        }
        demo.set(false)
        DemoServer.reset()
        modes.set(AppMode.UNSET)
    }
}
