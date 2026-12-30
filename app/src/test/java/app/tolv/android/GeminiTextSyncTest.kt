package app.tolv.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class GeminiTextSyncTest {

    @Test
    fun parseCanonicalMultiRoutine() {
        val input = """
            === ROUTINE: Upper Push ===
            Notes: Keep shoulder blades pinned
            - Barbell Bench Press | 4x6-8 | rest 150s | Pause 1s on chest
            - Incline Dumbbell Press | 3x8-10 | rest 90s
            - Plank | 3x60s | rest 60s

            === ROUTINE: Lower Strength ===
            - Barbell Squat | 4x5 | rest 180s
            - Romanian Deadlift | 3x8-10 | rest 120s
        """.trimIndent()

        val routines = GeminiTextSync.parseRoutinesText(input)
        assertEquals(2, routines.size)

        val push = routines[0]
        assertEquals("Upper Push", push.name)
        assertEquals("Keep shoulder blades pinned", push.description)
        assertEquals(3, push.exercises.size)

        assertEquals("Barbell Bench Press", push.exercises[0].name)
        assertEquals(4, push.exercises[0].targetSets)
        assertEquals(6, push.exercises[0].targetRepsMin)
        assertEquals(8, push.exercises[0].targetRepsMax)
        assertNull(push.exercises[0].targetDurationSec)
        assertEquals(150, push.exercises[0].restSeconds)
        assertEquals("Pause 1s on chest", push.exercises[0].notes)

        assertEquals("Plank", push.exercises[2].name)
        assertEquals(3, push.exercises[2].targetSets)
        assertNull(push.exercises[2].targetRepsMin)
        assertEquals(60, push.exercises[2].targetDurationSec)
        assertEquals(60, push.exercises[2].restSeconds)

        val lower = routines[1]
        assertEquals("Lower Strength", lower.name)
        assertEquals(2, lower.exercises.size)
        assertEquals(5, lower.exercises[0].targetRepsMin)
        assertEquals(5, lower.exercises[0].targetRepsMax)
        assertEquals(180, lower.exercises[0].restSeconds)
    }

    @Test
    fun parseConversationalReplyWithCodeFenceAndMarkdown() {
        val input = """
            Sure! Based on your HRV and goals, here is an updated pull day:

            ### Rationale
            Focusing on upper back and rear delts while keeping fatigue manageable.

            ```text
            === WORKOUT: Pull Day A ===
            Notes: Controlled eccentric on rows
            1. **Weighted Pull-Ups** | 4x6-8 | rest 2m | Add belt weight when all 8 hit
            2. **Chest-Supported Row** | 3x10-12 | rest 90s
            3. **Dead Hang** | 2x1m30s | rest 60s
            4. **Chin-Ups** | 3xAMRAP | rest 90s
            ```

            Let me know how your joints feel after week 1!
        """.trimIndent()

        val routines = GeminiTextSync.parseRoutinesText(input)
        assertEquals(1, routines.size)

        val pull = routines[0]
        assertEquals("Pull Day A", pull.name)
        assertEquals("Controlled eccentric on rows", pull.description)
        assertEquals(4, pull.exercises.size)

        assertEquals("Weighted Pull-Ups", pull.exercises[0].name)
        assertEquals(120, pull.exercises[0].restSeconds)
        assertEquals("Add belt weight when all 8 hit", pull.exercises[0].notes)

        assertEquals("Dead Hang", pull.exercises[2].name)
        assertEquals(90, pull.exercises[2].targetDurationSec)

        assertEquals("Chin-Ups", pull.exercises[3].name)
        assertNull(pull.exercises[3].targetRepsMin)
        assertEquals("AMRAP", pull.exercises[3].notes)
    }

    @Test
    fun parseNonPipeFallbackAndHeaderlessBullets() {
        val nonPipe = """
            ## Full Body Express
            - Goblet Squat: 3x10-12 (rest 90s) - Deep pause
            - Push-Ups - 3 sets of 12-15 reps, rest 1:30
            * Side Plank | 3x2min | rest 45s
        """.trimIndent()

        val routines = GeminiTextSync.parseRoutinesText(nonPipe)
        assertEquals(1, routines.size)
        assertEquals("Full Body Express", routines[0].name)
        assertEquals(3, routines[0].exercises.size)

        assertEquals("Goblet Squat", routines[0].exercises[0].name)
        assertEquals(10, routines[0].exercises[0].targetRepsMin)
        assertEquals(12, routines[0].exercises[0].targetRepsMax)
        assertEquals(90, routines[0].exercises[0].restSeconds)
        assertEquals("Deep pause", routines[0].exercises[0].notes)

        assertEquals("Push-Ups", routines[0].exercises[1].name)
        assertEquals(12, routines[0].exercises[1].targetRepsMin)
        assertEquals(15, routines[0].exercises[1].targetRepsMax)
        assertEquals(90, routines[0].exercises[1].restSeconds)

        assertEquals("Side Plank", routines[0].exercises[2].name)
        assertEquals(120, routines[0].exercises[2].targetDurationSec)
        assertEquals(45, routines[0].exercises[2].restSeconds)

        val headerless = """
            - Bench Press | 3x8 | rest 120s
            - Barbell Row | 3x10 | rest 90s
        """.trimIndent()
        val fallback = GeminiTextSync.parseRoutinesText(headerless)
        assertEquals(1, fallback.size)
        assertEquals("Imported Routine", fallback[0].name)
        assertEquals(2, fallback[0].exercises.size)
    }

    @Test
    fun buildAskGeminiPromptRespectsToggles() {
        val bio = BiometricsSnapshot(
            userName = "Alex",
            age = 35,
            heightCm = 180.0,
            isMale = true,
            latestWeightKg = 101.4,
            trendWeightKg = 101.8,
            bodyFatPct = 26.5,
            ffmKg = 74.5,
            smmKg = 42.1,
            waistCm = 96.0,
            restingHrBpm = 56.0,
            hrvRmssdMs = 48.2,
            sleepMinutes = 435L,
            sleepNadirHr = 51.0,
            avgDailySteps7d = 8400L,
            recentCardioSummary = listOf("Cycling 45m avg 138bpm")
        )
        val routine = GymRoutine(
            id = 1L,
            name = "Upper Push",
            description = null,
            revision = 1,
            createdAt = 0L,
            updatedAt = 0L,
            lastPerformedAt = null,
            exercises = listOf(
                GymRoutineExercise(1L, 1L, 0, "Bench Press", 4, 6, 8, null, 150, null)
            )
        )

        val full = GeminiTextSync.buildAskGeminiPrompt(
            request = "3-day hypertrophy split",
            biometrics = bio,
            includeBiometrics = true,
            existingRoutines = listOf(routine),
            includeExistingRoutines = true
        )
        assertTrue(full.contains("3-day hypertrophy split"))
        assertTrue(full.contains("=== BIOMETRICS & RECOVERY (TOLV) ==="))
        assertTrue(full.contains("101.4 kg"))
        assertTrue(full.contains("=== CURRENT ROUTINES ==="))
        assertTrue(full.contains("=== ROUTINE: Upper Push ==="))

        val minimal = GeminiTextSync.buildAskGeminiPrompt(
            request = "Quick dumbbell push day",
            biometrics = bio,
            includeBiometrics = false,
            existingRoutines = listOf(routine),
            includeExistingRoutines = false
        )
        assertFalse(minimal.contains("BIOMETRICS"))
        assertFalse(minimal.contains("CURRENT ROUTINES"))
        assertTrue(minimal.contains("Quick dumbbell push day"))
    }

    @Test
    fun buildProgressExportIncludesCompletedSetsAndBiometrics() {
        val bio = BiometricsSnapshot(
            userName = "Alex",
            age = 35,
            heightCm = 180.0,
            isMale = true,
            latestWeightKg = 100.5,
            trendWeightKg = 101.0,
            bodyFatPct = 25.8,
            ffmKg = 74.6,
            smmKg = 42.3,
            waistCm = null,
            restingHrBpm = 55.0,
            hrvRmssdMs = 52.0,
            sleepMinutes = 420L,
            sleepNadirHr = 50.0,
            avgDailySteps7d = 9100L,
            recentCardioSummary = emptyList()
        )
        val workout = GymWorkout(
            id = 10L,
            routineId = 1L,
            name = "Upper Push",
            startedAt = Instant.parse("2026-12-10T10:00:00Z").toEpochMilli(),
            finishedAt = Instant.parse("2026-12-10T10:48:00Z").toEpochMilli(),
            durationSec = 2880L,
            notes = "Shoulder felt solid",
            exercises = listOf(
                GymWorkoutExercise(
                    id = 100L,
                    workoutId = 10L,
                    orderIndex = 0,
                    name = "Bench Press",
                    targetSets = 3,
                    targetRepsMin = 6,
                    targetRepsMax = 8,
                    targetDurationSec = null,
                    restSeconds = 150,
                    routineNote = null,
                    note = "Last rep slow",
                    sets = listOf(
                        GymWorkoutSet(1L, 100L, 1, 80.0, 8, null, completed = true),
                        GymWorkoutSet(2L, 100L, 2, 82.5, 7, null, completed = true),
                        GymWorkoutSet(3L, 100L, 3, 82.5, 6, null, completed = false)
                    ),
                    previousSets = emptyList()
                ),
                GymWorkoutExercise(
                    id = 101L,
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
                        GymWorkoutSet(4L, 101L, 1, null, null, 60, completed = true)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val report = GeminiTextSync.buildProgressExportText(
            workouts = listOf(workout),
            currentRoutines = emptyList(),
            biometrics = bio,
            scopeLabel = "Last workout",
            userNote = "Should I bump bench to 85kg next week?",
            includeBiometrics = true,
            includeCurrentRoutines = false,
            askForUpdatedRoutines = true,
            zoneId = ZoneId.of("UTC")
        )

        assertTrue(report.contains("=== BIOMETRICS & RECOVERY (TOLV) ==="))
        assertTrue(report.contains("Workout: Upper Push | 2026-12-10 10:48 | 48 min"))
        assertTrue(report.contains("Workout notes: Shoulder felt solid"))
        assertTrue(report.contains("- Bench Press (target 3x6-8): 80kg x 8, 82.5kg x 7 [note: Last rep slow]"))
        assertFalse(report.contains("82.5kg x 6")) // uncompleted set excluded
        assertTrue(report.contains("- Plank (target 2x60s): 60s"))
        assertTrue(report.contains("Should I bump bench to 85kg next week?"))
        assertTrue(report.contains("=== ROUTINE: Upper Push ==="))
    }

    @Test
    fun buildProgressExportIncludesWorkoutAndSetHrWhenSynced() {
        val workoutWithHr = GymWorkout(
            id = 11L,
            routineId = 1L,
            name = "Pull",
            startedAt = Instant.parse("2026-12-10T12:00:00Z").toEpochMilli(),
            finishedAt = Instant.parse("2026-12-10T12:40:00Z").toEpochMilli(),
            durationSec = 2400L,
            notes = null,
            avgHrBpm = 128,
            maxHrBpm = 156,
            hrSyncedAt = Instant.parse("2026-12-10T12:41:00Z").toEpochMilli(),
            exercises = listOf(
                GymWorkoutExercise(
                    id = 200L,
                    workoutId = 11L,
                    orderIndex = 0,
                    name = "Pull-Up",
                    targetSets = 2,
                    targetRepsMin = 8,
                    targetRepsMax = 10,
                    targetDurationSec = null,
                    restSeconds = 120,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(10L, 200L, 1, null, 8, null, completed = true, avgHrBpm = 136, peakHrBpm = 148),
                        GymWorkoutSet(11L, 200L, 2, null, 7, null, completed = true, avgHrBpm = 142, peakHrBpm = null)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val report = GeminiTextSync.buildProgressExportText(
            workouts = listOf(workoutWithHr),
            currentRoutines = emptyList(),
            biometrics = null,
            scopeLabel = "Last workout",
            userNote = "",
            includeBiometrics = false,
            includeCurrentRoutines = false,
            askForUpdatedRoutines = false,
            zoneId = ZoneId.of("UTC")
        )

        assertTrue(report.contains("Workout: Pull | 2026-12-10 12:40 | 40 min | HR avg 128 / peak 156 bpm"))
        assertTrue(report.contains("- Pull-Up (target 2x8-10): BW x 8 (148 bpm), BW x 7 (142 bpm)"))
    }

    @Test
    fun buildProgressExportIncludesWatchCardioSection() {
        val watchRide = WorkoutSessionItem(
            id = "w-1",
            title = "Cycling",
            exerciseType = 4,
            startTime = Instant.parse("2026-12-09T18:30:00Z"),
            endTime = Instant.parse("2026-12-09T19:22:00Z"),
            durationMinutes = 52L,
            packageName = "com.heytap.health.international"
        )

        val report = GeminiTextSync.buildProgressExportText(
            workouts = emptyList(),
            currentRoutines = emptyList(),
            biometrics = null,
            scopeLabel = "Last 7 days",
            userNote = "",
            includeBiometrics = false,
            includeCurrentRoutines = false,
            askForUpdatedRoutines = false,
            zoneId = ZoneId.of("UTC"),
            watchWorkouts = listOf(watchRide)
        )

        assertTrue(report.contains("1 workout(s)"))
        assertTrue(report.contains("=== WATCH / CARDIO WORKOUTS ==="))
        assertTrue(report.contains("- 2026-12-09 18:30 | Cycling | 52 min"))
    }

    @Test
    fun buildWorkoutHrCheckupTextForWatchBadminton() {
        val bio = BiometricsSnapshot(
            userName = "Alex",
            age = 35,
            heightCm = 180.0,
            isMale = true,
            latestWeightKg = 100.5,
            trendWeightKg = 101.0,
            bodyFatPct = 25.8,
            ffmKg = 74.6,
            smmKg = 42.3,
            waistCm = null,
            restingHrBpm = 56.0,
            hrvRmssdMs = 29.0,
            sleepMinutes = 489L,
            sleepNadirHr = 42.0,
            avgDailySteps7d = 8500L,
            recentCardioSummary = emptyList()
        )
        val start = Instant.parse("2026-12-11T18:00:00Z")
        val end = Instant.parse("2026-12-11T19:00:00Z")
        val hrPoints = (0 until 60).map { min ->
            val bpm = when {
                min < 30 -> 138
                min < 50 -> 151
                else -> 161
            }
            HeartRatePoint(
                epochMs = start.plusSeconds(min * 60L).toEpochMilli(),
                bpm = bpm,
                minuteOffset = min
            )
        }
        val analysis = WorkoutAnalysis(
            id = "b-1",
            title = "Badminton",
            sportName = "Badminton",
            startTime = start,
            endTime = end,
            durationMinutes = 60L,
            avgHrBpm = 145,
            peakHrBpm = 163,
            minHrBpm = 98,
            totalCaloriesKcal = 715.0,
            activeCaloriesKcal = 620.0,
            burnRateKcalPerMin = 11.9,
            distanceMeters = 1392.0,
            stepsCount = 1745L,
            hrPoints = hrPoints,
            zones = HeartRateZones(
                z1Minutes = 4.0, z1Pct = 6.7,
                z2Minutes = 14.0, z2Pct = 23.3,
                z3Minutes = 24.0, z3Pct = 40.0,
                z4Minutes = 18.0, z4Pct = 30.0,
                z5Minutes = 0.0, z5Pct = 0.0
            ),
            recovery = HeartRateRecovery(
                peakBpm = 155,
                peakTimeIso = end.toString(),
                drop1MinBpm = 0,
                drop2MinBpm = 8,
                rating = "NO DROP",
                clinicalNote = "HR stayed elevated after stopping (155 -> 156 bpm at 1 min), likely due to continued movement."
            ),
            drillInsight = "Mixed multi-intensity session",
            packageName = "com.fitbit.FitbitMobile",
            watchCaloriesKcal = 786.0
        )

        val text = GeminiTextSync.buildWorkoutHrCheckupText(
            analysis = analysis,
            guidedWorkout = null,
            biometrics = bio,
            zoneId = ZoneId.of("UTC")
        )

        assertTrue(text.contains("=== BIOMETRICS & RECOVERY (TOLV) ==="))
        assertTrue(text.contains("=== WORKOUT HR TELEMETRY ==="))
        assertTrue(text.contains("Session: Badminton | 2026-12-11 18:00–19:00 | 60 min | Source: Fitbit"))
        assertTrue(text.contains("Tanaka HRmax 184 bpm"))
        assertTrue(text.contains("Avg 145 bpm (79% HRmax) | Peak 163 bpm (89% HRmax) | Min 98 bpm"))
        assertTrue(text.contains("30 min >=150 bpm"))
        assertTrue(text.contains("10 min >=160 bpm"))
        assertTrue(text.contains("Cardiac Drift: 1st half avg 138 bpm -> 2nd half avg 154 bpm (+16 bpm)"))
        assertTrue(text.contains("- Z1 (<110):"))
        assertTrue(text.contains("- Z4 (147-165):"))
        assertTrue(text.contains("- Z5 (>=166):"))
        assertTrue(text.contains("HR Timeline (10-min avg/peak bpm):"))
        assertTrue(text.contains("Post-Workout HRR: Baseline 155 bpm | HRR60: 0 bpm | HRR120: -8 bpm | Rating: NO DROP"))
        assertTrue(text.contains("715 kcal (11.9 kcal/min)"))
        assertTrue(text.contains("Watch 786 kcal"))
        assertTrue(text.contains("1.39 km"))
        assertFalse(text.contains("steps"))
        assertFalse(text.contains("=== EXERCISES & SETS ==="))
    }

    @Test
    fun buildWorkoutHrCheckupTextForGuidedWorkout() {
        val start = Instant.parse("2026-12-11T16:00:00Z")
        val end = Instant.parse("2026-12-11T16:45:00Z")
        val analysis = WorkoutAnalysis(
            id = "g-1",
            title = "Upper Push",
            sportName = "Strength",
            startTime = start,
            endTime = end,
            durationMinutes = 45L,
            avgHrBpm = 124,
            peakHrBpm = 152,
            minHrBpm = 88,
            totalCaloriesKcal = 340.0,
            activeCaloriesKcal = 280.0,
            burnRateKcalPerMin = 7.6,
            distanceMeters = null,
            stepsCount = null,
            hrPoints = emptyList(),
            zones = HeartRateZones(10.0, 22.0, 20.0, 44.0, 12.0, 27.0, 3.0, 7.0, 0.0, 0.0),
            recovery = HeartRateRecovery(145, end.toString(), 22, 34, "GOOD", "Normal drop"),
            drillInsight = "Aerobic-tempo work",
            packageName = "com.fitbit.FitbitMobile"
        )
        val guidedWorkout = GymWorkout(
            id = 55L,
            routineId = 1L,
            name = "Upper Push",
            startedAt = start.toEpochMilli(),
            finishedAt = end.toEpochMilli(),
            durationSec = 2700L,
            notes = "Felt strong",
            avgHrBpm = 124,
            maxHrBpm = 152,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 1L,
                    workoutId = 55L,
                    orderIndex = 0,
                    name = "Bench Press",
                    targetSets = 3,
                    targetRepsMin = 8,
                    targetRepsMax = 10,
                    targetDurationSec = null,
                    restSeconds = 120,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 1L, 1, 80.0, 8, null, completed = true, avgHrBpm = 135, peakHrBpm = 148)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val text = GeminiTextSync.buildWorkoutHrCheckupText(
            analysis = analysis,
            guidedWorkout = guidedWorkout,
            biometrics = null,
            zoneId = ZoneId.of("UTC")
        )

        assertTrue(text.contains("=== WORKOUT HR TELEMETRY ==="))
        assertTrue(text.contains("=== EXERCISES & SETS ==="))
        assertTrue(text.contains("- Bench Press (target 3x8-10): 80kg x 8 (148 bpm)"))
        assertTrue(text.contains("HRR60: -22 bpm | HRR120: -34 bpm | Rating: GOOD"))
    }

    @Test
    fun buildWorkoutHrCheckupTextHandlesSparseTelemetry() {
        val start = Instant.parse("2026-12-11T12:00:00Z")
        val end = Instant.parse("2026-12-11T12:20:00Z")
        val analysis = WorkoutAnalysis(
            id = "s-1",
            title = "Walk",
            sportName = "Walking",
            startTime = start,
            endTime = end,
            durationMinutes = 20L,
            avgHrBpm = 108,
            peakHrBpm = 119,
            minHrBpm = 90,
            totalCaloriesKcal = 120.0,
            activeCaloriesKcal = 95.0,
            burnRateKcalPerMin = 6.0,
            distanceMeters = null,
            stepsCount = null,
            hrPoints = emptyList(),
            zones = HeartRateZones(15.0, 75.0, 5.0, 25.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
            recovery = null,
            drillInsight = "Light",
            packageName = ""
        )

        val text = GeminiTextSync.buildWorkoutHrCheckupText(
            analysis = analysis,
            guidedWorkout = null,
            biometrics = null,
            zoneId = ZoneId.of("UTC")
        )

        assertTrue(text.contains("Source: Health Connect"))
        assertTrue(text.contains("HR Summary: Avg 108 bpm | Peak 119 bpm | Min 90 bpm"))
        assertFalse(text.contains("NaN"))
        assertFalse(text.contains("Cardiac Drift"))
        assertFalse(text.contains("Post-Workout HRR"))
    }

    @Test
    fun buildRoutineTemplateCopyTextContainsTemplate() {
        val text = GeminiTextSync.buildRoutineTemplateCopyText()
        assertTrue(text.contains("=== ROUTINE: Upper Push ==="))
        assertTrue(text.contains("- Elliptical Warm-Up | 1x5m"))
        assertTrue(text.contains("- Barbell Bench Press | 4x6-8 | 80kg"))
        assertTrue(text.contains("- Push-Ups | 3x15 | bw"))
        assertTrue(text.contains("- Pull-Ups | 3x8 | bw"))
        assertTrue(text.contains("// Lat Pulldown | 3x10 | 60kg"))
        assertTrue(text.contains("Cue rules"))
        assertTrue(text.contains("Setup: commit to ONE fixed starting posture"))
        assertTrue(text.contains("gym surface/equipment"))
        assertTrue(text.contains("never home furniture like a table, chair, or bed"))
        assertTrue(text.contains("Movement: write 1–2 plain visual sentences"))
        assertTrue(text.contains("omit benefits or anatomy filler"))
    }

    @Test
    fun buildSingleGuidedWorkoutExportTextIncludesSetsAndTelemetry() {
        val start = Instant.parse("2026-12-12T17:00:00Z")
        val end = Instant.parse("2026-12-12T17:50:00Z")
        val workout = GymWorkout(
            id = 70L,
            routineId = 2L,
            name = "Upper Push",
            startedAt = start.toEpochMilli(),
            finishedAt = end.toEpochMilli(),
            durationSec = 3000L,
            notes = "Good energy",
            avgHrBpm = 130,
            maxHrBpm = 158,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 1L, workoutId = 70L, orderIndex = 0, name = "Bench Press",
                    targetSets = 3, targetRepsMin = 6, targetRepsMax = 8,
                    targetDurationSec = null, restSeconds = 150, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 1L, 1, 80.0, 8, null, completed = true, avgHrBpm = 132, peakHrBpm = 146),
                        GymWorkoutSet(2L, 1L, 2, 85.0, 6, null, completed = true, avgHrBpm = 140, peakHrBpm = 154)
                    ),
                    previousSets = emptyList()
                )
            )
        )
        val analysis = WorkoutAnalysis(
            id = "g-70", title = "Upper Push", sportName = "Strength",
            startTime = start, endTime = end, durationMinutes = 50L,
            avgHrBpm = 130, peakHrBpm = 158, minHrBpm = 88,
            totalCaloriesKcal = 380.0, activeCaloriesKcal = 320.0, burnRateKcalPerMin = 7.6,
            distanceMeters = null, stepsCount = null, hrPoints = emptyList(),
            zones = HeartRateZones(10.0, 20.0, 22.0, 44.0, 14.0, 28.0, 4.0, 8.0, 0.0, 0.0),
            recovery = HeartRateRecovery(150, end.toString(), 24, 36, "GOOD", "Solid drop"),
            drillInsight = "Aerobic-tempo", packageName = "com.fitbit.FitbitMobile"
        )

        val text = GeminiTextSync.buildSingleGuidedWorkoutExportText(
            workout = workout,
            analysis = analysis,
            biometrics = null,
            zoneId = ZoneId.of("UTC")
        )

        assertTrue(text.contains("=== WORKOUT ==="))
        assertTrue(text.contains("Workout: Upper Push | 2026-12-12 17:00–17:50 | 50 min | 2 sets | 1150 kg | HR avg 130 / peak 158 bpm"))
        assertTrue(text.contains("- Bench Press (target 3x6-8): 80kg x 8 (146 bpm), 85kg x 6 (154 bpm)"))
        assertTrue(text.contains("=== WORKOUT HR TELEMETRY ==="))
        assertTrue(text.contains("HRR60: -24 bpm | HRR120: -36 bpm | Rating: GOOD"))
    }

    @Test
    fun buildGuidedComparisonExportTextComputesVolumeWeightAndHrDeltas() {
        val earlierStart = Instant.parse("2026-12-05T17:00:00Z")
        val earlier = GymWorkout(
            id = 60L, routineId = 2L, name = "Upper Push",
            startedAt = earlierStart.toEpochMilli(),
            finishedAt = earlierStart.plusSeconds(2700L).toEpochMilli(),
            durationSec = 2700L, notes = null,
            avgHrBpm = 135, maxHrBpm = 160,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 10L, workoutId = 60L, orderIndex = 0, name = "Bench Press",
                    targetSets = 3, targetRepsMin = 6, targetRepsMax = 8,
                    targetDurationSec = null, restSeconds = 150, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 10L, 1, 80.0, 8, null, completed = true, avgHrBpm = 136, peakHrBpm = 150),
                        GymWorkoutSet(2L, 10L, 2, 80.0, 7, null, completed = true, avgHrBpm = 140, peakHrBpm = 156)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val currStart = Instant.parse("2026-12-12T17:00:00Z")
        val current = GymWorkout(
            id = 70L, routineId = 2L, name = "Upper Push",
            startedAt = currStart.toEpochMilli(),
            finishedAt = currStart.plusSeconds(3000L).toEpochMilli(),
            durationSec = 3000L, notes = null,
            avgHrBpm = 128, maxHrBpm = 154,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 20L, workoutId = 70L, orderIndex = 0, name = "Bench Press",
                    targetSets = 3, targetRepsMin = 6, targetRepsMax = 8,
                    targetDurationSec = null, restSeconds = 150, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(3L, 20L, 1, 85.0, 8, null, completed = true, avgHrBpm = 130, peakHrBpm = 144),
                        GymWorkoutSet(4L, 20L, 2, 85.0, 8, null, completed = true, avgHrBpm = 134, peakHrBpm = 148)
                    ),
                    previousSets = emptyList()
                ),
                GymWorkoutExercise(
                    id = 21L, workoutId = 70L, orderIndex = 1, name = "Face Pull",
                    targetSets = 3, targetRepsMin = 15, targetRepsMax = 15,
                    targetDurationSec = null, restSeconds = 60, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(5L, 21L, 1, 20.0, 15, null, completed = true)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val text = GeminiTextSync.buildGuidedComparisonExportText(
            current = current,
            previous = earlier,
            currentAnalysis = null,
            biometrics = null,
            zoneId = ZoneId.of("UTC")
        )

        assertTrue(text.contains("=== WORKOUT COMPARISON ==="))
        assertTrue(text.contains("Current: Upper Push | 2026-12-12 17:00–17:50 | 50 min | 3 sets | 1660 kg | HR avg 128 / peak 154 bpm"))
        assertTrue(text.contains("Earlier: Upper Push | 2026-12-05 17:00–17:45 | 45 min | 2 sets | 1200 kg | HR avg 135 / peak 160 bpm"))
        assertTrue(text.contains("Volume +460 kg (+38.3%)"))
        assertTrue(text.contains("Duration +5m"))
        assertTrue(text.contains("Avg HR -7 bpm"))
        assertTrue(text.contains("Peak HR -6 bpm"))
        assertTrue(text.contains("=== EXERCISE COMPARISON ==="))
        assertTrue(text.contains("- Bench Press:"))
        assertTrue(text.contains("  Current: 85kg x 8 (144 bpm), 85kg x 8 (148 bpm) [vol: 1360kg]"))
        assertTrue(text.contains("  Earlier: 80kg x 8 (150 bpm), 80kg x 7 (156 bpm) [vol: 1200kg]"))
        assertTrue(text.contains("Volume +160 kg"))
        assertTrue(text.contains("Top weight +5 kg"))
        assertTrue(text.contains("- Face Pull:"))
        assertTrue(text.contains("  Earlier: (not performed)"))
    }

    @Test
    fun buildWatchComparisonExportTextComputesHrAndDurationDeltas() {
        val earlier = WorkoutAnalysis(
            id = "b-1", title = "Badminton", sportName = "Badminton",
            startTime = Instant.parse("2026-12-08T18:00:00Z"),
            endTime = Instant.parse("2026-12-08T18:55:00Z"),
            durationMinutes = 55L, avgHrBpm = 148, peakHrBpm = 168, minHrBpm = 100,
            totalCaloriesKcal = 680.0, activeCaloriesKcal = 590.0, burnRateKcalPerMin = 12.4,
            distanceMeters = 1200.0, stepsCount = 1500L, hrPoints = emptyList(),
            zones = HeartRateZones(5.0, 9.0, 12.0, 22.0, 20.0, 36.0, 18.0, 33.0, 0.0, 0.0),
            recovery = HeartRateRecovery(160, "2026-12-08T18:55:00Z", 18, 28, "NORMAL", "Ok"),
            drillInsight = "High", packageName = "com.fitbit.FitbitMobile"
        )
        val current = WorkoutAnalysis(
            id = "b-2", title = "Badminton", sportName = "Badminton",
            startTime = Instant.parse("2026-12-11T18:00:00Z"),
            endTime = Instant.parse("2026-12-11T19:00:00Z"),
            durationMinutes = 60L, avgHrBpm = 142, peakHrBpm = 160, minHrBpm = 96,
            totalCaloriesKcal = 715.0, activeCaloriesKcal = 620.0, burnRateKcalPerMin = 11.9,
            distanceMeters = 1392.0, stepsCount = 1745L, hrPoints = emptyList(),
            zones = HeartRateZones(6.0, 10.0, 18.0, 30.0, 24.0, 40.0, 12.0, 20.0, 0.0, 0.0),
            recovery = HeartRateRecovery(154, "2026-12-11T19:00:00Z", 25, 38, "GOOD", "Better"),
            drillInsight = "Controlled", packageName = "com.fitbit.FitbitMobile"
        )

        val text = GeminiTextSync.buildWatchComparisonExportText(
            current = current,
            previous = earlier,
            biometrics = null,
            zoneId = ZoneId.of("UTC")
        )

        assertTrue(text.contains("=== WORKOUT COMPARISON ==="))
        assertTrue(text.contains("Duration +5m | Avg HR -6 bpm | Peak HR -8 bpm | Burn +35 kcal | Distance +0.19 km | HRR60 +7 bpm drop"))
        assertTrue(text.contains("=== CURRENT WORKOUT HR TELEMETRY ==="))
        assertTrue(text.contains("=== EARLIER WORKOUT HR TELEMETRY ==="))
    }

    @Test
    fun buildSingleGuidedWorkoutExportTextIncludesExerciseTimeWindowsAndSetTimes() {
        val t0 = Instant.parse("2026-12-12T17:00:00Z").toEpochMilli()
        val workout = GymWorkout(
            id = 80L,
            routineId = 2L,
            name = "Upper Push",
            startedAt = t0,
            finishedAt = t0 + 18 * 60_000L,
            durationSec = 1080L,
            notes = null,
            avgHrBpm = 132,
            maxHrBpm = 156,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 301L, workoutId = 80L, orderIndex = 0, name = "Bench Press",
                    targetSets = 2, targetRepsMin = 6, targetRepsMax = 8,
                    targetDurationSec = null, restSeconds = 150, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(1L, 301L, 1, 80.0, 8, null, completed = true, completedAt = t0 + 120_000L, avgHrBpm = 135, peakHrBpm = 148),
                        GymWorkoutSet(2L, 301L, 2, 85.0, 6, null, completed = true, completedAt = t0 + 480_000L, avgHrBpm = 142, peakHrBpm = 156)
                    ),
                    previousSets = emptyList()
                ),
                GymWorkoutExercise(
                    id = 302L, workoutId = 80L, orderIndex = 1, name = "Incline DB Press",
                    targetSets = 2, targetRepsMin = 8, targetRepsMax = 10,
                    targetDurationSec = null, restSeconds = 90, routineNote = null, note = null,
                    sets = listOf(
                        GymWorkoutSet(3L, 302L, 1, 30.0, 10, null, completed = true, completedAt = t0 + 600_000L, avgHrBpm = 130, peakHrBpm = 145),
                        GymWorkoutSet(4L, 302L, 2, 30.0, 9, null, completed = true, completedAt = t0 + 840_000L, avgHrBpm = 136, peakHrBpm = 150)
                    ),
                    previousSets = emptyList()
                )
            )
        )

        val text = GeminiTextSync.buildSingleGuidedWorkoutExportText(
            workout = workout,
            analysis = null,
            biometrics = null,
            zoneId = ZoneId.of("UTC")
        )

        assertTrue(text.contains("Workout: Upper Push | 2026-12-12 17:00–17:18 | 18 min"))
        assertTrue(text.contains("- Bench Press [17:01–17:08] (target 2x6-8): 80kg x 8 @17:02 (148 bpm), 85kg x 6 @17:08 (156 bpm)"))
        assertTrue(text.contains("- Incline DB Press [17:09–17:14] (target 2x8-10): 30kg x 10 @17:10 (145 bpm), 30kg x 9 @17:14 (150 bpm)"))
    }

    @Test
    fun parseRoutinesDetectsBodyweightTimeOnlyAndWeightedTimedModes() {
        val raw = """
            === ROUTINE: Core & Upper ===
            - Barbell Bench Press | 4x6-8 | rest 150s | Pause 1s on chest
            - Push-Ups | 3x15 | bw | rest 60s
            - Pull-Ups | 4x8 BW | rest 120s
            - Plank | 3x60s | rest 60s
            - Farmer's Walk | 3x40s | weighted | rest 90s | Heavy DBs
        """.trimIndent()

        val routines = GeminiTextSync.parseRoutinesText(raw)
        assertEquals(1, routines.size)
        val exs = routines[0].exercises
        assertEquals(5, exs.size)

        assertEquals(ExerciseTrackingMode.WEIGHT_REPS, exs[0].trackingMode)
        assertEquals("Pause 1s on chest", exs[0].notes)

        assertEquals(ExerciseTrackingMode.BODYWEIGHT_REPS, exs[1].trackingMode)
        assertNull(exs[1].notes)

        assertEquals(ExerciseTrackingMode.BODYWEIGHT_REPS, exs[2].trackingMode)
        assertEquals(8, exs[2].targetRepsMin)
        assertNull(exs[2].notes)

        assertEquals(ExerciseTrackingMode.TIME_ONLY, exs[3].trackingMode)
        assertEquals(60, exs[3].targetDurationSec)

        assertEquals(ExerciseTrackingMode.WEIGHT_TIME, exs[4].trackingMode)
        assertEquals(40, exs[4].targetDurationSec)
        assertEquals("Heavy DBs", exs[4].notes)
    }

    @Test
    fun buildRoutineEditCopyTextRoundTripsAllTrackingModes() {
        val routine = GymRoutine(
            id = 5L,
            name = "Full Body",
            description = "Minimalist day",
            revision = 2,
            createdAt = 1000L,
            updatedAt = 2000L,
            lastPerformedAt = null,
            exercises = listOf(
                GymRoutineExercise(
                    id = 1L, routineId = 5L, orderIndex = 0, name = "Goblet Squat",
                    targetSets = 3, targetRepsMin = 10, targetRepsMax = 12,
                    targetDurationSec = null, restSeconds = 90, notes = "Full depth",
                    trackingMode = ExerciseTrackingMode.WEIGHT_REPS
                ),
                GymRoutineExercise(
                    id = 2L, routineId = 5L, orderIndex = 1, name = "Push-Ups",
                    targetSets = 3, targetRepsMin = 15, targetRepsMax = 15,
                    targetDurationSec = null, restSeconds = 60, notes = null,
                    trackingMode = ExerciseTrackingMode.BODYWEIGHT_REPS
                ),
                GymRoutineExercise(
                    id = 3L, routineId = 5L, orderIndex = 2, name = "Dead Hang",
                    targetSets = 3, targetRepsMin = null, targetRepsMax = null,
                    targetDurationSec = 45, restSeconds = 60, notes = null,
                    trackingMode = ExerciseTrackingMode.TIME_ONLY
                )
            )
        )

        val copyText = GeminiTextSync.buildRoutineEditCopyText(routine)
        assertTrue(copyText.contains("never home furniture like a table, chair, or bed"))
        assertTrue(copyText.contains("=== ROUTINE: Full Body ==="))
        assertTrue(copyText.contains("- Push-Ups | 3x15 | bw | rest 60s"))

        val parsed = GeminiTextSync.parseRoutinesText(copyText)
        assertEquals(1, parsed.size)
        assertEquals("Full Body", parsed[0].name)
        assertEquals("Minimalist day", parsed[0].description)
        assertEquals(3, parsed[0].exercises.size)
        assertEquals(ExerciseTrackingMode.WEIGHT_REPS, parsed[0].exercises[0].trackingMode)
        assertEquals(ExerciseTrackingMode.BODYWEIGHT_REPS, parsed[0].exercises[1].trackingMode)
        assertEquals(ExerciseTrackingMode.TIME_ONLY, parsed[0].exercises[2].trackingMode)
        assertEquals(45, parsed[0].exercises[2].targetDurationSec)
    }

    @Test
    fun parseAndRoundTripPlannedWeights() {
        val raw = """
            === ROUTINE: Heavy Push ===
            - Barbell Bench Press | 4x6-8 | 80kg | rest 150s | Pause 1s on chest
            - Incline DB | 3x10 @ 22.5kg | rest 90s
            - Farmer's Walk | 3x40s | 32kg | rest 90s
            - Bench: 4x8 @ 75kg rest 120s
        """.trimIndent()

        val routines = GeminiTextSync.parseRoutinesText(raw)
        assertEquals(1, routines.size)
        val exs = routines[0].exercises
        assertEquals(4, exs.size)

        assertEquals(80.0, exs[0].targetWeightKg!!, 0.001)
        assertEquals("Pause 1s on chest", exs[0].notes)

        assertEquals(22.5, exs[1].targetWeightKg!!, 0.001)
        assertEquals(10, exs[1].targetRepsMin)
        assertNull(exs[1].notes)

        assertEquals(ExerciseTrackingMode.WEIGHT_TIME, exs[2].trackingMode)
        assertEquals(32.0, exs[2].targetWeightKg!!, 0.001)
        assertEquals(40, exs[2].targetDurationSec)

        assertEquals(75.0, exs[3].targetWeightKg!!, 0.001)
        assertEquals(120, exs[3].restSeconds)
        assertNull(exs[3].notes)

        val roundTrip = GymRoutine(
            id = 9L,
            name = routines[0].name,
            description = routines[0].description,
            revision = 1,
            createdAt = 1000L,
            updatedAt = 1000L,
            lastPerformedAt = null,
            exercises = exs.mapIndexed { idx, p ->
                GymRoutineExercise(
                    id = idx + 1L,
                    routineId = 9L,
                    orderIndex = idx,
                    name = p.name,
                    targetSets = p.targetSets,
                    targetRepsMin = p.targetRepsMin,
                    targetRepsMax = p.targetRepsMax,
                    targetDurationSec = p.targetDurationSec,
                    restSeconds = p.restSeconds,
                    notes = p.notes,
                    trackingMode = p.trackingMode,
                    targetWeightKg = p.targetWeightKg
                )
            }
        )

        val exported = GeminiTextSync.buildRoutineEditCopyText(roundTrip)
        assertTrue(exported.contains("- Barbell Bench Press | 4x6-8 | 80kg | rest 150s | Pause 1s on chest"))
        assertTrue(exported.contains("- Incline DB | 3x10 | 22.5kg | rest 90s"))
        assertTrue(exported.contains("- Farmer's Walk | 3x40s | 32kg | weighted | rest 90s"))
    }

    @Test
    fun buildSingleGuidedWorkoutExportIncludesTargetWeightAndBodyweightTarget() {
        val t0 = Instant.parse("2026-04-04T17:00:00Z").toEpochMilli()
        val workout = GymWorkout(
            id = 42L,
            routineId = null,
            name = "Push Day",
            startedAt = t0,
            finishedAt = t0 + 1800_000L,
            durationSec = 1800L,
            notes = null,
            avgHrBpm = 132,
            maxHrBpm = 158,
            hrSyncedAt = t0 + 1900_000L,
            exercises = listOf(
                GymWorkoutExercise(
                    id = 1L,
                    workoutId = 42L,
                    orderIndex = 0,
                    name = "Bench Press",
                    targetSets = 3,
                    targetRepsMin = 6,
                    targetRepsMax = 8,
                    targetDurationSec = null,
                    restSeconds = 120,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(10L, 1L, 1, 77.5, 8, null, true, t0 + 120_000L, 140, 152)
                    ),
                    previousSets = emptyList(),
                    trackingMode = ExerciseTrackingMode.WEIGHT_REPS,
                    targetWeightKg = 80.0
                ),
                GymWorkoutExercise(
                    id = 2L,
                    workoutId = 42L,
                    orderIndex = 1,
                    name = "Push-Ups",
                    targetSets = 3,
                    targetRepsMin = 15,
                    targetRepsMax = 15,
                    targetDurationSec = null,
                    restSeconds = 60,
                    routineNote = null,
                    note = null,
                    sets = listOf(
                        GymWorkoutSet(11L, 2L, 1, null, 15, null, true, t0 + 600_000L, 130, 138)
                    ),
                    previousSets = emptyList(),
                    trackingMode = ExerciseTrackingMode.BODYWEIGHT_REPS,
                    targetWeightKg = null
                )
            )
        )

        val text = GeminiTextSync.buildSingleGuidedWorkoutExportText(
            workout = workout,
            zoneId = ZoneId.of("UTC")
        )
        assertTrue("Expected planned weight in target: $text", text.contains("(target 3x6-8 @ 80kg)"))
        assertTrue("Expected BW in target: $text", text.contains("(target 3x15 BW)"))
    }

    @Test
    fun parseAndRoundTripRotatingSlotWithSeparateTargets() {
        val raw = """
            === ROUTINE: Upper Mix ===
            - Pull-Ups | 3x8 | bw | rest 90s // Lat Pulldown | 3x10 | 60kg | rest 90s | Slow eccentric
            - 3/4 Sit-Up | 3x15 | bw | rest 45s
        """.trimIndent()

        val parsed = GeminiTextSync.parseRoutinesText(raw)
        assertEquals(1, parsed.size)
        val exs = parsed[0].exercises
        assertEquals(2, exs.size)

        val rotating = exs[0]
        assertEquals("Pull-Ups", rotating.name)
        assertEquals(ExerciseTrackingMode.BODYWEIGHT_REPS, rotating.trackingMode)
        assertEquals(3, rotating.targetSets)
        assertEquals(8, rotating.targetRepsMin)
        assertEquals(1, rotating.alternatives.size)

        val alt = rotating.alternatives[0]
        assertEquals("Lat Pulldown", alt.name)
        assertEquals(ExerciseTrackingMode.WEIGHT_REPS, alt.trackingMode)
        assertEquals(10, alt.targetRepsMin)
        assertEquals(60.0, alt.targetWeightKg!!, 0.001)
        assertEquals(90, alt.restSeconds)
        assertEquals("Slow eccentric", alt.notes)

        // Normal slash inside exercise name must not create alternatives
        assertEquals("3/4 Sit-Up", exs[1].name)
        assertTrue(exs[1].alternatives.isEmpty())

        val routine = GymRoutine(
            id = 12L,
            name = "Upper Mix",
            description = null,
            revision = 1,
            createdAt = 1000L,
            updatedAt = 1000L,
            lastPerformedAt = null,
            exercises = listOf(
                GymRoutineExercise(
                    id = 1L,
                    routineId = 12L,
                    orderIndex = 0,
                    name = rotating.name,
                    targetSets = rotating.targetSets,
                    targetRepsMin = rotating.targetRepsMin,
                    targetRepsMax = rotating.targetRepsMax,
                    targetDurationSec = rotating.targetDurationSec,
                    restSeconds = rotating.restSeconds,
                    notes = rotating.notes,
                    trackingMode = rotating.trackingMode,
                    targetWeightKg = rotating.targetWeightKg,
                    alternatives = rotating.alternatives
                )
            )
        )
        val exported = GeminiTextSync.buildRoutineEditCopyText(routine)
        assertTrue(
            "Expected // round-trip in:\n$exported",
            exported.contains("- Pull-Ups | 3x8 | bw | rest 90s // Lat Pulldown | 3x10 | 60kg | rest 90s | Slow eccentric")
        )
    }

    @Test
    fun parseShorthandRotationAndComputeCyclingIndex() {
        val raw = """
            === ROUTINE: Push A/B ===
            - Incline DB Press // Overhead Press | 3x8-10 | 20kg | rest 90s | Controlled
            - Cable Row // Chest-Supported Row // T-Bar Row | 4x10 | 55kg | rest 120s
        """.trimIndent()

        val parsed = GeminiTextSync.parseRoutinesText(raw)
        assertEquals(1, parsed.size)
        val push = parsed[0].exercises[0]
        assertEquals("Incline DB Press", push.name)
        assertEquals(20.0, push.targetWeightKg!!, 0.001)
        assertEquals(90, push.restSeconds)
        assertEquals("Controlled", push.notes)
        assertEquals(1, push.alternatives.size)
        assertEquals("Overhead Press", push.alternatives[0].name)
        assertEquals(20.0, push.alternatives[0].targetWeightKg!!, 0.001)
        assertEquals("Controlled", push.alternatives[0].notes)

        val row = parsed[0].exercises[1]
        val rowOptions = listOf(row.toOption()) + row.alternatives
        assertEquals(listOf("Cable Row", "Chest-Supported Row", "T-Bar Row"), rowOptions.map { it.name })

        assertEquals(0, GymRoutineRotation.computeNextOptionIndex(rowOptions, emptyList()))
        assertEquals(1, GymRoutineRotation.computeNextOptionIndex(rowOptions, listOf("Bench Press", "cable row")))
        assertEquals(2, GymRoutineRotation.computeNextOptionIndex(rowOptions, listOf("Chest-Supported Row")))
        assertEquals(0, GymRoutineRotation.computeNextOptionIndex(rowOptions, listOf("T-Bar Row")))
    }

    @Test
    fun parseDurationInputAndFormatCompactDuration() {
        assertEquals(300, GeminiTextSync.parseDurationInput("5m"))
        assertEquals(90, GeminiTextSync.parseDurationInput("1m 30s"))
        assertEquals(90, GeminiTextSync.parseDurationInput("1:30"))
        assertEquals(60, GeminiTextSync.parseDurationInput("60s"))
        assertEquals(45, GeminiTextSync.parseDurationInput("45"))
        assertNull(GeminiTextSync.parseDurationInput(""))
        assertNull(GeminiTextSync.parseDurationInput("0s"))

        assertEquals("5m", GeminiTextSync.formatCompactDuration(300))
        assertEquals("1m30s", GeminiTextSync.formatCompactDuration(90))
        assertEquals("60s", GeminiTextSync.formatCompactDuration(60))
        assertEquals("45s", GeminiTextSync.formatCompactDuration(45))

        val raw = """
            === ROUTINE: Warmup ===
            - Elliptical | 1x5m | Warm up joints
        """.trimIndent()
        val parsed = GeminiTextSync.parseRoutinesText(raw)
        assertEquals(1, parsed.size)
        val ex = parsed[0].exercises[0]
        assertEquals(300, ex.targetDurationSec)
        assertEquals(0, ex.restSeconds)
        assertEquals("1x5m", GeminiTextSync.formatTargetSummary(1, null, null, ex.targetDurationSec))

        val routine = GymRoutine(
            id = 33L,
            name = "Warmup",
            description = null,
            revision = 1,
            createdAt = 1000L,
            updatedAt = 1000L,
            lastPerformedAt = null,
            exercises = listOf(
                GymRoutineExercise(
                    id = 1L,
                    routineId = 33L,
                    orderIndex = 0,
                    name = ex.name,
                    targetSets = ex.targetSets,
                    targetRepsMin = ex.targetRepsMin,
                    targetRepsMax = ex.targetRepsMax,
                    targetDurationSec = ex.targetDurationSec,
                    restSeconds = ex.restSeconds,
                    notes = ex.notes,
                    trackingMode = ex.trackingMode
                )
            )
        )
        val exported = GeminiTextSync.buildRoutineEditCopyText(routine)
        assertTrue("Expected 1x5m without rest in:\n$exported", exported.contains("- Elliptical | 1x5m | Warm up joints"))
    }

    @Test
    fun parseTimedDurationRangesAndSelfParsingTemplate() {
        val raw = """
            === ROUTINE: Mixed Conditioning ===
            - Elliptical Trainer | 1x300-420s | rest 0s | Warm up joints and brain at an easy, steady pace for 5-7 minutes
            - Rowing Warm-Up | 1x5-7m | Easy pace
            - Dead Hang | 3x45-60s | Relax shoulders
        """.trimIndent()

        val parsed = GeminiTextSync.parseRoutinesText(raw)
        assertEquals(1, parsed.size)
        val exs = parsed[0].exercises
        assertEquals(3, exs.size)

        assertEquals(ExerciseTrackingMode.TIME_ONLY, exs[0].trackingMode)
        assertEquals(1, exs[0].targetSets)
        assertEquals(300, exs[0].targetDurationSec)
        assertNull(exs[0].targetRepsMin)
        assertEquals(0, exs[0].restSeconds)
        assertEquals("Warm up joints and brain at an easy, steady pace for 5-7 minutes", exs[0].notes)

        assertEquals(ExerciseTrackingMode.TIME_ONLY, exs[1].trackingMode)
        assertEquals(300, exs[1].targetDurationSec)

        assertEquals(ExerciseTrackingMode.TIME_ONLY, exs[2].trackingMode)
        assertEquals(45, exs[2].targetDurationSec)

        // Prompt instructions must not trigger false-positive exercises if user pastes template back
        val templateRoutines = GeminiTextSync.parseRoutinesText(GeminiTextSync.buildRoutineTemplateCopyText())
        assertEquals(1, templateRoutines.size)
        assertEquals("Upper Push", templateRoutines[0].name)
        assertEquals(4, templateRoutines[0].exercises.size)
    }

    @Test
    fun buildExerciseGifPrompt_includesCuesWhenPresentAndDefaultsOtherwise() {
        val withCues = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Standing Hip Flexor March",
            cues = "6 kg kettlebell looped on forefoot, lift knee to 90 degrees without leaning back"
        )
        assertTrue(withCues.contains("Standing Hip Flexor March"))
        assertTrue(withCues.contains("vertical animated GIF (9:16)"))
        assertTrue(withCues.contains("modern gym"))
        assertTrue(withCues.contains("6 kg kettlebell looped on forefoot"))
        assertTrue(withCues.contains("Keep equipment exactly where described."))
        assertTrue(withCues.indexOf("6 kg kettlebell looped on forefoot") < withCues.indexOf("Static tripod camera"))
        assertTrue(withCues.contains("vertical 9:16 portrait shot filling the entire frame edge to edge"))
        assertTrue(withCues.contains("headroom above head and floor space below feet"))
        assertFalse(withCues.contains("Bare, empty hands."))

        val withoutCues = GeminiTextSync.buildExerciseGifPrompt("Copenhagen Side Plank", "   ")
        assertTrue(withoutCues.contains("Copenhagen Side Plank"))
        assertTrue(withoutCues.contains("widescreen animated GIF (16:9)"))
        assertTrue(withoutCues.contains("wide horizontal 16:9 widescreen shot filling the entire frame edge to edge"))
        assertTrue(withoutCues.contains("Standard textbook starting posture"))
        assertTrue(withoutCues.contains("Bare, empty hands."))

        val forbidden = listOf("dumbbell", "barbell", "diameter", "arrow", "motion line", "prop")

        val bandedPrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Banded External Rotations",
            cues = "Stand sideways to light band anchored on rack upright at elbow height, rolled towel under elbow",
            usesWeight = false
        )
        assertTrue(bandedPrompt.contains("vertical animated GIF (9:16)"))
        assertFalse(bandedPrompt.contains("Bare, empty hands."))
        forbidden.forEach { assertFalse("Should not contain '$it'", bandedPrompt.contains(it, ignoreCase = true)) }

        val ellipticalPrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Elliptical Trainer",
            cues = "Stand upright holding moving handles at an easy steady pace",
            isTimed = true,
            usesWeight = false
        )
        assertTrue(ellipticalPrompt.contains("widescreen animated GIF (16:9)"))
        assertFalse(ellipticalPrompt.contains("Bare, empty hands."))
        forbidden.forEach { assertFalse("Should not contain '$it'", ellipticalPrompt.contains(it, ignoreCase = true)) }

        val pendulumEmptyHands = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Pendulum Swings",
            cues = "Stand beside an incline weight bench with non-working hand braced on the backrest; let the working arm hang straight down and swing smoothly in continuous circles",
            isTimed = true,
            usesWeight = false
        )
        assertTrue(pendulumEmptyHands.contains("vertical animated GIF (9:16)"))
        assertTrue(pendulumEmptyHands.contains("Bare, empty hands."))
        forbidden.forEach { assertFalse("Should not contain '$it'", pendulumEmptyHands.contains(it, ignoreCase = true)) }

        val benchPrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Barbell Bench Press",
            cues = "Lie flat on bench with feet planted, lower bar to mid-chest and press up"
        )
        assertTrue(benchPrompt.contains("widescreen animated GIF (16:9)"))

        val unclearPrompt = GeminiTextSync.buildExerciseGifPrompt("Custom Drill")
        assertTrue(unclearPrompt.contains("widescreen animated GIF (16:9)"))
        assertTrue(unclearPrompt.contains("wide horizontal 16:9 widescreen shot filling the entire frame edge to edge"))

        val stretchPrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Doorway Pec Stretch (Low)",
            cues = "[[02:31](https://www.youtube.com/watch?v=example&t=151)] Stand inside doorway with forearms below shoulder height, step gently forward, each side",
            isTimed = true
        )
        assertTrue(stretchPrompt.contains("vertical animated GIF (9:16)"))
        assertFalse(stretchPrompt.contains("https://"))
        assertFalse(stretchPrompt.contains("02:31"))
        assertTrue(stretchPrompt.contains("Stand inside doorway with forearms below shoulder height"))
        assertTrue(stretchPrompt.contains("Ease smoothly into the stretch"))
        assertTrue(stretchPrompt.contains("Demonstrate one side clearly."))

        val dynamicPrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Single-Arm Band External Rotation",
            cues = "Stand side-on with towel tucked under elbow, rotate forearm outward"
        )
        assertTrue(dynamicPrompt.contains("Perform 1 slow, controlled full repetition"))
        assertTrue(dynamicPrompt.contains("Demonstrate one side clearly."))
    }

    @Test
    fun buildExerciseGifPrompt_handlesIsometricCircularAndDynamicMobilityModes() {
        val forbidden = listOf("dumbbell", "barbell", "diameter", "arrow", "motion line", "prop")

        val isoPrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Isometric External Rotation",
            cues = "[03:10] Stand next to a wall with elbow tucked at 90 degrees, press back of hand into wall with no movement",
            isTimed = true
        )
        assertTrue(isoPrompt.contains("Realistic vertical photograph (9:16)"))
        assertFalse(isoPrompt.contains("03:10"))
        assertTrue(isoPrompt.contains("Show this exact posture clearly in a single crisp still pose."))
        assertTrue(isoPrompt.contains("Vertical 9:16 portrait photograph filling the entire frame edge to edge"))
        assertTrue(isoPrompt.contains("Bare, empty hands."))
        forbidden.forEach { assertFalse("Should not contain '$it'", isoPrompt.contains(it, ignoreCase = true)) }

        val isoGifOverride = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Isometric External Rotation",
            cues = "[03:10] Stand next to a wall with elbow tucked at 90 degrees, press back of hand into wall with no movement",
            isTimed = true,
            mediaFormat = VisualMediaFormat.GIF
        )
        assertTrue(isoGifOverride.contains("vertical animated GIF (9:16)"))
        assertTrue(isoGifOverride.contains("Hold this exact position steadily for 3 seconds"))

        val retractionHold = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Scapular Retraction Holds",
            cues = "Stand tall with arms at sides, gently pull shoulder blades back and down",
            isTimed = true
        )
        assertTrue(retractionHold.contains("Realistic vertical photograph (9:16)"))
        assertTrue(retractionHold.contains("Show this exact posture clearly in a single crisp still pose."))

        val benchPhotoOverride = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Barbell Bench Press",
            cues = "Lie flat on bench with feet planted, lower bar to mid-chest",
            mediaFormat = VisualMediaFormat.PHOTO
        )
        assertTrue(benchPhotoOverride.contains("Realistic widescreen photograph (16:9)"))
        assertTrue(benchPhotoOverride.contains("Wide horizontal 16:9 photograph filling the entire frame edge to edge"))

        val circlePrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "\u200BScapular Circles",
            cues = "Stand with arms relaxed at sides, roll shoulder blades slowly up, back, and down",
            isTimed = false
        )
        assertFalse(circlePrompt.contains("\u200B"))
        assertTrue(circlePrompt.contains("Keep the motion smooth and continuous for 2 full loops"))
        assertTrue(circlePrompt.contains("Bare, empty hands."))
        forbidden.forEach { assertFalse("Should not contain '$it'", circlePrompt.contains(it, ignoreCase = true)) }

        val pendulumPrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Pendulum Swings",
            cues = "Lean forward supporting good hand on flat weight bench, let sore arm hang relaxed in gentle circles",
            isTimed = true
        )
        assertTrue(pendulumPrompt.contains("Keep the motion smooth and continuous for 2 full loops"))
        forbidden.forEach { assertFalse("Should not contain '$it'", pendulumPrompt.contains(it, ignoreCase = true)) }

        val catCowTimedNull = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Cat-Cow Stretch",
            cues = "On all fours, round upper back toward ceiling then drop belly and lift chest"
        )
        assertTrue(catCowTimedNull.contains("widescreen animated GIF (16:9)"))
        assertTrue(catCowTimedNull.contains("Perform 1 slow, controlled full repetition"))
        assertFalse(catCowTimedNull.contains("Ease smoothly into the stretch"))

        val catCowReps = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Cat-Cow Stretch",
            cues = "On all fours, round upper back toward ceiling then drop belly and lift chest",
            isTimed = false
        )
        assertTrue(catCowReps.contains("Perform 1 slow, controlled full repetition"))
        assertFalse(catCowReps.contains("Ease smoothly into the stretch"))
    }

    @Test
    fun parseRoutinesText_stripsZeroWidthSpacesAndBareTimestamps() {
        val raw = """
            === ROUTINE: Shoulder Mobility ===
            - ${'\u200B'}Sleeper Stretch | 2x30s | [02:31] Lie on side with elbow bent at 90°, press forearm down, each side
            - ${'\u200B'}Arm Circles | 2x15 | bw | [01:38] Stand tall with arms at shoulder height, draw small controlled circles
        """.trimIndent()
        val parsed = GeminiTextSync.parseRoutinesText(raw)
        assertEquals(1, parsed.size)
        assertEquals("Sleeper Stretch", parsed[0].exercises[0].name)
        assertEquals("Lie on side with elbow bent at 90°, press forearm down, each side", parsed[0].exercises[0].notes)
        assertEquals("Arm Circles", parsed[0].exercises[1].name)
        assertEquals("Stand tall with arms at shoulder height, draw small controlled circles", parsed[0].exercises[1].notes)
    }

    @Test
    fun parseRoutinesText_mergesHardWrappedMultiLineDescriptionsAndRotations() {
        val raw = """
            === ROUTINE: Shoulder strength and rehab ===
            - Pendulum Swings | 2x45s | Stand beside a waist-high incline weight bench with your non-working hand braced on the backrest
            and torso hinged forward at the hips; let the working arm hang straight down completely relaxed and swing smoothly in continuous circles, each side.
            - Isometric External Rotation | 3x30s | Stand sideways next to a flat gym wall with your working arm closest to the wall, elbow bent
            90 degrees and tucked tightly to your ribs, palm facing inward; press the back of your wrist gently outward against the wall, each side.
            - Doorway Pec Stretch (Low) | 2x30s | Stand centered between two vertical power rack uprights with elbows bent 90 degrees and forearms below chest height
            // Band Pull-Aparts (Low) | 2x12 | bw | Stand tall holding a light band slightly below chest height with palms down; pull both hands outward to your sides.

            Let me know if you'd like to adjust the sets!
        """.trimIndent()

        val parsed = GeminiTextSync.parseRoutinesText(raw)
        assertEquals(1, parsed.size)
        val exs = parsed[0].exercises
        assertEquals(3, exs.size)

        assertEquals("Pendulum Swings", exs[0].name)
        assertEquals(
            "Stand beside a waist-high incline weight bench with your non-working hand braced on the backrest and torso hinged forward at the hips; let the working arm hang straight down completely relaxed and swing smoothly in continuous circles, each side.",
            exs[0].notes
        )

        assertEquals("Isometric External Rotation", exs[1].name)
        assertEquals(
            "Stand sideways next to a flat gym wall with your working arm closest to the wall, elbow bent 90 degrees and tucked tightly to your ribs, palm facing inward; press the back of your wrist gently outward against the wall, each side.",
            exs[1].notes
        )

        assertEquals("Doorway Pec Stretch (Low)", exs[2].name)
        assertEquals(1, exs[2].alternatives.size)
        assertEquals("Band Pull-Aparts (Low)", exs[2].alternatives[0].name)
        assertEquals(
            "Stand tall holding a light band slightly below chest height with palms down; pull both hands outward to your sides.",
            exs[2].alternatives[0].notes
        )
        assertFalse(exs[2].alternatives[0].notes.orEmpty().contains("Let me know"))
    }

    @Test
    fun parseRoutinesText_handlesYouTubeTimestampLinksWithoutFalseRotationSplits() {
        val raw = """
            === ROUTINE: Shoulder Prevention & Rehab ===
            Notes: Complete dynamic warm-up before playing
            * Arm Circles | 2x15 | bw | rest 30s | [[01:38](https://www.youtube.com/watch?v=example&t=98)] Circle arms forward and backward
            * Sleeper Stretch | 2x30s | bw | rest 30s | [[02:31](https://www.youtube.com/watch?v=example&t=151)] Lie on side, each side, gently press forearm toward floor
            * Doorway Pec Stretch | 2x30s | bw | rest 30s | [[02:44](https://www.youtube.com/watch?v=example&t=164)] Place forearms on doorframe // Wall Lat Stretch | 2x30s | bw | rest 30s | [[02:55](https://www.youtube.com/watch?v=example&t=175)] Place hands on wall and hinge hips back
        """.trimIndent()

        val parsed = GeminiTextSync.parseRoutinesText(raw)
        assertEquals(1, parsed.size)
        val routine = parsed[0]
        assertEquals("Shoulder Prevention & Rehab", routine.name)
        assertEquals(3, routine.exercises.size)

        val armCircles = routine.exercises[0]
        assertEquals("Arm Circles", armCircles.name)
        assertEquals(ExerciseTrackingMode.BODYWEIGHT_REPS, armCircles.trackingMode)
        assertEquals(2, armCircles.targetSets)
        assertEquals(15, armCircles.targetRepsMin)
        assertEquals(0, armCircles.alternatives.size)
        assertEquals("Circle arms forward and backward", armCircles.notes)

        val sleeper = routine.exercises[1]
        assertEquals("Sleeper Stretch", sleeper.name)
        assertEquals(ExerciseTrackingMode.TIME_ONLY, sleeper.trackingMode)
        assertEquals(2, sleeper.targetSets)
        assertEquals(30, sleeper.targetDurationSec)
        assertEquals(0, sleeper.alternatives.size)
        assertEquals("Lie on side, each side, gently press forearm toward floor", sleeper.notes)

        val doorway = routine.exercises[2]
        assertEquals("Doorway Pec Stretch", doorway.name)
        assertEquals(1, doorway.alternatives.size)
        assertEquals("Wall Lat Stretch", doorway.alternatives[0].name)
        assertEquals("Place forearms on doorframe", doorway.notes)
        assertEquals("Place hands on wall and hinge hips back", doorway.alternatives[0].notes)
    }

    @Test
    fun buildExerciseGifPrompt_appliesOptionalCameraAngleAndPresenterSex() {
        val defaultPrompt = GeminiTextSync.buildExerciseGifPrompt("Goblet Squat")
        assertTrue(defaultPrompt.contains("an athletic person"))
        assertTrue(defaultPrompt.contains("side or 3/4 view"))

        val sideMalePrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Romanian Deadlift",
            cameraAngle = GifCameraAngle.SIDE,
            presenterSex = GifPresenterSex.MALE
        )
        assertTrue(sideMalePrompt.contains("an athletic man"))
        assertTrue(sideMalePrompt.contains("90-degree side view"))

        val frontFemalePrompt = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Lat Pulldown",
            cameraAngle = GifCameraAngle.FRONT,
            presenterSex = GifPresenterSex.FEMALE
        )
        assertTrue(frontFemalePrompt.contains("an athletic woman"))
        assertTrue(frontFemalePrompt.contains("straight-on front view"))
    }

    @Test
    fun buildExerciseGifPrompt_defaultsSideToWallDrillsToFrontThreeQuarterView() {
        val perpendicularCue = "Stand perpendicular to a flat gym wall with your right shoulder right against the wall and chest facing forward, right elbow bent 90 degrees and tucked tightly to your ribs, forearm pointing straight ahead with the back of your wrist touching the wall; press the back of your wrist gently outward into the wall at light effort with zero arm movement, each side."
        val defaultPerpendicular = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Isometric External Rotation",
            cues = perpendicularCue,
            isTimed = true
        )
        assertTrue(defaultPerpendicular.contains("front 3/4 view"))
        assertTrue(defaultPerpendicular.contains("Demonstrate one side clearly."))
        assertTrue(defaultPerpendicular.contains("Realistic vertical photograph (9:16)"))
        assertTrue(defaultPerpendicular.contains("Vertical 9:16 portrait photograph filling the entire frame edge to edge"))

        val defaultSideways = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Isometric Abduction",
            cues = "Stand sideways right next to a flat gym wall with your working arm closest to the wall hanging straight down, each side."
        )
        assertTrue(defaultSideways.contains("front 3/4 view"))
        assertTrue(defaultSideways.contains("Demonstrate one side clearly."))

        val explicitSide = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Isometric External Rotation",
            cues = perpendicularCue,
            cameraAngle = GifCameraAngle.SIDE
        )
        assertTrue(explicitSide.contains("90-degree side view"))

        val explicitFront = GeminiTextSync.buildExerciseGifPrompt(
            exerciseName = "Isometric External Rotation",
            cues = perpendicularCue,
            cameraAngle = GifCameraAngle.FRONT
        )
        assertTrue(explicitFront.contains("straight-on front view"))
    }

    @Test
    fun recommendVisualMediaFormat_selectsPhotoForIsometricsAndGifForMotion() {
        assertEquals(VisualMediaFormat.PHOTO, GeminiTextSync.recommendVisualMediaFormat("Isometric External Rotation"))
        assertEquals(VisualMediaFormat.PHOTO, GeminiTextSync.recommendVisualMediaFormat("Isometric Abduction"))
        assertEquals(VisualMediaFormat.PHOTO, GeminiTextSync.recommendVisualMediaFormat("Isometric Internal Rotation"))
        assertEquals(VisualMediaFormat.PHOTO, GeminiTextSync.recommendVisualMediaFormat("Scapular Retraction Holds"))
        assertEquals(VisualMediaFormat.PHOTO, GeminiTextSync.recommendVisualMediaFormat("Wall Sit"))
        assertEquals(
            VisualMediaFormat.PHOTO,
            GeminiTextSync.recommendVisualMediaFormat("Shoulder Hold", "Hold steady with zero arm movement")
        )

        assertEquals(VisualMediaFormat.GIF, GeminiTextSync.recommendVisualMediaFormat("Pendulum Swings"))
        assertEquals(VisualMediaFormat.GIF, GeminiTextSync.recommendVisualMediaFormat("Cat-Cow Stretch"))
        assertEquals(VisualMediaFormat.GIF, GeminiTextSync.recommendVisualMediaFormat("Copenhagen Side Plank"))
        assertEquals(VisualMediaFormat.GIF, GeminiTextSync.recommendVisualMediaFormat("Band Pull-Aparts (Low)"))
    }
}
