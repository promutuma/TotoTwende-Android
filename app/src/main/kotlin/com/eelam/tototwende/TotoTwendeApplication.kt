package com.eelam.tototwende

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.eelam.tototwende.core.network.demo.DemoServer
import com.eelam.tototwende.feature.bus.BusModeStartup
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TotoTwendeApplication : Application(), Configuration.Provider {

    @Inject lateinit var busModeStartup: BusModeStartup

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        DemoServer.storageDir = filesDir
        busModeStartup.onAppStart()
    }
}
