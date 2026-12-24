package app.tolv.android.ui

import android.graphics.Paint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tolv.android.HeartRatePoint
import app.tolv.android.HeartRateZones
import app.tolv.android.WorkoutAnalysis
import app.tolv.android.WorkoutSessionItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class WorkoutInputMode {
    RECENT_SESSIONS,
    CUSTOM_TIMEFRAME
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutScreen(
    recentWorkouts: List<WorkoutSessionItem>,
    selectedWorkoutId: String?,
    analysis: WorkoutAnalysis?,
    comparisonAnalysis: WorkoutAnalysis?,
    isAnalyzing: Boolean,
    onSelectWorkout: (WorkoutSessionItem) -> Unit,
    onSelectComparison: (WorkoutSessionItem) -> Unit,
    onAnalyzeCustom: (title: String, exerciseType: Int, startTime: Instant, endTime: Instant) -> Unit,
    onRefresh: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    var inputMode by remember { mutableStateOf(WorkoutInputMode.RECENT_SESSIONS) }

    Scaffold(
        containerColor = BgBase,
        topBar = {
            Surface(
                color = BgBase,
                modifier = Modifier.statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Workout Lab",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp,
                            color = TextMain
                        )
                        Text(
                            text = if (isAnalyzing) "Analyzing Telemetry..." else "Physiological & Interval Analytics",
                            fontSize = 12.sp,
                            color = if (isAnalyzing) AccentAmber else TextSub,
                            fontWeight = if (isAnalyzing) FontWeight.Bold else FontWeight.Normal
                        )
                    }

                    FilledTonalButton(
                        onClick = onRefresh,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AccentBlueSubtle,
                            contentColor = AccentBlue
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Sync", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        bottomBar = bottomBar
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Mode Selector Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = inputMode == WorkoutInputMode.RECENT_SESSIONS,
                    onClick = { inputMode = WorkoutInputMode.RECENT_SESSIONS },
                    label = { Text("Recent Detected Sessions", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentBlueSubtle,
                        selectedLabelColor = AccentBlue
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (inputMode == WorkoutInputMode.RECENT_SESSIONS) AccentBlue else BorderColor
                    )
                )

                FilterChip(
                    selected = inputMode == WorkoutInputMode.CUSTOM_TIMEFRAME,
                    onClick = { inputMode = WorkoutInputMode.CUSTOM_TIMEFRAME },
                    label = { Text("Custom Timeframe", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentPurpleSubtle,
                        selectedLabelColor = AccentPurple
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (inputMode == WorkoutInputMode.CUSTOM_TIMEFRAME) AccentPurple else BorderColor
                    )
                )
            }

            // 2. Selection UI
            when (inputMode) {
                WorkoutInputMode.RECENT_SESSIONS -> {
                    if (recentWorkouts.isEmpty()) {
                        TolvCard {
                            Text(
                                text = "No workouts detected in the past 60 days. You can use 'Custom Timeframe' to analyze any past interval.",
                                fontSize = 13.sp,
                                color = TextSub
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "SELECT WORKOUT TO ANALYZE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextMuted,
                                letterSpacing = 0.5.sp
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                recentWorkouts.forEach { item ->
                                    val isSelected = (selectedWorkoutId == item.id) || (analysis?.id?.contains(item.id) == true)
                                    WorkoutSessionChip(
                                        item = item,
                                        isSelected = isSelected,
                                        onClick = { onSelectWorkout(item) }
                                    )
                                }
                            }
                        }
                    }
                }
                WorkoutInputMode.CUSTOM_TIMEFRAME -> {
                    CustomTimeframeAnalyzerCard(onAnalyzeCustom = onAnalyzeCustom)
                }
            }

            // 3. Weekly Training Volume & Cadence Card
            WeeklyTrainingVolumeCard(recentWorkouts = recentWorkouts)

            // 4. Loading State & Deep Analysis
            if (isAnalyzing) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = AccentBlue, strokeWidth = 3.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Extracting second-by-second telemetry...", fontSize = 13.sp, color = TextSub)
                    }
                }
            } else if (analysis != null) {
                // 5. Session Highlights Card
                WorkoutSessionHighlightsCard(analysis = analysis)

                // 6. Interactive Heart Rate Curve
                WorkoutHeartRateCurveCard(analysis = analysis)

                // 7. Heart Rate Recovery (HRR) Card
                analysis.recovery?.let { recovery ->
                    WorkoutRecoveryCard(recovery = recovery)
                }

                // 8. Zone Distribution Card
                WorkoutZonesCard(zones = analysis.zones)

                // 9. Dynamic Side-by-Side Session Comparison
                WorkoutDynamicComparisonCard(
                    current = analysis,
                    comparison = comparisonAnalysis,
                    recentWorkouts = recentWorkouts,
                    onSelectComparison = onSelectComparison
                )
            } else {
                TolvCard {
                    Text(
                        text = "Select a workout or custom timeframe above to extract cardiac telemetry and interval insights.",
                        fontSize = 13.sp,
                        color = TextSub
                    )
                }
            }

            // 11. Complete Workout History Log
            WorkoutHistoryLogCard(
                recentWorkouts = recentWorkouts,
                selectedWorkoutId = selectedWorkoutId,
                onSelectWorkout = onSelectWorkout
            )

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
internal fun CustomTimeframeAnalyzerCard(
    onAnalyzeCustom: (title: String, exerciseType: Int, startTime: Instant, endTime: Instant) -> Unit
) {
    var customSportTitle by remember { mutableStateOf("Gym") }
    var customExerciseType by remember { mutableStateOf(58) }
    var customDateOption by remember { mutableStateOf("Today") }
    var startHour by remember { mutableStateOf(18) }
    var startMinute by remember { mutableStateOf(30) }
    var endHour by remember { mutableStateOf(19) }
    var endMinute by remember { mutableStateOf(30) }

    TolvCard {
        Text(
            text = "Analyze Custom Timeframe",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = TextMain
        )
        Spacer(modifier = Modifier.height(10.dp))

        Text("Sport / Exercise Type:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Gym" to 58, "Running" to 56, "Bicycle" to 4, "Walking" to 53, "Elliptical" to 60, "Badminton" to 1).forEach { (name, typeCode) ->
                val isSelected = customSportTitle == name
                Surface(
                    onClick = {
                        customSportTitle = name
                        customExerciseType = typeCode
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) AccentBlueSubtle else BgSubtle,
                    border = BorderStroke(1.dp, if (isSelected) AccentBlue else BorderColor)
                ) {
                    Text(
                        text = "${getSportEmoji(name)} $name",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) AccentBlue else TextMain
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text("Time Window:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            listOf(
                "Today 18:30 – 19:30" to null,
                "Last 1 Hour" to null,
                "Yesterday 18:30 – 19:30" to null
            ).forEach { (presetLabel, _) ->
                Surface(
                    onClick = {
                        if (presetLabel.contains("Yesterday")) {
                            customDateOption = "Yesterday"
                            startHour = 18; startMinute = 30; endHour = 19; endMinute = 30
                        } else if (presetLabel == "Last 1 Hour") {
                            customDateOption = "Today"
                            val now = LocalTime.now()
                            endHour = now.hour; endMinute = now.minute
                            val prev = now.minusHours(1)
                            startHour = prev.hour; startMinute = prev.minute
                        } else {
                            customDateOption = "Today"
                            startHour = 18; startMinute = 30; endHour = 19; endMinute = 30
                        }
                    },
                    shape = RoundedCornerShape(6.dp),
                    color = BgSubtle,
                    border = BorderStroke(1.dp, BorderColor)
                ) {
                    Text(
                        text = presetLabel,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        fontSize = 11.sp,
                        color = TextSub
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "$customDateOption: ${formatTwoDigits(startHour)}:${formatTwoDigits(startMinute)} – ${formatTwoDigits(endHour)}:${formatTwoDigits(endMinute)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain
                )
                Text(
                    text = "Sport: $customSportTitle",
                    fontSize = 11.sp,
                    color = TextSub
                )
            }

            Button(
                onClick = {
                    val zone = ZoneId.systemDefault()
                    val baseDate = if (customDateOption == "Yesterday") LocalDate.now().minusDays(1) else LocalDate.now()
                    val sLocal = LocalDateTime.of(baseDate, LocalTime.of(startHour, startMinute))
                    val eLocal = LocalDateTime.of(baseDate, LocalTime.of(endHour, endMinute))
                    val sInstant = sLocal.atZone(zone).toInstant()
                    val eInstant = eLocal.atZone(zone).toInstant()
                    onAnalyzeCustom(customSportTitle, customExerciseType, sInstant, eInstant)
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentPurple)
            ) {
                Text("Analyze", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun WorkoutSessionChip(
    item: WorkoutSessionItem,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val formatter = DateTimeFormatter.ofPattern("MMM dd • HH:mm", Locale.getDefault())
    val localTimeStr = item.startTime.atZone(ZoneId.systemDefault()).format(formatter)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) AccentBlueSubtle else BgCard,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) AccentBlue else BorderColor
        ),
        shadowElevation = if (isSelected) 2.dp else 0.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(text = getSportEmoji(item.title), fontSize = 16.sp)
                Text(
                    text = item.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) AccentBlue else TextMain
                )
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (isSelected) AccentBlue.copy(alpha = 0.15f) else BgSubtle
                ) {
                    Text(
                        text = "${item.durationMinutes}m",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) AccentBlue else TextSub,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = localTimeStr,
                fontSize = 11.sp,
                color = TextSub
            )
        }
    }
}

@Composable
internal fun WorkoutSessionHighlightsCard(analysis: WorkoutAnalysis, isGuidedGym: Boolean = false) {
    val zone = ZoneId.systemDefault()
    val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    val dateFormatter = DateTimeFormatter.ofPattern("EEEE, MMM dd", Locale.getDefault())
    val sStr = analysis.startTime.atZone(zone).format(timeFormatter)
    val eStr = analysis.endTime.atZone(zone).format(timeFormatter)
    val dateStr = analysis.startTime.atZone(zone).format(dateFormatter)

    TolvCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = if (isGuidedGym) "🏋️" else getSportEmoji(analysis.sportName), fontSize = 20.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = analysis.sportName,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = TextMain
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$dateStr • $sStr – $eStr",
                    fontSize = 12.sp,
                    color = TextSub
                )
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = AccentGreenSubtle
            ) {
                Text(
                    text = if (analysis.packageName.contains("fitbit", ignoreCase = true)) "Fitbit Telemetry" else "Health Connect",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentGreen,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        val isCycling = analysis.title.contains("bicycle", ignoreCase = true) ||
                analysis.title.contains("bike", ignoreCase = true) ||
                analysis.title.contains("cycling", ignoreCase = true)

        val distLabel = when {
            isCycling -> "Ride Distance"
            analysis.title.contains("run", ignoreCase = true) -> "Run Distance"
            analysis.title.contains("walk", ignoreCase = true) ||
            analysis.title.contains("hike", ignoreCase = true) -> "Walk Distance"
            analysis.title.contains("swim", ignoreCase = true) -> "Swim Distance"
            else -> null
        }

        val vo2Label = analysis.vo2MaxUsed.roundToInt()
        val burnSubtext = if (analysis.watchCaloriesKcal != null && kotlin.math.abs(analysis.watchCaloriesKcal - analysis.totalCaloriesKcal) >= 1.0) {
            String.format(Locale.US, "%.1f kcal/min (Watch: %d)", analysis.burnRateKcalPerMin, analysis.watchCaloriesKcal.roundToInt())
        } else {
            String.format(Locale.US, "%.1f kcal/min (VO₂: %d)", analysis.burnRateKcalPerMin, vo2Label)
        }

        // 4-Box Primary Metric Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricSubBox(
                label = "Duration",
                value = "${analysis.durationMinutes} min",
                subtext = "Continuous",
                modifier = Modifier.weight(1f)
            )
            MetricSubBox(
                label = "Total Burn (VO₂: $vo2Label)",
                value = "${analysis.totalCaloriesKcal.roundToInt()} kcal",
                subtext = burnSubtext,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricSubBox(
                label = "Avg Heart Rate",
                value = "${analysis.avgHrBpm} bpm",
                subtext = "Min: ${analysis.minHrBpm} bpm",
                modifier = Modifier.weight(1f)
            )
            MetricSubBox(
                label = "Peak Heart Rate",
                value = "${analysis.peakHrBpm} bpm",
                subtext = "Session Peak",
                modifier = Modifier.weight(1f)
            )
        }

        // Secondary distance metric only for genuine distance sports
        val distanceMeters = analysis.distanceMeters
        if (!isGuidedGym && distanceMeters != null && distanceMeters > 0.0 && distLabel != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BgSubtle, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Start
            ) {
                Text(
                    text = String.format(Locale.US, "%s: %.2f km (%d m)", distLabel, distanceMeters / 1000.0, distanceMeters.roundToInt()),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSub
                )
            }
        }
    }
}

