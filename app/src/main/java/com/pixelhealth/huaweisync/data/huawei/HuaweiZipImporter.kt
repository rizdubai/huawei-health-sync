package com.pixelhealth.huaweisync.data.huawei

import android.content.Context
import android.net.Uri
import com.pixelhealth.huaweisync.data.local.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import net.lingala.zip4j.ZipFile
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Extracts and parses Huawei Privacy Center data export (.zip, password-protected or plain).
 * Supports historical data going back years across steps, heart rate, SpO2, sleep, workouts,
 * weight, blood pressure, body temperature, and ECG waveforms.
 */
class HuaweiZipImporter(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun importFromUri(
        uri: Uri,
        password: String?
    ): Result<HuaweiHealthRecordBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val tempZip = File(context.cacheDir, "huawei_import_${System.currentTimeMillis()}.zip")
            val extractDir = File(context.cacheDir, "huawei_extract_${System.currentTimeMillis()}")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempZip.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Unable to open selected ZIP file.")

                val zipFile = ZipFile(tempZip)
                if (zipFile.isEncrypted) {
                    if (password.isNullOrBlank()) {
                        error("This Huawei export ZIP is password-protected. Enter the password you set in Privacy Center.")
                    }
                    zipFile.setPassword(password.toCharArray())
                }
                extractDir.mkdirs()
                zipFile.extractAll(extractDir.absolutePath)

                parseExtractedDirectory(extractDir)
            } finally {
                tempZip.delete()
                extractDir.deleteRecursively()
            }
        }
    }

    private fun parseExtractedDirectory(root: File): HuaweiHealthRecordBundle {
        val steps = mutableListOf<HuaweiStepSample>()
        val heartRates = mutableListOf<HuaweiHeartRateSample>()
        val restingHeartRates = mutableListOf<HuaweiPointSample>()
        val spo2Samples = mutableListOf<HuaweiPointSample>()
        val sleepSessions = mutableListOf<HuaweiSleepSample>()
        val workouts = mutableListOf<HuaweiWorkoutSample>()
        val weights = mutableListOf<HuaweiWeightSample>()
        val bloodPressures = mutableListOf<HuaweiBloodPressureSample>()
        val bodyTemperatures = mutableListOf<HuaweiPointSample>()
        val ecgRecords = mutableListOf<HuaweiEcgSample>()

        root.walkTopDown().filter { it.isFile }.forEach { file ->
            val lowerName = file.name.lowercase()
            if (!lowerName.endsWith(".json")) return@forEach

            val text = runCatching { file.readText() }.getOrNull() ?: return@forEach
            val element = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return@forEach

            when {
                lowerName.contains("ecg") -> parseEcgJson(element, ecgRecords)
                lowerName.contains("motion_path") || lowerName.contains("sport") ->
                    parseWorkoutJson(element, workouts)
                lowerName.contains("sleep") -> parseSleepJson(element, sleepSessions)
                lowerName.contains("health_detail") || lowerName.contains("fitness") ->
                    parseHealthDetailJson(
                        element = element,
                        steps = steps,
                        heartRates = heartRates,
                        restingHeartRates = restingHeartRates,
                        spo2Samples = spo2Samples,
                        weights = weights,
                        bloodPressures = bloodPressures,
                        bodyTemperatures = bodyTemperatures,
                        ecgRecords = ecgRecords
                    )
            }
        }

        return HuaweiHealthRecordBundle(
            steps = steps,
            heartRates = heartRates,
            restingHeartRates = restingHeartRates,
            spo2Samples = spo2Samples,
            sleepSessions = sleepSessions,
            workouts = workouts,
            weights = weights,
            bloodPressures = bloodPressures,
            bodyTemperatures = bodyTemperatures,
            ecgRecords = ecgRecords
        )
    }

    private fun parseHealthDetailJson(
        element: JsonElement,
        steps: MutableList<HuaweiStepSample>,
        heartRates: MutableList<HuaweiHeartRateSample>,
        restingHeartRates: MutableList<HuaweiPointSample>,
        spo2Samples: MutableList<HuaweiPointSample>,
        weights: MutableList<HuaweiWeightSample>,
        bloodPressures: MutableList<HuaweiBloodPressureSample>,
        bodyTemperatures: MutableList<HuaweiPointSample>,
        ecgRecords: MutableList<HuaweiEcgSample>
    ) {
        val items = when (element) {
            is JsonArray -> element
            is JsonObject -> element["data"]?.jsonArrayOrNull()
                ?: element["healthData"]?.jsonArrayOrNull()
                ?: JsonArray(listOf(element))
            else -> return
        }

        for (item in items) {
            val obj = item as? JsonObject ?: continue
            val typeStr = obj.str("type") ?: obj.str("dataType") ?: ""
            val start = obj.timestamp("startTime") ?: obj.timestamp("recordTime") ?: continue
            val end = obj.timestamp("endTime") ?: (start + 60_000L)
            val samplePoints = obj["samplePoints"]?.jsonArrayOrNull() ?: emptyList()

            when {
                typeStr.contains("step", ignoreCase = true) -> {
                    val count = obj.longVal("steps") ?: obj.longVal("totalSteps") ?: 0L
                    if (count > 0) {
                        steps += HuaweiStepSample(
                            startTimeMillis = start,
                            endTimeMillis = end,
                            count = count,
                            distanceMeters = obj.doubleVal("distance") ?: 0.0,
                            caloriesKcal = obj.doubleVal("calories") ?: 0.0
                        )
                    }
                }
                typeStr.contains("resting", ignoreCase = true) && typeStr.contains("heart", ignoreCase = true) -> {
                    val bpm = obj.doubleVal("value") ?: obj.doubleVal("bpm")
                    if (bpm != null && bpm > 20.0) {
                        restingHeartRates += HuaweiPointSample(start, bpm)
                    }
                }
                typeStr.contains("heart", ignoreCase = true) -> {
                    if (samplePoints.isNotEmpty()) {
                        samplePoints.forEach { sp ->
                            val spObj = sp as? JsonObject ?: return@forEach
                            val ts = spObj.timestamp("startTime") ?: spObj.timestamp("time") ?: start
                            val bpm = spObj.longVal("bpm") ?: spObj.longVal("value")
                            if (bpm != null && bpm in 25..240) {
                                heartRates += HuaweiHeartRateSample(ts, bpm)
                            }
                        }
                    } else {
                        val bpm = obj.longVal("bpm") ?: obj.longVal("value")
                        if (bpm != null && bpm in 25..240) {
                            heartRates += HuaweiHeartRateSample(start, bpm)
                        }
                    }
                }
                typeStr.contains("spo2", ignoreCase = true) || typeStr.contains("oxygen", ignoreCase = true) -> {
                    val pct = obj.doubleVal("spo2") ?: obj.doubleVal("value")
                    if (pct != null && pct in 50.0..100.0) {
                        spo2Samples += HuaweiPointSample(start, pct)
                    }
                }
                typeStr.contains("weight", ignoreCase = true) -> {
                    val kg = obj.doubleVal("weight") ?: obj.doubleVal("value")
                    if (kg != null && kg > 10.0) {
                        weights += HuaweiWeightSample(start, kg, obj.doubleVal("bodyFat"))
                    }
                }
                typeStr.contains("blood_pressure", ignoreCase = true) || typeStr.contains("bloodPressure", ignoreCase = true) -> {
                    val sys = obj.doubleVal("systolic")
                    val dia = obj.doubleVal("diastolic")
                    if (sys != null && dia != null) {
                        bloodPressures += HuaweiBloodPressureSample(start, sys, dia)
                    }
                }
                typeStr.contains("temperature", ignoreCase = true) -> {
                    val temp = obj.doubleVal("temperature") ?: obj.doubleVal("value")
                    if (temp != null && temp in 30.0..45.0) {
                        bodyTemperatures += HuaweiPointSample(start, temp)
                    }
                }
                typeStr.contains("ecg", ignoreCase = true) -> {
                    parseEcgObject(obj, ecgRecords)
                }
            }
        }
    }

    private fun parseEcgJson(element: JsonElement, out: MutableList<HuaweiEcgSample>) {
        when (element) {
            is JsonArray -> element.forEach { (it as? JsonObject)?.let { obj -> parseEcgObject(obj, out) } }
            is JsonObject -> {
                val arr = element["ecgRecords"]?.jsonArrayOrNull() ?: element["data"]?.jsonArrayOrNull()
                if (arr != null) {
                    arr.forEach { (it as? JsonObject)?.let { obj -> parseEcgObject(obj, out) } }
                } else {
                    parseEcgObject(element, out)
                }
            }
            else -> Unit
        }
    }

    private fun parseEcgObject(obj: JsonObject, out: MutableList<HuaweiEcgSample>) {
        val ts = obj.timestamp("startTime") ?: obj.timestamp("measureTime") ?: obj.timestamp("recordTime") ?: return
        val avgBpm = (obj.longVal("averageHeartRate") ?: obj.longVal("avgHeartRate") ?: obj.longVal("bpm") ?: 72L).toInt()
        val classification = obj.str("classification") ?: obj.str("arrhythmiaType") ?: obj.str("result") ?: "Sinus Rhythm"
        val hz = (obj.longVal("samplingFrequency") ?: obj.longVal("sampleRate") ?: 500L).toInt()
        val symptoms = obj.str("symptoms") ?: ""

        val rawWave = mutableListOf<Float>()
        val waveArray = obj["ecgData"]?.jsonArrayOrNull()
            ?: obj["voltageMeasurements"]?.jsonArrayOrNull()
            ?: obj["waveform"]?.jsonArrayOrNull()
        waveArray?.forEach { item ->
            when (item) {
                is JsonPrimitive -> item.floatOrNull?.let { rawWave += it }
                is JsonObject -> item.doubleVal("voltage")?.toFloat()?.let { rawWave += it }
                else -> Unit
            }
        }

        out += HuaweiEcgSample(
            id = obj.str("id") ?: "ecg_$ts",
            timestampMillis = ts,
            classification = classification,
            averageBpm = avgBpm,
            samplingHz = hz,
            durationSec = (obj.longVal("duration") ?: 30L).toInt(),
            symptoms = symptoms,
            microvolts = rawWave
        )
    }

    private fun parseSleepJson(element: JsonElement, out: MutableList<HuaweiSleepSample>) {
        val arr = when (element) {
            is JsonArray -> element
            is JsonObject -> element["data"]?.jsonArrayOrNull() ?: JsonArray(listOf(element))
            else -> return
        }
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            val start = obj.timestamp("startTime") ?: obj.timestamp("fallAsleepTime") ?: continue
            val end = obj.timestamp("endTime") ?: obj.timestamp("wakeUpTime") ?: continue
            if (end <= start) continue

            val stages = obj["stages"]?.jsonArrayOrNull()?.mapNotNull { st ->
                val stObj = st as? JsonObject ?: return@mapNotNull null
                val s = stObj.timestamp("startTime") ?: return@mapNotNull null
                val e = stObj.timestamp("endTime") ?: return@mapNotNull null
                val type = stObj.str("stage") ?: stObj.str("type") ?: "LIGHT"
                HuaweiSleepStage(s, e, type)
            } ?: emptyList()

            out += HuaweiSleepSample(start, end, stages)
        }
    }

    private fun parseWorkoutJson(element: JsonElement, out: MutableList<HuaweiWorkoutSample>) {
        val arr = when (element) {
            is JsonArray -> element
            is JsonObject -> element["data"]?.jsonArrayOrNull() ?: JsonArray(listOf(element))
            else -> return
        }
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            val start = obj.timestamp("startTime") ?: continue
            val end = obj.timestamp("endTime") ?: continue
            if (end <= start) continue

            val route = obj["locationData"]?.jsonArrayOrNull()?.mapNotNull { pt ->
                val p = pt as? JsonObject ?: return@mapNotNull null
                val lat = p.doubleVal("latitude") ?: p.doubleVal("lat") ?: return@mapNotNull null
                val lon = p.doubleVal("longitude") ?: p.doubleVal("lon") ?: return@mapNotNull null
                val t = p.timestamp("time") ?: start
                HuaweiRoutePoint(t, lat, lon, p.doubleVal("altitude"))
            } ?: emptyList()

            out += HuaweiWorkoutSample(
                id = obj.str("id") ?: "workout_$start",
                exerciseType = obj.str("sportType") ?: obj.str("type") ?: "RUNNING",
                startTimeMillis = start,
                endTimeMillis = end,
                caloriesKcal = obj.doubleVal("totalCalories") ?: obj.doubleVal("calories") ?: 0.0,
                distanceMeters = obj.doubleVal("totalDistance") ?: obj.doubleVal("distance") ?: 0.0,
                routePoints = route
            )
        }
    }

    private fun JsonElement.jsonArrayOrNull(): JsonArray? = this as? JsonArray
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.longVal(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.doubleVal(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.timestamp(key: String): Long? {
        val prim = this[key] as? JsonPrimitive ?: return null
        prim.longOrNull?.let { raw ->
            return if (raw < 10_000_000_000L) raw * 1000L else raw
        }
        val text = prim.contentOrNull ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching {
                LocalDateTime.parse(text, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrNull()
    }
}
