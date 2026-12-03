package com.pixelhealth.huaweisync

import android.app.Application
import com.pixelhealth.huaweisync.data.local.AppDatabase
import com.pixelhealth.huaweisync.data.sync.HealthConnectManager

class HuaweiSyncApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val healthConnectManager: HealthConnectManager by lazy { HealthConnectManager(this) }
}
