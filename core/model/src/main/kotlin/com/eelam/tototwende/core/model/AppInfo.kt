package com.eelam.tototwende.core.model

/**
 * Who is sending data: stamped on every saved result and sent as X-App-* headers
 * (notes §04.1). Provided by the app module, the only module that knows its version.
 */
data class AppInfo(
    val versionName: String,
    val versionCode: Long,
    val deviceModel: String,
    val osVersion: String,
)
