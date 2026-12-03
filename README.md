# Huawei Health → Google Health Connect Sync (Pixel 10 XL)

An Android (Kotlin + Jetpack Compose + Material 3) app built for **Google Pixel 10 XL** (Android 16 / SDK 36) to sync **historical and ongoing** Huawei Health data into **Google Health Connect**.

## Features
- **Full Historical Sync (No Developer Approval Wait):** Imports password-protected **Huawei Privacy Center** `.zip` archives directly on your phone using `zip4j`, parsing steps, distance, calories, heart rate, resting heart rate, SpO2, sleep stages, workouts (with GPS routes), weight, body fat, blood pressure, body temperature, and ECG records.
- **Deduplication:** Uses deterministic `clientRecordId` metadata in Health Connect so re-importing overlapping archives never creates duplicate records.
- **ECG Handling:** Because Google Health Connect does not support raw ECG waveform records natively, the app:
  1. Writes the ECG's **average heart rate** to Health Connect (`HeartRateRecord`).
  2. Stores the full **ECG waveform, rhythm classification, and timestamp** locally in Room and renders it in the **ECG** tab.
- **Background Sync Ready:** Includes `SyncWorker` (WorkManager) and `HuaweiHealthKitBridge` for live HMS Health Kit integration once you add your Huawei Developer `agconnect-services.json`.

## Setup in Android Studio
1. Open this folder in **Android Studio** (2025+).
2. Let Gradle sync (requires internet access for Maven Central & Google Maven).
3. Connect your **Google Pixel 10 XL** via USB debugging and click **Run**.
4. Grant Health Connect permissions, then tap **Select Huawei Export ZIP** to import your historical data.
