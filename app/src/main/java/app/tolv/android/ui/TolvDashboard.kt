package app.tolv.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tolv.android.AnthropometricMetrics
import app.tolv.android.BiometricsInsights
import app.tolv.android.DynamicCardioMetrics
import app.tolv.android.GymWorkout
import app.tolv.android.ScientificMetrics
import app.tolv.android.UserProfile
import app.tolv.android.WeightTrendPoint
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TolvDashboard(
    activeProfile: UserProfile,
    isProfileConfigured: Boolean = true,
    scaleMetrics: ScientificMetrics?,
    cardioMetrics: DynamicCardioMetrics?,
    anthroMetrics: AnthropometricMetrics?,
    anthroHistory: List<AnthropometricMetrics>,
    completedWorkouts: List<GymWorkout>,
    trendMassKg: Double?,
    scanStatus: String,
    isScanning: Boolean,
    history: List<JSONObject>,
    onWeighInClick: () -> Unit,
    onSyncClick: () -> Unit,
    onStopScanClick: () -> Unit,
    onSaveProfile: (UserProfile) -> Unit,
    onExportBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onSaveTape: (waist: Double, neck: Double, hip: Double?) -> Unit,
    onSaveManual: (weightKg: Double, impedanceOhm: Int?) -> Unit,
    onDeleteMeasurement: ((Long) -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {}
) {
    var activeDetail by remember { mutableStateOf<MetricDetailType?>(null) }
    var showTapeSheet by remember { mutableStateOf(false) }
    var showManualSheet by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var hasAutoPromptedProfile by remember { mutableStateOf(false) }

    LaunchedEffect(isProfileConfigured) {
        if (!isProfileConfigured && !hasAutoPromptedProfile) {
            hasAutoPromptedProfile = true
            showProfileSheet = true
        }
    }

    // 30-day weight trend summary for the Muscle Preservation check
    val trendSummary30d = remember(history) {
        val all = parseDailyWeightPoints(history).map {
            WeightTrendPoint(it.epochDays, it.weightKg, it.trendMassKg)
        }
        val cutoff = (all.lastOrNull()?.epochDays ?: 0L) - 30L
        val recent = all.filter { it.epochDays >= cutoff }
        BiometricsInsights.computeWeightTrendSummary(if (recent.size >= 2) recent else all)
    }

    val waistDeltaCm = remember(anthroHistory) {
        BiometricsInsights.computeWaistDeltaCm(anthroHistory)
    }
    val strengthSummary = remember(completedWorkouts) {
        BiometricsInsights.computeStrengthRetention(completedWorkouts)
    }
    val refWeightKg = trendMassKg ?: scaleMetrics?.massKg
    val tapeSummary = remember(activeProfile, anthroMetrics, refWeightKg) {
        BiometricsInsights.computeTapeBodyFat(activeProfile, anthroMetrics, refWeightKg)
    }

    Scaffold(
        containerColor = BgBase,
        bottomBar = bottomBar,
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
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Tolv",
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = (-0.5).sp,
                                color = TextMain
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgSubtle,
                                modifier = Modifier.clickable { showProfileSheet = true }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Profile Settings",
                                    tint = TextSub,
                                    modifier = Modifier.padding(5.dp).size(15.dp)
                                )
                            }
                        }
                        val showStatus = isScanning ||
                            scanStatus.contains("scan", ignoreCase = true) ||
                            scanStatus.contains("locked", ignoreCase = true) ||
                            scanStatus.contains("ignored", ignoreCase = true) ||
                            scanStatus.contains("reading", ignoreCase = true) ||
                            scanStatus.contains("live", ignoreCase = true) ||
                            scanStatus.contains("error", ignoreCase = true) ||
                            scanStatus.contains("bluetooth", ignoreCase = true) ||
                            scanStatus.contains("failed", ignoreCase = true)
                        Text(
                            text = if (showStatus) scanStatus else "Biometrics",
                            fontSize = 12.sp,
                            color = if (isScanning) AccentAmber else TextSub,
                            fontWeight = if (isScanning) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isScanning) {
                            FilledTonalButton(
                                onClick = onStopScanClick,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AccentRedSubtle,
                                    contentColor = AccentRed
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text(
                                    text = "Stop",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onWeighInClick,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AccentGreenSubtle,
                                    contentColor = AccentGreen
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text(
                                    text = "Weigh In",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            FilledTonalButton(
                                onClick = onSyncClick,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AccentBlueSubtle,
                                    contentColor = AccentBlue
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text(
                                    text = "Sync ↻",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!isProfileConfigured) {
                Surface(
                    onClick = { showProfileSheet = true },
                    shape = RoundedCornerShape(14.dp),
                    color = AccentAmberSubtle,
                    border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = "Finish Profile Setup",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextMain
                            )
                            Text(
                                text = "Set height, age, and scale weight filter so shared BLE scales ignore other people.",
                                fontSize = 11.sp,
                                color = TextSub,
                                lineHeight = 15.sp
                            )
                        }
                        FilledTonalButton(
                            onClick = { showProfileSheet = true },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = AccentAmber.copy(alpha = 0.18f),
                                contentColor = AccentAmber
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(text = "Set Up", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 1. Core 2x2 Grid (Weight, Waist, Body Fat, Activity)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    TotalMassCard(
                        metrics = scaleMetrics,
                        trendMassKg = trendMassKg,
                        onClick = { activeDetail = MetricDetailType.TOTAL_MASS }
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    WaistCard(
                        profile = activeProfile,
                        anthro = anthroMetrics,
                        onClick = { showTapeSheet = true }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    BodyFatCard(
                        profile = activeProfile,
                        metrics = scaleMetrics,
                        anthro = anthroMetrics,
                        onClick = { activeDetail = MetricDetailType.BODY_FAT }
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    ActivityStepsCard(
                        cardio = cardioMetrics,
                        onClick = { activeDetail = MetricDetailType.ACTIVITY }
                    )
                }
            }

            // 2. Weight / Waist Trend Chart
            TrendGraphCard(
                history = history,
                anthroHistory = anthroHistory,
                targetWaistCm = activeProfile.heightCm * 0.50
            )

            // 3. Sleep & Resting Tone
            CardioToneCard(
                cardio = cardioMetrics,
                onClick = { activeDetail = MetricDetailType.CARDIO }
            )

            // 4. Fat vs. Muscle Check (Loss Pace, Waist Δ, Strength Retention)
            MusclePreservationCard(
                trendSummary = trendSummary30d,
                waistDeltaCm = waistDeltaCm,
                strengthSummary = strengthSummary,
                tapeLeanMassKg = tapeSummary.tapeLeanMassKg,
                onClick = { activeDetail = MetricDetailType.MUSCLE_PRESERVATION }
            )

            // 5. Tape & Body Fat (Navy + RFM + WHtR, BIA as noisy reference)
            BodyGeometryTapeCard(
                profile = activeProfile,
                scaleMetrics = scaleMetrics,
                anthro = anthroMetrics,
                refWeightKg = refWeightKg,
                onLogTapeClick = { showTapeSheet = true },
                onInfoClick = { activeDetail = MetricDetailType.ANTHROPOMETRICS }
            )

            // 6. Recent Weigh-In History
            RecentWeighInCard(
                history = history,
                onManualClick = { showManualSheet = true },
                onDeleteClick = onDeleteMeasurement
            )

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    activeDetail?.let { detail ->
        MetricDetailBottomSheet(
            detail = detail,
            onDismiss = { activeDetail = null }
        )
    }

    if (showTapeSheet) {
        TapeInputBottomSheet(
            initialWaist = anthroMetrics?.waistCm,
            initialNeck = anthroMetrics?.neckCm,
            initialHip = anthroMetrics?.hipCm,
            heightCm = activeProfile.heightCm,
            isMale = activeProfile.isMale,
            scaleFatPct = scaleMetrics?.bodyFatPct,
            onSave = onSaveTape,
            onDismiss = { showTapeSheet = false }
        )
    }

    if (showManualSheet) {
        ManualEntryBottomSheet(
            onSave = onSaveManual,
            onDismiss = { showManualSheet = false }
        )
    }

    if (showProfileSheet) {
        ProfileSettingsBottomSheet(
            profile = activeProfile,
            isFirstSetup = !isProfileConfigured,
            onSave = onSaveProfile,
            onExportBackup = onExportBackup,
            onRestoreBackup = onRestoreBackup,
            onDismiss = { showProfileSheet = false }
        )
    }
}
