package app.tolv.android

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DatabaseHelper(context: Context) : SQLiteOpenHelper(migrateLegacyDatabaseIfNeeded(context), DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val TAG = "TOLV_DB"
        internal const val DATABASE_NAME = "tolv.db"
        internal const val LEGACY_DATABASE_NAME = "fatguy.db"
        private const val DATABASE_VERSION = 1

        private fun migrateLegacyDatabaseIfNeeded(context: Context): Context {
            try {
                val migrated = migrateLegacyDatabaseFiles(
                    legacyDb = context.getDatabasePath(LEGACY_DATABASE_NAME),
                    targetDb = context.getDatabasePath(DATABASE_NAME)
                )
                if (migrated) {
                    Log.i(TAG, "Migrated legacy database $LEGACY_DATABASE_NAME -> $DATABASE_NAME")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed migrating legacy database $LEGACY_DATABASE_NAME -> $DATABASE_NAME", e)
            }
            return context
        }

        internal fun migrateLegacyDatabaseFiles(legacyDb: File, targetDb: File): Boolean {
            if (!legacyDb.exists() || targetDb.exists()) return false
            targetDb.parentFile?.mkdirs()

            fun moveFile(src: File, dst: File): Boolean {
                if (!src.exists()) return false
                if (src.renameTo(dst)) return true
                return try {
                    src.copyTo(dst, overwrite = false)
                    src.delete()
                    true
                } catch (_: Exception) {
                    false
                }
            }

            if (!moveFile(legacyDb, targetDb)) return false

            for (suffix in listOf("-wal", "-shm", "-journal")) {
                val legacySidecar = File(legacyDb.path + suffix)
                val targetSidecar = File(targetDb.path + suffix)
                if (legacySidecar.exists() && !targetSidecar.exists()) {
                    moveFile(legacySidecar, targetSidecar)
                }
            }
            return true
        }
    }

    init {
        try {
            cleanupDuplicates()
            ensureMeasurementColumns()
            ensureCardioColumns()
            ensureAnthropometricTable()
            ensureGymTables()
        } catch (ignored: Exception) {}
    }

    private fun ensureMeasurementColumns() {
        try {
            writableDatabase.execSQL("ALTER TABLE clinical_measurements ADD COLUMN has_real_impedance INTEGER DEFAULT 1;")
        } catch (ignored: Exception) {}
    }

    @Synchronized
    fun getPrimaryStoredUserName(): String? {
        try {
            readableDatabase.rawQuery(
                "SELECT user_name FROM clinical_measurements GROUP BY user_name ORDER BY COUNT(*) DESC, MAX(id) DESC LIMIT 1",
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
            ensureAnthropometricTable()
            readableDatabase.rawQuery(
                "SELECT user_name FROM anthropometric_records GROUP BY user_name ORDER BY COUNT(*) DESC, MAX(id) DESC LIMIT 1",
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error finding primary stored user name", e)
        }
        return null
    }

    @Synchronized
    fun migrateUserName(oldName: String, newName: String) {
        if (oldName == newName || oldName.isBlank() || newName.isBlank()) return
        try {
            val db = writableDatabase
            val cv = ContentValues().apply { put("user_name", newName) }
            db.update("clinical_measurements", cv, "user_name = ?", arrayOf(oldName))
            ensureAnthropometricTable()
            db.update("anthropometric_records", cv, "user_name = ?", arrayOf(oldName))
        } catch (e: Exception) {
            Log.e(TAG, "Error migrating user_name from $oldName to $newName", e)
        }
    }

    @Synchronized
    fun recalculateForProfile(profile: UserProfile) {
        recalculateMeasurementsForProfile(profile)
        recalculateAnthropometricsForProfile(profile)
    }

    private fun ensureAnthropometricTable() {
        try {
            writableDatabase.execSQL("""
                CREATE TABLE IF NOT EXISTS anthropometric_records (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    timestamp TEXT NOT NULL,
                    user_name TEXT NOT NULL,
                    waist_cm REAL NOT NULL,
                    neck_cm REAL NOT NULL,
                    hip_cm REAL,
                    navy_body_fat_pct REAL NOT NULL,
                    whtr REAL NOT NULL,
                    whtr_target_waist_cm REAL NOT NULL,
                    whtr_classification TEXT NOT NULL,
                    bri REAL NOT NULL
                );
            """.trimIndent())
        } catch (ignored: Exception) {}
    }

    fun ensureGymTables(db: SQLiteDatabase = writableDatabase) {
        try {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS gym_routines (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    description TEXT,
                    revision INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                );
            """.trimIndent())

            db.execSQL("""
                CREATE TABLE IF NOT EXISTS gym_routine_exercises (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    routine_id INTEGER NOT NULL,
                    order_index INTEGER NOT NULL,
                    name TEXT NOT NULL,
                    target_sets INTEGER NOT NULL DEFAULT 3,
                    target_reps_min INTEGER,
                    target_reps_max INTEGER,
                    target_duration_sec INTEGER,
                    rest_seconds INTEGER NOT NULL DEFAULT 90,
                    notes TEXT,
                    tracking_mode TEXT,
                    target_weight_kg REAL
                );
            """.trimIndent())

            db.execSQL("""
                CREATE TABLE IF NOT EXISTS gym_workouts (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    routine_id INTEGER,
                    name TEXT NOT NULL,
                    started_at INTEGER NOT NULL,
                    finished_at INTEGER,
                    duration_sec INTEGER,
                    notes TEXT,
                    avg_hr_bpm INTEGER,
                    max_hr_bpm INTEGER,
                    hr_synced_at INTEGER
                );
            """.trimIndent())

            db.execSQL("""
                CREATE TABLE IF NOT EXISTS gym_workout_exercises (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    workout_id INTEGER NOT NULL,
                    order_index INTEGER NOT NULL,
                    name TEXT NOT NULL,
                    target_sets INTEGER NOT NULL DEFAULT 3,
                    target_reps_min INTEGER,
                    target_reps_max INTEGER,
                    target_duration_sec INTEGER,
                    rest_seconds INTEGER NOT NULL DEFAULT 90,
                    routine_note TEXT,
                    note TEXT,
                    tracking_mode TEXT,
                    target_weight_kg REAL
                );
            """.trimIndent())

            db.execSQL("""
                CREATE TABLE IF NOT EXISTS gym_workout_sets (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    workout_exercise_id INTEGER NOT NULL,
                    set_number INTEGER NOT NULL,
                    weight_kg REAL,
                    reps INTEGER,
                    duration_sec INTEGER,
                    completed INTEGER NOT NULL DEFAULT 0,
                    completed_at INTEGER,
                    avg_hr_bpm INTEGER,
                    peak_hr_bpm INTEGER
                );
            """.trimIndent())

            db.execSQL("""
                CREATE TABLE IF NOT EXISTS gym_exercises (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    normalized_name TEXT NOT NULL UNIQUE,
                    media_path TEXT,
                    media_mime TEXT,
                    notes TEXT,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                );
            """.trimIndent())

            val alterStatements = listOf(
                "ALTER TABLE gym_workout_sets ADD COLUMN completed_at INTEGER;",
                "ALTER TABLE gym_workout_sets ADD COLUMN avg_hr_bpm INTEGER;",
                "ALTER TABLE gym_workout_sets ADD COLUMN peak_hr_bpm INTEGER;",
                "ALTER TABLE gym_workouts ADD COLUMN avg_hr_bpm INTEGER;",
                "ALTER TABLE gym_workouts ADD COLUMN max_hr_bpm INTEGER;",
                "ALTER TABLE gym_workouts ADD COLUMN hr_synced_at INTEGER;",
                "ALTER TABLE gym_routine_exercises ADD COLUMN tracking_mode TEXT;",
                "ALTER TABLE gym_workout_exercises ADD COLUMN tracking_mode TEXT;",
                "ALTER TABLE gym_routine_exercises ADD COLUMN target_weight_kg REAL;",
                "ALTER TABLE gym_workout_exercises ADD COLUMN target_weight_kg REAL;",
                "ALTER TABLE gym_routine_exercises ADD COLUMN alternatives_json TEXT;"
            )
            for (stmt in alterStatements) {
                try {
                    db.execSQL(stmt)
                } catch (_: Exception) {
                    // Column already exists
                }
            }

            db.execSQL("CREATE INDEX IF NOT EXISTS idx_gym_routine_ex ON gym_routine_exercises(routine_id, order_index);")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_gym_workout_ex ON gym_workout_exercises(workout_id, order_index);")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_gym_workout_sets ON gym_workout_sets(workout_exercise_id, set_number);")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_gym_exercises_norm ON gym_exercises(normalized_name);")
        } catch (e: Exception) {
            Log.e(TAG, "Error ensuring gym tables", e)
        }
    }

    private fun ensureCardioColumns() {
        val cols = listOf(
            "hrv_rmssd REAL",
            "active_calories REAL",
            "wake_timestamp TEXT",
            "fluid_deficit_ml REAL",
            "calibrated_fat_pct REAL",
            "workout_minutes INTEGER",
            "workout_title TEXT",
            "steps_calories REAL",
            "yesterday_steps INTEGER",
            "yesterday_calories REAL",
            "yesterday_workout_minutes INTEGER",
            "yesterday_workout_title TEXT",
            "avg_daily_steps_7d INTEGER",
            "avg_daily_burn_7d REAL",
            "sleep_minutes INTEGER",
            "sleep_start_time TEXT",
            "sleep_end_time TEXT",
            "sleep_nadir_hr REAL",
            "sleep_avg_hr REAL"
        )
        for (col in cols) {
            try {
                writableDatabase.execSQL("ALTER TABLE cardio_records ADD COLUMN $col;")
            } catch (ignored: Exception) {}
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE clinical_measurements (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp TEXT NOT NULL,
                user_name TEXT NOT NULL,
                mass_kg REAL NOT NULL,
                impedance_ohm INTEGER NOT NULL,
                resistance_index REAL NOT NULL,
                fat_free_mass_kg REAL NOT NULL,
                ffm_ci_lower_kg REAL NOT NULL,
                ffm_ci_upper_kg REAL NOT NULL,
                fat_mass_kg REAL NOT NULL,
                body_fat_pct REAL NOT NULL,
                fat_pct_ci_lower REAL NOT NULL,
                fat_pct_ci_upper REAL NOT NULL,
                skeletal_muscle_mass_kg REAL NOT NULL,
                skeletal_muscle_index REAL NOT NULL,
                bmi REAL NOT NULL,
                ffmi_raw REAL NOT NULL,
                ffmi_normalized REAL NOT NULL,
                ffmi_classification TEXT NOT NULL,
                total_body_water_liters REAL NOT NULL,
                hydration_pct REAL NOT NULL,
                resting_energy_expenditure_kcal REAL NOT NULL,
                tdee_sedentary_kcal REAL NOT NULL,
                tdee_moderately_active_kcal REAL NOT NULL,
                target_mass_at_20_pct_fat REAL NOT NULL,
                target_mass_at_18_pct_fat REAL NOT NULL,
                target_mass_at_15_pct_fat REAL NOT NULL
            );
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE cardio_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp TEXT NOT NULL,
                resting_hr REAL,
                min_hr REAL,
                max_hr REAL,
                total_calories REAL,
                steps INTEGER,
                spo2 REAL,
                dynamic_bmr REAL,
                hydration_status TEXT,
                ecg_timestamp TEXT,
                ecg_image_path TEXT
            );
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE anthropometric_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp TEXT NOT NULL,
                user_name TEXT NOT NULL,
                waist_cm REAL NOT NULL,
                neck_cm REAL NOT NULL,
                hip_cm REAL,
                navy_body_fat_pct REAL NOT NULL,
                whtr REAL NOT NULL,
                whtr_target_waist_cm REAL NOT NULL,
                whtr_classification TEXT NOT NULL,
                bri REAL NOT NULL
            );
        """.trimIndent())

        ensureGymTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    @Synchronized
    fun cleanupDuplicates() {
        try {
            writableDatabase.execSQL("""
                DELETE FROM clinical_measurements 
                WHERE id NOT IN (
                    SELECT MAX(id) 
                    FROM clinical_measurements 
                    GROUP BY user_name, timestamp
                );
            """.trimIndent())
            Log.i(TAG, "Successfully deduplicated clinical measurements.")
        } catch (e: Exception) {
            Log.e(TAG, "Error deduplicating measurements", e)
        }
    }

    @Synchronized
    fun recalculateMeasurementsForProfile(profile: UserProfile) {
        try {
            val db = writableDatabase
            val cursor = db.rawQuery(
                "SELECT id, mass_kg, impedance_ohm FROM clinical_measurements WHERE user_name = ?",
                arrayOf(profile.name)
            )
            val updates = mutableListOf<Pair<Long, ScientificMetrics>>()
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val massKg = c.getDouble(1)
                    val impedance = c.getInt(2)
                    updates.add(Pair(id, BiophysicsEngine.calculate(profile, massKg, impedance)))
                }
            }
            if (updates.isEmpty()) return

            db.beginTransaction()
            try {
                for ((id, m) in updates) {
                    val cv = ContentValues().apply {
                        put("resistance_index", m.resistanceIndex)
                        put("fat_free_mass_kg", m.fatFreeMassKg)
                        put("ffm_ci_lower_kg", m.ffmCiLowerKg)
                        put("ffm_ci_upper_kg", m.ffmCiUpperKg)
                        put("fat_mass_kg", m.fatMassKg)
                        put("body_fat_pct", m.bodyFatPct)
                        put("fat_pct_ci_lower", m.fatPctCiLower)
                        put("fat_pct_ci_upper", m.fatPctCiUpper)
                        put("skeletal_muscle_mass_kg", m.skeletalMuscleMassKg)
                        put("skeletal_muscle_index", m.skeletalMuscleIndex)
                        put("bmi", m.bmi)
                        put("ffmi_raw", m.ffmiRaw)
                        put("ffmi_normalized", m.ffmiNormalized)
                        put("ffmi_classification", m.ffmiClassification)
                        put("total_body_water_liters", m.totalBodyWaterLiters)
                        put("hydration_pct", m.hydrationPct)
                        put("resting_energy_expenditure_kcal", m.restingEnergyExpenditureKcal)
                        put("tdee_sedentary_kcal", m.tdeeSedentaryKcal)
                        put("tdee_moderately_active_kcal", m.tdeeModeratelyActiveKcal)
                        put("target_mass_at_20_pct_fat", m.targetMassAt20PctFat)
                        put("target_mass_at_18_pct_fat", m.targetMassAt18PctFat)
                        put("target_mass_at_15_pct_fat", m.targetMassAt15PctFat)
                    }
                    db.update("clinical_measurements", cv, "id = ?", arrayOf(id.toString()))
                }
                db.setTransactionSuccessful()
                Log.i(TAG, "Recalculated ${updates.size} measurements for profile ${profile.name}.")
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error recalculating measurements", e)
        }
    }

    @Synchronized
    fun insertMeasurement(m: ScientificMetrics, customTimestamp: String?, hasRealImpedance: Boolean = true): Long {
        if (m.massKg !in 20.0..300.0) {
            Log.e(TAG, "Refusing to insert out-of-bounds mass: ${m.massKg} kg")
            return -1L
        }

        val timestamp = customTimestamp ?: SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        // Check if identical or close measurement was already recorded recently for this user (10-minute debounce)
        val checkQuery = "SELECT id, timestamp, mass_kg FROM clinical_measurements WHERE user_name = ? ORDER BY id DESC LIMIT 1"
        try {
            readableDatabase.rawQuery(checkQuery, arrayOf(m.userName)).use { cursor ->
                if (cursor.moveToFirst()) {
                    val lastId = cursor.getLong(0)
                    val lastTs = cursor.getString(1)
                    val lastMass = cursor.getDouble(2)
                    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    val timeDiffMs = try {
                        val t1 = sdf.parse(timestamp)?.time ?: 0L
                        val t2 = sdf.parse(lastTs)?.time ?: 0L
                        Math.abs(t1 - t2)
                    } catch (e: Exception) { Long.MAX_VALUE }

                    if (lastTs == timestamp || (Math.abs(lastMass - m.massKg) < 0.15 && timeDiffMs < 10 * 60 * 1000L)) {
                        Log.i(TAG, "Duplicate reading ($lastMass kg at $lastTs) within debounce window, skipping insert.")
                        return lastId
                    }
                }
            }
        } catch (ignored: Exception) {}

        val cv = ContentValues().apply {
            put("timestamp", timestamp)
            put("user_name", m.userName)
            put("mass_kg", m.massKg)
            put("has_real_impedance", if (hasRealImpedance) 1 else 0)
            put("impedance_ohm", m.impedanceOhm)
            put("resistance_index", m.resistanceIndex)
            put("fat_free_mass_kg", m.fatFreeMassKg)
            put("ffm_ci_lower_kg", m.ffmCiLowerKg)
            put("ffm_ci_upper_kg", m.ffmCiUpperKg)
            put("fat_mass_kg", m.fatMassKg)
            put("body_fat_pct", m.bodyFatPct)
            put("fat_pct_ci_lower", m.fatPctCiLower)
            put("fat_pct_ci_upper", m.fatPctCiUpper)
            put("skeletal_muscle_mass_kg", m.skeletalMuscleMassKg)
            put("skeletal_muscle_index", m.skeletalMuscleIndex)
            put("bmi", m.bmi)
            put("ffmi_raw", m.ffmiRaw)
            put("ffmi_normalized", m.ffmiNormalized)
            put("ffmi_classification", m.ffmiClassification)
            put("total_body_water_liters", m.totalBodyWaterLiters)
            put("hydration_pct", m.hydrationPct)
            put("resting_energy_expenditure_kcal", m.restingEnergyExpenditureKcal)
            put("tdee_sedentary_kcal", m.tdeeSedentaryKcal)
            put("tdee_moderately_active_kcal", m.tdeeModeratelyActiveKcal)
            put("target_mass_at_20_pct_fat", m.targetMassAt20PctFat)
            put("target_mass_at_18_pct_fat", m.targetMassAt18PctFat)
            put("target_mass_at_15_pct_fat", m.targetMassAt15PctFat)
        }
        return writableDatabase.insert("clinical_measurements", null, cv)
    }

    @Synchronized
    fun deleteMeasurement(id: Long): Boolean {
        return try {
            val count = writableDatabase.delete("clinical_measurements", "id = ?", arrayOf(id.toString()))
            Log.i(TAG, "Deleted measurement id=$id (count=$count)")
            count > 0
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting measurement $id", e)
            false
        }
    }

    @Synchronized
    fun insertCardio(
        rhr: Double?, minHr: Double?, maxHr: Double?,
        calories: Double, steps: Long, spo2: Double,
        dynamicBmr: Double, hydrationStatus: String,
        ecgTimestamp: String?, ecgPath: String?,
        hrvRmssd: Double? = null,
        activeCalories: Double? = null,
        wakeTimestamp: String? = null,
        fluidDeficitMl: Double? = null,
        calibratedFatPct: Double? = null,
        workoutMinutes: Long? = null,
        workoutTitle: String? = null,
        stepsCalories: Double? = null,
        yesterdaySteps: Long? = null,
        yesterdayCalories: Double? = null,
        yesterdayWorkoutMinutes: Long? = null,
        yesterdayWorkoutTitle: String? = null,
        avgDailySteps7d: Long? = null,
        avgDailyBurn7d: Double? = null,
        sleepMinutes: Long? = null,
        sleepStartTime: String? = null,
        sleepEndTime: String? = null,
        sleepNadirHr: Double? = null,
        sleepAvgHr: Double? = null
    ): Long {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val cv = ContentValues().apply {
            put("timestamp", timestamp)
            if (rhr != null) put("resting_hr", rhr) else putNull("resting_hr")
            if (minHr != null) put("min_hr", minHr) else putNull("min_hr")
            if (maxHr != null) put("max_hr", maxHr) else putNull("max_hr")
            put("total_calories", calories)
            put("steps", steps)
            put("spo2", spo2)
            put("dynamic_bmr", dynamicBmr)
            put("hydration_status", hydrationStatus)
            put("ecg_timestamp", ecgTimestamp)
            put("ecg_image_path", ecgPath)
            hrvRmssd?.let { put("hrv_rmssd", it) }
            activeCalories?.let { put("active_calories", it) }
            wakeTimestamp?.let { put("wake_timestamp", it) }
            fluidDeficitMl?.let { put("fluid_deficit_ml", it) }
            calibratedFatPct?.let { put("calibrated_fat_pct", it) }
            workoutMinutes?.let { put("workout_minutes", it) }
            workoutTitle?.let { put("workout_title", it) }
            stepsCalories?.let { put("steps_calories", it) }
            yesterdaySteps?.let { put("yesterday_steps", it) }
            yesterdayCalories?.let { put("yesterday_calories", it) }
            yesterdayWorkoutMinutes?.let { put("yesterday_workout_minutes", it) }
            yesterdayWorkoutTitle?.let { put("yesterday_workout_title", it) }
            avgDailySteps7d?.let { put("avg_daily_steps_7d", it) }
            avgDailyBurn7d?.let { put("avg_daily_burn_7d", it) }
            sleepMinutes?.let { put("sleep_minutes", it) }
            sleepStartTime?.let { put("sleep_start_time", it) }
            sleepEndTime?.let { put("sleep_end_time", it) }
            sleepNadirHr?.let { put("sleep_nadir_hr", it) }
            sleepAvgHr?.let { put("sleep_avg_hr", it) }
        }
        return writableDatabase.insert("cardio_records", null, cv)
    }

    @Synchronized
    fun getLatestMeasurement(userName: String): JSONObject? {
        val history = getMeasurementHistory(userName, 120)
        return if (history.length() > 0) history.getJSONObject(0) else null
    }

    @Synchronized
    fun getMeasurementHistory(userName: String, limit: Int): JSONArray {
        cleanupDuplicates()
        val query = "SELECT * FROM clinical_measurements WHERE user_name = ? ORDER BY id DESC LIMIT ?"
        val rawList = mutableListOf<JSONObject>()
        readableDatabase.rawQuery(query, arrayOf(userName, limit.toString())).use { cursor ->
            while (cursor.moveToNext()) {
                rawList.add(cursorToJson(cursor))
            }
        }

        val dateGroups = mutableMapOf<String, MutableList<JSONObject>>()
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        for (item in rawList) {
            val ts = item.optString("timestamp", "")
            val hour = try {
                if (ts.length >= 13) ts.substring(11, 13).toInt() else 12
            } catch (e: Exception) { 12 }

            val isFasted = hour in 5..12
            item.put("is_fasted", isFasted)
            item.put("period_label", when {
                hour in 5..12 -> "Morning ☀️"
                hour in 0..4 -> "Late Night 🌙"
                else -> "Evening 🌙"
            })

            val rawDate = if (ts.length >= 10) ts.substring(0, 10) else "unknown"
            val logicalDate = if (hour in 0..4) {
                try {
                    val d = sdf.parse(rawDate)
                    if (d != null) sdf.format(Date(d.time - 24 * 3600 * 1000)) else rawDate
                } catch (e: Exception) { rawDate }
            } else {
                rawDate
            }
            item.put("logical_date", logicalDate)
            dateGroups.getOrPut(logicalDate) { mutableListOf() }.add(item)
        }

        val canonicalIds = mutableSetOf<Long>()
        for ((_, items) in dateGroups) {
            val fasted = items.filter { it.optBoolean("is_fasted", false) }
            val candidatePool = if (fasted.isNotEmpty()) fasted else items
            // Prefer readings with real measured bioimpedance over unmeasured/fallback weigh-ins
            val withRealImp = candidatePool.filter { it.optInt("has_real_impedance", 1) == 1 }
            val pool = if (withRealImp.isNotEmpty()) withRealImp else candidatePool
            val canonical = pool.maxByOrNull { it.optString("timestamp", "") } ?: pool.first()
            canonicalIds.add(canonical.optLong("id", -1L))
        }

        for (item in rawList) {
            val isCanonical = canonicalIds.contains(item.optLong("id", -1L))
            item.put("is_canonical", isCanonical)
        }

        val canonicalChronological = rawList
            .filter { it.optBoolean("is_canonical", false) }
            .sortedBy { it.optString("timestamp", "") }
        var ewmaTrend: Double? = null
        var ewmaImpedance: Double? = null
        val trendByDate = mutableMapOf<String, Double>()
        val trendImpByDate = mutableMapOf<String, Double>()
        for (c in canonicalChronological) {
            val mass = c.optDouble("mass_kg", 0.0)
            val imp = c.optDouble("impedance_ohm", 0.0)
            val date = c.optString("logical_date", "")
            if (mass > 0) {
                val prev = ewmaTrend
                val next = if (prev == null) mass else (0.15 * mass + 0.85 * prev)
                ewmaTrend = next
                trendByDate[date] = Math.round(next * 10.0) / 10.0
            }
            if (imp > 100.0) {
                val prevImp = ewmaImpedance
                val nextImp = if (prevImp == null) imp else (0.15 * imp + 0.85 * prevImp)
                ewmaImpedance = nextImp
                trendImpByDate[date] = Math.round(nextImp * 10.0) / 10.0
            }
        }

        for (item in rawList) {
            val date = item.optString("logical_date", "")
            val mass = item.optDouble("mass_kg", 0.0)
            val trend = trendByDate[date] ?: (ewmaTrend?.let { Math.round(it * 10.0) / 10.0 } ?: mass)
            val trendImp = trendImpByDate[date] ?: (ewmaImpedance?.let { Math.round(it * 10.0) / 10.0 } ?: item.optDouble("impedance_ohm", 0.0))
            item.put("trend_mass_kg", trend)
            item.put("trend_impedance_ohm", trendImp)

            val fluidShift = if (mass > 0 && trend > 0) Math.round((mass - trend) * 10.0) / 10.0 else 0.0
            item.put("fluid_shift_kg", fluidShift)
        }

        val arr = JSONArray()
        rawList.forEach { arr.put(it) }
        return arr
    }

    @Synchronized
    fun getLatestCardio(maxAgeHours: Long = 36): JSONObject? {
        val query = "SELECT * FROM cardio_records ORDER BY id DESC LIMIT 1"
        return readableDatabase.rawQuery(query, null).use { cursor ->
            if (cursor.moveToFirst()) {
                val json = cursorToJson(cursor)
                val tsStr = json.optString("timestamp", "")
                if (tsStr.isNotEmpty()) {
                    try {
                        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                        val date = sdf.parse(tsStr)
                        if (date != null) {
                            val ageMs = System.currentTimeMillis() - date.time
                            if (ageMs > maxAgeHours * 3600 * 1000L) {
                                Log.i(TAG, "Latest cardio record is stale (${ageMs / 3600000}h old), ignoring.")
                                return null
                            }
                        }
                    } catch (ignored: Exception) {}
                }
                json
            } else null
        }
    }

    private fun cursorToJson(c: Cursor): JSONObject {
        val obj = JSONObject()
        for (i in 0 until c.columnCount) {
            val name = c.getColumnName(i)
            try {
                when (c.getType(i)) {
                    Cursor.FIELD_TYPE_INTEGER -> obj.put(name, c.getLong(i))
                    Cursor.FIELD_TYPE_FLOAT -> obj.put(name, c.getDouble(i))
                    Cursor.FIELD_TYPE_STRING -> obj.put(name, c.getString(i))
                    Cursor.FIELD_TYPE_NULL -> obj.put(name, JSONObject.NULL)
                }
            } catch (ignored: Exception) {}
        }
        val ffm = obj.optDouble("fat_free_mass_kg", 0.0)
        val mass = obj.optDouble("mass_kg", 0.0)
        val smm = obj.optDouble("skeletal_muscle_mass_kg", 0.0)
        if (mass > 0 && smm > 0 && !obj.has("muscle_fraction_pct")) {
            obj.put("muscle_fraction_pct", Math.round(smm / mass * 100.0 * 10.0) / 10.0)
        }
        if (ffm > 0) {
            if (!obj.has("daily_recommended_deficit_kcal")) {
                obj.put("daily_recommended_deficit_kcal", 500.0)
            }
            if (!obj.has("daily_protein_target_g")) {
                obj.put("daily_protein_target_g", Math.round(ffm * 2.0))
            }
        }
        return obj
    }

    @Synchronized
    fun recalculateAnthropometricsForProfile(profile: UserProfile) {
        try {
            ensureAnthropometricTable()
            val db = writableDatabase
            val cursor = db.rawQuery(
                "SELECT id, timestamp, waist_cm, neck_cm, hip_cm FROM anthropometric_records WHERE user_name = ?",
                arrayOf(profile.name)
            )
            val updates = mutableListOf<Pair<Long, AnthropometricMetrics>>()
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val timestamp = c.getString(1)
                    val waistCm = c.getDouble(2)
                    val neckCm = c.getDouble(3)
                    val hipCm = if (c.isNull(4)) null else c.getDouble(4)
                    val recalculated = BiophysicsEngine.calculateAnthropometrics(
                        profile = profile,
                        waistCm = waistCm,
                        neckCm = neckCm,
                        hipCm = hipCm,
                        customTimestamp = timestamp
                    )
                    updates.add(Pair(id, recalculated))
                }
            }
            if (updates.isEmpty()) return

            db.beginTransaction()
            try {
                for ((id, m) in updates) {
                    val cv = ContentValues().apply {
                        put("navy_body_fat_pct", m.navyBodyFatPct)
                        put("whtr", m.whtr)
                        put("whtr_target_waist_cm", m.whtrTargetWaistCm)
                        put("whtr_classification", m.whtrClassification)
                        put("bri", m.bri)
                    }
                    db.update("anthropometric_records", cv, "id = ?", arrayOf(id.toString()))
                }
                db.setTransactionSuccessful()
                Log.i(TAG, "Recalculated ${updates.size} anthropometric records for ${profile.name}.")
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error recalculating anthropometrics", e)
        }
    }

    @Synchronized
    fun insertAnthropometrics(m: AnthropometricMetrics): Long {
        ensureAnthropometricTable()
        val cv = ContentValues().apply {
            put("timestamp", m.timestamp)
            put("user_name", m.userName)
            put("waist_cm", m.waistCm)
            put("neck_cm", m.neckCm)
            m.hipCm?.let { put("hip_cm", it) }
            put("navy_body_fat_pct", m.navyBodyFatPct)
            put("whtr", m.whtr)
            put("whtr_target_waist_cm", m.whtrTargetWaistCm)
            put("whtr_classification", m.whtrClassification)
            put("bri", m.bri)
        }
        return writableDatabase.insert("anthropometric_records", null, cv)
    }

    @Synchronized
    fun getLatestAnthropometrics(userName: String): JSONObject? {
        ensureAnthropometricTable()
        val query = "SELECT * FROM anthropometric_records WHERE user_name = ? ORDER BY id DESC LIMIT 1"
        return readableDatabase.rawQuery(query, arrayOf(userName)).use { cursor ->
            if (cursor.moveToFirst()) cursorToJson(cursor) else null
        }
    }

    @Synchronized
    fun getAnthropometricHistory(userName: String, limit: Int = 10): JSONArray {
        ensureAnthropometricTable()
        val query = "SELECT * FROM anthropometric_records WHERE user_name = ? ORDER BY id DESC LIMIT ?"
        val arr = JSONArray()
        readableDatabase.rawQuery(query, arrayOf(userName, limit.toString())).use { cursor ->
            while (cursor.moveToNext()) {
                arr.put(cursorToJson(cursor))
            }
        }
        return arr
    }
}
