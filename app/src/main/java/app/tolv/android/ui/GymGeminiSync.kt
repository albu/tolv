package app.tolv.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tolv.android.ExerciseTrackingMode
import app.tolv.android.GeminiTextSync
import app.tolv.android.GymRoutine
import app.tolv.android.ImportRoutineRequest
import app.tolv.android.ParsedRoutineExercise

fun copyTextToClipboard(context: Context, label: String, text: String, toastMsg: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
}

fun readClipboardText(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

private data class EditableParsedRoutine(
    val key: Int,
    val name: String,
    val description: String?,
    val matchedRoutineId: Long?,
    val updateExisting: Boolean,
    val exercises: List<ParsedRoutineExercise>
)

@Composable
fun GeminiImportSheet(
    routines: List<GymRoutine>,
    onImportRoutines: (List<ImportRoutineRequest>) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val context = LocalContext.current
    var pastedText by remember { mutableStateOf("") }

    val rawParsed = remember(pastedText) {
        GeminiTextSync.parseRoutinesText(pastedText)
    }

    var editableDrafts by remember { mutableStateOf<List<EditableParsedRoutine>>(emptyList()) }

    LaunchedEffect(rawParsed, routines) {
        editableDrafts = rawParsed.mapIndexed { idx, parsed ->
            val match = routines.firstOrNull {
                it.name.trim().equals(parsed.name.trim(), ignoreCase = true)
            }
            EditableParsedRoutine(
                key = idx,
                name = parsed.name,
                description = parsed.description,
                matchedRoutineId = match?.id,
                updateExisting = match != null,
                exercises = parsed.exercises
            )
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
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMain)
                        }
                        Text(
                            text = "Import Routine",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextMain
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
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Card 1: Paste & Import
                TolvCard {
                    CardHeader(title = "Paste & Import", icon = "✨")

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val clip = readClipboardText(context)
                                if (!clip.isNullOrBlank()) {
                                    pastedText = clip
                                } else {
                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = AccentBlueSubtle,
                                contentColor = AccentBlue
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Paste", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        if (pastedText.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { pastedText = "" },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BorderColor)
                            ) {
                                Text("Clear", fontSize = 12.sp, color = TextSub)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = pastedText,
                        onValueChange = { pastedText = it },
                        placeholder = {
                            Text(
                                text = "Paste Gemini's routine reply here...",
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextMain
                        )
                    )

                    if (pastedText.isNotBlank() && editableDrafts.isEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = AccentAmberSubtle,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No exercises detected yet. Make sure exercises are lines like:\n- Bench Press | 4x6-8 | 80kg",
                                fontSize = 11.sp,
                                color = AccentAmber,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (editableDrafts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "PARSED PREVIEW (${editableDrafts.size} ROUTINE${if (editableDrafts.size > 1) "S" else ""})",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            editableDrafts.forEachIndexed { draftIdx, draft ->
                                val matchedRoutine = draft.matchedRoutineId?.let { id ->
                                    routines.firstOrNull { it.id == id }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = BgSubtle,
                                    border = BorderStroke(1.dp, BorderColor),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = draft.name,
                                            onValueChange = { newName ->
                                                val newMatch = routines.firstOrNull {
                                                    it.name.trim().equals(newName.trim(), ignoreCase = true)
                                                }
                                                editableDrafts = editableDrafts.mapIndexed { i, item ->
                                                    if (i == draftIdx) {
                                                        item.copy(
                                                            name = newName,
                                                            matchedRoutineId = newMatch?.id,
                                                            updateExisting = newMatch != null
                                                        )
                                                    } else item
                                                }
                                            },
                                            label = { Text("Routine Name", fontSize = 11.sp) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            textStyle = LocalTextStyle.current.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextMain
                                            )
                                        )

                                        if (matchedRoutine != null) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                FilterChip(
                                                    selected = draft.updateExisting,
                                                    onClick = {
                                                        editableDrafts = editableDrafts.mapIndexed { i, item ->
                                                            if (i == draftIdx) item.copy(updateExisting = true) else item
                                                        }
                                                    },
                                                    label = {
                                                        Text(
                                                            "Update \"${matchedRoutine.name}\" (v${matchedRoutine.revision + 1})",
                                                            fontSize = 11.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = AccentAmberSubtle,
                                                        selectedLabelColor = AccentAmber
                                                    )
                                                )
                                                FilterChip(
                                                    selected = !draft.updateExisting,
                                                    onClick = {
                                                        editableDrafts = editableDrafts.mapIndexed { i, item ->
                                                            if (i == draftIdx) item.copy(updateExisting = false) else item
                                                        }
                                                    },
                                                    label = { Text("Save as New", fontSize = 11.sp) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = AccentGreenSubtle,
                                                        selectedLabelColor = AccentGreen
                                                    )
                                                )
                                            }
                                        }

                                        if (!draft.description.isNullOrBlank()) {
                                            Text(
                                                text = draft.description,
                                                fontSize = 11.sp,
                                                color = TextSub
                                            )
                                        }

                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            draft.exercises.forEachIndexed { exIdx, ex ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        val target = GeminiTextSync.formatTargetSummary(
                                                            ex.targetSets,
                                                            ex.targetRepsMin,
                                                            ex.targetRepsMax,
                                                            ex.targetDurationSec
                                                        )
                                                        val weightBadge = if (ex.targetWeightKg != null && ex.trackingMode.usesWeight) {
                                                            " @ ${GeminiTextSync.formatWeightKg(ex.targetWeightKg)}kg"
                                                        } else {
                                                            ""
                                                        }
                                                        val bwBadge = if (ex.trackingMode == ExerciseTrackingMode.BODYWEIGHT_REPS) {
                                                            " · BW"
                                                        } else {
                                                            ""
                                                        }
                                                        Text(
                                                            text = "${exIdx + 1}. ${ex.name} · $target$weightBadge$bwBadge",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = TextMain
                                                        )
                                                        if (ex.alternatives.isNotEmpty()) {
                                                            val altSummary = ex.alternatives.joinToString(" / ") { alt ->
                                                                val altTarget = GeminiTextSync.formatTargetSummary(
                                                                    alt.targetSets,
                                                                    alt.targetRepsMin,
                                                                    alt.targetRepsMax,
                                                                    alt.targetDurationSec
                                                                )
                                                                val altWeight = if (alt.targetWeightKg != null && alt.trackingMode.usesWeight) {
                                                                    " @ ${GeminiTextSync.formatWeightKg(alt.targetWeightKg)}kg"
                                                                } else ""
                                                                val altBw = if (alt.trackingMode == ExerciseTrackingMode.BODYWEIGHT_REPS) " · BW" else ""
                                                                "${alt.name} · $altTarget$altWeight$altBw"
                                                            }
                                                            Text(
                                                                text = "⇄ Rotates with: $altSummary",
                                                                fontSize = 11.sp,
                                                                color = AccentIndigo
                                                            )
                                                        }
                                                        if (!ex.notes.isNullOrBlank()) {
                                                            Text(
                                                                text = ex.notes,
                                                                fontSize = 10.sp,
                                                                color = TextSub
                                                            )
                                                        }
                                                    }
                                                    if (draft.exercises.size > 1) {
                                                        IconButton(
                                                            onClick = {
                                                                editableDrafts = editableDrafts.mapIndexed { i, item ->
                                                                    if (i == draftIdx) {
                                                                        item.copy(
                                                                            exercises = item.exercises.filterIndexed { j, _ -> j != exIdx }
                                                                        )
                                                                    } else item
                                                                }
                                                            },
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
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Button(
                            onClick = {
                                val requests = editableDrafts
                                    .filter { it.exercises.isNotEmpty() }
                                    .map { d ->
                                        ImportRoutineRequest(
                                            name = d.name.trim().ifEmpty { "Imported Routine" },
                                            description = d.description,
                                            existingRoutineId = if (d.updateExisting) d.matchedRoutineId else null,
                                            exercises = d.exercises
                                        )
                                    }
                                if (requests.isNotEmpty()) {
                                    onImportRoutines(requests)
                                    pastedText = ""
                                    Toast.makeText(
                                        context,
                                        "Imported ${requests.size} routine${if (requests.size > 1) "s" else ""}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onDismiss()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentGreen,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Import ${editableDrafts.size} Routine${if (editableDrafts.size > 1) "s" else ""}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Card 2: Format Template
                TolvCard {
                    CardHeader(title = "Routine Template", icon = "📋")
                    Text(
                        text = "Copy this template to Gemini so it formats your routine for one-tap import.",
                        fontSize = 12.sp,
                        color = TextSub,
                        lineHeight = 17.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BgSubtle,
                        border = BorderStroke(1.dp, BorderColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = GeminiTextSync.FORMAT_TEMPLATE,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextMain,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            copyTextToClipboard(
                                context,
                                "Routine Template",
                                GeminiTextSync.buildRoutineTemplateCopyText(),
                                "Template copied"
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentIndigo,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy Template", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
