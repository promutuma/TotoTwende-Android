package com.eelam.tototwende.feature.bus.kiosk

import android.app.admin.DeviceAdminReceiver

/**
 * Debug builds only. Lets a lab tablet make this build its device owner with adb, so
 * [BusKiosk] can allowlist itself and real Lock Task can be tried without the Android
 * Management API. Production tablets never use this.
 */
class LabDeviceAdminReceiver : DeviceAdminReceiver()
