package app.tolv.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tolv.android.BiophysicsEngine
import app.tolv.android.UserProfile
import kotlin.math.round

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetricDetailBottomSheet(
    detail: MetricDetailType,
    onDismiss: () -> Unit
) {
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
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text = detail.icon, fontSize = 24.sp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detail.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain
                    )
                    StatusBadge(text = detail.badge, bgColor = AccentBlueSubtle, textColor = AccentBlue)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            SectionLabel("SCIENTIFIC EXPLANATION")
            Text(text = detail.description, fontSize = 13.sp, color = TextMain, lineHeight = 18.sp)

            Spacer(modifier = Modifier.height(12.dp))

            SectionLabel("FORMULA & MODEL")
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = BgSubtle,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = detail.formula,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AccentPurple,
                    modifier = Modifier.padding(10.dp),
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            SectionLabel("PHYSIOLOGICAL CONTEXT")
            Text(text = detail.importance, fontSize = 13.sp, color = TextMain, lineHeight = 18.sp)

            Spacer(modifier = Modifier.height(12.dp))

            SectionLabel("PHYSIOLOGICAL REFERENCE RANGE")
            Text(text = detail.referenceRange, fontSize = 13.sp, color = TextSub, lineHeight = 18.sp)

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = TextMain)
            ) {
                Text(text = "Got It", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TapeInputBottomSheet(
    initialWaist: Double?,
    initialNeck: Double?,
    initialHip: Double?,
    heightCm: Double,
    isMale: Boolean,
    scaleFatPct: Double?,
    onSave: (waist: Double, neck: Double, hip: Double?) -> Unit,
    onDismiss: () -> Unit
) {
    var waistText by remember { mutableStateOf(initialWaist?.toString() ?: "") }
    var neckText by remember { mutableStateOf(initialNeck?.toString() ?: "") }
    var hipText by remember { mutableStateOf(initialHip?.toString() ?: "") }
    var showGuide by remember { mutableStateOf(initialWaist == null) }

    val neckFocus = remember { FocusRequester() }
    val hipFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    val waist = waistText.trim().replace(',', '.').toDoubleOrNull()
    val neck = neckText.trim().replace(',', '.').toDoubleOrNull()
    val hip = if (isMale) null else hipText.trim().replace(',', '.').toDoubleOrNull()

    val isWaistValid = waist != null && waist in 40.0..200.0
    val isNeckValid = neck != null && neck in 20.0..80.0
    val isHipValid = isMale || (hip != null && hip in 50.0..200.0)
    val canSave = isWaistValid && isNeckValid && isHipValid

    val liveNavyFat: Double? = if (waist != null && neck != null && waist > 30.0 && neck > 15.0) {
        BiophysicsEngine.calculateNavyBodyFatPct(
            isMale = isMale,
            heightCm = heightCm,
            waistCm = waist,
            neckCm = neck,
            hipCm = hip
        )
    } else null

    val liveRfmFat: Double? = if (waist != null && waist > 30.0) {
        BiophysicsEngine.calculateRfmBodyFatPct(
            isMale = isMale,
            heightCm = heightCm,
            waistCm = waist
        )
    } else null

    val liveAvgFat: Double? = if (liveNavyFat != null && liveRfmFat != null) {
        round(((liveNavyFat + liveRfmFat) / 2.0) * 10.0) / 10.0
    } else null

    val liveWhtr: Double? = if (waist != null && waist > 30.0) waist / heightCm else null

    fun submitIfValid() {
        if (canSave) {
            focusManager.clearFocus()
            onSave(waist!!, neck!!, hip)
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BgCard,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(text = "📏", fontSize = 20.sp)
                    Text(
                        text = "Log Tape",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextMain
                    )
                }
                Text(
                    text = "Morning • Post-Bathroom",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentAmber
                )
            }

            // Side-by-side compact inputs stay cleanly above the keyboard
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = waistText,
                    onValueChange = { waistText = it },
                    label = { Text("Waist @ Navel (cm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { neckFocus.requestFocus() }
                    ),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = neckText,
                    onValueChange = { neckText = it },
                    label = { Text("Neck (cm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = if (isMale) ImeAction.Done else ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { if (!isMale) hipFocus.requestFocus() },
                        onDone = { focusManager.clearFocus() }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(neckFocus)
                )
            }

            if (!isMale) {
                OutlinedTextField(
                    value = hipText,
                    onValueChange = { hipText = it },
                    label = { Text("Hip (cm, widest glutes)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(hipFocus)
                )
            }

            // Collapsible 5-step measurement protocol
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgSubtle,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showGuide = !showGuide }
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "How to measure accurately (±0.3 cm)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentBlue
                        )
                        Text(
                            text = if (showGuide) "Hide ▲" else "Show ▼",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSub
                        )
                    }
                    if (showGuide) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val tips = listOf(
                            "1. When: Same time weekly — morning after bathroom, before food or water.",
                            "2. Landmark: Center of belly button (navel). Use a mirror so back stays level.",
                            "3. Breathing: Normal breath in → let it fall out naturally (don't suck in or force-blow) → read at the pause.",
                            "4. Tension: Snug on bare skin with zero pinching/indentation.",
                            "5. Repeatability: Measure twice; if >0.5 cm apart, take a 3rd & use middle value. Neck barely changes — re-check monthly."
                        )
                        tips.forEach { tip ->
                            Text(
                                text = tip,
                                fontSize = 11.sp,
                                color = TextSub,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
                        }
                    }
                }
            }

            // Live Calculation Preview
            if (liveNavyFat != null && liveWhtr != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AccentBlueSubtle,
                    border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "TAPE ESTIMATE (NAVY + RFM)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentBlue
                            )
                            Text(
                                text = liveAvgFat?.let { "${String.format(java.util.Locale.US, "%.1f", it)}%" } ?: "--",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = AccentPurple
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Navy ${String.format(java.util.Locale.US, "%.1f", liveNavyFat)}% • RFM ${liveRfmFat?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "--"}%",
                                fontSize = 11.sp,
                                color = TextMain
                            )
                            Text(
                                text = "WHtR ${String.format(java.util.Locale.US, "%.2f", liveWhtr)} (<0.50)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentBlue
                            )
                        }
                        if (scaleFatPct != null && liveAvgFat != null) {
                            val diff = liveAvgFat - scaleFatPct
                            val sign = if (diff > 0) "+" else ""
                            Text(
                                text = "Scale BIA: ${String.format(java.util.Locale.US, "%.1f", scaleFatPct)}% (Δ $sign${String.format(java.util.Locale.US, "%.1f", diff)}%)",
                                fontSize = 11.sp,
                                color = TextSub
                            )
                        }
                    }
                }
            }

            Button(
                onClick = { submitIfValid() },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen)
            ) {
                Text(text = "Save Tape Measurement", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualEntryBottomSheet(
    onSave: (weightKg: Double, impedanceOhm: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var weightText by remember { mutableStateOf("") }
    var impText by remember { mutableStateOf("") }
    val impFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    val weight = weightText.trim().replace(',', '.').toDoubleOrNull()
    val imp = impText.trim().toIntOrNull()
    val isWeightValid = weight != null && weight in 30.0..250.0
    val isImpValid = impText.isBlank() || (imp != null && imp in 150..1500)

    fun submitIfValid() {
        if (isWeightValid && isImpValid) {
            focusManager.clearFocus()
            onSave(weight!!, if (impText.isBlank()) null else imp)
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BgCard,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                text = "Log Manual Weigh-In",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TextMain
            )
            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = weightText,
                onValueChange = { weightText = it },
                label = { Text("Weight (kg)") },
                placeholder = { Text("e.g. 99.7") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(
                    onNext = { impFocus.requestFocus() }
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = impText,
                onValueChange = { impText = it },
                label = { Text("Bioimpedance (Ω, optional)") },
                placeholder = { Text("Leave blank if unknown") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { submitIfValid() }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(impFocus)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { submitIfValid() },
                enabled = isWeightValid && isImpValid,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen)
            ) {
                Text(text = "Save Entry", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSettingsBottomSheet(
    profile: UserProfile,
    isFirstSetup: Boolean = false,
    onSave: (UserProfile) -> Unit,
    onExportBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var nameText by remember { mutableStateOf(profile.name) }
    var isMale by remember { mutableStateOf(profile.isMale) }
    var heightText by remember { mutableStateOf(profile.heightCm.toInt().toString()) }
    var ageText by remember { mutableStateOf(profile.age.toString()) }
    var minKgText by remember { mutableStateOf(profile.minWeightKg.toInt().toString()) }
    var maxKgText by remember { mutableStateOf(profile.maxWeightKg.toInt().toString()) }
    var vo2Text by remember { mutableStateOf(profile.vo2Max.toInt().toString()) }
    var rhrText by remember { mutableStateOf(profile.restingHr.toInt().toString()) }

    val focusManager = LocalFocusManager.current
    val nameTrim = nameText.trim()
    val heightCm = heightText.trim().replace(',', '.').toDoubleOrNull()
    val age = ageText.trim().toIntOrNull()
    val minKg = minKgText.trim().replace(',', '.').toDoubleOrNull()
    val maxKg = maxKgText.trim().replace(',', '.').toDoubleOrNull()
    val vo2 = vo2Text.trim().replace(',', '.').toDoubleOrNull() ?: profile.vo2Max
    val rhr = rhrText.trim().replace(',', '.').toDoubleOrNull() ?: profile.restingHr

    val isValid = nameTrim.isNotEmpty() &&
        heightCm != null && heightCm in 100.0..250.0 &&
        age != null && age in 13..100 &&
        minKg != null && maxKg != null && minKg in 20.0..250.0 && maxKg in minKg..300.0 &&
        vo2 in 15.0..95.0 &&
        rhr in 30.0..120.0

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BgCard,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isFirstSetup) "Set Up Your Profile" else "Profile Settings",
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextMain
            )
            if (isFirstSetup) {
                Text(
                    text = "Sets accurate tape formulas and filters other household members on shared BLE scales.",
                    fontSize = 12.sp,
                    color = TextSub,
                    lineHeight = 16.sp
                )
            }

            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                label = { Text("Profile Name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(true to "Male", false to "Female").forEach { (maleOption, label) ->
                    val selected = isMale == maleOption
                    FilledTonalButton(
                        onClick = { isMale = maleOption },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (selected) AccentBlueSubtle else BgSubtle,
                            contentColor = if (selected) AccentBlue else TextSub
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = label, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = heightText,
                    onValueChange = { heightText = it },
                    label = { Text("Height (cm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = ageText,
                    onValueChange = { ageText = it },
                    label = { Text("Age") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Scale Weight Filter (ignores other people on shared BLE scales)",
                    fontSize = 11.sp,
                    color = TextSub
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = minKgText,
                        onValueChange = { minKgText = it },
                        label = { Text("Min Weight (kg)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxKgText,
                        onValueChange = { maxKgText = it },
                        label = { Text("Max Weight (kg)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = vo2Text,
                    onValueChange = { vo2Text = it },
                    label = { Text("VO2max (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = rhrText,
                    onValueChange = { rhrText = it },
                    label = { Text("Resting HR (bpm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier.weight(1f)
                )
            }

            Button(
                onClick = {
                    if (isValid) {
                        focusManager.clearFocus()
                        onSave(
                            UserProfile(
                                name = nameTrim,
                                heightCm = heightCm!!,
                                age = age!!,
                                isMale = isMale,
                                minWeightKg = minKg!!,
                                maxWeightKg = maxKg!!,
                                vo2Max = vo2,
                                restingHr = rhr
                            )
                        )
                        onDismiss()
                    }
                },
                enabled = isValid,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen)
            ) {
                Text(text = "Save Profile", fontWeight = FontWeight.Bold)
            }

            if (!isFirstSetup) {
                HorizontalDivider(color = BorderColor, modifier = Modifier.padding(top = 4.dp))
                Text(
                    text = "LOCAL BACKUP (.JSON)",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    color = TextSub
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onExportBackup,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AccentBlueSubtle,
                            contentColor = AccentBlue
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = "Export JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    FilledTonalButton(
                        onClick = { showRestoreConfirm = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = BgSubtle,
                            contentColor = TextMain
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = "Restore JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            containerColor = BgCard,
            title = {
                Text("Restore Backup?", fontWeight = FontWeight.Bold, color = TextMain)
            },
            text = {
                Text(
                    "Importing a JSON backup replaces your current weigh-ins, tape logs, routines, and workout history with the backup contents.",
                    fontSize = 13.sp,
                    color = TextSub
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreConfirm = false
                        onDismiss()
                        onRestoreBackup()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White)
                ) {
                    Text("Choose File", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) {
                    Text("Cancel", color = TextSub)
                }
            }
        )
    }
}

@Composable
private fun SectionLabel(label: String) {
    Text(
        text = label,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.5.sp,
        color = TextSub,
        modifier = Modifier.padding(bottom = 3.dp)
    )
}
