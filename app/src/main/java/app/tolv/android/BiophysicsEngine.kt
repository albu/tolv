package app.tolv.android

import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.math.PI
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sqrt

object BiophysicsEngine {

    val DEFAULT_PROFILE = ProfileRepository.DEFAULT_PROFILE

    fun calculate(profile: UserProfile, weightKg: Double, impedanceOhm: Int): ScientificMetrics {
        val h = profile.heightCm
        val w = weightKg
        val a = profile.age.toDouble()
        val z = impedanceOhm.toDouble().coerceIn(150.0, 1500.0)
        val hM = h / 100.0
        val hMSq = hM * hM

        // 1. Conductor Resistance Index (cm² / Ω)
        val resistanceIndex = round(((h * h) / z) * 10.0) / 10.0

        // 2. Fat-Free Mass (Xiaomi Mi Body Composition Scale 2 - XMTZC05HM Hardware Calibration)
        // Calibrated specifically for the scale's dry stainless steel footpad contact electrodes
        var ffm = (h * 9.058 / 100.0) * hM + (w * 0.32) + 12.226 - (z * 0.0068) - (a * 0.0542)
        ffm = ffm.coerceIn(10.0, w - 2.0)

        // 3. Body Fat % (Hardware demographic calibration)
        val rawFatPct = if (profile.isMale) {
            val adjust = 0.8
            val coeff = if (w < 61.0) 0.98 else 1.0
            (1.0 - ((ffm - adjust) * coeff / w)) * 100.0
        } else {
            val adjust = if (a <= 49.0) 9.25 else 7.25
            var coeff = 1.0
            if (w > 60.0) {
                coeff = 0.96 * if (h > 160.0) 1.03 else 1.0
            } else if (w < 50.0) {
                coeff = 1.02 * if (h > 160.0) 1.03 else 1.0
            }
            (1.0 - ((ffm - adjust) * coeff / w)) * 100.0
        }
        val fatPct = round(rawFatPct.coerceIn(4.0, 65.0) * 10.0) / 10.0
        val fatMassKg = round(w * fatPct / 100.0 * 10.0) / 10.0
        val ffmActual = round(max(10.0, w - fatMassKg) * 10.0) / 10.0

        // Standard Estimation Uncertainty (SEE vs DXA reference):
        // Standard error of estimate for consumer foot-to-foot BIA is ±3.0% body fat and ±2.5 kg FFM
        val ffmCiLowerKg = round(max(10.0, ffmActual - 2.5) * 10.0) / 10.0
        val ffmCiUpperKg = round((ffmActual + 2.5) * 10.0) / 10.0
        val fatPctCiLower = round(max(4.0, fatPct - 3.0) * 10.0) / 10.0
        val fatPctCiUpper = round((fatPct + 3.0) * 10.0) / 10.0

        // 4. Skeletal Muscle Mass (SMM)
        // Adapted from Janssen et al. (2000) / Kim et al. (2002) supine whole-body tetrapolar BIA MRI model.
        // Note: Foot-to-foot dry-electrode impedance is an approximation for lower-body conductance, so output is bounded to ≤65% of FFM.
        val sexFactor = if (profile.isMale) 1.0 else 0.0
        val rawSmm = (resistanceIndex * 0.401) + (sexFactor * 3.825) - (a * 0.071) + 5.102
        // Physiological ceiling: skeletal muscle comprises up to ~65% of FFM (remaining 35% is skeleton, organs, skin)
        val skeletalMuscleMassKg = round(rawSmm.coerceIn(10.0, ffmActual * 0.65) * 10.0) / 10.0
        val skeletalMuscleIndex = round((skeletalMuscleMassKg / hMSq) * 10.0) / 10.0
        val muscleFractionPct = round((skeletalMuscleMassKg / w * 100.0) * 10.0) / 10.0

        // 5. Anthropometric Muscularity: Fat-Free Mass Index (FFMI)
        val bmi = round((w / hMSq) * 10.0) / 10.0
        val rawFfmi = round((ffmActual / hMSq) * 10.0) / 10.0

        // Stature normalization:
        // Males normalized to 1.80m baseline (Kouri et al. 1995)
        // Females normalized to 1.65m reference baseline (heuristic analog of Kouri et al. 1995; Schutz et al. 2002 did not derive a female stature slope)
        val (ffmiNorm, ffmiClassification) = if (profile.isMale) {
            val norm = round((rawFfmi + 6.1 * (1.80 - hM)) * 10.0) / 10.0
            val label = when {
                norm >= 24.0 -> "Near Natural Ceiling (≥24)"
                norm >= 21.5 -> "High Muscularity (21.5–24)"
                norm >= 19.0 -> "Athletic Frame (19–21.5)"
                norm >= 17.5 -> "Solid Natural Base (17.5–19)"
                else -> "Below Average (<17.5)"
            }
            Pair(norm, label)
        } else {
            val norm = round((rawFfmi + 5.5 * (1.65 - hM)) * 10.0) / 10.0
            val label = when {
                norm >= 19.0 -> "Near Natural Ceiling (≥19)"
                norm >= 17.0 -> "High Muscularity (17–19)"
                norm >= 15.5 -> "Athletic Frame (15.5–17)"
                norm >= 14.0 -> "Standard Natural Base (14–15.5)"
                else -> "Below Average (<14)"
            }
            Pair(norm, label)
        }

        // 6. Fluid Compartment: Total Body Water (TBW)
        // Adapted from Sun et al. (2003) / Kushner & Schoeller (1986) whole-body BIA dilution equations, bounded to physiological FFM hydration (65–78%).
        val rawTbw = if (profile.isMale) {
            1.20 + (0.450 * resistanceIndex) + (0.174 * w)
        } else {
            3.75 + (0.450 * resistanceIndex) + (0.113 * w)
        }
        val totalBodyWaterLiters = round(rawTbw.coerceIn(ffmActual * 0.65, ffmActual * 0.78) * 10.0) / 10.0
        val hydrationPct = round((totalBodyWaterLiters / w * 100.0) * 10.0) / 10.0

        // 7. Metabolic Energetics (Katch-McArdle Formula based on active lean tissue mass)
        // BMR = 370 + (21.6 × FFM)
        val ree = round(370.0 + (21.6 * ffmActual))
        val tdeeSedentary = round(ree * 1.20)
        val tdeeModerate = round(ree * 1.55)

        // 8. Target Roadmaps (Iso-Lean Benchmark: theoretical mass targets assuming lean mass preservation)
        // Target Mass = FFM / (1.0 - Target_BF_Fraction)
        val targetMass20 = round((ffmActual / 0.80) * 10.0) / 10.0
        val delta20 = round(max(0.0, w - targetMass20) * 10.0) / 10.0

        val targetMass18 = round((ffmActual / 0.82) * 10.0) / 10.0
        val delta18 = round(max(0.0, w - targetMass18) * 10.0) / 10.0

        val targetMass15 = round((ffmActual / 0.85) * 10.0) / 10.0
        val delta15 = round(max(0.0, w - targetMass15) * 10.0) / 10.0

        // Evidence-based nutrition targets:
        val recommendedDeficit = 500.0
        val proteinTarget = round(ffmActual * 2.0)

        return ScientificMetrics(
            userName = profile.name,
            massKg = round(w * 10.0) / 10.0,
            impedanceOhm = impedanceOhm,
            resistanceIndex = resistanceIndex,
            fatFreeMassKg = ffmActual,
            ffmCiLowerKg = ffmCiLowerKg,
            ffmCiUpperKg = ffmCiUpperKg,
            fatMassKg = fatMassKg,
            bodyFatPct = fatPct,
            fatPctCiLower = fatPctCiLower,
            fatPctCiUpper = fatPctCiUpper,
            skeletalMuscleMassKg = skeletalMuscleMassKg,
            skeletalMuscleIndex = skeletalMuscleIndex,
            muscleFractionPct = muscleFractionPct,
            bmi = bmi,
            ffmiRaw = rawFfmi,
            ffmiNormalized = ffmiNorm,
            ffmiClassification = ffmiClassification,
            totalBodyWaterLiters = totalBodyWaterLiters,
            hydrationPct = hydrationPct,
            restingEnergyExpenditureKcal = ree,
            tdeeSedentaryKcal = tdeeSedentary,
            tdeeModeratelyActiveKcal = tdeeModerate,
            targetMassAt20PctFat = targetMass20,
            deltaMassTo20PctKg = delta20,
            targetMassAt18PctFat = targetMass18,
            deltaMassTo18PctKg = delta18,
            targetMassAt15PctFat = targetMass15,
            deltaMassTo15PctKg = delta15,
            dailyRecommendedDeficitKcal = recommendedDeficit,
            dailyProteinTargetGrams = proteinTarget
        )
    }

