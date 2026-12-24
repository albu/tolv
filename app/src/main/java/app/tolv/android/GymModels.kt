package app.tolv.android

enum class ExerciseTrackingMode {
    WEIGHT_REPS,
    BODYWEIGHT_REPS,
    TIME_ONLY,
    WEIGHT_TIME;

    val isTimed: Boolean get() = this == TIME_ONLY || this == WEIGHT_TIME
    val usesWeight: Boolean get() = this == WEIGHT_REPS || this == WEIGHT_TIME

    companion object {
        fun fromStored(raw: String?, targetDurationSec: Int?): ExerciseTrackingMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: if (targetDurationSec != null && targetDurationSec > 0) TIME_ONLY else WEIGHT_REPS
        }
    }
}

data class RoutineExerciseOption(
    val name: String,
    val targetSets: Int,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val targetDurationSec: Int?,
    val restSeconds: Int,
    val notes: String?,
    val trackingMode: ExerciseTrackingMode = if (targetDurationSec != null && targetDurationSec > 0) {
        ExerciseTrackingMode.TIME_ONLY
    } else {
        ExerciseTrackingMode.WEIGHT_REPS
    },
    val targetWeightKg: Double? = null
)

object GymRoutineRotation {
    fun computeNextOptionIndex(
        options: List<RoutineExerciseOption>,
        lastWorkoutExerciseNames: List<String>
    ): Int {
        if (options.size <= 1 || lastWorkoutExerciseNames.isEmpty()) return 0
        val lastNorm = lastWorkoutExerciseNames.map { it.trim().lowercase() }.toSet()
        for (i in options.indices) {
            if (options[i].name.trim().lowercase() in lastNorm) {
                return (i + 1) % options.size
            }
        }
        return 0
    }
}

data class GymRoutineExercise(
    val id: Long,
    val routineId: Long,
    val orderIndex: Int,
    val name: String,
    val targetSets: Int,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val targetDurationSec: Int?,
    val restSeconds: Int,
    val notes: String?,
    val trackingMode: ExerciseTrackingMode = if (targetDurationSec != null && targetDurationSec > 0) {
        ExerciseTrackingMode.TIME_ONLY
    } else {
        ExerciseTrackingMode.WEIGHT_REPS
    },
    val targetWeightKg: Double? = null,
    val alternatives: List<RoutineExerciseOption> = emptyList(),
    val nextOptionIndex: Int = 0
) {
    val hasRotation: Boolean get() = alternatives.isNotEmpty()

    fun primaryOption(): RoutineExerciseOption = RoutineExerciseOption(
        name = name,
        targetSets = targetSets,
        targetRepsMin = targetRepsMin,
        targetRepsMax = targetRepsMax,
        targetDurationSec = targetDurationSec,
        restSeconds = restSeconds,
        notes = notes,
        trackingMode = trackingMode,
        targetWeightKg = targetWeightKg
    )

    fun allOptions(): List<RoutineExerciseOption> = listOf(primaryOption()) + alternatives

    fun optionAt(index: Int): RoutineExerciseOption {
        val all = allOptions()
        return all[index.coerceIn(0, all.lastIndex)]
    }
}

data class GymRoutine(
    val id: Long,
    val name: String,
    val description: String?,
    val revision: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val lastPerformedAt: Long?,
    val exercises: List<GymRoutineExercise>
)

data class GymSetSnapshot(
    val weightKg: Double?,
    val reps: Int?,
    val durationSec: Int?
)

data class GymWorkoutSet(
    val id: Long,
    val workoutExerciseId: Long,
    val setNumber: Int,
    val weightKg: Double?,
    val reps: Int?,
    val durationSec: Int?,
    val completed: Boolean,
    val completedAt: Long? = null,
    val avgHrBpm: Int? = null,
    val peakHrBpm: Int? = null
)

data class GymWorkoutExercise(
    val id: Long,
    val workoutId: Long,
    val orderIndex: Int,
    val name: String,
    val targetSets: Int,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val targetDurationSec: Int?,
    val restSeconds: Int,
    val routineNote: String?,
    val note: String?,
    val sets: List<GymWorkoutSet>,
    val previousSets: List<GymSetSnapshot>,
    val trackingMode: ExerciseTrackingMode = if (targetDurationSec != null && targetDurationSec > 0) {
        ExerciseTrackingMode.TIME_ONLY
    } else {
        ExerciseTrackingMode.WEIGHT_REPS
    },
    val targetWeightKg: Double? = null
)

