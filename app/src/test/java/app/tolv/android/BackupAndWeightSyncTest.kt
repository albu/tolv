package app.tolv.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupAndWeightSyncTest {

    @Test
    fun backupValidation_acceptsCurrentSchemaAndRejectsInvalidVersions() {
        BackupManager.validateSchemaVersion(BackupManager.SCHEMA_VERSION)

        listOf(-1, 0, BackupManager.SCHEMA_VERSION + 1).forEach { bad ->
            var threw = false
            try {
                BackupManager.validateSchemaVersion(bad)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected schema version $bad to throw", threw)
        }
    }

    @Test
    fun sanitizeProfileValues_clampsBoundsFixesInvertedRangeAndBlankName() {
        val sanitized = BackupManager.sanitizeProfileValues(
            name = "   ",
            heightCm = 40.0,
            age = 150,
            isMale = false,
            minWeightKg = 110.0,
            maxWeightKg = 90.0,
            vo2Max = 120.0,
            restingHr = 10.0
        )

        assertEquals(ProfileRepository.DEFAULT_PROFILE.name, sanitized.name)
        assertEquals(100.0, sanitized.heightCm, 0.001)
        assertEquals(100, sanitized.age)
        assertFalse(sanitized.isMale)
        assertEquals(110.0, sanitized.minWeightKg, 0.001)
        assertEquals(115.0, sanitized.maxWeightKg, 0.001)
        assertEquals(95.0, sanitized.vo2Max, 0.001)
        assertEquals(30.0, sanitized.restingHr, 0.001)
    }

    @Test
    fun backupRowValidatorsAndRoutineRemapping_handleValidAndMalformedInputs() {
        assertTrue(BackupManager.isValidMeasurementRow("2026-12-01T08:00:00Z", 82.4))
        assertFalse(BackupManager.isValidMeasurementRow("", 82.4))
        assertFalse(BackupManager.isValidMeasurementRow("2026-12-01T08:00:00Z", 12.0))
        assertFalse(BackupManager.isValidMeasurementRow("2026-12-01T08:00:00Z", 350.0))

        assertTrue(BackupManager.isValidAnthroRow("2026-12-01T08:00:00Z", 88.0, 38.0))
        assertFalse(BackupManager.isValidAnthroRow("   ", 88.0, 38.0))
        assertFalse(BackupManager.isValidAnthroRow("2026-12-01T08:00:00Z", 15.0, 38.0))
        assertFalse(BackupManager.isValidAnthroRow("2026-12-01T08:00:00Z", 88.0, 10.0))

        val idMap = mapOf(10L to 101L, 20L to 202L)
        assertEquals(101L, BackupManager.remapRoutineId(10L, idMap))
        assertNull(BackupManager.remapRoutineId(99L, idMap))
        assertNull(BackupManager.remapRoutineId(null, idMap))
    }

    @Test
    fun weightSync_detectsIncreasedLastCompletedSetWeightAndIgnoresUnchangedOrNonWeighted() {
        val workout = GymWorkout(
            id = 1L,
            routineId = 5L,
            name = "Full Body",
            startedAt = 1_000_000L,
            finishedAt = 4_000_000L,
            durationSec = 3000L,
            notes = null,
            exercises = listOf(
                // Weight progressed 18 -> 20 kg on ramped final completed set
                GymWorkoutExercise(
                    id = 1L,
                    workoutId = 1L,
                    orderIndex = 0,
                    name = "Bench Press (Dumbbell)",
                    targetSets = 2,
                    targetRepsMin = 12,
                    targetRepsMax = 12,
                    targetDurationSec = null,
                    restSeconds = 90,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 1L, 1, 18.0, 12, null, completed = true, completedAt = 1_500_000L),
                        GymWorkoutSet(2L, 1L, 2, 20.0, 12, null, completed = true, completedAt = 1_800_000L)
                    ),
                    previousSets = emptyList(),
                    trackingMode = ExerciseTrackingMode.WEIGHT_REPS,
                    targetWeightKg = 18.0
                ),
                // Unchanged within 0.05 kg threshold -> skipped
                GymWorkoutExercise(
                    id = 2L,
                    workoutId = 1L,
                    orderIndex = 1,
                    name = "Lat Pulldown",
                    targetSets = 2,
                    targetRepsMin = 12,
                    targetRepsMax = 12,
                    targetDurationSec = null,
                    restSeconds = 90,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(3L, 2L, 1, 50.02, 12, null, completed = true, completedAt = 2_000_000L)
                    ),
                    previousSets = emptyList(),
                    trackingMode = ExerciseTrackingMode.WEIGHT_REPS,
                    targetWeightKg = 50.0
                ),
                // Incomplete set -> ignored
                GymWorkoutExercise(
                    id = 3L,
                    workoutId = 1L,
                    orderIndex = 2,
                    name = "Seated Row",
                    targetSets = 2,
                    targetRepsMin = 12,
                    targetRepsMax = 12,
                    targetDurationSec = null,
                    restSeconds = 90,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(4L, 3L, 1, 60.0, 12, null, completed = false)
                    ),
                    previousSets = emptyList(),
                    trackingMode = ExerciseTrackingMode.WEIGHT_REPS,
                    targetWeightKg = 55.0
                ),
                // Bodyweight exercise -> ignored
                GymWorkoutExercise(
                    id = 4L,
                    workoutId = 1L,
                    orderIndex = 3,
                    name = "Back Extension",
                    targetSets = 2,
                    targetRepsMin = 12,
                    targetRepsMax = 12,
                    targetDurationSec = null,
                    restSeconds = 90,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(5L, 4L, 1, 10.0, 12, null, completed = true, completedAt = 2_500_000L)
                    ),
                    previousSets = emptyList(),
                    trackingMode = ExerciseTrackingMode.BODYWEIGHT_REPS,
                    targetWeightKg = null
                )
            )
        )

        val updates = GymRoutineWeightSync.computeUpdates(workout)
        assertEquals(1, updates.size)
        assertEquals("Bench Press (Dumbbell)", updates[0].exerciseName)
        assertEquals(18.0, updates[0].oldWeightKg!!, 0.001)
        assertEquals(20.0, updates[0].newWeightKg, 0.001)
    }
}
