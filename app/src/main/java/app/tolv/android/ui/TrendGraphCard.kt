package app.tolv.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tolv.android.AnthropometricMetrics
import app.tolv.android.BiometricsInsights
import app.tolv.android.PaceStatus
import app.tolv.android.WeightTrendPoint
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

enum class TimeScale(val label: String, val days: Int) {
    ONE_MONTH("1M", 30),
    THREE_MONTHS("3M", 90),
    ALL("All", 3650)
}

enum class TrendChartMode(val label: String) {
    WEIGHT("Weight"),
    WAIST("Waist")
}

data class WeightChartPoint(
    val timestamp: String,
    val dateLabel: String,
    val epochDays: Long,
    val weightKg: Double,
    val trendMassKg: Double,
    val deltaFromTrendKg: Double
)

data class WaistChartPoint(
    val timestamp: String,
    val dateLabel: String,
    val epochDays: Long,
    val waistCm: Double,
    val whtr: Double
)

internal fun parseDailyWeightPoints(history: List<JSONObject>): List<WeightChartPoint> {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val byDate = mutableMapOf<String, MutableList<JSONObject>>()
    for (r in history) {
        val ts = r.optString("timestamp", "")
        val mass = r.optDouble("mass_kg", 0.0)
        if (mass > 40.0 && ts.length >= 10) {
            val date = if (r.has("logical_date") && r.optString("logical_date").isNotEmpty()) {
                r.optString("logical_date")
            } else {
                ts.substring(0, 10)
            }
            byDate.getOrPut(date) { mutableListOf() }.add(r)
        }
    }

    return byDate.mapNotNull { (date, records) ->
        val best = records.firstOrNull { it.optBoolean("is_canonical", false) }
            ?: records.maxByOrNull { it.optString("timestamp", "") }
            ?: records.first()

        val mass = best.optDouble("mass_kg", 0.0)
        val ts = best.optString("timestamp", "")
        val trend = if (best.has("trend_mass_kg") && !best.isNull("trend_mass_kg")) {
            best.optDouble("trend_mass_kg", mass)
        } else {
            mass
        }
        val diff = round((mass - trend) * 10.0) / 10.0
        val epoch = try {
            sdf.parse(date)?.time?.let { it / (1000L * 3600L * 24L) } ?: 0L
        } catch (_: Exception) {
            0L
        }
        val label = if (date.length >= 10) date.substring(5, 10) else ""

        WeightChartPoint(ts, label, epoch, mass, trend, diff)
    }.sortedBy { it.epochDays }
}

private fun parseDailyWaistPoints(anthroHistory: List<AnthropometricMetrics>): List<WaistChartPoint> {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val byDate = mutableMapOf<String, AnthropometricMetrics>()
    for (m in anthroHistory) {
        if (m.waistCm <= 30.0 || m.timestamp.length < 10) continue
        val date = m.timestamp.substring(0, 10)
        val existing = byDate[date]
        if (existing == null || m.timestamp > existing.timestamp) {
            byDate[date] = m
        }
    }
    return byDate.map { (date, m) ->
        val epoch = try {
            sdf.parse(date)?.time?.let { it / (1000L * 3600L * 24L) } ?: 0L
        } catch (_: Exception) {
            0L
        }
        WaistChartPoint(
            timestamp = m.timestamp,
            dateLabel = date.substring(5, 10),
            epochDays = epoch,
            waistCm = m.waistCm,
            whtr = m.whtr
        )
    }.sortedBy { it.epochDays }
}