@Composable
internal fun WorkoutHeartRateCurveCard(analysis: WorkoutAnalysis) {
    val points = analysis.hrPoints
    if (points.isEmpty()) return

    var selectedIndex by remember { mutableStateOf<Int?>(null) }

    TolvCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = "Heart Rate Timeline",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain
                )
                Text(
                    text = if (selectedIndex != null && selectedIndex in points.indices) {
                        val pt = points[selectedIndex!!]
                        "At minute ${pt.minuteOffset}: ${pt.bpm} bpm"
                    } else {
                        "Touch or drag to scrub intensity"
                    },
                    fontSize = 12.sp,
                    color = if (selectedIndex != null) AccentBlue else TextSub,
                    fontWeight = if (selectedIndex != null) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = AccentAmberSubtle
            ) {
                Text(
                    text = "Peak: ${analysis.peakHrBpm} bpm",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentAmber,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Canvas Heart Rate Chart
        val minHr = (analysis.minHrBpm - 5).coerceAtLeast(60)
        val maxHr = (analysis.peakHrBpm + 5).coerceAtLeast(minHr + 20)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(points) {
                        detectTapGestures(
                            onTap = { offset ->
                                val leftMargin = 30f
                                val rightMargin = 20f
                                val plotWidth = size.width - leftMargin - rightMargin
                                val fraction = ((offset.x - leftMargin) / plotWidth).coerceIn(0f, 1f)
                                selectedIndex = (fraction * (points.size - 1)).roundToInt()
                            }
                        )
                    }
                    .pointerInput(points) {
                        detectDragGestures(
                            onDrag = { change, _ ->
                                change.consume()
                                val leftMargin = 30f
                                val rightMargin = 20f
                                val plotWidth = size.width - leftMargin - rightMargin
                                val fraction = ((change.position.x - leftMargin) / plotWidth).coerceIn(0f, 1f)
                                selectedIndex = (fraction * (points.size - 1)).roundToInt()
                            },
                            onDragEnd = { selectedIndex = null },
                            onDragCancel = { selectedIndex = null }
                        )
                    }
            ) {
                val leftMargin = 35f
                val rightMargin = 20f
                val topMargin = 15f
                val bottomMargin = 25f
                val plotWidth = size.width - leftMargin - rightMargin
                val plotHeight = size.height - topMargin - bottomMargin

                val textPaint = Paint().apply {
                    color = android.graphics.Color.parseColor("#94A3B8")
                    textSize = 9.dp.toPx()
                    isAntiAlias = true
                }

                // Horizontal Guide Lines (Min, Mid, Max)
                val midHr = (minHr + maxHr) / 2
                listOf(minHr, midHr, maxHr).forEach { gridBpm ->
                    val norm = (gridBpm - minHr).toFloat() / (maxHr - minHr)
                    val y = topMargin + (1f - norm) * plotHeight
                    drawLine(
                        color = Color(0xFFF1F5F9),
                        start = Offset(leftMargin, y),
                        end = Offset(size.width - rightMargin, y),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawContext.canvas.nativeCanvas.drawText("$gridBpm", 4f, y + 4f, textPaint)
                }

                // X & Y Coords
                val xCoords = points.mapIndexed { idx, _ ->
                    leftMargin + (idx.toFloat() / (points.size - 1).coerceAtLeast(1)) * plotWidth
                }
                val yCoords = points.map { pt ->
                    val norm = (pt.bpm - minHr).toFloat() / (maxHr - minHr)
                    topMargin + (1f - norm.coerceIn(0f, 1f)) * plotHeight
                }

                val hrPath = buildSmoothPath(xCoords, yCoords)

                // Fill Path
                val fillPath = Path().apply {
                    addPath(hrPath)
                    lineTo(xCoords.last(), topMargin + plotHeight)
                    lineTo(xCoords.first(), topMargin + plotHeight)
                    close()
                }

                // Gradient Fill
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(AccentBlue.copy(alpha = 0.25f), Color.Transparent),
                        startY = topMargin,
                        endY = topMargin + plotHeight
                    )
                )

                // Stroke
                drawPath(
                    path = hrPath,
                    color = AccentBlue,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Peak point highlight
                val peakIdx = points.indexOfFirst { it.bpm == analysis.peakHrBpm }
                if (peakIdx != -1) {
                    val px = xCoords[peakIdx]
                    val py = yCoords[peakIdx]
                    drawCircle(color = Color.White, radius = 6.dp.toPx(), center = Offset(px, py))
                    drawCircle(color = AccentAmber, radius = 4.dp.toPx(), center = Offset(px, py))
                }

                // Bottom time labels (e.g. 0m, 15m, 30m, 45m, 60m)
                val step = max(1, points.size / 4)
                for (i in points.indices step step) {
                    val label = "${points[i].minuteOffset}m"
                    val x = xCoords[i] - 10f
                    drawContext.canvas.nativeCanvas.drawText(
                        label,
                        x.coerceIn(leftMargin, size.width - rightMargin - 15f),
                        size.height - 2f,
                        textPaint
                    )
                }

                // Scrubber line
                if (selectedIndex != null && selectedIndex in points.indices) {
                    val sx = xCoords[selectedIndex!!]
                    val sy = yCoords[selectedIndex!!]
                    drawLine(
                        color = Color(0xFF64748B),
                        start = Offset(sx, topMargin),
                        end = Offset(sx, topMargin + plotHeight),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )
                    drawCircle(color = Color.White, radius = 5.dp.toPx(), center = Offset(sx, sy))
                    drawCircle(color = AccentBlue, radius = 3.5.dp.toPx(), center = Offset(sx, sy))
                }
            }
        }
    }
}

