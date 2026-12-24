package app.tolv.android

import org.json.JSONObject
import java.time.Instant

data class WorkoutSessionItem(
    val id: String,
    val title: String,
    val exerciseType: Int,
    val startTime: Instant,
    val endTime: Instant,
    val durationMinutes: Long,
    val packageName: String
)

data class HeartRatePoint(
    val epochMs: Long,
    val bpm: Int,
    val minuteOffset: Int
)

data class HeartRateZones(
    val z1Minutes: Double,
    val z1Pct: Double,
    val z2Minutes: Double,
    val z2Pct: Double,
    val z3Minutes: Double,
    val z3Pct: Double,
    val z4Minutes: Double,
    val z4Pct: Double,
    val z5Minutes: Double,
    val z5Pct: Double
)

data class HeartRateRecovery(
    val peakBpm: Int,
    val peakTimeIso: String,
    val drop1MinBpm: Int,
    val drop2MinBpm: Int,
    val rating: String,
    val clinicalNote: String
)

data class WorkoutAnalysis(
    val id: String,
    val title: String,
    val sportName: String,
    val startTime: Instant,
    val endTime: Instant,
    val durationMinutes: Long,
    val avgHrBpm: Int,
    val peakHrBpm: Int,
    val minHrBpm: Int,
    val totalCaloriesKcal: Double,
    val activeCaloriesKcal: Double,
    val burnRateKcalPerMin: Double,
    val distanceMeters: Double?,
    val stepsCount: Long?,
    val hrPoints: List<HeartRatePoint>,
    val zones: HeartRateZones,
    val recovery: HeartRateRecovery?,
    val drillInsight: String,
    val packageName: String,
    val watchCaloriesKcal: Double? = null,
    val calculationModel: String = "ACSM VO2 Reserve Model (VO2max 33)",
    val vo2MaxUsed: Double = 33.0
)

data class ScaleReading(
    val weightKg: Double,
    val impedanceOhm: Int?,
    val isStabilized: Boolean,
    val hasImpedance: Boolean,
    val isWeightRemoved: Boolean,
    val timestamp: String
)

data class UserProfile(
    val name: String,
    val heightCm: Double,
    val age: Int,
    val isMale: Boolean,
    val minWeightKg: Double,
    val maxWeightKg: Double,
    val vo2Max: Double = 33.0,
    val restingHr: Double = 60.0
)

data class ScientificMetrics(
    val userName: String,
    val massKg: Double,
    val impedanceOhm: Int,
    val resistanceIndex: Double,
    val fatFreeMassKg: Double,
    val ffmCiLowerKg: Double,
    val ffmCiUpperKg: Double,
    val fatMassKg: Double,
    val bodyFatPct: Double,
    val fatPctCiLower: Double,
    val fatPctCiUpper: Double,
    val skeletalMuscleMassKg: Double,
    val skeletalMuscleIndex: Double,
    val muscleFractionPct: Double,
    val bmi: Double,
    val ffmiRaw: Double,
    val ffmiNormalized: Double,
    val ffmiClassification: String,
    val totalBodyWaterLiters: Double,
    val hydrationPct: Double,
    val restingEnergyExpenditureKcal: Double,
    val tdeeSedentaryKcal: Double,
    val tdeeModeratelyActiveKcal: Double,
    val targetMassAt20PctFat: Double,
    val deltaMassTo20PctKg: Double,
    val targetMassAt18PctFat: Double,
    val deltaMassTo18PctKg: Double,
    val targetMassAt15PctFat: Double,
    val deltaMassTo15PctKg: Double,
    val dailyRecommendedDeficitKcal: Double = 500.0,
    val dailyProteinTargetGrams: Double = 145.0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("user_name", userName)
        put("mass_kg", massKg)
        put("impedance_ohm", impedanceOhm)
        put("resistance_index", resistanceIndex)
        put("fat_free_mass_kg", fatFreeMassKg)
        put("ffm_ci_lower_kg", ffmCiLowerKg)
        put("ffm_ci_upper_kg", ffmCiUpperKg)
        put("fat_mass_kg", fatMassKg)
        put("body_fat_pct", bodyFatPct)
        put("fat_pct_ci_lower", fatPctCiLower)
        put("fat_pct_ci_upper", fatPctCiUpper)
        put("skeletal_muscle_mass_kg", skeletalMuscleMassKg)
        put("skeletal_muscle_index", skeletalMuscleIndex)
        put("muscle_fraction_pct", muscleFractionPct)
        put("bmi", bmi)
        put("ffmi_raw", ffmiRaw)
        put("ffmi_normalized", ffmiNormalized)
        put("ffmi_classification", ffmiClassification)
        put("total_body_water_liters", totalBodyWaterLiters)
        put("hydration_pct", hydrationPct)
        put("resting_energy_expenditure_kcal", restingEnergyExpenditureKcal)
        put("tdee_sedentary_kcal", tdeeSedentaryKcal)
        put("tdee_moderately_active_kcal", tdeeModeratelyActiveKcal)
        put("target_mass_at_20_pct_fat", targetMassAt20PctFat)
        put("delta_mass_to_20_pct_kg", deltaMassTo20PctKg)
        put("target_mass_at_18_pct_fat", targetMassAt18PctFat)
        put("delta_mass_to_18_pct_kg", deltaMassTo18PctKg)
        put("target_mass_at_15_pct_fat", targetMassAt15PctFat)
        put("delta_mass_to_15_pct_kg", deltaMassTo15PctKg)
        put("daily_recommended_deficit_kcal", dailyRecommendedDeficitKcal)
        put("daily_protein_target_g", dailyProteinTargetGrams)
    }
}