    fun calculateCardio(
        ffmKg: Double,
        weightKg: Double = 75.0,
        impedanceOhm: Int,
        rhrBpm: Double? = null,
        sleepingRhr: Double? = null,
        sleepAvgHr: Double? = null,
        sleepMinutes: Long? = null,
        sleepStartTimeIso: String? = null,
        sleepEndTimeIso: String? = null,
        hrvRmssd: Double? = null,
        @Suppress("UNUSED_PARAMETER")
        calories: Double? = null,
        activeCalories: Double? = null,
        steps: Long? = null,
        workoutMinutes: Long? = null,
        workoutTitle: String? = null,
        spo2: Double? = null,
        wakeEpochMs: Long? = null,
        isMale: Boolean = true,
        heightCm: Double = if (isMale) 178.0 else 165.0,
        yesterdaySteps: Long? = null,
        yesterdayCalories: Double? = null,
        yesterdayWorkoutMinutes: Long? = null,
        yesterdayWorkoutTitle: String? = null,
        avgDailySteps7d: Long? = null,
        avgDailyBurn7d: Double? = null
    ): DynamicCardioMetrics {
        // Base metabolic rate (Katch-McArdle)
        val baseBmrKcal = round(370.0 + (21.6 * ffmKg))
        val tefKcal = round(baseBmrKcal * 0.10)
        val effectiveRhr = sleepingRhr ?: rhrBpm

        // Net Locomotion NEAT energetics (Margaria et al. 1963, Weyand et al. 2010):
        // Net cost of horizontal walking above resting metabolic baseline is ~0.50 kcal per kg bodyweight per km.
        // (Gross is ~0.75 kcal/kg/km, where ~0.25 is resting BMR already accounted for in baseBmrKcal).
        val strideLengthMeters = (heightCm / 100.0) * 0.425
        val stepsCount = steps ?: 0L
        val distanceKm = (stepsCount * strideLengthMeters) / 1000.0
        val stepsCalories = round(0.50 * weightKg * distanceKm)

        // Dedicated Workout Exercise Activity Thermogenesis (EAT):
        // Non-step workouts (Stationary Bike, Elliptical, Gym Lifting, Badminton)
        val weightFactor = (weightKg / 100.0).coerceIn(0.45, 1.6)
        val workoutMins = workoutMinutes ?: 0L
        val workoutCalPerMinute = when {
            workoutTitle?.contains("badminton", ignoreCase = true) == true -> 8.5 * weightFactor // ~510 kcal/hr at 100 kg
            workoutTitle?.contains("bike", ignoreCase = true) == true ||
            workoutTitle?.contains("bicycle", ignoreCase = true) == true -> 7.5 * weightFactor // ~450 kcal/hr at 100 kg
            workoutTitle?.contains("ellip", ignoreCase = true) == true -> 7.5 * weightFactor // ~450 kcal/hr at 100 kg
            workoutTitle?.contains("gym", ignoreCase = true) == true ||
            workoutTitle?.contains("weight", ignoreCase = true) == true ||
            workoutTitle?.contains("strength", ignoreCase = true) == true -> 5.5 * weightFactor // ~330 kcal/hr net at 100 kg
            else -> 6.0 * weightFactor
        }
        val isLocomotionWorkout = workoutTitle?.contains("walk", ignoreCase = true) == true ||
                                  workoutTitle?.contains("run", ignoreCase = true) == true
        val dedicatedWorkoutBurn = if (isLocomotionWorkout) 0.0 else round(workoutMins * workoutCalPerMinute)
        val physicalLocomotionBaseline = stepsCalories + dedicatedWorkoutBurn

        // Calibrated Active Energy:
        // Smartwatches with wrist PPG accurately measure cardiovascular sessions,
        // but frequently overestimate weightlifting/isometric exertion by 30-50% due to heart rate elevation
        // without proportional stroke volume.
        // We calibrate watch active burn by setting physical locomotion as the baseline floor,
        // and capping watch overestimation at a realistic physiological boundary.
        val rawActive = activeCalories ?: 0.0
        val effectiveActiveBurn = when {
            rawActive <= 0.0 -> physicalLocomotionBaseline
            physicalLocomotionBaseline <= 0.0 -> rawActive
            else -> {
                val maxAllowableWatchBurn = (physicalLocomotionBaseline * 1.35) + 100.0
                max(physicalLocomotionBaseline, min(rawActive, maxAllowableWatchBurn))
            }
        }

        // Contextual lower-limb conductivity & resting HR assessment:
        val resistanceIndex = (heightCm * heightCm) / impedanceOhm.toDouble()
        val expectedRi = if (isMale) {
            (heightCm / 175.0) * (heightCm / 175.0) * 65.0
        } else {
            (heightCm / 163.0) * (heightCm / 163.0) * 52.0
        }
        val rhrElevated = if (isMale) 72.0 else 76.0

        val (hydrationStatus, hydrationNote) = when {
            effectiveRhr != null && resistanceIndex < expectedRi * 0.90 && effectiveRhr >= rhrElevated -> Pair(
                "Lower Conductivity + Elevated HR",
                "Lower conductor index (${resistanceIndex.toInt()} vs ~${expectedRi.toInt()} cm²/Ω) alongside elevated resting heart rate (${effectiveRhr.toInt()} bpm) can reflect lower-limb fluid depletion or cold extremities. Foot-to-foot BIA body fat % may read higher."
            )
            resistanceIndex > expectedRi * 1.10 -> Pair(
                "Elevated Conductivity (Fluid Shift)",
                "Higher conductor index (${resistanceIndex.toInt()} vs ~${expectedRi.toInt()} cm²/Ω) reflects higher lower-limb electrolyte conductivity or fluid retention. Short-term weight swings are largely fluid."
            )
            else -> Pair(
                "Stable Conductivity Baseline",
                if (effectiveRhr != null) {
                    "Bioimpedance (${impedanceOhm} Ω, RI ${resistanceIndex.toInt()} cm²/Ω) and resting heart rate (${effectiveRhr.toInt()} bpm) are within your expected measurement range."
                } else {
                    "Bioimpedance (${impedanceOhm} Ω, RI ${resistanceIndex.toInt()} cm²/Ω) is within your expected measurement range."
                }
            )
        }

        // Circadian wake-time offset
        val nowMs = System.currentTimeMillis()
        val circadianMinutesPostWake = wakeEpochMs?.let { wake ->
            val diffMins = (nowMs - wake) / (1000 * 60)
            if (diffMins in 0..1440) diffMins else null
        }

        // Total daily expenditure: BMR + TEF + Dynamic Active Burn
        val sedentaryFloor = round(baseBmrKcal * 1.20)
        val dynamicBurn = round(baseBmrKcal + tefKcal + effectiveActiveBurn)
        val totalDailyExpenditure = max(sedentaryFloor, dynamicBurn)

        // Yesterday's Locomotion & Dedicated Workout Burn:
        val ySteps = yesterdaySteps ?: 0L
        val yDistKm = (ySteps * strideLengthMeters) / 1000.0
        val yStepsCal = round(0.50 * weightKg * yDistKm)
        val yWorkoutMins = yesterdayWorkoutMinutes ?: 0L
        val yWorkoutRate = when {
            yesterdayWorkoutTitle?.contains("badminton", ignoreCase = true) == true -> 8.5 * weightFactor
            yesterdayWorkoutTitle?.contains("bike", ignoreCase = true) == true ||
            yesterdayWorkoutTitle?.contains("bicycle", ignoreCase = true) == true -> 7.5 * weightFactor
            yesterdayWorkoutTitle?.contains("ellip", ignoreCase = true) == true -> 7.5 * weightFactor
            yesterdayWorkoutTitle?.contains("gym", ignoreCase = true) == true ||
            yesterdayWorkoutTitle?.contains("weight", ignoreCase = true) == true ||
            yesterdayWorkoutTitle?.contains("strength", ignoreCase = true) == true -> 5.5 * weightFactor
            else -> 6.0 * weightFactor
        }
        val isYLocomotion = yesterdayWorkoutTitle?.contains("walk", ignoreCase = true) == true ||
                            yesterdayWorkoutTitle?.contains("run", ignoreCase = true) == true
        val yDedicatedBurn = if (isYLocomotion) 0.0 else round(yWorkoutMins * yWorkoutRate)
        val yPhysicalBaseline = yStepsCal + yDedicatedBurn

        val rawYCal = yesterdayCalories ?: 0.0
        val yEffectiveActive = when {
            rawYCal <= 0.0 -> yPhysicalBaseline
            rawYCal > baseBmrKcal -> {
                // If yesterdayCalories is already total calories
                max(0.0, rawYCal - baseBmrKcal - tefKcal)
            }
            yPhysicalBaseline <= 0.0 -> rawYCal
            else -> {
                val maxAllowable = (yPhysicalBaseline * 1.35) + 100.0
                max(yPhysicalBaseline, min(rawYCal, maxAllowable))
            }
        }

        val calculatedYesterdayBurn = when {
            rawYCal > baseBmrKcal -> rawYCal
            ySteps > 0 || yWorkoutMins > 0 || rawYCal > 0.0 -> {
                max(sedentaryFloor, round(baseBmrKcal + tefKcal + yEffectiveActive))
            }
            else -> sedentaryFloor
        }

        // 7-day average expenditure:
        val avgSteps = avgDailySteps7d ?: (if (ySteps > 0) ySteps else stepsCount)
        val avgDistKm = (avgSteps * strideLengthMeters) / 1000.0
        val avgStepsCal = round(0.50 * weightKg * avgDistKm)
        val calculatedAvgBurn = if (avgSteps > 0) {
            max(sedentaryFloor, round(baseBmrKcal + tefKcal + avgStepsCal))
        } else {
            sedentaryFloor
        }
        val effectiveAvgBurn = avgDailyBurn7d ?: calculatedAvgBurn

        // Expected rate of loss with standard 500 kcal deficit:
        // Weekly fat loss = (Daily Deficit × 7) / 7700 kcal per kg adipose tissue
        val dailyDeficit = 500.0
        val weeklyDeficit = dailyDeficit * 7.0
        val expectedFatLoss = round((weeklyDeficit / 7700.0) * 100.0) / 100.0

        return DynamicCardioMetrics(
            restingHeartRateBpm = rhrBpm,
            sleepingHeartRateBpm = sleepingRhr,
            sleepAvgHeartRateBpm = sleepAvgHr,
            sleepMinutes = sleepMinutes,
            sleepStartTimeIso = sleepStartTimeIso,
            sleepEndTimeIso = sleepEndTimeIso,
            hrvRmssdMs = hrvRmssd,
            activeCaloriesKcal = effectiveActiveBurn,
            stepsCount = stepsCount,
            stepsCaloriesKcal = stepsCalories,
            workoutMinutes = workoutMinutes,
            workoutTitle = workoutTitle,
            totalCaloriesKcal = totalDailyExpenditure,
            spo2Pct = spo2,
            dynamicBmrKcal = baseBmrKcal,
            hydrationStatus = hydrationStatus,
            hydrationNote = hydrationNote,
            expectedFatLossKgPerWeek = expectedFatLoss,
            circadianMinutesPostWake = circadianMinutesPostWake,
            yesterdaySteps = ySteps,
            yesterdayCaloriesKcal = calculatedYesterdayBurn,
            yesterdayWorkoutMinutes = yWorkoutMins,
            yesterdayWorkoutTitle = yesterdayWorkoutTitle,
            avgDailySteps7d = avgSteps,
            avgDailyBurn7dKcal = effectiveAvgBurn
        )
    }

