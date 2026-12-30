package app.tolv.android

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

enum class GifCameraAngle { SIDE, FRONT }

enum class GifPresenterSex { MALE, FEMALE }

enum class VisualMediaFormat { GIF, PHOTO }

object GeminiTextSync {

    val FORMAT_TEMPLATE = """
        === ROUTINE: Upper Push ===
        Notes: Focus on controlled reps
        - Elliptical Warm-Up | 1x5m | Stand upright holding moving handles; stride at an easy pace to warm up shoulders and hips.
        - Barbell Bench Press | 4x6-8 | 80kg | Lie flat on bench with feet planted and shoulder blades pinched back; lower bar slowly to mid-chest, pause 1s, then press straight back up.
        - Push-Ups | 3x15 | bw | Start in high plank with hands just outside shoulders and body straight; bend elbows at 45 degrees to lower chest near floor, then push back to full lockout.
        - Pull-Ups | 3x8 | bw | Hang from bar with overhand shoulder-width grip and straight arms; drive elbows down to pull chest toward bar, then lower slowly to full hang. // Lat Pulldown | 3x10 | 60kg | Sit tall with thighs locked under pads and wide overhand grip; lean back slightly, pull bar smoothly to upper chest, then control arms back overhead.
    """.trimIndent()

    private val DATE_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    private val DATE_TIME_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

    private val TIME_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun formatWeightKg(kg: Double?): String {
        if (kg == null) return ""
        val rounded = round(kg * 100.0) / 100.0
        return if (abs(rounded - rounded.toLong().toDouble()) < 0.005) {
            rounded.toLong().toString()
        } else {
            val oneDec = round(rounded * 10.0) / 10.0
            if (abs(rounded - oneDec) < 0.005) {
                String.format(Locale.US, "%.1f", oneDec)
            } else {
                String.format(Locale.US, "%.2f", rounded)
            }
        }
    }

    fun formatCompactDuration(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        return when {
            safe > 60 && safe % 60 == 0 -> "${safe / 60}m"
            safe > 60 -> "${safe / 60}m${safe % 60}s"
            else -> "${safe}s"
        }
    }

    private val DURATION_MM_SS_RE = Regex("""^(\d+)\s*:\s*(\d{1,2})$""")
    private val DURATION_MIN_SEC_RE = Regex(
        """^(\d+)\s*m(?:in(?:s|utes?)?)?\s*(\d+)\s*s(?:ec(?:s|onds?)?)?$""",
        RegexOption.IGNORE_CASE
    )
    private val DURATION_MIN_RE = Regex(
        """^(\d+(?:[.,]\d+)?)\s*m(?:in(?:s|utes?)?)?$""",
        RegexOption.IGNORE_CASE
    )
    private val DURATION_SEC_RE = Regex(
        """^(\d+)\s*(?:s(?:ec(?:s|onds?)?)?)?$""",
        RegexOption.IGNORE_CASE
    )

    fun parseDurationInput(raw: String): Int? {
        val cleaned = raw.trim().lowercase(Locale.US)
        if (cleaned.isEmpty()) return null

        DURATION_MM_SS_RE.matchEntire(cleaned)?.let { m ->
            val mins = m.groupValues[1].toIntOrNull() ?: return null
            val secs = m.groupValues[2].toIntOrNull() ?: return null
            return (mins * 60 + secs).takeIf { it > 0 }
        }
        DURATION_MIN_SEC_RE.matchEntire(cleaned)?.let { m ->
            val mins = m.groupValues[1].toIntOrNull() ?: return null
            val secs = m.groupValues[2].toIntOrNull() ?: return null
            return (mins * 60 + secs).takeIf { it > 0 }
        }
        DURATION_MIN_RE.matchEntire(cleaned)?.let { m ->
            val mins = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            return round(mins * 60.0).toInt().takeIf { it > 0 }
        }
        DURATION_SEC_RE.matchEntire(cleaned)?.let { m ->
            val secs = m.groupValues[1].toIntOrNull() ?: return null
            return secs.takeIf { it > 0 }
        }
        return null
    }

    fun formatTargetSummary(
        targetSets: Int,
        repsMin: Int?,
        repsMax: Int?,
        durationSec: Int?
    ): String {
        return when {
            durationSec != null && durationSec > 0 -> "${targetSets}x${formatCompactDuration(durationSec)}"
            repsMin != null && repsMax != null && repsMax != repsMin -> "${targetSets}x${repsMin}-${repsMax}"
            repsMin != null -> "${targetSets}x${repsMin}"
            repsMax != null -> "${targetSets}x${repsMax}"
            else -> "${targetSets} sets"
        }
    }

    fun formatDurationShort(durationSec: Long?): String {
        if (durationSec == null || durationSec <= 0) return "—"
        val mins = durationSec / 60
        val secs = durationSec % 60
        return if (mins >= 60) {
            val hrs = mins / 60
            val remMins = mins % 60
            "${hrs}h ${remMins}m"
        } else if (mins > 0) {
            "${mins} min"
        } else {
            "${secs}s"
        }
    }

    fun buildAskGeminiPrompt(
        request: String,
        biometrics: BiometricsSnapshot?,
        includeBiometrics: Boolean,
        existingRoutines: List<GymRoutine>,
        includeExistingRoutines: Boolean
    ): String = buildString {
        appendLine("Design my strength training routine(s).")
        val trimmedRequest = request.trim()
        if (trimmedRequest.isNotEmpty()) {
            appendLine()
            appendLine("Goal / Request:")
            appendLine(trimmedRequest)
        }

        if (includeBiometrics && biometrics != null) {
            appendLine()
            append(formatBiometricsSection(biometrics))
        }

        if (includeExistingRoutines && existingRoutines.isNotEmpty()) {
            appendLine()
            append(formatCurrentRoutinesSection(existingRoutines))
        }

        appendLine()
        appendLine("IMPORTANT: Reply with the routine(s) in this exact plain-text format so I can paste and import directly into my tracker:")
        appendLine(FORMAT_TEMPLATE)
        appendLine()
        append("Use kg for weights (if mentioned) and seconds for rest (e.g. rest 90s). For each exercise's last field (no pipes): Setup — ONE fixed starting posture on gym equipment/surfaces (flat weight bench, rack upright, gym wall, exercise mat; never home furniture like a table, chair, or bed, and no 'or' choices). Movement — 1–2 plain visual sentences describing only visible posture and physical motion from start to finish (omit benefits or anatomy filler).")
    }.trim()

    fun buildProgressExportText(
        workouts: List<GymWorkout>,
        currentRoutines: List<GymRoutine>,
        biometrics: BiometricsSnapshot?,
        scopeLabel: String,
        userNote: String,
        includeBiometrics: Boolean,
        includeCurrentRoutines: Boolean,
        askForUpdatedRoutines: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault(),
        watchWorkouts: List<WorkoutSessionItem> = emptyList(),
        workoutAnalysis: WorkoutAnalysis? = null
    ): String = buildString {
        val totalSessions = workouts.size + watchWorkouts.size
        appendLine("Here is my training progress ($scopeLabel, $totalSessions workout(s)). Please review my progression, fatigue/recovery, and give feedback.")

        if (includeBiometrics && biometrics != null) {
            appendLine()
            append(formatBiometricsSection(biometrics))
        }

        if (includeCurrentRoutines && currentRoutines.isNotEmpty()) {
            appendLine()
            append(formatCurrentRoutinesSection(currentRoutines))
        }

        appendLine()
        appendLine("=== COMPLETED GYM WORKOUTS ===")
        if (workouts.isEmpty()) {
            appendLine("(No completed gym workouts in this period.)")
        } else {
            workouts.forEachIndexed { idx, w ->
                if (idx > 0) appendLine()
                val dateStr = Instant.ofEpochMilli(w.finishedAt ?: w.startedAt)
                    .atZone(zoneId)
                    .format(DATE_TIME_FMT)
                val durStr = formatDurationShort(w.durationSec)
                val hrStr = if (w.avgHrBpm != null || w.maxHrBpm != null) {
                    " | HR avg ${w.avgHrBpm ?: "—"} / peak ${w.maxHrBpm ?: "—"} bpm"
                } else {
                    ""
                }
                appendLine("Workout: ${w.name} | $dateStr | $durStr$hrStr")
                appendWorkoutExercisesAndNotes(this, w)
            }
        }

        if (workoutAnalysis != null) {
            appendLine()
            append(formatWorkoutTelemetrySection(workoutAnalysis, biometrics?.age, zoneId))
        }

        if (watchWorkouts.isNotEmpty()) {
            appendLine()
            appendLine("=== WATCH / CARDIO WORKOUTS ===")
            for (ws in watchWorkouts) {
                val dateStr = ws.startTime.atZone(zoneId).format(DATE_TIME_FMT)
                appendLine("- $dateStr | ${ws.title} | ${ws.durationMinutes} min")
            }
        }

        val trimmedNote = userNote.trim()
        if (trimmedNote.isNotEmpty()) {
            appendLine()
            appendLine("=== MY NOTE / QUESTION ===")
            appendLine(trimmedNote)
        }

        if (askForUpdatedRoutines) {
            appendLine()
            appendLine("If you recommend changing any routine, output the full updated routine(s) in this exact importable format:")
            append(FORMAT_TEMPLATE)
        }
    }.trim()

