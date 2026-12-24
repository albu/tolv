package app.tolv.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.HealthConnectManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import app.tolv.android.ui.AssignSharedMediaDialog
import app.tolv.android.ui.TolvDashboard
import app.tolv.android.ui.TolvTheme
import app.tolv.android.ui.TolvBottomBar
import app.tolv.android.ui.GymScreen
import app.tolv.android.ui.MainTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.Date
import java.util.Locale
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    companion object {
        var activeInstance: MainActivity? = null
        private const val TAG = "TOLV_MAIN"

        private val HEALTH_CONNECT_PERMISSIONS = arrayOf(
            "android.permission.health.READ_HEART_RATE",
            "android.permission.health.READ_RESTING_HEART_RATE",
            "android.permission.health.READ_HEART_RATE_VARIABILITY",
            "android.permission.health.READ_SLEEP",
            "android.permission.health.READ_TOTAL_CALORIES_BURNED",
            "android.permission.health.READ_ACTIVE_CALORIES_BURNED",
            "android.permission.health.READ_OXYGEN_SATURATION",
            "android.permission.health.READ_STEPS",
            "android.permission.health.READ_DISTANCE",
            "android.permission.health.READ_EXERCISE",
            "android.permission.health.READ_VO2_MAX",
            "android.permission.health.WRITE_WEIGHT",
            "android.permission.health.WRITE_BODY_FAT"
        )

        private val CORE_HEALTH_PERMISSIONS = arrayOf(
            "android.permission.health.READ_HEART_RATE",
            "android.permission.health.READ_STEPS",
            "android.permission.health.READ_EXERCISE",
            "android.permission.health.READ_SLEEP",
            "android.permission.health.WRITE_WEIGHT"
        )
    }

    private lateinit var db: DatabaseHelper
    private lateinit var gymRepo: GymRepository
    private lateinit var healthReader: HealthConnectReader
    private lateinit var bleScanner: BleScaleScanner

    // Compose State Holders
    private var activeProfile by mutableStateOf(ProfileRepository.DEFAULT_PROFILE)
    private var isProfileConfigured by mutableStateOf(true)
    private var scaleMetrics by mutableStateOf<ScientificMetrics?>(null)
    private var cardioMetrics by mutableStateOf<DynamicCardioMetrics?>(null)
    private var anthroMetrics by mutableStateOf<AnthropometricMetrics?>(null)
    private var anthroHistory by mutableStateOf<List<AnthropometricMetrics>>(emptyList())
    private var trendMassKg by mutableStateOf<Double?>(null)
    private var scanStatus by mutableStateOf("Ready")
    private var isScanning by mutableStateOf(false)
    private var historyList by mutableStateOf<List<JSONObject>>(emptyList())

    // Workout Analytics State
    private var currentTab by mutableStateOf(MainTab.BIOMETRICS)
    private var recentWorkouts by mutableStateOf<List<WorkoutSessionItem>>(emptyList())
    private var selectedWorkoutId by mutableStateOf<String?>(null)
    private var workoutAnalysis by mutableStateOf<WorkoutAnalysis?>(null)
    private var comparisonAnalysis by mutableStateOf<WorkoutAnalysis?>(null)
    private var isAnalyzingWorkout by mutableStateOf(false)

    // Gym Tracker State
    private var gymRoutines by mutableStateOf<List<GymRoutine>>(emptyList())
    private var activeGymWorkout by mutableStateOf<GymWorkout?>(null)
    private var completedGymWorkouts by mutableStateOf<List<GymWorkout>>(emptyList())
    private var customGymExercises by mutableStateOf<List<GymCustomExercise>>(emptyList())
    private var pendingSharedMedia by mutableStateOf<Pair<String, String>?>(null)
    private var syncingHrWorkoutId by mutableStateOf<Long?>(null)
    private val lastAutoBackfillAttemptMs = HashMap<Long, Long>()
    private val autoMatchCheckedNames = Collections.synchronizedSet(mutableSetOf<String>())

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val (json, summary) = BackupManager.exportToJsonString(this, db)
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(
                    this,
                    "Backup exported (${summary.measurementCount} weigh-ins, ${summary.routineCount} routines, ${summary.workoutCount} workouts)",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Log.e(TAG, "Backup export failed", e)
                Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val restoreBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val rawJson = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                    it.readText()
                } ?: throw IllegalStateException("Could not read file")
                val summary = BackupManager.restoreFromJsonString(this, db, rawJson)
                activeProfile = ProfileRepository.load(this, db.getPrimaryStoredUserName())
                isProfileConfigured = ProfileRepository.isConfigured(this)
                loadDashboardState()
                refreshGymState()
                autoAttachLibraryImages(collectAllExerciseNames(gymRoutines))
                Toast.makeText(
                    this,
                    "Restored ${summary.measurementCount} weigh-ins, ${summary.routineCount} routines, ${summary.workoutCount} workouts",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Log.e(TAG, "Backup restore failed", e)
                Toast.makeText(this, "Restore failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val blePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasBlePermissions()) {
            beginScaleScan()
        } else {
            scanStatus = "Bluetooth permission needed to scan scale"
        }
    }

    private fun hasBlePermissions(): Boolean {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasCoreHealthPermissions(): Boolean {
        return CORE_HEALTH_PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    private fun openHealthConnectSettings() {
        try {
            startActivity(
                Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS)
                    .putExtra(Intent.EXTRA_PACKAGE_NAME, packageName)
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent("android.health.connect.action.HEALTH_HOME_SETTINGS"))
            } catch (_: Exception) {
                Toast.makeText(this, "Open Health Connect in Settings to grant permissions", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val healthPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (hasCoreHealthPermissions() || grants.values.any { it }) {
            syncHealthConnect(requestPermissionsIfMissing = false)
        } else {
            scanStatus = "Grant Health Connect access, then tap Sync"
            openHealthConnectSettings()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Status bar daylight theme
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = 0xFFF8FAFC.toInt()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        db = DatabaseHelper(this)
        ProfileRepository.migrateLegacyPrefsIfNeeded(this)
        activeProfile = ProfileRepository.load(this, db.getPrimaryStoredUserName())
        isProfileConfigured = ProfileRepository.isConfigured(this)
        gymRepo = GymRepository(db)
        healthReader = HealthConnectReader(this)
        bleScanner = BleScaleScanner(this)

        loadDashboardState()
        refreshGymState()
        autoAttachLibraryImages(collectAllExerciseNames(gymRoutines))
        handleIncomingIntent(intent)

        setContent {
            TolvTheme {
                when (currentTab) {
                    MainTab.BIOMETRICS -> {
                        TolvDashboard(
                            activeProfile = activeProfile,
                            isProfileConfigured = isProfileConfigured,
                            scaleMetrics = scaleMetrics,
                            cardioMetrics = cardioMetrics,
                            anthroMetrics = anthroMetrics,
                            anthroHistory = anthroHistory,
                            completedWorkouts = completedGymWorkouts,
                            trendMassKg = trendMassKg,
                            scanStatus = scanStatus,
                            isScanning = isScanning,
                            history = historyList,
                            onWeighInClick = { startScaleScan() },
                            onSyncClick = { syncHealthConnect(requestPermissionsIfMissing = true) },
                            onStopScanClick = { stopScaleScan() },
                            onSaveProfile = { updated -> saveProfile(updated) },
                            onExportBackup = {
                                val dateTag = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                exportBackupLauncher.launch("tolv-backup-$dateTag.json")
                            },
                            onRestoreBackup = {
                                restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            onSaveTape = { w, n, h -> saveTape(w, n, h) },
                            onSaveManual = { w, imp -> saveManual(w, imp) },
                            onDeleteMeasurement = { id ->
                                db.deleteMeasurement(id)
                                loadDashboardState()
                            },
                            bottomBar = {
                                TolvBottomBar(
                                    currentTab = currentTab,
                                    onTabSelected = { currentTab = it },
                                    hasActiveGymWorkout = activeGymWorkout != null
                                )
                            }
                        )
                    }
                    MainTab.WORKOUTS -> {
                        GymScreen(
                            routines = gymRoutines,
                            activeWorkout = activeGymWorkout,
                            completedWorkouts = completedGymWorkouts,
                            customExercises = customGymExercises,
                            biometrics = buildBiometricsSnapshot(),
                            syncingHrWorkoutId = syncingHrWorkoutId,
                            watchWorkouts = recentWorkouts,
                            workoutAnalysis = workoutAnalysis,
                            comparisonAnalysis = comparisonAnalysis,
                            isAnalyzingWorkout = isAnalyzingWorkout,
                            onSelectWatchWorkout = { selectAndAnalyzeWorkout(it) },
                            onSelectComparison = { selectComparisonWorkout(it) },
                            onAnalyzeCustom = { t, et, s, e -> analyzeCustomWorkout(t, et, s, e) },
                            onClearAnalysis = {
                                selectedWorkoutId = null
                                workoutAnalysis = null
                                comparisonAnalysis = null
                            },
                            onStartWorkout = { routineId, customName, rotationOverrides ->
                                gymRepo.startWorkout(routineId, customName, rotationOverrides)
                                refreshGymState()
                            },
                            onSaveRoutine = { existingId, name, desc, exercises ->
                                gymRepo.saveRoutine(existingId, name, desc, exercises)
                                refreshGymState()
                                autoAttachLibraryImages(
                                    exercises.flatMap { ex -> listOf(ex.name) + ex.alternatives.map { it.name } }
                                )
                            },
                            onDeleteRoutine = { routineId ->
                                gymRepo.deleteRoutine(routineId)
                                refreshGymState()
                            },
                            onImportRoutines = { requests ->
                                gymRepo.importRoutines(requests)
                                refreshGymState()
                                autoAttachLibraryImages(
                                    requests.flatMap { req ->
                                        req.exercises.flatMap { ex -> listOf(ex.name) + ex.alternatives.map { it.name } }
                                    }
                                )
                            },
                            onUpsertCustomExercise = { existingId, name, mediaPath, mediaMime, notes ->
                                val (_, oldPath) = gymRepo.upsertCustomExercise(
                                    existingId = existingId,
                                    name = name,
                                    mediaPath = mediaPath,
                                    mediaMime = mediaMime,
                                    notes = notes
                                )
                                if (oldPath != null) {
                                    GymExerciseMediaHelper.deleteMediaFile(oldPath)
                                }
                                refreshGymState()
                            },
                            onSyncWorkoutHr = { workout, onComplete ->
                                syncWorkoutHrFromHealthConnect(workout, onComplete)
                            },
                            onUpdateSet = { setId, weightKg, reps, durationSec, completed ->
                                gymRepo.updateSet(setId, weightKg, reps, durationSec, completed)
                                refreshGymState()
                            },
                            onUpdateAllSetsWeight = { weId, weightKg ->
                                gymRepo.updateAllSetsWeight(weId, weightKg)
                                refreshGymState()
                            },
                            onCompleteAllSets = { weId ->
                                gymRepo.completeAllSets(weId)
                                refreshGymState()
                            },
                            onSwapWorkoutExercise = { weId, nextOpt ->
                                gymRepo.swapWorkoutExerciseOption(weId, nextOpt)
                                refreshGymState()
                            },
                            onAddSet = { weId ->
                                gymRepo.addSet(weId)
                                refreshGymState()
                            },
                            onDeleteSet = { setId ->
                                gymRepo.deleteSet(setId)
                                refreshGymState()
                            },
                            onAddExerciseToWorkout = { name, targetSets, repsMin, repsMax, durationSec, restSec, trackingMode ->
                                activeGymWorkout?.let { w ->
                                    gymRepo.addExerciseToWorkout(
                                        workoutId = w.id,
                                        name = name,
                                        targetSets = targetSets,
                                        targetRepsMin = repsMin,
                                        targetRepsMax = repsMax,
                                        targetDurationSec = durationSec,
                                        restSeconds = restSec,
                                        trackingMode = trackingMode
                                    )
                                    refreshGymState()
                                }
                            },
                            onRemoveExerciseFromWorkout = { weId ->
                                gymRepo.removeExerciseFromWorkout(weId)
                                refreshGymState()
                            },
                            onUpdateWorkoutExerciseNote = { weId, note ->
                                gymRepo.updateWorkoutExerciseNote(weId, note)
                                refreshGymState()
                            },
                            onFinishWorkout = { notes, updateRoutineWeights ->
                                val saved = activeGymWorkout?.let { w ->
                                    gymRepo.finishWorkout(w.id, notes)
                                }
                                if (saved != null && updateRoutineWeights && saved.routineId != null) {
                                    val weightUpdates = GymRoutineWeightSync.computeUpdates(saved)
                                    if (weightUpdates.isNotEmpty()) {
                                        gymRepo.updateRoutinePlannedWeights(saved.routineId, weightUpdates)
                                    }
                                }
                                refreshGymState()
                                if (saved != null) {
                                    syncWorkoutHrFromHealthConnect(saved)
                                }
                                saved
                            },
                            onDiscardWorkout = {
                                activeGymWorkout?.let { w ->
                                    gymRepo.discardWorkout(w.id)
                                    refreshGymState()
                                }
                            },
                            onDeleteWorkout = { workoutId ->
                                gymRepo.deleteWorkout(workoutId)
                                refreshGymState()
                            },
                            bottomBar = {
                                TolvBottomBar(
                                    currentTab = currentTab,
                                    onTabSelected = { currentTab = it },
                                    hasActiveGymWorkout = activeGymWorkout != null
                                )
                            }
                        )
                    }
                }

                pendingSharedMedia?.let { (savedPath, savedMime) ->
                    val suggestedNames = remember(activeGymWorkout, gymRoutines, customGymExercises) {
                        val combined = mutableListOf<String>()
                        activeGymWorkout?.exercises?.forEach { combined.add(it.name) }
                        gymRoutines.forEach { r ->
                            r.exercises.forEach { ex ->
                                combined.add(ex.name)
                                ex.alternatives.forEach { alt -> combined.add(alt.name) }
                            }
                        }
                        customGymExercises.forEach { combined.add(it.name) }
                        combined
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinctBy { it.lowercase() }
                    }
                    AssignSharedMediaDialog(
                        mediaPath = savedPath,
                        suggestedNames = suggestedNames,
                        onAssign = { targetName ->
                            val cleanTarget = targetName.trim()
                            if (cleanTarget.isNotEmpty()) {
                                val existing = customGymExercises.firstOrNull {
                                    it.normalizedName == cleanTarget.lowercase()
                                }
                                val (_, oldPath) = gymRepo.upsertCustomExercise(
                                    existingId = existing?.id,
                                    name = cleanTarget,
                                    mediaPath = savedPath,
                                    mediaMime = savedMime,
                                    notes = existing?.notes
                                )
                                if (oldPath != null && oldPath != savedPath) {
                                    GymExerciseMediaHelper.deleteMediaFile(oldPath)
                                }
                                pendingSharedMedia = null
                                refreshGymState()
                                Toast.makeText(this@MainActivity, "Attached visual to $cleanTarget", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDismiss = {
                            GymExerciseMediaHelper.deleteMediaFile(savedPath)
                            pendingSharedMedia = null
                        }
                    )
                }
            }
        }

        // Trigger background initial checks
        syncHealthConnect()
    }

    private fun loadDashboardState() {
        val latest = db.getLatestMeasurement(activeProfile.name)
        if (latest != null) {
            val mass = latest.optDouble("mass_kg", 0.0)
            val imp = latest.optInt("impedance_ohm", 420)
            scaleMetrics = BiophysicsEngine.calculate(activeProfile, mass, imp)
            trendMassKg = if (latest.has("trend_mass_kg")) latest.optDouble("trend_mass_kg") else null
        } else {
            scaleMetrics = null
            trendMassKg = null
        }

        val cardio = db.getLatestCardio()
        if (cardio != null) {
            val rhr = if (cardio.has("resting_hr") && !cardio.isNull("resting_hr")) cardio.optDouble("resting_hr") else null
            val minHr = if (cardio.has("min_hr") && !cardio.isNull("min_hr")) cardio.optDouble("min_hr") else null
            val sleepNadir = if (cardio.has("sleep_nadir_hr") && !cardio.isNull("sleep_nadir_hr")) cardio.optDouble("sleep_nadir_hr") else null
            val sleepAvg = if (cardio.has("sleep_avg_hr") && !cardio.isNull("sleep_avg_hr")) cardio.optDouble("sleep_avg_hr") else null
            val sleepMinutes = if (cardio.has("sleep_minutes") && !cardio.isNull("sleep_minutes")) cardio.optLong("sleep_minutes") else null
            val sleepStartIso = if (cardio.has("sleep_start_time") && !cardio.isNull("sleep_start_time")) cardio.optString("sleep_start_time") else null
            val sleepEndIso = if (cardio.has("sleep_end_time") && !cardio.isNull("sleep_end_time")) cardio.optString("sleep_end_time") else null
            val hrv = if (cardio.has("hrv_rmssd") && !cardio.isNull("hrv_rmssd")) cardio.optDouble("hrv_rmssd") else null
            val totalCal = if (cardio.has("total_calories") && !cardio.isNull("total_calories")) cardio.optDouble("total_calories") else null
            val activeCal = if (cardio.has("active_calories") && !cardio.isNull("active_calories")) cardio.optDouble("active_calories") else null
            val steps = if (cardio.has("steps") && !cardio.isNull("steps")) cardio.optLong("steps") else null
            val workoutMins = if (cardio.has("workout_minutes") && !cardio.isNull("workout_minutes")) cardio.optLong("workout_minutes") else null
            val workoutTitle = if (cardio.has("workout_title") && !cardio.isNull("workout_title")) cardio.optString("workout_title") else null
            val spo2 = if (cardio.has("spo2") && !cardio.isNull("spo2")) cardio.optDouble("spo2") else null

            val weight = scaleMetrics?.massKg ?: defaultFallbackWeightKg()
            val ffm = scaleMetrics?.fatFreeMassKg ?: (weight * (if (activeProfile.isMale) 0.78 else 0.70))
            val defaultImp = if (activeProfile.isMale) 420 else 500
            val imp = scaleMetrics?.impedanceOhm ?: defaultImp

            val ySteps = if (cardio.has("yesterday_steps") && !cardio.isNull("yesterday_steps")) cardio.optLong("yesterday_steps") else null
            val yCal = if (cardio.has("yesterday_calories") && !cardio.isNull("yesterday_calories")) cardio.optDouble("yesterday_calories") else null
            val yWorkoutMins = if (cardio.has("yesterday_workout_minutes") && !cardio.isNull("yesterday_workout_minutes")) cardio.optLong("yesterday_workout_minutes") else null
            val yWorkoutTitle = if (cardio.has("yesterday_workout_title") && !cardio.isNull("yesterday_workout_title")) cardio.optString("yesterday_workout_title") else null
            val avgSteps7d = if (cardio.has("avg_daily_steps_7d") && !cardio.isNull("avg_daily_steps_7d")) cardio.optLong("avg_daily_steps_7d") else null
            val avgBurn7d = if (cardio.has("avg_daily_burn_7d") && !cardio.isNull("avg_daily_burn_7d")) cardio.optDouble("avg_daily_burn_7d") else null

            cardioMetrics = BiophysicsEngine.calculateCardio(
                ffmKg = ffm,
                weightKg = weight,
                impedanceOhm = imp,
                rhrBpm = rhr,
                sleepingRhr = sleepNadir ?: minHr,
                sleepAvgHr = sleepAvg,
                sleepMinutes = sleepMinutes,
                sleepStartTimeIso = sleepStartIso,
                sleepEndTimeIso = sleepEndIso,
                hrvRmssd = hrv,
                calories = totalCal,
                activeCalories = activeCal,
                steps = steps,
                workoutMinutes = workoutMins,
                workoutTitle = workoutTitle,
                spo2 = spo2,
                wakeEpochMs = null,
                isMale = activeProfile.isMale,
                heightCm = activeProfile.heightCm,
                yesterdaySteps = ySteps,
                yesterdayCalories = yCal,
                yesterdayWorkoutMinutes = yWorkoutMins,
                yesterdayWorkoutTitle = yWorkoutTitle,
                avgDailySteps7d = avgSteps7d,
                avgDailyBurn7d = avgBurn7d
            )
        } else {
            cardioMetrics = null
        }

        val anthroArr = db.getAnthropometricHistory(activeProfile.name, 30)
        val parsedAnthro = mutableListOf<AnthropometricMetrics>()
        for (i in 0 until anthroArr.length()) {
            val obj = anthroArr.getJSONObject(i)
            val w = obj.optDouble("waist_cm", 0.0)
            val n = obj.optDouble("neck_cm", 0.0)
            if (w > 0.0 && n > 0.0) {
                val h = if (obj.has("hip_cm") && !obj.isNull("hip_cm")) obj.optDouble("hip_cm") else null
                val ts = obj.optString("timestamp")
                parsedAnthro.add(BiophysicsEngine.calculateAnthropometrics(activeProfile, w, n, h, ts))
            }
        }
        anthroHistory = parsedAnthro
        anthroMetrics = parsedAnthro.firstOrNull()

        val rawHistory = db.getMeasurementHistory(activeProfile.name, 120)
        val list = mutableListOf<JSONObject>()
        for (i in 0 until rawHistory.length()) {
            list.add(rawHistory.getJSONObject(i))
        }
        historyList = list
    }

    private fun refreshGymState() {
        gymRoutines = gymRepo.getRoutines()
        activeGymWorkout = gymRepo.getActiveWorkout()
        completedGymWorkouts = gymRepo.getCompletedWorkouts()
        customGymExercises = gymRepo.getCustomExercises()
    }

    private fun collectAllExerciseNames(routines: List<GymRoutine>): List<String> {
        return routines.flatMap { r ->
            r.exercises.flatMap { ex -> ex.allOptions().map { it.name } }
        }
    }

    private fun autoAttachLibraryImages(exerciseNames: Collection<String>) {
        val uniqueByNorm = LinkedHashMap<String, String>()
        for (raw in exerciseNames) {
            val clean = raw.trim()
            if (clean.isEmpty()) continue
            val norm = clean.lowercase(Locale.US)
            if (!autoMatchCheckedNames.contains(norm)) {
                uniqueByNorm.putIfAbsent(norm, clean)
            }
        }
        if (uniqueByNorm.isEmpty()) return

        lifecycleScope.launch(Dispatchers.IO) {
            val existingNorms = gymRepo.getCustomExercises()
                .map { it.normalizedName.lowercase(Locale.US) }
                .toSet()
            val pending = uniqueByNorm.filterKeys { it !in existingNorms }
            if (pending.isEmpty()) {
                autoMatchCheckedNames.addAll(uniqueByNorm.keys)
                return@launch
            }

            val entries = ExerciseImageLibrary.getEntries(applicationContext)
            if (entries.isEmpty()) return@launch

            var changed = false
            for ((norm, displayName) in pending) {
                autoMatchCheckedNames.add(norm)
                val match = ExerciseImageLibrary.findAutoMatch(entries, displayName) ?: continue
                val saved = GymExerciseMediaHelper.saveLibraryImage(applicationContext, match.exercise.id, 0)
                if (saved != null) {
                    gymRepo.upsertCustomExercise(
                        existingId = null,
                        name = displayName,
                        mediaPath = saved.first,
                        mediaMime = saved.second,
                        notes = null
                    )
                    changed = true
                } else {
                    // Network download failed; allow retry later in session
                    autoMatchCheckedNames.remove(norm)
                }
            }
            if (changed) {
                withContext(Dispatchers.Main) {
                    refreshGymState()
                }
            }
        }
    }

    private fun syncWorkoutHrFromHealthConnect(
        workout: GymWorkout,
        onComplete: ((String) -> Unit)? = null
    ) {
        syncingHrWorkoutId = workout.id
        val start = Instant.ofEpochMilli(workout.startedAt)
        val end = Instant.ofEpochMilli(workout.finishedAt ?: System.currentTimeMillis())

        healthReader.fetchHeartRateSamplesAsync(start, end) { samples ->
            val result = GymHrSync.correlateWorkoutHeartRate(workout, samples)
            if (result.sampleCount > 0) {
                gymRepo.saveWorkoutHr(workout.id, result)
            }
            runOnUiThread {
                if (syncingHrWorkoutId == workout.id) {
                    syncingHrWorkoutId = null
                }
                if (result.sampleCount > 0) {
                    refreshGymState()
                    val msg = "Synced HR: avg ${result.workoutAvgHrBpm ?: "—"} / max ${result.workoutMaxHrBpm ?: "—"} bpm (${result.setMatches.size} sets)"
                    onComplete?.invoke(msg)
                } else {
                    onComplete?.invoke("No Health Connect HR data for this time yet — try again after watch syncs")
                }
            }
        }
    }

    private fun buildBiometricsSnapshot(): BiometricsSnapshot {
        val zoneId = ZoneId.systemDefault()
        val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
        val cardioItems = recentWorkouts.take(3).map { w ->
            val d = w.startTime.atZone(zoneId).format(dateFmt)
            "$d: ${w.title} (${w.durationMinutes}m)"
        }
        return BiometricsSnapshot(
            userName = activeProfile.name,
            age = activeProfile.age,
            heightCm = activeProfile.heightCm,
            isMale = activeProfile.isMale,
            latestWeightKg = scaleMetrics?.massKg,
            trendWeightKg = trendMassKg,
            bodyFatPct = scaleMetrics?.bodyFatPct,
            ffmKg = scaleMetrics?.fatFreeMassKg,
            smmKg = scaleMetrics?.skeletalMuscleMassKg,
            waistCm = anthroMetrics?.waistCm,
            restingHrBpm = cardioMetrics?.restingHeartRateBpm,
            hrvRmssdMs = cardioMetrics?.hrvRmssdMs,
            sleepMinutes = cardioMetrics?.sleepMinutes,
            sleepNadirHr = cardioMetrics?.sleepingHeartRateBpm,
            avgDailySteps7d = cardioMetrics?.avgDailySteps7d,
            recentCardioSummary = cardioItems
        )
    }

    private fun startScaleScan() {
        val missing = buildList {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.BLUETOOTH_SCAN)
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
        if (missing.isNotEmpty()) {
            blePermissionLauncher.launch(missing.toTypedArray())
            return
        }
        beginScaleScan()
    }

    private fun beginScaleScan() {
        val initialSig = scaleMetrics?.let {
            "${(it.massKg * 10).toInt()}_${it.impedanceOhm}"
        }
        isScanning = true
        scanStatus = "Scanning... step on scale"

        bleScanner.startScan(object : BleScaleScanner.ScaleScanListener {
            override fun onScanStarted() {
                runOnUiThread {
                    isScanning = true
                    scanStatus = "Scanning... step on scale"
                }
            }

            override fun onReadingReceived(reading: ScaleReading) {
                runOnUiThread {
                    if (BiophysicsEngine.isWithinProfileWeightRange(activeProfile, reading.weightKg)) {
                        scanStatus = "Live: ${String.format("%.1f", reading.weightKg)} kg"
                    } else {
                        scanStatus = "Ignored: ${String.format("%.1f", reading.weightKg)} kg (outside range)"
                    }
                }
            }

            override fun onReadingLocked(reading: ScaleReading) {
                runOnUiThread {
                    isScanning = false
                    if (!BiophysicsEngine.isWithinProfileWeightRange(activeProfile, reading.weightKg)) {
                        Log.w(TAG, "Ignoring locked scale reading ${reading.weightKg} kg (outside profile range ${activeProfile.minWeightKg}-${activeProfile.maxWeightKg} kg)")
                        scanStatus = "Ignored ${String.format("%.1f", reading.weightKg)} kg (outside range)"
                        bleScanner.stopScan("Ignored out-of-range weight")
                        return@runOnUiThread
                    }

                    val matched = activeProfile
                    val hasRealImp = reading.hasImpedance && reading.impedanceOhm != null

                    // If bioimpedance was measured, use exact ohm. If not (e.g. socks on or quick weigh-in),
                    // carry forward previous real impedance to avoid inventing fake body fat metrics!
                    val imp = if (hasRealImp) {
                        reading.impedanceOhm!!
                    } else {
                        val prevImp = db.getLatestMeasurement(matched.name)?.optInt("impedance_ohm", 0)
                        if (prevImp != null && prevImp in 150..1500) prevImp else (if (matched.isMale) 436 else 500)
                    }

                    val m = BiophysicsEngine.calculate(matched, reading.weightKg, imp)
                    db.insertMeasurement(m, reading.timestamp, hasRealImpedance = hasRealImp)
                    val readingInstant = healthReader.parseTimestampToInstant(reading.timestamp)

                    // Only sync body fat to Health Connect if actually measured via bioimpedance!
                    val bodyFatToSync = if (hasRealImp) m.bodyFatPct else null
                    healthReader.writeScaleData(m.massKg, bodyFatToSync, readingInstant)

                    loadDashboardState()
                    val statusText = if (hasRealImp) {
                        "Measurement locked (${String.format("%.1f", m.massKg)} kg • ${String.format("%.1f", m.bodyFatPct)}%)"
                    } else {
                        "Measurement locked (${String.format("%.1f", m.massKg)} kg)"
                    }
                    scanStatus = statusText
                    bleScanner.stopScan("Measurement locked")
                    syncHealthConnect()
                }
            }

            override fun onScanStopped(reason: String) {
                runOnUiThread {
                    isScanning = false
                    if (reason != "Measurement locked") {
                        scanStatus = "Ready"
                    }
                }
            }

            override fun onError(error: String) {
                runOnUiThread {
                    isScanning = false
                    scanStatus = error
                }
            }
        }, initialSig)
    }

    private fun stopScaleScan() {
        bleScanner.stopScan("User cancelled")
        isScanning = false
        scanStatus = "Ready"
    }

    private fun syncHealthConnect(requestPermissionsIfMissing: Boolean = false) {
        if (!hasCoreHealthPermissions()) {
            if (requestPermissionsIfMissing) {
                val missing = HEALTH_CONNECT_PERMISSIONS.filter {
                    checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isNotEmpty()) {
                    healthPermissionLauncher.launch(missing.toTypedArray())
                    return
                }
            } else {
                return
            }
        }
        if (!isScanning) scanStatus = "Reading Health Connect..."

        // Export all clinical measurement history for active profile to Health Connect
        val historyArr = db.getMeasurementHistory(activeProfile.name, 500)
        val historyItems = mutableListOf<HealthConnectReader.ScaleHistoryItem>()
        for (i in 0 until historyArr.length()) {
            val obj = historyArr.getJSONObject(i)
            val mass = obj.optDouble("mass_kg", 0.0)
            val fat = if (obj.has("body_fat_pct") && !obj.isNull("body_fat_pct")) obj.optDouble("body_fat_pct", 0.0) else null
            val tsStr = obj.optString("timestamp", "")
            if (mass > 0.0 && tsStr.isNotEmpty()) {
                val instant = healthReader.parseTimestampToInstant(tsStr)
                historyItems.add(HealthConnectReader.ScaleHistoryItem(instant, mass, if (fat != null && fat > 0.0) fat else null))
            }
        }
        if (historyItems.isNotEmpty()) {
            healthReader.writeScaleHistoryAsync(historyItems) { count ->
                Log.i(TAG, "Pushed $count historical weigh-ins to Health Connect for ${activeProfile.name}")
            }
        }
        healthReader.fetchLatestCardio(object : HealthConnectReader.HealthConnectCallback {
            override fun onSuccess(cardioData: JSONObject) {
                runOnUiThread {
                    try {
                        val rhr = if (cardioData.has("resting_rhr") && !cardioData.isNull("resting_rhr")) cardioData.optDouble("resting_rhr") else null
                        val sleepNadir = if (cardioData.has("sleep_nadir_hr") && !cardioData.isNull("sleep_nadir_hr")) cardioData.optDouble("sleep_nadir_hr") else null
                        val sleepAvg = if (cardioData.has("sleep_avg_hr") && !cardioData.isNull("sleep_avg_hr")) cardioData.optDouble("sleep_avg_hr") else null
                        val sleepMinutes = if (cardioData.has("sleep_minutes") && !cardioData.isNull("sleep_minutes")) cardioData.optLong("sleep_minutes") else null
                        val sleepStartIso = if (cardioData.has("sleep_start_iso") && !cardioData.isNull("sleep_start_iso")) cardioData.optString("sleep_start_iso") else null
                        val sleepEndIso = if (cardioData.has("sleep_end_iso") && !cardioData.isNull("sleep_end_iso")) cardioData.optString("sleep_end_iso") else null
                        val minHr = if (cardioData.has("min_hr") && !cardioData.isNull("min_hr")) cardioData.optDouble("min_hr") else null
                        val maxHr = if (cardioData.has("max_hr") && !cardioData.isNull("max_hr")) cardioData.optDouble("max_hr") else null
                        val hrv = if (cardioData.has("hrv_rmssd_ms") && !cardioData.isNull("hrv_rmssd_ms")) cardioData.optDouble("hrv_rmssd_ms") else null
                        val activeCal = if (cardioData.has("active_calories") && !cardioData.isNull("active_calories")) cardioData.optDouble("active_calories") else null
                        val calories = if (cardioData.has("total_calories") && !cardioData.isNull("total_calories")) cardioData.optDouble("total_calories") else null
                        val steps = cardioData.optLong("total_steps", 0L)
                        val workoutMins = if (cardioData.has("workout_minutes")) cardioData.optLong("workout_minutes") else null
                        val workoutTitle = if (cardioData.has("workout_title")) cardioData.optString("workout_title") else null
                        val spo2 = if (cardioData.has("spo2") && !cardioData.isNull("spo2")) cardioData.optDouble("spo2") else null

                        val weight = scaleMetrics?.massKg ?: defaultFallbackWeightKg()
                        val defaultFfm = weight * (if (activeProfile.isMale) 0.78 else 0.70)
                        val defaultImp = if (activeProfile.isMale) 420 else 500
                        val ffm = scaleMetrics?.fatFreeMassKg ?: defaultFfm
                        val imp = scaleMetrics?.impedanceOhm ?: defaultImp

                        val ySteps = if (cardioData.has("yesterday_steps") && !cardioData.isNull("yesterday_steps")) cardioData.optLong("yesterday_steps") else null
                        val yCal = if (cardioData.has("yesterday_active_calories") && !cardioData.isNull("yesterday_active_calories")) cardioData.optDouble("yesterday_active_calories") else null
                        val yWorkoutMins = if (cardioData.has("yesterday_workout_minutes") && !cardioData.isNull("yesterday_workout_minutes")) cardioData.optLong("yesterday_workout_minutes") else null
                        val yWorkoutTitle = if (cardioData.has("yesterday_workout_title") && !cardioData.isNull("yesterday_workout_title")) cardioData.optString("yesterday_workout_title") else null
                        val avgSteps7d = if (cardioData.has("avg_daily_steps_7d") && !cardioData.isNull("avg_daily_steps_7d")) cardioData.optLong("avg_daily_steps_7d") else null

                        val dyn = BiophysicsEngine.calculateCardio(
                            ffmKg = ffm,
                            weightKg = weight,
                            impedanceOhm = imp,
                            rhrBpm = rhr,
                            sleepingRhr = sleepNadir ?: minHr,
                            sleepAvgHr = sleepAvg,
                            sleepMinutes = sleepMinutes,
                            sleepStartTimeIso = sleepStartIso,
                            sleepEndTimeIso = sleepEndIso,
                            hrvRmssd = hrv,
                            calories = calories,
                            activeCalories = activeCal,
                            steps = steps,
                            workoutMinutes = workoutMins,
                            workoutTitle = workoutTitle,
                            spo2 = spo2,
                            wakeEpochMs = null,
                            isMale = activeProfile.isMale,
                            heightCm = activeProfile.heightCm,
                            yesterdaySteps = ySteps,
                            yesterdayCalories = yCal,
                            yesterdayWorkoutMinutes = yWorkoutMins,
                            yesterdayWorkoutTitle = yWorkoutTitle,
                            avgDailySteps7d = avgSteps7d,
                            avgDailyBurn7d = null
                        )

                        db.insertCardio(
                            rhr = rhr,
                            minHr = minHr,
                            maxHr = maxHr,
                            calories = dyn.totalCaloriesKcal ?: (calories ?: 0.0),
                            steps = steps,
                            spo2 = spo2 ?: 0.0,
                            dynamicBmr = dyn.dynamicBmrKcal,
                            hydrationStatus = dyn.hydrationStatus,
                            ecgTimestamp = null,
                            ecgPath = null,
                            hrvRmssd = hrv,
                            activeCalories = activeCal,
                            wakeTimestamp = null,
                            fluidDeficitMl = null,
                            calibratedFatPct = null,
                            workoutMinutes = workoutMins,
                            workoutTitle = workoutTitle,
                            stepsCalories = dyn.stepsCaloriesKcal,
                            yesterdaySteps = dyn.yesterdaySteps,
                            yesterdayCalories = dyn.yesterdayCaloriesKcal,
                            yesterdayWorkoutMinutes = dyn.yesterdayWorkoutMinutes,
                            yesterdayWorkoutTitle = dyn.yesterdayWorkoutTitle,
                            avgDailySteps7d = dyn.avgDailySteps7d,
                            avgDailyBurn7d = dyn.avgDailyBurn7dKcal,
                            sleepMinutes = sleepMinutes,
                            sleepStartTime = sleepStartIso,
                            sleepEndTime = sleepEndIso,
                            sleepNadirHr = sleepNadir,
                            sleepAvgHr = sleepAvg
                        )

                        loadDashboardState()
                        if (!isScanning) {
                            scanStatus = "Wearables & Health Connect synced"
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error committing cardio", e)
                    }
                }
            }

            override fun onError(error: String) {
                runOnUiThread {
                    if (!isScanning) scanStatus = "Health Connect: $error"
                }
            }
        })

        loadRecentWorkouts(autoSelectFirst = false)
    }

    private fun loadRecentWorkouts(autoSelectFirst: Boolean = false) {
        healthReader.fetchRecentWorkoutsAsync(days = 60) { list ->
            Log.i(TAG, "TOLV_WORKOUTS: fetched ${list.size} sessions")
            runOnUiThread {
                recentWorkouts = list
                autoBackfillRecentGuidedHr()
                if (autoSelectFirst && list.isNotEmpty() && workoutAnalysis == null) {
                    selectAndAnalyzeWorkout(list.first())
                }
            }
        }
    }

    private fun autoBackfillRecentGuidedHr() {
        val now = System.currentTimeMillis()
        val cutoff = now - 48L * 3600L * 1000L
        val retryThrottleMs = 5L * 60_000L
        for (w in completedGymWorkouts) {
            val endAt = w.finishedAt ?: w.startedAt
            if (endAt < cutoff) continue
            val lastAttempt = lastAutoBackfillAttemptMs[w.id] ?: 0L
            if (now - lastAttempt < retryThrottleMs) continue

            val missingWorkoutHr = w.avgHrBpm == null && w.maxHrBpm == null
            val hasMissingSetHrAfterEarlySync = w.hrSyncedAt != null &&
                w.hrSyncedAt < endAt + 20L * 60_000L &&
                w.exercises.any { ex ->
                    ex.sets.any { it.completed && it.completedAt != null && it.avgHrBpm == null && it.peakHrBpm == null }
                }

            if (missingWorkoutHr || hasMissingSetHrAfterEarlySync) {
                lastAutoBackfillAttemptMs[w.id] = now
                syncWorkoutHrFromHealthConnect(w)
            }
        }
    }

    private fun selectAndAnalyzeWorkout(item: WorkoutSessionItem) {
        selectedWorkoutId = item.id
        isAnalyzingWorkout = true
        comparisonAnalysis = null
        val weight = scaleMetrics?.massKg ?: defaultFallbackWeightKg()
        healthReader.analyzeWorkoutAsync(
            title = item.title,
            exerciseType = item.exerciseType,
            startTime = item.startTime,
            endTime = item.endTime,
            packageName = item.packageName,
            userWeightKg = weight,
            userAge = activeProfile.age,
            userVo2Max = activeProfile.vo2Max,
            userRestingHr = cardioMetrics?.restingHeartRateBpm ?: activeProfile.restingHr
        ) { result ->
            runOnUiThread {
                workoutAnalysis = result
                isAnalyzingWorkout = false

                // Auto-select best candidate for comparison:
                // Priority 1: same sport prior to this session
                // Priority 2: most recent prior workout
                val priorSessions = recentWorkouts.filter { it.id != item.id && it.startTime.isBefore(item.startTime) }
                val candidate = priorSessions.firstOrNull { it.title.equals(item.title, ignoreCase = true) }
                    ?: priorSessions.firstOrNull()

                if (candidate != null) {
                    selectComparisonWorkout(candidate)
                }
            }
        }
    }

    private fun selectComparisonWorkout(item: WorkoutSessionItem) {
        val weight = scaleMetrics?.massKg ?: defaultFallbackWeightKg()
        healthReader.analyzeWorkoutAsync(
            title = item.title,
            exerciseType = item.exerciseType,
            startTime = item.startTime,
            endTime = item.endTime,
            packageName = item.packageName,
            userWeightKg = weight,
            userAge = activeProfile.age,
            userVo2Max = activeProfile.vo2Max,
            userRestingHr = cardioMetrics?.restingHeartRateBpm ?: activeProfile.restingHr
        ) { compResult ->
            runOnUiThread {
                comparisonAnalysis = compResult
            }
        }
    }

    private fun analyzeCustomWorkout(title: String, exerciseType: Int, startTime: Instant, endTime: Instant) {
        selectedWorkoutId = null
        isAnalyzingWorkout = true
        val weight = scaleMetrics?.massKg ?: defaultFallbackWeightKg()
        healthReader.analyzeWorkoutAsync(
            title = title,
            exerciseType = exerciseType,
            startTime = startTime,
            endTime = endTime,
            userWeightKg = weight,
            userAge = activeProfile.age,
            userVo2Max = activeProfile.vo2Max,
            userRestingHr = cardioMetrics?.restingHeartRateBpm ?: activeProfile.restingHr
        ) { result ->
            runOnUiThread {
                workoutAnalysis = result
                isAnalyzingWorkout = false
            }
        }
    }

    private fun defaultFallbackWeightKg(): Double {
        return ((activeProfile.minWeightKg + activeProfile.maxWeightKg) / 2.0).coerceIn(45.0, 140.0)
    }

    private fun saveProfile(updated: UserProfile) {
        if (updated.name != activeProfile.name) {
            db.migrateUserName(activeProfile.name, updated.name)
        }
        ProfileRepository.save(this, updated)
        activeProfile = updated
        isProfileConfigured = true
        db.recalculateForProfile(updated)
        loadDashboardState()
    }

    private fun saveTape(waistCm: Double, neckCm: Double, hipCm: Double?) {
        val m = BiophysicsEngine.calculateAnthropometrics(activeProfile, waistCm, neckCm, hipCm)
        db.insertAnthropometrics(m)
        loadDashboardState()
    }

    private fun saveManual(weightKg: Double, impedanceOhm: Int?) {
        val hasRealImp = impedanceOhm != null && impedanceOhm in 150..1500
        val imp = if (hasRealImp) {
            impedanceOhm!!
        } else {
            val prevImp = db.getLatestMeasurement(activeProfile.name)?.optInt("impedance_ohm", 0)
            if (prevImp != null && prevImp in 150..1500) prevImp else (if (activeProfile.isMale) 436 else 500)
        }
        val m = BiophysicsEngine.calculate(activeProfile, weightKg, imp)
        db.insertMeasurement(m, null, hasRealImpedance = hasRealImp)
        healthReader.writeScaleData(m.massKg, if (hasRealImp) m.bodyFatPct else null, isManual = true)
        loadDashboardState()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_SEND) return
        val mime = incoming.type ?: ""
        if (!mime.startsWith("image/", ignoreCase = true)) return
        val uri = incoming.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        incoming.action = null
        if (uri == null) return

        val saved = GymExerciseMediaHelper.saveImageFromUri(this, uri)
        if (saved != null) {
            pendingSharedMedia?.first?.let { GymExerciseMediaHelper.deleteMediaFile(it) }
            pendingSharedMedia = saved
            currentTab = MainTab.WORKOUTS
        } else {
            Toast.makeText(this, "Could not load shared image/GIF", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        activeInstance = this
        loadDashboardState()
        refreshGymState()
        autoBackfillRecentGuidedHr()
    }

    override fun onPause() {
        super.onPause()
        if (activeInstance == this) {
            activeInstance = null
        }
        bleScanner.stopScan("Activity paused")
    }

    override fun onStop() {
        super.onStop()
        bleScanner.stopScan("Activity backgrounded")
    }

    fun refreshFromBackground() {
        loadDashboardState()
    }

    override fun onDestroy() {
        super.onDestroy()
        bleScanner.stopScan("Activity destroyed")
        db.close()
    }
}