    fun isWithinProfileWeightRange(profile: UserProfile, weightKg: Double): Boolean {
        val lo = min(profile.minWeightKg, profile.maxWeightKg)
        val hi = max(profile.minWeightKg, profile.maxWeightKg)
        return weightKg in lo..hi
    }

    /**
     * US Navy Body Fat % (Hodgdon & Beckett 1984).
     * Inputs in centimeters are converted to inches before applying the imperial regression constants.
     */
    fun calculateNavyBodyFatPct(
        isMale: Boolean,
        heightCm: Double,
        waistCm: Double,
        neckCm: Double,
        hipCm: Double? = null
    ): Double {
        val hIn = heightCm / 2.54
        val wIn = waistCm / 2.54
        val nIn = neckCm / 2.54
        val hpIn = (hipCm ?: (waistCm * 1.2)) / 2.54
        val raw = if (isMale) {
            val delta = max(0.5, wIn - nIn)
            86.010 * log10(delta) - 70.041 * log10(hIn) + 36.76
        } else {
            val delta = max(0.5, wIn + hpIn - nIn)
            163.205 * log10(delta) - 97.684 * log10(hIn) - 78.387
        }
        return round(raw.coerceIn(4.0, 65.0) * 10.0) / 10.0
    }

    fun calculateAnthropometrics(
        profile: UserProfile,
        waistCm: Double,
        neckCm: Double,
        hipCm: Double? = null,
        customTimestamp: String? = null
    ): AnthropometricMetrics {
        val h = profile.heightCm
        val w = waistCm
        val n = neckCm
        val ts = customTimestamp ?: java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())

