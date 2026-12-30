package app.tolv.android.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.tolv.android.BiometricsSnapshot
import app.tolv.android.ExerciseTrackingMode
import app.tolv.android.GeminiTextSync
import app.tolv.android.GifPresenterSex
import app.tolv.android.GymCustomExercise
import app.tolv.android.GymHrSync
import app.tolv.android.GymRoutine
import app.tolv.android.GymRoutineExercise
import app.tolv.android.GymWorkout
import app.tolv.android.ImportRoutineRequest
import app.tolv.android.ParsedRoutineExercise
import app.tolv.android.RoutineExerciseOption
import app.tolv.android.UnifiedSessionItem
import app.tolv.android.WorkoutAnalysis
import app.tolv.android.WorkoutSessionItem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private sealed class WorkoutDetailTarget {
    data class Guided(val workoutId: Long, val linkedWatchSession: WorkoutSessionItem?) : WorkoutDetailTarget()
    data class WatchOnly(val session: WorkoutSessionItem) : WorkoutDetailTarget()
}

private sealed class RoutineExerciseEditTarget {
    data class Existing(val exerciseIndex: Int, val optionIndex: Int) : RoutineExerciseEditTarget()
    data object New : RoutineExerciseEditTarget()
}

private fun GymRoutineExercise.toParsedExercise(): ParsedRoutineExercise = ParsedRoutineExercise(
    name = name,
    targetSets = targetSets,
    targetRepsMin = targetRepsMin,
    targetRepsMax = targetRepsMax,
    targetDurationSec = targetDurationSec,
    restSeconds = restSeconds,
    notes = notes,
    trackingMode = trackingMode,
    targetWeightKg = targetWeightKg,
    alternatives = alternatives
)

private fun GymRoutine.toParsedExercises(): List<ParsedRoutineExercise> = exercises.map { it.toParsedExercise() }

