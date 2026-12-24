package app.tolv.android

import java.time.Instant
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

object WorkoutHrrCalculator {

    private data class RecoveryEpisode(
        val onsetMs: Long,
        val troughMs: Long,
        val baseHr: Int,
        val drop1: Int,
        val drop2: Int,
        val hr1m: Int,
        val hr2m: Int?
    )

    fun medianBpmInWindow(
        samples: List<Pair<Long, Int>>,
        centerMs: Long,
        halfWindowMs: Long,
        fallbackMaxDeltaMs: Long
    ): Int? {
        val valid = samples.filter { it.second in 35..230 }
        if (valid.isEmpty()) return null

        val inWindow = valid
            .filter { abs(it.first - centerMs) <= halfWindowMs }
            .map { it.second }
            .sorted()

        if (inWindow.isNotEmpty()) {
            val n = inWindow.size
            return if (n % 2 == 1) {
                inWindow[n / 2]
            } else {
                ((inWindow[n / 2 - 1] + inWindow[n / 2]) / 2.0).roundToInt()
            }
        }

        return valid
            .filter { abs(it.first - centerMs) <= fallbackMaxDeltaMs }
            .minByOrNull { abs(it.first - centerMs) }
            ?.second
    }

    fun smoothedCurve(
        samples: List<Pair<Long, Int>>,
        halfWindowMs: Long = 7_500L
    ): List<Pair<Long, Int>> {
        val valid = samples
            .filter { it.second in 35..230 }
            .sortedBy { it.first }
        if (valid.isEmpty()) return emptyList()

        return valid.map { (ts, _) ->
            val med = medianBpmInWindow(valid, ts, halfWindowMs, halfWindowMs) ?: valid.first().second
            ts to med
        }
    }

