package com.eelam.tototwende.feature.bus.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Queues an upload run that waits for any network, survives reboots and retries with
 * backoff (notes §07.1.4: WorkManager for sync). Called after each saved result, at
 * app start and from "Upload now".
 */
@Singleton
class UploadScheduler @Inject constructor(@ApplicationContext private val context: Context) {

    // Looked up on first use, never in the constructor: the app's Hilt worker factory
    // may not be injected yet while this singleton is being created (seen as a crash
    // at startup when it was eager).
    private val workManager by lazy { WorkManager.getInstance(context) }

    fun requestUpload() {
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        // A run already going may have read the pending list before the newest record
        // was saved, so queue one more run after it instead of dropping this request.
        workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** True while a run is executing (not merely waiting for a network). */
    val running: Flow<Boolean>
        get() = workManager.getWorkInfosForUniqueWorkFlow(WORK_NAME)
            .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }

    private companion object {
        const val WORK_NAME = "field-test-upload"
    }
}
