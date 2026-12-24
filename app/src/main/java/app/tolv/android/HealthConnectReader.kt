package app.tolv.android

import android.content.Context
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.AggregateRecordsRequest
import android.health.connect.AggregateRecordsResponse
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.TimeRangeFilter
import android.health.connect.InsertRecordsResponse
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord
import android.health.connect.datatypes.AggregationType
import android.health.connect.datatypes.BodyFatRecord
import android.health.connect.datatypes.Device
import android.health.connect.datatypes.DistanceRecord
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.ExerciseSessionType
import android.health.connect.datatypes.HeartRateRecord
import android.health.connect.datatypes.HeartRateVariabilityRmssdRecord
import android.health.connect.datatypes.Metadata
import android.health.connect.datatypes.OxygenSaturationRecord
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.RestingHeartRateRecord
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.health.connect.datatypes.TotalCaloriesBurnedRecord
import android.health.connect.datatypes.Vo2MaxRecord
import android.health.connect.datatypes.WeightRecord
import android.health.connect.datatypes.units.Energy
import android.health.connect.datatypes.units.Mass
import android.health.connect.datatypes.units.Percentage
import android.os.OutcomeReceiver
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.abs

class HealthConnectReader(private val context: Context) {

    companion object {
        private const val TAG = "TOLV_HC"
    }

    private val executor = Executors.newFixedThreadPool(4)
    private val callbackExecutor = Executors.newCachedThreadPool()

    interface HealthConnectCallback {
        fun onSuccess(cardioData: JSONObject)
        fun onError(error: String)
    }

    fun fetchLatestCardio(callback: HealthConnectCallback) {
        executor.execute {
            try {
                val manager = context.getSystemService(HealthConnectManager::class.java)
                if (manager == null) {
                    callback.onError("Health Connect service not available on this device.")
                    return@execute
                }

                val now = Instant.now()
                val localZone = ZoneId.systemDefault()
                val startOfToday = LocalDate.now(localZone).atStartOfDay(localZone).toInstant()

                val filterToday = TimeInstantRangeFilter.Builder()
                    .setStartTime(startOfToday)
                    .setEndTime(now)
                    .build()

                val filter24h = TimeInstantRangeFilter.Builder()
                    .setStartTime(now.minus(24, ChronoUnit.HOURS))
                    .setEndTime(now)
                    .build()

                // Strict recent window for nocturnal & resting vitals: past 36 hours only.
                // Ensures stale or 1-month-old data is never queried or displayed as current.
                val filter36h = TimeInstantRangeFilter.Builder()
                    .setStartTime(now.minus(36, ChronoUnit.HOURS))
                    .setEndTime(now)
                    .build()

                // 1. Sleep Sessions (36h) - Prioritize Fitbit, newest session
                val sleepRecords = readRecordsSync(manager, SleepSessionRecord::class.java, filter36h)
                sleepRecords?.forEach { s ->
                    val dur = ChronoUnit.MINUTES.between(s.startTime, s.endTime)
                    var awakeMins = 0L
                    var asleepMins = 0L
                    s.stages.forEach { st ->
                        val stageDur = ChronoUnit.MINUTES.between(st.startTime, st.endTime)
                        val isAwake = st.type == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE ||
                                      st.type == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_IN_BED ||
                                      st.type == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_OUT_OF_BED
                        if (isAwake) {
                            awakeMins += stageDur
                        } else {
                            asleepMins += stageDur
                        }
                    }
                    Log.i(TAG, "SLEEP REC: pkg=${s.metadata.dataOrigin.packageName}, start=${s.startTime}, end=${s.endTime}, totalMin=$dur, awakeMin=$awakeMins, netAsleepMin=$asleepMins, stagesCount=${s.stages.size}")
                }
                val fitbitSleep = sleepRecords?.filter { it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true) }
                val latestSleep = fitbitSleep?.maxByOrNull { it.endTime } ?: sleepRecords?.maxByOrNull { it.endTime }
                val wakeTimeIso = latestSleep?.endTime?.toString()
                val wakeEpochMs = latestSleep?.endTime?.toEpochMilli()
                
                // Net time asleep (excluding awake stages if available, else total session duration)
                val sleepMinutes = latestSleep?.let { s ->
                    var awakeMins = 0L
                    var hasStages = false
                    s.stages.forEach { st ->
                        val isAwake = st.type == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE ||
                                      st.type == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_IN_BED ||
                                      st.type == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_OUT_OF_BED
                        if (isAwake) {
                            awakeMins += ChronoUnit.MINUTES.between(st.startTime, st.endTime)
                            hasStages = true
                        }
                    }
                    val totalMins = ChronoUnit.MINUTES.between(s.startTime, s.endTime)
                    val netMins = if (hasStages && awakeMins > 0 && totalMins > awakeMins) totalMins - awakeMins else totalMins
                    if (netMins > 0) netMins else null
                }
                val sleepStartIso = latestSleep?.startTime?.toString()
                val sleepEndIso = latestSleep?.endTime?.toString()

                // 2. Sleep Nadir & Average Sleeping Heart Rate
                var sleepNadirHr: Double? = null
                var sleepAvgHr: Double? = null
                latestSleep?.let { sleep ->
                    val sleepHrFilter = TimeInstantRangeFilter.Builder()
                        .setStartTime(sleep.startTime)
                        .setEndTime(sleep.endTime)
                        .build()
                    val sleepHrRecs = readRecordsSync(manager, HeartRateRecord::class.java, sleepHrFilter)
                    val fitbitSleepHr = sleepHrRecs?.filter { it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true) }
                    val targetSleepHr = if (!fitbitSleepHr.isNullOrEmpty()) fitbitSleepHr else sleepHrRecs
                    var sleepHrSum = 0.0
                    var sleepHrCount = 0
                    targetSleepHr?.forEach { rec ->
                        rec.samples.forEach { sample ->
                            val bpm = sample.beatsPerMinute.toDouble()
                            if (bpm > 30.0) {
                                if (sleepNadirHr == null || bpm < sleepNadirHr!!) {
                                    sleepNadirHr = bpm
                                }
                                sleepHrSum += bpm
                                sleepHrCount++
                            }
                        }
                    }
                    if (sleepHrCount > 0) {
                        sleepAvgHr = round((sleepHrSum / sleepHrCount) * 10.0) / 10.0
                    }
                    Log.i(TAG, "SLEEP HR STATS: samples=$sleepHrCount, avgSleepingHr=$sleepAvgHr, nadirHr=$sleepNadirHr, pkg=${targetSleepHr?.firstOrNull()?.metadata?.dataOrigin?.packageName}")
                }

                // 3. Resting Heart Rate (36h) - Prioritize Fitbit, newest record
                val rhrRecords = readRecordsSync(manager, RestingHeartRateRecord::class.java, filter36h)
                val fitbitRhr = rhrRecords?.filter { it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true) }
                val latestRhrRecord = fitbitRhr?.maxByOrNull { it.time } ?: rhrRecords?.maxByOrNull { it.time }
                val latestRhr = latestRhrRecord?.beatsPerMinute?.toDouble()
                Log.i(TAG, "RHR SYNC (36h): found=${rhrRecords?.size ?: 0}, fitbit=${fitbitRhr?.size ?: 0}, latest=$latestRhr from ${latestRhrRecord?.metadata?.dataOrigin?.packageName}")