    private fun findValleyAnchoredEpisodes(
        rawSeries: List<Pair<Long, Int>>,
        smoothed: List<Pair<Long, Int>>,
        troughMinMs: Long,
        troughMaxMs: Long,
        minBaseHr: Int,
        maxLookbackMs: Long = 4L * 60_000L
    ): List<RecoveryEpisode> {
        if (smoothed.size < 2) return emptyList()

        // Step 1: Identify candidate valleys (local minimums or trailing drops)
        val rawTroughIndices = mutableListOf<Int>()
        for (i in smoothed.indices) {
            val p = smoothed[i]
            if (p.first !in troughMinMs..troughMaxMs) continue

            val isLocalMin = smoothed.all { other ->
                abs(other.first - p.first) > 45_000L || other.second >= p.second
            }
            val isTrailingDrop = (i == smoothed.lastIndex) && smoothed.any { prev ->
                val dt = p.first - prev.first
                dt in 45_000L..150_000L && prev.second >= p.second + 6
            }
            if (isLocalMin || isTrailingDrop) {
                rawTroughIndices.add(i)
            }
        }

        // Collapse adjacent equal-bpm troughs within 30s to the earliest one
        val troughIndices = mutableListOf<Int>()
        for (idx in rawTroughIndices) {
            val lastIdx = troughIndices.lastOrNull()
            if (lastIdx != null &&
                smoothed[idx].first - smoothed[lastIdx].first <= 30_000L &&
                smoothed[idx].second == smoothed[lastIdx].second
            ) {
                continue
            }
            troughIndices.add(idx)
        }

        // Step 2: From each minimum, walk backward up to the preceding high shoulder
        val episodes = mutableListOf<RecoveryEpisode>()
        for (minIdx in troughIndices) {
            val tMin = smoothed[minIdx].first
            val minBpm = smoothed[minIdx].second

            var bestPeakIdx = minIdx
            var bestPeakBpm = minBpm

            for (j in (minIdx - 1) downTo 0) {
                val cand = smoothed[j]
                if (tMin - cand.first > maxLookbackMs) break

                // Stop walking once we've climbed above the trough and hit a far-side dip
                // so we don't jump over an intermediate valley into an earlier rally.
                if (bestPeakBpm >= minBpm + 8 && cand.second <= bestPeakBpm - 8) {
                    break
                }
                if (cand.second > bestPeakBpm) {
                    bestPeakIdx = j
                    bestPeakBpm = cand.second
                }
            }

            if (bestPeakBpm < minBaseHr || bestPeakBpm - minBpm < 6) continue

            // Evaluate high-shoulder candidates from bestPeakIdx to the descent edge and
            // pick where the actual 60-second recovery drop begins (skipping flat working plateaus).
            val minShoulderHr = max(minBaseHr, bestPeakBpm - 5)
            val shoulderCandidates = smoothed
                .subList(bestPeakIdx, minIdx + 1)
                .filter { it.first <= tMin - 45_000L && it.second >= minShoulderHr }
            if (shoulderCandidates.isEmpty()) continue

            val evaluated = shoulderCandidates.mapNotNull { pt ->
                val hr1m = medianBpmInWindow(
                    samples = rawSeries,
                    centerMs = pt.first + 60_000L,
                    halfWindowMs = 10_000L,
                    fallbackMaxDeltaMs = 20_000L
                ) ?: return@mapNotNull null
                val hr2m = medianBpmInWindow(
                    samples = rawSeries,
                    centerMs = pt.first + 120_000L,
                    halfWindowMs = 10_000L,
                    fallbackMaxDeltaMs = 25_000L
                )
                val drop1 = pt.second - hr1m
                val drop2 = hr2m?.let { (pt.second - it).coerceAtLeast(0) } ?: 0
                RecoveryEpisode(
                    onsetMs = pt.first,
                    troughMs = tMin,
                    baseHr = pt.second,
                    drop1 = drop1,
                    drop2 = drop2,
                    hr1m = hr1m,
                    hr2m = hr2m
                )
            }

            val topDropEpisode = evaluated.maxByOrNull { it.drop1 } ?: continue
            if (topDropEpisode.drop1 <= 0) continue

            // Among points on the top descent shoulder (within 1 bpm of max drop and top HR),
            // pick the latest edge right before HR falls so single-sample optical spikes smooth out.
            val bestEpisodeForTrough = evaluated
                .filter {
                    it.drop1 >= topDropEpisode.drop1 - 1 &&
                        it.baseHr >= topDropEpisode.baseHr - 1
                }
                .maxByOrNull { it.onsetMs }
                ?: topDropEpisode

            episodes.add(bestEpisodeForTrough)
        }
        return episodes
    }

