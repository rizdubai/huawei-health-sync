package com.pixelhealth.huaweisync.data.sync

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.*
import com.pixelhealth.huaweisync.data.local.*
import java.time.Instant
import java.time.ZoneOffset

data class SyncSummary(
    val stepsCount: Int = 0,
    val heartRateSamplesCount: Int = 0,
    val spo2Count: Int = 0,
    val sleepSessionsCount: Int = 0,
    val workoutsCount: Int = 0,
    val weightCount: Int = 0,
    val bloodPressureCount: Int = 0,
    val ecgStoredLocallyCount: Int = 0,
    val ecgHeartRateSyncedCount: Int = 0
)

class HealthConnectManager(private val context: Context) {

    val client: HealthConnectClient by lazy { HealthConnectClient.getOrCreate(context) }

    val requiredPermissions: Set<String> = setOf(
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(RestingHeartRateRecord::class),
        HealthPermission.getWritePermission(OxygenSaturationRecord::class),
        HealthPermission.getWritePermission(SleepSessionRecord::class),
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(WeightRecord::class),
        HealthPermission.getWritePermission(BodyFatRecord::class),
        HealthPermission.getWritePermission(BloodPressureRecord::class),
        HealthPermission.getWritePermission(BodyTemperatureRecord::class)
    )

    fun isAvailable(): Boolean {
        return HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    }

    suspend fun hasAllPermissions(): Boolean {
        if (!isAvailable()) return false
        val granted = client.permissionController.getGrantedPermissions()
        return granted.containsAll(requiredPermissions)
    }

    private fun huaweiMetadata(clientRecordId: String): Metadata {
        return Metadata.manualEntry(
            clientRecordId = clientRecordId,
            clientRecordVersion = 1L,
            device = Device(
                type = Device.TYPE_WATCH,
                manufacturer = "HUAWEI",
                model = "Huawei Wearable"
            )
        )
    }

