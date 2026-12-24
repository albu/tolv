package app.tolv.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BiometricsInsightsTest {

    @Test
    fun weightTrendSummary_classifiesOptimalTooFastPlateauGainingAndShortSpan() {
        val optimal = BiometricsInsights.computeWeightTrendSummary(
            listOf(
                WeightTrendPoint(epochDays = 100, weightKg = 102.0, trendMassKg = 102.0),
                WeightTrendPoint(epochDays = 114, weightKg = 100.5, trendMassKg = 100.8)
            )
        )
        assertEquals(-1.2, optimal.trendDeltaKg!!, 0.01)
        assertEquals(-0.6, optimal.weeklyRateKg!!, 0.01)
        assertEquals(PaceStatus.OPTIMAL, optimal.paceStatus)

        val tooFast = BiometricsInsights.computeWeightTrendSummary(
            listOf(
                WeightTrendPoint(epochDays = 100, weightKg = 102.0, trendMassKg = 102.0),
                WeightTrendPoint(epochDays = 107, weightKg = 100.0, trendMassKg = 100.6)
            )
        )
        assertEquals(PaceStatus.TOO_FAST, tooFast.paceStatus)

        val maintenance = BiometricsInsights.computeWeightTrendSummary(
            listOf(
                WeightTrendPoint(epochDays = 100, weightKg = 100.0, trendMassKg = 100.0),
                WeightTrendPoint(epochDays = 114, weightKg = 100.2, trendMassKg = 100.1)
            )
        )
        assertEquals(PaceStatus.MAINTENANCE, maintenance.paceStatus)

        val gaining = BiometricsInsights.computeWeightTrendSummary(
            listOf(
                WeightTrendPoint(epochDays = 100, weightKg = 100.0, trendMassKg = 100.0),
                WeightTrendPoint(epochDays = 114, weightKg = 101.2, trendMassKg = 101.0)
            )
        )
        assertEquals(PaceStatus.GAINING, gaining.paceStatus)

        val shortSpan = BiometricsInsights.computeWeightTrendSummary(
            listOf(
                WeightTrendPoint(epochDays = 100, weightKg = 100.5, trendMassKg = 100.4),
                WeightTrendPoint(epochDays = 104, weightKg = 100.0, trendMassKg = 100.1)
            )
        )
        assertEquals(-0.3, shortSpan.trendDeltaKg!!, 0.01)
        assertNull(shortSpan.weeklyRateKg)
        assertEquals(PaceStatus.CALIBRATING, shortSpan.paceStatus)
    }

    private val testProfile = UserProfile(
        name = "Alex",
        heightCm = 180.0,
        age = 32,
        isMale = true,
        minWeightKg = 60.0,
        maxWeightKg = 120.0
    )

    @Test
    fun weightRangeFilter_checksBounds() {
        assertTrue(BiophysicsEngine.isWithinProfileWeightRange(testProfile, 85.0))
        assertTrue(!BiophysicsEngine.isWithinProfileWeightRange(testProfile, 55.0))
        assertTrue(!BiophysicsEngine.isWithinProfileWeightRange(testProfile, 125.0))
    }

    @Test
    fun tapeBodyFat_averagesNavyAndRfmAndComputesLeanMass() {
        val nullSummary = BiometricsInsights.computeTapeBodyFat(
            profile = testProfile,
            anthro = null,
            refWeightKg = 85.0
        )
        assertNull(nullSummary.primaryPct)
        assertNull(nullSummary.tapeLeanMassKg)

        val anthro = BiophysicsEngine.calculateAnthropometrics(
            profile = testProfile,
            waistCm = 92.0,
            neckCm = 40.0,
            customTimestamp = "2026-12-12 08:00:00"
        )
        val summary = BiometricsInsights.computeTapeBodyFat(
            profile = testProfile,
            anthro = anthro,
            refWeightKg = 85.0
        )
        val expectedRfm = BiophysicsEngine.calculateRfmBodyFatPct(true, 180.0, 92.0)
        val expectedPrimary = kotlin.math.round(((anthro.navyBodyFatPct + expectedRfm) / 2.0) * 10.0) / 10.0
        assertEquals(expectedPrimary, summary.primaryPct!!, 0.01)
        assertEquals(anthro.navyBodyFatPct, summary.navyPct!!, 0.01)
        assertEquals(expectedRfm, summary.rfmPct!!, 0.01)
        assertEquals(85.0 - summary.tapeFatMassKg!!, summary.tapeLeanMassKg!!, 0.05)
    }

    @Test
    fun waistDeltaCm_usesEarliestWithin60DaysAndNullForSingleEntry() {
        val m1 = BiophysicsEngine.calculateAnthropometrics(
            profile = testProfile,
            waistCm = 90.0,
            neckCm = 40.0,
            customTimestamp = "2026-12-12 08:00:00"
        )
        assertNull(BiometricsInsights.computeWaistDeltaCm(listOf(m1)))

        val m2 = BiophysicsEngine.calculateAnthropometrics(
            profile = testProfile,
            waistCm = 92.5,
            neckCm = 40.0,
            customTimestamp = "2026-11-15 08:00:00"
        )
        val mTooOld = BiophysicsEngine.calculateAnthropometrics(
            profile = testProfile,
            waistCm = 98.0,
            neckCm = 40.0,
            customTimestamp = "2026-08-01 08:00:00"
        )
        assertEquals(-2.5, BiometricsInsights.computeWaistDeltaCm(listOf(m1, m2, mTooOld))!!, 0.01)
    }

    @Test
    fun strengthRetention_tracksRisingHeldDipAndIgnoresNonWeightedOrIncompleteSets() {
        val singleSession = makeWorkout(
            id = 1L,
            finishedAt = 1_000_000L,
            exercises = listOf(
                makeWeightedExercise("Bench Press", 60.0, 10, completed = true)
            )
        )
        assertEquals(
            StrengthStatus.CALIBRATING,
            BiometricsInsights.computeStrengthRetention(listOf(singleSession)).status
        )

        // Timed + bodyweight + incomplete exercises must be ignored
        val nonWeightedAndIncomplete = makeWorkout(
            id = 2L,
            finishedAt = 2_000_000L,
            exercises = listOf(
                makeWeightedExercise("Bench Press", 60.0, 10, completed = true),
                GymWorkoutExercise(
                    id = 2L,
                    workoutId = 2L,
                    orderIndex = 1,
                    name = "Elliptical",
                    targetSets = 1,
                    targetRepsMin = null,
                    targetRepsMax = null,
                    targetDurationSec = 300,
                    restSeconds = 0,
                    routineNote = null,
                    note = null,
                    sets = listOf(GymWorkoutSet(1L, 2L, 1, null, null, 300, completed = true)),
                    previousSets = emptyList(),
                    trackingMode = ExerciseTrackingMode.TIME_ONLY
                ),
                makeWeightedExercise("Lat Pulldown", 50.0, 12, completed = false)
            )
        )
        val heldSummary = BiometricsInsights.computeStrengthRetention(listOf(singleSession, nonWeightedAndIncomplete))
        assertEquals(StrengthStatus.HELD, heldSummary.status)
        assertEquals(1, heldSummary.trackedExerciseCount)
        assertEquals(0.0, heldSummary.avgChangePct!!, 0.01)

        val risingSession = makeWorkout(
            id = 3L,
            finishedAt = 3_000_000L,
            exercises = listOf(
                makeWeightedExercise("Bench Press", 65.0, 10, completed = true)
            )
        )
        val risingSummary = BiometricsInsights.computeStrengthRetention(listOf(singleSession, risingSession))
        assertEquals(StrengthStatus.RISING, risingSummary.status)
        assertTrue(risingSummary.avgChangePct!! > 5.0)

        val dipSession = makeWorkout(
            id = 4L,
            finishedAt = 4_000_000L,
            exercises = listOf(
                makeWeightedExercise("Bench Press", 52.5, 8, completed = true)
            )
        )
        val dipSummary = BiometricsInsights.computeStrengthRetention(listOf(singleSession, dipSession))
        assertEquals(StrengthStatus.DIP, dipSummary.status)
        assertTrue(dipSummary.avgChangePct!! < -2.5)
    }

    @Test
    fun exerciseHistory_matchesCaseInsensitiveOrdersNewestFirstAndComputesE1rmAndHr() {
        val w1 = makeWorkout(
            id = 1L,
            finishedAt = 1_000_000L,
            exercises = listOf(
                makeWeightedExercise("Bench Press", 60.0, 10, completed = true)
            )
        )
        val w2 = makeWorkout(
            id = 2L,
            finishedAt = 2_000_000L,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 2L, workoutId = 2L, orderIndex = 0, name = "  bench press ",
                    targetSets = 3, targetRepsMin = 8, targetRepsMax = 12, targetDurationSec = null,
                    restSeconds = 90, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 2L, 1, 65.0, 10, null, completed = true, completedAt = 2_000_000L, avgHrBpm = 132, peakHrBpm = 148),
                        GymWorkoutSet(2L, 2L, 2, 65.0, 8, null, completed = true, completedAt = 2_000_001L, avgHrBpm = 138, peakHrBpm = 156),
                        GymWorkoutSet(3L, 2L, 3, 70.0, 12, null, completed = false) // incomplete ignored
                    ),
                    previousSets = emptyList(),
                    trackingMode = ExerciseTrackingMode.WEIGHT_REPS
                )
            )
        )

        val history = BiometricsInsights.computeExerciseHistory("BENCH PRESS", listOf(w1, w2))
        assertEquals(2, history.size)
        // Newest first
        assertEquals(2L, history[0].workoutId)
        assertEquals(2, history[0].completedSets.size)
        assertEquals(65.0 * (1.0 + 10.0 / 30.0), history[0].bestE1rmKg!!, 0.1)
        assertEquals(65.0 * 10 + 65.0 * 8, history[0].totalVolumeKg, 0.1)
        assertEquals(156, history[0].peakHrBpm)

        assertEquals(1L, history[1].workoutId)
        assertNull(history[1].peakHrBpm)
    }

    private fun makeWorkout(
        id: Long,
        finishedAt: Long,
        exercises: List<GymWorkoutExercise>
    ) = GymWorkout(
        id = id,
        routineId = 1L,
        name = "Gym $id",
        startedAt = finishedAt - 3_600_000L,
        finishedAt = finishedAt,
        durationSec = 3600L,
        notes = null,
        exercises = exercises
    )

    private fun makeWeightedExercise(
        name: String,
        weightKg: Double,
        reps: Int,
        completed: Boolean
    ) = GymWorkoutExercise(
        id = 1L,
        workoutId = 1L,
        orderIndex = 0,
        name = name,
        targetSets = 1,
        targetRepsMin = reps,
        targetRepsMax = reps,
        targetDurationSec = null,
        restSeconds = 90,
        routineNote = null,
        note = null,
        sets = listOf(
            GymWorkoutSet(
                id = 1L,
                workoutExerciseId = 1L,
                setNumber = 1,
                weightKg = weightKg,
                reps = reps,
                durationSec = null,
                completed = completed
            )
        ),
        previousSets = emptyList(),
        trackingMode = ExerciseTrackingMode.WEIGHT_REPS
    )
}