    fun calculateHrr(
        workoutSamples: List<Pair<Long, Int>>,
        postWorkoutSamples: List<Pair<Long, Int>>,
        startMs: Long,
        endMs: Long,
        restingHrBpm: Double = 60.0,
        postSourceLabel: String = "Watch/Fitbit"
    ): HeartRateRecovery {
        val minValidBaseHr = max(100, (restingHrBpm + 30.0).roundToInt())
        val validWorkout = workoutSamples.filter { it.second in 35..230 }.sortedBy { it.first }
        val validPost = postWorkoutSamples.filter { it.second in 35..230 }.sortedBy { it.first }

        val watchCoversPost = validWorkout.any { it.first >= endMs + 50_000L }
        val externalCoversPost = validPost.any { it.first >= endMs + 45_000L }

        val postSeries: List<Pair<Long, Int>>?
        val sourceLabel: String
        when {
            watchCoversPost -> {
                postSeries = validWorkout
                sourceLabel = "Watch"
            }
            externalCoversPost -> {
                postSeries = validPost
                sourceLabel = postSourceLabel
            }
            else -> {
                postSeries = null
                sourceLabel = postSourceLabel
            }
        }

        if (postSeries != null) {
            val smoothed = smoothedCurve(postSeries, halfWindowMs = 7_500L)
            val regionStartMs = max(startMs, endMs - 5L * 60_000L)
            val regionEndMs = endMs + 12L * 60_000L
            val region = smoothed.filter { it.first in regionStartMs..regionEndMs }

            val referenceHighHr = region
                .filter { it.first in regionStartMs..(endMs + 5L * 60_000L) }
                .maxOfOrNull { it.second } ?: 0
            val endHr = medianBpmInWindow(
                samples = postSeries,
                centerMs = endMs,
                halfWindowMs = 15_000L,
                fallbackMaxDeltaMs = 30_000L
            )

            val rawEpisodes = findValleyAnchoredEpisodes(
                rawSeries = postSeries,
                smoothed = region,
                troughMinMs = max(startMs + 60_000L, endMs - 3L * 60_000L),
                troughMaxMs = regionEndMs,
                minBaseHr = minValidBaseHr
            )

            val validEpisodes = rawEpisodes.filter { ep ->
                // Reject mid-workout pauses that rebounded back toward working HR before workout end
                val reboundedMidSession = ep.onsetMs < endMs - 30_000L && region.any { pt ->
                    pt.first in (ep.troughMs + 15_000L)..(endMs + 15_000L) && pt.second >= ep.baseHr - 5
                }
                if (reboundedMidSession) return@filter false

                // Guard shifted post-end onsets against brief walking oscillations after stopping
                if (ep.onsetMs > endMs + 15_000L) {
                    val meaningfulDropFromEnd = endHr == null ||
                        ep.hr1m <= endHr - 8 ||
                        (ep.hr2m != null && ep.hr2m <= endHr - 12)
                    ep.drop1 >= 8 && meaningfulDropFromEnd
                } else {
                    true
                }
            }

            val primaryEpisodes = validEpisodes.filter { it.baseHr >= referenceHighHr - 15 }
            val candidatePool = primaryEpisodes.ifEmpty { validEpisodes }
            val bestEpisode = candidatePool.sortedWith(
                compareByDescending<RecoveryEpisode> { it.drop1 }
                    .thenByDescending { it.drop2 }
                    .thenBy { abs(it.onsetMs - endMs) }
            ).firstOrNull()

            if (bestEpisode != null) {
                val drop1 = bestEpisode.drop1
                val drop2 = bestEpisode.drop2
                val rating = when {
                    drop1 >= 30 -> "STRONG (-$drop1 BPM / 1m)"
                    drop1 >= 20 -> "GOOD (-$drop1 BPM / 1m)"
                    drop1 >= 12 -> "NORMAL (-$drop1 BPM / 1m)"
                    else -> "SLOW (-$drop1 BPM / 1m)"
                }

                val shiftSec = (bestEpisode.onsetMs - endMs) / 1000L
                val prefix = when {
                    shiftSec > 30L -> {
                        val minsAfter = (shiftSec / 60.0).roundToInt().coerceAtLeast(1)
                        "Recovery started ~${minsAfter}m after logged end ($sourceLabel). "
                    }
                    shiftSec < -30L -> {
                        val minsBefore = ((-shiftSec) / 60.0).roundToInt().coerceAtLeast(1)
                        "Cooldown started ~${minsBefore}m before logged end ($sourceLabel). "
                    }
                    else -> "Measured post-workout ($sourceLabel). "
                }

                val tierNote = when {
                    drop1 >= 30 -> "Rapid vagal reactivation (≥30 bpm in 1 min)."
                    drop1 >= 20 -> "Healthy parasympathetic recovery (20–29 bpm in 1 min)."
                    drop1 >= 12 -> "Normal clinical HRR60 (≥12 bpm in 1 min)."
                    else -> "Below 12 bpm 1-min benchmark — may reflect fatigue, heat, or active cooldown."
                }

                return HeartRateRecovery(
                    peakBpm = bestEpisode.baseHr,
                    peakTimeIso = Instant.ofEpochMilli(bestEpisode.onsetMs).toString(),
                    drop1MinBpm = drop1,
                    drop2MinBpm = drop2,
                    rating = rating,
                    clinicalNote = prefix + tierNote
                )
            }

            if (referenceHighHr < minValidBaseHr) {
                val lowEnd = endHr ?: referenceHighHr.takeIf { it > 0 } ?: restingHrBpm.roundToInt()
                return HeartRateRecovery(
                    peakBpm = lowEnd,
                    peakTimeIso = Instant.ofEpochMilli(endMs).toString(),
                    drop1MinBpm = 0,
                    drop2MinBpm = 0,
                    rating = "LOW INTENSITY",
                    clinicalNote = "Ending HR ($lowEnd bpm) was too close to resting HR (threshold $minValidBaseHr bpm) for a valid HRR reading."
                )
            }

            val baseAtEnd = endHr ?: referenceHighHr
            val hr1mAtEnd = medianBpmInWindow(postSeries, endMs + 60_000L, halfWindowMs = 10_000L, fallbackMaxDeltaMs = 20_000L)
            val hr2mAtEnd = medianBpmInWindow(postSeries, endMs + 120_000L, halfWindowMs = 10_000L, fallbackMaxDeltaMs = 25_000L)
            return HeartRateRecovery(
                peakBpm = baseAtEnd,
                peakTimeIso = Instant.ofEpochMilli(endMs).toString(),
                drop1MinBpm = 0,
                drop2MinBpm = hr2mAtEnd?.let { (baseAtEnd - it).coerceAtLeast(0) } ?: 0,
                rating = "NO DROP",
                clinicalNote = if (hr1mAtEnd != null) {
                    "HR stayed elevated after stopping ($baseAtEnd → $hr1mAtEnd bpm at 1 min), likely due to continued movement."
                } else {
                    "No sustained recovery drop found within 12 minutes of session end ($sourceLabel)."
                }
            )
        }

        // Fallback: Valley-anchored in-workout rest interval HRR when no post-workout HR exists
        val minIntervalPeakHr = max(110, (restingHrBpm + 35.0).roundToInt())
        val smoothedWorkout = smoothedCurve(validWorkout, halfWindowMs = 7_500L)
        val intervalEpisodes = findValleyAnchoredEpisodes(
            rawSeries = validWorkout,
            smoothed = smoothedWorkout,
            troughMinMs = startMs + 60_000L,
            troughMaxMs = endMs,
            minBaseHr = minIntervalPeakHr,
            maxLookbackMs = 3L * 60_000L + 30_000L
        ).filter { it.drop1 >= 8 }

        val bestInterval = intervalEpisodes
            .sortedWith(
                compareByDescending<RecoveryEpisode> { it.drop1 }
                    .thenByDescending { it.drop2 }
                    .thenByDescending { it.onsetMs }
            )
            .firstOrNull()

        if (bestInterval != null) {
            return HeartRateRecovery(
                peakBpm = bestInterval.baseHr,
                peakTimeIso = Instant.ofEpochMilli(bestInterval.onsetMs).toString(),
                drop1MinBpm = bestInterval.drop1,
                drop2MinBpm = bestInterval.drop2,
                rating = "INTERVAL (-${bestInterval.drop1} BPM / 1m)",
                clinicalNote = "No post-workout HR found; estimated from best in-workout rest pause."
            )
        }

        val maxPeak = validWorkout.maxByOrNull { it.second }
        if (maxPeak != null && maxPeak.second < minValidBaseHr) {
            return HeartRateRecovery(
                peakBpm = maxPeak.second,
                peakTimeIso = Instant.ofEpochMilli(maxPeak.first).toString(),
                drop1MinBpm = 0,
                drop2MinBpm = 0,
                rating = "LOW INTENSITY",
                clinicalNote = "Peak HR (${maxPeak.second} bpm) was below threshold ($minValidBaseHr bpm) for HRR."
            )
        }

        return HeartRateRecovery(
            peakBpm = maxPeak?.second ?: restingHrBpm.roundToInt(),
            peakTimeIso = Instant.ofEpochMilli(maxPeak?.first ?: endMs).toString(),
            drop1MinBpm = 0,
            drop2MinBpm = 0,
            rating = "NO RECOVERY DATA",
            clinicalNote = "No HR samples found after workout end (watch stopped recording at finish and no Fitbit post-workout samples were present)."
        )
    }
}
