package app.tolv.android.ui

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import app.tolv.android.BiometricsInsights
import app.tolv.android.ExerciseImageLibrary
import app.tolv.android.ExerciseTrackingMode
import app.tolv.android.GeminiTextSync
import app.tolv.android.GifCameraAngle
import app.tolv.android.GifPresenterSex
import app.tolv.android.GymCustomExercise
import app.tolv.android.GymExerciseMediaHelper
import app.tolv.android.GymWorkout
import app.tolv.android.RoutineExerciseOption
import app.tolv.android.VisualMediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun rememberMediaAspectRatio(mediaPath: String?): Float? {
    var ratio by remember(mediaPath) { mutableStateOf<Float?>(null) }
    LaunchedEffect(mediaPath) {
        ratio = if (mediaPath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    val file = File(mediaPath)
                    if (!file.exists()) return@withContext null
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(mediaPath, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        opts.outWidth.toFloat() / opts.outHeight.toFloat()
                    } else {
                        null
                    }
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }
    return ratio
}

@Composable
fun ExerciseMediaBox(
    mediaPath: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    fitCenter: Boolean = false,
    adaptiveAspect: Boolean = false,
    maxTargetPx: Int = 256,
    onClick: (() -> Unit)? = null
) {
    var drawable by remember(mediaPath, maxTargetPx) { mutableStateOf<Drawable?>(null) }

    LaunchedEffect(mediaPath, maxTargetPx) {
        drawable = if (mediaPath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    val file = File(mediaPath)
                    if (!file.exists()) return@withContext null
                    val source = ImageDecoder.createSource(file)
                    ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        if (maxTargetPx > 0) {
                            val maxDim = max(info.size.width, info.size.height)
                            if (maxDim > maxTargetPx) {
                                val sample = max(1, maxDim / maxTargetPx)
                                decoder.setTargetSampleSize(sample)
                            }
                        }
                    }
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }

    DisposableEffect(drawable) {
        val anim = drawable as? AnimatedImageDrawable
        anim?.start()
        onDispose {
            anim?.stop()
        }
    }

    val clickableModifier = if (onClick != null) {
        modifier.clickable { onClick() }
    } else {
        modifier
    }

    Box(
        modifier = clickableModifier
            .clip(RoundedCornerShape(10.dp))
            .background(BgSubtle),
        contentAlignment = Alignment.Center
    ) {
        val loaded = drawable
        if (loaded != null) {
            val viewModifier = if (adaptiveAspect) {
                val w = loaded.intrinsicWidth.takeIf { it > 0 } ?: 16
                val h = loaded.intrinsicHeight.takeIf { it > 0 } ?: 9
                val ratio = (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.2f)
                Modifier.aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f)
            } else {
                Modifier.fillMaxSize()
            }
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = if (fitCenter) {
                            ImageView.ScaleType.FIT_CENTER
                        } else {
                            ImageView.ScaleType.CENTER_CROP
                        }
                        adjustViewBounds = true
                    }
                },
                update = { imgView ->
                    imgView.contentDescription = contentDescription
                    imgView.scaleType = if (fitCenter) {
                        ImageView.ScaleType.FIT_CENTER
                    } else {
                        ImageView.ScaleType.CENTER_CROP
                    }
                    imgView.setImageDrawable(loaded)
                    (loaded as? AnimatedImageDrawable)?.start()
                },
                modifier = viewModifier
            )
        } else {
            val placeholderModifier = if (adaptiveAspect) {
                Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            } else {
                Modifier
            }
            Box(
                modifier = placeholderModifier,
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.FitnessCenter,
                    contentDescription = contentDescription,
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun LibraryThumbImage(
    exerciseId: String,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var thumbPath by remember(exerciseId) { mutableStateOf<String?>(null) }

    LaunchedEffect(exerciseId) {
        thumbPath = withContext(Dispatchers.IO) {
            GymExerciseMediaHelper.getOrDownloadLibraryThumb(context, exerciseId, 0)?.absolutePath
        }
    }

    ExerciseMediaBox(
        mediaPath = thumbPath,
        contentDescription = contentDescription,
        maxTargetPx = 128,
        modifier = modifier
    )
}

/**
 * Unified dialog for viewing an exercise's image/GIF, searching the bundled library by partial name,
 * or pasting/picking a custom Nano Banana GIF/image in place.
 */
@Composable
private fun rememberExerciseVisualController(
    resetKey1: Any?,
    resetKey2: Any?,
    initialQuery: String,
    existingExercise: GymCustomExercise?,
    defaultPresenterSex: GifPresenterSex?
): ExerciseVisualController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val controller = remember(resetKey1, resetKey2, defaultPresenterSex) {
        ExerciseVisualController(
            originalPath = existingExercise?.mediaPath,
            initialMediaMime = existingExercise?.mediaMime,
            initialLibraryQuery = initialQuery,
            initialPresenterSex = defaultPresenterSex
        )
    }

    LaunchedEffect(Unit) {
        controller.libraryEntries = withContext(Dispatchers.IO) {
            ExerciseImageLibrary.getEntries(context)
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val saved = GymExerciseMediaHelper.saveImageFromUri(context, uri)
            if (saved != null) {
                controller.applyTempMedia(saved.first, saved.second, libraryEntry = null, poseIdx = 0)
            } else {
                Toast.makeText(context, "Could not load selected image/GIF", Toast.LENGTH_SHORT).show()
            }
        }
    }

    controller.launchGallery = { pickerLauncher.launch(arrayOf("image/*")) }
    controller.onSelectLibraryPose = { entry, poseIdx ->
        if (controller.downloadingEntryId == null) {
            scope.launch {
                controller.downloadingEntryId = entry.id
                val saved = withContext(Dispatchers.IO) {
                    GymExerciseMediaHelper.saveLibraryImage(context, entry.id, poseIdx)
                }
                controller.downloadingEntryId = null
                if (saved != null) {
                    controller.applyTempMedia(saved.first, saved.second, libraryEntry = entry, poseIdx = poseIdx)
                } else {
                    Toast.makeText(context, "Could not download image (check internet)", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    return controller
}

private class ExerciseVisualController(
    val originalPath: String?,
    initialMediaMime: String?,
    initialLibraryQuery: String,
    initialPresenterSex: GifPresenterSex?
) {
    var mediaPath by mutableStateOf<String?>(originalPath)
    var mediaMime by mutableStateOf(initialMediaMime)
    val newlyCreatedTempPaths = mutableStateListOf<String>()

    var libraryEntries by mutableStateOf<List<ExerciseImageLibrary.LibraryExercise>>(emptyList())
    var libraryQuery by mutableStateOf(initialLibraryQuery)
    var selectedLibraryEntry by mutableStateOf<ExerciseImageLibrary.LibraryExercise?>(null)
    var selectedPoseIndex by mutableIntStateOf(0)
    var downloadingEntryId by mutableStateOf<String?>(null)
    var gifCameraAngle by mutableStateOf<GifCameraAngle?>(null)
    var gifPresenterSex by mutableStateOf(initialPresenterSex)
    var mediaFormatOverride by mutableStateOf<VisualMediaFormat?>(null)

    var launchGallery: () -> Unit = {}
    var onSelectLibraryPose: (ExerciseImageLibrary.LibraryExercise, Int) -> Unit = { _, _ -> }

    fun applyTempMedia(
        path: String,
        mime: String?,
        libraryEntry: ExerciseImageLibrary.LibraryExercise?,
        poseIdx: Int
    ) {
        newlyCreatedTempPaths.add(path)
        mediaPath = path
        mediaMime = mime
        selectedLibraryEntry = libraryEntry
        selectedPoseIndex = poseIdx
    }

    fun clearMedia() {
        mediaPath = null
        mediaMime = null
        selectedLibraryEntry = null
        selectedPoseIndex = 0
    }

    fun cleanupDiscardedTemps() {
        for (p in newlyCreatedTempPaths) {
            if (p != originalPath) {
                GymExerciseMediaHelper.deleteMediaFile(p)
            }
        }
    }

    fun cleanupUnusedTempsBeforeSave() {
        for (p in newlyCreatedTempPaths) {
            if (p != mediaPath && p != originalPath) {
                GymExerciseMediaHelper.deleteMediaFile(p)
            }
        }
    }
}

@Composable
private fun ExerciseVisualControlsBlock(
    exerciseName: String,
    cuesForPrompt: String?,
    controller: ExerciseVisualController,
    isTimed: Boolean? = null,
    usesWeight: Boolean? = null
) {
    val context = LocalContext.current

    if (!controller.mediaPath.isNullOrBlank()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            ExerciseMediaBox(
                mediaPath = controller.mediaPath,
                contentDescription = exerciseName,
                fitCenter = true,
                adaptiveAspect = true,
                maxTargetPx = 1080,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val currentLibEntry = controller.selectedLibraryEntry
                if (currentLibEntry != null) {
                    FilledTonalButton(
                        onClick = {
                            controller.onSelectLibraryPose(currentLibEntry, 1 - controller.selectedPoseIndex)
                        },
                        enabled = controller.downloadingEntryId == null,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AccentIndigoSubtle,
                            contentColor = AccentIndigo
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text(
                            "Pose ${controller.selectedPoseIndex + 1}/2",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                FilledTonalButton(
                    onClick = { controller.clearMedia() },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = AccentRedSubtle,
                        contentColor = AccentRed
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Remove", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgSubtle,
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.FitnessCenter,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Pick from library below, paste image, or open Gallery",
                    fontSize = 11.sp,
                    color = TextSub,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalButton(
            onClick = {
                val saved = GymExerciseMediaHelper.saveImageFromClipboard(context)
                if (saved != null) {
                    controller.applyTempMedia(saved.first, saved.second, libraryEntry = null, poseIdx = 0)
                    Toast.makeText(context, "Image pasted", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        context,
                        "No image/GIF in clipboard — copy image or use Gallery",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = AccentIndigoSubtle,
                contentColor = AccentIndigo
            ),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Paste Image", fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
            onClick = { controller.launchGallery() },
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, BorderColor),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(15.dp), tint = TextMain)
            Spacer(modifier = Modifier.width(4.dp))
            Text("Gallery", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GifPromptOptionPill(
            label = "Side",
            selected = controller.gifCameraAngle == GifCameraAngle.SIDE,
            onClick = {
                controller.gifCameraAngle =
                    if (controller.gifCameraAngle == GifCameraAngle.SIDE) null else GifCameraAngle.SIDE
            },
            modifier = Modifier.weight(1f)
        )
        GifPromptOptionPill(
            label = "Front",
            selected = controller.gifCameraAngle == GifCameraAngle.FRONT,
            onClick = {
                controller.gifCameraAngle =
                    if (controller.gifCameraAngle == GifCameraAngle.FRONT) null else GifCameraAngle.FRONT
            },
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(18.dp)
                .background(BorderColor)
        )
        GifPromptOptionPill(
            label = "Male",
            selected = controller.gifPresenterSex == GifPresenterSex.MALE,
            onClick = {
                controller.gifPresenterSex =
                    if (controller.gifPresenterSex == GifPresenterSex.MALE) null else GifPresenterSex.MALE
            },
            modifier = Modifier.weight(1f)
        )
        GifPromptOptionPill(
            label = "Female",
            selected = controller.gifPresenterSex == GifPresenterSex.FEMALE,
            onClick = {
                controller.gifPresenterSex =
                    if (controller.gifPresenterSex == GifPresenterSex.FEMALE) null else GifPresenterSex.FEMALE
            },
            modifier = Modifier.weight(1f)
        )
    }

    val recommendedFormat = GeminiTextSync.recommendVisualMediaFormat(exerciseName, cuesForPrompt)
    val effectiveFormat = controller.mediaFormatOverride ?: recommendedFormat
    val isPhoto = effectiveFormat == VisualMediaFormat.PHOTO

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GifPromptOptionPill(
            label = "GIF",
            selected = !isPhoto,
            onClick = { controller.mediaFormatOverride = VisualMediaFormat.GIF },
            modifier = Modifier.width(46.dp)
        )
        GifPromptOptionPill(
            label = "Photo",
            selected = isPhoto,
            onClick = { controller.mediaFormatOverride = VisualMediaFormat.PHOTO },
            modifier = Modifier.width(56.dp)
        )
        FilledTonalButton(
            onClick = {
                val prompt = GeminiTextSync.buildExerciseGifPrompt(
                    exerciseName = exerciseName.ifBlank { "Gym Exercise" },
                    cues = cuesForPrompt?.takeIf { it.isNotBlank() },
                    cameraAngle = controller.gifCameraAngle,
                    presenterSex = controller.gifPresenterSex,
                    isTimed = isTimed,
                    usesWeight = usesWeight,
                    mediaFormat = effectiveFormat
                )
                copyTextToClipboard(
                    context,
                    if (isPhoto) "Exercise Photo Prompt" else "Exercise GIF Prompt",
                    prompt,
                    if (isPhoto) "Photo prompt copied for Gemini" else "GIF prompt copied for Gemini"
                )
            },
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = AccentBlueSubtle,
                contentColor = AccentBlue
            ),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isPhoto) "Copy Photo Prompt" else "Copy GIF Prompt",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun ExerciseLibrarySearchBlock(
    controller: ExerciseVisualController,
    limit: Int = 8
) {
    val libraryMatches = remember(controller.libraryEntries, controller.libraryQuery, limit) {
        ExerciseImageLibrary.search(controller.libraryEntries, controller.libraryQuery, limit = limit)
    }

    OutlinedTextField(
        value = controller.libraryQuery,
        onValueChange = { controller.libraryQuery = it },
        singleLine = true,
        label = { Text("Search library images", fontSize = 12.sp) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        },
        trailingIcon = {
            if (controller.libraryQuery.isNotEmpty()) {
                IconButton(
                    onClick = { controller.libraryQuery = "" },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth()
    )

    if (libraryMatches.isEmpty()) {
        Text(
            text = "No close matches — try shorter keywords (e.g. bench, squat, row)",
            fontSize = 11.sp,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    } else {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgSubtle,
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                libraryMatches.forEachIndexed { idx, match ->
                    val isSelected = controller.selectedLibraryEntry?.id == match.exercise.id
                    val isDownloading = controller.downloadingEntryId == match.exercise.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isSelected) AccentIndigoSubtle.copy(alpha = 0.55f)
                                else Color.Transparent
                            )
                            .clickable(enabled = controller.downloadingEntryId == null) {
                                controller.onSelectLibraryPose(match.exercise, 0)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LibraryThumbImage(
                            exerciseId = match.exercise.id,
                            contentDescription = match.exercise.name,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = match.exercise.name,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = TextMain,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isDownloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = AccentIndigo
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isSelected) AccentIndigo.copy(alpha = 0.16f) else BgCard,
                                border = BorderStroke(1.dp, BorderColor)
                            ) {
                                Text(
                                    text = "${(match.score * 100).roundToInt()}%",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) AccentIndigo else TextSub,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (idx < libraryMatches.lastIndex) {
                        HorizontalDivider(
                            color = BorderColor.copy(alpha = 0.6f),
                            thickness = 0.5.dp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Unified dialog for viewing an exercise's image/GIF, searching the bundled library by partial name,
 * or pasting/picking a custom Nano Banana GIF/image in place.
 */
@Composable
fun ExerciseMediaDialog(
    exerciseName: String,
    existingExercise: GymCustomExercise?,
    routineCues: String? = null,
    defaultPresenterSex: GifPresenterSex? = null,
    isTimed: Boolean? = null,
    usesWeight: Boolean? = null,
    onDismiss: () -> Unit,
    onSave: (existingId: Long?, name: String, mediaPath: String?, mediaMime: String?, notes: String?) -> Unit
) {
    var notes by remember(exerciseName, existingExercise?.id) {
        mutableStateOf(existingExercise?.notes ?: "")
    }
    val controller = rememberExerciseVisualController(
        resetKey1 = exerciseName,
        resetKey2 = existingExercise?.id,
        initialQuery = exerciseName,
        existingExercise = existingExercise,
        defaultPresenterSex = defaultPresenterSex
    )

    fun handleCancel() {
        controller.cleanupDiscardedTemps()
        onDismiss()
    }

    Dialog(onDismissRequest = { handleCancel() }) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = exerciseName,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { handleCancel() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSub)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val effectiveCues = notes.trim().ifBlank { routineCues?.trim().orEmpty() }
                    ExerciseVisualControlsBlock(
                        exerciseName = exerciseName,
                        cuesForPrompt = effectiveCues,
                        controller = controller,
                        isTimed = isTimed,
                        usesWeight = usesWeight
                    )
                    ExerciseLibrarySearchBlock(controller = controller, limit = 8)

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Form cue / note (optional)", fontSize = 12.sp) },
                        placeholder = { Text("e.g., 30-deg bench, pause 1s", fontSize = 12.sp) },
                        minLines = 2,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { handleCancel() }) {
                        Text("Cancel", color = TextSub)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            controller.cleanupUnusedTempsBeforeSave()
                            onSave(
                                existingExercise?.id,
                                exerciseName.trim(),
                                controller.mediaPath,
                                controller.mediaMime,
                                notes.trim().takeIf { it.isNotEmpty() }
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Unified single-exercise + visual GIF editor opened when tapping any exercise card on
 * [RoutineDetailScreen] or adding a new exercise to a routine.
 */
@Composable
fun RoutineExerciseEditorDialog(
    initialOption: RoutineExerciseOption?,
    existingMedia: GymCustomExercise?,
    defaultPresenterSex: GifPresenterSex? = null,
    canDelete: Boolean,
    onOpenHistory: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (
        updatedOption: RoutineExerciseOption,
        mediaChanged: Boolean,
        existingMediaId: Long?,
        mediaPath: String?,
        mediaMime: String?
    ) -> Unit
) {
    var name by remember(initialOption) { mutableStateOf(initialOption?.name ?: "") }
    var setsStr by remember(initialOption) { mutableStateOf((initialOption?.targetSets ?: 3).toString()) }
    var trackingMode by remember(initialOption) {
        mutableStateOf(initialOption?.trackingMode ?: ExerciseTrackingMode.WEIGHT_REPS)
    }
    var repsMinStr by remember(initialOption) {
        mutableStateOf((initialOption?.targetRepsMin ?: 8).toString())
    }
    var repsMaxStr by remember(initialOption) {
        mutableStateOf((initialOption?.targetRepsMax ?: initialOption?.targetRepsMin ?: 12).toString())
    }
    var durationStr by remember(initialOption) {
        mutableStateOf(initialOption?.targetDurationSec?.let { GeminiTextSync.formatCompactDuration(it) } ?: "45s")
    }
    var weightStr by remember(initialOption) {
        mutableStateOf(GeminiTextSync.formatWeightKg(initialOption?.targetWeightKg))
    }
    var notes by remember(initialOption, existingMedia?.id) {
        mutableStateOf(initialOption?.notes ?: existingMedia?.notes ?: "")
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showVisualPicker by remember { mutableStateOf(false) }
    var prePickerPath by remember { mutableStateOf<String?>(null) }
    var prePickerMime by remember { mutableStateOf<String?>(null) }

    val controller = rememberExerciseVisualController(
        resetKey1 = initialOption,
        resetKey2 = existingMedia?.id,
        initialQuery = initialOption?.name ?: "",
        existingExercise = existingMedia,
        defaultPresenterSex = defaultPresenterSex
    )

    fun openVisualPicker() {
        prePickerPath = controller.mediaPath
        prePickerMime = controller.mediaMime
        if (controller.libraryQuery.isBlank() && name.isNotBlank()) {
            controller.libraryQuery = name.trim()
        }
        showVisualPicker = true
    }

    fun cancelVisualPicker() {
        controller.mediaPath = prePickerPath
        controller.mediaMime = prePickerMime
        controller.selectedLibraryEntry = null
        controller.selectedPoseIndex = 0
        showVisualPicker = false
    }

    fun handleCancel() {
        controller.cleanupDiscardedTemps()
        onDismiss()
    }

    Dialog(onDismissRequest = { handleCancel() }) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 720.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (initialOption == null) "Add Exercise" else "Edit Exercise",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onOpenHistory != null && initialOption != null) {
                            IconButton(
                                onClick = onOpenHistory,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.History, contentDescription = "Exercise history", tint = TextSub)
                            }
                        }
                        IconButton(
                            onClick = { handleCancel() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSub)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!controller.mediaPath.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openVisualPicker() }
                        ) {
                            ExerciseMediaBox(
                                mediaPath = controller.mediaPath,
                                contentDescription = name.ifBlank { "Exercise visual" },
                                fitCenter = true,
                                adaptiveAspect = true,
                                maxTargetPx = 1080,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 280.dp)
                            )
                            FilledTonalButton(
                                onClick = { openVisualPicker() },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AccentIndigoSubtle,
                                    contentColor = AccentIndigo
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .height(28.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit GIF", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Surface(
                            onClick = { openVisualPicker() },
                            shape = RoundedCornerShape(12.dp),
                            color = BgSubtle,
                            border = BorderStroke(1.dp, BorderColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FitnessCenter,
                                        contentDescription = null,
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "No visual attached",
                                        fontSize = 12.sp,
                                        color = TextSub
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { openVisualPicker() },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = AccentIndigoSubtle,
                                        contentColor = AccentIndigo
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Text("Add GIF", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Exercise Name", fontSize = 12.sp) },
                        placeholder = { Text("e.g., Dumbbell Lunges", fontSize = 12.sp) },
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
                            selected = trackingMode.isTimed,
                            onClick = {
                                if (!trackingMode.isTimed) {
                                    trackingMode = ExerciseTrackingMode.TIME_ONLY
                                }
                            },
                            label = { Text("Timed", fontSize = 11.sp) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = setsStr,
                            onValueChange = { setsStr = it },
                            label = { Text("Sets", fontSize = 11.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(0.8f)
                        )
                        if (trackingMode.isTimed) {
                            OutlinedTextField(
                                value = durationStr,
                                onValueChange = { durationStr = it },
                                label = { Text("Time", fontSize = 11.sp) },
                                placeholder = { Text("45s", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                        } else {
                            OutlinedTextField(
                                value = repsMinStr,
                                onValueChange = { repsMinStr = it },
                                label = { Text("Min", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(0.9f)
                            )
                            OutlinedTextField(
                                value = repsMaxStr,
                                onValueChange = { repsMaxStr = it },
                                label = { Text("Max", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(0.9f)
                            )
                        }
                        if (trackingMode.usesWeight) {
                            OutlinedTextField(
                                value = weightStr,
                                onValueChange = { weightStr = it },
                                label = { Text("kg", fontSize = 11.sp) },
                                placeholder = { Text("0", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Form cue / note (optional)", fontSize = 12.sp) },
                        placeholder = { Text("e.g., 30-deg bench, pause 1s", fontSize = 12.sp) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canDelete && onDelete != null) {
                        TextButton(onClick = { showDeleteConfirm = true }) {
                            Text("Delete", color = AccentRed, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { handleCancel() }) {
                            Text("Cancel", color = TextSub)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = {
                                val cleanName = name.trim()
                                if (cleanName.isNotEmpty()) {
                                    controller.cleanupUnusedTempsBeforeSave()
                                    val sets = (setsStr.toIntOrNull() ?: 3).coerceIn(1, 20)
                                    val parsedWeight = if (trackingMode.usesWeight) {
                                        weightStr.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
                                    } else null
                                    val cleanNotes = notes.trim().takeIf { it.isNotEmpty() }
                                    val updated = if (trackingMode.isTimed) {
                                        val sec = (GeminiTextSync.parseDurationInput(durationStr) ?: 45).coerceIn(5, 3600)
                                        RoutineExerciseOption(
                                            name = cleanName,
                                            targetSets = sets,
                                            targetRepsMin = null,
                                            targetRepsMax = null,
                                            targetDurationSec = sec,
                                            restSeconds = initialOption?.restSeconds ?: 0,
                                            notes = cleanNotes,
                                            trackingMode = trackingMode,
                                            targetWeightKg = parsedWeight
                                        )
                                    } else {
                                        val rMin = (repsMinStr.toIntOrNull() ?: 8).coerceIn(1, 200)
                                        val rMax = (repsMaxStr.toIntOrNull() ?: rMin).coerceIn(1, 200)
                                        RoutineExerciseOption(
                                            name = cleanName,
                                            targetSets = sets,
                                            targetRepsMin = minOf(rMin, rMax),
                                            targetRepsMax = maxOf(rMin, rMax),
                                            targetDurationSec = null,
                                            restSeconds = initialOption?.restSeconds ?: 0,
                                            notes = cleanNotes,
                                            trackingMode = trackingMode,
                                            targetWeightKg = parsedWeight
                                        )
                                    }
                                    val mediaChanged = (controller.mediaPath != controller.originalPath) ||
                                        (controller.mediaMime != existingMedia?.mediaMime) ||
                                        (cleanName != initialOption?.name && !controller.mediaPath.isNullOrBlank())
                                    val matchedMediaId = existingMedia?.takeIf {
                                        it.normalizedName == cleanName.lowercase()
                                    }?.id
                                    onSave(
                                        updated,
                                        mediaChanged,
                                        matchedMediaId,
                                        controller.mediaPath,
                                        controller.mediaMime
                                    )
                                }
                            },
                            enabled = name.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Save", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showVisualPicker) {
        Dialog(onDismissRequest = { cancelVisualPicker() }) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = BgCard,
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 700.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Exercise Visual",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextMain,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { cancelVisualPicker() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSub)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExerciseVisualControlsBlock(
                            exerciseName = name.trim(),
                            cuesForPrompt = notes.trim(),
                            controller = controller,
                            isTimed = trackingMode.isTimed,
                            usesWeight = trackingMode.usesWeight
                        )
                        ExerciseLibrarySearchBlock(controller = controller, limit = 8)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { cancelVisualPicker() }) {
                            Text("Cancel", color = TextSub)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { showVisualPicker = false },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Done", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = BgCard,
            title = { Text("Remove Exercise?", fontWeight = FontWeight.Bold, color = TextMain) },
            text = {
                Text(
                    "Remove \"${name.trim().ifEmpty { "this exercise" }}\" from the routine?",
                    fontSize = 13.sp,
                    color = TextSub
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        controller.cleanupDiscardedTemps()
                        onDelete?.invoke()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = Color.White)
                ) {
                    Text("Remove", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = TextSub)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseHistoryBottomSheet(
    exerciseName: String,
    customExercise: GymCustomExercise?,
    completedWorkouts: List<GymWorkout>,
    onDismiss: () -> Unit
) {
    val entries = remember(exerciseName, completedWorkouts) {
        BiometricsInsights.computeExerciseHistory(exerciseName, completedWorkouts)
    }
    val zoneId = remember { ZoneId.systemDefault() }
    val dateFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US) }

    val latestE1rm = entries.firstOrNull { it.bestE1rmKg != null }?.bestE1rmKg
    val earliestE1rm = entries.lastOrNull { it.bestE1rmKg != null }?.bestE1rmKg
    val e1rmDelta = if (latestE1rm != null && earliestE1rm != null && entries.count { it.bestE1rmKg != null } >= 2) {
        latestE1rm - earliestE1rm
    } else null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BgCard,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExerciseMediaBox(
                    mediaPath = customExercise?.mediaPath,
                    contentDescription = exerciseName,
                    maxTargetPx = 192,
                    modifier = Modifier.size(44.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = exerciseName,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextMain,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${entries.size} logged session${if (entries.size == 1) "" else "s"}",
                        fontSize = 12.sp,
                        color = TextSub
                    )
                }
                if (latestE1rm != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = AccentBlueSubtle
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = "e1RM ${GeminiTextSync.formatWeightKg(latestE1rm)}kg",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentBlue
                            )
                            if (e1rmDelta != null) {
                                Text(
                                    text = String.format(Locale.US, "%+.1f kg", e1rmDelta),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (e1rmDelta >= 0.0) AccentGreen else AccentAmber
                                )
                            }
                        }
                    }
                }
            }

            if (entries.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSubtle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No completed sessions yet",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextMain
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Complete sets for this exercise in a workout to track weights, reps, e1RM, and HR here.",
                            fontSize = 12.sp,
                            color = TextSub,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    entries.forEach { entry ->
                        val dateStr = Instant.ofEpochMilli(entry.finishedAt).atZone(zoneId).format(dateFmt)
                        val setsStr = entry.completedSets.joinToString(", ") { s ->
                            val w = GeminiTextSync.formatWeightKg(s.weightKg)
                            when {
                                s.durationSec != null && s.durationSec > 0 -> {
                                    val d = GeminiTextSync.formatCompactDuration(s.durationSec)
                                    if (w.isNotEmpty()) "${w}×$d" else d
                                }
                                w.isNotEmpty() && s.reps != null -> "${w}×${s.reps}"
                                s.reps != null -> "BW×${s.reps}"
                                else -> "✓"
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgSubtle,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$dateStr · ${entry.workoutName}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextMain,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (entry.peakHrBpm != null) {
                                        Text(
                                            text = "♥ ${entry.peakHrBpm} bpm",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AccentRed
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = setsStr,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AccentBlue,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    val metaStr = when {
                                        entry.bestE1rmKg != null -> "e1RM ${GeminiTextSync.formatWeightKg(entry.bestE1rmKg)}kg"
                                        entry.totalVolumeKg > 0.0 -> "${entry.totalVolumeKg.roundToInt()} kg vol"
                                        else -> "${entry.completedSets.size} sets"
                                    }
                                    Text(
                                        text = metaStr,
                                        fontSize = 11.sp,
                                        color = TextSub,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
fun ExerciseMediaPreviewDialog(
    exerciseName: String,
    mediaPath: String,
    cues: String?,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 760.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = exerciseName,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSub)
                    }
                }

                ExerciseMediaBox(
                    mediaPath = mediaPath,
                    contentDescription = exerciseName,
                    fitCenter = true,
                    adaptiveAspect = true,
                    maxTargetPx = 1080,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                )

                if (!cues.isNullOrBlank()) {
                    Text(
                        text = cues.trim(),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = TextSub,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onEdit,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AccentIndigoSubtle,
                            contentColor = AccentIndigo
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Change Visual", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = TextSub)
                    }
                }
            }
        }
    }
}

@Composable
fun AssignSharedMediaDialog(
    mediaPath: String,
    suggestedNames: List<String>,
    onAssign: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val cleanQuery = query.trim()
    val filteredNames = remember(suggestedNames, cleanQuery) {
        if (cleanQuery.isEmpty()) suggestedNames
        else suggestedNames.filter { it.contains(cleanQuery, ignoreCase = true) }
    }
    val hasExactMatch = cleanQuery.isNotEmpty() &&
        suggestedNames.any { it.trim().equals(cleanQuery, ignoreCase = true) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Attach Visual to Exercise",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSub)
                    }
                }

                ExerciseMediaBox(
                    mediaPath = mediaPath,
                    contentDescription = "Shared Exercise Visual",
                    fitCenter = true,
                    adaptiveAspect = true,
                    maxTargetPx = 1080,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                )

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("Search or type exercise name", fontSize = 12.sp) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { query = "" },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (cleanQuery.isNotEmpty() && !hasExactMatch) {
                    FilledTonalButton(
                        onClick = { onAssign(cleanQuery) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AccentGreenSubtle,
                            contentColor = AccentGreen
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Attach to \"$cleanQuery\"",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (filteredNames.isEmpty()) {
                        Text(
                            text = if (suggestedNames.isEmpty()) {
                                "Type an exercise name above to attach this GIF/image."
                            } else {
                                "No routine exercises match \"$cleanQuery\"."
                            },
                            fontSize = 12.sp,
                            color = TextMuted,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgSubtle,
                            border = BorderStroke(1.dp, BorderColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                filteredNames.forEachIndexed { idx, name ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onAssign(name) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextMain,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "Attach",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AccentBlue
                                        )
                                    }
                                    if (idx < filteredNames.lastIndex) {
                                        HorizontalDivider(
                                            color = BorderColor.copy(alpha = 0.6f),
                                            thickness = 0.5.dp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSub)
                    }
                }
            }
        }
    }
}

@Composable
private fun GifPromptOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) AccentBlueSubtle else BgSubtle,
        border = BorderStroke(1.dp, if (selected) AccentBlue else BorderColor),
        modifier = modifier.height(30.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) AccentBlue else TextSub,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
