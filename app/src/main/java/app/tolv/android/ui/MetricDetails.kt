package app.tolv.android.ui

enum class MetricDetailType(
    val icon: String,
    val title: String,
    val badge: String,
    val description: String,
    val formula: String,
    val importance: String,
    val referenceRange: String
) {
    TOTAL_MASS(
        icon = "⚖️",
        title = "Body Mass & EWMA Trend",
        badge = "Load Cell • α = 0.15 EWMA",
        description = "Tracks raw daily scale mass alongside an Exponentially Weighted Moving Average (EWMA) across morning canonical weigh-ins so daily water and gut fluctuations don't mask your true weight direction.",
        formula = "Trend(t) = 0.15 × Mass(t) + 0.85 × Trend(t-1)\nWeekly Rate = (Trend_last - Trend_first) / (SpanDays / 7)",
        importance = "Day-to-day swings of 1–2 kg are predominantly glycogen-bound water (~3 g water per g glycogen), sodium, or food volume. Judge fat loss over 2–4 weeks using the EWMA trend and weekly pace.",
        referenceRange = "Sustainable fat-loss pace: ~0.5% to 1.0% body mass per week (~0.5–1.0 kg/wk at ~100 kg)."
    ),
    BODY_FAT(
        icon = "📏",
        title = "Body Fat Estimate (Tape vs. Scale BIA)",
        badge = "US Navy + RFM Primary • BIA Secondary",
        description = "Uses tape circumference models (US Navy + Relative Fat Mass) as your primary estimate once waist and neck are logged, because foot-to-foot BIA passes 50 kHz current only through your legs and pelvis and shifts ±3–5% with hydration and skin temperature.",
        formula = "Tape Estimate = Average(US Navy %, RFM %)\n1. US Navy: 86.010×log10(Waist - Neck) - 70.041×log10(Height) + 36.76 (in)\n2. RFM (NHANES DXA-calibrated): 64 - 20 × (Height / Waist)\nReference only: Xiaomi 50 kHz footpad BIA (±3.0% SEE vs DXA)",
        importance = "Tape measures are immune to daily hydration drift. Pure-BMI estimators like CUN-BAE are excluded because they cannot distinguish muscle from fat.",
        referenceRange = "Target WHtR < 0.50 (Waist < half your height) • Healthy Adult Male: 14% – 22%."
    ),
    CARDIO(
        icon = "🌙",
        title = "Sleep & Resting Tone",
        badge = "Fitbit & Health Connect PPG",
        description = "Monitors nocturnal sleep duration, sleeping average and nadir heart rate, resting heart rate (RHR), and nocturnal HRV (RMSSD) synced from your wearable via Android Health Connect.",
        formula = "• Sleep Duration = End Time - Start Time\n• Sleep Nadir HR = Min BPM during sleep session\n• Resting HR = Fitbit 24h baseline\n• HRV = RMSSD (root mean square of successive differences)",
        importance = "Nocturnal heart rate and HRV reflect autonomic recovery free from daytime movement and postural noise. Multi-day upward RHR shifts or suppressed HRV signal accumulated training or life stress.",
        referenceRange = "Resting HR: 50 – 75 bpm • Athletic: <55 bpm • Sleep: 7 – 9 hours."
    ),
    ACTIVITY(
        icon = "👟",
        title = "Daily Steps & Activity",
        badge = "Health Connect Raw Telemetry",
        description = "Shows directly measured daily step counts and logged workout sessions from Fitbit / Health Connect (Yesterday, 7-day rolling average, and today live) without synthetic calorie inflation.",
        formula = "Steps & Workouts read directly from Health Connect\n7d Average = Mean daily steps across the last 7 completed days",
        importance = "Wristbands and BMR × multiplier equations often misestimate workout calories by ±300–500 kcal. Tracking raw step volume plus weight trend over 2–4 weeks gives you true feedback on your energy balance without guessing phantom burn.",
        referenceRange = "General active baseline: 8,000 – 12,000 steps/day."
    ),
    MUSCLE_PRESERVATION(
        icon = "🛡️",
        title = "Fat vs. Muscle Preservation",
        badge = "Strength + Waist + Weight Pace",
        description = "Single-frequency bathroom BIA scales cannot resolve muscle gain or loss during a cut because lower-limb impedance shifts with glycogen, water, and skin temperature. Instead, Tolv cross-checks three direct, real-world signals.",
        formula = "1. Weekly Loss Pace: EWMA Δ / weeks (Safe ceiling ≤ 1.0 kg/wk)\n2. Waist Δ: Latest waist vs baseline within 60d (~1 cm ≈ 0.7–1.0 kg fat)\n3. Gym Strength: Session best Epley e1RM = Weight × (1 + Reps/30) across weighted lifts (Held ≥ -2.5%)\n4. Tape Lean Mass (months trend): Trend Weight × (1 - Tape BF%)",
        importance = "If your weight trend drops at 0.3–1.0 kg/wk, your waist shrinks, and your gym lifts stay flat or rise, you are preserving muscle and losing fat — even if a scale's BIA number bounces around.",
        referenceRange = "Retaining ≥ 97.5% baseline lift e1RM while waist & weight decline indicates successful muscle preservation."
    ),
    ANTHROPOMETRICS(
        icon = "📐",
        title = "Tape Circumferences & Body Composition",
        badge = "US Navy • RFM • WHtR",
        description = "Tracks waist, neck, and optional hip circumferences to compute Waist-to-Height Ratio (WHtR), US Navy Body Fat %, and DXA-calibrated Relative Fat Mass (RFM), avoiding both hydration bias (BIA) and muscularity blindness (BMI).",
        formula = "1. WHtR = Waist / Height (Target < 0.50)\n2. US Navy (Hodgdon & Beckett 1984)\n3. RFM (Woolcott & Bergman 2018): 64 - 20 × (Height / Waist) [M]",
        importance = "Measure waist weekly at the navel on a relaxed normal exhale. Combine with 30-day weight trend and gym strength to evaluate body recomposition reliably.",
        referenceRange = "Target WHtR < 0.50 (Waist < half your height)."
    )
}