@Composable
fun GymScreen(
    routines: List<GymRoutine>,
    activeWorkout: GymWorkout?,
    completedWorkouts: List<GymWorkout>,
    customExercises: List<GymCustomExercise>,
    biometrics: BiometricsSnapshot?,
    syncingHrWorkoutId: Long?,
    watchWorkouts: List<WorkoutSessionItem>,
    workoutAnalysis: WorkoutAnalysis?,
    comparisonAnalysis: WorkoutAnalysis?,
    isAnalyzingWorkout: Boolean,
    onSelectWatchWorkout: (WorkoutSessionItem) -> Unit,
    onSelectComparison: (WorkoutSessionItem) -> Unit,
    onAnalyzeCustom: (title: String, exerciseType: Int, startTime: Instant, endTime: Instant) -> Unit,
    onClearAnalysis: () -> Unit,
    onStartWorkout: (routineId: Long?, customName: String?, rotationOverrides: Map<Long, Int>) -> Unit,
    onSaveRoutine: (existingId: Long?, name: String, description: String?, exercises: List<ParsedRoutineExercise>) -> Unit,
    onDeleteRoutine: (routineId: Long) -> Unit,
    onImportRoutines: (List<ImportRoutineRequest>) -> Unit,
    onUpsertCustomExercise: (existingId: Long?, name: String, mediaPath: String?, mediaMime: String?, notes: String?) -> Unit,
    onSyncWorkoutHr: (GymWorkout, (String) -> Unit) -> Unit,
    onUpdateSet: (setId: Long, weightKg: Double?, reps: Int?, durationSec: Int?, completed: Boolean) -> Unit,
    onUpdateAllSetsWeight: (workoutExerciseId: Long, weightKg: Double?) -> Unit,
    onCompleteAllSets: (workoutExerciseId: Long) -> Unit,
    onSwapWorkoutExercise: (workoutExerciseId: Long, nextOption: RoutineExerciseOption) -> Unit = { _, _ -> },
    onAddSet: (workoutExerciseId: Long) -> Unit,
    onDeleteSet: (setId: Long) -> Unit,
    onAddExerciseToWorkout: (name: String, targetSets: Int, targetRepsMin: Int?, targetRepsMax: Int?, targetDurationSec: Int?, restSeconds: Int, trackingMode: ExerciseTrackingMode) -> Unit,
    onRemoveExerciseFromWorkout: (workoutExerciseId: Long) -> Unit,
    onUpdateWorkoutExerciseNote: (workoutExerciseId: Long, note: String?) -> Unit,
    onFinishWorkout: (notes: String?, updateRoutineWeights: Boolean) -> GymWorkout?,
    onDiscardWorkout: () -> Unit,
    onDeleteWorkout: (workoutId: Long) -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val context = LocalContext.current
    val zoneId = remember { ZoneId.systemDefault() }
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }
    val dateTimeFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d · HH:mm", Locale.US) }

    var viewingActiveWorkout by remember { mutableStateOf(false) }
    var selectedDetailTarget by remember { mutableStateOf<WorkoutDetailTarget?>(null) }
    var selectedRoutineId by remember { mutableStateOf<Long?>(null) }
    var showAllHistory by remember { mutableStateOf(false) }

    var editingRoutineInfo by remember { mutableStateOf<GymRoutine?>(null) }
    var routineExerciseEditTarget by remember { mutableStateOf<RoutineExerciseEditTarget?>(null) }

    var showGeminiImport by remember { mutableStateOf(false) }

    var mediaPreviewRequest by remember { mutableStateOf<Triple<String, String, String?>?>(null) }
    var mediaEditRequest by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var historyDialogExerciseName by remember { mutableStateOf<String?>(null) }
    var deleteRoutineTarget by remember { mutableStateOf<GymRoutine?>(null) }
    var pendingStartTarget by remember { mutableStateOf<GymRoutine?>(null) }
    var rotationOverrides by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }

    fun launchRoutineStart(routine: GymRoutine) {
        val exIds = routine.exercises.map { it.id }.toSet()
        val matchingOverrides = rotationOverrides.filterKeys { it in exIds }
        rotationOverrides = rotationOverrides - exIds
        onStartWorkout(routine.id, null, matchingOverrides)
        viewingActiveWorkout = true
    }

    val exerciseMediaByNormName = remember(customExercises) {
        customExercises.associateBy { it.normalizedName }
    }
    val defaultPresenterSex = biometrics?.let {
        if (it.isMale) GifPresenterSex.MALE else GifPresenterSex.FEMALE
    }

    val unifiedSessions = remember(completedWorkouts, watchWorkouts) {
        GymHrSync.mergeWorkoutSessions(completedWorkouts, watchWorkouts)
    }

    LaunchedEffect(activeWorkout?.id) {
        if (activeWorkout == null) {
            viewingActiveWorkout = false
        }
    }

    if (viewingActiveWorkout && activeWorkout != null) {
        val sourceRoutine = routines.firstOrNull { it.id == activeWorkout.routineId }
        GymLiveWorkoutScreen(
            workout = activeWorkout,
            sourceRoutine = sourceRoutine,
            completedWorkouts = completedWorkouts,
            exerciseMediaByNormName = exerciseMediaByNormName,
            defaultPresenterSex = defaultPresenterSex,
            onBackToTabs = { viewingActiveWorkout = false },
            onUpdateSet = onUpdateSet,
            onUpdateAllSetsWeight = onUpdateAllSetsWeight,
            onCompleteAllSets = onCompleteAllSets,
            onSwapExercise = onSwapWorkoutExercise,
            onAddSet = onAddSet,
            onDeleteSet = onDeleteSet,
            onAddExercise = onAddExerciseToWorkout,
            onRemoveExercise = onRemoveExerciseFromWorkout,
            onUpdateExerciseNote = onUpdateWorkoutExerciseNote,
            onSaveExerciseMedia = onUpsertCustomExercise,
            onFinishWorkout = { notes, updateRoutineWeights ->
                val saved = onFinishWorkout(notes, updateRoutineWeights)
                viewingActiveWorkout = false
                if (saved != null) {
                    Toast.makeText(context, "Workout saved", Toast.LENGTH_SHORT).show()
                    selectedDetailTarget = WorkoutDetailTarget.Guided(saved.id, null)
                    onAnalyzeCustom(
                        saved.name,
                        58,
                        Instant.ofEpochMilli(saved.startedAt),
                        Instant.ofEpochMilli(saved.finishedAt ?: System.currentTimeMillis())
                    )
                }
            },
            onDiscardWorkout = {
                onDiscardWorkout()
                viewingActiveWorkout = false
            }
        )
        return
    }

    fun moveRoutineExercise(routine: GymRoutine, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in routine.exercises.indices || toIndex !in routine.exercises.indices || fromIndex == toIndex) {
            return
        }
        val list = routine.toParsedExercises().toMutableList()
        val moved = list.removeAt(fromIndex)
        list.add(toIndex, moved)
        rotationOverrides = rotationOverrides - routine.exercises.map { it.id }.toSet()
        onSaveRoutine(routine.id, routine.name, routine.description, list)
    }

    fun reorderRoutineExercises(routine: GymRoutine, orderedIds: List<Long>) {
        val byId = routine.exercises.associateBy { it.id }
        val reordered = orderedIds.mapNotNull { byId[it] }.toMutableList()
        val seen = reordered.mapTo(HashSet()) { it.id }
        for (ex in routine.exercises) {
            if (ex.id !in seen) reordered.add(ex)
        }
        if (reordered.map { it.id } == routine.exercises.map { it.id }) return
        rotationOverrides = rotationOverrides - routine.exercises.map { it.id }.toSet()
        onSaveRoutine(routine.id, routine.name, routine.description, reordered.map { it.toParsedExercise() })
    }

    fun saveEditedRoutineExercise(
        routine: GymRoutine,
        target: RoutineExerciseEditTarget,
        updatedOption: RoutineExerciseOption,
        mediaChanged: Boolean,
        existingMediaId: Long?,
        mediaPath: String?,
        mediaMime: String?
    ) {
        val list = routine.toParsedExercises().toMutableList()
        when (target) {
            is RoutineExerciseEditTarget.New -> {
                list.add(
                    ParsedRoutineExercise(
                        name = updatedOption.name,
                        targetSets = updatedOption.targetSets,
                        targetRepsMin = updatedOption.targetRepsMin,
                        targetRepsMax = updatedOption.targetRepsMax,
                        targetDurationSec = updatedOption.targetDurationSec,
                        restSeconds = updatedOption.restSeconds,
                        notes = updatedOption.notes,
                        trackingMode = updatedOption.trackingMode,
                        targetWeightKg = updatedOption.targetWeightKg
                    )
                )
            }
            is RoutineExerciseEditTarget.Existing -> {
                if (target.exerciseIndex !in list.indices) return
                val cur = list[target.exerciseIndex]
                list[target.exerciseIndex] = if (target.optionIndex == 0) {
                    cur.copy(
                        name = updatedOption.name,
                        targetSets = updatedOption.targetSets,
                        targetRepsMin = updatedOption.targetRepsMin,
                        targetRepsMax = updatedOption.targetRepsMax,
                        targetDurationSec = updatedOption.targetDurationSec,
                        restSeconds = updatedOption.restSeconds,
                        notes = updatedOption.notes,
                        trackingMode = updatedOption.trackingMode,
                        targetWeightKg = updatedOption.targetWeightKg
                    )
                } else {
                    val altIdx = target.optionIndex - 1
                    if (altIdx !in cur.alternatives.indices) return
                    val updatedAlts = cur.alternatives.mapIndexed { i, alt ->
                        if (i == altIdx) updatedOption else alt
                    }
                    cur.copy(alternatives = updatedAlts)
                }
            }
        }
        onSaveRoutine(routine.id, routine.name, routine.description, list)
        if (mediaChanged) {
            val existingForName = exerciseMediaByNormName[updatedOption.name.trim().lowercase()]
            onUpsertCustomExercise(
                existingMediaId ?: existingForName?.id,
                updatedOption.name,
                mediaPath,
                mediaMime,
                existingForName?.notes
            )
        }
    }

    fun deleteRoutineExercise(routine: GymRoutine, target: RoutineExerciseEditTarget.Existing) {
        val list = routine.toParsedExercises().toMutableList()
        if (target.exerciseIndex !in list.indices) return
        val cur = list[target.exerciseIndex]
        if (cur.alternatives.isNotEmpty()) {
            if (target.optionIndex == 0) {
                val promoted = cur.alternatives.first()
                list[target.exerciseIndex] = ParsedRoutineExercise(
                    name = promoted.name,
                    targetSets = promoted.targetSets,
                    targetRepsMin = promoted.targetRepsMin,
                    targetRepsMax = promoted.targetRepsMax,
                    targetDurationSec = promoted.targetDurationSec,
                    restSeconds = promoted.restSeconds,
                    notes = promoted.notes,
                    trackingMode = promoted.trackingMode,
                    targetWeightKg = promoted.targetWeightKg,
                    alternatives = cur.alternatives.drop(1)
                )
            } else {
                val altIdx = target.optionIndex - 1
                list[target.exerciseIndex] = cur.copy(
                    alternatives = cur.alternatives.filterIndexed { i, _ -> i != altIdx }
                )
            }
        } else if (list.size > 1) {
            list.removeAt(target.exerciseIndex)
        } else {
            return
        }
        rotationOverrides = rotationOverrides - routine.exercises.map { it.id }.toSet()
        onSaveRoutine(routine.id, routine.name, routine.description, list)
    }

    val selectedRoutine = selectedRoutineId?.let { rId -> routines.firstOrNull { it.id == rId } }
    if (selectedRoutineId != null && selectedRoutine == null) {
        selectedRoutineId = null
        editingRoutineInfo = null
        routineExerciseEditTarget = null
    }
    if (selectedRoutine != null) {
        RoutineDetailScreen(
            routine = selectedRoutine,
            rotationOverrides = rotationOverrides,
            exerciseMediaByNormName = exerciseMediaByNormName,
            onToggleRotation = { exId, nextIdx ->
                rotationOverrides = rotationOverrides + (exId to nextIdx)
            },
            onEditExercise = { exIndex, optIndex ->
                routineExerciseEditTarget = RoutineExerciseEditTarget.Existing(exIndex, optIndex)
            },
            onAddExercise = {
                routineExerciseEditTarget = RoutineExerciseEditTarget.New
            },
            onMoveExercise = { fromIdx, toIdx ->
                moveRoutineExercise(selectedRoutine, fromIdx, toIdx)
            },
            onReorderExercises = { orderedIds ->
                reorderRoutineExercises(selectedRoutine, orderedIds)
            },
            onEditRoutineInfo = { editingRoutineInfo = selectedRoutine },
            onStartWorkout = {
                if (activeWorkout != null) {
                    pendingStartTarget = selectedRoutine
                } else {
                    launchRoutineStart(selectedRoutine)
                }
            },
            onBack = {
                editingRoutineInfo = null
                routineExerciseEditTarget = null
                selectedRoutineId = null
            }
        )

        editingRoutineInfo?.let { infoRoutine ->
            EditRoutineInfoDialog(
                routine = infoRoutine,
                onDismiss = { editingRoutineInfo = null },
                onSave = { newName, newDesc, replacedExercises ->
                    onSaveRoutine(
                        infoRoutine.id,
                        newName,
                        newDesc,
                        replacedExercises ?: infoRoutine.toParsedExercises()
                    )
                    editingRoutineInfo = null
                }
            )
        }

        routineExerciseEditTarget?.let { editTarget ->
            val currentEx = (editTarget as? RoutineExerciseEditTarget.Existing)
                ?.let { selectedRoutine.exercises.getOrNull(it.exerciseIndex) }
            val initialOpt = when (editTarget) {
                is RoutineExerciseEditTarget.New -> null
                is RoutineExerciseEditTarget.Existing -> currentEx?.optionAt(editTarget.optionIndex)
            }
            val existingMedia = initialOpt?.let { exerciseMediaByNormName[it.name.trim().lowercase()] }
            val canDelete = when (editTarget) {
                is RoutineExerciseEditTarget.New -> false
                is RoutineExerciseEditTarget.Existing ->
                    selectedRoutine.exercises.size > 1 || (currentEx?.alternatives?.isNotEmpty() == true)
            }
            RoutineExerciseEditorDialog(
                initialOption = initialOpt,
                existingMedia = existingMedia,
                defaultPresenterSex = defaultPresenterSex,
                canDelete = canDelete,
                onOpenHistory = initialOpt?.let { opt -> { historyDialogExerciseName = opt.name } },
                onDelete = (editTarget as? RoutineExerciseEditTarget.Existing)?.let { existingTarget ->
                    {
                        deleteRoutineExercise(selectedRoutine, existingTarget)
                        routineExerciseEditTarget = null
                    }
                },
                onDismiss = { routineExerciseEditTarget = null },
                onSave = { updatedOpt, mediaChanged, existingMediaId, mediaPath, mediaMime ->
                    saveEditedRoutineExercise(
                        routine = selectedRoutine,
                        target = editTarget,
                        updatedOption = updatedOpt,
                        mediaChanged = mediaChanged,
                        existingMediaId = existingMediaId,
                        mediaPath = mediaPath,
                        mediaMime = mediaMime
                    )
                    routineExerciseEditTarget = null
                }
            )
        }

        historyDialogExerciseName?.let { exName ->
            ExerciseHistoryBottomSheet(
                exerciseName = exName,
                customExercise = exerciseMediaByNormName[exName.trim().lowercase()],
                completedWorkouts = completedWorkouts,
                onDismiss = { historyDialogExerciseName = null }
            )
        }

        pendingStartTarget?.let { target ->
            ReplaceWorkoutConfirmDialog(
                targetName = target.name,
                onDismiss = { pendingStartTarget = null },
                onConfirm = {
                    val t = target
                    pendingStartTarget = null
                    launchRoutineStart(t)
                }
            )
        }
        return
    }

    val detailTarget = selectedDetailTarget
    if (detailTarget != null) {
        WorkoutDetailScreen(
            target = detailTarget,
            completedWorkouts = completedWorkouts,
            watchWorkouts = watchWorkouts,
            exerciseMediaByNormName = exerciseMediaByNormName,
            syncingHrWorkoutId = syncingHrWorkoutId,
            workoutAnalysis = workoutAnalysis,
            comparisonAnalysis = comparisonAnalysis,
            isAnalyzingWorkout = isAnalyzingWorkout,
            onSelectComparison = onSelectComparison,
            onOpenExerciseMedia = { exName, cues ->
                val existing = exerciseMediaByNormName[exName.trim().lowercase()]
                val mp = existing?.mediaPath
                if (!mp.isNullOrBlank()) {
                    mediaPreviewRequest = Triple(exName, mp, cues?.takeIf { it.isNotBlank() } ?: existing.notes)
                } else {
                    mediaEditRequest = exName to cues
                }
            },
            onOpenExerciseHistory = { exName -> historyDialogExerciseName = exName },
            onSyncWorkoutHr = { w ->
                onSyncWorkoutHr(w) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onRefreshGuidedTelemetry = { w, linkedWatch ->
                if (linkedWatch != null) {
                    onSelectWatchWorkout(linkedWatch)
                } else {
                    onAnalyzeCustom(
                        w.name,
                        58,
                        Instant.ofEpochMilli(w.startedAt),
                        Instant.ofEpochMilli(w.finishedAt ?: System.currentTimeMillis())
                    )
                }
            },
            onCopyGuidedWorkout = { w, analysis ->
                val text = GeminiTextSync.buildSingleGuidedWorkoutExportText(
                    workout = w,
                    analysis = analysis,
                    biometrics = biometrics
                )
                copyTextToClipboard(
                    context,
                    "Workout Report",
                    text,
                    "Copied to clipboard"
                )
            },
            onCopyGuidedComparison = { curr, prev, currAnalysis ->
                val text = GeminiTextSync.buildGuidedComparisonExportText(
                    current = curr,
                    previous = prev,
                    currentAnalysis = currAnalysis,
                    biometrics = biometrics
                )
                copyTextToClipboard(
                    context,
                    "Workout Comparison",
                    text,
                    "Comparison copied"
                )
            },
            onCopyWatchHr = { analysis ->
                val text = GeminiTextSync.buildWorkoutHrCheckupText(
                    analysis = analysis,
                    guidedWorkout = null,
                    biometrics = biometrics
                )
                copyTextToClipboard(
                    context,
                    "Workout HR Report",
                    text,
                    "Copied to clipboard"
                )
            },
            onCopyWatchComparison = { curr, prev ->
                val text = GeminiTextSync.buildWatchComparisonExportText(
                    current = curr,
                    previous = prev,
                    biometrics = biometrics
                )
                copyTextToClipboard(
                    context,
                    "Workout Comparison",
                    text,
                    "Comparison copied"
                )
            },
            onDeleteWorkout = { workoutId ->
                onDeleteWorkout(workoutId)
                onClearAnalysis()
                selectedDetailTarget = null
            },
            onBack = {
                onClearAnalysis()
                selectedDetailTarget = null
            }
        )

        mediaPreviewRequest?.let { (exName, path, cues) ->
            ExerciseMediaPreviewDialog(
                exerciseName = exName,
                mediaPath = path,
                cues = cues,
                onEdit = {
                    mediaPreviewRequest = null
                    mediaEditRequest = exName to cues
                },
                onDismiss = { mediaPreviewRequest = null }
            )
        }

        mediaEditRequest?.let { (exName, routineCues) ->
            val norm = exName.trim().lowercase()
            val existing = exerciseMediaByNormName[norm]
            val inferredTrackingMode = routines
                .flatMap { it.exercises }
                .flatMap { it.allOptions() }
                .firstOrNull { it.name.trim().lowercase() == norm }
                ?.trackingMode
                ?: completedWorkouts
                    .flatMap { it.exercises }
                    .firstOrNull { it.name.trim().lowercase() == norm }
                    ?.trackingMode
            ExerciseMediaDialog(
                exerciseName = exName,
                existingExercise = existing,
                routineCues = routineCues,
                defaultPresenterSex = defaultPresenterSex,
                isTimed = inferredTrackingMode?.isTimed,
                usesWeight = inferredTrackingMode?.usesWeight,
                onDismiss = { mediaEditRequest = null },
                onSave = { existingId, name, mediaPath, mediaMime, notes ->
                    onUpsertCustomExercise(existingId, name, mediaPath, mediaMime, notes)
                    mediaEditRequest = null
                }
            )
        }

        historyDialogExerciseName?.let { exName ->
            ExerciseHistoryBottomSheet(
                exerciseName = exName,
                customExercise = exerciseMediaByNormName[exName.trim().lowercase()],
                completedWorkouts = completedWorkouts,
                onDismiss = { historyDialogExerciseName = null }
            )
        }
        return
    }

    Scaffold(
        containerColor = BgBase,
        topBar = {
            Surface(
                color = BgBase,
                modifier = Modifier.statusBarsPadding()
            ) {
                Text(
                    text = "Workouts",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.5).sp,
                    color = TextMain,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        },
        bottomBar = bottomBar
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Conditional Resume Banner when a workout is in progress
            if (activeWorkout != null) {
                val doneSets = activeWorkout.exercises.sumOf { ex -> ex.sets.count { it.completed } }
                val totSets = activeWorkout.exercises.sumOf { it.sets.size }
                Surface(
                    onClick = { viewingActiveWorkout = true },
                    shape = RoundedCornerShape(14.dp),
                    color = AccentGreenSubtle,
                    border = BorderStroke(1.dp, AccentGreen),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "WORKOUT IN PROGRESS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = AccentGreen,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = activeWorkout.name,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextMain
                            )
                            Text(
                                text = "$doneSets / $totSets sets completed",
                                fontSize = 12.sp,
                                color = TextSub
                            )
                        }
                        Button(
                            onClick = { viewingActiveWorkout = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentGreen,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Resume", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Routines Section Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Routines",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain
                )
                OutlinedButton(
                    onClick = { showGeminiImport = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AccentIndigo),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("Import", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentIndigo)
                }
            }

            if (routines.isEmpty()) {
                TolvCard {
                    Text(
                        text = "No routines yet",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Ask Gemini for a training plan and paste it in.",
                        fontSize = 13.sp,
                        color = TextSub,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { showGeminiImport = true },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Import Routine", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                routines.forEach { routine ->
                    val lastStr = routine.lastPerformedAt?.let {
                        "Last: ${Instant.ofEpochMilli(it).atZone(zoneId).format(dateFmt)}"
                    } ?: "Not performed yet"
                    val summaryLine = routine.exercises.joinToString(" · ") { ex ->
                        val activeIdx = rotationOverrides[ex.id] ?: ex.nextOptionIndex
                        ex.optionAt(activeIdx).name
                    }
                    TolvCard(
                        onClick = { selectedRoutineId = routine.id }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = routine.name,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextMain,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (routine.revision > 1) {
                                        StatusBadge(
                                            text = "v${routine.revision}",
                                            bgColor = AccentAmberSubtle,
                                            textColor = AccentAmber
                                        )
                                    }
                                }
                                Text(
                                    text = "${routine.exercises.size} exercises · $lastStr",
                                    fontSize = 11.sp,
                                    color = TextSub
                                )
                            }

                            IconButton(
                                onClick = { deleteRoutineTarget = routine },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete routine", tint = TextMuted, modifier = Modifier.size(17.dp))
                            }
                        }

                        if (summaryLine.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = summaryLine,
                                fontSize = 12.sp,
                                color = TextSub,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Button(
                            onClick = {
                                if (activeWorkout != null) {
                                    pendingStartTarget = routine
                                } else {
                                    launchRoutineStart(routine)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Start Workout", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Recent Workouts Section Header
            Text(
                text = "Recent Workouts",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TextMain,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )

            if (unifiedSessions.isEmpty()) {
                TolvCard {
                    Text("No workouts logged yet", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextMain)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Start a routine above or sync workouts from Health Connect.",
                        fontSize = 12.sp,
                        color = TextSub
                    )
                }
            } else {
                val visibleSessions = remember(unifiedSessions, showAllHistory) {
                    if (showAllHistory || unifiedSessions.size <= 12) unifiedSessions
                    else unifiedSessions.take(12)
                }

                visibleSessions.forEach { item ->
                    when (item) {
                        is UnifiedSessionItem.Guided -> {
                            val w = item.workout
                            val linkedWatch = item.linkedWatchSession
                            val completedSets = w.exercises.sumOf { ex -> ex.sets.count { it.completed } }
                            val volKg = w.exercises.sumOf { ex ->
                                ex.sets.filter { it.completed && it.weightKg != null && it.reps != null }
                                    .sumOf { (it.weightKg ?: 0.0) * (it.reps ?: 0) }
                            }.roundToInt()
                            val whenStr = Instant.ofEpochMilli(w.finishedAt ?: w.startedAt)
                                .atZone(zoneId)
                                .format(dateTimeFmt)

                            TolvCard(
                                onClick = {
                                    selectedDetailTarget = WorkoutDetailTarget.Guided(w.id, linkedWatch)
                                    if (linkedWatch != null) {
                                        onSelectWatchWorkout(linkedWatch)
                                    } else {
                                        onAnalyzeCustom(
                                            w.name,
                                            58,
                                            Instant.ofEpochMilli(w.startedAt),
                                            Instant.ofEpochMilli(w.finishedAt ?: System.currentTimeMillis())
                                        )
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            StatusBadge(
                                                text = "GUIDED",
                                                bgColor = AccentGreenSubtle,
                                                textColor = AccentGreen
                                            )
                                            if (linkedWatch != null) {
                                                StatusBadge(
                                                    text = "+ WATCH",
                                                    bgColor = AccentBlueSubtle,
                                                    textColor = AccentBlue
                                                )
                                            }
                                            if (w.avgHrBpm == null && w.maxHrBpm == null) {
                                                StatusBadge(
                                                    text = "HR PENDING",
                                                    bgColor = AccentAmberSubtle,
                                                    textColor = AccentAmber
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = w.name,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextMain,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "$whenStr · ${GeminiTextSync.formatDurationShort(w.durationSec)}",
                                            fontSize = 11.sp,
                                            color = TextSub
                                        )
                                        Text(
                                            text = "$completedSets sets · $volKg kg",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace,
                                            color = AccentGreen,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                        if (w.avgHrBpm != null || w.maxHrBpm != null) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(top = 2.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Favorite,
                                                    contentDescription = null,
                                                    tint = AccentRed,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = "${w.avgHrBpm ?: "—"} avg · ${w.maxHrBpm ?: "—"} peak bpm",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = AccentRed
                                                )
                                            }
                                        }
                                    }

                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = "Open workout details",
                                        tint = TextMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        is UnifiedSessionItem.WatchOnly -> {
                            val ws = item.session
                            val whenStr = ws.startTime.atZone(zoneId).format(dateTimeFmt)
                            val emoji = getSportEmoji(ws.title)

                            TolvCard(
                                onClick = {
                                    selectedDetailTarget = WorkoutDetailTarget.WatchOnly(ws)
                                    onSelectWatchWorkout(ws)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        StatusBadge(
                                            text = "WATCH",
                                            bgColor = BgSubtle,
                                            textColor = TextSub
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "$emoji ${ws.title}",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextMain,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "$whenStr · ${ws.durationMinutes} min",
                                            fontSize = 11.sp,
                                            color = TextSub
                                        )
                                    }

                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = "Open HR analytics",
                                        tint = TextMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (!showAllHistory && unifiedSessions.size > 12) {
                    OutlinedButton(
                        onClick = { showAllHistory = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BorderColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Show all (${unifiedSessions.size})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextMain
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    deleteRoutineTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteRoutineTarget = null },
            containerColor = BgCard,
            title = { Text("Delete Routine?", fontWeight = FontWeight.Bold, color = TextMain) },
            text = { Text("Delete \"${target.name}\"? Past workout logs stay intact.", fontSize = 13.sp, color = TextSub) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteRoutine(target.id)
                        deleteRoutineTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = Color.White)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteRoutineTarget = null }) {
                    Text("Cancel", color = TextSub)
                }
            }
        )
    }

    pendingStartTarget?.let { target ->
        ReplaceWorkoutConfirmDialog(
            targetName = target.name,
            onDismiss = { pendingStartTarget = null },
            onConfirm = {
                val t = target
                pendingStartTarget = null
                launchRoutineStart(t)
            }
        )
    }

    mediaEditRequest?.let { (exName, routineCues) ->
        val existing = exerciseMediaByNormName[exName.trim().lowercase()]
        ExerciseMediaDialog(
            exerciseName = exName,
            existingExercise = existing,
            routineCues = routineCues,
            defaultPresenterSex = defaultPresenterSex,
            onDismiss = { mediaEditRequest = null },
            onSave = { existingId, name, mediaPath, mediaMime, notes ->
                onUpsertCustomExercise(existingId, name, mediaPath, mediaMime, notes)
                mediaEditRequest = null
            }
        )
    }

    if (showGeminiImport) {
        GeminiImportSheet(
            routines = routines,
            onImportRoutines = onImportRoutines,
            onDismiss = { showGeminiImport = false }
        )
    }
}

@Composable
private fun ReplaceWorkoutConfirmDialog(
    targetName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        title = { Text("Replace Active Workout?", fontWeight = FontWeight.Bold, color = TextMain) },
        text = {
            Text(
                "You already have a workout in progress. Starting \"$targetName\" will discard the unfinished workout.",
                fontSize = 13.sp,
                color = TextSub
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White)
            ) {
                Text("Start New", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSub)
            }
        }
    )
}

@Composable
private fun RoutineDetailScreen(
    routine: GymRoutine,
    rotationOverrides: Map<Long, Int>,
    exerciseMediaByNormName: Map<String, GymCustomExercise>,
    onToggleRotation: (exerciseId: Long, nextIdx: Int) -> Unit,
    onEditExercise: (exerciseIndex: Int, optionIndex: Int) -> Unit,
    onAddExercise: () -> Unit,
    onMoveExercise: (fromIndex: Int, toIndex: Int) -> Unit,
    onReorderExercises: (orderedIds: List<Long>) -> Unit,
    onEditRoutineInfo: () -> Unit,
    onStartWorkout: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val zoneId = remember { ZoneId.systemDefault() }
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }
    val lastStr = routine.lastPerformedAt?.let {
        "Last: ${Instant.ofEpochMilli(it).atZone(zoneId).format(dateFmt)}"
    } ?: "Not performed yet"

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val spacingPx = remember(density) { with(density) { 12.dp.toPx() } }
    val scrollState = rememberScrollState()

    var localExercises by remember(routine.id, routine.exercises) { mutableStateOf(routine.exercises) }
    var draggingId by remember(routine.id) { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember(routine.id) { mutableFloatStateOf(0f) }
    var didSwapDuringDrag by remember(routine.id) { mutableStateOf(false) }
    val itemHeights = remember(routine.id) { mutableStateMapOf<Long, Int>() }

    Surface(modifier = Modifier.fillMaxSize(), color = BgBase) {
        Scaffold(
            containerColor = BgBase,
            topBar = {
                Surface(color = BgCard, shadowElevation = 2.dp, modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextMain)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onEditRoutineInfo() }
                                .padding(end = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = routine.name,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextMain,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (routine.revision > 1) {
                                    StatusBadge(
                                        text = "v${routine.revision}",
                                        bgColor = AccentAmberSubtle,
                                        textColor = AccentAmber
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit routine info",
                                    tint = TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = "${routine.exercises.size} exercises · $lastStr",
                                fontSize = 11.sp,
                                color = TextSub
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .verticalScroll(scrollState, enabled = draggingId == null)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onStartWorkout,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Start Workout", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }

                if (!routine.description.isNullOrBlank()) {
                    TolvCard(onClick = onEditRoutineInfo) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = routine.description,
                                fontSize = 13.sp,
                                color = TextSub,
                                lineHeight = 18.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit routine notes",
                                tint = TextMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                localExercises.forEachIndexed { idx, ex ->
                    key(ex.id) {
                        val options = ex.allOptions()
                        val activeIdx = (rotationOverrides[ex.id] ?: ex.nextOptionIndex)
                            .coerceIn(0, options.lastIndex)
                        val activeOpt = options[activeIdx]
                        val target = GeminiTextSync.formatTargetSummary(
                            activeOpt.targetSets,
                            activeOpt.targetRepsMin,
                            activeOpt.targetRepsMax,
                            activeOpt.targetDurationSec
                        )
                        val weightBadge = if (activeOpt.targetWeightKg != null && activeOpt.trackingMode.usesWeight) {
                            " @ ${GeminiTextSync.formatWeightKg(activeOpt.targetWeightKg)}kg"
                        } else ""
                        val bwBadge = if (activeOpt.trackingMode == ExerciseTrackingMode.BODYWEIGHT_REPS) " · BW" else ""
                        val customEx = exerciseMediaByNormName[activeOpt.name.trim().lowercase()]
                        val cue = activeOpt.notes?.takeIf { it.isNotBlank() } ?: customEx?.notes
                        val isDragging = draggingId == ex.id

                        Surface(
                            onClick = { if (draggingId == null) onEditExercise(idx, activeIdx) },
                            shape = RoundedCornerShape(16.dp),
                            color = BgCard,
                            border = BorderStroke(
                                width = if (isDragging) 1.5.dp else 1.dp,
                                color = if (isDragging) AccentBlue else BorderColor
                            ),
                            shadowElevation = if (isDragging) 8.dp else 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragging) 1f else 0f)
                                .onGloballyPositioned { itemHeights[ex.id] = it.size.height }
                                .graphicsLayer {
                                    translationY = if (isDragging) dragOffsetY else 0f
                                    scaleX = if (isDragging) 1.02f else 1f
                                    scaleY = if (isDragging) 1.02f else 1f
                                }
                                .pointerInput(ex.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingId = ex.id
                                            dragOffsetY = 0f
                                            didSwapDuringDrag = false
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y
                                            while (true) {
                                                val curIdx = localExercises.indexOfFirst { it.id == ex.id }
                                                if (curIdx < 0) break
                                                if (dragOffsetY > 0f && curIdx < localExercises.lastIndex) {
                                                    val nextH = (itemHeights[localExercises[curIdx + 1].id] ?: 160).toFloat() + spacingPx
                                                    if (dragOffsetY > nextH / 2f) {
                                                        val mut = localExercises.toMutableList()
                                                        val moved = mut.removeAt(curIdx)
                                                        mut.add(curIdx + 1, moved)
                                                        localExercises = mut
                                                        dragOffsetY -= nextH
                                                        didSwapDuringDrag = true
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        continue
                                                    }
                                                }
                                                if (dragOffsetY < 0f && curIdx > 0) {
                                                    val prevH = (itemHeights[localExercises[curIdx - 1].id] ?: 160).toFloat() + spacingPx
                                                    if (-dragOffsetY > prevH / 2f) {
                                                        val mut = localExercises.toMutableList()
                                                        val moved = mut.removeAt(curIdx)
                                                        mut.add(curIdx - 1, moved)
                                                        localExercises = mut
                                                        dragOffsetY += prevH
                                                        didSwapDuringDrag = true
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        continue
                                                    }
                                                }
                                                break
                                            }
                                        },
                                        onDragEnd = {
                                            val changed = didSwapDuringDrag
                                            val finalIds = localExercises.map { it.id }
                                            draggingId = null
                                            dragOffsetY = 0f
                                            didSwapDuringDrag = false
                                            if (changed) {
                                                onReorderExercises(finalIds)
                                            }
                                        },
                                        onDragCancel = {
                                            localExercises = routine.exercises
                                            draggingId = null
                                            dragOffsetY = 0f
                                            didSwapDuringDrag = false
                                        }
                                    )
                                }
                        ) {
                            val hasMedia = !customEx?.mediaPath.isNullOrBlank()
                            val mediaRatio = rememberMediaAspectRatio(customEx?.mediaPath)
                            val isHorizontalMedia = hasMedia && mediaRatio != null && mediaRatio >= 1.15f
                            val isPortraitMedia = hasMedia && mediaRatio != null && mediaRatio < 0.85f

                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = if (isPortraitMedia) Alignment.Top else Alignment.CenterVertically
                                ) {
                                    val (thumbMod, targetPx) = when {
                                        isPortraitMedia -> Modifier.width(72.dp).height(124.dp) to 320
                                        isHorizontalMedia -> Modifier.width(72.dp).height(44.dp) to 256
                                        hasMedia -> Modifier.width(72.dp).height(72.dp) to 256
                                        else -> Modifier.width(72.dp).height(48.dp) to 256
                                    }
                                    ExerciseMediaBox(
                                        mediaPath = customEx?.mediaPath,
                                        contentDescription = activeOpt.name,
                                        maxTargetPx = targetPx,
                                        modifier = thumbMod
                                    )

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeOpt.name,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextMain
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "$target$weightBadge$bwBadge",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AccentBlue
                                        )
                                        if (ex.hasRotation) {
                                            val others = options.filterIndexed { i, _ -> i != activeIdx }
                                            Text(
                                                text = "⇄ Rotates with: " + others.joinToString(", ") { it.name },
                                                fontSize = 11.sp,
                                                color = AccentIndigo,
                                                modifier = Modifier.padding(top = 2.dp)
                                            )
                                        }
                                        if (isPortraitMedia && !cue.isNullOrBlank()) {
                                            Text(
                                                text = cue,
                                                fontSize = 12.sp,
                                                color = TextSub,
                                                lineHeight = 17.sp,
                                                modifier = Modifier.padding(top = 5.dp)
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (ex.hasRotation) {
                                            IconButton(
                                                onClick = {
                                                    val nextIdx = (activeIdx + 1) % options.size
                                                    onToggleRotation(ex.id, nextIdx)
                                                },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.SwapHoriz,
                                                    contentDescription = "Swap rotating exercise",
                                                    tint = AccentIndigo,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            IconButton(
                                                onClick = { onMoveExercise(idx, idx - 1) },
                                                enabled = draggingId == null && idx > 0,
                                                modifier = Modifier
                                                    .width(26.dp)
                                                    .height(24.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.ArrowUpward,
                                                    contentDescription = "Move exercise up",
                                                    tint = if (draggingId == null && idx > 0) TextSub else TextMuted.copy(alpha = 0.35f),
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onMoveExercise(idx, idx + 1) },
                                                enabled = draggingId == null && idx < localExercises.lastIndex,
                                                modifier = Modifier
                                                    .width(26.dp)
                                                    .height(24.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.ArrowDownward,
                                                    contentDescription = "Move exercise down",
                                                    tint = if (draggingId == null && idx < localExercises.lastIndex) TextSub else TextMuted.copy(alpha = 0.35f),
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (!isPortraitMedia && !cue.isNullOrBlank()) {
                                    Text(
                                        text = cue,
                                        fontSize = 12.sp,
                                        color = TextSub,
                                        lineHeight = 17.sp,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onAddExercise,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AccentBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Exercise", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AccentBlue)
                }

                Spacer(modifier = Modifier.navigationBarsPadding().height(16.dp))
            }
        }
    }
}

@Composable
private fun WorkoutDetailScreen(
    target: WorkoutDetailTarget,
    completedWorkouts: List<GymWorkout>,
    watchWorkouts: List<WorkoutSessionItem>,
    exerciseMediaByNormName: Map<String, GymCustomExercise>,
    syncingHrWorkoutId: Long?,
    workoutAnalysis: WorkoutAnalysis?,
    comparisonAnalysis: WorkoutAnalysis?,
    isAnalyzingWorkout: Boolean,
    onSelectComparison: (WorkoutSessionItem) -> Unit,
    onOpenExerciseMedia: (name: String, cues: String?) -> Unit,
    onOpenExerciseHistory: (String) -> Unit,
    onSyncWorkoutHr: (GymWorkout) -> Unit,
    onRefreshGuidedTelemetry: (GymWorkout, WorkoutSessionItem?) -> Unit,
    onCopyGuidedWorkout: (GymWorkout, WorkoutAnalysis?) -> Unit,
    onCopyGuidedComparison: (GymWorkout, GymWorkout, WorkoutAnalysis?) -> Unit,
    onCopyWatchHr: (WorkoutAnalysis) -> Unit,
    onCopyWatchComparison: (WorkoutAnalysis, WorkoutAnalysis) -> Unit,
    onDeleteWorkout: (Long) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val zoneId = remember { ZoneId.systemDefault() }
    val dateTimeFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d · HH:mm", Locale.US) }
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US) }
    val timeOnlyFmt = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.US) }
    val shortDateFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }
    var deleteConfirmWorkout by remember { mutableStateOf<GymWorkout?>(null) }

    val guidedWorkout = when (target) {
        is WorkoutDetailTarget.Guided -> completedWorkouts.firstOrNull { it.id == target.workoutId }
        is WorkoutDetailTarget.WatchOnly -> null
    }

    LaunchedEffect(target, guidedWorkout?.id) {
        if (target is WorkoutDetailTarget.Guided && guidedWorkout == null) {
            onBack()
        }
    }

    val headerTitle = when (target) {
        is WorkoutDetailTarget.Guided -> guidedWorkout?.name ?: "Workout"
        is WorkoutDetailTarget.WatchOnly -> "${getSportEmoji(target.session.title)} ${target.session.title}"
    }
    val headerSubtitle = when (target) {
        is WorkoutDetailTarget.Guided -> guidedWorkout?.let { w ->
            val startZ = Instant.ofEpochMilli(w.startedAt).atZone(zoneId)
            if (w.finishedAt != null) {
                val endZ = Instant.ofEpochMilli(w.finishedAt).atZone(zoneId)
                "${startZ.format(dayFmt)} · ${startZ.format(timeOnlyFmt)}–${endZ.format(timeOnlyFmt)} (${GeminiTextSync.formatDurationShort(w.durationSec)})"
            } else {
                "${startZ.format(dateTimeFmt)} · ${GeminiTextSync.formatDurationShort(w.durationSec)}"
            }
        } ?: ""
        is WorkoutDetailTarget.WatchOnly -> {
            val whenStr = target.session.startTime.atZone(zoneId).format(dateTimeFmt)
            "$whenStr · ${target.session.durationMinutes} min"
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = BgBase) {
        Scaffold(
            containerColor = BgBase,
            topBar = {
                Surface(color = BgCard, shadowElevation = 2.dp, modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextMain)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = headerTitle,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextMain,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (headerSubtitle.isNotEmpty()) {
                                Text(
                                    text = headerSubtitle,
                                    fontSize = 11.sp,
                                    color = TextSub,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (guidedWorkout != null) {
                            IconButton(onClick = { deleteConfirmWorkout = guidedWorkout }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete workout",
                                    tint = TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (target) {
                    is WorkoutDetailTarget.Guided -> {
                        val w = guidedWorkout ?: return@Column
                        val completedSets = w.exercises.sumOf { ex -> ex.sets.count { it.completed } }
                        val volKg = w.exercises.sumOf { ex ->
                            ex.sets.filter { it.completed && it.weightKg != null && it.reps != null }
                                .sumOf { (it.weightKg ?: 0.0) * (it.reps ?: 0) }
                        }.roundToInt()

                        TolvCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusBadge(
                                    text = "GUIDED",
                                    bgColor = AccentGreenSubtle,
                                    textColor = AccentGreen
                                )
                                if (target.linkedWatchSession != null) {
                                    StatusBadge(
                                        text = "+ WATCH",
                                        bgColor = AccentBlueSubtle,
                                        textColor = AccentBlue
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            if (w.finishedAt != null) {
                                val startStr = Instant.ofEpochMilli(w.startedAt).atZone(zoneId).format(timeOnlyFmt)
                                val endStr = Instant.ofEpochMilli(w.finishedAt).atZone(zoneId).format(timeOnlyFmt)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = BgSubtle,
                                    border = BorderStroke(1.dp, BorderColor),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Time Window",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextSub
                                        )
                                        Text(
                                            text = "$startStr – $endStr",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = FontFamily.Monospace,
                                            color = TextMain
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            Text(
                                text = "$completedSets sets · $volKg kg · ${GeminiTextSync.formatDurationShort(w.durationSec)}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = AccentGreen
                            )
                            if (w.avgHrBpm != null || w.maxHrBpm != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Favorite,
                                        contentDescription = null,
                                        tint = AccentRed,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "${w.avgHrBpm ?: "—"} avg · ${w.maxHrBpm ?: "—"} peak bpm",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = AccentRed
                                    )
                                }
                            }
                            if (!w.notes.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = w.notes,
                                    fontSize = 12.sp,
                                    color = TextSub
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val isSyncingThis = syncingHrWorkoutId == w.id
                                OutlinedButton(
                                    onClick = {
                                        onSyncWorkoutHr(w)
                                        onRefreshGuidedTelemetry(w, target.linkedWatchSession)
                                    },
                                    enabled = !isSyncingThis,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.5f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(15.dp), tint = AccentRed)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isSyncingThis) "Syncing..." else "Sync HR",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AccentRed
                                    )
                                }
                                Button(
                                    onClick = { onCopyGuidedWorkout(w, workoutAnalysis) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AccentGreen,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy for Gemini", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        val earlierGuidedWorkouts = remember(completedWorkouts, w.id, w.startedAt) {
                            completedWorkouts.filter { it.id != w.id && it.startedAt < w.startedAt }
                        }
                        if (earlierGuidedWorkouts.isNotEmpty()) {
                            var selectedCompId by remember(w.id, earlierGuidedWorkouts) {
                                mutableStateOf(
                                    earlierGuidedWorkouts.firstOrNull {
                                        (w.routineId != null && it.routineId == w.routineId) ||
                                            it.name.equals(w.name, ignoreCase = true)
                                    }?.id ?: earlierGuidedWorkouts.first().id
                                )
                            }
                            var compDropdownExpanded by remember { mutableStateOf(false) }
                            val selectedComp = earlierGuidedWorkouts.firstOrNull { it.id == selectedCompId }
                                ?: earlierGuidedWorkouts.first()
                            val compDateStr = Instant.ofEpochMilli(selectedComp.finishedAt ?: selectedComp.startedAt)
                                .atZone(zoneId)
                                .format(shortDateFmt)

                            TolvCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        OutlinedButton(
                                            onClick = { compDropdownExpanded = true },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, BorderColor),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "vs ${selectedComp.name} ($compDateStr) ▾",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextMain,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = compDropdownExpanded,
                                            onDismissRequest = { compDropdownExpanded = false }
                                        ) {
                                            earlierGuidedWorkouts.forEach { cand ->
                                                val candDate = Instant.ofEpochMilli(cand.finishedAt ?: cand.startedAt)
                                                    .atZone(zoneId)
                                                    .format(dateTimeFmt)
                                                DropdownMenuItem(
                                                    text = { Text("${cand.name} ($candDate)", fontSize = 13.sp) },
                                                    onClick = {
                                                        selectedCompId = cand.id
                                                        compDropdownExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    FilledTonalButton(
                                        onClick = { onCopyGuidedComparison(w, selectedComp, workoutAnalysis) },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = AccentIndigoSubtle,
                                            contentColor = AccentIndigo
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("Copy", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        val exerciseWindows = remember(w) { GymHrSync.computeExerciseTimeWindows(w) }
                        w.exercises.forEach { ex ->
                            val customEx = exerciseMediaByNormName[ex.name.trim().lowercase()]
                            val doneSets = ex.sets.filter { it.completed }
                            val exWindow = exerciseWindows[ex.id]
                            TolvCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ExerciseMediaBox(
                                        mediaPath = customEx?.mediaPath,
                                        contentDescription = ex.name,
                                        maxTargetPx = 192,
                                        onClick = { onOpenExerciseMedia(ex.name, ex.routineNote) },
                                        modifier = Modifier
                                            .width(56.dp)
                                            .height(40.dp)
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { onOpenExerciseHistory(ex.name) }
                                    ) {
                                        Text(
                                            text = ex.name,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextMain
                                        )
                                        if (exWindow != null) {
                                            val ws = Instant.ofEpochMilli(exWindow.startMs).atZone(zoneId).format(timeOnlyFmt)
                                            val we = Instant.ofEpochMilli(exWindow.endMs).atZone(zoneId).format(timeOnlyFmt)
                                            Text(
                                                text = "$ws–$we · ${GeminiTextSync.formatDurationShort(exWindow.durationSec)}",
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AccentBlue
                                            )
                                        }
                                        if (!ex.note.isNullOrBlank()) {
                                            Text(
                                                text = ex.note,
                                                fontSize = 11.sp,
                                                color = TextSub
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                if (doneSets.isEmpty()) {
                                    Text("No completed sets", fontSize = 12.sp, color = TextMuted)
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        doneSets.forEachIndexed { idx, s ->
                                            val wStr = GeminiTextSync.formatWeightKg(s.weightKg)
                                            val perfStr = when {
                                                s.durationSec != null && s.durationSec > 0 -> {
                                                    val durText = GeminiTextSync.formatCompactDuration(s.durationSec)
                                                    if (wStr.isNotEmpty()) "${wStr} kg × $durText" else durText
                                                }
                                                wStr.isNotEmpty() && s.reps != null -> "${wStr} kg × ${s.reps}"
                                                s.reps != null -> "BW × ${s.reps}"
                                                else -> "Done"
                                            }
                                            val setTimeSuffix = s.completedAt?.let {
                                                " · ${Instant.ofEpochMilli(it).atZone(zoneId).format(timeOnlyFmt)}"
                                            } ?: ""
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Set ${idx + 1} · $perfStr$setTimeSuffix",
                                                    fontSize = 12.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = TextMain
                                                )
                                                val hrText = when {
                                                    s.avgHrBpm != null && s.peakHrBpm != null -> "♥ ${s.avgHrBpm} / ${s.peakHrBpm}"
                                                    s.peakHrBpm != null -> "♥ ${s.peakHrBpm}"
                                                    s.avgHrBpm != null -> "♥ ${s.avgHrBpm}"
                                                    else -> null
                                                }
                                                if (hrText != null) {
                                                    Text(
                                                        text = hrText,
                                                        fontSize = 11.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = AccentRed
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isAnalyzingWorkout) {
                            TolvCard {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(color = AccentBlue, strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
                                    Text("Loading HR telemetry...", fontSize = 13.sp, color = TextSub)
                                }
                            }
                        } else if (workoutAnalysis != null) {
                            WorkoutSessionHighlightsCard(analysis = workoutAnalysis, isGuidedGym = true)
                            WorkoutHeartRateCurveCard(analysis = workoutAnalysis)
                            workoutAnalysis.recovery?.let { recovery ->
                                WorkoutRecoveryCard(recovery = recovery)
                            }
                            WorkoutZonesCard(zones = workoutAnalysis.zones)
                        }
                    }

                    is WorkoutDetailTarget.WatchOnly -> {
                        if (isAnalyzingWorkout) {
                            TolvCard {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(color = AccentBlue, strokeWidth = 3.dp)
                                        Text("Loading HR telemetry...", fontSize = 13.sp, color = TextSub)
                                    }
                                }
                            }
                        } else if (workoutAnalysis != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { onCopyWatchHr(workoutAnalysis) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AccentGreen,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy for Gemini", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                if (comparisonAnalysis != null) {
                                    val compDateLabel = remember(comparisonAnalysis.startTime) {
                                        comparisonAnalysis.startTime.atZone(zoneId).format(shortDateFmt)
                                    }
                                    OutlinedButton(
                                        onClick = { onCopyWatchComparison(workoutAnalysis, comparisonAnalysis) },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, AccentIndigo.copy(alpha = 0.5f)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp), tint = AccentIndigo)
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("vs $compDateLabel", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentIndigo)
                                    }
                                }
                            }
                            WorkoutSessionHighlightsCard(analysis = workoutAnalysis)
                            WorkoutHeartRateCurveCard(analysis = workoutAnalysis)
                            workoutAnalysis.recovery?.let { recovery ->
                                WorkoutRecoveryCard(recovery = recovery)
                            }
                            WorkoutZonesCard(zones = workoutAnalysis.zones)
                            WorkoutDynamicComparisonCard(
                                current = workoutAnalysis,
                                comparison = comparisonAnalysis,
                                recentWorkouts = watchWorkouts,
                                onSelectComparison = onSelectComparison
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.navigationBarsPadding().height(16.dp))
            }
        }
    }

    deleteConfirmWorkout?.let { w ->
        AlertDialog(
            onDismissRequest = { deleteConfirmWorkout = null },
            containerColor = BgCard,
            title = { Text("Delete Workout?", fontWeight = FontWeight.Bold, color = TextMain) },
            text = { Text("Delete \"${w.name}\" from workout history?", fontSize = 13.sp, color = TextSub) },
            confirmButton = {
                Button(
                    onClick = {
                        deleteConfirmWorkout = null
                        onDeleteWorkout(w.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = Color.White)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmWorkout = null }) {
                    Text("Cancel", color = TextSub)
                }
            }
        )
    }
}

@Composable
private fun EditRoutineInfoDialog(
    routine: GymRoutine,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String?, replacedExercises: List<ParsedRoutineExercise>?) -> Unit
) {
    val context = LocalContext.current
    var name by remember(routine.id) { mutableStateOf(routine.name) }
    var description by remember(routine.id) { mutableStateOf(routine.description ?: "") }
    var replacedExercises by remember(routine.id) { mutableStateOf<List<ParsedRoutineExercise>?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        title = { Text("Edit Routine Info", fontWeight = FontWeight.Bold, color = TextMain) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Routine Name", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Notes (optional)", fontSize = 12.sp) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider(color = BorderColor.copy(alpha = 0.7f))
                Text(
                    text = "Edit full routine with Gemini",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSub
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            val draft = routine.copy(
                                name = name.trim().ifEmpty { "Routine" },
                                description = description.trim().takeIf { it.isNotEmpty() }
                            )
                            copyTextToClipboard(
                                context,
                                "Routine",
                                GeminiTextSync.buildRoutineEditCopyText(draft),
                                "Routine copied — paste into Gemini"
                            )
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AccentIndigoSubtle,
                            contentColor = AccentIndigo
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    FilledTonalButton(
                        onClick = {
                            val clip = readClipboardText(context)
                            if (clip.isNullOrBlank()) {
                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            } else {
                                val updated = GeminiTextSync.parseRoutinesText(clip).firstOrNull()
                                if (updated == null || updated.exercises.isEmpty()) {
                                    Toast.makeText(context, "No routine found in clipboard", Toast.LENGTH_SHORT).show()
                                } else {
                                    if (updated.name.isNotBlank() && updated.name != "Imported Routine") {
                                        name = updated.name
                                    }
                                    description = updated.description ?: ""
                                    replacedExercises = updated.exercises
                                    Toast.makeText(
                                        context,
                                        "Loaded ${updated.exercises.size} exercises — tap Save",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AccentBlueSubtle,
                            contentColor = AccentBlue
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Paste", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                replacedExercises?.let { pasted ->
                    Text(
                        text = "Ready to apply ${pasted.size} pasted exercises on Save.",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentBlue
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name.trim().ifEmpty { "Untitled Routine" },
                        description.trim().takeIf { it.isNotEmpty() },
                        replacedExercises
                    )
                },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.White)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSub)
            }
        }
    )
}