    fun buildRoutineTemplateCopyText(): String = buildString {
        appendLine("Output the workout routine(s) in this exact plain-text format so I can paste and import them directly into my tracker:")
        appendLine()
        appendLine(FORMAT_TEMPLATE)
        appendLine()
        appendLine("Supported exercise types (one exercise per line starting with '- ', pipe-separated as shown above):")
        appendLine("Weighted reps: Name, SetsxReps (e.g. 4x6-8 or 3x10), optional planned weight in kg (omit if unknown), clear visual form description")
        appendLine("Bodyweight reps: Name, SetsxReps, literal 'bw' field (required so kg column is hidden), clear visual form description")
        appendLine("Timed (cardio, warm-ups, planks, stretches, holds): Name, SetsxDuration using a SINGLE duration with 'm' or 's' (e.g. 1x5m, 3x60s — avoid ranges like 300-420s), clear visual form description")
        appendLine("Weighted timed (carries, weighted holds): Name, SetsxDuration (e.g. 3x40s), weight in kg (e.g. 32kg), clear visual form description")
        appendLine("Rotating slot (alternates every other session): put all options on ONE line separated by // (each option uses its own type above)")
        appendLine("Cue rules (last field — used for live form guidance and demo GIFs):")
        appendLine("Setup: commit to ONE fixed starting posture and gym surface/equipment (flat weight bench, rack upright, gym wall, exercise mat — never home furniture like a table, chair, or bed, and no 'or' choices).")
        appendLine("Movement: write 1–2 plain visual sentences describing only visible posture and physical motion from start to finish (include 'each side' if unilateral; omit benefits or anatomy filler).")
        append("Format: plain text only (no markdown tables, no pipes inside cues, omit rest intervals); keep === ROUTINE: ... === when updating an existing routine.")
    }.trim()

    fun recommendVisualMediaFormat(exerciseName: String, cues: String? = null): VisualMediaFormat {
        val cleanName = stripMarkdown(exerciseName).ifEmpty { "Gym Exercise" }
        val cleanCues = cues
            ?.let { stripMarkdown(it) }
            ?.replace(BARE_URL_RE, "")
            ?.replace(MULTI_SPACE_RE, " ")
            ?.trim()
            .orEmpty()
        val combined = "$cleanName $cleanCues"
        val isDynamicMobility = DYNAMIC_MOBILITY_RE.containsMatchIn(combined)
        val isIsometric = ISOMETRIC_RE.containsMatchIn(combined) && !isDynamicMobility
        return if (isIsometric) VisualMediaFormat.PHOTO else VisualMediaFormat.GIF
    }

