package com.pixelhealth.huaweisync.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "ecg_records")
data class EcgEntity(
    @PrimaryKey val id: String,
    val timestampMillis: Long,
    val classification: String, // e.g. "Sinus Rhythm", "Atrial Fibrillation", "Inconclusive"
    val averageHeartRateBpm: Int,
    val samplingFrequencyHz: Int,
    val durationSeconds: Int,
    val symptoms: String,
    val waveformCsv: String, // Comma-separated microvolt samples for local rendering & PDF/CSV export
    val syncedHeartRateToHealthConnect: Boolean = false
)

@Serializable
data class HuaweiHealthRecordBundle(
    val steps: List<HuaweiStepSample> = emptyList(),
    val heartRates: List<HuaweiHeartRateSample> = emptyList(),
    val restingHeartRates: List<HuaweiPointSample> = emptyList(),
    val spo2Samples: List<HuaweiPointSample> = emptyList(),
    val sleepSessions: List<HuaweiSleepSample> = emptyList(),
    val workouts: List<HuaweiWorkoutSample> = emptyList(),
    val weights: List<HuaweiWeightSample> = emptyList(),
    val bloodPressures: List<HuaweiBloodPressureSample> = emptyList(),
    val bodyTemperatures: List<HuaweiPointSample> = emptyList(),
    val ecgRecords: List<HuaweiEcgSample> = emptyList()
)

@Serializable
data class HuaweiStepSample(
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val count: Long,
    val distanceMeters: Double = 0.0,
    val caloriesKcal: Double = 0.0
)

@Serializable
data class HuaweiHeartRateSample(
    val timestampMillis: Long,
    val bpm: Long
)

@Serializable
data class HuaweiPointSample(
    val timestampMillis: Long,
    val value: Double
)

@Serializable
data class HuaweiSleepSample(
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val stages: List<HuaweiSleepStage> = emptyList()
)

@Serializable
data class HuaweiSleepStage(
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val stageType: String // "AWAKE", "LIGHT", "DEEP", "REM"
)

@Serializable
data class HuaweiWorkoutSample(
    val id: String,
    val exerciseType: String,
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val caloriesKcal: Double = 0.0,
    val distanceMeters: Double = 0.0,
    val routePoints: List<HuaweiRoutePoint> = emptyList()
)

@Serializable
data class HuaweiRoutePoint(
    val timestampMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null
)

@Serializable
data class HuaweiWeightSample(
    val timestampMillis: Long,
    val weightKg: Double,
    val bodyFatPercent: Double? = null
)

@Serializable
data class HuaweiBloodPressureSample(
    val timestampMillis: Long,
    val systolicMmHg: Double,
    val diastolicMmHg: Double
)

@Serializable
data class HuaweiEcgSample(
    val id: String,
    val timestampMillis: Long,
    val classification: String,
    val averageBpm: Int,
    val samplingHz: Int = 500,
    val durationSec: Int = 30,
    val symptoms: String = "",
    val microvolts: List<Float> = emptyList()
)