        // 1. US Navy Body Fat % (Hodgdon & Beckett 1984)
        val navyFatPct = calculateNavyBodyFatPct(profile.isMale, h, w, n, hipCm)

        // 2. Waist-to-Height Ratio (WHtR) - Ashwell et al.
        val rawWhtr = w / h
        val whtr = round(rawWhtr * 100.0) / 100.0
        val targetWaistCm = round((h * 0.50) * 10.0) / 10.0

        val whtrClassification = when {
            whtr < 0.40 -> "Underweight/Below Range (<0.40)"
            whtr < 0.50 -> "Optimal (<0.50)"
            whtr < 0.60 -> "Increased Adiposity (0.50–0.60)"
            else -> "High Cardiometabolic Risk (≥0.60)"
        }

        // 3. Body Roundness Index (BRI - Thomas et al. 2013)
        // Models human body as an eccentric ellipsoid:
        // eccentricity = sqrt(1 - ( (waist/(2*pi))^2 / (0.5*height)^2 ))
        // BRI = 364.2 - 365.5 * eccentricity
        val rWaist = w / (2.0 * PI)
        val semiHeight = 0.5 * h
        val ratio = (rWaist / semiHeight)
        val ratioSq = (ratio * ratio).coerceIn(0.0, 0.999)
        val eccentricity = sqrt(1.0 - ratioSq)
        val rawBri = 364.2 - 365.5 * eccentricity
        val bri = round(rawBri.coerceIn(1.0, 20.0) * 10.0) / 10.0