@Composable
fun TrendGraphCard(
    history: List<JSONObject>,
    anthroHistory: List<AnthropometricMetrics> = emptyList(),
    targetWaistCm: Double? = null,
    modifier: Modifier = Modifier
) {
    var selectedMode by remember { mutableStateOf(TrendChartMode.WEIGHT) }
    var selectedScale by remember { mutableStateOf(TimeScale.ONE_MONTH) }
    var selectedWeightIndex by remember { mutableStateOf<Int?>(null) }
    var selectedWaistIndex by remember { mutableStateOf<Int?>(null) }

    val allWeightPoints = remember(history) { parseDailyWeightPoints(history) }
    val filteredWeightPoints = remember(allWeightPoints, selectedScale) {
        if (allWeightPoints.isEmpty()) return@remember emptyList()
        if (selectedScale == TimeScale.ALL) return@remember allWeightPoints
        val cutoff = allWeightPoints.last().epochDays - selectedScale.days
        allWeightPoints.filter { it.epochDays >= cutoff }.ifEmpty { allWeightPoints }
    }
    val trendSummary = remember(filteredWeightPoints) {
        BiometricsInsights.computeWeightTrendSummary(
            filteredWeightPoints.map { WeightTrendPoint(it.epochDays, it.weightKg, it.trendMassKg) }
        )
    }

    val allWaistPoints = remember(anthroHistory) { parseDailyWaistPoints(anthroHistory) }
    val filteredWaistPoints = remember(allWaistPoints, selectedScale) {
        if (allWaistPoints.isEmpty()) return@remember emptyList()
        if (selectedScale == TimeScale.ALL) return@remember allWaistPoints
        val cutoff = allWaistPoints.last().epochDays - selectedScale.days
        allWaistPoints.filter { it.epochDays >= cutoff }.ifEmpty { allWaistPoints }
    }
    val waistDelta = remember(filteredWaistPoints) {
        if (filteredWaistPoints.size >= 2) {
            round((filteredWaistPoints.last().waistCm - filteredWaistPoints.first().waistCm) * 10.0) / 10.0
        } else null
    }

    TolvCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Mode Switch (Weight | Waist)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = BgSubtle,
                border = BorderStroke(1.dp, BorderColor)
            ) {
                Row(modifier = Modifier.padding(2.dp)) {
                    TrendChartMode.entries.forEach { mode ->
                        val isSelected = mode == selectedMode
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSelected) BgCard else Color.Transparent,
                            border = if (isSelected) BorderStroke(1.dp, BorderColor) else null,
                            modifier = Modifier.clickable {
                                selectedMode = mode
                                selectedWeightIndex = null
                                selectedWaistIndex = null
                            }
                        ) {
                            Text(
                                text = mode.label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) {
                                    if (mode == TrendChartMode.WAIST) AccentPurple else AccentBlue
                                } else TextSub,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Time Scale Pills
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = BgSubtle,
                border = BorderStroke(1.dp, BorderColor)
            ) {
                Row(modifier = Modifier.padding(2.dp)) {
                    TimeScale.entries.forEach { scale ->
                        val isSelected = scale == selectedScale
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSelected) BgCard else Color.Transparent,
                            border = if (isSelected) BorderStroke(1.dp, BorderColor) else null,
                            modifier = Modifier.clickable {
                                selectedScale = scale
                                selectedWeightIndex = null
                                selectedWaistIndex = null
                            }
                        ) {
                            Text(
                                text = scale.label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) TextMain else TextSub,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        if (selectedMode == TrendChartMode.WEIGHT) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(modifier = Modifier.size(10.dp, 3.dp).background(AccentBlue, RoundedCornerShape(2.dp)))
                        Text(text = "EWMA", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(modifier = Modifier.size(6.dp).background(TextSub, RoundedCornerShape(3.dp)))
                        Text(text = "Daily", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = TextSub)
                    }
                }

                if (trendSummary.trendDeltaKg != null) {
                    val deltaStr = String.format(Locale.US, "%+.1f", trendSummary.trendDeltaKg)
                    val badgeText = if (trendSummary.weeklyRateKg != null) {
                        val rateStr = String.format(Locale.US, "%+.2f", trendSummary.weeklyRateKg)
                        "Trend $deltaStr kg • $rateStr/wk"
                    } else {
                        "Trend $deltaStr kg"
                    }
                    val (badgeBg, badgeColor) = when (trendSummary.paceStatus) {
                        PaceStatus.OPTIMAL -> AccentGreenSubtle to AccentGreen
                        PaceStatus.TOO_FAST -> AccentAmberSubtle to AccentAmber
                        else -> BgSubtle to TextSub
                    }
                    Surface(shape = RoundedCornerShape(6.dp), color = badgeBg) {
                        Text(
                            text = badgeText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            val activePoint = selectedWeightIndex?.let { idx -> filteredWeightPoints.getOrNull(idx) }
                ?: filteredWeightPoints.lastOrNull()
            if (activePoint != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BgSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${activePoint.dateLabel} • ${formatShortTime(activePoint.timestamp)}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSub
                            )
                            val diff = activePoint.deltaFromTrendKg
                            val diffLabel = if (abs(diff) < 0.15) {
                                "vs trend: On trend"
                            } else {
                                "vs trend: ${String.format(Locale.US, "%+.1f", diff)} kg"
                            }
                            Text(
                                text = diffLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (abs(diff) < 0.15) AccentGreen else TextSub
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Raw: ${String.format(Locale.US, "%.1f", activePoint.weightKg)} kg",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextMain
                            )
                            Text(
                                text = "Trend: ${String.format(Locale.US, "%.1f", activePoint.trendMassKg)} kg",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentBlue
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (filteredWeightPoints.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .background(BgSubtle, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "Weigh in to see your weight trend curve", fontSize = 12.sp, color = TextSub)
                }
            } else {
                WeightTrendChartCanvas(
                    points = filteredWeightPoints,
                    selectedIndex = selectedWeightIndex,
                    onSelectIndex = { selectedWeightIndex = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                )
            }
        } else {
            // Waist Trend Mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(modifier = Modifier.size(10.dp, 3.dp).background(AccentPurple, RoundedCornerShape(2.dp)))
                        Text(text = "Waist (cm)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                    }
                    if (targetWaistCm != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(modifier = Modifier.size(10.dp, 2.dp).background(AccentGreen, RoundedCornerShape(1.dp)))
                            Text(
                                text = "Target <${String.format(Locale.US, "%.0f", targetWaistCm)}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSub
                            )
                        }
                    }
                }

                if (waistDelta != null) {
                    val (badgeBg, badgeColor) = when {
                        waistDelta <= -0.3 -> AccentGreenSubtle to AccentGreen
                        waistDelta >= 0.5 -> AccentAmberSubtle to AccentAmber
                        else -> BgSubtle to TextSub
                    }
                    Surface(shape = RoundedCornerShape(6.dp), color = badgeBg) {
                        Text(
                            text = String.format(Locale.US, "Waist %+.1f cm", waistDelta),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            val activeWaist = selectedWaistIndex?.let { idx -> filteredWaistPoints.getOrNull(idx) }
                ?: filteredWaistPoints.lastOrNull()
            if (activeWaist != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BgSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${activeWaist.dateLabel} • ${formatShortTime(activeWaist.timestamp)}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSub
                            )
                            Text(
                                text = "WHtR: ${String.format(Locale.US, "%.2f", activeWaist.whtr)}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (activeWaist.whtr < 0.50) AccentGreen else AccentAmber
                            )
                        }
                        Text(
                            text = "Waist: ${String.format(Locale.US, "%.1f", activeWaist.waistCm)} cm",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentPurple
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (filteredWaistPoints.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .background(BgSubtle, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "Log waist tape to see your waist curve", fontSize = 12.sp, color = TextSub)
                }
            } else {
                WaistTrendChartCanvas(
                    points = filteredWaistPoints,
                    targetWaistCm = targetWaistCm,
                    selectedIndex = selectedWaistIndex,
                    onSelectIndex = { selectedWaistIndex = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                )
            }
        }
    }
}

@Composable
private fun WeightTrendChartCanvas(
    points: List<WeightChartPoint>,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val trendColor = AccentBlue
    val rawDotColor = TextSub
    val gridColor = Color(0xFFE2E8F0)
    val textPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.GRAY
            textSize = 26f
            isAntiAlias = true
        }
    }
    val axisPaint = remember {
        android.graphics.Paint().apply {
            color = 0xFF2563EB.toInt()
            textSize = 26f
            isFakeBoldText = true
            isAntiAlias = true
        }
    }

    val minWeight = remember(points) {
        val lo = points.minOf { minOf(it.weightKg, it.trendMassKg) }
        val hi = points.maxOf { maxOf(it.weightKg, it.trendMassKg) }
        if (hi - lo < 1.0) lo - 0.5 else lo - 0.3
    }
    val maxWeight = remember(points) {
        val lo = points.minOf { minOf(it.weightKg, it.trendMassKg) }
        val hi = points.maxOf { maxOf(it.weightKg, it.trendMassKg) }
        if (hi - lo < 1.0) hi + 0.5 else hi + 0.3
    }

    Canvas(
        modifier = modifier
            .pointerInput(points) {
                detectTapGestures { offset ->
                    val leftM = 40.dp.toPx()
                    val rightM = 12.dp.toPx()
                    val plotW = size.width - leftM - rightM
                    if (points.isNotEmpty() && plotW > 0f) {
                        val relX = (offset.x - leftM).coerceIn(0f, plotW)
                        val idx = if (points.size == 1) 0 else ((relX / plotW) * (points.size - 1)).toInt().coerceIn(0, points.size - 1)
                        onSelectIndex(idx)
                    }
                }
            }
            .pointerInput(points) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val leftM = 40.dp.toPx()
                        val rightM = 12.dp.toPx()
                        val plotW = size.width - leftM - rightM
                        if (points.isNotEmpty() && plotW > 0f) {
                            val relX = (offset.x - leftM).coerceIn(0f, plotW)
                            val idx = if (points.size == 1) 0 else ((relX / plotW) * (points.size - 1)).toInt().coerceIn(0, points.size - 1)
                            onSelectIndex(idx)
                        }
                    },
                    onDrag = { change, _ ->
                        val leftM = 40.dp.toPx()
                        val rightM = 12.dp.toPx()
                        val plotW = size.width - leftM - rightM
                        if (points.isNotEmpty() && plotW > 0f) {
                            val relX = (change.position.x - leftM).coerceIn(0f, plotW)
                            val idx = if (points.size == 1) 0 else ((relX / plotW) * (points.size - 1)).toInt().coerceIn(0, points.size - 1)
                            onSelectIndex(idx)
                        }
                    }
                )
            }
    ) {
        val leftMargin = 40.dp.toPx()
        val rightMargin = 12.dp.toPx()
        val topMargin = 14.dp.toPx()
        val bottomMargin = 22.dp.toPx()

        val plotWidth = size.width - leftMargin - rightMargin
        val plotHeight = size.height - topMargin - bottomMargin

        if (plotWidth <= 0 || plotHeight <= 0 || points.isEmpty()) return@Canvas

        for (i in 0..2) {
            val y = topMargin + (i * plotHeight / 2)
            drawLine(
                color = gridColor,
                start = Offset(leftMargin, y),
                end = Offset(size.width - rightMargin, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            )
        }

        val midWeight = (maxWeight + minWeight) / 2.0
        drawContext.canvas.nativeCanvas.drawText(
            String.format(Locale.US, "%.1f", maxWeight),
            0f,
            topMargin + 10f,
            axisPaint
        )
        drawContext.canvas.nativeCanvas.drawText(
            String.format(Locale.US, "%.1f", midWeight),
            0f,
            topMargin + plotHeight / 2 + 5f,
            textPaint
        )
        drawContext.canvas.nativeCanvas.drawText(
            String.format(Locale.US, "%.1f", minWeight),
            0f,
            topMargin + plotHeight,
            axisPaint
        )

        val xCoords = points.indices.map { i ->
            if (points.size == 1) leftMargin + plotWidth / 2
            else leftMargin + (i.toFloat() / (points.size - 1)) * plotWidth
        }

        val rawYCoords = points.map { p ->
            val norm = ((p.weightKg - minWeight) / (maxWeight - minWeight)).toFloat().coerceIn(0f, 1f)
            topMargin + (1f - norm) * plotHeight
        }

        val trendYCoords = points.map { p ->
            val norm = ((p.trendMassKg - minWeight) / (maxWeight - minWeight)).toFloat().coerceIn(0f, 1f)
            topMargin + (1f - norm) * plotHeight
        }

        if (points.size >= 2) {
            val rawPath = Path().apply {
                moveTo(xCoords[0], rawYCoords[0])
                for (i in 1 until points.size) {
                    lineTo(xCoords[i], rawYCoords[i])
                }
            }
            drawPath(
                path = rawPath,
                color = rawDotColor.copy(alpha = 0.25f),
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                )
            )
        }

        val trendPath = buildSmoothPath(xCoords, trendYCoords)
        if (points.size >= 2) {
            val trendFill = Path().apply {
                addPath(trendPath)
                lineTo(xCoords.last(), topMargin + plotHeight)
                lineTo(xCoords.first(), topMargin + plotHeight)
                close()
            }
            drawPath(
                path = trendFill,
                brush = Brush.verticalGradient(
                    colors = listOf(trendColor.copy(alpha = 0.20f), Color.Transparent),
                    startY = topMargin,
                    endY = topMargin + plotHeight
                )
            )
        }
        drawPath(
            path = trendPath,
            color = trendColor,
            style = Stroke(width = 2.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        for (i in points.indices) {
            val isSelected = selectedIndex == i
            val rawRadius = if (isSelected) 4.5.dp.toPx() else 2.8.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = rawRadius + 1.2f,
                center = Offset(xCoords[i], rawYCoords[i])
            )
            drawCircle(
                color = if (isSelected) TextMain else rawDotColor.copy(alpha = 0.7f),
                radius = rawRadius,
                center = Offset(xCoords[i], rawYCoords[i])
            )

            if (isSelected || points.size == 1) {
                drawCircle(
                    color = Color.White,
                    radius = 5.dp.toPx(),
                    center = Offset(xCoords[i], trendYCoords[i])
                )
                drawCircle(
                    color = trendColor,
                    radius = 3.5.dp.toPx(),
                    center = Offset(xCoords[i], trendYCoords[i])
                )
            }
        }

        val step = max(1, points.size / 4)
        for (i in points.indices step step) {
            val label = points[i].dateLabel
            val x = xCoords[i] - 18f
            drawContext.canvas.nativeCanvas.drawText(
                label,
                x.coerceIn(leftMargin, size.width - rightMargin - 36f),
                size.height - 2f,
                textPaint
            )
        }

        if (selectedIndex != null && selectedIndex in points.indices) {
            val x = xCoords[selectedIndex]
            drawLine(
                color = Color(0xFF64748B),
                start = Offset(x, topMargin),
                end = Offset(x, topMargin + plotHeight),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            )
        }
    }
}

@Composable
private fun WaistTrendChartCanvas(
    points: List<WaistChartPoint>,
    targetWaistCm: Double?,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val lineColor = AccentPurple
    val targetColor = AccentGreen
    val gridColor = Color(0xFFE2E8F0)
    val textPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.GRAY
            textSize = 26f
            isAntiAlias = true
        }
    }
    val axisPaint = remember {
        android.graphics.Paint().apply {
            color = 0xFF7C3AED.toInt()
            textSize = 26f
            isFakeBoldText = true
            isAntiAlias = true
        }
    }

    val minVal = remember(points) {
        val lo = points.minOf { it.waistCm }
        val hi = points.maxOf { it.waistCm }
        if (hi - lo < 1.5) lo - 0.8 else lo - 0.5
    }
    val maxVal = remember(points) {
        val lo = points.minOf { it.waistCm }
        val hi = points.maxOf { it.waistCm }
        if (hi - lo < 1.5) hi + 0.8 else hi + 0.5
    }

    Canvas(
        modifier = modifier
            .pointerInput(points) {
                detectTapGestures { offset ->
                    val leftM = 40.dp.toPx()
                    val rightM = 12.dp.toPx()
                    val plotW = size.width - leftM - rightM
                    if (points.isNotEmpty() && plotW > 0f) {
                        val relX = (offset.x - leftM).coerceIn(0f, plotW)
                        val idx = if (points.size == 1) 0 else ((relX / plotW) * (points.size - 1)).toInt().coerceIn(0, points.size - 1)
                        onSelectIndex(idx)
                    }
                }
            }
            .pointerInput(points) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val leftM = 40.dp.toPx()
                        val rightM = 12.dp.toPx()
                        val plotW = size.width - leftM - rightM
                        if (points.isNotEmpty() && plotW > 0f) {
                            val relX = (offset.x - leftM).coerceIn(0f, plotW)
                            val idx = if (points.size == 1) 0 else ((relX / plotW) * (points.size - 1)).toInt().coerceIn(0, points.size - 1)
                            onSelectIndex(idx)
                        }
                    },
                    onDrag = { change, _ ->
                        val leftM = 40.dp.toPx()
                        val rightM = 12.dp.toPx()
                        val plotW = size.width - leftM - rightM
                        if (points.isNotEmpty() && plotW > 0f) {
                            val relX = (change.position.x - leftM).coerceIn(0f, plotW)
                            val idx = if (points.size == 1) 0 else ((relX / plotW) * (points.size - 1)).toInt().coerceIn(0, points.size - 1)
                            onSelectIndex(idx)
                        }
                    }
                )
            }
    ) {
        val leftMargin = 40.dp.toPx()
        val rightMargin = 12.dp.toPx()
        val topMargin = 14.dp.toPx()
        val bottomMargin = 22.dp.toPx()

        val plotWidth = size.width - leftMargin - rightMargin
        val plotHeight = size.height - topMargin - bottomMargin
        if (plotWidth <= 0 || plotHeight <= 0 || points.isEmpty()) return@Canvas

        for (i in 0..2) {
            val y = topMargin + (i * plotHeight / 2)
            drawLine(
                color = gridColor,
                start = Offset(leftMargin, y),
                end = Offset(size.width - rightMargin, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            )
        }

        if (targetWaistCm != null && targetWaistCm in minVal..maxVal) {
            val normTarget = ((targetWaistCm - minVal) / (maxVal - minVal)).toFloat()
            val yTarget = topMargin + (1f - normTarget) * plotHeight
            drawLine(
                color = targetColor.copy(alpha = 0.6f),
                start = Offset(leftMargin, yTarget),
                end = Offset(size.width - rightMargin, yTarget),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            )
        }

        val midVal = (maxVal + minVal) / 2.0
        drawContext.canvas.nativeCanvas.drawText(String.format(Locale.US, "%.1f", maxVal), 0f, topMargin + 10f, axisPaint)
        drawContext.canvas.nativeCanvas.drawText(String.format(Locale.US, "%.1f", midVal), 0f, topMargin + plotHeight / 2 + 5f, textPaint)
        drawContext.canvas.nativeCanvas.drawText(String.format(Locale.US, "%.1f", minVal), 0f, topMargin + plotHeight, axisPaint)

        val xCoords = points.indices.map { i ->
            if (points.size == 1) leftMargin + plotWidth / 2
            else leftMargin + (i.toFloat() / (points.size - 1)) * plotWidth
        }
        val yCoords = points.map { p ->
            val norm = ((p.waistCm - minVal) / (maxVal - minVal)).toFloat().coerceIn(0f, 1f)
            topMargin + (1f - norm) * plotHeight
        }

        val curvePath = buildSmoothPath(xCoords, yCoords)
        if (points.size >= 2) {
            val fill = Path().apply {
                addPath(curvePath)
                lineTo(xCoords.last(), topMargin + plotHeight)
                lineTo(xCoords.first(), topMargin + plotHeight)
                close()
            }
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.18f), Color.Transparent),
                    startY = topMargin,
                    endY = topMargin + plotHeight
                )
            )
        }
        drawPath(
            path = curvePath,
            color = lineColor,
            style = Stroke(width = 2.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        for (i in points.indices) {
            val isSelected = selectedIndex == i
            val radius = if (isSelected || points.size == 1) 4.5.dp.toPx() else 3.dp.toPx()
            drawCircle(color = Color.White, radius = radius + 1.5f, center = Offset(xCoords[i], yCoords[i]))
            drawCircle(color = lineColor, radius = radius, center = Offset(xCoords[i], yCoords[i]))
        }

        val step = max(1, points.size / 4)
        for (i in points.indices step step) {
            val x = xCoords[i] - 18f
            drawContext.canvas.nativeCanvas.drawText(
                points[i].dateLabel,
                x.coerceIn(leftMargin, size.width - rightMargin - 36f),
                size.height - 2f,
                textPaint
            )
        }

        if (selectedIndex != null && selectedIndex in points.indices) {
            val x = xCoords[selectedIndex]
            drawLine(
                color = Color(0xFF64748B),
                start = Offset(x, topMargin),
                end = Offset(x, topMargin + plotHeight),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            )
        }
    }
}

private fun formatShortTime(ts: String): String {
    return try {
        if (ts.length >= 16) ts.substring(11, 16) else ""
    } catch (_: Exception) {
        ""
    }
}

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
