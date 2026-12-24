package app.tolv.android

import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.round

data class WeightTrendPoint(
    val epochDays: Long,
    val weightKg: Double,
    val trendMassKg: Double
)

enum class PaceStatus {
    OPTIMAL,
    TOO_FAST,
    MAINTENANCE,
    GAINING,
    CALIBRATING
}

data class WeightTrendSummary(
    val trendDeltaKg: Double?,
    val weeklyRateKg: Double?,
    val spanDays: Long,
    val paceStatus: PaceStatus,
    val paceLabel: String
)

data class TapeBodyFatSummary(
    val primaryPct: Double?,
    val navyPct: Double?,
    val rfmPct: Double?,
    val tapeLeanMassKg: Double?,
    val tapeFatMassKg: Double?
)

enum class StrengthStatus {
    RISING,
    HELD,
    DIP,
    CALIBRATING
}

data class StrengthRetentionSummary(
    val status: StrengthStatus,
    val label: String,
    val avgChangePct: Double?,
    val trackedExerciseCount: Int,
    val maintainedOrUpCount: Int
)

data class ExerciseHistoryEntry(
    val workoutId: Long,
    val workoutName: String,
    val finishedAt: Long,
    val trackingMode: ExerciseTrackingMode,
    val completedSets: List<GymWorkoutSet>,
    val bestE1rmKg: Double?,
    val totalVolumeKg: Double,
    val peakHrBpm: Int?
)

object BiometricsInsights {

    fun computeWeightTrendSummary(points: List<WeightTrendPoint>): WeightTrendSummary {
        if (points.size < 2) {
            return WeightTrendSummary(
                trendDeltaKg = null,
                weeklyRateKg = null,
                spanDays = 0L,
                paceStatus = PaceStatus.CALIBRATING,
                paceLabel = "Needs 7d+ trend"
            )
        }
        val sorted = points.sortedBy { it.epochDays }
        val first = sorted.first()
        val last = sorted.last()
        val spanDays = (last.epochDays - first.epochDays).coerceAtLeast(0L)
        val trendDeltaKg = round((last.trendMassKg - first.trendMassKg) * 10.0) / 10.0
        val weeklyRateKg = if (spanDays >= 7L) {
            round((trendDeltaKg / (spanDays / 7.0)) * 100.0) / 100.0
        } else {
            null
        }
        val (status, label) = when {
            weeklyRateKg == null -> PaceStatus.CALIBRATING to "Needs 7d+ trend"
            weeklyRateKg < -1.0 -> PaceStatus.TOO_FAST to "Fast (>1 kg/wk)"
            weeklyRateKg <= -0.25 -> PaceStatus.OPTIMAL to "Safe Fat-Loss Pace"
            weeklyRateKg <= 0.25 -> PaceStatus.MAINTENANCE to "Stable / Plateau"
            else -> PaceStatus.GAINING to "Gaining"
        }
        return WeightTrendSummary(
            trendDeltaKg = trendDeltaKg,
            weeklyRateKg = weeklyRateKg,
            spanDays = spanDays,
            paceStatus = status,
            paceLabel = label
        )
    }

    fun computeTapeBodyFat(
        profile: UserProfile,
        anthro: AnthropometricMetrics?,
        refWeightKg: Double?
    ): TapeBodyFatSummary {
        if (anthro == null) {
            return TapeBodyFatSummary(
                primaryPct = null,
                navyPct = null,
                rfmPct = null,
                tapeLeanMassKg = null,
                tapeFatMassKg = null
            )
        }
        val navyPct = anthro.navyBodyFatPct
        val rfmPct = BiophysicsEngine.calculateRfmBodyFatPct(
            isMale = profile.isMale,
            heightCm = profile.heightCm,
            waistCm = anthro.waistCm
        )
        val primaryPct = round(((navyPct + rfmPct) / 2.0) * 10.0) / 10.0
        val (leanMassKg, fatMassKg) = if (refWeightKg != null && refWeightKg > 0.0) {
            val fatKg = round((refWeightKg * primaryPct / 100.0) * 10.0) / 10.0
            val leanKg = round((refWeightKg - fatKg) * 10.0) / 10.0
            leanKg to fatKg
        } else {
            null to null
        }
        return TapeBodyFatSummary(
            primaryPct = primaryPct,
            navyPct = navyPct,
            rfmPct = rfmPct,
            tapeLeanMassKg = leanMassKg,
            tapeFatMassKg = fatMassKg
        )
    }

    fun computeWaistDeltaCm(anthroHistoryNewestFirst: List<AnthropometricMetrics>): Double? {
        if (anthroHistoryNewestFirst.size < 2) return null
        val latest = anthroHistoryNewestFirst.first()
        val distinct = anthroHistoryNewestFirst.distinctBy { it.timestamp.take(10) }
        val pool = if (distinct.size >= 2) distinct else anthroHistoryNewestFirst
        val latestEpochDays = parseEpochDays(latest.timestamp)
        val baseline = if (latestEpochDays != null) {
            val within60d = pool.drop(1).filter { item ->
                val d = parseEpochDays(item.timestamp)
                d != null && (latestEpochDays - d) in 1L..60L
            }
            within60d.lastOrNull() ?: pool.getOrNull(1)
        } else {
            pool.getOrNull(1)
        } ?: return null

        if (baseline.timestamp == latest.timestamp && pool.size < 2) return null
        return round((latest.waistCm - baseline.waistCm) * 10.0) / 10.0
    }

