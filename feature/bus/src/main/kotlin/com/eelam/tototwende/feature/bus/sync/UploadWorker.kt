package com.eelam.tototwende.feature.bus.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
internal class UploadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val uploader: FieldTestUploader,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = when (uploader.run()) {
        RunResult.DONE -> Result.success()
        RunResult.RETRY -> Result.retry()
        RunResult.STOP -> Result.failure()
    }
}
