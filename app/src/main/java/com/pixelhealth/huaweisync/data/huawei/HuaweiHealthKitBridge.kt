package com.pixelhealth.huaweisync.data.huawei

import android.content.Context
import android.content.pm.PackageManager
import com.pixelhealth.huaweisync.data.local.HuaweiHealthRecordBundle

/**
 * Bridge for live incremental syncing via Huawei Health Service Kit (HMS Core).
 *
 * Note: Huawei requires an approved Huawei Developer account + Health Service Kit scopes
 * (including manual verification for ECG and historical health records).
 * Once you add `agconnect-services.json` to `app/` and uncomment the HMS dependencies in
 * `app/build.gradle.kts`, implement the HMS `DataController` / `HealthRecordController` calls here.
 */
class HuaweiHealthKitBridge(private val context: Context) {

    fun isHuaweiHealthInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo("com.huawei.health", 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    suspend fun fetchIncrementalSince(sinceEpochMillis: Long): Result<HuaweiHealthRecordBundle> {
        if (!isHuaweiHealthInstalled()) {
            return Result.failure(
                IllegalStateException(
                    "Huawei Health app is not installed on this Pixel 10 XL. " +
                        "Use the Historical ZIP Import or install Huawei Health + HMS Core."
                )
            )
        }
        // Placeholder until developer credentials (agconnect-services.json) are configured
        return Result.success(HuaweiHealthRecordBundle())
    }
}