        return AnthropometricMetrics(
            userName = profile.name,
            timestamp = ts,
            waistCm = round(w * 10.0) / 10.0,
            neckCm = round(n * 10.0) / 10.0,
            hipCm = hipCm?.let { round(it * 10.0) / 10.0 },
            navyBodyFatPct = navyFatPct,
            whtr = whtr,
            whtrTargetWaistCm = targetWaistCm,
            whtrClassification = whtrClassification,
            bri = bri
        )
    }

    /**
     * Relative Fat Mass (Woolcott & Bergman, Scientific Reports 2018).
     * Calibrated against NHANES DXA scans; unit-invariant (height / waist).
     */
    fun calculateRfmBodyFatPct(
        isMale: Boolean,
        heightCm: Double,
        waistCm: Double
    ): Double {
        val safeWaist = max(30.0, waistCm)
        val raw = if (isMale) {
            64.0 - 20.0 * (heightCm / safeWaist)
        } else {
            76.0 - 20.0 * (heightCm / safeWaist)
        }
        return round(raw.coerceIn(4.0, 65.0) * 10.0) / 10.0
    }

    /**
     * CUN-BAE Body Fat % (Gomez-Ambrosi et al., Diabetes Care 2012).
     * Validated on European adults via air-displacement plethysmography (Bod Pod).
     */
    fun calculateCunBaeBodyFatPct(
        isMale: Boolean,
        age: Int,
        bmi: Double
    ): Double {
        val sex = if (isMale) 0.0 else 1.0
        val a = age.toDouble()
        val bmiSq = bmi * bmi
        val raw = -44.988 + (0.503 * a) + (10.689 * sex) + (3.172 * bmi) -
            (0.026 * bmiSq) + (0.181 * bmi * sex) - (0.02 * bmi * a) -
            (0.005 * bmiSq * sex) + (0.00021 * bmiSq * a)
        return round(raw.coerceIn(4.0, 65.0) * 10.0) / 10.0
    }

    data class ScientificWorkoutBurn(
        val totalCaloriesKcal: Double,
        val activeCaloriesKcal: Double,
        val burnRateKcalPerMin: Double,
        val formula: String
    )

    fun calculateWorkoutCalories(
        weightKg: Double,
        age: Int,
        @Suppress("UNUSED_PARAMETER")
        isMale: Boolean = true,
        vo2Max: Double = 33.0,
        restingHr: Double = 60.0,
        hrPoints: List<HeartRatePoint>,
        durationMinutes: Long,
        avgHr: Int,
        @Suppress("UNUSED_PARAMETER")
        watchCaloriesKcal: Double? = null
    ): ScientificWorkoutBurn {
        // 1. Tanaka et al. (2001) maximum heart rate: HRmax = 208 - 0.7 * age
        val hrMax = 208.0 - (0.7 * age)
        val hrRest = restingHr.coerceIn(40.0, 90.0)
        val hrReserve = (hrMax - hrRest).coerceAtLeast(30.0)

        // 2. ACSM / Swain et al. (1997, 1998) VO2 Reserve formulation:
        // %VO2R ≈ %HRR = (HR - HRrest) / (HRmax - HRrest)
        val vo2Rest = 3.5 // 1 MET = 3.5 ml/kg/min
        val vo2MaxEffective = vo2Max.coerceIn(15.0, 85.0)
        val vo2Reserve = (vo2MaxEffective - vo2Rest).coerceAtLeast(5.0)

        var grossKcalSum = 0.0
        var activeKcalSum = 0.0

        if (hrPoints.isNotEmpty()) {
            for (p in hrPoints) {
                val bpm = p.bpm.toDouble().coerceIn(hrRest, hrMax * 1.05)
                val hrrFraction = ((bpm - hrRest) / hrReserve).coerceIn(0.0, 1.15)
                val vo2Current = vo2Rest + (hrrFraction * vo2Reserve)

                // Oxygen consumption in Liters / min
                val litersO2PerMin = (vo2Current * weightKg) / 1000.0

                // Caloric equivalent of O2 adjusted for respiratory exchange ratio (RER):
                // Shifts from 4.80 kcal/L (fat oxidation) to 5.05 kcal/L (glycolytic carb burn)
                val caloricEquivalent = 4.80 + (0.25 * hrrFraction.coerceIn(0.0, 1.0))

                val grossKcalPerMin = litersO2PerMin * caloricEquivalent
                val activeLitersPerMin = ((hrrFraction * vo2Reserve) * weightKg) / 1000.0
                val activeKcalPerMin = activeLitersPerMin * caloricEquivalent

                grossKcalSum += grossKcalPerMin
                activeKcalSum += activeKcalPerMin
            }

            if (hrPoints.size > 0 && durationMinutes > 0) {
                val factor = durationMinutes.toDouble() / hrPoints.size.toDouble()
                grossKcalSum *= factor
                activeKcalSum *= factor
            }
        } else {
            val effAvgHr = avgHr.toDouble().coerceIn(hrRest, hrMax)
            val hrrFraction = ((effAvgHr - hrRest) / hrReserve).coerceIn(0.0, 1.15)
            val vo2Current = vo2Rest + (hrrFraction * vo2Reserve)
            val litersO2PerMin = (vo2Current * weightKg) / 1000.0
            val caloricEquivalent = 4.80 + (0.25 * hrrFraction.coerceIn(0.0, 1.0))
            val grossRate = litersO2PerMin * caloricEquivalent
            val activeLitersPerMin = ((hrrFraction * vo2Reserve) * weightKg) / 1000.0
            val activeRate = activeLitersPerMin * caloricEquivalent

            grossKcalSum = grossRate * durationMinutes.toDouble()
            activeKcalSum = activeRate * durationMinutes.toDouble()
        }

        val totalKcal = round(grossKcalSum * 10.0) / 10.0
        val activeKcal = round(activeKcalSum * 10.0) / 10.0
        val burnRate = if (durationMinutes > 0) round((totalKcal / durationMinutes.toDouble()) * 10.0) / 10.0 else 0.0

        return ScientificWorkoutBurn(
            totalCaloriesKcal = totalKcal,
            activeCaloriesKcal = activeKcal,
            burnRateKcalPerMin = burnRate,
            formula = "ACSM VO2 Reserve Model (VO2max ${vo2MaxEffective.roundToInt()}, RHR ${hrRest.toInt()})"
        )
    }
}