    suspend fun syncBundle(
        bundle: HuaweiHealthRecordBundle,
        ecgDao: EcgDao
    ): SyncSummary {
        val recordsToInsert = mutableListOf<Record>()
        val zoneOffset = ZoneOffset.systemDefault().rules.getOffset(Instant.now())

        // 1. Steps, Distance & Calories
        bundle.steps.forEach { step ->
            val start = Instant.ofEpochMilli(step.startTimeMillis)
            val end = Instant.ofEpochMilli(step.endTimeMillis.coerceAtLeast(step.startTimeMillis + 1000))
            recordsToInsert += StepsRecord(
                count = step.count,
                startTime = start,
                endTime = end,
                startZoneOffset = zoneOffset,
                endZoneOffset = zoneOffset,
                metadata = huaweiMetadata("hw_steps_${step.startTimeMillis}_${step.endTimeMillis}")
            )
            if (step.distanceMeters > 0) {
                recordsToInsert += DistanceRecord(
                    distance = Length.meters(step.distanceMeters),
                    startTime = start,
                    endTime = end,
                    startZoneOffset = zoneOffset,
                    endZoneOffset = zoneOffset,
                    metadata = huaweiMetadata("hw_dist_${step.startTimeMillis}_${step.endTimeMillis}")
                )
            }
            if (step.caloriesKcal > 0) {
                recordsToInsert += ActiveCaloriesBurnedRecord(
                    energy = Energy.kilocalories(step.caloriesKcal),
                    startTime = start,
                    endTime = end,
                    startZoneOffset = zoneOffset,
                    endZoneOffset = zoneOffset,
                    metadata = huaweiMetadata("hw_cal_${step.startTimeMillis}_${step.endTimeMillis}")
                )
            }
        }

        // 2. Heart Rate
        if (bundle.heartRates.isNotEmpty()) {
            bundle.heartRates.chunked(500).forEachIndexed { idx, chunk ->
                val sorted = chunk.sortedBy { it.timestampMillis }
                val start = Instant.ofEpochMilli(sorted.first().timestampMillis)
                val end = Instant.ofEpochMilli(sorted.last().timestampMillis.coerceAtLeast(sorted.first().timestampMillis + 1000))
                recordsToInsert += HeartRateRecord(
                    startTime = start,
                    endTime = end,
                    startZoneOffset = zoneOffset,
                    endZoneOffset = zoneOffset,
                    samples = sorted.map {
                        HeartRateRecord.Sample(
                            time = Instant.ofEpochMilli(it.timestampMillis),
                            beatsPerMinute = it.bpm
                        )
                    },
                    metadata = huaweiMetadata("hw_hr_${sorted.first().timestampMillis}_$idx")
                )
            }
        }

        // 3. Resting Heart Rate
        bundle.restingHeartRates.forEach { rhr ->
            recordsToInsert += RestingHeartRateRecord(
                time = Instant.ofEpochMilli(rhr.timestampMillis),
                zoneOffset = zoneOffset,
                beatsPerMinute = rhr.value.toLong(),
                metadata = huaweiMetadata("hw_rhr_${rhr.timestampMillis}")
            )
        }

        // 4. SpO2
        bundle.spo2Samples.forEach { spo2 ->
            recordsToInsert += OxygenSaturationRecord(
                time = Instant.ofEpochMilli(spo2.timestampMillis),
                zoneOffset = zoneOffset,
                percentage = Percentage(spo2.value),
                metadata = huaweiMetadata("hw_spo2_${spo2.timestampMillis}")
            )
        }

        // 5. Sleep Sessions
        bundle.sleepSessions.forEach { sleep ->
            val stages = sleep.stages.map { st ->
                val mappedStage = when (st.stageType.uppercase()) {
                    "AWAKE" -> SleepSessionRecord.STAGE_TYPE_AWAKE
                    "DEEP" -> SleepSessionRecord.STAGE_TYPE_DEEP
                    "REM" -> SleepSessionRecord.STAGE_TYPE_REM
                    else -> SleepSessionRecord.STAGE_TYPE_LIGHT
                }
                SleepSessionRecord.Stage(
                    startTime = Instant.ofEpochMilli(st.startTimeMillis),
                    endTime = Instant.ofEpochMilli(st.endTimeMillis),
                    stage = mappedStage
                )
            }
            recordsToInsert += SleepSessionRecord(
                startTime = Instant.ofEpochMilli(sleep.startTimeMillis),
                endTime = Instant.ofEpochMilli(sleep.endTimeMillis),
                startZoneOffset = zoneOffset,
                endZoneOffset = zoneOffset,
                stages = stages,
                metadata = huaweiMetadata("hw_sleep_${sleep.startTimeMillis}_${sleep.endTimeMillis}")
            )
        }

        // 6. Workouts + GPS Routes
        bundle.workouts.forEach { workout ->
            val route = if (workout.routePoints.isNotEmpty()) {
                ExerciseRoute(
                    route = workout.routePoints.map { pt ->
                        ExerciseRoute.Location(
                            time = Instant.ofEpochMilli(pt.timestampMillis),
                            latitude = pt.latitude,
                            longitude = pt.longitude,
                            altitude = pt.altitudeMeters?.let { Length.meters(it) }
                        )
                    }
                )
            } else null

            recordsToInsert += ExerciseSessionRecord(
                startTime = Instant.ofEpochMilli(workout.startTimeMillis),
                endTime = Instant.ofEpochMilli(workout.endTimeMillis),
                startZoneOffset = zoneOffset,
                endZoneOffset = zoneOffset,
                exerciseType = mapExerciseType(workout.exerciseType),
                title = "Huawei ${workout.exerciseType}",
                exerciseRoute = route,
                metadata = huaweiMetadata("hw_workout_${workout.id}")
            )
        }

        // 7. Weight & Body Fat
        bundle.weights.forEach { w ->
            val t = Instant.ofEpochMilli(w.timestampMillis)
            recordsToInsert += WeightRecord(
                time = t,
                zoneOffset = zoneOffset,
                weight = Mass.kilograms(w.weightKg),
                metadata = huaweiMetadata("hw_weight_${w.timestampMillis}")
            )
            w.bodyFatPercent?.let { bf ->
                recordsToInsert += BodyFatRecord(
                    time = t,
                    zoneOffset = zoneOffset,
                    percentage = Percentage(bf),
                    metadata = huaweiMetadata("hw_bf_${w.timestampMillis}")
                )
            }
        }

        // 8. Blood Pressure
        bundle.bloodPressures.forEach { bp ->
            recordsToInsert += BloodPressureRecord(
                time = Instant.ofEpochMilli(bp.timestampMillis),
                zoneOffset = zoneOffset,
                systolic = Pressure.millimetersOfMercury(bp.systolicMmHg),
                diastolic = Pressure.millimetersOfMercury(bp.diastolicMmHg),
                bodyPosition = BloodPressureRecord.BODY_POSITION_SITTING_DOWN,
                measurementLocation = BloodPressureRecord.MEASUREMENT_LOCATION_LEFT_WRIST,
                metadata = huaweiMetadata("hw_bp_${bp.timestampMillis}")
            )
        }

        // 9. Body Temperature
        bundle.bodyTemperatures.forEach { temp ->
            recordsToInsert += BodyTemperatureRecord(
                time = Instant.ofEpochMilli(temp.timestampMillis),
                zoneOffset = zoneOffset,
                temperature = Temperature.celsius(temp.value),
                measurementLocation = BodyTemperatureMeasurementLocation.MEASUREMENT_LOCATION_WRIST,
                metadata = huaweiMetadata("hw_temp_${temp.timestampMillis}")
            )
        }

        // 10. ECG: Health Connect does NOT have a native ECG waveform record type.
        // We sync the ECG average heart rate to Health Connect AND store the full waveform + rhythm locally.
        var ecgHrSynced = 0
        val ecgEntities = bundle.ecgRecords.map { ecg ->
            val tStart = Instant.ofEpochMilli(ecg.timestampMillis)
            val tEnd = Instant.ofEpochMilli(ecg.timestampMillis + (ecg.durationSec * 1000L))
            if (ecg.averageBpm in 25..240) {
                recordsToInsert += HeartRateRecord(
                    startTime = tStart,
                    endTime = tEnd,
                    startZoneOffset = zoneOffset,
                    endZoneOffset = zoneOffset,
                    samples = listOf(HeartRateRecord.Sample(tStart, ecg.averageBpm.toLong())),
                    metadata = huaweiMetadata("hw_ecg_hr_${ecg.id}")
                )
                ecgHrSynced++
            }
            EcgEntity(
                id = ecg.id,
                timestampMillis = ecg.timestampMillis,
                classification = ecg.classification,
                averageHeartRateBpm = ecg.averageBpm,
                samplingFrequencyHz = ecg.samplingHz,
                durationSeconds = ecg.durationSec,
                symptoms = ecg.symptoms,
                waveformCsv = ecg.microvolts.joinToString(","),
                syncedHeartRateToHealthConnect = ecg.averageBpm in 25..240
            )
        }

        if (ecgEntities.isNotEmpty()) {
            ecgDao.insertAll(ecgEntities)
        }

        // Batch insert into Health Connect (max 1000 records per call)
        if (recordsToInsert.isNotEmpty()) {
            recordsToInsert.chunked(500).forEach { chunk ->
                client.insertRecords(chunk)
            }
        }

        return SyncSummary(
            stepsCount = bundle.steps.size,
            heartRateSamplesCount = bundle.heartRates.size,
            spo2Count = bundle.spo2Samples.size,
            sleepSessionsCount = bundle.sleepSessions.size,
            workoutsCount = bundle.workouts.size,
            weightCount = bundle.weights.size,
            bloodPressureCount = bundle.bloodPressures.size,
            ecgStoredLocallyCount = ecgEntities.size,
            ecgHeartRateSyncedCount = ecgHrSynced
        )
    }

    private fun mapExerciseType(raw: String): Int {
        val upper = raw.uppercase()
        return when {
            "RUN" in upper -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
            "WALK" in upper -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
            "CYCL" in upper || "BIKE" in upper -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
            "SWIM" in upper -> ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL
            "HIKE" in upper || "MOUNT" in upper -> ExerciseSessionRecord.EXERCISE_TYPE_HIKING
            "YOGA" in upper -> ExerciseSessionRecord.EXERCISE_TYPE_YOGA
            "STRENGTH" in upper -> ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
            else -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        }
    }
}
