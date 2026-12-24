package app.tolv.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutHrrCalculatorTest {

    @Test
    fun steadyHardRideUsesFitbitPostWorkoutSeriesAndIgnoresOldPreSurgeBug() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 40 * 60_000L

        // Watch recorded flat steady-state 155 bpm during ride and stopped right at endMs
        val watchSamples = (0..40).map { min ->
            (startMs + min * 60_000L) to 155
        }

        // Tracker has continuous HR before and after endMs (steady 155 -> 127 at 1m -> 112 at 2m)
        val fitbitSamples = listOf(
            (endMs - 120_000L) to 155,
            (endMs - 60_000L) to 155,
            (endMs - 10_000L) to 155,
            endMs to 155,
            (endMs + 30_000L) to 140,
            (endMs + 55_000L) to 128,
            (endMs + 60_000L) to 127,
            (endMs + 65_000L) to 126,
            (endMs + 115_000L) to 113,
            (endMs + 120_000L) to 112,
            (endMs + 125_000L) to 111
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = watchSamples,
            postWorkoutSamples = fitbitSamples,
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0,
            postSourceLabel = "Fitbit"
        )

        assertEquals(155, hrr.peakBpm)
        assertEquals(28, hrr.drop1MinBpm)
        assertEquals(43, hrr.drop2MinBpm)
        assertEquals("GOOD (-28 BPM / 1m)", hrr.rating)
        assertTrue(hrr.clinicalNote.contains("Fitbit"))
    }

    @Test
    fun singleSampleOpticalSpikeAtPeakIsSmoothedOutByMedian() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 20 * 60_000L

        val samples = listOf(
            (endMs - 15_000L) to 150,
            (endMs - 10_000L) to 151,
            (endMs - 5_000L) to 192, // 1-second optical spike
            endMs to 150,
            (endMs + 5_000L) to 149,
            (endMs + 55_000L) to 121,
            (endMs + 60_000L) to 120,
            (endMs + 65_000L) to 119,
            (endMs + 120_000L) to 105
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = samples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals(150, hrr.peakBpm)
        assertEquals(30, hrr.drop1MinBpm)
        assertEquals("STRONG (-30 BPM / 1m)", hrr.rating)
    }

    @Test
    fun slowFatiguedRecoveryIsReportedHonestlyAsSlow() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 30 * 60_000L

        val samples = listOf(
            (endMs - 10_000L) to 145,
            endMs to 145,
            (endMs + 5_000L) to 144,
            (endMs + 55_000L) to 137,
            (endMs + 60_000L) to 137,
            (endMs + 65_000L) to 136,
            (endMs + 120_000L) to 130
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = samples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals(145, hrr.peakBpm)
        assertEquals(8, hrr.drop1MinBpm)
        assertEquals(15, hrr.drop2MinBpm)
        assertEquals("SLOW (-8 BPM / 1m)", hrr.rating)
    }

    @Test
    fun lowIntensityWalkReturnsLowIntensityAndNeverNegative() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 20 * 60_000L

        val samples = listOf(
            (endMs - 20_000L) to 84,
            endMs to 84,
            (endMs + 60_000L) to 98,
            (endMs + 120_000L) to 90
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = samples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals("LOW INTENSITY", hrr.rating)
        assertEquals(0, hrr.drop1MinBpm)
        assertEquals(0, hrr.drop2MinBpm)
    }

    @Test
    fun hrRisesAfterStoppingReturnsNoDrop() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 30 * 60_000L

        val samples = listOf(
            (endMs - 10_000L) to 130,
            endMs to 130,
            (endMs + 60_000L) to 138,
            (endMs + 120_000L) to 125
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = samples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals("NO DROP", hrr.rating)
        assertEquals(0, hrr.drop1MinBpm)
    }

    @Test
    fun preStopCooldownFindsLateExertionPeak() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 30 * 60_000L
        val sprintPeakMs = endMs - 150_000L

        val samples = listOf(
            (sprintPeakMs - 30_000L) to 148,
            (sprintPeakMs - 5_000L) to 156,
            sprintPeakMs to 156,
            (sprintPeakMs + 5_000L) to 155,
            (sprintPeakMs + 60_000L) to 130,
            (sprintPeakMs + 120_000L) to 115,
            (endMs - 10_000L) to 96,
            endMs to 94,
            (endMs + 60_000L) to 86
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = samples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals(156, hrr.peakBpm)
        assertEquals(26, hrr.drop1MinBpm)
        assertEquals(41, hrr.drop2MinBpm)
        assertEquals("GOOD (-26 BPM / 1m)", hrr.rating)
    }

    @Test
    fun noPostWorkoutSamplesFallsBackToInWorkoutRestInterval() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 35 * 60_000L
        val setEndMs = startMs + 15 * 60_000L

        val workoutSamples = listOf(
            (setEndMs - 10_000L) to 148,
            setEndMs to 148,
            (setEndMs + 5_000L) to 147,
            (setEndMs + 60_000L) to 124,
            (setEndMs + 120_000L) to 112,
            endMs to 138
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = workoutSamples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals(148, hrr.peakBpm)
        assertEquals(24, hrr.drop1MinBpm)
        assertEquals(36, hrr.drop2MinBpm)
        assertEquals("INTERVAL (-24 BPM / 1m)", hrr.rating)
    }

    @Test
    fun noPostWorkoutAndNoRestPauseReturnsNoRecoveryData() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 25 * 60_000L

        val workoutSamples = (0..25).map { min ->
            (startMs + min * 60_000L) to 150
        }

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = workoutSamples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals("NO RECOVERY DATA", hrr.rating)
        assertEquals(0, hrr.drop1MinBpm)
    }

    @Test
    fun roundedEndTimeLateFinishFindsPostEndDescent() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 60 * 60_000L

        val samples = listOf(
            (endMs - 60_000L) to 152,
            endMs to 155,
            (endMs + 60_000L) to 156,
            (endMs + 85_000L) to 157,
            (endMs + 90_000L) to 157,
            (endMs + 95_000L) to 156,
            (endMs + 120_000L) to 142,
            (endMs + 145_000L) to 130,
            (endMs + 150_000L) to 129,
            (endMs + 155_000L) to 128,
            (endMs + 205_000L) to 113,
            (endMs + 210_000L) to 112,
            (endMs + 215_000L) to 111,
            (endMs + 270_000L) to 105,
            (endMs + 330_000L) to 108
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = samples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertTrue(hrr.drop1MinBpm in 26..29)
        assertTrue(hrr.drop2MinBpm in 43..46)
        assertTrue(hrr.rating.startsWith("GOOD"))
    }

    @Test
    fun midWorkoutRallyDipDoesNotStealPostWorkoutRecovery() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 45 * 60_000L

        val samples = listOf(
            (endMs - 240_000L) to 164,
            (endMs - 210_000L) to 159,
            (endMs - 180_000L) to 154,
            (endMs - 120_000L) to 157,
            (endMs - 60_000L) to 155,
            (endMs - 5_000L) to 155,
            endMs to 155,
            (endMs + 5_000L) to 154,
            (endMs + 55_000L) to 124,
            (endMs + 60_000L) to 123,
            (endMs + 65_000L) to 122,
            (endMs + 115_000L) to 109,
            (endMs + 120_000L) to 108,
            (endMs + 125_000L) to 107
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = samples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals(155, hrr.peakBpm)
        assertEquals(32, hrr.drop1MinBpm)
        assertEquals(47, hrr.drop2MinBpm)
        assertTrue(hrr.rating.startsWith("STRONG"))
    }

    @Test
    fun twoStageCooldownPrefersPrimaryHighHrDescentOverLateLowWalkDrop() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 50 * 60_000L

        val samples = listOf(
            (endMs - 10_000L) to 158,
            endMs to 158,
            (endMs + 5_000L) to 157,
            (endMs + 55_000L) to 131,
            (endMs + 60_000L) to 130,
            (endMs + 65_000L) to 129,
            (endMs + 115_000L) to 121,
            (endMs + 120_000L) to 120,
            (endMs + 125_000L) to 119,
            (endMs + 180_000L) to 124,
            (endMs + 240_000L) to 124,
            (endMs + 300_000L) to 106,
            (endMs + 360_000L) to 98
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = samples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals(158, hrr.peakBpm)
        assertEquals(28, hrr.drop1MinBpm)
        assertEquals(38, hrr.drop2MinBpm)
    }

    @Test
    fun flatHighPlateauBeforeStoppingAnchorsAtDropShoulder() {
        val startMs = 1_700_000_000_000L
        val endMs = startMs + 40 * 60_000L

        val samples = listOf(
            (endMs - 30_000L) to 155,
            endMs to 155,
            (endMs + 30_000L) to 155,
            (endMs + 60_000L) to 155,
            (endMs + 85_000L) to 155,
            (endMs + 90_000L) to 155,
            (endMs + 95_000L) to 154,
            (endMs + 145_000L) to 127,
            (endMs + 150_000L) to 126,
            (endMs + 155_000L) to 125,
            (endMs + 205_000L) to 111,
            (endMs + 210_000L) to 110,
            (endMs + 215_000L) to 109,
            (endMs + 270_000L) to 104
        )

        val hrr = WorkoutHrrCalculator.calculateHrr(
            workoutSamples = samples,
            postWorkoutSamples = emptyList(),
            startMs = startMs,
            endMs = endMs,
            restingHrBpm = 60.0
        )

        assertEquals(155, hrr.peakBpm)
        assertEquals(29, hrr.drop1MinBpm)
        assertEquals(45, hrr.drop2MinBpm)
    }
}
