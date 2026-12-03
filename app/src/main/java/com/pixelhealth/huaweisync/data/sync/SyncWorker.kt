package com.pixelhealth.huaweisync.data.sync

import android.content.Context
import androidx.work.*
import com.pixelhealth.huaweisync.HuaweiSyncApp
import com.pixelhealth.huaweisync.data.huawei.HuaweiHealthKitBridge
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as HuaweiSyncApp
        if (!app.healthConnectManager.hasAllPermissions()) {
            return Result.retry()
        }
        val bridge = HuaweiHealthKitBridge(applicationContext)
        val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)
        val bundle = bridge.fetchIncrementalSince(since).getOrElse {
            return Result.success()
        }
        app.healthConnectManager.syncBundle(bundle, app.database.ecgDao())
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "huawei_health_periodic_sync"

        fun schedulePeriodicSync(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
