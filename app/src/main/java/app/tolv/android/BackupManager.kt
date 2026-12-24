package app.tolv.android

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import kotlin.math.max

data class BackupSummary(
    val measurementCount: Int,
    val anthroCount: Int,
    val routineCount: Int,
    val workoutCount: Int
)

object BackupManager {

    const val SCHEMA_VERSION = 1

    fun exportToJsonString(context: Context, dbHelper: DatabaseHelper): Pair<String, BackupSummary> {
        val db = dbHelper.readableDatabase
        val profile = ProfileRepository.load(context, dbHelper.getPrimaryStoredUserName())

        val root = JSONObject().apply {
            put("schema_version", SCHEMA_VERSION)
            put("exported_at", Instant.now().toString())
            put("profile", JSONObject().apply {
                put("name", profile.name)
                put("height_cm", profile.heightCm)
                put("age", profile.age)
                put("is_male", profile.isMale)
                put("min_weight_kg", profile.minWeightKg)
                put("max_weight_kg", profile.maxWeightKg)
                put("vo2_max", profile.vo2Max)
                put("resting_hr", profile.restingHr)
            })
        }

        // 1. Scale measurements
        val measurementsArr = JSONArray()
        db.rawQuery(
            "SELECT timestamp, user_name, mass_kg, impedance_ohm, has_real_impedance FROM clinical_measurements ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                measurementsArr.put(JSONObject().apply {
                    put("timestamp", c.getString(0))
                    put("user_name", c.getString(1))
                    put("mass_kg", c.getDouble(2))
                    put("impedance_ohm", c.getInt(3))
                    put("has_real_impedance", if (c.isNull(4)) 1 else c.getInt(4))
                })
            }
        }
        root.put("clinical_measurements", measurementsArr)

        // 2. Anthropometric tape logs
        val anthroArr = JSONArray()
        db.rawQuery(
            "SELECT timestamp, user_name, waist_cm, neck_cm, hip_cm FROM anthropometric_records ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                anthroArr.put(JSONObject().apply {
                    put("timestamp", c.getString(0))
                    put("user_name", c.getString(1))
                    put("waist_cm", c.getDouble(2))
                    put("neck_cm", c.getDouble(3))
                    if (!c.isNull(4)) put("hip_cm", c.getDouble(4))
                })
            }
        }
        root.put("anthropometric_records", anthroArr)

        // 3. Routines
        val routinesArr = JSONArray()
        db.rawQuery(
            "SELECT id, name, description, revision, created_at, updated_at FROM gym_routines ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val rId = c.getLong(0)
                val rObj = JSONObject().apply {
                    put("old_id", rId)
                    put("name", c.getString(1))
                    c.getStrOrNull(2)?.let { put("description", it) }
                    put("revision", c.getInt(3))
                    put("created_at", c.getLong(4))
                    put("updated_at", c.getLong(5))
                }
                val exArr = JSONArray()
                db.rawQuery(
                    """
                    SELECT order_index, name, target_sets, target_reps_min, target_reps_max,
                           target_duration_sec, rest_seconds, notes, tracking_mode,
                           target_weight_kg, alternatives_json
                    FROM gym_routine_exercises WHERE routine_id = ? ORDER BY order_index ASC, id ASC
                    """.trimIndent(),
                    arrayOf(rId.toString())
                ).use { ec ->
                    while (ec.moveToNext()) {
                        exArr.put(JSONObject().apply {
                            put("order_index", ec.getInt(0))
                            put("name", ec.getString(1))
                            put("target_sets", ec.getInt(2))
                            ec.getIntegerOrNull(3)?.let { put("target_reps_min", it) }
                            ec.getIntegerOrNull(4)?.let { put("target_reps_max", it) }
                            ec.getIntegerOrNull(5)?.let { put("target_duration_sec", it) }
                            put("rest_seconds", ec.getInt(6))
                            ec.getStrOrNull(7)?.let { put("notes", it) }
                            ec.getStrOrNull(8)?.let { put("tracking_mode", it) }
                            ec.getRealOrNull(9)?.let { put("target_weight_kg", it) }
                            ec.getStrOrNull(10)?.let { put("alternatives_json", it) }
                        })
                    }
                }
                rObj.put("exercises", exArr)
                routinesArr.put(rObj)
            }
        }
        root.put("gym_routines", routinesArr)

        // 4. Completed Gym Workouts
        val workoutsArr = JSONArray()
        db.rawQuery(
            """
            SELECT id, routine_id, name, started_at, finished_at, duration_sec, notes, avg_hr_bpm, max_hr_bpm, hr_synced_at
            FROM gym_workouts WHERE finished_at IS NOT NULL ORDER BY started_at ASC, id ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val wId = c.getLong(0)
                val wObj = JSONObject().apply {
                    c.getLongIntegerOrNull(1)?.let { put("routine_old_id", it) }
                    put("name", c.getString(2))
                    put("started_at", c.getLong(3))
                    c.getLongIntegerOrNull(4)?.let { put("finished_at", it) }
                    c.getLongIntegerOrNull(5)?.let { put("duration_sec", it) }
                    c.getStrOrNull(6)?.let { put("notes", it) }
                    c.getIntegerOrNull(7)?.let { put("avg_hr_bpm", it) }
                    c.getIntegerOrNull(8)?.let { put("max_hr_bpm", it) }
                    c.getLongIntegerOrNull(9)?.let { put("hr_synced_at", it) }
                }
                val exArr = JSONArray()
                db.rawQuery(
                    """
                    SELECT id, order_index, name, target_sets, target_reps_min, target_reps_max,
                           target_duration_sec, rest_seconds, routine_note, note, tracking_mode, target_weight_kg
                    FROM gym_workout_exercises WHERE workout_id = ? ORDER BY order_index ASC, id ASC
                    """.trimIndent(),
                    arrayOf(wId.toString())
                ).use { ec ->
                    while (ec.moveToNext()) {
                        val weId = ec.getLong(0)
                        val exObj = JSONObject().apply {
                            put("order_index", ec.getInt(1))
                            put("name", ec.getString(2))
                            put("target_sets", ec.getInt(3))
                            ec.getIntegerOrNull(4)?.let { put("target_reps_min", it) }
                            ec.getIntegerOrNull(5)?.let { put("target_reps_max", it) }
                            ec.getIntegerOrNull(6)?.let { put("target_duration_sec", it) }
                            put("rest_seconds", ec.getInt(7))
                            ec.getStrOrNull(8)?.let { put("routine_note", it) }
                            ec.getStrOrNull(9)?.let { put("note", it) }
                            ec.getStrOrNull(10)?.let { put("tracking_mode", it) }
                            ec.getRealOrNull(11)?.let { put("target_weight_kg", it) }
                        }
                        val setsArr = JSONArray()
                        db.rawQuery(
                            """
                            SELECT set_number, weight_kg, reps, duration_sec, completed, completed_at, avg_hr_bpm, peak_hr_bpm
                            FROM gym_workout_sets WHERE workout_exercise_id = ? ORDER BY set_number ASC, id ASC
                            """.trimIndent(),
                            arrayOf(weId.toString())
                        ).use { sc ->
                            while (sc.moveToNext()) {
                                setsArr.put(JSONObject().apply {
                                    put("set_number", sc.getInt(0))
                                    sc.getRealOrNull(1)?.let { put("weight_kg", it) }
                                    sc.getIntegerOrNull(2)?.let { put("reps", it) }
                                    sc.getIntegerOrNull(3)?.let { put("duration_sec", it) }
                                    put("completed", sc.getInt(4))
                                    sc.getLongIntegerOrNull(5)?.let { put("completed_at", it) }
                                    sc.getIntegerOrNull(6)?.let { put("avg_hr_bpm", it) }
                                    sc.getIntegerOrNull(7)?.let { put("peak_hr_bpm", it) }
                                })
                            }
                        }
                        exObj.put("sets", setsArr)
                        exArr.put(exObj)
                    }
                }
                wObj.put("exercises", exArr)
                workoutsArr.put(wObj)
            }
        }
        root.put("gym_workouts", workoutsArr)

        // 5. Exercise notes (skip device-specific file paths so restored device auto-fetches cleanly)
        val exMetaArr = JSONArray()
        db.rawQuery(
            "SELECT name, normalized_name, notes, created_at, updated_at FROM gym_exercises WHERE notes IS NOT NULL AND TRIM(notes) != '' ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                exMetaArr.put(JSONObject().apply {
                    put("name", c.getString(0))
                    put("normalized_name", c.getString(1))
                    put("notes", c.getString(2))
                    put("created_at", c.getLong(3))
                    put("updated_at", c.getLong(4))
                })
            }
        }
        root.put("gym_exercises", exMetaArr)

        val summary = BackupSummary(
            measurementCount = measurementsArr.length(),
            anthroCount = anthroArr.length(),
            routineCount = routinesArr.length(),
            workoutCount = workoutsArr.length()
        )
        return root.toString(2) to summary
    }

    fun validateSchemaVersion(version: Int) {
        if (version <= 0 || version > SCHEMA_VERSION) {
            throw IllegalArgumentException("Unsupported backup version: $version")
        }
    }

    fun sanitizeProfileValues(
        name: String,
        heightCm: Double,
        age: Int,
        isMale: Boolean,
        minWeightKg: Double,
        maxWeightKg: Double,
        vo2Max: Double,
        restingHr: Double
    ): UserProfile {
        val clampedMin = minWeightKg.coerceIn(20.0, 250.0)
        val clampedMax = maxWeightKg.coerceIn(30.0, 300.0)
        val safeMax = max(clampedMax, (clampedMin + 5.0).coerceAtMost(300.0))
        return UserProfile(
            name = name.trim().ifBlank { ProfileRepository.DEFAULT_PROFILE.name },
            heightCm = heightCm.coerceIn(100.0, 250.0),
            age = age.coerceIn(13, 100),
            isMale = isMale,
            minWeightKg = clampedMin,
            maxWeightKg = safeMax,
            vo2Max = vo2Max.coerceIn(15.0, 95.0),
            restingHr = restingHr.coerceIn(30.0, 120.0)
        )
    }

    fun isValidMeasurementRow(timestamp: String, massKg: Double): Boolean =
        timestamp.isNotBlank() && massKg in 20.0..300.0

    fun isValidAnthroRow(timestamp: String, waistCm: Double, neckCm: Double): Boolean =
        timestamp.isNotBlank() && waistCm > 20.0 && neckCm > 15.0

    fun remapRoutineId(oldRoutineId: Long?, routineIdMap: Map<Long, Long>): Long? =
        if (oldRoutineId != null) routineIdMap[oldRoutineId] else null

    fun restoreFromJsonString(context: Context, dbHelper: DatabaseHelper, rawJson: String): BackupSummary {
        val root = JSONObject(rawJson)
        val version = root.optInt("schema_version", -1)
        validateSchemaVersion(version)

        val pObj = root.optJSONObject("profile")
        val restoredProfile = if (pObj != null) {
            sanitizeProfileValues(
                name = pObj.optString("name", ProfileRepository.DEFAULT_PROFILE.name),
                heightCm = pObj.optDouble("height_cm", ProfileRepository.DEFAULT_PROFILE.heightCm),
                age = pObj.optInt("age", ProfileRepository.DEFAULT_PROFILE.age),
                isMale = pObj.optBoolean("is_male", ProfileRepository.DEFAULT_PROFILE.isMale),
                minWeightKg = pObj.optDouble("min_weight_kg", ProfileRepository.DEFAULT_PROFILE.minWeightKg),
                maxWeightKg = pObj.optDouble("max_weight_kg", ProfileRepository.DEFAULT_PROFILE.maxWeightKg),
                vo2Max = pObj.optDouble("vo2_max", ProfileRepository.DEFAULT_PROFILE.vo2Max),
                restingHr = pObj.optDouble("resting_hr", ProfileRepository.DEFAULT_PROFILE.restingHr)
            )
        } else {
            ProfileRepository.load(context, dbHelper.getPrimaryStoredUserName())
        }

        val measurementsArr = root.optJSONArray("clinical_measurements") ?: JSONArray()
        val anthroArr = root.optJSONArray("anthropometric_records") ?: JSONArray()
        val routinesArr = root.optJSONArray("gym_routines") ?: JSONArray()
        val workoutsArr = root.optJSONArray("gym_workouts") ?: JSONArray()
        val exMetaArr = root.optJSONArray("gym_exercises") ?: JSONArray()

        val db = dbHelper.writableDatabase
        dbHelper.ensureGymTables(db)

        db.beginTransaction()
        try {
            db.delete("clinical_measurements", null, null)
            db.delete("anthropometric_records", null, null)
            db.delete("gym_workout_sets", null, null)
            db.delete("gym_workout_exercises", null, null)
            db.delete("gym_workouts", null, null)
            db.delete("gym_routine_exercises", null, null)
            db.delete("gym_routines", null, null)

            for (i in 0 until measurementsArr.length()) {
                val obj = measurementsArr.getJSONObject(i)
                val ts = obj.optString("timestamp", "")
                val uName = obj.optString("user_name", restoredProfile.name).ifBlank { restoredProfile.name }
                val mass = obj.optDouble("mass_kg", 0.0)
                val imp = obj.optInt("impedance_ohm", 430)
                val hasRealImp = obj.optInt("has_real_impedance", 1)
                if (isValidMeasurementRow(ts, mass)) {
                    val m = BiophysicsEngine.calculate(restoredProfile, mass, imp)
                    val cv = ContentValues().apply {
                        put("timestamp", ts)
                        put("user_name", uName)
                        put("mass_kg", m.massKg)
                        put("has_real_impedance", hasRealImp)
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
                    db.insert("clinical_measurements", null, cv)
                }
            }

            for (i in 0 until anthroArr.length()) {
                val obj = anthroArr.getJSONObject(i)
                val ts = obj.optString("timestamp", "")
                val uName = obj.optString("user_name", restoredProfile.name).ifBlank { restoredProfile.name }
                val waist = obj.optDouble("waist_cm", 0.0)
                val neck = obj.optDouble("neck_cm", 0.0)
                val hip = if (obj.has("hip_cm") && !obj.isNull("hip_cm")) obj.optDouble("hip_cm") else null
                if (isValidAnthroRow(ts, waist, neck)) {
                    val m = BiophysicsEngine.calculateAnthropometrics(restoredProfile, waist, neck, hip, ts)
                    val cv = ContentValues().apply {
                        put("timestamp", m.timestamp)
                        put("user_name", uName)
                        put("waist_cm", m.waistCm)
                        put("neck_cm", m.neckCm)
                        m.hipCm?.let { put("hip_cm", it) }
                        put("navy_body_fat_pct", m.navyBodyFatPct)
                        put("whtr", m.whtr)
                        put("whtr_target_waist_cm", m.whtrTargetWaistCm)
                        put("whtr_classification", m.whtrClassification)
                        put("bri", m.bri)
                    }
                    db.insert("anthropometric_records", null, cv)
                }
            }

            val routineIdMap = mutableMapOf<Long, Long>()
            for (i in 0 until routinesArr.length()) {
                val rObj = routinesArr.getJSONObject(i)
                val rCv = ContentValues().apply {
                    put("name", rObj.optString("name", "Routine"))
                    if (rObj.has("description") && !rObj.isNull("description")) {
                        put("description", rObj.optString("description"))
                    } else putNull("description")
                    put("revision", rObj.optInt("revision", 1))
                    put("created_at", rObj.optLong("created_at", System.currentTimeMillis()))
                    put("updated_at", rObj.optLong("updated_at", System.currentTimeMillis()))
                }
                val newRoutineId = db.insert("gym_routines", null, rCv)
                if (rObj.has("old_id")) {
                    routineIdMap[rObj.optLong("old_id")] = newRoutineId
                }

                val exArr = rObj.optJSONArray("exercises") ?: JSONArray()
                for (j in 0 until exArr.length()) {
                    val eObj = exArr.getJSONObject(j)
                    val eCv = ContentValues().apply {
                        put("routine_id", newRoutineId)
                        put("order_index", eObj.optInt("order_index", j))
                        put("name", eObj.optString("name", "Exercise"))
                        put("target_sets", eObj.optInt("target_sets", 3))
                        putNullableInt(this, eObj, "target_reps_min")
                        putNullableInt(this, eObj, "target_reps_max")
                        putNullableInt(this, eObj, "target_duration_sec")
                        put("rest_seconds", eObj.optInt("rest_seconds", 90))
                        putNullableString(this, eObj, "notes")
                        putNullableString(this, eObj, "tracking_mode")
                        putNullableDouble(this, eObj, "target_weight_kg")
                        putNullableString(this, eObj, "alternatives_json")
                    }
                    db.insert("gym_routine_exercises", null, eCv)
                }
            }

            for (i in 0 until workoutsArr.length()) {
                val wObj = workoutsArr.getJSONObject(i)
                val oldRoutineId = if (wObj.has("routine_old_id") && !wObj.isNull("routine_old_id")) {
                    wObj.optLong("routine_old_id")
                } else null
                val mappedRoutineId = remapRoutineId(oldRoutineId, routineIdMap)

                val wCv = ContentValues().apply {
                    if (mappedRoutineId != null) put("routine_id", mappedRoutineId) else putNull("routine_id")
                    put("name", wObj.optString("name", "Workout"))
                    put("started_at", wObj.optLong("started_at", 0L))
                    putNullableLong(this, wObj, "finished_at")
                    putNullableLong(this, wObj, "duration_sec")
                    putNullableString(this, wObj, "notes")
                    putNullableInt(this, wObj, "avg_hr_bpm")
                    putNullableInt(this, wObj, "max_hr_bpm")
                    putNullableLong(this, wObj, "hr_synced_at")
                }
                val newWorkoutId = db.insert("gym_workouts", null, wCv)

                val exArr = wObj.optJSONArray("exercises") ?: JSONArray()
                for (j in 0 until exArr.length()) {
                    val eObj = exArr.getJSONObject(j)
                    val eCv = ContentValues().apply {
                        put("workout_id", newWorkoutId)
                        put("order_index", eObj.optInt("order_index", j))
                        put("name", eObj.optString("name", "Exercise"))
                        put("target_sets", eObj.optInt("target_sets", 3))
                        putNullableInt(this, eObj, "target_reps_min")
                        putNullableInt(this, eObj, "target_reps_max")
                        putNullableInt(this, eObj, "target_duration_sec")
                        put("rest_seconds", eObj.optInt("rest_seconds", 90))
                        putNullableString(this, eObj, "routine_note")
                        putNullableString(this, eObj, "note")
                        putNullableString(this, eObj, "tracking_mode")
                        putNullableDouble(this, eObj, "target_weight_kg")
                    }
                    val newWeId = db.insert("gym_workout_exercises", null, eCv)

                    val setsArr = eObj.optJSONArray("sets") ?: JSONArray()
                    for (k in 0 until setsArr.length()) {
                        val sObj = setsArr.getJSONObject(k)
                        val sCv = ContentValues().apply {
                            put("workout_exercise_id", newWeId)
                            put("set_number", sObj.optInt("set_number", k + 1))
                            putNullableDouble(this, sObj, "weight_kg")
                            putNullableInt(this, sObj, "reps")
                            putNullableInt(this, sObj, "duration_sec")
                            put("completed", sObj.optInt("completed", 0))
                            putNullableLong(this, sObj, "completed_at")
                            putNullableInt(this, sObj, "avg_hr_bpm")
                            putNullableInt(this, sObj, "peak_hr_bpm")
                        }
                        db.insert("gym_workout_sets", null, sCv)
                    }
                }
            }

            for (i in 0 until exMetaArr.length()) {
                val obj = exMetaArr.getJSONObject(i)
                val norm = obj.optString("normalized_name", "").trim()
                val notes = obj.optString("notes", "").trim()
                if (norm.isNotEmpty() && notes.isNotEmpty()) {
                    val cv = ContentValues().apply {
                        put("name", obj.optString("name", norm))
                        put("normalized_name", norm)
                        put("notes", notes)
                        put("created_at", obj.optLong("created_at", System.currentTimeMillis()))
                        put("updated_at", obj.optLong("updated_at", System.currentTimeMillis()))
                    }
                    db.insertWithOnConflict("gym_exercises", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        if (pObj != null) {
            ProfileRepository.save(context, restoredProfile)
        }

        return BackupSummary(
            measurementCount = measurementsArr.length(),
            anthroCount = anthroArr.length(),
            routineCount = routinesArr.length(),
            workoutCount = workoutsArr.length()
        )
    }

    private fun putNullableInt(cv: ContentValues, obj: JSONObject, key: String) {
        if (obj.has(key) && !obj.isNull(key)) cv.put(key, obj.optInt(key)) else cv.putNull(key)
    }

    private fun putNullableLong(cv: ContentValues, obj: JSONObject, key: String) {
        if (obj.has(key) && !obj.isNull(key)) cv.put(key, obj.optLong(key)) else cv.putNull(key)
    }

    private fun putNullableDouble(cv: ContentValues, obj: JSONObject, key: String) {
        if (obj.has(key) && !obj.isNull(key)) cv.put(key, obj.optDouble(key)) else cv.putNull(key)
    }

    private fun putNullableString(cv: ContentValues, obj: JSONObject, key: String) {
        if (obj.has(key) && !obj.isNull(key)) cv.put(key, obj.optString(key)) else cv.putNull(key)
    }

    private fun Cursor.getStrOrNull(idx: Int): String? = if (isNull(idx)) null else getString(idx)
    private fun Cursor.getIntegerOrNull(idx: Int): Int? = if (isNull(idx)) null else getInt(idx)
    private fun Cursor.getLongIntegerOrNull(idx: Int): Long? = if (isNull(idx)) null else getLong(idx)
    private fun Cursor.getRealOrNull(idx: Int): Double? = if (isNull(idx)) null else getDouble(idx)
}
