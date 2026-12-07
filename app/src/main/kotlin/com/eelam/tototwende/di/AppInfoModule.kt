package com.eelam.tototwende.di

import android.os.Build
import com.eelam.tototwende.BuildConfig
import com.eelam.tototwende.core.model.AppInfo
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object AppInfoModule {
    @Provides
    fun appInfo() = AppInfo(
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE.toLong(),
        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
        osVersion = Build.VERSION.RELEASE,
        debug = BuildConfig.DEBUG,
        apiBaseUrl = BuildConfig.API_BASE_URL,
    )
}
