package app.tolv.android

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

class GymRepository(private val dbHelper: DatabaseHelper) {

    init {
        dbHelper.ensureGymTables()
    }

    @Synchronized
    fun getRoutines(): List<GymRoutine> {
        val db = dbHelper.readableDatabase
        val routines = mutableListOf<GymRoutine>()

        db.rawQuery(
            """
            SELECT r.id, r.name, r.description, r.revision, r.created_at, r.updated_at,
                   (SELECT MAX(w.finished_at) FROM gym_workouts w WHERE w.routine_id = r.id AND w.finished_at IS NOT NULL) AS last_performed_at
            FROM gym_routines r
            ORDER BY r.updated_at DESC, r.id DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                routines.add(
                    GymRoutine(
                        id = id,
                        name = c.getString(1),
                        description = c.getStringOrNull(2),
                        revision = c.getInt(3),
                        createdAt = c.getLong(4),
                        updatedAt = c.getLong(5),
                        lastPerformedAt = c.getLongOrNull(6),
                        exercises = loadRoutineExercises(db, id)
                    )
                )
            }
        }
        return routines
    }

    private fun serializeAlternatives(list: List<RoutineExerciseOption>): String? {
        if (list.isEmpty()) return null
        val arr = JSONArray()
        for (opt in list) {
            val cleanName = opt.name.trim()
            if (cleanName.isEmpty()) continue
            val obj = JSONObject()
            obj.put("name", cleanName)
            obj.put("targetSets", opt.targetSets.coerceIn(1, 20))
            if (opt.targetRepsMin != null) obj.put("targetRepsMin", opt.targetRepsMin)
            if (opt.targetRepsMax != null) obj.put("targetRepsMax", opt.targetRepsMax)
            if (opt.targetDurationSec != null) obj.put("targetDurationSec", opt.targetDurationSec)
            obj.put("restSeconds", opt.restSeconds.coerceIn(0, 600))
            val cleanNote = opt.notes?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanNote != null) obj.put("notes", cleanNote)
            obj.put("trackingMode", opt.trackingMode.name)
            if (opt.targetWeightKg != null && opt.trackingMode.usesWeight) {
                obj.put("targetWeightKg", opt.targetWeightKg)
            }
            arr.put(obj)
        }
        return if (arr.length() > 0) arr.toString() else null
    }

    private fun deserializeAlternatives(raw: String?): List<RoutineExerciseOption> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<RoutineExerciseOption>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val targetDur = if (obj.has("targetDurationSec") && !obj.isNull("targetDurationSec")) {
                    obj.optInt("targetDurationSec")
                } else null
                val rMin = if (obj.has("targetRepsMin") && !obj.isNull("targetRepsMin")) {
                    obj.optInt("targetRepsMin")
                } else null
                val rMax = if (obj.has("targetRepsMax") && !obj.isNull("targetRepsMax")) {
                    obj.optInt("targetRepsMax")
                } else null
                val modeStr = if (obj.has("trackingMode") && !obj.isNull("trackingMode")) {
                    obj.optString("trackingMode")
                } else null
                val mode = ExerciseTrackingMode.fromStored(modeStr, targetDur)
                val weight = if (mode.usesWeight && obj.has("targetWeightKg") && !obj.isNull("targetWeightKg")) {
                    obj.optDouble("targetWeightKg").takeIf { !it.isNaN() && it > 0.0 }
                } else null
                val notes = if (obj.has("notes") && !obj.isNull("notes")) {
                    obj.optString("notes").trim().takeIf { it.isNotEmpty() }
                } else null
                out.add(
                    RoutineExerciseOption(
                        name = name,
                        targetSets = obj.optInt("targetSets", 3).coerceIn(1, 20),
                        targetRepsMin = rMin,
                        targetRepsMax = rMax,
                        targetDurationSec = targetDur,
                        restSeconds = obj.optInt("restSeconds", 90).coerceIn(0, 600),
                        notes = notes,
                        trackingMode = mode,
                        targetWeightKg = weight
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun findLastCompletedWorkoutExerciseNames(db: SQLiteDatabase, routineId: Long): List<String> {
        var lastWorkoutId: Long? = null
        db.rawQuery(
            "SELECT id FROM gym_workouts WHERE routine_id = ? AND finished_at IS NOT NULL ORDER BY finished_at DESC, id DESC LIMIT 1",
            arrayOf(routineId.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                lastWorkoutId = c.getLong(0)
            }
        }
        val wid = lastWorkoutId ?: return emptyList()

        val completedOnly = mutableListOf<String>()
        db.rawQuery(
            """
            SELECT we.name FROM gym_workout_exercises we
            WHERE we.workout_id = ?
              AND EXISTS (SELECT 1 FROM gym_workout_sets s WHERE s.workout_exercise_id = we.id AND s.completed = 1)
            ORDER BY we.order_index ASC, we.id ASC
            """.trimIndent(),
            arrayOf(wid.toString())
        ).use { c ->
            while (c.moveToNext()) completedOnly.add(c.getString(0))
        }
        if (completedOnly.isNotEmpty()) return completedOnly

        val allNames = mutableListOf<String>()
        db.rawQuery(
            "SELECT name FROM gym_workout_exercises WHERE workout_id = ? ORDER BY order_index ASC, id ASC",
            arrayOf(wid.toString())
        ).use { c ->
            while (c.moveToNext()) allNames.add(c.getString(0))
        }
        return allNames
    }

    private fun loadRoutineExercises(db: SQLiteDatabase, routineId: Long): List<GymRoutineExercise> {
        val rawList = mutableListOf<GymRoutineExercise>()
        db.rawQuery(
            """
            SELECT id, routine_id, order_index, name, target_sets, target_reps_min, target_reps_max,
                   target_duration_sec, rest_seconds, notes, tracking_mode, target_weight_kg, alternatives_json
            FROM gym_routine_exercises
            WHERE routine_id = ?
            ORDER BY order_index ASC, id ASC
            """.trimIndent(),
            arrayOf(routineId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val targetDur = c.getIntOrNull(7)
                val alts = deserializeAlternatives(c.getStringOrNull(12))
                rawList.add(
                    GymRoutineExercise(
                        id = c.getLong(0),
                        routineId = c.getLong(1),
                        orderIndex = c.getInt(2),
                        name = c.getString(3),
                        targetSets = c.getInt(4),
                        targetRepsMin = c.getIntOrNull(5),
                        targetRepsMax = c.getIntOrNull(6),
                        targetDurationSec = targetDur,
                        restSeconds = c.getInt(8),
                        notes = c.getStringOrNull(9),
                        trackingMode = ExerciseTrackingMode.fromStored(c.getStringOrNull(10), targetDur),
                        targetWeightKg = c.getDoubleOrNull(11),
                        alternatives = alts
                    )
                )
            }
        }
        if (rawList.none { it.hasRotation }) return rawList

        val lastNames = findLastCompletedWorkoutExerciseNames(db, routineId)
        return rawList.map { ex ->
            if (!ex.hasRotation) ex
            else ex.copy(nextOptionIndex = GymRoutineRotation.computeNextOptionIndex(ex.allOptions(), lastNames))
        }
    }

    @Synchronized
    fun saveRoutine(
        existingId: Long?,
        name: String,
        description: String?,
        exercises: List<ParsedRoutineExercise>
    ): Long {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val id = saveRoutineInTransaction(db, existingId, name, description, exercises)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun importRoutines(requests: List<ImportRoutineRequest>): List<Long> {
        val db = dbHelper.writableDatabase
        val ids = mutableListOf<Long>()
        db.beginTransaction()
        try {
            for (req in requests) {
                if (req.exercises.isEmpty()) continue
                val id = saveRoutineInTransaction(
                    db = db,
                    existingId = req.existingRoutineId,
                    name = req.name,
                    description = req.description,
                    exercises = req.exercises
                )
                ids.add(id)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ids
    }

    private fun saveRoutineInTransaction(
        db: SQLiteDatabase,
        existingId: Long?,
        name: String,
        description: String?,
        exercises: List<ParsedRoutineExercise>
    ): Long {
        val now = System.currentTimeMillis()
        val cleanName = name.trim().ifEmpty { "Untitled Routine" }
        val cleanDesc = description?.trim()?.takeIf { it.isNotEmpty() }

        val targetId: Long
        if (existingId != null) {
            var currentRev = 0
            db.rawQuery(
                "SELECT revision FROM gym_routines WHERE id = ?",
                arrayOf(existingId.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    currentRev = c.getInt(0)
                }
            }
            if (currentRev > 0) {
                val cv = ContentValues().apply {
                    put("name", cleanName)
                    if (cleanDesc != null) put("description", cleanDesc) else putNull("description")
                    put("revision", currentRev + 1)
                    put("updated_at", now)
                }
                db.update("gym_routines", cv, "id = ?", arrayOf(existingId.toString()))
                db.delete("gym_routine_exercises", "routine_id = ?", arrayOf(existingId.toString()))
                targetId = existingId
            } else {
                targetId = insertNewRoutineRow(db, cleanName, cleanDesc, now)
            }
        } else {
            targetId = insertNewRoutineRow(db, cleanName, cleanDesc, now)
        }

        exercises.forEachIndexed { index, ex ->
            val cv = ContentValues().apply {
                put("routine_id", targetId)
                put("order_index", index)
                put("name", ex.name.trim().ifEmpty { "Exercise ${index + 1}" })
                put("target_sets", ex.targetSets.coerceIn(1, 20))
                if (ex.targetRepsMin != null) put("target_reps_min", ex.targetRepsMin) else putNull("target_reps_min")
                if (ex.targetRepsMax != null) put("target_reps_max", ex.targetRepsMax) else putNull("target_reps_max")
                if (ex.targetDurationSec != null) put("target_duration_sec", ex.targetDurationSec) else putNull("target_duration_sec")
                put("rest_seconds", ex.restSeconds.coerceIn(0, 600))
                val note = ex.notes?.trim()?.takeIf { it.isNotEmpty() }
                if (note != null) put("notes", note) else putNull("notes")
                put("tracking_mode", ex.trackingMode.name)
                if (ex.targetWeightKg != null && ex.trackingMode.usesWeight) {
                    put("target_weight_kg", ex.targetWeightKg)
                } else {
                    putNull("target_weight_kg")
                }
                val altsJson = serializeAlternatives(ex.alternatives)
                if (altsJson != null) put("alternatives_json", altsJson) else putNull("alternatives_json")
            }
            db.insert("gym_routine_exercises", null, cv)
        }
        return targetId
    }

    private fun insertNewRoutineRow(
        db: SQLiteDatabase,
        name: String,
        description: String?,
        now: Long
    ): Long {
        val cv = ContentValues().apply {
            put("name", name)
            if (description != null) put("description", description) else putNull("description")
            put("revision", 1)
            put("created_at", now)
            put("updated_at", now)
        }
        return db.insert("gym_routines", null, cv)
    }

    @Synchronized
    fun deleteRoutine(routineId: Long) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("gym_routine_exercises", "routine_id = ?", arrayOf(routineId.toString()))
            db.delete("gym_routines", "id = ?", arrayOf(routineId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun getActiveWorkout(): GymWorkout? {
        val db = dbHelper.readableDatabase
        var activeId: Long? = null
        db.rawQuery(
            "SELECT id FROM gym_workouts WHERE finished_at IS NULL ORDER BY started_at DESC, id DESC LIMIT 1",
            null
        ).use { c ->
            if (c.moveToFirst()) {
                activeId = c.getLong(0)
            }
        }
        return activeId?.let { loadWorkoutHydrated(db, it, includePrevious = true) }
    }

    @Synchronized
    fun getWorkoutById(workoutId: Long): GymWorkout? {
        val db = dbHelper.readableDatabase
        return loadWorkoutHydrated(db, workoutId, includePrevious = false)
    }

    @Synchronized
    fun getCompletedWorkouts(limit: Int = 100): List<GymWorkout> {
        val db = dbHelper.readableDatabase
        val ids = mutableListOf<Long>()
        db.rawQuery(
            "SELECT id FROM gym_workouts WHERE finished_at IS NOT NULL ORDER BY finished_at DESC, id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                ids.add(c.getLong(0))
            }
        }
        return ids.mapNotNull { loadWorkoutHydrated(db, it, includePrevious = false) }
    }

    private fun loadWorkoutHydrated(
        db: SQLiteDatabase,
        workoutId: Long,
        includePrevious: Boolean
    ): GymWorkout? {
        var workout: GymWorkout? = null
        db.rawQuery(
            "SELECT id, routine_id, name, started_at, finished_at, duration_sec, notes, avg_hr_bpm, max_hr_bpm, hr_synced_at FROM gym_workouts WHERE id = ?",
            arrayOf(workoutId.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                val exercises = loadWorkoutExercises(db, workoutId, includePrevious)
                workout = GymWorkout(
                    id = c.getLong(0),
                    routineId = c.getLongOrNull(1),
                    name = c.getString(2),
                    startedAt = c.getLong(3),
                    finishedAt = c.getLongOrNull(4),
                    durationSec = c.getLongOrNull(5),
                    notes = c.getStringOrNull(6),
                    exercises = exercises,
                    avgHrBpm = c.getIntOrNull(7),
                    maxHrBpm = c.getIntOrNull(8),
                    hrSyncedAt = c.getLongOrNull(9)
                )
            }
        }
        return workout
    }

    private fun loadWorkoutExercises(
        db: SQLiteDatabase,
        workoutId: Long,
        includePrevious: Boolean
    ): List<GymWorkoutExercise> {
        val list = mutableListOf<GymWorkoutExercise>()
        db.rawQuery(
            """
            SELECT id, workout_id, order_index, name, target_sets, target_reps_min, target_reps_max,
                   target_duration_sec, rest_seconds, routine_note, note, tracking_mode, target_weight_kg
            FROM gym_workout_exercises
            WHERE workout_id = ?
            ORDER BY order_index ASC, id ASC
            """.trimIndent(),
            arrayOf(workoutId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val weId = c.getLong(0)
                val exName = c.getString(3)
                val targetDur = c.getIntOrNull(7)
                val sets = loadWorkoutSets(db, weId)
                val prevSets = if (includePrevious) {
                    findPreviousCompletedSets(db, exName, excludeWorkoutId = workoutId)
                } else {
                    emptyList()
                }
                list.add(
                    GymWorkoutExercise(
                        id = weId,
                        workoutId = c.getLong(1),
                        orderIndex = c.getInt(2),
                        name = exName,
                        targetSets = c.getInt(4),
                        targetRepsMin = c.getIntOrNull(5),
                        targetRepsMax = c.getIntOrNull(6),
                        targetDurationSec = targetDur,
                        restSeconds = c.getInt(8),
                        routineNote = c.getStringOrNull(9),
                        note = c.getStringOrNull(10),
                        sets = sets,
                        previousSets = prevSets,
                        trackingMode = ExerciseTrackingMode.fromStored(c.getStringOrNull(11), targetDur),
                        targetWeightKg = c.getDoubleOrNull(12)
                    )
                )
            }
        }
        return list
    }

    private fun loadWorkoutSets(db: SQLiteDatabase, workoutExerciseId: Long): List<GymWorkoutSet> {
        val list = mutableListOf<GymWorkoutSet>()
        db.rawQuery(
            """
            SELECT id, workout_exercise_id, set_number, weight_kg, reps, duration_sec, completed, completed_at, avg_hr_bpm, peak_hr_bpm
            FROM gym_workout_sets
            WHERE workout_exercise_id = ?
            ORDER BY set_number ASC, id ASC
            """.trimIndent(),
            arrayOf(workoutExerciseId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    GymWorkoutSet(
                        id = c.getLong(0),
                        workoutExerciseId = c.getLong(1),
                        setNumber = c.getInt(2),
                        weightKg = c.getDoubleOrNull(3),
                        reps = c.getIntOrNull(4),
                        durationSec = c.getIntOrNull(5),
                        completed = c.getInt(6) == 1,
                        completedAt = c.getLongOrNull(7),
                        avgHrBpm = c.getIntOrNull(8),
                        peakHrBpm = c.getIntOrNull(9)
                    )
                )
            }
        }
        return list
    }

    private fun findPreviousCompletedSets(
        db: SQLiteDatabase,
        exerciseName: String,
        excludeWorkoutId: Long? = null
    ): List<GymSetSnapshot> {
        val normalized = exerciseName.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()

        val sql = buildString {
            append(
                """
                SELECT we.id
                FROM gym_workout_exercises we
                JOIN gym_workouts w ON w.id = we.workout_id
                WHERE LOWER(TRIM(we.name)) = ?
                  AND w.finished_at IS NOT NULL
                """.trimIndent()
            )
            if (excludeWorkoutId != null) {
                append(" AND w.id != ?")
            }
            append(
                """
                  AND EXISTS (
                      SELECT 1 FROM gym_workout_sets ws
                      WHERE ws.workout_exercise_id = we.id AND ws.completed = 1
                  )
                ORDER BY w.finished_at DESC, w.id DESC
                LIMIT 1
                """.trimIndent()
            )
        }

        val args = if (excludeWorkoutId != null) {
            arrayOf(normalized, excludeWorkoutId.toString())
        } else {
            arrayOf(normalized)
        }

        var prevWeId: Long? = null
        db.rawQuery(sql, args).use { c ->
            if (c.moveToFirst()) {
                prevWeId = c.getLong(0)
            }
        }
        val weId = prevWeId ?: return emptyList()

        val result = mutableListOf<GymSetSnapshot>()
        db.rawQuery(
            """
            SELECT weight_kg, reps, duration_sec
            FROM gym_workout_sets
            WHERE workout_exercise_id = ? AND completed = 1
            ORDER BY set_number ASC, id ASC
            """.trimIndent(),
            arrayOf(weId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    GymSetSnapshot(
                        weightKg = c.getDoubleOrNull(0),
                        reps = c.getIntOrNull(1),
                        durationSec = c.getIntOrNull(2)
                    )
                )
            }
        }
        return result
    }

    @Synchronized
    fun startWorkout(
        routineId: Long?,
        customName: String? = null,
        rotationOverrides: Map<Long, Int> = emptyMap()
    ): GymWorkout {
        val db = dbHelper.writableDatabase
        var workoutId: Long

        db.beginTransaction()
        try {
            // Discard any unfinished active workout first
            val activeIds = mutableListOf<Long>()
            db.rawQuery("SELECT id FROM gym_workouts WHERE finished_at IS NULL", null).use { c ->
                while (c.moveToNext()) activeIds.add(c.getLong(0))
            }
            for (aid in activeIds) {
                deleteWorkoutInTransaction(db, aid)
            }

            var routineName = customName?.trim()?.takeIf { it.isNotEmpty() } ?: "Freestyle Workout"
            var routineExercises = emptyList<GymRoutineExercise>()
            if (routineId != null) {
                db.rawQuery(
                    "SELECT name FROM gym_routines WHERE id = ?",
                    arrayOf(routineId.toString())
                ).use { c ->
                    if (c.moveToFirst()) {
                        routineName = customName?.trim()?.takeIf { it.isNotEmpty() } ?: c.getString(0)
                    }
                }
                routineExercises = loadRoutineExercises(db, routineId)
            }

            val now = System.currentTimeMillis()
            val wCv = ContentValues().apply {
                if (routineId != null) put("routine_id", routineId) else putNull("routine_id")
                put("name", routineName)
                put("started_at", now)
                putNull("finished_at")
                putNull("duration_sec")
                putNull("notes")
            }
            workoutId = db.insert("gym_workouts", null, wCv)

            routineExercises.forEachIndexed { index, re ->
                val chosen = re.optionAt(rotationOverrides[re.id] ?: re.nextOptionIndex)
                val weCv = ContentValues().apply {
                    put("workout_id", workoutId)
                    put("order_index", index)
                    put("name", chosen.name)
                    put("target_sets", chosen.targetSets)
                    if (chosen.targetRepsMin != null) put("target_reps_min", chosen.targetRepsMin) else putNull("target_reps_min")
                    if (chosen.targetRepsMax != null) put("target_reps_max", chosen.targetRepsMax) else putNull("target_reps_max")
                    if (chosen.targetDurationSec != null) put("target_duration_sec", chosen.targetDurationSec) else putNull("target_duration_sec")
                    put("rest_seconds", chosen.restSeconds)
                    if (chosen.notes != null) put("routine_note", chosen.notes) else putNull("routine_note")
                    putNull("note")
                    put("tracking_mode", chosen.trackingMode.name)
                    if (chosen.targetWeightKg != null && chosen.trackingMode.usesWeight) {
                        put("target_weight_kg", chosen.targetWeightKg)
                    } else {
                        putNull("target_weight_kg")
                    }
                }
                val weId = db.insert("gym_workout_exercises", null, weCv)

                val prevSets = findPreviousCompletedSets(db, chosen.name, excludeWorkoutId = workoutId)
                val setCount = chosen.targetSets.coerceIn(1, 20)
                for (i in 0 until setCount) {
                    val prev = prevSets.getOrNull(i) ?: prevSets.firstOrNull()
                    val setCv = ContentValues().apply {
                        put("workout_exercise_id", weId)
                        put("set_number", i + 1)
                        val w = if (chosen.trackingMode.usesWeight) (chosen.targetWeightKg ?: prev?.weightKg) else null
                        val r = prev?.reps ?: chosen.targetRepsMin
                        val d = prev?.durationSec ?: chosen.targetDurationSec
                        if (w != null) put("weight_kg", w) else putNull("weight_kg")
                        if (r != null) put("reps", r) else putNull("reps")
                        if (d != null) put("duration_sec", d) else putNull("duration_sec")
                        put("completed", 0)
                    }
                    db.insert("gym_workout_sets", null, setCv)
                }
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        return loadWorkoutHydrated(dbHelper.readableDatabase, workoutId, includePrevious = true)!!
    }

    @Synchronized
    fun updateSet(
        setId: Long,
        weightKg: Double?,
        reps: Int?,
        durationSec: Int?,
        completed: Boolean
    ) {
        val db = dbHelper.writableDatabase
        var existingCompletedAt: Long? = null
        db.rawQuery(
            "SELECT completed_at FROM gym_workout_sets WHERE id = ?",
            arrayOf(setId.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                existingCompletedAt = c.getLongOrNull(0)
            }
        }

        val cv = ContentValues().apply {
            if (weightKg != null) put("weight_kg", weightKg) else putNull("weight_kg")
            if (reps != null) put("reps", reps) else putNull("reps")
            if (durationSec != null) put("duration_sec", durationSec) else putNull("duration_sec")
            put("completed", if (completed) 1 else 0)
            if (completed) {
                put("completed_at", existingCompletedAt ?: System.currentTimeMillis())
            } else {
                putNull("completed_at")
                putNull("avg_hr_bpm")
                putNull("peak_hr_bpm")
            }
        }
        db.update("gym_workout_sets", cv, "id = ?", arrayOf(setId.toString()))
    }

    @Synchronized
    fun completeAllSets(workoutExerciseId: Long) {
        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val incompleteIds = mutableListOf<Long>()
            db.rawQuery(
                "SELECT id FROM gym_workout_sets WHERE workout_exercise_id = ? AND completed = 0 ORDER BY set_number ASC, id ASC",
                arrayOf(workoutExerciseId.toString())
            ).use { c ->
                while (c.moveToNext()) incompleteIds.add(c.getLong(0))
            }
            incompleteIds.forEachIndexed { idx, setId ->
                val cv = ContentValues().apply {
                    put("completed", 1)
                    put("completed_at", now + idx.toLong())
                }
                db.update("gym_workout_sets", cv, "id = ?", arrayOf(setId.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun updateAllSetsWeight(workoutExerciseId: Long, weightKg: Double?) {
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            if (weightKg != null) put("weight_kg", weightKg) else putNull("weight_kg")
        }
        db.update("gym_workout_sets", cv, "workout_exercise_id = ?", arrayOf(workoutExerciseId.toString()))
    }

    @Synchronized
    fun swapWorkoutExerciseOption(workoutExerciseId: Long, option: RoutineExerciseOption) {
        val cleanName = option.name.trim().ifEmpty { "Exercise" }
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            var workoutId: Long? = null
            db.rawQuery(
                "SELECT workout_id FROM gym_workout_exercises WHERE id = ?",
                arrayOf(workoutExerciseId.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    workoutId = c.getLong(0)
                }
            }
            val wid = workoutId ?: return

            val setCount = option.targetSets.coerceIn(1, 20)
            val restSec = option.restSeconds.coerceIn(0, 600)
            val cleanNote = option.notes?.trim()?.takeIf { it.isNotEmpty() }

            val exCv = ContentValues().apply {
                put("name", cleanName)
                put("target_sets", setCount)
                if (option.targetRepsMin != null) put("target_reps_min", option.targetRepsMin) else putNull("target_reps_min")
                if (option.targetRepsMax != null) put("target_reps_max", option.targetRepsMax) else putNull("target_reps_max")
                if (option.targetDurationSec != null) put("target_duration_sec", option.targetDurationSec) else putNull("target_duration_sec")
                put("rest_seconds", restSec)
                if (cleanNote != null) put("routine_note", cleanNote) else putNull("routine_note")
                putNull("note")
                put("tracking_mode", option.trackingMode.name)
                if (option.targetWeightKg != null && option.trackingMode.usesWeight) {
                    put("target_weight_kg", option.targetWeightKg)
                } else {
                    putNull("target_weight_kg")
                }
            }
            db.update("gym_workout_exercises", exCv, "id = ?", arrayOf(workoutExerciseId.toString()))

            db.delete("gym_workout_sets", "workout_exercise_id = ?", arrayOf(workoutExerciseId.toString()))

            val prevSets = findPreviousCompletedSets(db, cleanName, excludeWorkoutId = wid)
            for (i in 0 until setCount) {
                val prev = prevSets.getOrNull(i) ?: prevSets.firstOrNull()
                val setCv = ContentValues().apply {
                    put("workout_exercise_id", workoutExerciseId)
                    put("set_number", i + 1)
                    val w = if (option.trackingMode.usesWeight) (option.targetWeightKg ?: prev?.weightKg) else null
                    val r = prev?.reps ?: option.targetRepsMin
                    val d = prev?.durationSec ?: option.targetDurationSec
                    if (w != null) put("weight_kg", w) else putNull("weight_kg")
                    if (r != null) put("reps", r) else putNull("reps")
                    if (d != null) put("duration_sec", d) else putNull("duration_sec")
                    put("completed", 0)
                }
                db.insert("gym_workout_sets", null, setCv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun updateRoutinePlannedWeights(routineId: Long, updates: List<RoutineWeightChange>) {
        if (updates.isEmpty()) return
        val byNormName = updates.associate { it.exerciseName.trim().lowercase() to it.newWeightKg }
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            var anyUpdated = false
            db.rawQuery(
                """
                SELECT id, name, tracking_mode, target_duration_sec, alternatives_json
                FROM gym_routine_exercises
                WHERE routine_id = ?
                """.trimIndent(),
                arrayOf(routineId.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val rowId = c.getLong(0)
                    val exName = c.getString(1)
                    val mode = ExerciseTrackingMode.fromStored(c.getStringOrNull(2), c.getIntOrNull(3))
                    val altsJson = c.getStringOrNull(4)

                    val rowCv = ContentValues()
                    var rowDirty = false

                    val mappedPrimary = byNormName[exName.trim().lowercase()]
                    if (mappedPrimary != null && mode.usesWeight) {
                        rowCv.put("target_weight_kg", mappedPrimary)
                        rowDirty = true
                    }

                    val alts = deserializeAlternatives(altsJson)
                    if (alts.isNotEmpty()) {
                        var altsDirty = false
                        val updatedAlts = alts.map { opt ->
                            val mappedAlt = byNormName[opt.name.trim().lowercase()]
                            if (mappedAlt != null && opt.trackingMode.usesWeight) {
                                altsDirty = true
                                opt.copy(targetWeightKg = mappedAlt)
                            } else {
                                opt
                            }
                        }
                        if (altsDirty) {
                            val newJson = serializeAlternatives(updatedAlts)
                            if (newJson != null) rowCv.put("alternatives_json", newJson) else rowCv.putNull("alternatives_json")
                            rowDirty = true
                        }
                    }

                    if (rowDirty) {
                        db.update("gym_routine_exercises", rowCv, "id = ?", arrayOf(rowId.toString()))
                        anyUpdated = true
                    }
                }
            }

            if (anyUpdated) {
                val rCv = ContentValues().apply { put("updated_at", System.currentTimeMillis()) }
                db.update("gym_routines", rCv, "id = ?", arrayOf(routineId.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun saveWorkoutHr(workoutId: Long, result: WorkoutHrSyncResult) {
        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val wCv = ContentValues().apply {
                if (result.workoutAvgHrBpm != null) put("avg_hr_bpm", result.workoutAvgHrBpm) else putNull("avg_hr_bpm")
                if (result.workoutMaxHrBpm != null) put("max_hr_bpm", result.workoutMaxHrBpm) else putNull("max_hr_bpm")
                put("hr_synced_at", now)
            }
            db.update("gym_workouts", wCv, "id = ?", arrayOf(workoutId.toString()))

            for ((setId, match) in result.setMatches) {
                val sCv = ContentValues().apply {
                    if (match.avgHrBpm != null) put("avg_hr_bpm", match.avgHrBpm) else putNull("avg_hr_bpm")
                    if (match.peakHrBpm != null) put("peak_hr_bpm", match.peakHrBpm) else putNull("peak_hr_bpm")
                }
                db.update("gym_workout_sets", sCv, "id = ?", arrayOf(setId.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun getCustomExercises(): List<GymCustomExercise> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<GymCustomExercise>()
        db.rawQuery(
            """
            SELECT id, name, normalized_name, media_path, media_mime, notes, created_at, updated_at
            FROM gym_exercises
            ORDER BY LOWER(name) ASC, id ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    GymCustomExercise(
                        id = c.getLong(0),
                        name = c.getString(1),
                        normalizedName = c.getString(2),
                        mediaPath = c.getStringOrNull(3),
                        mediaMime = c.getStringOrNull(4),
                        notes = c.getStringOrNull(5),
                        createdAt = c.getLong(6),
                        updatedAt = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun upsertCustomExercise(
        existingId: Long?,
        name: String,
        mediaPath: String?,
        mediaMime: String?,
        notes: String?
    ): Pair<Long, String?> {
        val cleanName = name.trim().ifEmpty { "Custom Exercise" }
        val normalized = cleanName.lowercase()
        val cleanNotes = notes?.trim()?.takeIf { it.isNotEmpty() }
        val cleanMediaPath = mediaPath?.trim()?.takeIf { it.isNotEmpty() }
        val cleanMediaMime = mediaMime?.trim()?.takeIf { it.isNotEmpty() }
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase

        db.beginTransaction()
        try {
            var targetId: Long? = existingId
            var oldMediaPath: String? = null

            if (targetId == null) {
                db.rawQuery(
                    "SELECT id, media_path FROM gym_exercises WHERE normalized_name = ? LIMIT 1",
                    arrayOf(normalized)
                ).use { c ->
                    if (c.moveToFirst()) {
                        targetId = c.getLong(0)
                        oldMediaPath = c.getStringOrNull(1)
                    }
                }
            } else {
                db.rawQuery(
                    "SELECT media_path FROM gym_exercises WHERE id = ?",
                    arrayOf(targetId.toString())
                ).use { c ->
                    if (c.moveToFirst()) {
                        oldMediaPath = c.getStringOrNull(0)
                    } else {
                        targetId = null
                    }
                }
            }

            val finalId = if (targetId != null) {
                val cv = ContentValues().apply {
                    put("name", cleanName)
                    put("normalized_name", normalized)
                    if (cleanMediaPath != null) put("media_path", cleanMediaPath) else putNull("media_path")
                    if (cleanMediaMime != null) put("media_mime", cleanMediaMime) else putNull("media_mime")
                    if (cleanNotes != null) put("notes", cleanNotes) else putNull("notes")
                    put("updated_at", now)
                }
                db.update("gym_exercises", cv, "id = ?", arrayOf(targetId.toString()))
                targetId!!
            } else {
                val cv = ContentValues().apply {
                    put("name", cleanName)
                    put("normalized_name", normalized)
                    if (cleanMediaPath != null) put("media_path", cleanMediaPath) else putNull("media_path")
                    if (cleanMediaMime != null) put("media_mime", cleanMediaMime) else putNull("media_mime")
                    if (cleanNotes != null) put("notes", cleanNotes) else putNull("notes")
                    put("created_at", now)
                    put("updated_at", now)
                }
                db.insert("gym_exercises", null, cv)
            }

            db.setTransactionSuccessful()
            val stalePath = if (oldMediaPath != null && oldMediaPath != cleanMediaPath) oldMediaPath else null
            return finalId to stalePath
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun deleteCustomExercise(exerciseId: Long): String? {
        val db = dbHelper.writableDatabase
        var oldPath: String? = null
        db.beginTransaction()
        try {
            db.rawQuery(
                "SELECT media_path FROM gym_exercises WHERE id = ?",
                arrayOf(exerciseId.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    oldPath = c.getStringOrNull(0)
                }
            }
            db.delete("gym_exercises", "id = ?", arrayOf(exerciseId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return oldPath
    }

    @Synchronized
    fun addSet(workoutExerciseId: Long) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            var nextNumber = 1
            var lastWeight: Double? = null
            var lastReps: Int? = null
            var lastDuration: Int? = null

            db.rawQuery(
                """
                SELECT set_number, weight_kg, reps, duration_sec
                FROM gym_workout_sets
                WHERE workout_exercise_id = ?
                ORDER BY set_number DESC, id DESC
                LIMIT 1
                """.trimIndent(),
                arrayOf(workoutExerciseId.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    nextNumber = c.getInt(0) + 1
                    lastWeight = c.getDoubleOrNull(1)
                    lastReps = c.getIntOrNull(2)
                    lastDuration = c.getIntOrNull(3)
                }
            }

            if (lastReps == null && lastDuration == null) {
                db.rawQuery(
                    "SELECT target_reps_min, target_duration_sec FROM gym_workout_exercises WHERE id = ?",
                    arrayOf(workoutExerciseId.toString())
                ).use { c ->
                    if (c.moveToFirst()) {
                        lastReps = c.getIntOrNull(0)
                        lastDuration = c.getIntOrNull(1)
                    }
                }
            }

            val cv = ContentValues().apply {
                put("workout_exercise_id", workoutExerciseId)
                put("set_number", nextNumber)
                if (lastWeight != null) put("weight_kg", lastWeight) else putNull("weight_kg")
                if (lastReps != null) put("reps", lastReps) else putNull("reps")
                if (lastDuration != null) put("duration_sec", lastDuration) else putNull("duration_sec")
                put("completed", 0)
            }
            db.insert("gym_workout_sets", null, cv)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun deleteSet(setId: Long) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            var weId: Long? = null
            db.rawQuery(
                "SELECT workout_exercise_id FROM gym_workout_sets WHERE id = ?",
                arrayOf(setId.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    weId = c.getLong(0)
                }
            }
            db.delete("gym_workout_sets", "id = ?", arrayOf(setId.toString()))

            if (weId != null) {
                val remaining = mutableListOf<Long>()
                db.rawQuery(
                    "SELECT id FROM gym_workout_sets WHERE workout_exercise_id = ? ORDER BY set_number ASC, id ASC",
                    arrayOf(weId.toString())
                ).use { c ->
                    while (c.moveToNext()) remaining.add(c.getLong(0))
                }
                remaining.forEachIndexed { idx, id ->
                    val cv = ContentValues().apply { put("set_number", idx + 1) }
                    db.update("gym_workout_sets", cv, "id = ?", arrayOf(id.toString()))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun addExerciseToWorkout(
        workoutId: Long,
        name: String,
        targetSets: Int = 3,
        targetRepsMin: Int? = 8,
        targetRepsMax: Int? = 12,
        targetDurationSec: Int? = null,
        restSeconds: Int = 90,
        trackingMode: ExerciseTrackingMode = if (targetDurationSec != null && targetDurationSec > 0) {
            ExerciseTrackingMode.TIME_ONLY
        } else {
            ExerciseTrackingMode.WEIGHT_REPS
        }
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return

        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            var nextOrder = 0
            db.rawQuery(
                "SELECT COALESCE(MAX(order_index), -1) FROM gym_workout_exercises WHERE workout_id = ?",
                arrayOf(workoutId.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    nextOrder = c.getInt(0) + 1
                }
            }

            val weCv = ContentValues().apply {
                put("workout_id", workoutId)
                put("order_index", nextOrder)
                put("name", cleanName)
                put("target_sets", targetSets.coerceIn(1, 20))
                if (targetRepsMin != null) put("target_reps_min", targetRepsMin) else putNull("target_reps_min")
                if (targetRepsMax != null) put("target_reps_max", targetRepsMax) else putNull("target_reps_max")
                if (targetDurationSec != null) put("target_duration_sec", targetDurationSec) else putNull("target_duration_sec")
                put("rest_seconds", restSeconds.coerceIn(0, 600))
                putNull("routine_note")
                putNull("note")
                put("tracking_mode", trackingMode.name)
            }
            val weId = db.insert("gym_workout_exercises", null, weCv)

            val prevSets = findPreviousCompletedSets(db, cleanName, excludeWorkoutId = workoutId)
            val setCount = targetSets.coerceIn(1, 20)
            for (i in 0 until setCount) {
                val prev = prevSets.getOrNull(i) ?: prevSets.firstOrNull()
                val setCv = ContentValues().apply {
                    put("workout_exercise_id", weId)
                    put("set_number", i + 1)
                    val w = if (trackingMode.usesWeight) prev?.weightKg else null
                    val r = prev?.reps ?: targetRepsMin
                    val d = prev?.durationSec ?: targetDurationSec
                    if (w != null) put("weight_kg", w) else putNull("weight_kg")
                    if (r != null) put("reps", r) else putNull("reps")
                    if (d != null) put("duration_sec", d) else putNull("duration_sec")
                    put("completed", 0)
                }
                db.insert("gym_workout_sets", null, setCv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun removeExerciseFromWorkout(workoutExerciseId: Long) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("gym_workout_sets", "workout_exercise_id = ?", arrayOf(workoutExerciseId.toString()))
            db.delete("gym_workout_exercises", "id = ?", arrayOf(workoutExerciseId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun updateWorkoutExerciseNote(workoutExerciseId: Long, note: String?) {
        val db = dbHelper.writableDatabase
        val clean = note?.trim()?.takeIf { it.isNotEmpty() }
        val cv = ContentValues().apply {
            if (clean != null) put("note", clean) else putNull("note")
        }
        db.update("gym_workout_exercises", cv, "id = ?", arrayOf(workoutExerciseId.toString()))
    }

    @Synchronized
    fun finishWorkout(workoutId: Long, notes: String?): GymWorkout? {
        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        var startedAt = now
        db.rawQuery(
            "SELECT started_at FROM gym_workouts WHERE id = ?",
            arrayOf(workoutId.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                startedAt = c.getLong(0)
            }
        }
        val durationSec = max(1L, (now - startedAt) / 1000L)
        val cleanNotes = notes?.trim()?.takeIf { it.isNotEmpty() }

        val cv = ContentValues().apply {
            put("finished_at", now)
            put("duration_sec", durationSec)
            if (cleanNotes != null) put("notes", cleanNotes) else putNull("notes")
        }
        db.update("gym_workouts", cv, "id = ?", arrayOf(workoutId.toString()))
        return loadWorkoutHydrated(dbHelper.readableDatabase, workoutId, includePrevious = false)
    }

    @Synchronized
    fun discardWorkout(workoutId: Long): Boolean {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val isFinished: Boolean
            db.rawQuery(
                "SELECT finished_at FROM gym_workouts WHERE id = ?",
                arrayOf(workoutId.toString())
            ).use { c ->
                if (!c.moveToFirst()) return false
                isFinished = !c.isNull(0)
            }
            if (isFinished) return false
            deleteWorkoutInTransaction(db, workoutId)
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun deleteWorkout(workoutId: Long) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            deleteWorkoutInTransaction(db, workoutId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun deleteWorkoutInTransaction(db: SQLiteDatabase, workoutId: Long) {
        val weIds = mutableListOf<Long>()
        db.rawQuery(
            "SELECT id FROM gym_workout_exercises WHERE workout_id = ?",
            arrayOf(workoutId.toString())
        ).use { c ->
            while (c.moveToNext()) weIds.add(c.getLong(0))
        }
        for (weId in weIds) {
            db.delete("gym_workout_sets", "workout_exercise_id = ?", arrayOf(weId.toString()))
        }
        db.delete("gym_workout_exercises", "workout_id = ?", arrayOf(workoutId.toString()))
        db.delete("gym_workouts", "id = ?", arrayOf(workoutId.toString()))
    }

    private fun Cursor.getStringOrNull(idx: Int): String? = if (isNull(idx)) null else getString(idx)
    private fun Cursor.getIntOrNull(idx: Int): Int? = if (isNull(idx)) null else getInt(idx)
    private fun Cursor.getLongOrNull(idx: Int): Long? = if (isNull(idx)) null else getLong(idx)
    private fun Cursor.getDoubleOrNull(idx: Int): Double? = if (isNull(idx)) null else getDouble(idx)
}