                // 4. Heart Rate Variability (HRV RMSSD, 36h) - Nightly Average from Fitbit
                val hrvRecords = readRecordsSync(manager, HeartRateVariabilityRmssdRecord::class.java, filter36h)
                val fitbitHrv = hrvRecords?.filter { it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true) }
                val targetHrvList = if (!fitbitHrv.isNullOrEmpty()) fitbitHrv else hrvRecords
                val latestHrvRecord = targetHrvList?.maxByOrNull { it.time }
                val latestHrv = latestHrvRecord?.heartRateVariabilityMillis

                // Calculate nocturnal average HRV across all samples (Fitbit's nightly RMSSD)
                val avgHrv = if (!targetHrvList.isNullOrEmpty()) {
                    round(targetHrvList.map { it.heartRateVariabilityMillis }.average() * 10.0) / 10.0
                } else null
                Log.i(TAG, "HRV STATS: count=${targetHrvList?.size ?: 0}, latestSample=$latestHrv, nightlyAvg=$avgHrv, pkg=${targetHrvList?.firstOrNull()?.metadata?.dataOrigin?.packageName}")

                // 5. SpO2 (36h) - Prioritize Fitbit, newest record
                val spo2Records = readRecordsSync(manager, OxygenSaturationRecord::class.java, filter36h)
                val fitbitSpo2 = spo2Records?.filter { it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true) }
                val latestSpo2Record = fitbitSpo2?.maxByOrNull { it.time } ?: spo2Records?.maxByOrNull { it.time }
                val latestSpo2 = latestSpo2Record?.percentage?.value

                // 6. Continuous Daytime Heart Rate (24h)
                val hrRecords = readRecordsSync(manager, HeartRateRecord::class.java, filter24h)
                val sortedHrRecs = hrRecords?.sortedBy { it.endTime }
                sortedHrRecs?.takeLast(8)?.forEach { rec ->
                    val lastSample = rec.samples.lastOrNull()
                    Log.i(TAG, "LATEST HR REC: pkg=${rec.metadata.dataOrigin.packageName}, start=${rec.startTime}, end=${rec.endTime}, samples=${rec.samples.size}, lastSample=${lastSample?.time} @ ${lastSample?.beatsPerMinute}")
                }
                var minHr: Double? = null
                var maxHr: Double? = null
                var hrSum = 0.0
                var hrSamples = 0
                hrRecords?.forEach { rec ->
                    rec.samples.forEach { sample ->
                        val bpm = sample.beatsPerMinute.toDouble()
                        if (bpm > 30.0) {
                            if (minHr == null || bpm < minHr!!) minHr = bpm
                            if (maxHr == null || bpm > maxHr!!) maxHr = bpm
                            hrSum += bpm
                            hrSamples++
                        }
                    }
                }
                val avgHr = if (hrSamples > 0) round((hrSum / hrSamples) * 10.0) / 10.0 else null

                // 7. Total & Active Calories Burned (Today since midnight with watch priority & deduplication)
                val aggTotalCal = aggregateEnergySync(manager, filterToday, TotalCaloriesBurnedRecord.ENERGY_TOTAL)
                val calRecords = readRecordsSync(manager, TotalCaloriesBurnedRecord::class.java, filterToday)
                val totalCalories = deduplicateEnergyRecords(calRecords, aggTotalCal)

                val aggActiveCal = aggregateEnergySync(manager, filterToday, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                val activeCalRecords = readRecordsSync(manager, ActiveCaloriesBurnedRecord::class.java, filterToday)
                val activeCalories = deduplicateEnergyRecords(activeCalRecords, aggActiveCal)

                // 8. Steps (Today since midnight with watch priority & interval deduplication)
                val aggSteps = aggregateStepsSync(manager, filterToday)
                val stepRecords = readRecordsSync(manager, StepsRecord::class.java, filterToday)
                val totalSteps = deduplicateStepRecords(stepRecords, aggSteps)

                // 9. Exercise / Gym Sessions (Today since midnight)
                val exerciseRecords = readRecordsSync(manager, ExerciseSessionRecord::class.java, filterToday)
                var workoutMinutes = 0L
                val workoutTitles = mutableListOf<String>()
                exerciseRecords?.forEach { ex ->
                    val dur = ChronoUnit.MINUTES.between(ex.startTime, ex.endTime)
                    if (dur > 0) {
                        workoutMinutes += dur
                        workoutTitles.add(resolveWorkoutTitle(ex))
                    }
                    Log.i(TAG, "EX REC: title=${ex.title}, type=${ex.exerciseType}, start=${ex.startTime}, end=${ex.endTime}, durMin=$dur, pkg=${ex.metadata.dataOrigin.packageName}")
                }

                // Heart Rate Recovery (HRR) for latest workout today
                val latestExercise = exerciseRecords?.filter { ChronoUnit.MINUTES.between(it.startTime, it.endTime) >= 5 }
                    ?.maxByOrNull { it.endTime }
                var hrr1Min: Double? = null
                var hrr2Min: Double? = null
                var peakWorkoutHr: Double? = null
                var recoveryHr1Min: Double? = null
                var recoveryHr2Min: Double? = null

                latestExercise?.let { ex ->
                    val hrrWindowFilter = TimeInstantRangeFilter.Builder()
                        .setStartTime(ex.endTime.minus(5, ChronoUnit.MINUTES))
                        .setEndTime(ex.endTime.plus(12, ChronoUnit.MINUTES))
                        .build()
                    val hrrHrRecs = readRecordsSync(manager, HeartRateRecord::class.java, hrrWindowFilter)
                    val fitbitHrrRecs = hrrHrRecs?.filter { it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true) }
                    val fitbitCoversPost = fitbitHrrRecs?.any { rec ->
                        rec.samples.any { it.time.isAfter(ex.endTime.plusSeconds(45)) }
                    } == true
                    val targetHrrRecs = if (fitbitCoversPost) fitbitHrrRecs else hrrHrRecs

                    val rawHrrSamples = mutableListOf<Pair<Long, Int>>()
                    targetHrrRecs?.forEach { rec ->
                        rec.samples.forEach { s ->
                            val bpm = s.beatsPerMinute.toInt()
                            if (bpm in 35..230) {
                                rawHrrSamples.add(Pair(s.time.toEpochMilli(), bpm))
                            }
                        }
                    }
                    rawHrrSamples.sortBy { it.first }
                    val dedupHrr = mutableListOf<Pair<Long, Int>>()
                    val seenTs = HashSet<Long>()
                    for (p in rawHrrSamples) {
                        if (seenTs.add(p.first)) dedupHrr.add(p)
                    }

                    val exEndMs = ex.endTime.toEpochMilli()
                    Log.i(TAG, "HRR TRACE [latest]: ${formatHrrTrace(dedupHrr, exEndMs)}")

                    val hrrResult = WorkoutHrrCalculator.calculateHrr(
                        workoutSamples = dedupHrr,
                        postWorkoutSamples = dedupHrr,
                        startMs = ex.startTime.toEpochMilli(),
                        endMs = exEndMs,
                        restingHrBpm = latestRhr ?: 60.0,
                        postSourceLabel = if (fitbitCoversPost) "Fitbit" else "Watch"
                    )

                    if (hrrResult.drop1MinBpm > 0) {
                        peakWorkoutHr = hrrResult.peakBpm.toDouble()
                        recoveryHr1Min = (hrrResult.peakBpm - hrrResult.drop1MinBpm).toDouble()
                        hrr1Min = hrrResult.drop1MinBpm.toDouble()
                        if (hrrResult.drop2MinBpm > 0) {
                            recoveryHr2Min = (hrrResult.peakBpm - hrrResult.drop2MinBpm).toDouble()
                            hrr2Min = hrrResult.drop2MinBpm.toDouble()
                        }
                    }

                    Log.i(
                        TAG,
                        "HRR RESULTS: rating=${hrrResult.rating}, peak=${hrrResult.peakBpm}, drop1=${hrrResult.drop1MinBpm}, drop2=${hrrResult.drop2MinBpm}, peakTime=${hrrResult.peakTimeIso}, samples=${dedupHrr.size}, note=${hrrResult.clinicalNote}"
                    )
                }

                // 10. Past 7 Days History & Yesterday Recap (Strictly completed days prior to today)
                val startOf7DaysAgo = LocalDate.now(localZone).minusDays(7).atStartOfDay(localZone).toInstant()
                val filter7Days = TimeInstantRangeFilter.Builder()
                    .setStartTime(startOf7DaysAgo)
                    .setEndTime(startOfToday)
                    .build()

                val historyStepRecords = readRecordsSync(manager, StepsRecord::class.java, filter7Days)
                val historyExerciseRecords = readRecordsSync(manager, ExerciseSessionRecord::class.java, filter7Days)
                val historyActiveCalRecords = readRecordsSync(manager, ActiveCaloriesBurnedRecord::class.java, filter7Days)

                var yesterdaySteps = 0L
                var yesterdayWorkoutMins = 0L
                val yesterdayTitles = mutableListOf<String>()
                var yesterdayActiveCal = 0.0

                val dailyStepsList = mutableListOf<Long>()

                for (dayOffset in 1L..7L) {
                    val targetDate = LocalDate.now(localZone).minusDays(dayOffset)
                    val dayStepsRecs = historyStepRecords?.filter {
                        LocalDate.ofInstant(it.startTime, localZone) == targetDate
                    }
                    val daySteps = deduplicateStepRecords(dayStepsRecs, null)
                    if (daySteps > 0) {
                        dailyStepsList.add(daySteps)
                    }

                    if (dayOffset == 1L) {
                        yesterdaySteps = daySteps
                        val dayEx = historyExerciseRecords?.filter {
                            LocalDate.ofInstant(it.startTime, localZone) == targetDate
                        }
                        dayEx?.forEach { ex ->
                            val dur = ChronoUnit.MINUTES.between(ex.startTime, ex.endTime)
                            if (dur > 0) {
                                yesterdayWorkoutMins += dur
                                yesterdayTitles.add(resolveWorkoutTitle(ex))
                            }
                        }
                        val dayAc = historyActiveCalRecords?.filter {
                            LocalDate.ofInstant(it.startTime, localZone) == targetDate
                        }
                        yesterdayActiveCal = deduplicateEnergyRecords(dayAc, null)
                    }
                }

                val avgDailySteps7d = if (dailyStepsList.isNotEmpty()) {
                    dailyStepsList.average().toLong()
                } else {
                    null
                }

                val result = JSONObject().apply {
                    if (latestRhr != null) put("resting_rhr", latestRhr) else put("resting_rhr", JSONObject.NULL)
                    if (sleepNadirHr != null) put("sleep_nadir_hr", sleepNadirHr) else put("sleep_nadir_hr", JSONObject.NULL)
                    if (sleepAvgHr != null) put("sleep_avg_hr", sleepAvgHr) else put("sleep_avg_hr", JSONObject.NULL)
                    if (sleepMinutes != null) put("sleep_minutes", sleepMinutes) else put("sleep_minutes", JSONObject.NULL)
                    if (sleepStartIso != null) put("sleep_start_iso", sleepStartIso) else put("sleep_start_iso", JSONObject.NULL)
                    if (sleepEndIso != null) put("sleep_end_iso", sleepEndIso) else put("sleep_end_iso", JSONObject.NULL)
                    put("sleeping_rhr", sleepNadirHr ?: JSONObject.NULL)
                    put("min_hr", minHr ?: JSONObject.NULL)
                    put("max_hr", maxHr ?: JSONObject.NULL)
                    put("avg_hr", avgHr ?: JSONObject.NULL)
                    put("hr_sample_count", hrSamples)
                    val finalHrv = avgHrv ?: (latestHrv?.let { round(it * 10.0) / 10.0 })
                    if (finalHrv != null) put("hrv_rmssd_ms", finalHrv) else put("hrv_rmssd_ms", JSONObject.NULL)
                    wakeTimeIso?.let { put("wake_time_iso", it) }
                    wakeEpochMs?.let { put("wake_epoch_ms", it) }
                    if (totalCalories > 0) put("total_calories", totalCalories) else put("total_calories", JSONObject.NULL)
                    if (activeCalories > 0) put("active_calories", activeCalories) else put("active_calories", JSONObject.NULL)
                    put("total_steps", totalSteps)
                    put("workout_minutes", workoutMinutes)
                    if (workoutTitles.isNotEmpty()) put("workout_title", workoutTitles.joinToString(", "))
                    if (hrr1Min != null) put("hrr_1min", hrr1Min) else put("hrr_1min", JSONObject.NULL)
                    if (hrr2Min != null) put("hrr_2min", hrr2Min) else put("hrr_2min", JSONObject.NULL)
                    if (peakWorkoutHr != null) put("peak_workout_hr", peakWorkoutHr) else put("peak_workout_hr", JSONObject.NULL)
                    if (recoveryHr1Min != null) put("recovery_hr_1min", recoveryHr1Min) else put("recovery_hr_1min", JSONObject.NULL)
                    if (recoveryHr2Min != null) put("recovery_hr_2min", recoveryHr2Min) else put("recovery_hr_2min", JSONObject.NULL)
                    if (latestSpo2 != null) put("spo2", latestSpo2) else put("spo2", JSONObject.NULL)
                    put("yesterday_steps", yesterdaySteps)
                    put("yesterday_workout_minutes", yesterdayWorkoutMins)
                    if (yesterdayTitles.isNotEmpty()) put("yesterday_workout_title", yesterdayTitles.distinct().joinToString(", "))
                    if (yesterdayActiveCal > 0) put("yesterday_active_calories", yesterdayActiveCal)
                    avgDailySteps7d?.let { put("avg_daily_steps_7d", it) }
                }

                callback.onSuccess(result)

            } catch (e: Exception) {
                Log.e(TAG, "Health Connect read error", e)
                callback.onError(e.message ?: "Unknown Health Connect error")
            }
        }
    }

    private fun resolveWorkoutTitle(ex: ExerciseSessionRecord): String {
        val rawTitle = ex.title?.toString()?.trim()
        return when {
            !rawTitle.isNullOrBlank() && !rawTitle.equals("Workout", ignoreCase = true) && !rawTitle.equals("Exercise", ignoreCase = true) -> {
                when {
                    rawTitle.contains("badminton", ignoreCase = true) -> "Badminton"
                    rawTitle.contains("ellip", ignoreCase = true) -> "Elliptical"
                    rawTitle.contains("bike", ignoreCase = true) || rawTitle.contains("cycl", ignoreCase = true) -> "Bicycle"
                    rawTitle.contains("strength", ignoreCase = true) || rawTitle.contains("weight", ignoreCase = true) -> "Gym"
                    else -> rawTitle
                }
            }
            ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_BADMINTON -> "Badminton"
            ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_ELLIPTICAL -> "Elliptical"
            ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_BIKING || ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_BIKING_STATIONARY -> "Bicycle"
            ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_STRENGTH_TRAINING || ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_WEIGHTLIFTING -> "Gym"
            ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_CALISTHENICS -> "Calisthenics"
            ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING || ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING_TREADMILL -> "Running"
            ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING -> "Walking"
            ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
            ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_POOL || ex.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_OPEN_WATER -> "Swimming"
            else -> if (!rawTitle.isNullOrBlank()) rawTitle else "Workout"
        }
    }

    private fun <T : Record> readRecordsSync(
        manager: HealthConnectManager,
        recordClass: Class<T>,
        filter: TimeInstantRangeFilter
    ): List<T>? {
        var records: List<T>? = null
        val latch = CountDownLatch(1)

        try {
            val request = ReadRecordsRequestUsingFilters.Builder(recordClass)
                .setTimeRangeFilter(filter)
                .setPageSize(5000)
                .build()

            manager.readRecords(request, callbackExecutor, object : OutcomeReceiver<ReadRecordsResponse<T>, HealthConnectException> {
                override fun onResult(response: ReadRecordsResponse<T>) {
                    records = response.records
                    latch.countDown()
                }

                override fun onError(error: HealthConnectException) {
                    Log.w(TAG, "Error reading ${recordClass.simpleName}: ${error.message}")
                    latch.countDown()
                }
            })

            latch.await(4, TimeUnit.SECONDS)
        } catch (ignored: Exception) {}

        return records
    }

    private fun aggregateStepsSync(
        manager: HealthConnectManager,
        filter: TimeInstantRangeFilter
    ): Long? {
        var result: Long? = null
        val latch = CountDownLatch(1)
        try {
            val request = AggregateRecordsRequest.Builder<Long>(filter)
                .addAggregationType(StepsRecord.STEPS_COUNT_TOTAL)
                .build()

            manager.aggregate(request, callbackExecutor, object : OutcomeReceiver<AggregateRecordsResponse<Long>, HealthConnectException> {
                override fun onResult(response: AggregateRecordsResponse<Long>) {
                    result = response.get(StepsRecord.STEPS_COUNT_TOTAL)
                    Log.d(TAG, "Health Connect native steps aggregate: $result")
                    latch.countDown()
                }

                override fun onError(error: HealthConnectException) {
                    Log.w(TAG, "Health Connect steps aggregate error: ${error.message}")
                    latch.countDown()
                }
            })
            latch.await(3, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to aggregate steps", e)
        }
        return result
    }

    private fun aggregateEnergySync(
        manager: HealthConnectManager,
        filter: TimeInstantRangeFilter,
        aggregationType: AggregationType<Energy>
    ): Double? {
        var result: Double? = null
        val latch = CountDownLatch(1)
        try {
            val request = AggregateRecordsRequest.Builder<Energy>(filter)
                .addAggregationType(aggregationType)
                .build()

            manager.aggregate(request, callbackExecutor, object : OutcomeReceiver<AggregateRecordsResponse<Energy>, HealthConnectException> {
                override fun onResult(response: AggregateRecordsResponse<Energy>) {
                    val energy = response.get(aggregationType)
                    if (energy != null) {
                        val kcal = energy.inCalories / 1000.0
                        result = round(kcal * 10.0) / 10.0
                    }
                    Log.d(TAG, "Health Connect native energy aggregate: $result kcal")
                    latch.countDown()
                }

                override fun onError(error: HealthConnectException) {
                    Log.w(TAG, "Health Connect energy aggregate error: ${error.message}")
                    latch.countDown()
                }
            })
            latch.await(3, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to aggregate energy", e)
        }
        return result
    }

    fun parseTimestampToInstant(ts: String?): Instant {
        if (ts.isNullOrBlank()) return Instant.now()
        val parsed = try {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getDefault()
            }
            val date = sdf.parse(ts)
            date?.toInstant() ?: Instant.now()
        } catch (e: Exception) {
            Instant.now()
        }
        val now = Instant.now()
        return if (parsed.isAfter(now)) now else parsed
    }

    fun writeScaleData(
        massKg: Double,
        bodyFatPct: Double?,
        timestamp: Instant = Instant.now(),
        isManual: Boolean = false,
        callback: ((Boolean, String?) -> Unit)? = null
    ) {
        executor.execute {
            try {
                val success = writeScaleDataSync(massKg, bodyFatPct, timestamp, isManual)
                callback?.invoke(success, if (success) null else "Failed to write scale records to Health Connect")
            } catch (t: Throwable) {
                Log.e(TAG, "Uncaught error writing scale data", t)
                callback?.invoke(false, t.message)
            }
        }
    }

    fun writeScaleDataSync(
        massKg: Double,
        bodyFatPct: Double?,
        timestamp: Instant = Instant.now(),
        isManual: Boolean = false
    ): Boolean {
        try {
            val manager = context.getSystemService(HealthConnectManager::class.java)
            if (manager == null) {
                Log.w(TAG, "HealthConnectManager not available for writing scale data")
                return false
            }

            val now = Instant.now()
            val safeTimestamp = if (timestamp.isAfter(now)) now else timestamp
            val localZone = ZoneId.systemDefault()
            val zoneOffset = localZone.rules.getOffset(safeTimestamp)

            val device = Device.Builder()
                .setManufacturer("Xiaomi")
                .setModel("Mi Body Composition Scale 2")
                .setType(Device.DEVICE_TYPE_SCALE)
                .build()

            val epochSec = safeTimestamp.epochSecond

            val weightMeta = Metadata.Builder()
                .setRecordingMethod(
                    if (isManual) Metadata.RECORDING_METHOD_MANUAL_ENTRY
                    else Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED
                )
                .apply {
                    if (!isManual) setDevice(device)
                    setClientRecordId("tolv_weight_$epochSec")
                }
                .build()

            val weightRecord = WeightRecord.Builder(
                weightMeta,
                safeTimestamp,
                Mass.fromGrams(massKg * 1000.0)
            ).setZoneOffset(zoneOffset).build()

            val recordsToInsert = mutableListOf<Record>(weightRecord)

            if (bodyFatPct != null && bodyFatPct > 0.0) {
                val fatMeta = Metadata.Builder()
                    .setRecordingMethod(
                        if (isManual) Metadata.RECORDING_METHOD_MANUAL_ENTRY
                        else Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED
                    )
                    .apply {
                        if (!isManual) setDevice(device)
                        setClientRecordId("tolv_bodyfat_$epochSec")
                    }
                    .build()

                val fatRecord = BodyFatRecord.Builder(
                    fatMeta,
                    safeTimestamp,
                    Percentage.fromValue(bodyFatPct)
                ).setZoneOffset(zoneOffset).build()

                recordsToInsert.add(fatRecord)
            }

            var success = false
            val latch = CountDownLatch(1)
            manager.insertRecords(recordsToInsert, executor, object : OutcomeReceiver<InsertRecordsResponse, HealthConnectException> {
                override fun onResult(result: InsertRecordsResponse) {
                    Log.i(TAG, "Successfully inserted ${recordsToInsert.size} scale records into Health Connect: mass=$massKg kg, fat=$bodyFatPct% at $safeTimestamp")
                    success = true
                    latch.countDown()
                }

                override fun onError(error: HealthConnectException) {
                    Log.e(TAG, "Error inserting scale records into Health Connect: ${error.message}", error)
                    latch.countDown()
                }
            })

            latch.await(3, TimeUnit.SECONDS)
            return success
        } catch (e: Exception) {
            Log.e(TAG, "Exception writing scale data to Health Connect", e)
            return false
        }
    }

    data class ScaleHistoryItem(
        val timestamp: Instant,
        val massKg: Double,
        val bodyFatPct: Double?
    )

    fun writeScaleHistoryAsync(items: List<ScaleHistoryItem>, callback: ((Int) -> Unit)? = null) {
        executor.execute {
            try {
                val count = writeScaleHistorySync(items)
                callback?.invoke(count)
            } catch (t: Throwable) {
                Log.e(TAG, "Uncaught error in writeScaleHistoryAsync", t)
                callback?.invoke(0)
            }
        }
    }

    fun writeScaleHistorySync(items: List<ScaleHistoryItem>): Int {
        if (items.isEmpty()) return 0
        val manager = context.getSystemService(HealthConnectManager::class.java) ?: return 0
        val localZone = ZoneId.systemDefault()

        val device = Device.Builder()
            .setManufacturer("Xiaomi")
            .setModel("Mi Body Composition Scale 2")
            .setType(Device.DEVICE_TYPE_SCALE)
            .build()

        var totalInserted = 0
        val now = Instant.now()
        items.chunked(40).forEach { chunk ->
            val recordList = mutableListOf<Record>()
            for (item in chunk) {
                try {
                    val safeTimestamp = if (item.timestamp.isAfter(now)) now else item.timestamp
                    val zoneOffset = localZone.rules.getOffset(safeTimestamp)
                    val epochSec = safeTimestamp.epochSecond

                    val weightMeta = Metadata.Builder()
                        .setRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED)
                        .setDevice(device)
                        .setClientRecordId("tolv_weight_$epochSec")
                        .build()

                    val weightRecord = WeightRecord.Builder(
                        weightMeta,
                        safeTimestamp,
                        Mass.fromGrams(item.massKg * 1000.0)
                    ).setZoneOffset(zoneOffset).build()
                    recordList.add(weightRecord)

                    if (item.bodyFatPct != null && item.bodyFatPct > 0.0) {
                        val fatMeta = Metadata.Builder()
                            .setRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED)
                            .setDevice(device)
                            .setClientRecordId("tolv_bodyfat_$epochSec")
                            .build()

                        val fatRecord = BodyFatRecord.Builder(
                            fatMeta,
                            safeTimestamp,
                            Percentage.fromValue(item.bodyFatPct)
                        ).setZoneOffset(zoneOffset).build()
                        recordList.add(fatRecord)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Skipping scale history record due to build error: ${e.message}")
                }
            }

            if (recordList.isEmpty()) return@forEach

            val latch = CountDownLatch(1)
            try {
                manager.insertRecords(recordList, executor, object : OutcomeReceiver<InsertRecordsResponse, HealthConnectException> {
                    override fun onResult(result: InsertRecordsResponse) {
                        totalInserted += chunk.size
                        latch.countDown()
                    }

                    override fun onError(error: HealthConnectException) {
                        Log.e(TAG, "Failed inserting history batch: ${error.message}", error)
                        latch.countDown()
                    }
                })
                latch.await(5, TimeUnit.SECONDS)
            } catch (e: Exception) {
                Log.e(TAG, "Exception during history batch insertion", e)
            }
        }
        Log.i(TAG, "Pushed $totalInserted historical scale records to Health Connect")
        return totalInserted
    }

    private fun deduplicateStepRecords(records: List<StepsRecord>?, aggSteps: Long?): Long {
        if (records.isNullOrEmpty()) return aggSteps ?: 0L

        val packageMap = mutableMapOf<String, Long>()
        records.forEach { s ->
            val pkg = s.metadata.dataOrigin.packageName
            packageMap[pkg] = (packageMap[pkg] ?: 0L) + s.count
        }
        Log.d(TAG, "Step records by package: $packageMap, native agg: $aggSteps")

        // ZERO DUPLICATE POLICY:
        // Priority 1: Health Connect native interval-deduplicated aggregation.
        // Health Connect slices the day into non-overlapping timeline segments and resolves overlapping
        // timestamps using the system App Priority hierarchy. This guarantees ZERO duplicate steps
        // even if multiple wearables are worn simultaneously.
        if (aggSteps != null && aggSteps > 0L) {
            Log.d(TAG, "[Zero-Duplicate] Used Health Connect native timeline-deduplicated steps: $aggSteps")
            return aggSteps
        }

        // Priority 2 (Fallback if native agg unavailable):
        // Pick the single authoritative wrist wearable for the interval. NEVER sum across packages.
        val ohealthPkg = packageMap.keys.find {
            it.contains("heytap", ignoreCase = true) || it.contains("ohealth", ignoreCase = true)
        }
        val fitbitPkg = packageMap.keys.find {
            it.contains("fitbit", ignoreCase = true)
        }

        if (ohealthPkg != null && fitbitPkg != null) {
            val watchSteps = packageMap[ohealthPkg] ?: 0L
            val fitbitSteps = packageMap[fitbitPkg] ?: 0L
            val chosen = maxOf(watchSteps, fitbitSteps)
            val chosenPkg = if (chosen == fitbitSteps) fitbitPkg else ohealthPkg
            Log.d(TAG, "[Zero-Duplicate] Dual wearables fallback: selected higher single wearable ($chosenPkg): $chosen steps")
            return chosen
        }

        if (fitbitPkg != null && (packageMap[fitbitPkg] ?: 0L) > 0L) {
            val fitbitSteps = packageMap[fitbitPkg]!!
            Log.d(TAG, "[Zero-Duplicate] Selected primary Fitbit source ($fitbitPkg): $fitbitSteps steps")
            return fitbitSteps
        }

        if (ohealthPkg != null && (packageMap[ohealthPkg] ?: 0L) > 0L) {
            val watchSteps = packageMap[ohealthPkg]!!
            Log.d(TAG, "[Zero-Duplicate] Selected primary watch source ($ohealthPkg): $watchSteps steps")
            return watchSteps
        }

        // Priority 3: Max single source (prevents double-counting if phone/wearable overlap)
        val maxSource = packageMap.maxByOrNull { it.value }
        Log.d(TAG, "[Zero-Duplicate] Fallback to max single package (${maxSource?.key}): ${maxSource?.value} steps")
        return maxSource?.value ?: 0L
    }

    private fun <T : Record> deduplicateEnergyRecords(records: List<T>?, aggEnergy: Double?): Double {
        if (records.isNullOrEmpty()) return aggEnergy ?: 0.0

        val packageMap = mutableMapOf<String, Double>()
        records.forEach { rec ->
            val pkg = rec.metadata.dataOrigin.packageName
            val kcal = when (rec) {
                is TotalCaloriesBurnedRecord -> rec.energy.inCalories / 1000.0
                is ActiveCaloriesBurnedRecord -> rec.energy.inCalories / 1000.0
                else -> 0.0
            }
            packageMap[pkg] = (packageMap[pkg] ?: 0.0) + kcal
        }

        // ZERO DUPLICATE POLICY:
        // Priority 1: Native Health Connect energy aggregation with interval deduplication
        val chosenKcal = if (aggEnergy != null && aggEnergy > 0.0) {
            aggEnergy
        } else {
            // Priority 2: Single authoritative wearable (never sum across packages)
            val ohealthPkg = packageMap.keys.find {
                it.contains("heytap", ignoreCase = true) || it.contains("ohealth", ignoreCase = true)
            }
            val fitbitPkg = packageMap.keys.find {
                it.contains("fitbit", ignoreCase = true)
            }
            val wCal = ohealthPkg?.let { packageMap[it] } ?: 0.0
            val fCal = fitbitPkg?.let { packageMap[it] } ?: 0.0

            if (wCal > 0.0 || fCal > 0.0) {
                maxOf(wCal, fCal)
            } else {
                packageMap.values.maxOrNull() ?: 0.0
            }
        }

        return round(chosenKcal * 10.0) / 10.0
    }

    private fun extractWorkoutCalories(
        calRecs: List<TotalCaloriesBurnedRecord>,
        actCalRecs: List<ActiveCaloriesBurnedRecord>,
        workoutPackage: String,
        workoutStart: Instant,
        workoutEnd: Instant,
        durationMinutes: Long,
        avgHr: Int,
        userWeightKg: Double,
        userAge: Int
    ): Pair<Double, Double> {
        val availablePackages = (calRecs.map { it.metadata.dataOrigin.packageName } +
                actCalRecs.map { it.metadata.dataOrigin.packageName }).distinct()

        val targetPackage = when {
            workoutPackage.isNotBlank() && availablePackages.contains(workoutPackage) -> workoutPackage
            availablePackages.any { it.contains("heytap", ignoreCase = true) || it.contains("ohealth", ignoreCase = true) } ->
                availablePackages.first { it.contains("heytap", ignoreCase = true) || it.contains("ohealth", ignoreCase = true) }
            availablePackages.any { it.contains("fitbit", ignoreCase = true) } ->
                availablePackages.first { it.contains("fitbit", ignoreCase = true) }
            else -> availablePackages.firstOrNull() ?: ""
        }

        val pkgCalRecs = if (targetPackage.isNotBlank()) {
            calRecs.filter { it.metadata.dataOrigin.packageName == targetPackage }
        } else {
            calRecs
        }

        val pkgActRecs = if (targetPackage.isNotBlank()) {
            actCalRecs.filter { it.metadata.dataOrigin.packageName == targetPackage }
        } else {
            actCalRecs
        }

        fun resolveEnergyKcal(records: List<Record>): Double {
            if (records.isEmpty()) return 0.0

            val workoutDurationSec = ChronoUnit.SECONDS.between(workoutStart, workoutEnd).coerceAtLeast(60)
            val sessionRecord = records.firstOrNull { rec ->
                val (recStart, recEnd) = when (rec) {
                    is TotalCaloriesBurnedRecord -> Pair(rec.startTime, rec.endTime)
                    is ActiveCaloriesBurnedRecord -> Pair(rec.startTime, rec.endTime)
                    else -> Pair(Instant.EPOCH, Instant.EPOCH)
                }
                val recDurSec = ChronoUnit.SECONDS.between(recStart, recEnd)
                recStart.isBefore(workoutEnd) &&
                    recEnd.isAfter(workoutStart) &&
                    recDurSec in (workoutDurationSec * 0.70).toLong()..(workoutDurationSec * 1.20).toLong()
            }

            sessionRecord?.let { rec ->
                val energyCal = when (rec) {
                    is TotalCaloriesBurnedRecord -> rec.energy.inCalories
                    is ActiveCaloriesBurnedRecord -> rec.energy.inCalories
                    else -> 0.0
                }
                return energyCal / 1000.0
            }

            val intervals = records.mapNotNull { rec ->
                when (rec) {
                    is TotalCaloriesBurnedRecord -> Triple(rec.startTime, rec.endTime, rec.energy.inCalories / 1000.0)
                    is ActiveCaloriesBurnedRecord -> Triple(rec.startTime, rec.endTime, rec.energy.inCalories / 1000.0)
                    else -> null
                }
            }
            return sumClippedIntervals(intervals, workoutStart, workoutEnd)
        }

        var totalKcal = resolveEnergyKcal(pkgCalRecs)
        var activeKcal = resolveEnergyKcal(pkgActRecs)

        // Keytel et al. (2005) HR-based biophysical model:
        val grossRateKeytel = if (avgHr > 0) {
            ((-55.0969 + (0.6309 * avgHr) + (0.1988 * userWeightKg) + (0.2017 * userAge)) / 4.184).coerceAtLeast(2.0)
        } else {
            (userWeightKg * 0.1)
        }
        val expectedGrossKcal = grossRateKeytel * (durationMinutes.toDouble())

        // Fallback for missing/empty readings
        if (totalKcal <= 10.0) {
            totalKcal = expectedGrossKcal.coerceAtLeast(30.0)
            activeKcal = totalKcal * 0.85
        }

        // Biophysical ceiling: recreational exercise rarely exceeds 18.0 kcal/min
        val burnRate = if (durationMinutes > 0) totalKcal / durationMinutes else 0.0
        if (burnRate > 18.0) {
            Log.w(TAG, "Biophysical rate ceiling exceeded: $burnRate kcal/min > 18.0. Clamping to Keytel HR model: $expectedGrossKcal kcal")
            totalKcal = expectedGrossKcal
            if (activeKcal > totalKcal) activeKcal = totalKcal * 0.85
        }

        if (activeKcal <= 0.0 || activeKcal > totalKcal) {
            activeKcal = totalKcal * 0.85
        }

        return Pair(round(totalKcal * 10.0) / 10.0, round(activeKcal * 10.0) / 10.0)
    }

    private fun extractWorkoutDistance(
        distRecs: List<DistanceRecord>,
        targetPackage: String,
        workoutStart: Instant,
        workoutEnd: Instant
    ): Double? {
        val pkgRecs = if (targetPackage.isNotBlank()) {
            val matched = distRecs.filter { it.metadata.dataOrigin.packageName == targetPackage }
            if (matched.isNotEmpty()) matched else distRecs
        } else distRecs
        if (pkgRecs.isEmpty()) return null

        val workoutDurSec = ChronoUnit.SECONDS.between(workoutStart, workoutEnd).coerceAtLeast(60)
        val sessionRecord = pkgRecs.firstOrNull { rec ->
            val durSec = ChronoUnit.SECONDS.between(rec.startTime, rec.endTime)
            rec.startTime.isBefore(workoutEnd) &&
                rec.endTime.isAfter(workoutStart) &&
                durSec in (workoutDurSec * 0.70).toLong()..(workoutDurSec * 1.20).toLong()
        }
        sessionRecord?.let { return it.distance.inMeters }

        val totalMeters = sumClippedIntervals(
            pkgRecs.map { Triple(it.startTime, it.endTime, it.distance.inMeters) },
            workoutStart,
            workoutEnd
        )
        return if (totalMeters > 0) totalMeters else null
    }

    private fun sumClippedIntervals(
        intervals: List<Triple<Instant, Instant, Double>>,
        windowStart: Instant,
        windowEnd: Instant
    ): Double {
        var total = 0.0
        var lastEnd = windowStart
        for (item in intervals.sortedBy { it.first }) {
            val effEnd = if (item.second.isAfter(windowEnd)) windowEnd else item.second
            val effStart = maxOf(item.first, lastEnd, windowStart)
            if (effEnd.isAfter(effStart)) {
                val itemDur = ChronoUnit.MILLIS.between(item.first, item.second).coerceAtLeast(1)
                val clippedDur = ChronoUnit.MILLIS.between(effStart, effEnd).coerceAtLeast(0)
                total += item.third * (clippedDur.toDouble() / itemDur.toDouble())
                lastEnd = maxOf(lastEnd, effEnd)
            }
        }
        return total
    }

    fun fetchRecentWorkoutsAsync(days: Int = 60, callback: (List<WorkoutSessionItem>) -> Unit) {
        executor.execute {
            try {
                val manager = context.getSystemService(HealthConnectManager::class.java)
                if (manager == null) {
                    callback(emptyList())
                    return@execute
                }
                val now = Instant.now()
                val filter = TimeInstantRangeFilter.Builder()
                    .setStartTime(now.minus(days.toLong(), ChronoUnit.DAYS))
                    .setEndTime(now)
                    .build()

                val sessions = readRecordsSync(manager, ExerciseSessionRecord::class.java, filter) ?: emptyList()
                val rawList = sessions.map { ex ->
                    WorkoutSessionItem(
                        id = ex.metadata.id,
                        title = resolveWorkoutTitle(ex),
                        exerciseType = ex.exerciseType,
                        startTime = ex.startTime,
                        endTime = ex.endTime,
                        durationMinutes = ChronoUnit.MINUTES.between(ex.startTime, ex.endTime).coerceAtLeast(1),
                        packageName = ex.metadata.dataOrigin.packageName
                    )
                }.sortedByDescending { it.startTime }

                val deduped = mutableListOf<WorkoutSessionItem>()
                for (item in rawList) {
                    val isDup = deduped.any { existing ->
                        val diffSec = abs(ChronoUnit.SECONDS.between(existing.startTime, item.startTime))
                        diffSec < 300
                    }
                    if (!isDup) {
                        deduped.add(item)
                    }
                }

                callback(deduped)
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching recent workouts", e)
                callback(emptyList())
            }
        }
    }

    fun analyzeWorkoutAsync(
        title: String,
        exerciseType: Int,
        startTime: Instant,
        endTime: Instant,
        packageName: String = "",
        userWeightKg: Double = 75.0,
        userAge: Int = 35,
        userVo2Max: Double = 33.0,
        userRestingHr: Double = 60.0,
        callback: (WorkoutAnalysis?) -> Unit
    ) {
        executor.execute {
            try {
                val manager = context.getSystemService(HealthConnectManager::class.java)
                if (manager == null) {
                    callback(null)
                    return@execute
                }

                val winFilter = TimeInstantRangeFilter.Builder()
                    .setStartTime(startTime.minus(2, ChronoUnit.MINUTES))
                    .setEndTime(endTime.plus(12, ChronoUnit.MINUTES))
                    .build()

                // 1. HR records (Deduplicate OnePlus Watch vs Fitbit: single authoritative telemetry source)
                val allHrRecs = readRecordsSync(manager, HeartRateRecord::class.java, winFilter) ?: emptyList()
                val targetHrRecs = if (packageName.isNotBlank()) {
                    val matched = allHrRecs.filter { it.metadata.dataOrigin.packageName == packageName }
                    if (matched.isNotEmpty()) matched else {
                        val ohealth = allHrRecs.filter { it.metadata.dataOrigin.packageName.contains("heytap", ignoreCase = true) || it.metadata.dataOrigin.packageName.contains("ohealth", ignoreCase = true) }
                        if (ohealth.isNotEmpty()) ohealth else {
                            val fitbit = allHrRecs.filter { it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true) }
                            if (fitbit.isNotEmpty()) fitbit else allHrRecs
                        }
                    }
                } else {
                    val fitbit = allHrRecs.filter { it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true) }
                    if (fitbit.isNotEmpty()) fitbit else {
                        val ohealth = allHrRecs.filter { it.metadata.dataOrigin.packageName.contains("heytap", ignoreCase = true) || it.metadata.dataOrigin.packageName.contains("ohealth", ignoreCase = true) }
                        if (ohealth.isNotEmpty()) ohealth else allHrRecs
                    }
                }

                val allSamples = mutableListOf<Pair<Long, Int>>() // epochMs, bpm
                targetHrRecs.forEach { rec ->
                    rec.samples.forEach { s ->
                        allSamples.add(Pair(s.time.toEpochMilli(), s.beatsPerMinute.toInt()))
                    }
                }
                allSamples.sortBy { it.first }

                // Deduplicate timestamps
                val uniqueSamples = mutableListOf<Pair<Long, Int>>()
                val seen = HashSet<Long>()
                for (p in allSamples) {
                    if (seen.add(p.first)) {
                        uniqueSamples.add(p)
                    }
                }

                if (uniqueSamples.isEmpty()) {
                    callback(null)
                    return@execute
                }

                val startMs = startTime.toEpochMilli()
                val endMs = endTime.toEpochMilli()
                val inWorkoutSamples = uniqueSamples.filter { it.first in startMs..endMs }.ifEmpty { uniqueSamples }

                val bpms = inWorkoutSamples.map { it.second }
                val minHr = bpms.minOrNull() ?: 0
                val maxHr = bpms.maxOrNull() ?: 0
                val avgHr = bpms.average().roundToInt()

                val durationMinutes = ChronoUnit.MINUTES.between(startTime, endTime).coerceAtLeast(1)

                // Resample into 1-minute buckets for smooth graph
                val hrPoints = mutableListOf<HeartRatePoint>()
                var curBucketStart = startMs
                var minuteIdx = 0
                while (curBucketStart < endMs + 60000) {
                    val bucketEnd = curBucketStart + 60000
                    val inBucket = inWorkoutSamples.filter { it.first in curBucketStart until bucketEnd }
                    val bucketBpm = if (inBucket.isNotEmpty()) {
                        inBucket.map { it.second }.average().roundToInt()
                    } else if (hrPoints.isNotEmpty()) {
                        hrPoints.last().bpm
                    } else {
                        avgHr
                    }
                    hrPoints.add(HeartRatePoint(curBucketStart, bucketBpm, minuteIdx))
                    curBucketStart = bucketEnd
                    minuteIdx++
                }

                // Zones (Tanaka et al. 2001: HRmax = 208 - 0.7 * age)
                val hrMax = (208.0 - 0.7 * userAge).roundToInt()
                val z1Thresh = (hrMax * 0.60).roundToInt()
                val z2Thresh = (hrMax * 0.70).roundToInt()
                val z3Thresh = (hrMax * 0.80).roundToInt()
                val z4Thresh = (hrMax * 0.90).roundToInt()

                var z1Sec = 0.0
                var z2Sec = 0.0
                var z3Sec = 0.0
                var z4Sec = 0.0
                var z5Sec = 0.0
                var totalSec = 0.0

                for (i in 0 until inWorkoutSamples.size - 1) {
                    val s1 = inWorkoutSamples[i]
                    val s2 = inWorkoutSamples[i + 1]
                    val dt = ((s2.first - s1.first) / 1000.0).coerceIn(0.5, 10.0)
                    val midBpm = (s1.second + s2.second) / 2.0
                    totalSec += dt
                    when {
                        midBpm < z1Thresh -> z1Sec += dt
                        midBpm < z2Thresh -> z2Sec += dt
                        midBpm < z3Thresh -> z3Sec += dt
                        midBpm < z4Thresh -> z4Sec += dt
                        else -> z5Sec += dt
                    }
                }

                if (totalSec == 0.0) totalSec = (durationMinutes * 60).toDouble()
                val zones = HeartRateZones(
                    z1Minutes = (z1Sec / 60.0),
                    z1Pct = ((z1Sec / totalSec) * 100.0),
                    z2Minutes = (z2Sec / 60.0),
                    z2Pct = ((z2Sec / totalSec) * 100.0),
                    z3Minutes = (z3Sec / 60.0),
                    z3Pct = ((z3Sec / totalSec) * 100.0),
                    z4Minutes = (z4Sec / 60.0),
                    z4Pct = ((z4Sec / totalSec) * 100.0),
                    z5Minutes = (z5Sec / 60.0),
                    z5Pct = ((z5Sec / totalSec) * 100.0)
                )

                // Heart Rate Recovery (HRR) - Single-sensor smoothed median post-workout calculator
                val watchHasPost = uniqueSamples.any { it.first >= endMs + 50_000L }
                var postSourceLabel = "Watch"
                val postWorkoutSamples: List<Pair<Long, Int>> = if (watchHasPost) {
                    emptyList()
                } else {
                    val postMinMs = endMs - 5L * 60_000L
                    val postMaxMs = endMs + 12L * 60_000L
                    val fitbitRecs = allHrRecs.filter {
                        it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true)
                    }
                    val fitbitHasPost = fitbitRecs.any { rec ->
                        rec.samples.any { it.time.toEpochMilli() >= endMs + 45_000L }
                    }
                    val chosenPostRecs = if (fitbitHasPost) {
                        postSourceLabel = "Fitbit"
                        fitbitRecs
                    } else {
                        val anyPostRecs = allHrRecs.filter { rec ->
                            rec.samples.any { it.time.toEpochMilli() >= endMs + 45_000L }
                        }
                        postSourceLabel = "Sensor"
                        anyPostRecs
                    }
                    val rawPost = mutableListOf<Pair<Long, Int>>()
                    chosenPostRecs.forEach { rec ->
                        rec.samples.forEach { s ->
                            val ts = s.time.toEpochMilli()
                            val bpm = s.beatsPerMinute.toInt()
                            if (ts in postMinMs..postMaxMs && bpm in 35..230) {
                                rawPost.add(ts to bpm)
                            }
                        }
                    }
                    rawPost.sortBy { it.first }
                    val dedupPost = mutableListOf<Pair<Long, Int>>()
                    val seenPost = HashSet<Long>()
                    for (p in rawPost) {
                        if (seenPost.add(p.first)) dedupPost.add(p)
                    }
                    dedupPost
                }

                Log.i(
                    TAG,
                    "HRR TRACE [$title]: ${formatHrrTrace(if (watchHasPost) uniqueSamples else postWorkoutSamples, endMs)}"
                )
                val recovery = WorkoutHrrCalculator.calculateHrr(
                    workoutSamples = uniqueSamples,
                    postWorkoutSamples = postWorkoutSamples,
                    startMs = startMs,
                    endMs = endMs,
                    restingHrBpm = userRestingHr,
                    postSourceLabel = postSourceLabel
                )
                Log.i(
                    TAG,
                    "ANALYZE HRR [$title]: rating=${recovery.rating}, peak=${recovery.peakBpm}, drop1=${recovery.drop1MinBpm}, drop2=${recovery.drop2MinBpm}, peakTime=${recovery.peakTimeIso}, postSamples=${postWorkoutSamples.size}"
                )

                // Calories, Distance & Steps strictly scoped to exact workout [startTime, endTime]
                val sessionFilter = TimeInstantRangeFilter.Builder()
                    .setStartTime(startTime)
                    .setEndTime(endTime)
                    .build()
                val calRecs = readRecordsSync(manager, TotalCaloriesBurnedRecord::class.java, sessionFilter) ?: emptyList()
                val actCalRecs = readRecordsSync(manager, ActiveCaloriesBurnedRecord::class.java, sessionFilter) ?: emptyList()

                val (watchTotalCal, _) = extractWorkoutCalories(
                    calRecs = calRecs,
                    actCalRecs = actCalRecs,
                    workoutPackage = packageName,
                    workoutStart = startTime,
                    workoutEnd = endTime,
                    durationMinutes = durationMinutes,
                    avgHr = avgHr,
                    userWeightKg = userWeightKg,
                    userAge = userAge
                )

                // Query latest VO2max record from Health Connect (90d window) if available, fallback to profile default
                val nowInst = Instant.now()
                val vo2Filter = TimeInstantRangeFilter.Builder()
                    .setStartTime(nowInst.minus(90, ChronoUnit.DAYS))
                    .setEndTime(nowInst)
                    .build()
                val vo2Records = readRecordsSync(manager, Vo2MaxRecord::class.java, vo2Filter)
                val latestVo2 = vo2Records
                    ?.filter { it.vo2MillilitersPerMinuteKilogram in 15.0..85.0 }
                    ?.maxByOrNull { it.time }
                    ?.vo2MillilitersPerMinuteKilogram
                val effectiveVo2Max = latestVo2 ?: userVo2Max

                // Calculate energy expenditure using ACSM VO2 Reserve numerical integration over the HR curve
                val scientificBurn = BiophysicsEngine.calculateWorkoutCalories(
                    weightKg = userWeightKg,
                    age = userAge,
                    isMale = true,
                    vo2Max = effectiveVo2Max,
                    restingHr = userRestingHr,
                    hrPoints = hrPoints,
                    durationMinutes = durationMinutes,
                    avgHr = avgHr,
                    watchCaloriesKcal = watchTotalCal
                )

                val totalCal = scientificBurn.totalCaloriesKcal
                val activeCal = scientificBurn.activeCaloriesKcal
                val burnRate = scientificBurn.burnRateKcalPerMin

                val isStrengthOrGym = exerciseType == 58 ||
                    exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_STRENGTH_TRAINING ||
                    exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_WEIGHTLIFTING ||
                    exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_CALISTHENICS
                val isDistanceSport = !isStrengthOrGym && (
                    exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_BIKING ||
                    exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING ||
                    exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING_TREADMILL ||
                    exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING ||
                    exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_POOL ||
                    exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_OPEN_WATER ||
                    title.contains("bike", ignoreCase = true) ||
                    title.contains("cycl", ignoreCase = true) ||
                    title.contains("run", ignoreCase = true) ||
                    title.contains("walk", ignoreCase = true) ||
                    title.contains("hike", ignoreCase = true) ||
                    title.contains("swim", ignoreCase = true)
                )
                val totalDist = if (isDistanceSport) {
                    val distRecs = readRecordsSync(manager, DistanceRecord::class.java, sessionFilter) ?: emptyList()
                    extractWorkoutDistance(
                        distRecs = distRecs,
                        targetPackage = packageName,
                        workoutStart = startTime,
                        workoutEnd = endTime
                    )
                } else null

                val z2z3Pct = zones.z2Pct + zones.z3Pct
                val drillInsight = when {
                    zones.z4Pct >= 20.0 -> "High-intensity session with substantial time in Zone 4+."
                    z2z3Pct >= 65.0 -> "Predominantly aerobic-tempo effort (${z2z3Pct.roundToInt()}% in Z2/Z3)."
                    zones.z1Pct >= 40.0 -> "Low average cardiac strain (${zones.z1Pct.roundToInt()}% in Z1), typical of strength, mobility, or recovery work."
                    else -> "Mixed-intensity session across aerobic and threshold zones."
                }

                val analysis = WorkoutAnalysis(
                    id = "${startTime.toEpochMilli()}_$exerciseType",
                    title = title,
                    sportName = title,
                    startTime = startTime,
                    endTime = endTime,
                    durationMinutes = durationMinutes,
                    avgHrBpm = avgHr,
                    peakHrBpm = maxHr,
                    minHrBpm = minHr,
                    totalCaloriesKcal = totalCal,
                    activeCaloriesKcal = activeCal,
                    burnRateKcalPerMin = burnRate,
                    distanceMeters = if (totalDist != null && totalDist > 0) totalDist else null,
                    stepsCount = null,
                    hrPoints = hrPoints,
                    zones = zones,
                    recovery = recovery,
                    drillInsight = drillInsight,
                    packageName = packageName,
                    watchCaloriesKcal = if (watchTotalCal > 10.0) watchTotalCal else null,
                    calculationModel = scientificBurn.formula,
                    vo2MaxUsed = effectiveVo2Max
                )

                callback(analysis)
            } catch (e: Exception) {
                Log.e(TAG, "Error analyzing workout", e)
                callback(null)
            }
        }
    }

    fun fetchHeartRateSamplesAsync(
        startTime: Instant,
        endTime: Instant,
        callback: (List<Pair<Long, Int>>) -> Unit
    ) {
        executor.execute {
            try {
                val manager = context.getSystemService(HealthConnectManager::class.java)
                if (manager == null) {
                    callback(emptyList())
                    return@execute
                }

                val safeEnd = if (endTime.isAfter(startTime)) endTime else startTime.plus(1, ChronoUnit.MINUTES)
                val winFilter = TimeInstantRangeFilter.Builder()
                    .setStartTime(startTime.minus(2, ChronoUnit.MINUTES))
                    .setEndTime(safeEnd.plus(2, ChronoUnit.MINUTES))
                    .build()

                val allHrRecs = readRecordsSync(manager, HeartRateRecord::class.java, winFilter) ?: emptyList()
                val ohealth = allHrRecs.filter {
                    val pkg = it.metadata.dataOrigin.packageName
                    pkg.contains("heytap", ignoreCase = true) || pkg.contains("ohealth", ignoreCase = true)
                }
                val fitbit = allHrRecs.filter {
                    it.metadata.dataOrigin.packageName.contains("fitbit", ignoreCase = true)
                }
                val targetHrRecs = when {
                    fitbit.isNotEmpty() -> fitbit
                    ohealth.isNotEmpty() -> ohealth
                    else -> allHrRecs
                }

                val allSamples = mutableListOf<Pair<Long, Int>>()
                targetHrRecs.forEach { rec ->
                    rec.samples.forEach { s ->
                        val bpm = s.beatsPerMinute.toInt()
                        if (bpm in 35..230) {
                            allSamples.add(Pair(s.time.toEpochMilli(), bpm))
                        }
                    }
                }
                allSamples.sortBy { it.first }

                val uniqueSamples = mutableListOf<Pair<Long, Int>>()
                val seen = HashSet<Long>()
                for (p in allSamples) {
                    if (seen.add(p.first)) {
                        uniqueSamples.add(p)
                    }
                }
                callback(uniqueSamples)
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching HR samples for gym workout", e)
                callback(emptyList())
            }
        }
    }

    private fun formatHrrTrace(samples: List<Pair<Long, Int>>, endMs: Long): String {
        val entries = (-4..12).mapNotNull { m ->
            val bpm = WorkoutHrrCalculator.medianBpmInWindow(
                samples = samples,
                centerMs = endMs + m * 60_000L,
                halfWindowMs = 25_000L,
                fallbackMaxDeltaMs = 25_000L
            )
            bpm?.let { "${if (m >= 0) "+$m" else "$m"}m:$it" }
        }
        return if (entries.isEmpty()) "none" else entries.joinToString(", ")
    }
}