data class GymWorkout(
    val id: Long,
    val routineId: Long?,
    val name: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val durationSec: Long?,
    val notes: String?,
    val exercises: List<GymWorkoutExercise>,
    val avgHrBpm: Int? = null,
    val maxHrBpm: Int? = null,
    val hrSyncedAt: Long? = null
)

data class GymCustomExercise(
    val id: Long,
    val name: String,
    val normalizedName: String,
    val mediaPath: String?,
    val mediaMime: String?,
    val notes: String?,
    val createdAt: Long,
    val updatedAt: Long
)

data class SetHrMatch(
    val avgHrBpm: Int?,
    val peakHrBpm: Int?
)

data class ExerciseTimeWindow(
    val workoutExerciseId: Long,
    val startMs: Long,
    val endMs: Long
) {
    val durationSec: Long get() = ((endMs - startMs) / 1000L).coerceAtLeast(0L)
}

data class WorkoutHrSyncResult(
    val workoutAvgHrBpm: Int?,
    val workoutMaxHrBpm: Int?,
    val setMatches: Map<Long, SetHrMatch>,
    val sampleCount: Int
)

data class ParsedRoutineExercise(
    val name: String,
    val targetSets: Int,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val targetDurationSec: Int?,
    val restSeconds: Int,
    val notes: String?,
    val trackingMode: ExerciseTrackingMode = if (targetDurationSec != null && targetDurationSec > 0) {
        ExerciseTrackingMode.TIME_ONLY
    } else {
        ExerciseTrackingMode.WEIGHT_REPS
    },
    val targetWeightKg: Double? = null,
    val alternatives: List<RoutineExerciseOption> = emptyList()
) {
    fun toOption(): RoutineExerciseOption = RoutineExerciseOption(
        name = name,
        targetSets = targetSets,
        targetRepsMin = targetRepsMin,
        targetRepsMax = targetRepsMax,
        targetDurationSec = targetDurationSec,
        restSeconds = restSeconds,
        notes = notes,
        trackingMode = trackingMode,
        targetWeightKg = targetWeightKg
    )
}

data class ParsedRoutine(
    val name: String,
    val description: String?,
    val exercises: List<ParsedRoutineExercise>
)

data class ImportRoutineRequest(
    val name: String,
    val description: String?,
    val existingRoutineId: Long?,
    val exercises: List<ParsedRoutineExercise>
)

data class BiometricsSnapshot(
    val userName: String,
    val age: Int,
    val heightCm: Double,
    val isMale: Boolean,
    val latestWeightKg: Double?,
    val trendWeightKg: Double?,
    val bodyFatPct: Double?,
    val ffmKg: Double?,
    val smmKg: Double?,
    val waistCm: Double?,
    val restingHrBpm: Double?,
    val hrvRmssdMs: Double?,
    val sleepMinutes: Long?,
    val sleepNadirHr: Double?,
    val avgDailySteps7d: Long?,
    val recentCardioSummary: List<String>
)

data class RoutineWeightChange(
    val exerciseName: String,
    val oldWeightKg: Double?,
    val newWeightKg: Double
)

object GymRoutineWeightSync {
    fun computeUpdates(workout: GymWorkout): List<RoutineWeightChange> {
        val out = mutableListOf<RoutineWeightChange>()
        for (ex in workout.exercises) {
            if (!ex.trackingMode.usesWeight) continue
            val lastDoneWeight = ex.sets
                .filter { it.completed && it.weightKg != null && it.weightKg > 0.0 }
                .sortedBy { it.setNumber }
                .lastOrNull()
                ?.weightKg
                ?: continue
            val oldWeight = ex.targetWeightKg
            if (oldWeight == null || kotlin.math.abs(lastDoneWeight - oldWeight) >= 0.05) {
                out.add(
                    RoutineWeightChange(
                        exerciseName = ex.name,
                        oldWeightKg = oldWeight,
                        newWeightKg = lastDoneWeight
                    )
                )
            }
        }
        return out
    }
}
