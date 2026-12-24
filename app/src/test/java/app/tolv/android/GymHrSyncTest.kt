package app.tolv.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class GymHrSyncTest {

    @Test
    fun correlateRepSetsWithOpticalLagAndTimedSets() {
        val t0 = 1_700_000_000_000L
        val set1Done = t0 + 120_000L
        val set2Done = t0 + 300_000L
        val plankDone = t0 + 500_000L
        val finishedAt = t0 + 600_000L

        val workout = GymWorkout(
            id = 1L,
            routineId = 1L,
            name = "Push",
            startedAt = t0,
            finishedAt = finishedAt,
            durationSec = 600L,
            notes = null,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 10L,
                    workoutId = 1L,
                    orderIndex = 0,
                    name = "Bench Press",
                    targetSets = 2,
                    targetRepsMin = 6,
                    targetRepsMax = 8,
                    targetDurationSec = null,
                    restSeconds = 120,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 10L, 1, 80.0, 8, null, completed = true, completedAt = set1Done),
                        GymWorkoutSet(2L, 10L, 2, 80.0, 8, null, completed = true, completedAt = set2Done),
                        GymWorkoutSet(3L, 10L, 3, 80.0, 8, null, completed = false, completedAt = null)
                    ),
                    previousSets = emptyList()
                ),
                GymWorkoutExercise(
                    id = 11L,
                    workoutId = 1L,
                    orderIndex = 1,
                    name = "Plank",
                    targetSets = 1,
                    targetRepsMin = null,
                    targetRepsMax = null,
                    targetDurationSec = 60,
                    restSeconds = 60,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(4L, 11L, 1, null, null, 60, completed = true, completedAt = plankDone)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val samples = listOf(
            // Noise outside valid range should be ignored
            (t0 + 10_000L) to 15,
            (t0 + 20_000L) to 95,
            // Set 1 window: [set1Done - 45s, set1Done + 15s]
            (set1Done - 20_000L) to 120,
            (set1Done - 5_000L) to 136,
            (set1Done + 10_000L) to 148, // optical HR lag peak
            // Rest dip (outside set windows)
            (set1Done + 60_000L) to 105,
            // Set 2 window
            (set2Done - 15_000L) to 132,
            (set2Done + 8_000L) to 154,
            // Plank 60s window: [plankDone - 65s, plankDone + 15s]
            (plankDone - 55_000L) to 112,
            (plankDone - 10_000L) to 126
        )

        val result = GymHrSync.correlateWorkoutHeartRate(workout, samples)
        assertEquals(9, result.sampleCount)
        assertEquals(154, result.workoutMaxHrBpm)
        assertEquals(125, result.workoutAvgHrBpm)

        val m1 = result.setMatches[1L]!!
        assertEquals(135, m1.avgHrBpm)
        assertEquals(148, m1.peakHrBpm)

        val m2 = result.setMatches[2L]!!
        assertEquals(143, m2.avgHrBpm)
        assertEquals(154, m2.peakHrBpm)

        assertNull(result.setMatches[3L]) // uncompleted set not matched

        val m4 = result.setMatches[4L]!!
        assertEquals(119, m4.avgHrBpm)
        assertEquals(126, m4.peakHrBpm)
    }

    @Test
    fun tightBackToBackSetsClampWindowAndFallbackSparseSampling() {
        val t0 = 1_700_000_000_000L
        val set1Done = t0 + 60_000L
        val set2Done = set1Done + 20_000L // only 20s later
        val set3Done = t0 + 400_000L

        val workout = GymWorkout(
            id = 2L,
            routineId = null,
            name = "Quick",
            startedAt = t0,
            finishedAt = t0 + 500_000L,
            durationSec = 500L,
            notes = null,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 20L,
                    workoutId = 2L,
                    orderIndex = 0,
                    name = "Curl",
                    targetSets = 3,
                    targetRepsMin = 10,
                    targetRepsMax = 12,
                    targetDurationSec = null,
                    restSeconds = 60,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 20L, 1, 15.0, 10, null, completed = true, completedAt = set1Done),
                        GymWorkoutSet(2L, 20L, 2, 15.0, 10, null, completed = true, completedAt = set2Done),
                        GymWorkoutSet(3L, 20L, 3, 15.0, 10, null, completed = true, completedAt = set3Done)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val samples = listOf(
            // For set 1 only (should not be included in set 2 due to clamping to prevCompletedAt + 10s)
            (set1Done - 5_000L) to 118,
            // Between set 1 + 10s and set 2 + 15s
            (set2Done) to 140,
            // Sparse sample 40s after set 3 (outside +15s window, within ±60s nearest fallback)
            (set3Done + 40_000L) to 133
        )

        val result = GymHrSync.correlateWorkoutHeartRate(workout, samples)
        assertEquals(140, result.setMatches[2L]?.avgHrBpm)
        assertEquals(140, result.setMatches[2L]?.peakHrBpm)
        // Nearest fallback for set 3
        assertEquals(133, result.setMatches[3L]?.avgHrBpm)
        assertEquals(133, result.setMatches[3L]?.peakHrBpm)
    }

    @Test
    fun emptySamplesReturnsNulls() {
        val workout = GymWorkout(
            id = 3L,
            routineId = null,
            name = "Empty",
            startedAt = 1000L,
            finishedAt = 2000L,
            durationSec = 1L,
            notes = null,
            exercises = emptyList()
        )
        val result = GymHrSync.correlateWorkoutHeartRate(workout, emptyList())
        assertEquals(0, result.sampleCount)
        assertNull(result.workoutAvgHrBpm)
        assertNull(result.workoutMaxHrBpm)
        assertTrue(result.setMatches.isEmpty())
    }

    @Test
    fun mergeWorkoutSessionsLinksOverlappingWatchSessionWithoutDuplicating() {
        val t0 = Instant.parse("2026-12-10T10:00:00Z")
        val guidedPush = GymWorkout(
            id = 1L,
            routineId = 1L,
            name = "Upper Push",
            startedAt = t0.toEpochMilli(),
            finishedAt = t0.plusSeconds(3000).toEpochMilli(),
            durationSec = 3000L,
            notes = null,
            exercises = emptyList()
        )
        val overlappingWatchGym = WorkoutSessionItem(
            id = "hc-1",
            title = "Strength Training",
            exerciseType = 58,
            startTime = t0.plusSeconds(120),
            endTime = t0.plusSeconds(2900),
            durationMinutes = 46L,
            packageName = "com.heytap.health.international"
        )
        val separateCycling = WorkoutSessionItem(
            id = "hc-2",
            title = "Cycling",
            exerciseType = 4,
            startTime = Instant.parse("2026-12-09T17:00:00Z"),
            endTime = Instant.parse("2026-12-09T17:50:00Z"),
            durationMinutes = 50L,
            packageName = "com.heytap.health.international"
        )

        val merged = GymHrSync.mergeWorkoutSessions(
            guided = listOf(guidedPush),
            watch = listOf(overlappingWatchGym, separateCycling)
        )

        assertEquals(2, merged.size)
        val first = merged[0] as UnifiedSessionItem.Guided
        assertEquals(1L, first.workout.id)
        assertEquals("hc-1", first.linkedWatchSession?.id)

        val second = merged[1] as UnifiedSessionItem.WatchOnly
        assertEquals("hc-2", second.session.id)
    }

    @Test
    fun computeExerciseTimeWindowsClampsSequentialExercisesAndHandlesTimedSets() {
        val t0 = Instant.parse("2026-12-12T17:00:00Z").toEpochMilli()
        val workout = GymWorkout(
            id = 10L,
            routineId = 1L,
            name = "Push & Core",
            startedAt = t0,
            finishedAt = t0 + 20 * 60_000L,
            durationSec = 1200L,
            notes = null,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 101L,
                    workoutId = 10L,
                    orderIndex = 0,
                    name = "Bench Press",
                    targetSets = 2,
                    targetRepsMin = 6,
                    targetRepsMax = 8,
                    targetDurationSec = null,
                    restSeconds = 120,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 101L, 1, 80.0, 8, null, completed = true, completedAt = t0 + 120_000L),
                        GymWorkoutSet(2L, 101L, 2, 85.0, 7, null, completed = true, completedAt = t0 + 360_000L)
                    ),
                    previousSets = emptyList()
                ),
                GymWorkoutExercise(
                    id = 102L,
                    workoutId = 10L,
                    orderIndex = 1,
                    name = "Plank",
                    targetSets = 2,
                    targetRepsMin = null,
                    targetRepsMax = null,
                    targetDurationSec = 60,
                    restSeconds = 60,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        // Quick transition 20s after Bench Press finished; duration 60s would look back 65s without clamping
                        GymWorkoutSet(3L, 102L, 1, null, null, 60, completed = true, completedAt = t0 + 380_000L),
                        GymWorkoutSet(4L, 102L, 2, null, null, 60, completed = true, completedAt = t0 + 500_000L)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val windows = GymHrSync.computeExerciseTimeWindows(workout)
        assertEquals(2, windows.size)

        val benchWin = windows[101L]!!
        // First set at +120s minus default 45s = +75s; ends at +360s
        assertEquals(t0 + 75_000L, benchWin.startMs)
        assertEquals(t0 + 360_000L, benchWin.endMs)

        val plankWin = windows[102L]!!
        // Clamped to prevEndMs + 10s = +370s so exercises never overlap
        assertEquals(t0 + 370_000L, plankWin.startMs)
        assertEquals(t0 + 500_000L, plankWin.endMs)
    }

    @Test
    fun computeExerciseTimeWindowsHandlesOutOfOrderExercisesAndEmptyCompletedAt() {
        val t0 = Instant.parse("2026-12-12T17:00:00Z").toEpochMilli()
        val workout = GymWorkout(
            id = 11L,
            routineId = 1L,
            name = "Mixed",
            startedAt = t0,
            finishedAt = t0 + 15 * 60_000L,
            durationSec = 900L,
            notes = null,
            exercises = listOf(
                // OrderIndex 0 actually performed AFTER OrderIndex 1
                GymWorkoutExercise(
                    id = 201L, workoutId = 11L, orderIndex = 0, name = "Squat",
                    targetSets = 1, targetRepsMin = 5, targetRepsMax = 5,
                    targetDurationSec = null, restSeconds = 120, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 201L, 1, 100.0, 5, null, completed = true, completedAt = t0 + 480_000L)
                    ),
                    previousSets = emptyList()
                ),
                GymWorkoutExercise(
                    id = 202L, workoutId = 11L, orderIndex = 1, name = "Warmup Row",
                    targetSets = 1, targetRepsMin = 10, targetRepsMax = 10,
                    targetDurationSec = null, restSeconds = 60, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(2L, 202L, 1, 40.0, 10, null, completed = true, completedAt = t0 + 20_000L)
                    ),
                    previousSets = emptyList()
                ),
                // Skipped / un-timestamped exercise should be omitted
                GymWorkoutExercise(
                    id = 203L, workoutId = 11L, orderIndex = 2, name = "Skipped Curl",
                    targetSets = 2, targetRepsMin = 10, targetRepsMax = 12,
                    targetDurationSec = null, restSeconds = 60, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(3L, 203L, 1, 15.0, 10, null, completed = false, completedAt = null)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val windows = GymHrSync.computeExerciseTimeWindows(workout)
        assertEquals(2, windows.size)
        // Warmup at +20s gets clamped to workout.startedAt (t0)
        assertEquals(t0, windows[202L]!!.startMs)
        assertEquals(t0 + 20_000L, windows[202L]!!.endMs)
        assertEquals(t0 + 435_000L, windows[201L]!!.startMs)
        assertEquals(t0 + 480_000L, windows[201L]!!.endMs)
        assertNull(windows[203L])
    }

    @Test
    fun batchTickedExerciseExpandsWindowAndSplitsSetHrAcrossWindow() {
        val t0 = Instant.parse("2026-12-12T17:00:00Z").toEpochMilli()
        val ellipticalDone = t0 + 300_000L
        val benchSet1Done = t0 + 570_000L
        val benchSet2Done = t0 + 572_000L // ticked 2s later after finishing all sets

        val workout = GymWorkout(
            id = 12L,
            routineId = 1L,
            name = "Full Body",
            startedAt = t0,
            finishedAt = t0 + 620_000L,
            durationSec = 620L,
            notes = null,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 301L, workoutId = 12L, orderIndex = 0, name = "Elliptical",
                    targetSets = 1, targetRepsMin = null, targetRepsMax = null,
                    targetDurationSec = 300, restSeconds = 60, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(3001L, 301L, 1, null, null, 300, completed = true, completedAt = ellipticalDone)
                    ),
                    previousSets = emptyList()
                ),
                GymWorkoutExercise(
                    id = 302L, workoutId = 12L, orderIndex = 1, name = "Bench Press",
                    targetSets = 2, targetRepsMin = 10, targetRepsMax = 12,
                    targetDurationSec = null, restSeconds = 90, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(3002L, 302L, 1, 60.0, 12, null, completed = true, completedAt = benchSet1Done),
                        GymWorkoutSet(3003L, 302L, 2, 60.0, 12, null, completed = true, completedAt = benchSet2Done)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val windows = GymHrSync.computeExerciseTimeWindows(workout)
        assertEquals(2, windows.size)
        val benchWin = windows[302L]!!
        assertEquals(t0 + 310_000L, benchWin.startMs)
        assertEquals(t0 + 572_000L, benchWin.endMs)

        val samples = listOf(
            (t0 + 200_000L) to 125,
            // Bench slice 1: [t0 + 310s, t0 + 441s]
            (t0 + 350_000L) to 138,
            (t0 + 400_000L) to 146,
            // Bench slice 2: [t0 + 441s, t0 + 587s]
            (t0 + 480_000L) to 148,
            (t0 + 530_000L) to 160,
            (t0 + 575_000L) to 122 // HR already dropping when picking up phone
        )

        val result = GymHrSync.correlateWorkoutHeartRate(workout, samples)
        assertEquals(125, result.setMatches[3001L]?.avgHrBpm)
        assertEquals(142, result.setMatches[3002L]?.avgHrBpm)
        assertEquals(146, result.setMatches[3002L]?.peakHrBpm)
        assertEquals(143, result.setMatches[3003L]?.avgHrBpm)
        assertEquals(160, result.setMatches[3003L]?.peakHrBpm)
    }

    @Test
    fun batchTickedFirstExerciseCapsLongIdleLookbackAndRespectsSetNumberOrder() {
        val t0 = Instant.parse("2026-12-12T17:00:00Z").toEpochMilli()
        val set2DoneFirst = t0 + 1_200_000L // +20m after workout start
        val set1DoneSecond = t0 + 1_203_000L // tapped Set 2 before Set 1, 3s apart

        val workout = GymWorkout(
            id = 13L,
            routineId = 1L,
            name = "Legs",
            startedAt = t0,
            finishedAt = t0 + 1_260_000L,
            durationSec = 1260L,
            notes = null,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 401L, workoutId = 13L, orderIndex = 0, name = "Squat",
                    targetSets = 2, targetRepsMin = 8, targetRepsMax = 10,
                    targetDurationSec = null, restSeconds = 90, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(4001L, 401L, 1, 80.0, 10, null, completed = true, completedAt = set1DoneSecond),
                        GymWorkoutSet(4002L, 401L, 2, 80.0, 10, null, completed = true, completedAt = set2DoneFirst)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val windows = GymHrSync.computeExerciseTimeWindows(workout)
        val squatWin = windows[401L]!!
        // 2 rep sets cap lookback at 8 min (480s) -> [t0 + 1_203_000 - 480_000, t0 + 1_203_000]
        assertEquals(t0 + 723_000L, squatWin.startMs)
        assertEquals(t0 + 1_203_000L, squatWin.endMs)

        val samples = listOf(
            // Idle HR before the capped 8m window must not dilute Set 1
            (t0 + 300_000L) to 85,
            // Slice 1: [t0 + 723s, t0 + 963s] -> Set 1 by setNumber
            (t0 + 800_000L) to 134,
            // Slice 2: [t0 + 963s, t0 + 1218s] -> Set 2 by setNumber
            (t0 + 1_080_000L) to 152
        )

        val result = GymHrSync.correlateWorkoutHeartRate(workout, samples)
        assertEquals(134, result.setMatches[4001L]?.avgHrBpm)
        assertEquals(134, result.setMatches[4001L]?.peakHrBpm)
        assertEquals(152, result.setMatches[4002L]?.avgHrBpm)
        assertEquals(152, result.setMatches[4002L]?.peakHrBpm)
    }
}
