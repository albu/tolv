package app.tolv.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tolv.android.AnthropometricMetrics
import app.tolv.android.BiometricsInsights
import app.tolv.android.DynamicCardioMetrics
import app.tolv.android.PaceStatus
import app.tolv.android.ScientificMetrics
import app.tolv.android.StrengthRetentionSummary
import app.tolv.android.StrengthStatus
import app.tolv.android.UserProfile
import app.tolv.android.WeightTrendSummary
import java.util.Locale
import kotlin.math.abs

@Composable
fun TotalMassCard(
    metrics: ScientificMetrics?,
    trendMassKg: Double?,
    onClick: () -> Unit
) {
    val mass = metrics?.massKg
    val delta = if (mass != null && trendMassKg != null) mass - trendMassKg else null

    TolvCard(onClick = onClick) {
        CardHeader(title = "Weight")
        MetricValueRow(
            value = mass?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
            unit = "kg"
        )
        Spacer(modifier = Modifier.height(4.dp))
        val subtitle = when {
            mass == null -> "Tap Weigh In to start"
            trendMassKg != null -> {
                val deltaStr = if (delta != null && abs(delta) >= 0.1) {
                    val sign = if (delta > 0) "+" else ""
                    " ($sign${String.format(Locale.US, "%.1f", delta)})"
                } else ""
                "Trend: ${String.format(Locale.US, "%.1f", trendMassKg)} kg$deltaStr"
            }
            else -> "Scale Measurement"
        }
        Text(
            text = subtitle,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (mass != null) TextSub else TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun WaistCard(
    profile: UserProfile,
    anthro: AnthropometricMetrics?,
    onClick: () -> Unit
) {
    val targetWaist = profile.heightCm * 0.50
    TolvCard(onClick = onClick) {
        CardHeader(title = "Waist")
        MetricValueRow(
            value = anthro?.let { String.format(Locale.US, "%.1f", it.waistCm) } ?: "--",
            unit = "cm",
            valueColor = AccentPurple
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (anthro != null) {
                "WHtR ${String.format(Locale.US, "%.2f", anthro.whtr)} • Target <${String.format(Locale.US, "%.0f", targetWaist)}"
            } else {
                "Tap to log waist tape"
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (anthro != null) TextSub else TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun BodyFatCard(
    profile: UserProfile,
    metrics: ScientificMetrics?,
    anthro: AnthropometricMetrics?,
    onClick: () -> Unit
) {
    val tape = BiometricsInsights.computeTapeBodyFat(profile, anthro, metrics?.massKg)
    val displayPct = tape.primaryPct ?: metrics?.bodyFatPct
    val subtitle = when {
        tape.primaryPct != null && metrics != null ->
            "Tape • BIA ${String.format(Locale.US, "%.1f", metrics.bodyFatPct)}%"
        tape.primaryPct != null ->
            "Tape (Navy + RFM)"
        metrics != null ->
            "Scale BIA (±3% noise)"
        else ->
            "Weigh in or log tape"
    }

    TolvCard(onClick = onClick) {
        CardHeader(title = "Body Fat")
        MetricValueRow(
            value = displayPct?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
            unit = "%",
            valueColor = AccentAmber
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (displayPct != null) TextSub else TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ActivityStepsCard(
    cardio: DynamicCardioMetrics?,
    onClick: () -> Unit
) {
    val ySteps = cardio?.yesterdaySteps ?: 0L
    val todaySteps = cardio?.stepsCount ?: 0L
    val avgSteps = cardio?.avgDailySteps7d ?: 0L
    val workoutTitle = cardio?.yesterdayWorkoutTitle?.takeIf { it.isNotBlank() }

    val primarySteps = when {
        ySteps > 0L -> ySteps
        todaySteps > 0L -> todaySteps
        else -> null
    }
    val badgeText = when {
        workoutTitle != null -> workoutTitle
        ySteps >= 10000L -> "10k+ Yest"
        ySteps > 0L -> "Yesterday"
        else -> "Today"
    }

    val subtitle = when {
        avgSteps > 0L -> "7d ${String.format(Locale.US, "%,d", avgSteps)} • Today ${String.format(Locale.US, "%,d", todaySteps)}"
        todaySteps > 0L || ySteps > 0L -> "Today: ${String.format(Locale.US, "%,d", todaySteps)} steps"
        else -> "Sync Fitbit / Health"
    }

    TolvCard(onClick = onClick) {
        CardHeader(
            title = "Activity",
            actionButton = {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (workoutTitle != null || ySteps >= 10000L) AccentGreenSubtle else AccentBlueSubtle
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (workoutTitle != null || ySteps >= 10000L) AccentGreen else AccentBlue,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 92.dp)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        )
        MetricValueRow(
            value = primarySteps?.let { String.format(Locale.US, "%,d", it) } ?: "--",
            unit = "steps",
            valueColor = AccentBlue
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (primarySteps != null) TextSub else TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CardioToneCard(
    cardio: DynamicCardioMetrics?,
    onClick: () -> Unit
) {
    val rhr = cardio?.restingHeartRateBpm
    val nadir = cardio?.sleepingHeartRateBpm
    val sleepAvg = cardio?.sleepAvgHeartRateBpm
    val sleepMins = cardio?.sleepMinutes
    val hrv = cardio?.hrvRmssdMs
    val spo2 = cardio?.spo2Pct
    val rhrInt = rhr?.toInt()
    val displayHr = sleepAvg?.toInt() ?: rhrInt

    val badgeText = when {
        sleepMins != null && sleepMins > 0 -> "Fitbit Nocturnal"
        sleepAvg != null -> "Fitbit Sleep HR"
        rhr != null -> "Fitbit / HC Resting"
        else -> "Wearable Tracking"
    }

    TolvCard(onClick = onClick) {
        CardHeader(
            title = "Sleep & Resting Tone",
            actionButton = {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (displayHr != null && displayHr < 65) AccentGreenSubtle else AccentBlueSubtle
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (displayHr != null && displayHr < 65) AccentGreen else AccentBlue,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (sleepAvg != null) {
                    Text(
                        text = "${sleepAvg.toInt()}",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AccentBlue
                    )
                    Text(
                        text = "bpm Sleep HR",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSub,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                } else if (rhrInt != null) {
                    Text(
                        text = "$rhrInt",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AccentRed
                    )
                    Text(
                        text = "bpm RHR",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSub,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                } else if (nadir != null) {
                    Text(
                        text = "${nadir.toInt()}",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AccentBlue
                    )
                    Text(
                        text = "bpm Nadir",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSub,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                } else {
                    Text(
                        text = "—",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextSub
                    )
                    Text(
                        text = "bpm",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSub,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }

            if (sleepMins != null && sleepMins > 0) {
                val hrs = sleepMins / 60
                val mins = sleepMins % 60
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${hrs}h ${mins}m",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentBlue
                    )
                    Text(
                        text = "Sleep 🌙",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSub,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            } else if (displayHr == null && nadir == null) {
                Text(
                    text = "Awaiting first sleep",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextSub
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (nadir != null) {
                Text(
                    text = "Nadir: ${nadir.toInt()} bpm",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentBlue,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (hrv != null) {
                Text(
                    text = "HRV: ${hrv.toInt()} ms",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentPurple,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (spo2 != null && spo2 >= 70.0) {
                Text(
                    text = "SpO2: ${spo2.toInt()}%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSub,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (sleepAvg != null && rhrInt != null) {
                Text(
                    text = "RHR: $rhrInt bpm",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentRed,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun MusclePreservationCard(
    trendSummary: WeightTrendSummary,
    waistDeltaCm: Double?,
    strengthSummary: StrengthRetentionSummary,
    tapeLeanMassKg: Double?,
    onClick: () -> Unit
) {
    val isPreserving = (trendSummary.paceStatus == PaceStatus.OPTIMAL) &&
        (strengthSummary.status == StrengthStatus.RISING || strengthSummary.status == StrengthStatus.HELD)
    val badgeText = when {
        isPreserving -> "Fat Loss Signal"
        trendSummary.paceStatus == PaceStatus.TOO_FAST -> "Pace >1 kg/wk"
        strengthSummary.status == StrengthStatus.DIP -> "Strength Dip"
        else -> "Tracking"
    }
    val (badgeBg, badgeFg) = when {
        isPreserving -> AccentGreenSubtle to AccentGreen
        trendSummary.paceStatus == PaceStatus.TOO_FAST || strengthSummary.status == StrengthStatus.DIP ->
            AccentAmberSubtle to AccentAmber
        else -> BgSubtle to TextSub
    }

    val paceValue = when {
        trendSummary.weeklyRateKg != null -> String.format(Locale.US, "%+.2f/wk", trendSummary.weeklyRateKg)
        trendSummary.trendDeltaKg != null -> String.format(Locale.US, "%+.1f kg", trendSummary.trendDeltaKg)
        else -> "--"
    }
    val paceColor = when (trendSummary.paceStatus) {
        PaceStatus.OPTIMAL -> AccentGreen
        PaceStatus.TOO_FAST -> AccentAmber
        else -> TextMain
    }

    val waistValue = waistDeltaCm?.let { String.format(Locale.US, "%+.1f cm", it) } ?: "--"
    val waistColor = when {
        waistDeltaCm == null -> TextMain
        waistDeltaCm <= -0.3 -> AccentGreen
        waistDeltaCm >= 0.5 -> AccentAmber
        else -> TextMain
    }
    val waistSubtext = if (waistDeltaCm != null) "~0.8 kg fat / cm" else "Log 2+ tapes"

    val strengthValue = strengthSummary.avgChangePct?.let {
        String.format(Locale.US, "%+.1f%%", it)
    } ?: "--"
    val strengthColor = when (strengthSummary.status) {
        StrengthStatus.RISING, StrengthStatus.HELD -> AccentGreen
        StrengthStatus.DIP -> AccentAmber
        StrengthStatus.CALIBRATING -> TextMain
    }
    val strengthSubtext = if (strengthSummary.trackedExerciseCount > 0) {
        "${strengthSummary.maintainedOrUpCount}/${strengthSummary.trackedExerciseCount} lifts held"
    } else {
        "Log 2+ gyms"
    }

    TolvCard(onClick = onClick) {
        CardHeader(
            title = "Fat vs. Muscle Check",
            actionButton = {
                Surface(shape = RoundedCornerShape(4.dp), color = badgeBg) {
                    Text(
                        text = badgeText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricSubBox(
                label = "Loss Pace",
                value = paceValue,
                subtext = trendSummary.paceLabel,
                valueColor = paceColor,
                modifier = Modifier.weight(1f)
            )
            MetricSubBox(
                label = "Waist Δ",
                value = waistValue,
                subtext = waistSubtext,
                valueColor = waistColor,
                modifier = Modifier.weight(1f)
            )
            MetricSubBox(
                label = "Strength",
                value = strengthValue,
                subtext = strengthSubtext,
                valueColor = strengthColor,
                modifier = Modifier.weight(1f)
            )
        }

        val footer = if (tapeLeanMassKg != null) {
            "Est. lean mass (tape): ${String.format(Locale.US, "%.1f", tapeLeanMassKg)} kg • Weight ↓ + Waist ↓ + Lifts held = fat loss"
        } else {
            "Weight ↓ + Waist ↓ + Lifts held = fat loss (no BIA hydration bias)"
        }
        Text(
            text = footer,
            fontSize = 11.sp,
            color = TextMuted,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
fun BodyGeometryTapeCard(
    profile: UserProfile,
    scaleMetrics: ScientificMetrics?,
    anthro: AnthropometricMetrics?,
    refWeightKg: Double? = scaleMetrics?.massKg,
    onLogTapeClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val tape = BiometricsInsights.computeTapeBodyFat(profile, anthro, refWeightKg)
    val waist = anthro?.waistCm
    val neck = anthro?.neckCm
    val whtr = anthro?.whtr

    TolvCard(onClick = onInfoClick) {
        CardHeader(
            title = "Tape & Body Fat",
            actionButton = {
                FilledTonalButton(
                    onClick = onLogTapeClick,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = AccentBlueSubtle,
                        contentColor = AccentBlue
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text(text = "Log Tape ✏️", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = tape.primaryPct?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = AccentPurple
                )
                Text(
                    text = "%",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSub,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = AccentPurpleSubtle
                ) {
                    Text(
                        text = if (anthro != null) "Navy + RFM Average" else "Needs Waist & Neck",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentPurple,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                val detailLine = when {
                    tape.tapeFatMassKg != null && tape.tapeLeanMassKg != null ->
                        "Fat ~${String.format(Locale.US, "%.1f", tape.tapeFatMassKg)} kg • Lean ~${String.format(Locale.US, "%.1f", tape.tapeLeanMassKg)} kg"
                    anthro != null ->
                        "W ${String.format(Locale.US, "%.1f", anthro.waistCm)} • N ${String.format(Locale.US, "%.1f", anthro.neckCm)} cm"
                    else ->
                        "Zero water-retention bias"
                }
                Text(
                    text = detailLine,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextSub
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricSubBox(
                label = "US Navy",
                value = tape.navyPct?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "--",
                subtext = if (waist != null && neck != null) "W $waist • N $neck" else "Log tape",
                valueColor = AccentPurple,
                modifier = Modifier.weight(1f)
            )
            MetricSubBox(
                label = "RFM (DXA)",
                value = tape.rfmPct?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "--",
                subtext = "Height / Waist",
                valueColor = AccentBlue,
                modifier = Modifier.weight(1f)
            )
            MetricSubBox(
                label = "WHtR",
                value = whtr?.let { String.format(Locale.US, "%.2f", it) } ?: "--",
                subtext = "Target <0.50",
                valueColor = if (whtr != null && whtr < 0.50) AccentGreen else AccentAmber,
                modifier = Modifier.weight(1f)
            )
        }

        val biaNote = scaleMetrics?.let {
            "Scale BIA ref: ${String.format(Locale.US, "%.1f", it.bodyFatPct)}% (±3–5% hydration noise)"
        }
        val tapeTime = anthro?.let { "Last tape: ${formatRelativeTime(it.timestamp)}" }
        val footnote = listOfNotNull(tapeTime, biaNote).joinToString(" • ")
        if (footnote.isNotEmpty()) {
            Text(
                text = footnote,
                fontSize = 11.sp,
                color = TextMuted,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
fun MetricSubBox(
    label: String,
    value: String,
    subtext: String,
    valueColor: Color = TextMain,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = BgSubtle,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label.uppercase(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = TextSub,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = valueColor,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = subtext,
                fontSize = 10.sp,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatRelativeTime(ts: String): String {
    return try {
        val parts = ts.split(Regex("[- :]"))
        if (parts.size >= 5) {
            val d = java.util.Calendar.getInstance().apply {
                set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), parts[3].toInt(), parts[4].toInt())
            }.time
            val diffMs = System.currentTimeMillis() - d.time
            val diffDays = (diffMs / (1000 * 60 * 60 * 24)).toInt()
            val timeStr = "${parts[1]}/${parts[2]} ${parts[3]}:${parts[4]}"
            when {
                diffDays == 0 -> "Today ($timeStr)"
                diffDays == 1 -> "Yesterday ($timeStr)"
                else -> "${diffDays}d ago ($timeStr)"
            }
        } else ts
    } catch (_: Exception) {
        ts
    }
}