    fun buildExerciseGifPrompt(
        exerciseName: String,
        cues: String? = null,
        cameraAngle: GifCameraAngle? = null,
        presenterSex: GifPresenterSex? = null,
        isTimed: Boolean? = null,
        usesWeight: Boolean? = null,
        mediaFormat: VisualMediaFormat? = null
    ): String = buildString {
        val cleanName = stripMarkdown(exerciseName).ifEmpty { "Gym Exercise" }
        val cleanCues = cues
            ?.let { stripMarkdown(it) }
            ?.replace(BARE_URL_RE, "")
            ?.replace(MULTI_SPACE_RE, " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val combined = "$cleanName ${cleanCues.orEmpty()}"
        val isDynamicMobility = DYNAMIC_MOBILITY_RE.containsMatchIn(combined)
        val isIsometric = ISOMETRIC_RE.containsMatchIn(combined) && !isDynamicMobility
        val resolvedFormat = mediaFormat ?: if (isIsometric) VisualMediaFormat.PHOTO else VisualMediaFormat.GIF
        val isCircular = CIRCULAR_RE.containsMatchIn(combined)
        val isStaticHold = (isTimed != false) && STRETCH_OR_HOLD_RE.containsMatchIn(combined) && !isDynamicMobility
        val isUnilateral = UNILATERAL_RE.containsMatchIn(combined)
        val isHorizontal = HORIZONTAL_EXERCISE_RE.containsMatchIn(combined)
        val isVertical = !isHorizontal && STANDING_EXERCISE_RE.containsMatchIn(combined)
        val isSideToWall = SIDE_TO_WALL_RE.containsMatchIn(combined)
        val hasWeightEquipment = usesWeight == true || WEIGHT_EQUIPMENT_RE.containsMatchIn(combined)
        val hasNonWeightProp = NON_WEIGHT_PROP_RE.containsMatchIn(combined)
        val presenterSubject = when (presenterSex) {
            GifPresenterSex.MALE -> "an athletic man"
            GifPresenterSex.FEMALE -> "an athletic woman"
            null -> "an athletic person"
        }
        val cameraView = when (cameraAngle) {
            GifCameraAngle.SIDE -> "90-degree side view"
            GifCameraAngle.FRONT -> "straight-on front view"
            null -> if (isSideToWall) "front 3/4 view" else "side or 3/4 view"
        }

        if (resolvedFormat == VisualMediaFormat.PHOTO) {
            if (isVertical) {
                appendLine("Realistic vertical photograph (9:16) of $presenterSubject in dark athletic wear in a modern gym demonstrating $cleanName.")
            } else {
                appendLine("Realistic widescreen photograph (16:9) of $presenterSubject in dark athletic wear in a modern gym demonstrating $cleanName.")
            }
        } else if (isVertical) {
            appendLine("Seamless 3-second looping vertical animated GIF (9:16) of $presenterSubject in dark athletic wear in a modern gym demonstrating $cleanName.")
        } else {
            appendLine("Seamless 3-second looping widescreen animated GIF (16:9) of $presenterSubject in dark athletic wear in a modern gym demonstrating $cleanName.")
        }
        appendLine()
        val cueSentence = if (cleanCues != null) {
            val normalized = if (cleanCues.endsWith(".") || cleanCues.endsWith("!") || cleanCues.endsWith("?")) cleanCues else "$cleanCues."
            when {
                hasWeightEquipment -> "$normalized Keep equipment exactly where described."
                hasNonWeightProp -> normalized
                else -> "$normalized Bare, empty hands."
            }
        } else {
            val base = "Standard textbook starting posture, equipment setup, and full controlled range of motion for $cleanName."
            if (!hasWeightEquipment && !hasNonWeightProp) "$base Bare, empty hands." else base
        }
        appendLine(cueSentence)
        appendLine()
        val unilateralHint = if (isUnilateral) " Demonstrate one side clearly." else ""
        if (resolvedFormat == VisualMediaFormat.PHOTO) {
            appendLine("Show this exact posture clearly in a single crisp still pose.$unilateralHint")
            if (isVertical) {
                append("Vertical 9:16 portrait photograph filling the entire frame edge to edge, full-body $cameraView with headroom above head and floor space below feet, continuous modern gym background, natural gym lighting, sharp focus, realistic DSLR photo, no text.")
            } else {
                append("Wide horizontal 16:9 photograph filling the entire frame edge to edge, full-body $cameraView with headroom above head and floor space below feet, continuous modern gym background across the full width, natural gym lighting, sharp focus, realistic DSLR photo, no text.")
            }
        } else {
            when {
                isIsometric -> appendLine("Hold this exact position steadily for 3 seconds with calm breathing.$unilateralHint")
                isCircular -> appendLine("Keep the motion smooth and continuous for 2 full loops back to the start.$unilateralHint")
                isStaticHold -> appendLine("Ease smoothly into the stretch, pause briefly, and return gently to the start for a seamless loop.$unilateralHint")
                else -> appendLine("Perform 1 slow, controlled full repetition and return smoothly to the starting position for a seamless loop.$unilateralHint")
            }
            if (isVertical) {
                append("Static tripod camera, vertical 9:16 portrait shot filling the entire frame edge to edge, full-body $cameraView with headroom above head and floor space below feet, continuous modern gym background, natural gym lighting, realistic footage, no text.")
            } else {
                append("Static tripod camera, wide horizontal 16:9 widescreen shot filling the entire frame edge to edge, full-body $cameraView with headroom above head and floor space below feet, continuous modern gym background across the full width, natural gym lighting, realistic footage, no text.")
            }
        }
    }.trim()

    fun buildSingleGuidedWorkoutExportText(
        workout: GymWorkout,
        analysis: WorkoutAnalysis? = null,
        biometrics: BiometricsSnapshot? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String = buildString {
        appendLine("Analyze my workout performance and heart rate response. Highlight strengths, fatigue signs, and concrete weight/rep or rest adjustments for next session.")

        if (biometrics != null) {
            appendLine()
            append(formatBiometricsSection(biometrics))
        }

        appendLine()
        appendLine("=== WORKOUT ===")
        val timeWinStr = formatWorkoutTimeWindow(workout.startedAt, workout.finishedAt, zoneId)
        val durStr = formatDurationShort(workout.durationSec)
        val completedSets = workout.exercises.sumOf { ex -> ex.sets.count { it.completed } }
        val volKg = workoutVolumeKg(workout).roundToInt()
        val hrStr = if (workout.avgHrBpm != null || workout.maxHrBpm != null) {
            " | HR avg ${workout.avgHrBpm ?: "—"} / peak ${workout.maxHrBpm ?: "—"} bpm"
        } else {
            ""
        }
        appendLine("Workout: ${workout.name} | $timeWinStr | $durStr | $completedSets sets | $volKg kg$hrStr")
        appendWorkoutExercisesAndNotes(this, workout, zoneId)

        if (analysis != null) {
            appendLine()
            append(formatWorkoutTelemetrySection(analysis, biometrics?.age, zoneId))
        }
    }.trim()

    fun buildGuidedComparisonExportText(
        current: GymWorkout,
        previous: GymWorkout,
        currentAnalysis: WorkoutAnalysis? = null,
        biometrics: BiometricsSnapshot? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String = buildString {
        appendLine("Compare these two workouts (current vs earlier). Analyze progression in weights, reps, volume, and heart rate response, and suggest concrete adjustments for next session.")

        if (biometrics != null) {
            appendLine()
            append(formatBiometricsSection(biometrics))
        }

        appendLine()
        appendLine("=== WORKOUT COMPARISON ===")
        appendLine(formatGuidedSummaryLine("Current", current, zoneId))
        appendLine(formatGuidedSummaryLine("Earlier", previous, zoneId))

        val currVol = workoutVolumeKg(current)
        val prevVol = workoutVolumeKg(previous)
        val volDiff = (currVol - prevVol).roundToInt()
        val deltaParts = mutableListOf<String>()
        val volSign = if (volDiff >= 0) "+" else ""
        if (prevVol > 0.0) {
            val pct = ((currVol - prevVol) * 100.0 / prevVol)
            val pctStr = String.format(Locale.US, "%+.1f%%", pct)
            deltaParts.add("Volume $volSign$volDiff kg ($pctStr)")
        } else {
            deltaParts.add("Volume $volSign$volDiff kg")
        }
        val currMin = ((current.durationSec ?: 0L) / 60L).toInt()
        val prevMin = ((previous.durationSec ?: 0L) / 60L).toInt()
        deltaParts.add("Duration ${formatSignedInt(currMin - prevMin)}m")
        if (current.avgHrBpm != null && previous.avgHrBpm != null) {
            deltaParts.add("Avg HR ${formatSignedInt(current.avgHrBpm - previous.avgHrBpm)} bpm")
        }
        if (current.maxHrBpm != null && previous.maxHrBpm != null) {
            deltaParts.add("Peak HR ${formatSignedInt(current.maxHrBpm - previous.maxHrBpm)} bpm")
        }
        appendLine("Deltas: ${deltaParts.joinToString(" | ")}")

        appendLine()
        appendLine("=== EXERCISE COMPARISON ===")
        val currWindows = GymHrSync.computeExerciseTimeWindows(current)
        val prevWindows = GymHrSync.computeExerciseTimeWindows(previous)
        val orderedKeys = LinkedHashMap<String, Pair<GymWorkoutExercise?, GymWorkoutExercise?>>()
        for (ex in current.exercises) {
            val k = ex.name.trim().lowercase(Locale.US)
            orderedKeys[k] = ex to orderedKeys[k]?.second
        }
        for (ex in previous.exercises) {
            val k = ex.name.trim().lowercase(Locale.US)
            val existing = orderedKeys[k]
            orderedKeys[k] = (existing?.first) to (existing?.second ?: ex)
        }

        for ((_, pair) in orderedKeys) {
            val currEx = pair.first
            val prevEx = pair.second
            val displayName = currEx?.name ?: prevEx?.name ?: continue
            appendLine("- $displayName:")

            val currDone = currEx?.sets?.filter { it.completed } ?: emptyList()
            val prevDone = prevEx?.sets?.filter { it.completed } ?: emptyList()

            appendLine("  Current: ${formatExercisePerfSummary(currDone, currEx?.note, currEx?.let { currWindows[it.id] }, zoneId)}")
            appendLine("  Earlier: ${formatExercisePerfSummary(prevDone, prevEx?.note, prevEx?.let { prevWindows[it.id] }, zoneId)}")

            if (currDone.isNotEmpty() && prevDone.isNotEmpty()) {
                val exDeltas = mutableListOf<String>()
                val currExVol = exerciseVolumeKg(currDone)
                val prevExVol = exerciseVolumeKg(prevDone)
                if (currExVol > 0.0 || prevExVol > 0.0) {
                    val vDiff = (currExVol - prevExVol).roundToInt()
                    exDeltas.add("Volume ${formatSignedInt(vDiff)} kg")
                }
                val currTopW = currDone.mapNotNull { it.weightKg }.maxOrNull()
                val prevTopW = prevDone.mapNotNull { it.weightKg }.maxOrNull()
                if (currTopW != null && prevTopW != null && abs(currTopW - prevTopW) >= 0.01) {
                    val wDiff = currTopW - prevTopW
                    val wSign = if (wDiff >= 0) "+" else "-"
                    exDeltas.add("Top weight $wSign${formatWeightKg(abs(wDiff))} kg")
                }
                val currReps = currDone.sumOf { it.reps ?: 0 }
                val prevReps = prevDone.sumOf { it.reps ?: 0 }
                if ((currReps > 0 || prevReps > 0) && currReps != prevReps) {
                    exDeltas.add("Reps ${formatSignedInt(currReps - prevReps)}")
                }
                val currSetHrs = currDone.mapNotNull { it.peakHrBpm ?: it.avgHrBpm }
                val prevSetHrs = prevDone.mapNotNull { it.peakHrBpm ?: it.avgHrBpm }
                if (currSetHrs.isNotEmpty() && prevSetHrs.isNotEmpty()) {
                    val avgSetDiff = currSetHrs.average().roundToInt() - prevSetHrs.average().roundToInt()
                    val peakSetDiff = (currSetHrs.maxOrNull() ?: 0) - (prevSetHrs.maxOrNull() ?: 0)
                    exDeltas.add("Set avg HR ${formatSignedInt(avgSetDiff)} bpm / peak HR ${formatSignedInt(peakSetDiff)} bpm")
                }
                if (exDeltas.isNotEmpty()) {
                    appendLine("  Delta: ${exDeltas.joinToString(" | ")}")
                }
            }
        }

        if (currentAnalysis != null) {
            appendLine()
            append(formatWorkoutTelemetrySection(currentAnalysis, biometrics?.age, zoneId))
        }
    }.trim()

    fun buildWatchComparisonExportText(
        current: WorkoutAnalysis,
        previous: WorkoutAnalysis,
        biometrics: BiometricsSnapshot? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String = buildString {
        appendLine("Compare these two workouts (current vs earlier). Analyze heart rate intensity, cardiac drift, zones, recovery (HRR), and overall conditioning progress.")

        if (biometrics != null) {
            appendLine()
            append(formatBiometricsSection(biometrics))
        }

        appendLine()
        appendLine("=== WORKOUT COMPARISON ===")
        appendLine(formatWatchSummaryLine("Current", current, zoneId))
        appendLine(formatWatchSummaryLine("Earlier", previous, zoneId))

        val deltaParts = mutableListOf(
            "Duration ${formatSignedInt((current.durationMinutes - previous.durationMinutes).toInt())}m",
            "Avg HR ${formatSignedInt(current.avgHrBpm - previous.avgHrBpm)} bpm",
            "Peak HR ${formatSignedInt(current.peakHrBpm - previous.peakHrBpm)} bpm",
            "Burn ${formatSignedInt((current.totalCaloriesKcal - previous.totalCaloriesKcal).roundToInt())} kcal"
        )
        if (current.distanceMeters != null && previous.distanceMeters != null &&
            current.distanceMeters > 0 && previous.distanceMeters > 0
        ) {
            val dKm = (current.distanceMeters - previous.distanceMeters) / 1000.0
            deltaParts.add(String.format(Locale.US, "Distance %+.2f km", dKm))
        }
        val currHrr = current.recovery?.drop1MinBpm?.takeIf { it > 0 }
        val prevHrr = previous.recovery?.drop1MinBpm?.takeIf { it > 0 }
        if (currHrr != null && prevHrr != null) {
            deltaParts.add("HRR60 ${formatSignedInt(currHrr - prevHrr)} bpm drop")
        }
        appendLine("Deltas: ${deltaParts.joinToString(" | ")}")

        appendLine()
        append(
            formatWorkoutTelemetrySection(
                analysis = current,
                age = biometrics?.age,
                zoneId = zoneId,
                header = "=== CURRENT WORKOUT HR TELEMETRY ==="
            )
        )

        appendLine()
        append(
            formatWorkoutTelemetrySection(
                analysis = previous,
                age = biometrics?.age,
                zoneId = zoneId,
                header = "=== EARLIER WORKOUT HR TELEMETRY ==="
            )
        )
    }.trim()

    private fun workoutVolumeKg(w: GymWorkout): Double {
        return w.exercises.sumOf { ex ->
            exerciseVolumeKg(ex.sets.filter { it.completed })
        }
    }

    private fun exerciseVolumeKg(sets: List<GymWorkoutSet>): Double {
        return sets.sumOf { s ->
            if (s.weightKg != null && s.reps != null) s.weightKg * s.reps else 0.0
        }
    }

    private fun formatWorkoutTimeWindow(startedAt: Long, finishedAt: Long?, zoneId: ZoneId): String {
        val startZ = Instant.ofEpochMilli(startedAt).atZone(zoneId)
        return if (finishedAt != null) {
            val endZ = Instant.ofEpochMilli(finishedAt).atZone(zoneId)
            "${startZ.format(DATE_FMT)} ${startZ.format(TIME_FMT)}–${endZ.format(TIME_FMT)}"
        } else {
            startZ.format(DATE_TIME_FMT)
        }
    }

    private fun formatGuidedSummaryLine(label: String, w: GymWorkout, zoneId: ZoneId): String {
        val timeWinStr = formatWorkoutTimeWindow(w.startedAt, w.finishedAt, zoneId)
        val durStr = formatDurationShort(w.durationSec)
        val sets = w.exercises.sumOf { ex -> ex.sets.count { it.completed } }
        val vol = workoutVolumeKg(w).roundToInt()
        val hr = if (w.avgHrBpm != null || w.maxHrBpm != null) {
            " | HR avg ${w.avgHrBpm ?: "—"} / peak ${w.maxHrBpm ?: "—"} bpm"
        } else {
            ""
        }
        return "$label: ${w.name} | $timeWinStr | $durStr | $sets sets | $vol kg$hr"
    }

    private fun formatExercisePerfSummary(
        doneSets: List<GymWorkoutSet>,
        note: String?,
        window: ExerciseTimeWindow? = null,
        zoneId: ZoneId? = null
    ): String {
        if (doneSets.isEmpty()) return "(not performed)"
        val setsStr = doneSets.joinToString(", ") { formatLoggedSet(it, zoneId) }
        val winPrefix = if (window != null && zoneId != null) {
            val ws = Instant.ofEpochMilli(window.startMs).atZone(zoneId).format(TIME_FMT)
            val we = Instant.ofEpochMilli(window.endMs).atZone(zoneId).format(TIME_FMT)
            "[$ws–$we] "
        } else {
            ""
        }
        val vol = exerciseVolumeKg(doneSets).roundToInt()
        val volSuffix = if (vol > 0) " [vol: ${vol}kg]" else ""
        val noteSuffix = if (!note.isNullOrBlank()) " [note: ${note.trim()}]" else ""
        return "$winPrefix$setsStr$volSuffix$noteSuffix"
    }

    private fun formatWatchSummaryLine(label: String, a: WorkoutAnalysis, zoneId: ZoneId): String {
        val dateStr = a.startTime.atZone(zoneId).format(DATE_TIME_FMT)
        val parts = mutableListOf(
            "$label: ${a.title} | $dateStr | ${a.durationMinutes} min",
            "HR avg ${a.avgHrBpm} / peak ${a.peakHrBpm} / min ${a.minHrBpm} bpm",
            "${a.totalCaloriesKcal.roundToInt()} kcal"
        )
        if (a.distanceMeters != null && a.distanceMeters > 0) {
            parts.add(String.format(Locale.US, "%.2f km", a.distanceMeters / 1000.0))
        }
        a.recovery?.let { r ->
            parts.add("HRR60 ${formatHrrDrop(r.drop1MinBpm)} / HRR120 ${formatHrrDrop(r.drop2MinBpm)} (${r.rating})")
        }
        return parts.joinToString(" | ")
    }

    private fun formatSignedInt(value: Int): String = if (value >= 0) "+$value" else "$value"

    fun buildWorkoutHrCheckupText(
        analysis: WorkoutAnalysis,
        guidedWorkout: GymWorkout? = null,
        biometrics: BiometricsSnapshot? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String = buildString {
        appendLine("Please evaluate my heart rate response during this workout. Was my HR intensity, sustained load, and recovery appropriate/safe for this activity and my baseline, or should I adjust pacing or rest intervals?")

        if (biometrics != null) {
            appendLine()
            append(formatBiometricsSection(biometrics))
        }

        appendLine()
        append(formatWorkoutTelemetrySection(analysis, biometrics?.age, zoneId))

        if (guidedWorkout != null) {
            appendLine()
            appendLine("=== EXERCISES & SETS ===")
            appendWorkoutExercisesAndNotes(this, guidedWorkout, zoneId)
        }
    }.trim()

    private fun appendWorkoutExercisesAndNotes(
        sb: StringBuilder,
        w: GymWorkout,
        zoneId: ZoneId? = null
    ) {
        if (!w.notes.isNullOrBlank()) {
            sb.appendLine("Workout notes: ${w.notes.trim()}")
        }
        val windows = if (zoneId != null) GymHrSync.computeExerciseTimeWindows(w) else emptyMap()
        for (ex in w.exercises) {
            val completedSets = ex.sets.filter { it.completed }
            if (completedSets.isEmpty()) continue
            val setsStr = completedSets.joinToString(", ") { s ->
                formatLoggedSet(s, zoneId)
            }
            val targetStr = formatTargetSummary(
                ex.targetSets,
                ex.targetRepsMin,
                ex.targetRepsMax,
                ex.targetDurationSec
            )
            val targetWeightSuffix = if (ex.targetWeightKg != null && ex.trackingMode.usesWeight) {
                " @ ${formatWeightKg(ex.targetWeightKg)}kg"
            } else if (ex.trackingMode == ExerciseTrackingMode.BODYWEIGHT_REPS) {
                " BW"
            } else {
                ""
            }
            val winStr = if (zoneId != null) {
                windows[ex.id]?.let { win ->
                    val ws = Instant.ofEpochMilli(win.startMs).atZone(zoneId).format(TIME_FMT)
                    val we = Instant.ofEpochMilli(win.endMs).atZone(zoneId).format(TIME_FMT)
                    " [$ws–$we]"
                } ?: ""
            } else {
                ""
            }
            sb.append("- ${ex.name}$winStr (target $targetStr$targetWeightSuffix): $setsStr")
            if (!ex.note.isNullOrBlank()) {
                sb.append(" [note: ${ex.note.trim()}]")
            }
            sb.appendLine()
        }
    }

    private fun formatWorkoutTelemetrySection(
        analysis: WorkoutAnalysis,
        age: Int?,
        zoneId: ZoneId,
        header: String = "=== WORKOUT HR TELEMETRY ==="
    ): String = buildString {
        appendLine(header)
        val startZ = analysis.startTime.atZone(zoneId)
        val endZ = analysis.endTime.atZone(zoneId)
        val dateStr = startZ.format(DATE_FMT)
        val startTimeStr = startZ.format(TIME_FMT)
        val endTimeStr = endZ.format(TIME_FMT)
        val pkg = analysis.packageName
        val sourceLabel = when {
            pkg.contains("fitbit", ignoreCase = true) -> "Fitbit"
            pkg.contains("ohealth", ignoreCase = true) || pkg.contains("heytap", ignoreCase = true) -> "OnePlus Watch"
            pkg.isBlank() -> "Health Connect"
            else -> pkg
        }
        appendLine("Session: ${analysis.title} | $dateStr $startTimeStr–$endTimeStr | ${analysis.durationMinutes} min | Source: $sourceLabel")

        val hrMax = if (age != null && age in 10..100) {
            round(208.0 - 0.7 * age).toInt()
        } else {
            null
        }
        if (hrMax != null && hrMax > 0) {
            val avgPct = round(analysis.avgHrBpm * 100.0 / hrMax).toInt()
            val peakPct = round(analysis.peakHrBpm * 100.0 / hrMax).toInt()
            appendLine("HR Summary: Avg ${analysis.avgHrBpm} bpm (${avgPct}% HRmax) | Peak ${analysis.peakHrBpm} bpm (${peakPct}% HRmax) | Min ${analysis.minHrBpm} bpm")
        } else {
            appendLine("HR Summary: Avg ${analysis.avgHrBpm} bpm | Peak ${analysis.peakHrBpm} bpm | Min ${analysis.minHrBpm} bpm")
        }

        val points = analysis.hrPoints
        if (points.isNotEmpty()) {
            val totalBuckets = points.size
            val minGe150 = points.count { it.bpm >= 150 }
            val minGe160 = points.count { it.bpm >= 160 }
            val minGe170 = points.count { it.bpm >= 170 }
            val pct150 = (minGe150 * 100.0 / totalBuckets).roundToInt()
            val pct160 = (minGe160 * 100.0 / totalBuckets).roundToInt()
            val exposureParts = mutableListOf(
                "$minGe150 min >=150 bpm ($pct150%)",
                "$minGe160 min >=160 bpm ($pct160%)"
            )
            if (minGe170 > 0) {
                exposureParts.add("$minGe170 min >=170 bpm")
            }
            appendLine("High-HR Exposure: ${exposureParts.joinToString(" | ")}")
        }

        if (points.size >= 6) {
            val mid = points.size / 2
            val firstHalfAvg = points.subList(0, mid).map { it.bpm }.average().roundToInt()
            val secondHalfAvg = points.subList(mid, points.size).map { it.bpm }.average().roundToInt()
            val delta = secondHalfAvg - firstHalfAvg
            val deltaStr = if (delta >= 0) "+$delta" else "$delta"
            appendLine("Cardiac Drift: 1st half avg $firstHalfAvg bpm -> 2nd half avg $secondHalfAvg bpm ($deltaStr bpm)")
        }

        val z = analysis.zones
        if (hrMax != null && hrMax > 0) {
            val z1 = (hrMax * 0.60).roundToInt()
            val z2 = (hrMax * 0.70).roundToInt()
            val z3 = (hrMax * 0.80).roundToInt()
            val z4 = (hrMax * 0.90).roundToInt()
            appendLine("HR Zones (Tanaka HRmax $hrMax bpm):")
            appendLine("- Z1 (<$z1): ${fmtZoneMinutes(z.z1Minutes)} min (${z.z1Pct.roundToInt()}%)")
            appendLine("- Z2 ($z1-${z2 - 1}): ${fmtZoneMinutes(z.z2Minutes)} min (${z.z2Pct.roundToInt()}%)")
            appendLine("- Z3 ($z2-${z3 - 1}): ${fmtZoneMinutes(z.z3Minutes)} min (${z.z3Pct.roundToInt()}%)")
            appendLine("- Z4 ($z3-${z4 - 1}): ${fmtZoneMinutes(z.z4Minutes)} min (${z.z4Pct.roundToInt()}%)")
            appendLine("- Z5 (>=$z4): ${fmtZoneMinutes(z.z5Minutes)} min (${z.z5Pct.roundToInt()}%)")
        } else {
            appendLine("HR Zones:")
            appendLine("- Z1: ${fmtZoneMinutes(z.z1Minutes)} min (${z.z1Pct.roundToInt()}%)")
            appendLine("- Z2: ${fmtZoneMinutes(z.z2Minutes)} min (${z.z2Pct.roundToInt()}%)")
            appendLine("- Z3: ${fmtZoneMinutes(z.z3Minutes)} min (${z.z3Pct.roundToInt()}%)")
            appendLine("- Z4: ${fmtZoneMinutes(z.z4Minutes)} min (${z.z4Pct.roundToInt()}%)")
            appendLine("- Z5: ${fmtZoneMinutes(z.z5Minutes)} min (${z.z5Pct.roundToInt()}%)")
        }

        if (points.size >= 4) {
            val totalMins = maxOf(analysis.durationMinutes.toInt(), points.maxOf { it.minuteOffset } + 1)
            val blockMins = when {
                totalMins <= 30 -> 5
                totalMins <= 90 -> 10
                else -> 15
            }
            val blocks = points.groupBy { it.minuteOffset / blockMins }
                .entries
                .sortedBy { it.key }
                .map { (bucket, pts) ->
                    val startM = bucket * blockMins
                    val endM = (bucket + 1) * blockMins
                    val bAvg = pts.map { it.bpm }.average().roundToInt()
                    val bPeak = pts.maxOf { it.bpm }
                    "${startM}-${endM}m $bAvg/$bPeak"
                }
            appendLine("HR Timeline ($blockMins-min avg/peak bpm): ${blocks.joinToString(" | ")}")
        }

        analysis.recovery?.let { r ->
            appendLine("Post-Workout HRR: Baseline ${r.peakBpm} bpm | HRR60: ${formatHrrDrop(r.drop1MinBpm)} | HRR120: ${formatHrrDrop(r.drop2MinBpm)} | Rating: ${r.rating}")
            if (r.clinicalNote.isNotBlank()) {
                appendLine("HRR Note: ${r.clinicalNote}")
            }
        }

        val moveParts = mutableListOf(
            "${analysis.totalCaloriesKcal.roundToInt()} kcal (${String.format(Locale.US, "%.1f", analysis.burnRateKcalPerMin)} kcal/min)"
        )
        analysis.watchCaloriesKcal?.let {
            moveParts.add("Watch ${it.roundToInt()} kcal")
        }
        if (analysis.distanceMeters != null && analysis.distanceMeters > 0) {
            moveParts.add("${String.format(Locale.US, "%.2f", analysis.distanceMeters / 1000.0)} km")
        }
        appendLine("Energy & Movement: ${moveParts.joinToString(" | ")}")
    }

    private fun fmtZoneMinutes(minutes: Double): String {
        return if (minutes > 0.0 && minutes < 1.0) {
            String.format(Locale.US, "%.1f", minutes)
        } else {
            minutes.roundToInt().toString()
        }
    }

    private fun formatHrrDrop(dropBpm: Int): String = when {
        dropBpm > 0 -> "-$dropBpm bpm"
        dropBpm == 0 -> "0 bpm"
        else -> "+${-dropBpm} bpm"
    }

    private fun formatLoggedSet(s: GymWorkoutSet, zoneId: ZoneId? = null): String {
        val wStr = formatWeightKg(s.weightKg)
        val base = when {
            s.durationSec != null && s.durationSec > 0 -> {
                val durText = formatCompactDuration(s.durationSec)
                if (wStr.isNotEmpty()) "${wStr}kg x $durText" else durText
            }
            wStr.isNotEmpty() && s.reps != null -> "${wStr}kg x ${s.reps}"
            s.reps != null -> "BW x ${s.reps}"
            wStr.isNotEmpty() -> "${wStr}kg"
            else -> "done"
        }
        val timeStr = if (zoneId != null && s.completedAt != null) {
            " @${Instant.ofEpochMilli(s.completedAt).atZone(zoneId).format(TIME_FMT)}"
        } else {
            ""
        }
        val hr = s.peakHrBpm ?: s.avgHrBpm
        val hrStr = if (hr != null) " ($hr bpm)" else ""
        return "$base$timeStr$hrStr"
    }

    private fun formatBiometricsSection(b: BiometricsSnapshot): String = buildString {
        val sexLabel = if (b.isMale) "Male" else "Female"
        appendLine("=== BIOMETRICS & RECOVERY (TOLV) ===")
        appendLine("Athlete: ${b.userName}, $sexLabel, ${b.age}y, ${b.heightCm.toInt()} cm")
        val massLine = buildList {
            b.latestWeightKg?.let { add("Weight: ${formatWeightKg(it)} kg") }
            b.trendWeightKg?.let { add("Trend: ${formatWeightKg(it)} kg") }
            b.bodyFatPct?.let { add("BF: ${String.format(Locale.US, "%.1f", it)}%") }
            b.ffmKg?.let { add("FFM: ${formatWeightKg(it)} kg") }
            b.smmKg?.let { add("SMM: ${formatWeightKg(it)} kg") }
            b.waistCm?.let { add("Waist: ${formatWeightKg(it)} cm") }
        }
        if (massLine.isNotEmpty()) {
            appendLine(massLine.joinToString(" | "))
        }
        val recLine = buildList {
            b.restingHrBpm?.let { add("RHR: ${it.toInt()} bpm") }
            b.hrvRmssdMs?.let { add("HRV RMSSD: ${String.format(Locale.US, "%.1f", it)} ms") }
            b.sleepMinutes?.let { mins ->
                val h = mins / 60
                val m = mins % 60
                add("Sleep: ${h}h${String.format(Locale.US, "%02d", m)}m")
            }
            b.sleepNadirHr?.let { add("Sleep Nadir HR: ${it.toInt()} bpm") }
            b.avgDailySteps7d?.let { add("7d Avg Steps: $it/day") }
        }
        if (recLine.isNotEmpty()) {
            appendLine(recLine.joinToString(" | "))
        }
        if (b.recentCardioSummary.isNotEmpty()) {
            appendLine("Recent Watch/HC activity: ${b.recentCardioSummary.joinToString("; ")}")
        }
    }

    fun buildRoutineEditCopyText(routine: GymRoutine): String = buildString {
        appendLine("Here is my current routine. Reply with the full updated routine in this exact plain-text format (keep === ROUTINE: ... === to update in-place, plain text only, no markdown tables, omit rest intervals):")
        appendLine("Weighted reps: SetsxReps + optional kg (e.g. 4x6-8, 80kg). Bodyweight: include literal 'bw'. Timed (cardio/holds): SINGLE duration with 'm' or 's' (e.g. 1x5m, 3x60s — avoid ranges). Weighted timed: SetsxDuration + kg. Rotating options: ONE line separated by //.")
        appendLine("Setup: commit to ONE fixed starting posture and gym surface/equipment (flat weight bench, rack upright, gym wall, exercise mat — never home furniture like a table, chair, or bed, and no 'or' choices). Movement: write 1–2 plain visual sentences describing only visible posture and physical motion (no benefits/anatomy filler; no pipes inside cues).")
        appendLine()
        append(formatSingleRoutineBlock(routine))
    }.trim()

    private fun formatCurrentRoutinesSection(routines: List<GymRoutine>): String = buildString {
        appendLine("=== CURRENT ROUTINES ===")
        for (r in routines) {
            append(formatSingleRoutineBlock(r))
            appendLine()
        }
    }

    private fun formatRoutineOptionLine(opt: RoutineExerciseOption): String = buildString {
        val target = formatTargetSummary(
            opt.targetSets,
            opt.targetRepsMin,
            opt.targetRepsMax,
            opt.targetDurationSec
        )
        append("${opt.name} | $target")
        if (opt.targetWeightKg != null && opt.trackingMode.usesWeight) {
            append(" | ${formatWeightKg(opt.targetWeightKg)}kg")
        }
        if (opt.trackingMode == ExerciseTrackingMode.BODYWEIGHT_REPS) {
            append(" | bw")
        } else if (opt.trackingMode == ExerciseTrackingMode.WEIGHT_TIME) {
            append(" | weighted")
        }
        if (opt.restSeconds > 0) {
            append(" | rest ${opt.restSeconds}s")
        }
        if (!opt.notes.isNullOrBlank()) {
            append(" | ${opt.notes.trim()}")
        }
    }

    private fun formatSingleRoutineBlock(r: GymRoutine): String = buildString {
        appendLine("=== ROUTINE: ${r.name} ===")
        if (!r.description.isNullOrBlank()) {
            appendLine("Notes: ${r.description.trim()}")
        }
        for (ex in r.exercises) {
            append("- ")
            append(ex.allOptions().joinToString(" // ") { formatRoutineOptionLine(it) })
            appendLine()
        }
    }.trimEnd()

    // ==================== Parser ====================

    private val TRIPLE_EQ_HEADER_RE = Regex("""^===\s*(.+?)\s*===$""")
    private val MD_HEADER_RE = Regex("""^#{1,4}\s+(.+?)\s*$""")
    private val BOLD_HEADER_RE = Regex("""^\*\*(?:Routine|Workout|Day\s*\d+)\s*:\s*(.+?)\*\*$""", RegexOption.IGNORE_CASE)
    private val HEADER_PREFIX_RE = Regex("""^(?:ROUTINE|WORKOUT|PLAN|DAY\s*\d*)\s*:\s*""", RegexOption.IGNORE_CASE)
    private val NOTES_LINE_RE = Regex("""^(?:Notes?|Description)\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val BULLET_PREFIX_RE = Regex("""^(?:[-*•]+|\d+[.)])\s+(.+)$""")
    private val CODE_FENCE_RE = Regex("""^```.*$""")
    private val CONTINUATION_STOP_RE = Regex(
        """^(?:Supported exercise types|Cue rules|Formatting rules|Setup:|Movement:|Format:|Weighted reps:|Bodyweight reps:|Timed\b|Weighted timed:|Rotating slot|Notes?:|Tip:|Let me know|Hope this helps)""",
        RegexOption.IGNORE_CASE
    )
    private val BW_SEGMENT_RE = Regex("""^(?:bw|body\s*weight|unweighted)$""", RegexOption.IGNORE_CASE)
    private val BW_INLINE_RE = Regex("""\b(?:bw|body\s*weight)\b""", RegexOption.IGNORE_CASE)
    private val WEIGHTED_SEGMENT_RE = Regex("""^(?:weighted|kg|load|loaded)$""", RegexOption.IGNORE_CASE)
    private val WEIGHT_SEGMENT_RE = Regex("""^(?:@\s*|at\s+)?(\d+(?:[.,]\d+)?)\s*kg$""", RegexOption.IGNORE_CASE)
    private val WEIGHT_INLINE_RE = Regex("""(?:@\s*|at\s+)?(\d+(?:[.,]\d+)?)\s*kg\b""", RegexOption.IGNORE_CASE)

    private fun parseKgValue(raw: String): Double? {
        return raw.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.5..500.0 }
    }

    private val SETS_X_TIME_RANGE_RE = Regex(
        """(\d+)\s*[x×]\s*(\d+)\s*(?:m|min|mins|minute|minutes|s|sec|secs|second|seconds)?\s*[-–—to]+\s*(\d+)\s*(?:(m|min|mins|minute|minutes)\b|(s|sec|secs|second|seconds)\b)""",
        RegexOption.IGNORE_CASE
    )
    private val SETS_X_TIME_RE = Regex(
        """(\d+)\s*[x×]\s*(?:(\d+)\s*m(?:in)?\s*(\d+)\s*s(?:ec)?|(\d+)\s*(?:m|min|mins|minute|minutes)\b|(\d+)\s*(?:s|sec|secs|second|seconds)\b)""",
        RegexOption.IGNORE_CASE
    )
    private val SETS_X_REPS_RE = Regex(
        """(\d+)\s*[x×]\s*(\d+)(?:\s*[-–—to]+\s*(\d+))?(?:\s*reps?)?""",
        RegexOption.IGNORE_CASE
    )
    private val SETS_X_AMRAP_RE = Regex(
        """(\d+)\s*[x×]\s*AMRAP\b""",
        RegexOption.IGNORE_CASE
    )
    private val SETS_OF_REPS_RE = Regex(
        """(\d+)\s*sets?\s*(?:of\s*)?(\d+)(?:\s*[-–—to]+\s*(\d+))?\s*reps?""",
        RegexOption.IGNORE_CASE
    )
    private val SETS_OF_TIME_RE = Regex(
        """(\d+)\s*sets?\s*(?:of\s*)?(\d+)\s*(?:(m|min|mins|minute|minutes)|(s|sec|secs|second|seconds))""",
        RegexOption.IGNORE_CASE
    )

    private val REST_MM_SS_RE = Regex(
        """rest\s*[:=]?\s*(\d+)\s*:\s*(\d{1,2})""",
        RegexOption.IGNORE_CASE
    )
    private val REST_VAL_RE = Regex(
        """(?:rest\s*[:=]?\s*(\d+)\s*(m|min|mins|minute|minutes|s|sec|secs|seconds)?\b|(\d+)\s*(s|sec|secs|m|min|mins)\s*rest\b)""",
        RegexOption.IGNORE_CASE
    )

    private data class MutableRoutineDraft(
        var name: String,
        var description: String? = null,
        val exercises: MutableList<ParsedRoutineExercise> = mutableListOf(),
        val explicitHeader: Boolean = true
    )

    fun parseRoutinesText(raw: String): List<ParsedRoutine> {
        if (raw.isBlank()) return emptyList()

        val rawLines = raw.lines().map { it.trim() }

        val drafts = mutableListOf<MutableRoutineDraft>()
        var current: MutableRoutineDraft? = null
        var pendingExercise: StringBuilder? = null

        fun flushPendingExercise() {
            val pending = pendingExercise ?: return
            pendingExercise = null
            val content = pending.toString().trim()
            if (content.isEmpty()) return
            val parsedEx = parseExerciseContent(content)
            if (parsedEx != null) {
                if (current == null) {
                    current = MutableRoutineDraft(name = "Imported Routine", explicitHeader = false)
                    drafts.add(current!!)
                }
                current!!.exercises.add(parsedEx)
            }
        }

        for (line in rawLines) {
            if (line.isEmpty() || CODE_FENCE_RE.matches(line)) {
                flushPendingExercise()
                continue
            }

            val headerMatch = matchRoutineHeader(line)
            if (headerMatch != null) {
                flushPendingExercise()
                current = MutableRoutineDraft(
                    name = headerMatch.first,
                    explicitHeader = headerMatch.second
                )
                drafts.add(current!!)
                continue
            }

            val notesMatch = NOTES_LINE_RE.matchEntire(line)
            if (notesMatch != null && current != null && current!!.exercises.isEmpty() && pendingExercise == null) {
                val noteVal = stripMarkdown(notesMatch.groupValues[1]).trim()
                if (noteVal.isNotEmpty()) {
                    current!!.description = if (current!!.description == null) {
                        noteVal
                    } else {
                        "${current!!.description}; $noteVal"
                    }
                }
                continue
            }

            val bulletMatch = BULLET_PREFIX_RE.matchEntire(line)
            if (bulletMatch != null) {
                flushPendingExercise()
                pendingExercise = StringBuilder(bulletMatch.groupValues[1].trim())
                continue
            }

            if (line.startsWith("//")) {
                if (pendingExercise != null) {
                    pendingExercise!!.append(' ').append(line)
                }
                continue
            }

            // Also support pipe-delimited exercise line even without leading bullet
            if (line.contains("|")) {
                if (parseExerciseContent(line) != null) {
                    flushPendingExercise()
                    pendingExercise = StringBuilder(line)
                } else if (pendingExercise != null && !CONTINUATION_STOP_RE.containsMatchIn(line)) {
                    pendingExercise!!.append(' ').append(line)
                }
                continue
            }

            if (pendingExercise != null && !CONTINUATION_STOP_RE.containsMatchIn(line)) {
                pendingExercise!!.append(' ').append(line)
            } else {
                flushPendingExercise()
            }
        }

        flushPendingExercise()

        return drafts
            .filter { it.exercises.isNotEmpty() }
            .map {
                ParsedRoutine(
                    name = it.name.ifBlank { "Imported Routine" },
                    description = it.description,
                    exercises = it.exercises
                )
            }
    }

    private fun matchRoutineHeader(line: String): Pair<String, Boolean>? {
        TRIPLE_EQ_HEADER_RE.matchEntire(line)?.let { m ->
            val inner = stripMarkdown(m.groupValues[1])
            // Ignore export section headers if someone pastes part of an export back
            val upper = inner.uppercase(Locale.US)
            if (upper.startsWith("BIOMETRICS") || upper.startsWith("COMPLETED GYM") || upper.startsWith("WATCH / CARDIO") || upper.startsWith("MY NOTE") || upper == "CURRENT ROUTINES" || upper == "WORKOUT HR TELEMETRY" || upper == "EXERCISES & SETS" || upper == "WORKOUT" || upper == "WORKOUT COMPARISON" || upper == "EXERCISE COMPARISON" || upper == "CURRENT WORKOUT HR TELEMETRY" || upper == "EARLIER WORKOUT HR TELEMETRY") {
                return null
            }
            val cleaned = inner.replace(HEADER_PREFIX_RE, "").trim()
            if (cleaned.isNotEmpty()) return cleaned to true
        }
        BOLD_HEADER_RE.matchEntire(line)?.let { m ->
            val cleaned = stripMarkdown(m.groupValues[1]).trim()
            if (cleaned.isNotEmpty()) return cleaned to true
        }
        MD_HEADER_RE.matchEntire(line)?.let { m ->
            val inner = stripMarkdown(m.groupValues[1])
            val cleaned = inner.replace(HEADER_PREFIX_RE, "").trim()
            if (cleaned.isNotEmpty()) return cleaned to false
        }
        return null
    }

    private val ROTATION_SPLIT_RE = Regex("""\s*(?<!:)//\s*""")
    private val MD_TIMESTAMP_LINK_RE = Regex("""\[\[?\d{1,2}:\d{2}(?::\d{2})?\]\([^)]+\)\]?""")
    private val BARE_TIMESTAMP_RE = Regex("""\[\d{1,2}:\d{2}(?::\d{2})?\]""")
    private val ZERO_WIDTH_RE = Regex("""[\u200B-\u200D\uFEFF]""")
    private val MD_LINK_RE = Regex("""\[([^\]]+)\]\(https?://[^)]+\)""")
    private val BARE_URL_RE = Regex("""https?://\S+""")
    private val MULTI_SPACE_RE = Regex("""\s{2,}""")
    private val STRETCH_OR_HOLD_RE = Regex("""\b(stretch|hold|dead\s+hang|isometric|static)\b""", RegexOption.IGNORE_CASE)
    private val ISOMETRIC_RE = Regex(
        """\b(isometric|(?:no|zero)\s+(?:\w+\s+)?movement|retraction\s+holds?|wall\s+sit)\b""",
        RegexOption.IGNORE_CASE
    )
    private val CIRCULAR_RE = Regex("""\b(circles?|pendulum\s+swings?)\b""", RegexOption.IGNORE_CASE)
    private val DYNAMIC_MOBILITY_RE = Regex("""\b(cat[- ]?cow|lift\s+and\s+lower)\b""", RegexOption.IGNORE_CASE)
    private val UNILATERAL_RE = Regex("""\b(each\s+(side|arm|leg|shoulder)|single[- ]?(arm|leg)|one[- ]?(arm|leg)|unilateral)\b""", RegexOption.IGNORE_CASE)
    private val WEIGHT_EQUIPMENT_RE = Regex("""\b(dumbbells?|db|barbells?|bb|kettlebells?|kb|plates?|cables?|pulldowns?|machines?|weighted|landmine|ez[- ]?bar|trap\s+bar|\d+(?:[.,]\d+)?\s*kg)\b""", RegexOption.IGNORE_CASE)
    private val NON_WEIGHT_PROP_RE = Regex("""\b(bands?|banded|foam\s+rollers?|rollers?|towels?|ropes?|balls?|dowels?|sticks?|trx|rings?|pull[- ]?ups?|chin[- ]?ups?|dead\s+hangs?|handles?|elliptical|rower|erg|bike|bar)\b""", RegexOption.IGNORE_CASE)
    private val HORIZONTAL_EXERCISE_RE = Regex(
        """\b(plank|cat[- ]?cow|push[- ]?ups?|bench\s+press|glute\s+bridge|hip\s+thrust|back\s+extension|hyperextension|prone|supine|lie\s+(?:flat|on|face)|lying|sleeper\s+stretch|foam\s+roller\s+extension|seated\s+cable\s+row|rowing|bird[- ]?dog|dead\s+bug|hollow\s+hold|mountain\s+climber|elliptical)\b""",
        RegexOption.IGNORE_CASE
    )
    private val STANDING_EXERCISE_RE = Regex(
        """\b(stand(?:ing|s)?|upright|wall\s+angels?|wall\s+slides?|wall\s+sit|doorway|pull[- ]?ups?|chin[- ]?ups?|dead\s+hangs?|squats?|lunges?|split\s+squats?|overhead\s+press|ohp|shoulder\s+press|lateral\s+raises?|bicep\s+curls?|tricep\s+pushdowns?|face\s+pulls?|calf\s+raises?|pendulum\s+swings?|scapular\s+circles?|band\s+pull[- ]?aparts?|banded\s+external\s+rotations?|isometric\s+(?:external|internal)\s+rotation|isometric\s+abduction|cross[- ]?body\s+(?:posterior\s+)?shoulder\s+stretch|farmer'?s?\s+carry)\b""",
        RegexOption.IGNORE_CASE
    )
    private val SIDE_TO_WALL_RE = Regex(
        """\b(?:(?:sideways|perpendicular)\s+(?:right\s+)?(?:next\s+)?to\s+(?:a\s+)?(?:flat\s+)?(?:gym\s+)?wall|shoulder\s+(?:right\s+)?(?:against|next\s+to)\s+(?:the\s+|a\s+)?(?:flat\s+)?(?:gym\s+)?wall)\b""",
        RegexOption.IGNORE_CASE
    )

    private fun parseExerciseContent(rawContent: String): ParsedRoutineExercise? {
        val cleaned = rawContent.trim()
        if (cleaned.isEmpty()) return null
        if (!ROTATION_SPLIT_RE.containsMatchIn(cleaned)) {
            return parseSingleExerciseContent(cleaned)
        }

        val branches = cleaned.split(ROTATION_SPLIT_RE).map { it.trim() }.filter { it.isNotEmpty() }
        if (branches.size < 2) {
            return parseSingleExerciseContent(cleaned)
        }

        val earlierPlain = branches.dropLast(1).all { b ->
            !b.contains("|") && parseScheme(stripMarkdown(b)) == null
        }
        if (earlierPlain) {
            val lastParsed = parseSingleExerciseContent(branches.last())
            if (lastParsed != null) {
                val primaryName = stripMarkdown(branches.first()).trim()
                if (primaryName.isNotEmpty()) {
                    val altOptions = branches.drop(1).dropLast(1).mapNotNull { b ->
                        val altName = stripMarkdown(b).trim()
                        if (altName.isNotEmpty()) lastParsed.copy(name = altName).toOption() else null
                    } + lastParsed.toOption()
                    return lastParsed.copy(name = primaryName, alternatives = altOptions)
                }
            }
        }

        val parsedBranches = branches.map { b -> b to parseSingleExerciseContent(b) }
        val template = parsedBranches.firstNotNullOfOrNull { it.second } ?: return null
        val resolved = parsedBranches.mapNotNull { (rawBranch, parsed) ->
            if (parsed != null) {
                parsed
            } else {
                val cleanName = stripMarkdown(rawBranch).trim()
                if (cleanName.isNotEmpty()) template.copy(name = cleanName) else null
            }
        }
        if (resolved.isEmpty()) return null
        val primary = resolved.first()
        val alts = resolved.drop(1).map { it.toOption() }
        return primary.copy(alternatives = alts)
    }

    private fun parseSingleExerciseContent(cleaned: String): ParsedRoutineExercise? {
        return if (cleaned.contains("|")) {
            parsePipeExercise(cleaned)
        } else {
            parseFreeformExercise(cleaned)
        }
    }

    private fun parsePipeExercise(line: String): ParsedRoutineExercise? {
        val parts = line.split("|").map { stripMarkdown(it).trim() }
        val name = parts.firstOrNull()?.takeIf { it.isNotEmpty() } ?: return null

        var sets = 3
        var repsMin: Int? = null
        var repsMax: Int? = null
        var durationSec: Int? = null
        var restSec = 0
        var isBodyweight = false
        var isWeightedExplicit = false
        var targetWeightKg: Double? = null
        val extraNotes = mutableListOf<String>()

        for (i in 1 until parts.size) {
            val seg = parts[i]
            if (seg.isEmpty()) continue

            if (BW_SEGMENT_RE.matches(seg)) {
                isBodyweight = true
                continue
            }
            val weightSegMatch = WEIGHT_SEGMENT_RE.matchEntire(seg)
            if (weightSegMatch != null) {
                val kg = parseKgValue(weightSegMatch.groupValues[1])
                if (kg != null) {
                    targetWeightKg = kg
                    continue
                }
            }
            if (WEIGHTED_SEGMENT_RE.matches(seg)) {
                isWeightedExplicit = true
                continue
            }

            val restParsed = parseRestSeconds(seg)
            if (restParsed != null && isMostlyRestSegment(seg)) {
                restSec = restParsed
                continue
            }

            val scheme = parseScheme(seg)
            if (scheme != null) {
                sets = scheme.sets
                repsMin = scheme.repsMin
                repsMax = scheme.repsMax
                durationSec = scheme.durationSec
                scheme.extraNote?.let { extraNotes.add(it) }
                if (BW_INLINE_RE.containsMatchIn(seg)) {
                    isBodyweight = true
                }
                if (targetWeightKg == null) {
                    WEIGHT_INLINE_RE.find(seg)?.let { wm ->
                        targetWeightKg = parseKgValue(wm.groupValues[1])
                    }
                }
                // Segment might also contain rest, e.g. "4x8, rest 120s"
                if (restParsed != null) restSec = restParsed
                continue
            }

            if (restParsed != null) {
                restSec = restParsed
            } else {
                extraNotes.add(seg)
            }
        }

        if (repsMin == null && repsMax == null && durationSec == null && extraNotes.none { it.contains("AMRAP", ignoreCase = true) }) {
            repsMin = 8
            repsMax = 12
        }

        val trackingMode = when {
            durationSec != null && durationSec > 0 -> {
                if (isWeightedExplicit || targetWeightKg != null) {
                    ExerciseTrackingMode.WEIGHT_TIME
                } else {
                    ExerciseTrackingMode.TIME_ONLY
                }
            }
            isBodyweight -> ExerciseTrackingMode.BODYWEIGHT_REPS
            else -> ExerciseTrackingMode.WEIGHT_REPS
        }

        return ParsedRoutineExercise(
            name = name,
            targetSets = sets.coerceIn(1, 20),
            targetRepsMin = repsMin,
            targetRepsMax = repsMax,
            targetDurationSec = durationSec,
            restSeconds = restSec.coerceIn(0, 600),
            notes = extraNotes.joinToString("; ").takeIf { it.isNotEmpty() },
            trackingMode = trackingMode,
            targetWeightKg = if (trackingMode.usesWeight) targetWeightKg else null
        )
    }

    private fun parseFreeformExercise(line: String): ParsedRoutineExercise? {
        val stripped = stripMarkdown(line)
        val scheme = parseScheme(stripped)
        val restSec = parseRestSeconds(stripped) ?: 0

        // Must either contain a recognizable set/rep scheme or look like an exercise line with ":" / "-"
        if (scheme == null) {
            return null
        }

        // Extract name before scheme match (strip trailing separators like :, -, ()
        val beforeScheme = stripped.substring(0, scheme.matchStart)
            .replace(Regex("""[:\-–—(\[]+\s*$"""), "")
            .trim()
        val name = beforeScheme.ifEmpty {
            stripped.substringBefore(":").substringBefore(" - ").trim()
        }
        if (name.isEmpty()) return null

        val afterScheme = stripped.substring(scheme.matchStart)
        val inlineWeightMatch = WEIGHT_INLINE_RE.find(afterScheme)
        val targetWeightKg = inlineWeightMatch?.let { parseKgValue(it.groupValues[1]) }

        // Anything left after scheme, weight, & rest could be a short note
        var cleanRemainder = stripped.substring(scheme.matchEnd)
            .replace(REST_MM_SS_RE, "")
            .replace(REST_VAL_RE, "")
        if (targetWeightKg != null) {
            cleanRemainder = cleanRemainder.replace(WEIGHT_INLINE_RE, "")
        }
        cleanRemainder = cleanRemainder
            .replace(Regex("""^[\s,;:|\-–—()\[\]]+"""), "")
            .replace(Regex("""[\s,;:|\-–—()\[\]]+$"""), "")
            .trim()

        val isBodyweight = BW_INLINE_RE.containsMatchIn(cleanRemainder) || BW_INLINE_RE.containsMatchIn(afterScheme)
        if (isBodyweight) {
            cleanRemainder = cleanRemainder.replace(BW_INLINE_RE, "")
                .replace(Regex("""^[\s,;:|\-–—()\[\]]+"""), "")
                .replace(Regex("""[\s,;:|\-–—()\[\]]+$"""), "")
                .trim()
        }

        val noteParts = mutableListOf<String>()
        scheme.extraNote?.let { noteParts.add(it) }
        if (cleanRemainder.isNotEmpty()) noteParts.add(cleanRemainder)

        val trackingMode = when {
            scheme.durationSec != null && scheme.durationSec > 0 -> {
                if (targetWeightKg != null) ExerciseTrackingMode.WEIGHT_TIME else ExerciseTrackingMode.TIME_ONLY
            }
            isBodyweight -> ExerciseTrackingMode.BODYWEIGHT_REPS
            else -> ExerciseTrackingMode.WEIGHT_REPS
        }

        return ParsedRoutineExercise(
            name = name,
            targetSets = scheme.sets.coerceIn(1, 20),
            targetRepsMin = scheme.repsMin,
            targetRepsMax = scheme.repsMax,
            targetDurationSec = scheme.durationSec,
            restSeconds = restSec.coerceIn(0, 600),
            notes = noteParts.joinToString("; ").takeIf { it.isNotEmpty() },
            trackingMode = trackingMode,
            targetWeightKg = if (trackingMode.usesWeight) targetWeightKg else null
        )
    }

    private data class SchemeMatch(
        val sets: Int,
        val repsMin: Int?,
        val repsMax: Int?,
        val durationSec: Int?,
        val extraNote: String?,
        val matchStart: Int,
        val matchEnd: Int
    )

    private fun parseScheme(text: String): SchemeMatch? {
        SETS_X_TIME_RANGE_RE.find(text)?.let { m ->
            val sets = m.groupValues[1].toIntOrNull() ?: 3
            val low = m.groupValues[2].toIntOrNull() ?: 0
            val isMinutes = m.groupValues[4].isNotEmpty()
            val totalSec = if (isMinutes) low * 60 else low
            if (totalSec > 0) {
                return SchemeMatch(
                    sets = sets,
                    repsMin = null,
                    repsMax = null,
                    durationSec = totalSec.coerceIn(5, 3600),
                    extraNote = null,
                    matchStart = m.range.first,
                    matchEnd = m.range.last + 1
                )
            }
        }

        SETS_X_TIME_RE.find(text)?.let { m ->
            val sets = m.groupValues[1].toIntOrNull() ?: 3
            val mins = m.groupValues[2].toIntOrNull() ?: m.groupValues[4].toIntOrNull()
            val secs = m.groupValues[3].toIntOrNull() ?: m.groupValues[5].toIntOrNull()
            val totalSec = ((mins ?: 0) * 60) + (secs ?: 0)
            if (totalSec > 0) {
                return SchemeMatch(
                    sets = sets,
                    repsMin = null,
                    repsMax = null,
                    durationSec = totalSec.coerceIn(5, 3600),
                    extraNote = null,
                    matchStart = m.range.first,
                    matchEnd = m.range.last + 1
                )
            }
        }

        SETS_X_AMRAP_RE.find(text)?.let { m ->
            val sets = m.groupValues[1].toIntOrNull() ?: 3
            return SchemeMatch(
                sets = sets,
                repsMin = null,
                repsMax = null,
                durationSec = null,
                extraNote = "AMRAP",
                matchStart = m.range.first,
                matchEnd = m.range.last + 1
            )
        }

        SETS_X_REPS_RE.find(text)?.let { m ->
            val sets = m.groupValues[1].toIntOrNull() ?: 3
            val rMin = m.groupValues[2].toIntOrNull()?.coerceIn(1, 200)
            val rMax = m.groupValues[3].toIntOrNull()?.coerceIn(1, 200) ?: rMin
            val orderedMin = if (rMin != null && rMax != null) minOf(rMin, rMax) else rMin
            val orderedMax = if (rMin != null && rMax != null) maxOf(rMin, rMax) else rMax
            return SchemeMatch(
                sets = sets,
                repsMin = orderedMin,
                targetRepsMaxFix(orderedMax),
                durationSec = null,
                extraNote = null,
                matchStart = m.range.first,
                matchEnd = m.range.last + 1
            )
        }

        SETS_OF_TIME_RE.find(text)?.let { m ->
            val sets = m.groupValues[1].toIntOrNull() ?: 3
            val value = m.groupValues[2].toIntOrNull() ?: return@let
            val isMin = m.groupValues[3].isNotEmpty()
            val totalSec = if (isMin) value * 60 else value
            return SchemeMatch(
                sets = sets,
                repsMin = null,
                repsMax = null,
                durationSec = totalSec.coerceIn(5, 3600),
                extraNote = null,
                matchStart = m.range.first,
                matchEnd = m.range.last + 1
            )
        }

        SETS_OF_REPS_RE.find(text)?.let { m ->
            val sets = m.groupValues[1].toIntOrNull() ?: 3
            val rMin = m.groupValues[2].toIntOrNull()?.coerceIn(1, 200)
            val rMax = m.groupValues[3].toIntOrNull()?.coerceIn(1, 200) ?: rMin
            return SchemeMatch(
                sets = sets,
                repsMin = if (rMin != null && rMax != null) minOf(rMin, rMax) else rMin,
                repsMax = if (rMin != null && rMax != null) maxOf(rMin, rMax) else rMax,
                durationSec = null,
                extraNote = null,
                matchStart = m.range.first,
                matchEnd = m.range.last + 1
            )
        }

        return null
    }

    private fun targetRepsMaxFix(value: Int?): Int? = value

    private fun parseRestSeconds(text: String): Int? {
        REST_MM_SS_RE.find(text)?.let { m ->
            val mins = m.groupValues[1].toIntOrNull() ?: 0
            val secs = m.groupValues[2].toIntOrNull() ?: 0
            return (mins * 60 + secs).coerceIn(0, 600)
        }
        REST_VAL_RE.find(text)?.let { m ->
            val num = (m.groupValues[1].ifEmpty { m.groupValues[3] }).toIntOrNull() ?: return null
            val unit = (m.groupValues[2].ifEmpty { m.groupValues[4] }).lowercase(Locale.US)
            val seconds = if (unit.startsWith("m")) num * 60 else num
            return seconds.coerceIn(0, 600)
        }
        return null
    }

    private fun isMostlyRestSegment(seg: String): Boolean {
        val stripped = seg
            .replace(REST_MM_SS_RE, "")
            .replace(REST_VAL_RE, "")
            .replace(Regex("""[\s,;:.()]+"""), "")
        return stripped.isEmpty()
    }

    private fun stripMarkdown(text: String): String {
        return text
            .replace(ZERO_WIDTH_RE, "")
            .replace(MD_TIMESTAMP_LINK_RE, "")
            .replace(BARE_TIMESTAMP_RE, "")
            .replace(MD_LINK_RE, "$1")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(MULTI_SPACE_RE, " ")
            .trim()
    }
}
