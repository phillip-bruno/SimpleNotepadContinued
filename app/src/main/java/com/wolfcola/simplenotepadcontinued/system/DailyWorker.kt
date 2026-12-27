package com.wolfcola.simplenotepadcontinued.system

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wolfcola.simplenotepadcontinued.NotepadApp
import java.util.concurrent.TimeUnit

/** Once each day: backup, .txt export, and removal of old notes from the trash. */
class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? NotepadApp)?.container ?: return Result.success()
        // The backup is first, so that it contains the notes that leave the trash today.
        container.transfer.backupToFolder(onlyIfChanged = true)
        container.transfer.autoExport()
        container.repository.deleteOldTrash()
        container.repository.cleanPictures()
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val work = PeriodicWorkRequestBuilder<DailyWorker>(1, TimeUnit.DAYS).setInitialDelay(1, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("daily", ExistingPeriodicWorkPolicy.KEEP, work)
        }
    }
}
