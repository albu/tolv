package app.tolv.android.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tolv.android.ExerciseTrackingMode
import app.tolv.android.GeminiTextSync
import app.tolv.android.GifPresenterSex
import app.tolv.android.GymCustomExercise
import app.tolv.android.GymRoutine
import app.tolv.android.GymRoutineWeightSync
import app.tolv.android.GymSetSnapshot
import app.tolv.android.GymWorkout
import app.tolv.android.GymWorkoutExercise
import app.tolv.android.GymWorkoutSet
import app.tolv.android.RoutineExerciseOption
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private data class LiveMediaPreviewRequest(
    val exerciseName: String,
    val mediaPath: String,
    val cues: String?,
    val isTimed: Boolean,
    val usesWeight: Boolean
)

private data class LiveMediaEditRequest(
    val exerciseName: String,
    val routineCues: String?,
    val isTimed: Boolean,
    val usesWeight: Boolean
)

@Composable
fun GymLiveWorkoutScreen(
    workout: GymWorkout,
    sourceRoutine: GymRoutine? = null,
    completedWorkouts: List<GymWorkout>,
    exerciseMediaByNormName: Map<String, GymCustomExercise>,
    defaultPresenterSex: GifPresenterSex? = null,
    onBackToTabs: () -> Unit,
    onUpdateSet: (setId: Long, weightKg: Double?, reps: Int?, durationSec: Int?, completed: Boolean) -> Unit,
    onUpdateAllSetsWeight: (workoutExerciseId: Long, weightKg: Double?) -> Unit,
    onCompleteAllSets: (workoutExerciseId: Long) -> Unit,
    onSwapExercise: (workoutExerciseId: Long, nextOption: RoutineExerciseOption) -> Unit = { _, _ -> },
    onAddSet: (workoutExerciseId: Long) -> Unit,
    onDeleteSet: (setId: Long) -> Unit,
    onAddExercise: (name: String, targetSets: Int, targetRepsMin: Int?, targetRepsMax: Int?, targetDurationSec: Int?, restSeconds: Int, trackingMode: ExerciseTrackingMode) -> Unit,
    onRemoveExercise: (workoutExerciseId: Long) -> Unit,
    @Suppress("UNUSED_PARAMETER")
    onUpdateExerciseNote: (workoutExerciseId: Long, note: String?) -> Unit,
    onSaveExerciseMedia: (existingId: Long?, name: String, mediaPath: String?, mediaMime: String?, notes: String?) -> Unit,
    onFinishWorkout: (notes: String?, updateRoutineWeights: Boolean) -> Unit,
    onDiscardWorkout: () -> Unit
) {
    BackHandler(onBack = onBackToTabs)
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current

    var elapsedSec by remember(workout.id) {
        mutableStateOf(max(0L, (System.currentTimeMillis() - workout.startedAt) / 1000L))
    }
    LaunchedEffect(workout.id) {
        while (true) {
            elapsedSec = max(0L, (System.currentTimeMillis() - workout.startedAt) / 1000L)
            delay(1000L)
        }
    }

    var showFinishDialog by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var showAddExerciseDialog by remember { mutableStateOf(false) }
    var mediaPreviewRequest by remember { mutableStateOf<LiveMediaPreviewRequest?>(null) }
    var mediaEditRequest by remember { mutableStateOf<LiveMediaEditRequest?>(null) }
    var historyExerciseName by remember { mutableStateOf<String?>(null) }
    var bulkWeightTarget by remember { mutableStateOf<GymWorkoutExercise?>(null) }
    var removeExerciseTarget by remember { mutableStateOf<GymWorkoutExercise?>(null) }
    var pendingSwapTarget by remember { mutableStateOf<Pair<GymWorkoutExercise, RoutineExerciseOption>?>(null) }
    var expandedCompletedIds by remember(workout.id) { mutableStateOf<Set<Long>>(emptySet()) }
    var workoutNotes by remember(workout.id) { mutableStateOf(workout.notes ?: "") }

    var runningStopwatchSetId by remember(workout.id) { mutableStateOf<Long?>(null) }
    var stopwatchStartedMs by remember(workout.id) { mutableStateOf(0L) }
    var stopwatchElapsedSec by remember(workout.id) { mutableStateOf(0) }
    var stopwatchTargetSec by remember(workout.id) { mutableStateOf<Int?>(null) }
    var stopwatchBuzzed by remember(workout.id) { mutableStateOf(false) }

    LaunchedEffect(runningStopwatchSetId, stopwatchStartedMs) {
        if (runningStopwatchSetId != null) {
            while (runningStopwatchSetId != null) {
                val elapsed = max(0, ((System.currentTimeMillis() - stopwatchStartedMs) / 1000L).toInt())
                stopwatchElapsedSec = elapsed
                val target = stopwatchTargetSec
                if (target != null && elapsed >= target && !stopwatchBuzzed) {
                    stopwatchBuzzed = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                delay(250L)
            }
        }
    }

    DisposableEffect(runningStopwatchSetId != null) {
        val active = runningStopwatchSetId != null
        if (active) view.keepScreenOn = true
        onDispose {
            if (active) view.keepScreenOn = false
        }
    }

    val completedCount = remember(workout) {
        workout.exercises.sumOf { ex -> ex.sets.count { it.completed } }
    }
    val totalCount = remember(workout) {
        workout.exercises.sumOf { it.sets.size }
    }
    val totalVolumeKg = remember(workout) {
        var sum = 0.0
        for (ex in workout.exercises) {
            for (s in ex.sets) {
                if (s.completed && s.weightKg != null && s.reps != null) {
                    sum += s.weightKg * s.reps
                }
            }
        }
        sum.roundToInt()
    }

    val startTimeStr = remember(workout.startedAt) {
        Instant.ofEpochMilli(workout.startedAt)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
    }

    Scaffold(
        containerColor = BgBase,
        topBar = {
            Surface(
                color = BgCard,
                shadowElevation = 2.dp,
                modifier = Modifier.statusBarsPadding()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = onBackToTabs,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextMain)
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = workout.name,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextMain,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$startTimeStr · ${formatMmSs(elapsedSec)} · $completedCount/$totalCount · ${totalVolumeKg}kg",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextSub,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = { showFinishDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentGreen,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("Finish", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    val progressFraction = if (totalCount > 0) {
                        (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        color = AccentGreen,
                        trackColor = BgSubtle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (workout.exercises.isEmpty()) {
                TolvCard {
                    Text(
                        text = "Freestyle workout started",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap + Add Exercise below to log your first movement.",
                        fontSize = 12.sp,
                        color = TextSub
                    )
                }
            }

            workout.exercises.forEach { exercise ->
                val customEx = exerciseMediaByNormName[exercise.name.trim().lowercase()]
                val allSetsCompleted = exercise.sets.isNotEmpty() && exercise.sets.all { it.completed }
                val isCollapsed = allSetsCompleted && exercise.id !in expandedCompletedIds

                val swapNextOption: RoutineExerciseOption? = remember(sourceRoutine, exercise.name) {
                    val sr = sourceRoutine ?: return@remember null
                    val norm = exercise.name.trim().lowercase()
                    val matchedRe = sr.exercises.firstOrNull { re ->
                        re.hasRotation && re.allOptions().any { it.name.trim().lowercase() == norm }
                    } ?: return@remember null
                    val options = matchedRe.allOptions()
                    val curIdx = options.indexOfFirst { it.name.trim().lowercase() == norm }.coerceAtLeast(0)
                    options[(curIdx + 1) % options.size]
                }

                if (isCollapsed) {
                    CollapsedCompletedExerciseCard(
                        exercise = exercise,
                        customExercise = customEx,
                        onExpand = { expandedCompletedIds = expandedCompletedIds + exercise.id },
                        onClickMedia = {
                            val mp = customEx?.mediaPath
                            if (!mp.isNullOrBlank()) {
                                mediaPreviewRequest = LiveMediaPreviewRequest(exercise.name, mp, exercise.routineNote ?: customEx.notes, exercise.trackingMode.isTimed, exercise.trackingMode.usesWeight)
                            } else {
                                mediaEditRequest = LiveMediaEditRequest(exercise.name, exercise.routineNote, exercise.trackingMode.isTimed, exercise.trackingMode.usesWeight)
                            }
                        }
                    )
                } else {
                    LiveExerciseCard(
                        exercise = exercise,
                        customExercise = customEx,
                        canCollapse = allSetsCompleted,
                        onCollapse = { expandedCompletedIds = expandedCompletedIds - exercise.id },
                        swapOptionName = swapNextOption?.name,
                        onSwapExercise = {
                            val nextOpt = swapNextOption ?: return@LiveExerciseCard
                            if (exercise.sets.any { it.completed }) {
                                pendingSwapTarget = exercise to nextOpt
                            } else {
                                onSwapExercise(exercise.id, nextOpt)
                            }
                        },
                        runningStopwatchSetId = runningStopwatchSetId,
                        stopwatchElapsedSec = stopwatchElapsedSec,
                        onStartStopwatch = { setId ->
                            runningStopwatchSetId = setId
                            stopwatchStartedMs = System.currentTimeMillis()
                            stopwatchElapsedSec = 0
                            stopwatchTargetSec = exercise.targetDurationSec
                            stopwatchBuzzed = false
                        },
                        onStopStopwatch = {
                            runningStopwatchSetId = null
                        },
                        onOpenMedia = {
                            val mp = customEx?.mediaPath
                            if (!mp.isNullOrBlank()) {
                                mediaPreviewRequest = LiveMediaPreviewRequest(exercise.name, mp, exercise.routineNote ?: customEx.notes, exercise.trackingMode.isTimed, exercise.trackingMode.usesWeight)
                            } else {
                                mediaEditRequest = LiveMediaEditRequest(exercise.name, exercise.routineNote, exercise.trackingMode.isTimed, exercise.trackingMode.usesWeight)
                            }
                        },
                        onOpenHistory = { historyExerciseName = exercise.name },
                        onBulkWeight = { bulkWeightTarget = exercise },
                        onCompleteAllSets = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            if (exercise.sets.any { it.id == runningStopwatchSetId }) {
                                runningStopwatchSetId = null
                            }
                            expandedCompletedIds = expandedCompletedIds - exercise.id
                            onCompleteAllSets(exercise.id)
                        },
                        onUpdateSet = { setId, w, r, d, completed, justCompleted ->
                            if (runningStopwatchSetId == setId) {
                                runningStopwatchSetId = null
                            }
                            if (justCompleted) {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                if (exercise.sets.count { !it.completed } <= 1) {
                                    expandedCompletedIds = expandedCompletedIds - exercise.id
                                }
                            }
                            onUpdateSet(setId, w, r, d, completed)
                        },
                        onAddSet = { onAddSet(exercise.id) },
                        onDeleteSet = { setId ->
                            if (runningStopwatchSetId == setId) {
                                runningStopwatchSetId = null
                            }
                            onDeleteSet(setId)
                        },
                        onRemoveExercise = {
                            if (exercise.sets.any { it.completed }) {
                                removeExerciseTarget = exercise
                            } else {
                                onRemoveExercise(exercise.id)
                            }
                        }
                    )
                }
            }

            OutlinedButton(
                onClick = { showAddExerciseDialog = true },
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

            TextButton(
                onClick = { showDiscardConfirm = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Discard Workout",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentRed
                )
            }

            Spacer(modifier = Modifier.navigationBarsPadding().height(12.dp))
        }
    }

    if (showFinishDialog) {
        val endTimeStr = remember(showFinishDialog, elapsedSec) {
            Instant.ofEpochMilli(System.currentTimeMillis())
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
        }
        val weightUpdates = remember(workout, showFinishDialog) {
            if (workout.routineId != null) GymRoutineWeightSync.computeUpdates(workout) else emptyList()
        }
        var updateRoutineWeights by remember(workout.id, showFinishDialog) {
            mutableStateOf(weightUpdates.isNotEmpty())
        }
        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            containerColor = BgCard,
            title = {
                Text("Finish Workout?", fontWeight = FontWeight.Bold, color = TextMain)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Time Window: $startTimeStr – $endTimeStr (${formatMmSs(elapsedSec)})\nCompleted: $completedCount / $totalCount sets · $totalVolumeKg kg",
                        fontSize = 13.sp,
                        color = TextSub
                    )
                    if (weightUpdates.isNotEmpty()) {
                        val previewStr = weightUpdates.take(3).joinToString(" · ") { u ->
                            val oldPart = u.oldWeightKg?.let { "${GeminiTextSync.formatWeightKg(it)}→" } ?: ""
                            "${u.exerciseName}: $oldPart${GeminiTextSync.formatWeightKg(u.newWeightKg)}kg"
                        } + if (weightUpdates.size > 3) " (+${weightUpdates.size - 3} more)" else ""
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgSubtle,
                            border = BorderStroke(1.dp, BorderColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { updateRoutineWeights = !updateRoutineWeights }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = updateRoutineWeights,
                                    onCheckedChange = { updateRoutineWeights = it }
                                )
                                Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                                    Text(
                                        text = "Update routine planned weights (${weightUpdates.size})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextMain
                                    )
                                    Text(
                                        text = previewStr,
                                        fontSize = 11.sp,
                                        color = TextSub,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = workoutNotes,
                        onValueChange = { workoutNotes = it },
                        label = { Text("Workout notes (optional)", fontSize = 12.sp) },
                        placeholder = { Text("How did the session feel?", fontSize = 12.sp) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp, color = TextMain)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFinishDialog = false
                        onFinishWorkout(
                            workoutNotes.trim().takeIf { it.isNotEmpty() },
                            updateRoutineWeights && weightUpdates.isNotEmpty()
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentGreen,
                        contentColor = Color.White
                    )
                ) {
                    Text("Save Workout", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFinishDialog = false }) {
                    Text("Keep Training", color = TextSub)
                }
            }
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            containerColor = BgCard,
            title = {
                Text("Discard Workout?", fontWeight = FontWeight.Bold, color = AccentRed)
            },
            text = {
                Text(
                    "All sets logged in this active session will be deleted.",
                    fontSize = 13.sp,
                    color = TextSub
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirm = false
                        onDiscardWorkout()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentRed,
                        contentColor = Color.White
                    )
                ) {
                    Text("Discard", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("Cancel", color = TextSub)
                }
            }
        )
    }

    if (showAddExerciseDialog) {
        AddExerciseToWorkoutDialog(
            onDismiss = { showAddExerciseDialog = false },
            onAdd = { name, sets, repsMin, repsMax, durationSec, restSec, trackingMode ->
                showAddExerciseDialog = false
                onAddExercise(name, sets, repsMin, repsMax, durationSec, restSec, trackingMode)
            }
        )
    }

    bulkWeightTarget?.let { targetEx ->
        var bulkText by remember(targetEx.id) {
            val initW = targetEx.sets.firstOrNull { it.weightKg != null }?.weightKg ?: targetEx.targetWeightKg
            mutableStateOf(GeminiTextSync.formatWeightKg(initW))
        }
        AlertDialog(
            onDismissRequest = { bulkWeightTarget = null },
            containerColor = BgCard,
            title = {
                Column {
                    Text("Set All Sets Weight", fontWeight = FontWeight.Bold, color = TextMain)
                    Text(targetEx.name, fontSize = 12.sp, color = TextSub)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = bulkText,
                        onValueChange = { bulkText = it },
                        label = { Text("Weight (kg)", fontSize = 12.sp) },
                        placeholder = { Text("e.g., 80", fontSize = 12.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val stepDeltas = listOf(-5.0 to "-5", -2.5 to "-2.5", 2.5 to "+2.5", 5.0 to "+5")
                        stepDeltas.forEach { (delta, label) ->
                            FilledTonalButton(
                                onClick = {
                                    val curr = bulkText.trim().replace(',', '.').toDoubleOrNull() ?: 0.0
                                    val next = (curr + delta).coerceAtLeast(0.0)
                                    bulkText = GeminiTextSync.formatWeightKg(next)
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = BgSubtle,
                                    contentColor = TextMain
                                ),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                            ) {
                                Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = bulkText.trim().replace(',', '.').toDoubleOrNull()
                        onUpdateAllSetsWeight(targetEx.id, parsed)
                        bulkWeightTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White)
                ) {
                    Text("Apply", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { bulkWeightTarget = null }) {
                    Text("Cancel", color = TextSub)
                }
            }
        )
    }

    removeExerciseTarget?.let { targetEx ->
        AlertDialog(
            onDismissRequest = { removeExerciseTarget = null },
            containerColor = BgCard,
            title = {
                Text("Remove Exercise?", fontWeight = FontWeight.Bold, color = TextMain)
            },
            text = {
                Text(
                    "Remove \"${targetEx.name}\" and its logged sets from this workout?",
                    fontSize = 13.sp,
                    color = TextSub
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveExercise(targetEx.id)
                        removeExerciseTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = Color.White)
                ) {
                    Text("Remove", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { removeExerciseTarget = null }) {
                    Text("Cancel", color = TextSub)
                }
            }
        )
    }

    pendingSwapTarget?.let { (targetEx, nextOpt) ->
        AlertDialog(
            onDismissRequest = { pendingSwapTarget = null },
            containerColor = BgCard,
            title = {
                Text("Swap Rotating Exercise?", fontWeight = FontWeight.Bold, color = TextMain)
            },
            text = {
                Text(
                    "Swap to ${nextOpt.name}? Current sets for this exercise will be replaced.",
                    fontSize = 13.sp,
                    color = TextSub
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingSwapTarget = null
                        expandedCompletedIds = expandedCompletedIds - targetEx.id
                        onSwapExercise(targetEx.id, nextOpt)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo, contentColor = Color.White)
                ) {
                    Text("Swap", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSwapTarget = null }) {
                    Text("Cancel", color = TextSub)
                }
            }
        )
    }

    mediaPreviewRequest?.let { req ->
        ExerciseMediaPreviewDialog(
            exerciseName = req.exerciseName,
            mediaPath = req.mediaPath,
            cues = req.cues,
            onEdit = {
                mediaPreviewRequest = null
                mediaEditRequest = LiveMediaEditRequest(req.exerciseName, req.cues, req.isTimed, req.usesWeight)
            },
            onDismiss = { mediaPreviewRequest = null }
        )
    }

    mediaEditRequest?.let { req ->
        val existing = exerciseMediaByNormName[req.exerciseName.trim().lowercase()]
        ExerciseMediaDialog(
            exerciseName = req.exerciseName,
            existingExercise = existing,
            routineCues = req.routineCues,
            defaultPresenterSex = defaultPresenterSex,
            isTimed = req.isTimed,
            usesWeight = req.usesWeight,
            onDismiss = { mediaEditRequest = null },
            onSave = { existingId, name, mediaPath, mediaMime, notes ->
                onSaveExerciseMedia(existingId, name, mediaPath, mediaMime, notes)
                mediaEditRequest = null
            }
        )
    }

    historyExerciseName?.let { exName ->
        ExerciseHistoryBottomSheet(
            exerciseName = exName,
            customExercise = exerciseMediaByNormName[exName.trim().lowercase()],
            completedWorkouts = completedWorkouts,
            onDismiss = { historyExerciseName = null }
        )
    }
}

@Composable
private fun CollapsedCompletedExerciseCard(
    exercise: GymWorkoutExercise,
    customExercise: GymCustomExercise?,
    onExpand: () -> Unit,
    onClickMedia: () -> Unit
) {
    val doneSets = exercise.sets.filter { it.completed }
    val summaryText = remember(exercise) {
        val count = doneSets.size
        val first = doneSets.firstOrNull()
        val weight = first?.weightKg?.let { "${GeminiTextSync.formatWeightKg(it)}kg" }
        val measure = when {
            exercise.trackingMode.isTimed -> first?.durationSec?.let { GeminiTextSync.formatCompactDuration(it) } ?: "time"
            else -> first?.reps?.toString() ?: exercise.targetRepsMin?.toString() ?: "reps"
        }
        val modeSuffix = when {
            exercise.trackingMode == ExerciseTrackingMode.BODYWEIGHT_REPS -> " BW"
            weight != null -> " @ $weight"
            else -> ""
        }
        "$count×$measure$modeSuffix"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgCard,
        border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.32f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onExpand() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = AccentGreenSubtle,
                modifier = Modifier.size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Done",
                        tint = AccentGreen,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (!customExercise?.mediaPath.isNullOrBlank()) {
                ExerciseMediaBox(
                    mediaPath = customExercise?.mediaPath,
                    contentDescription = exercise.name,
                    maxTargetPx = 192,
                    onClick = onClickMedia,
                    modifier = Modifier
                        .width(44.dp)
                        .height(30.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = exercise.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = summaryText,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentGreen
                )
            }
            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = "Expand",
                tint = TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun LiveExerciseCard(
    exercise: GymWorkoutExercise,
    customExercise: GymCustomExercise?,
    canCollapse: Boolean,
    onCollapse: () -> Unit,
    swapOptionName: String?,
    onSwapExercise: () -> Unit,
    runningStopwatchSetId: Long?,
    stopwatchElapsedSec: Int,
    onStartStopwatch: (Long) -> Unit,
    onStopStopwatch: () -> Unit,
    onOpenMedia: () -> Unit,
    onOpenHistory: () -> Unit,
    onBulkWeight: () -> Unit,
    onCompleteAllSets: () -> Unit,
    onUpdateSet: (setId: Long, weightKg: Double?, reps: Int?, durationSec: Int?, completed: Boolean, justCompleted: Boolean) -> Unit,
    onAddSet: () -> Unit,
    onDeleteSet: (Long) -> Unit,
    onRemoveExercise: () -> Unit
) {
    val trackingMode = exercise.trackingMode
    val isTimed = trackingMode.isTimed
    val usesWeight = trackingMode.usesWeight
    val targetText = GeminiTextSync.formatTargetSummary(
        exercise.targetSets,
        exercise.targetRepsMin,
        exercise.targetRepsMax,
        exercise.targetDurationSec
    )
    val mediaPath = customExercise?.mediaPath
    val hasMedia = !mediaPath.isNullOrBlank()
    val mediaRatio = rememberMediaAspectRatio(mediaPath)
    val isHorizontalMedia = hasMedia && mediaRatio != null && mediaRatio >= 1.15f
    val isPortraitMedia = hasMedia && mediaRatio != null && mediaRatio < 0.85f
    val effectiveNote = exercise.routineNote?.takeIf { it.isNotBlank() }
        ?: customExercise?.notes?.takeIf { it.isNotBlank() }

    TolvCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = if (isPortraitMedia) Alignment.Top else Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = if (isPortraitMedia) Alignment.Top else Alignment.CenterVertically
            ) {
                val (thumbMod, targetPx) = when {
                    isPortraitMedia -> Modifier.width(68.dp).height(116.dp) to 320
                    isHorizontalMedia -> Modifier.width(68.dp).height(42.dp) to 256
                    hasMedia -> Modifier.width(68.dp).height(68.dp) to 256
                    else -> Modifier.width(68.dp).height(48.dp) to 256
                }
                ExerciseMediaBox(
                    mediaPath = mediaPath,
                    contentDescription = exercise.name,
                    maxTargetPx = targetPx,
                    onClick = onOpenMedia,
                    modifier = thumbMod
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = exercise.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                        modifier = Modifier.clickable { onOpenHistory() }
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val weightSuffix = if (exercise.targetWeightKg != null && usesWeight) {
                        " @ ${GeminiTextSync.formatWeightKg(exercise.targetWeightKg)}kg"
                    } else {
                        ""
                    }
                    Text(
                        text = "Target: $targetText$weightSuffix",
                        fontSize = 11.sp,
                        color = AccentBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (isPortraitMedia && !effectiveNote.isNullOrBlank()) {
                        Text(
                            text = effectiveNote,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = TextSub,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (canCollapse) {
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Default.ExpandLess,
                            contentDescription = "Collapse completed exercise",
                            tint = AccentGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (swapOptionName != null) {
                    IconButton(
                        onClick = onSwapExercise,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = "Swap to $swapOptionName",
                            tint = AccentIndigo,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.History,
                        contentDescription = "Exercise history",
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(
                    onClick = onRemoveExercise,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Remove exercise",
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (!isPortraitMedia && !effectiveNote.isNullOrBlank()) {
            Text(
                text = effectiveNote,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = TextSub,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Table Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SET",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted,
                modifier = Modifier.width(28.dp),
                textAlign = TextAlign.Center
            )
            Text(
                text = "PREV",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted,
                modifier = Modifier.width(if (usesWeight) 64.dp else 52.dp),
                textAlign = TextAlign.Center
            )
            if (usesWeight) {
                Text(
                    text = "KG",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
            Text(
                text = if (isTimed) "TIME" else "REPS",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center
            )
            if (isTimed) {
                Text(
                    text = "⏱",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    modifier = Modifier.width(38.dp),
                    textAlign = TextAlign.Center
                )
            }
            Text(
                text = "✓",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted,
                modifier = Modifier.width(44.dp),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.width(24.dp))
        }

        Spacer(modifier = Modifier.height(4.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            exercise.sets.forEachIndexed { idx, s ->
                val prevSnap = exercise.previousSets.getOrNull(idx)
                val isStopwatchRunning = runningStopwatchSetId == s.id
                LiveSetRow(
                    set = s,
                    prev = prevSnap,
                    trackingMode = trackingMode,
                    isStopwatchRunning = isStopwatchRunning,
                    stopwatchElapsedSec = if (isStopwatchRunning) stopwatchElapsedSec else 0,
                    onStartStopwatch = { onStartStopwatch(s.id) },
                    onStopStopwatch = onStopStopwatch,
                    canDelete = exercise.sets.size > 1,
                    onUpdate = { w, r, d, completed, justCompleted ->
                        onUpdateSet(s.id, w, r, d, completed, justCompleted)
                    },
                    onDelete = { onDeleteSet(s.id) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onAddSet,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, BorderColor),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextMain)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Set", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
            }

            if (usesWeight) {
                OutlinedButton(
                    onClick = onBulkWeight,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text("All kg", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AccentBlue)
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            val hasIncomplete = exercise.sets.any { !it.completed }
            if (hasIncomplete) {
                FilledTonalButton(
                    onClick = onCompleteAllSets,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = AccentGreenSubtle,
                        contentColor = AccentGreen
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("All", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                StatusBadge(
                    text = "✓ Done",
                    bgColor = AccentGreenSubtle,
                    textColor = AccentGreen,
                    borderColor = AccentGreen.copy(alpha = 0.25f)
                )
            }
        }
    }
}

@Composable
private fun LiveSetRow(
    set: GymWorkoutSet,
    prev: GymSetSnapshot?,
    trackingMode: ExerciseTrackingMode,
    isStopwatchRunning: Boolean,
    stopwatchElapsedSec: Int,
    onStartStopwatch: () -> Unit,
    onStopStopwatch: () -> Unit,
    canDelete: Boolean,
    onUpdate: (weightKg: Double?, reps: Int?, durationSec: Int?, completed: Boolean, justCompleted: Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val isTimed = trackingMode.isTimed
    val usesWeight = trackingMode.usesWeight

    var weightText by remember(set.id) {
        mutableStateOf(GeminiTextSync.formatWeightKg(set.weightKg))
    }
    LaunchedEffect(set.weightKg, usesWeight) {
        if (usesWeight) {
            val currentParsed = weightText.trim().replace(',', '.').toDoubleOrNull()
            if (currentParsed != set.weightKg) {
                weightText = GeminiTextSync.formatWeightKg(set.weightKg)
            }
        }
    }
    var valText by remember(set.id) {
        mutableStateOf(
            if (isTimed) {
                set.durationSec?.let { GeminiTextSync.formatCompactDuration(it) } ?: ""
            } else {
                set.reps?.toString() ?: ""
            }
        )
    }

    LaunchedEffect(set.durationSec, isStopwatchRunning, isTimed) {
        if (isTimed && !isStopwatchRunning && set.durationSec != null) {
            val currentParsed = GeminiTextSync.parseDurationInput(valText)
            if (currentParsed != set.durationSec) {
                valText = GeminiTextSync.formatCompactDuration(set.durationSec)
            }
        }
    }

    val prevLabel = remember(prev, trackingMode) {
        if (prev == null) "—"
        else if (isTimed) {
            val w = if (usesWeight) GeminiTextSync.formatWeightKg(prev.weightKg) else ""
            val d = prev.durationSec?.let { GeminiTextSync.formatCompactDuration(it) } ?: ""
            when {
                w.isNotEmpty() && d.isNotEmpty() -> "${w}×$d"
                d.isNotEmpty() -> d
                else -> "—"
            }
        } else if (!usesWeight) {
            prev.reps?.toString() ?: "—"
        } else {
            val w = GeminiTextSync.formatWeightKg(prev.weightKg)
            val r = prev.reps?.toString() ?: ""
            when {
                w.isNotEmpty() && r.isNotEmpty() -> "${w}×$r"
                r.isNotEmpty() -> "BW×$r"
                else -> "—"
            }
        }
    }

    fun emitUpdate(newWeightStr: String, newValStr: String, nextCompleted: Boolean, justCompleted: Boolean) {
        val parsedWeight = if (usesWeight) {
            newWeightStr.trim().replace(',', '.').toDoubleOrNull()
        } else {
            null
        }
        if (isTimed) {
            val parsedDur = GeminiTextSync.parseDurationInput(newValStr)
            onUpdate(parsedWeight, set.reps, parsedDur, nextCompleted, justCompleted)
        } else {
            val parsedInt = newValStr.trim().toIntOrNull()
            onUpdate(parsedWeight, parsedInt, set.durationSec, nextCompleted, justCompleted)
        }
    }

    val rowBg = if (set.completed) AccentGreenSubtle else BgSubtle
    val rowBorder = when {
        isStopwatchRunning -> AccentAmber
        set.completed -> AccentGreen.copy(alpha = 0.45f)
        else -> BorderColor
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = rowBg,
        border = BorderStroke(1.dp, rowBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "${set.setNumber}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (set.completed) AccentGreen else TextSub,
                modifier = Modifier.width(24.dp),
                textAlign = TextAlign.Center
            )

            Text(
                text = prevLabel,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = TextMuted,
                modifier = Modifier.width(if (usesWeight) 64.dp else 52.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (usesWeight) {
                CompactNumberInput(
                    value = weightText,
                    placeholder = "0",
                    keyboardType = KeyboardType.Decimal,
                    onValueChange = { next ->
                        weightText = next
                        emitUpdate(next, valText, set.completed, false)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (isTimed && isStopwatchRunning) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AccentAmberSubtle,
                    border = BorderStroke(1.dp, AccentAmber),
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = formatMmSs(stopwatchElapsedSec.toLong()),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            color = AccentAmber
                        )
                    }
                }
            } else {
                CompactNumberInput(
                    value = valText,
                    placeholder = if (isTimed) "5m" else "0",
                    keyboardType = if (isTimed) KeyboardType.Text else KeyboardType.Number,
                    onValueChange = { next ->
                        valText = next
                        emitUpdate(weightText, next, set.completed, false)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (isTimed) {
                Surface(
                    onClick = {
                        if (isStopwatchRunning) {
                            val recorded = stopwatchElapsedSec.coerceAtLeast(1)
                            val recordedStr = GeminiTextSync.formatCompactDuration(recorded)
                            valText = recordedStr
                            onStopStopwatch()
                            emitUpdate(weightText, recordedStr, true, !set.completed)
                        } else {
                            onStartStopwatch()
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isStopwatchRunning) AccentAmber else AccentBlueSubtle,
                    border = BorderStroke(1.dp, if (isStopwatchRunning) AccentAmber else AccentBlue.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .width(34.dp)
                        .height(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isStopwatchRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = if (isStopwatchRunning) "Stop hold timer" else "Start hold timer",
                            tint = if (isStopwatchRunning) Color.White else AccentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Surface(
                onClick = {
                    if (isStopwatchRunning) {
                        val recorded = stopwatchElapsedSec.coerceAtLeast(1)
                        val recordedStr = GeminiTextSync.formatCompactDuration(recorded)
                        valText = recordedStr
                        onStopStopwatch()
                        emitUpdate(weightText, recordedStr, true, !set.completed)
                    } else {
                        val nextCompleted = !set.completed
                        emitUpdate(weightText, valText, nextCompleted, nextCompleted)
                    }
                },
                shape = RoundedCornerShape(8.dp),
                color = if (set.completed) AccentGreen else BgCard,
                border = BorderStroke(1.dp, if (set.completed) AccentGreen else BorderHover),
                modifier = Modifier
                    .width(42.dp)
                    .height(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Mark set done",
                        tint = if (set.completed) Color.White else TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (canDelete) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Delete set",
                        tint = TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(24.dp))
            }
        }
    }
}

@Composable
private fun CompactNumberInput(
    value: String,
    placeholder: String,
    keyboardType: KeyboardType,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderColor),
        modifier = modifier.height(34.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    color = TextMuted
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { focusManager.clearFocus() }
                ),
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = TextMain,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(AccentBlue),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AddExerciseToWorkoutDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, targetSets: Int, targetRepsMin: Int?, targetRepsMax: Int?, targetDurationSec: Int?, restSeconds: Int, trackingMode: ExerciseTrackingMode) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var setsStr by remember { mutableStateOf("3") }
    var trackingMode by remember { mutableStateOf(ExerciseTrackingMode.WEIGHT_REPS) }
    var repsMinStr by remember { mutableStateOf("8") }
    var repsMaxStr by remember { mutableStateOf("12") }
    var durationStr by remember { mutableStateOf("45s") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        title = { Text("Add Exercise", fontWeight = FontWeight.Bold, color = TextMain) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Exercise Name", fontSize = 12.sp) },
                    placeholder = { Text("e.g., Cable Lateral Raise", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = setsStr,
                    onValueChange = { setsStr = it },
                    label = { Text("Sets", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = trackingMode == ExerciseTrackingMode.WEIGHT_REPS,
                        onClick = { trackingMode = ExerciseTrackingMode.WEIGHT_REPS },
                        label = { Text("Weight", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = trackingMode == ExerciseTrackingMode.BODYWEIGHT_REPS,
                        onClick = { trackingMode = ExerciseTrackingMode.BODYWEIGHT_REPS },
                        label = { Text("Bodyweight", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = trackingMode == ExerciseTrackingMode.TIME_ONLY,
                        onClick = { trackingMode = ExerciseTrackingMode.TIME_ONLY },
                        label = { Text("Timed", fontSize = 11.sp) }
                    )
                }
                if (trackingMode.isTimed) {
                    OutlinedTextField(
                        value = durationStr,
                        onValueChange = { durationStr = it },
                        label = { Text("Duration (e.g. 5m, 60s)", fontSize = 11.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = repsMinStr,
                            onValueChange = { repsMinStr = it },
                            label = { Text("Min Reps", fontSize = 11.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = repsMaxStr,
                            onValueChange = { repsMaxStr = it },
                            label = { Text("Max Reps", fontSize = 11.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = name.trim()
                    if (clean.isNotEmpty()) {
                        val sets = (setsStr.toIntOrNull() ?: 3).coerceIn(1, 20)
                        if (trackingMode.isTimed) {
                            val sec = (GeminiTextSync.parseDurationInput(durationStr) ?: 45).coerceIn(5, 3600)
                            onAdd(clean, sets, null, null, sec, 0, trackingMode)
                        } else {
                            val rMin = (repsMinStr.toIntOrNull() ?: 8).coerceIn(1, 200)
                            val rMax = (repsMaxStr.toIntOrNull() ?: rMin).coerceIn(rMin, 200)
                            onAdd(clean, sets, rMin, rMax, null, 0, trackingMode)
                        }
                    }
                },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White)
            ) {
                Text("Add", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSub)
            }
        }
    )
}

fun formatMmSs(totalSec: Long): String {
    val safe = max(0L, totalSec)
    val mins = safe / 60L
    val secs = safe % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