    fun computeStrengthRetention(completedWorkouts: List<GymWorkout>): StrengthRetentionSummary {
        val finished = completedWorkouts
            .filter { it.finishedAt != null }
            .sortedBy { it.finishedAt }

        val e1rmByExercise = linkedMapOf<String, MutableList<Double>>()
        for (workout in finished) {
            // If an exercise somehow appears twice in one workout, take session max e1RM
            val sessionBestForWorkout = mutableMapOf<String, Double>()
            for (ex in workout.exercises) {
                if (ex.trackingMode != ExerciseTrackingMode.WEIGHT_REPS) continue
                val key = ex.name.trim().lowercase(Locale.US)
                if (key.isEmpty()) continue
                val bestE1rm = ex.sets
                    .filter { it.completed && (it.weightKg ?: 0.0) > 0.0 && (it.reps ?: 0) > 0 }
                    .maxOfOrNull { set ->
                        val w = set.weightKg!!
                        val r = set.reps!!.coerceAtMost(20)
                        w * (1.0 + r / 30.0)
                    } ?: continue
                val prev = sessionBestForWorkout[key]
                if (prev == null || bestE1rm > prev) {
                    sessionBestForWorkout[key] = bestE1rm
                }
            }
            for ((key, best) in sessionBestForWorkout) {
                e1rmByExercise.getOrPut(key) { mutableListOf() }.add(best)
            }
        }

        val changes = mutableListOf<Double>()
        for ((_, series) in e1rmByExercise) {
            if (series.size < 2) continue
            val baseline = if (series.size >= 4) (series[0] + series[1]) / 2.0 else series[0]
            if (baseline <= 0.0) continue
            val latest = series.last()
            val pctChange = ((latest - baseline) / baseline) * 100.0
            changes.add(pctChange)
        }

        if (changes.isEmpty()) {
            return StrengthRetentionSummary(
                status = StrengthStatus.CALIBRATING,
                label = "Log 2+ gym sessions",
                avgChangePct = null,
                trackedExerciseCount = 0,
                maintainedOrUpCount = 0
            )
        }

        val avgChangePct = round(changes.average() * 10.0) / 10.0
        val maintainedOrUpCount = changes.count { it >= -2.5 }
        val pctStr = String.format(Locale.US, "%+.1f%%", avgChangePct)
        val (status, label) = when {
            avgChangePct >= 1.5 -> StrengthStatus.RISING to "Rising ($pctStr)"
            avgChangePct >= -2.5 -> StrengthStatus.HELD to "Held ($pctStr)"
            else -> StrengthStatus.DIP to "Dip ($pctStr)"
        }

        return StrengthRetentionSummary(
            status = status,
            label = label,
            avgChangePct = avgChangePct,
            trackedExerciseCount = changes.size,
            maintainedOrUpCount = maintainedOrUpCount
        )
    }

    fun computeExerciseHistory(
        exerciseName: String,
        completedWorkouts: List<GymWorkout>,
        limit: Int = 12
    ): List<ExerciseHistoryEntry> {
        val targetNorm = exerciseName.trim().lowercase(Locale.US)
        if (targetNorm.isEmpty()) return emptyList()

        return completedWorkouts
            .filter { it.finishedAt != null }
            .sortedByDescending { it.finishedAt }
            .mapNotNull { workout ->
                val matchingEx = workout.exercises.firstOrNull {
                    it.name.trim().lowercase(Locale.US) == targetNorm &&
                        it.sets.any { s -> s.completed }
                } ?: return@mapNotNull null

                val doneSets = matchingEx.sets.filter { it.completed }
                val bestE1rm = if (matchingEx.trackingMode == ExerciseTrackingMode.WEIGHT_REPS) {
                    doneSets
                        .filter { (it.weightKg ?: 0.0) > 0.0 && (it.reps ?: 0) > 0 }
                        .maxOfOrNull { s ->
                            s.weightKg!! * (1.0 + s.reps!!.coerceAtMost(20) / 30.0)
                        }
                        ?.let { round(it * 10.0) / 10.0 }
                } else null

                val volume = doneSets.sumOf { s ->
                    val w = s.weightKg ?: 0.0
                    val r = s.reps ?: 0
                    if (w > 0.0 && r > 0) w * r else 0.0
                }
                val peakHr = doneSets.mapNotNull { it.peakHrBpm ?: it.avgHrBpm }.maxOrNull()

                ExerciseHistoryEntry(
                    workoutId = workout.id,
                    workoutName = workout.name,
                    finishedAt = workout.finishedAt!!,
                    trackingMode = matchingEx.trackingMode,
                    completedSets = doneSets,
                    bestE1rmKg = bestE1rm,
                    totalVolumeKg = round(volume * 10.0) / 10.0,
                    peakHrBpm = peakHr
                )
            }
            .take(limit)
    }

    private fun parseEpochDays(timestamp: String): Long? {
        if (timestamp.length < 10) return null
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            sdf.parse(timestamp.substring(0, 10))?.time?.let { it / (1000L * 3600L * 24L) }
        } catch (_: Exception) {
            null
        }
    }
}