data class DynamicCardioMetrics(
    val restingHeartRateBpm: Double? = null,
    val sleepingHeartRateBpm: Double? = null,
    val sleepAvgHeartRateBpm: Double? = null,
    val sleepMinutes: Long? = null,
    val sleepStartTimeIso: String? = null,
    val sleepEndTimeIso: String? = null,
    val hrvRmssdMs: Double? = null,
    val activeCaloriesKcal: Double? = null,
    val stepsCount: Long? = null,
    val stepsCaloriesKcal: Double? = null,
    val workoutMinutes: Long? = null,
    val workoutTitle: String? = null,
    val totalCaloriesKcal: Double?,
    val spo2Pct: Double?,
    val dynamicBmrKcal: Double,
    val hydrationStatus: String,
    val hydrationNote: String,
    val expectedFatLossKgPerWeek: Double?,
    val circadianMinutesPostWake: Long? = null,
    val yesterdaySteps: Long? = null,
    val yesterdayCaloriesKcal: Double? = null,
    val yesterdayWorkoutMinutes: Long? = null,
    val yesterdayWorkoutTitle: String? = null,
    val avgDailySteps7d: Long? = null,
    val avgDailyBurn7dKcal: Double? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        restingHeartRateBpm?.let { put("resting_heart_rate_bpm", it) }
        sleepingHeartRateBpm?.let { put("sleeping_heart_rate_bpm", it) }
        sleepAvgHeartRateBpm?.let { put("sleep_avg_heart_rate_bpm", it) }
        sleepMinutes?.let { put("sleep_minutes", it) }
        sleepStartTimeIso?.let { put("sleep_start_time_iso", it) }
        sleepEndTimeIso?.let { put("sleep_end_time_iso", it) }
        hrvRmssdMs?.let { put("hrv_rmssd_ms", it) }
        activeCaloriesKcal?.let { put("active_calories_kcal", it) }
        stepsCount?.let { put("steps_count", it) }
        stepsCaloriesKcal?.let { put("steps_calories_kcal", it) }
        workoutMinutes?.let { put("workout_minutes", it) }
        workoutTitle?.let { put("workout_title", it) }
        totalCaloriesKcal?.let { put("total_calories_kcal", it) }
        spo2Pct?.let { put("spo2_pct", it) }
        put("dynamic_bmr_kcal", dynamicBmrKcal)
        put("hydration_status", hydrationStatus)
        put("hydration_note", hydrationNote)
        expectedFatLossKgPerWeek?.let { put("expected_fat_loss_kg_per_week", it) }
        circadianMinutesPostWake?.let { put("circadian_minutes_post_wake", it) }
        yesterdaySteps?.let { put("yesterday_steps", it) }
        yesterdayCaloriesKcal?.let { put("yesterday_calories_kcal", it) }
        yesterdayWorkoutMinutes?.let { put("yesterday_workout_minutes", it) }
        yesterdayWorkoutTitle?.let { put("yesterday_workout_title", it) }
        avgDailySteps7d?.let { put("avg_daily_steps_7d", it) }
        avgDailyBurn7dKcal?.let { put("avg_daily_burn_7d_kcal", it) }
    }
}

data class AnthropometricMetrics(
    val userName: String,
    val timestamp: String,
    val waistCm: Double,
    val neckCm: Double,
    val hipCm: Double?,
    val navyBodyFatPct: Double,
    val whtr: Double,
    val whtrTargetWaistCm: Double,
    val whtrClassification: String,
    val bri: Double
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("user_name", userName)
        put("timestamp", timestamp)
        put("waist_cm", waistCm)
        put("neck_cm", neckCm)
        hipCm?.let { put("hip_cm", it) }
        put("navy_body_fat_pct", navyBodyFatPct)
        put("whtr", whtr)
        put("whtr_target_waist_cm", whtrTargetWaistCm)
        put("whtr_classification", whtrClassification)
        put("bri", bri)
    }
}