@Composable
internal fun WorkoutRecoveryCard(recovery: app.tolv.android.HeartRateRecovery) {
    val upperRating = recovery.rating.uppercase(Locale.US)
    val isStrongOrGood = upperRating.startsWith("STRONG") || upperRating.startsWith("GOOD") || upperRating.startsWith("ELITE") || upperRating.startsWith("FAST")
    val isSlow = upperRating.startsWith("SLOW")
    val isStatusOnly = upperRating.startsWith("LOW INTENSITY") ||
        upperRating.startsWith("NO DROP") ||
        upperRating.startsWith("NO RECOVERY DATA") ||
        upperRating.contains("CONTINUOUS")
    val hasNumericDrop = recovery.drop1MinBpm > 0 && !isStatusOnly

    val (badgeBg, badgeColor) = when {
        isStatusOnly -> BgSubtle to TextSub
        isStrongOrGood -> AccentGreenSubtle to AccentGreen
        isSlow -> AccentAmberSubtle to AccentAmber
        else -> AccentBlueSubtle to AccentBlue
    }

    val peakTimeStr = remember(recovery.peakTimeIso) {
        runCatching {
            Instant.parse(recovery.peakTimeIso)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
        }.getOrNull()
    }

    TolvCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Heart Rate Recovery (HRR)",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain
                )
                if (peakTimeStr != null) {
                    Text(
                        text = "Baseline ${recovery.peakBpm} bpm at $peakTimeStr",
                        fontSize = 11.sp,
                        color = TextSub
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = badgeBg
            ) {
                Text(
                    text = upperRating,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hasNumericDrop) {
                MetricSubBox(
                    label = "1-Min Drop (HRR60)",
                    value = "-${recovery.drop1MinBpm} bpm",
                    subtext = "${recovery.peakBpm} → ${recovery.peakBpm - recovery.drop1MinBpm} bpm",
                    modifier = Modifier.weight(1f)
                )
                MetricSubBox(
                    label = "2-Min Drop (HRR120)",
                    value = if (recovery.drop2MinBpm > 0) "-${recovery.drop2MinBpm} bpm" else "—",
                    subtext = if (recovery.drop2MinBpm > 0) {
                        "${recovery.peakBpm} → ${recovery.peakBpm - recovery.drop2MinBpm} bpm"
                    } else {
                        "No 2m sample"
                    },
                    modifier = Modifier.weight(1f)
                )
            } else {
                MetricSubBox(
                    label = "Peak / Cessation HR",
                    value = "${recovery.peakBpm} bpm",
                    subtext = peakTimeStr?.let { "Measured at $it" } ?: "End of session",
                    modifier = Modifier.weight(1f)
                )
                MetricSubBox(
                    label = "1-Min Drop (HRR60)",
                    value = "—",
                    subtext = when {
                        upperRating.startsWith("LOW INTENSITY") -> "Below HRR threshold"
                        upperRating.startsWith("NO DROP") -> "HR stayed elevated"
                        else -> "No post-workout HR"
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (recovery.clinicalNote.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = recovery.clinicalNote,
                fontSize = 12.sp,
                color = TextSub,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
internal fun WorkoutZonesCard(zones: HeartRateZones) {
    TolvCard {
        Text(
            text = "Cardiac Intensity Zones",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = TextMain
        )
        Text(
            text = "Max Heart Rate baseline: ~185 bpm (Age 35)",
            fontSize = 12.sp,
            color = TextSub
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Stacked Segmented Progress Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
        ) {
            val z1 = zones.z1Pct.toFloat()
            val z2 = zones.z2Pct.toFloat()
            val z3 = zones.z3Pct.toFloat()
            val z4 = zones.z4Pct.toFloat()
            val z5 = zones.z5Pct.toFloat()

            if (z1 > 0) Box(modifier = Modifier.weight(z1).fillMaxHeight().background(Color(0xFF94A3B8)))
            if (z2 > 0) Box(modifier = Modifier.weight(z2).fillMaxHeight().background(AccentGreen))
            if (z3 > 0) Box(modifier = Modifier.weight(z3).fillMaxHeight().background(AccentBlue))
            if (z4 > 0) Box(modifier = Modifier.weight(z4).fillMaxHeight().background(AccentAmber))
            if (z5 > 0) Box(modifier = Modifier.weight(z5).fillMaxHeight().background(AccentRed))
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Zone Rows
        ZoneRow(label = "Zone 1: Warmup (<111)", minutes = zones.z1Minutes, pct = zones.z1Pct, color = Color(0xFF94A3B8))
        ZoneRow(label = "Zone 2: Aerobic (111–129)", minutes = zones.z2Minutes, pct = zones.z2Pct, color = AccentGreen)
        ZoneRow(label = "Zone 3: Tempo (130–147)", minutes = zones.z3Minutes, pct = zones.z3Pct, color = AccentBlue)
        ZoneRow(label = "Zone 4: Threshold (148–166)", minutes = zones.z4Minutes, pct = zones.z4Pct, color = AccentAmber)
        ZoneRow(label = "Zone 5: Anaerobic (≥167)", minutes = zones.z5Minutes, pct = zones.z5Pct, color = AccentRed)
    }
}

@Composable
private fun ZoneRow(
    label: String,
    minutes: Double,
    pct: Double,
    color: Color
) {
    val minsInt = minutes.toInt()
    val secsInt = ((minutes - minsInt) * 60).roundToInt()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color, CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                color = TextMain
            )
        }
        Text(
            text = "${minsInt}m ${secsInt}s (${pct.roundToInt()}%)",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = TextSub
        )
    }
}

@Composable
internal fun WeeklyTrainingVolumeCard(recentWorkouts: List<WorkoutSessionItem>) {
    val now = Instant.now()
    val past7d = remember(recentWorkouts) {
        val cutoff = now.minus(7, ChronoUnit.DAYS)
        recentWorkouts.filter { it.startTime.isAfter(cutoff) }
    }
    val count7d = past7d.size
    val totalMins7d = past7d.sumOf { it.durationMinutes }
    val totalKcal7d = (totalMins7d * 10.5).roundToInt()

    val sportCounts = remember(past7d) {
        past7d.groupBy { it.title }.mapValues { it.value.sumOf { w -> w.durationMinutes } }
    }

    TolvCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Weekly Training Volume",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain
                )
                Text(
                    text = "Last 7 Days Cardio & Exercises",
                    fontSize = 12.sp,
                    color = TextSub
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (count7d >= 3) AccentGreenSubtle else AccentBlueSubtle
            ) {
                Text(
                    text = if (count7d >= 3) "$count7d SESSIONS • OPTIMAL" else "$count7d SESSIONS",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (count7d >= 3) AccentGreen else AccentBlue,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricSubBox(
                label = "Cardio Duration",
                value = "${totalMins7d} min",
                subtext = String.format(Locale.US, "%.1f hrs total", totalMins7d / 60.0),
                modifier = Modifier.weight(1f)
            )
            MetricSubBox(
                label = "Workout Energy",
                value = "$totalKcal7d kcal",
                subtext = "Calibrated burn",
                modifier = Modifier.weight(1f)
            )
        }

        if (sportCounts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sportCounts.forEach { (sport, mins) ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BgSubtle
                    ) {
                        Text(
                            text = "${getSportEmoji(sport)} $sport: ${mins}m",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSub,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkoutDynamicComparisonCard(
    current: WorkoutAnalysis,
    comparison: WorkoutAnalysis?,
    recentWorkouts: List<WorkoutSessionItem>,
    onSelectComparison: (WorkoutSessionItem) -> Unit
) {
    var showDropdown by remember { mutableStateOf(false) }
    val candidateWorkouts = remember(recentWorkouts, current) {
        recentWorkouts.filter { it.id != current.id && it.startTime.isBefore(current.startTime) }
    }

    TolvCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Session Benchmark & Adaptation",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain
                )
                Text(
                    text = if (comparison != null) {
                        val dateFmt = DateTimeFormatter.ofPattern("MMM dd", Locale.getDefault())
                        val cDate = comparison.startTime.atZone(ZoneId.systemDefault()).format(dateFmt)
                        "vs. ${comparison.sportName} ($cDate)"
                    } else {
                        "Select prior session to benchmark"
                    },
                    fontSize = 12.sp,
                    color = TextSub
                )
            }

            if (candidateWorkouts.isNotEmpty()) {
                Box {
                    FilledTonalButton(
                        onClick = { showDropdown = true },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = BgSubtle,
                            contentColor = TextMain
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Switch ▾", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    DropdownMenu(
                        expanded = showDropdown,
                        onDismissRequest = { showDropdown = false }
                    ) {
                        candidateWorkouts.forEach { cand ->
                            val cDate = cand.startTime.atZone(ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("MMM dd HH:mm", Locale.getDefault()))
                            DropdownMenuItem(
                                text = { Text("${getSportEmoji(cand.title)} ${cand.title} ($cDate)", fontSize = 13.sp) },
                                onClick = {
                                    showDropdown = false
                                    onSelectComparison(cand)
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (comparison != null) {
            val deltaDuration = current.durationMinutes - comparison.durationMinutes
            val deltaAvgHr = current.avgHrBpm - comparison.avgHrBpm
            val deltaPeakHr = current.peakHrBpm - comparison.peakHrBpm
            val deltaBurn = (current.totalCaloriesKcal - comparison.totalCaloriesKcal).roundToInt()

            // Comparison Grid Rows
            ComparisonMetricRow(
                label = "Duration",
                currentVal = "${current.durationMinutes}m",
                compVal = "${comparison.durationMinutes}m",
                deltaStr = formatDelta(deltaDuration, "m"),
                isPositiveBetter = true
            )
            HorizontalDivider(color = BorderColor, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))

            ComparisonMetricRow(
                label = "Average HR",
                currentVal = "${current.avgHrBpm} bpm",
                compVal = "${comparison.avgHrBpm} bpm",
                deltaStr = formatDelta(deltaAvgHr, " bpm"),
                isPositiveBetter = false
            )
            HorizontalDivider(color = BorderColor, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))

            ComparisonMetricRow(
                label = "Peak HR",
                currentVal = "${current.peakHrBpm} bpm",
                compVal = "${comparison.peakHrBpm} bpm",
                deltaStr = formatDelta(deltaPeakHr, " bpm"),
                isPositiveBetter = false
            )
            HorizontalDivider(color = BorderColor, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))

            ComparisonMetricRow(
                label = "Total Energy",
                currentVal = "${current.totalCaloriesKcal.roundToInt()} kcal",
                compVal = "${comparison.totalCaloriesKcal.roundToInt()} kcal",
                deltaStr = formatDelta(deltaBurn, " kcal"),
                isPositiveBetter = true
            )
        } else {
            Text(
                text = "No prior session selected for comparison. Use 'Switch ▾' above to benchmark against any past workout.",
                fontSize = 12.sp,
                color = TextSub
            )
        }
    }
}

@Composable
private fun WorkoutHistoryLogCard(
    recentWorkouts: List<WorkoutSessionItem>,
    selectedWorkoutId: String?,
    onSelectWorkout: (WorkoutSessionItem) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val displayList = if (expanded) recentWorkouts else recentWorkouts.take(5)

    TolvCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Complete Workout History",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain
                )
                Text(
                    text = "${recentWorkouts.size} sessions in past 60 days",
                    fontSize = 12.sp,
                    color = TextSub
                )
            }

            if (recentWorkouts.size > 5) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Show Less" else "View All (${recentWorkouts.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            displayList.forEach { item ->
                val isSelected = item.id == selectedWorkoutId
                val timeFmt = DateTimeFormatter.ofPattern("EEE, MMM dd • HH:mm", Locale.getDefault())
                val localTimeStr = item.startTime.atZone(ZoneId.systemDefault()).format(timeFmt)

                Surface(
                    onClick = { onSelectWorkout(item) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) AccentBlueSubtle else BgSubtle,
                    border = BorderStroke(1.dp, if (isSelected) AccentBlue else BorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = getSportEmoji(item.title), fontSize = 16.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = item.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) AccentBlue else TextMain
                                )
                                Text(
                                    text = localTimeStr,
                                    fontSize = 11.sp,
                                    color = TextSub
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (isSelected) AccentBlue.copy(alpha = 0.2f) else Color.White
                            ) {
                                Text(
                                    text = "${item.durationMinutes}m",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) AccentBlue else TextMain,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Inspect →",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) AccentBlue else TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonMetricRow(
    label: String,
    currentVal: String,
    compVal: String,
    deltaStr: String,
    isPositiveBetter: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 12.sp, color = TextSub, modifier = Modifier.weight(1.2f))
        Text(text = currentVal, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMain, modifier = Modifier.weight(1f))
        Text(text = compVal, fontSize = 12.sp, color = TextMuted, modifier = Modifier.weight(1f))

        val isPlus = deltaStr.startsWith("+")
        val isZero = deltaStr.startsWith("0") || deltaStr.startsWith("+0") || deltaStr.startsWith("-0")
        val badgeColor = when {
            isZero -> TextMuted
            (isPlus && isPositiveBetter) || (!isPlus && !isPositiveBetter) -> AccentGreen
            else -> AccentAmber
        }
        Text(
            text = deltaStr,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = badgeColor,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun formatDelta(delta: Long, unit: String): String = if (delta > 0) "+$delta$unit" else "$delta$unit"
private fun formatDelta(delta: Int, unit: String): String = if (delta > 0) "+$delta$unit" else "$delta$unit"

internal fun getSportEmoji(title: String): String {
    return when {
        title.contains("badminton", ignoreCase = true) -> "🏸"
        title.contains("bike", ignoreCase = true) || title.contains("cycl", ignoreCase = true) -> "🚴"
        title.contains("run", ignoreCase = true) -> "🏃"
        title.contains("walk", ignoreCase = true) -> "🚶"
        title.contains("ellip", ignoreCase = true) -> "⛷️"
        title.contains("gym", ignoreCase = true) || title.contains("weight", ignoreCase = true) || title.contains("strength", ignoreCase = true) -> "🏋️"
        else -> "⚡"
    }
}

private fun formatTwoDigits(n: Int): String = if (n < 10) "0$n" else "$n"

private fun buildSmoothPath(xCoords: List<Float>, yCoords: List<Float>): Path {
    val path = Path()
    if (xCoords.isEmpty() || yCoords.isEmpty()) return path
    path.moveTo(xCoords[0], yCoords[0])
    if (xCoords.size == 1) return path
    if (xCoords.size == 2) {
        path.lineTo(xCoords[1], yCoords[1])
        return path
    }

    for (i in 0 until xCoords.size - 1) {
        val p0X = if (i > 0) xCoords[i - 1] else xCoords[i]
        val p0Y = if (i > 0) yCoords[i - 1] else yCoords[i]
        val p1X = xCoords[i]
        val p1Y = yCoords[i]
        val p2X = xCoords[i + 1]
        val p2Y = yCoords[i + 1]
        val p3X = if (i + 2 < xCoords.size) xCoords[i + 2] else p2X
        val p3Y = if (i + 2 < yCoords.size) yCoords[i + 2] else p2Y

        val cp1X = p1X + (p2X - p0X) / 6f
        val cp1Y = p1Y + (p2Y - p0Y) / 6f
        val cp2X = p2X - (p3X - p1X) / 6f
        val cp2Y = p2Y - (p3Y - p1Y) / 6f

        path.cubicTo(cp1X, cp1Y, cp2X, cp2Y, p2X, p2Y)
    }
    return path
}
