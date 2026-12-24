package app.tolv.android

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

sealed class UnifiedSessionItem {
    abstract val sortEpochMs: Long

    data class Guided(
        val workout: GymWorkout,
        val linkedWatchSession: WorkoutSessionItem?
    ) : UnifiedSessionItem() {
        override val sortEpochMs: Long get() = workout.finishedAt ?: workout.startedAt
    }

    data class WatchOnly(
        val session: WorkoutSessionItem
    ) : UnifiedSessionItem() {
        override val sortEpochMs: Long get() = session.endTime.toEpochMilli()
    }
}

object GymHrSync {

    private const val LINK_TOLERANCE_MS = 10L * 60L * 1000L
    private const val BATCH_TICK_MAX_GAP_MS = 15_000L
    private const val BATCH_MAX_PER_REP_SET_MS = 4L * 60_000L
    private const val BATCH_TIMED_SET_OVERHEAD_MS = 3L * 60_000L

    private fun isBatchTickedExercise(doneSetsSorted: List<GymWorkoutSet>): Boolean {
        if (doneSetsSorted.size < 2) return false
        for (i in 1 until doneSetsSorted.size) {
            val gap = doneSetsSorted[i].completedAt!! - doneSetsSorted[i - 1].completedAt!!
            if (gap > BATCH_TICK_MAX_GAP_MS) return false
        }
        return true
    }

    fun mergeWorkoutSessions(
        guided: List<GymWorkout>,
        watch: List<WorkoutSessionItem>
    ): List<UnifiedSessionItem> {
        val consumedWatchIds = mutableSetOf<String>()
        val result = mutableListOf<UnifiedSessionItem>()

        for (gw in guided) {
            val gStart = gw.startedAt - LINK_TOLERANCE_MS
            val gEnd = (gw.finishedAt ?: gw.startedAt) + LINK_TOLERANCE_MS

            var bestMatch: WorkoutSessionItem? = null
            var bestOverlap = -1L

            for (ws in watch) {
                if (consumedWatchIds.contains(ws.id)) continue
                val wStart = ws.startTime.toEpochMilli()
                val wEnd = ws.endTime.toEpochMilli()
                if (wStart <= gEnd && wEnd >= gStart) {
                    val overlap = min(gEnd, wEnd) - max(gStart, wStart)
                    if (overlap > bestOverlap) {
                        bestOverlap = overlap
                        bestMatch = ws
                    }
                }
            }

            if (bestMatch != null) {
                consumedWatchIds.add(bestMatch.id)
            }
            result.add(UnifiedSessionItem.Guided(workout = gw, linkedWatchSession = bestMatch))
        }

        for (ws in watch) {
            if (!consumedWatchIds.contains(ws.id)) {
                result.add(UnifiedSessionItem.WatchOnly(session = ws))
            }
        }

        return result.sortedByDescending { it.sortEpochMs }
    }

    fun correlateWorkoutHeartRate(
        workout: GymWorkout,
        samples: List<Pair<Long, Int>>
    ): WorkoutHrSyncResult {
        val validSamples = samples
            .filter { it.second in 35..230 }
            .sortedBy { it.first }

        if (validSamples.isEmpty()) {
            return WorkoutHrSyncResult(
                workoutAvgHrBpm = null,
                workoutMaxHrBpm = null,
                setMatches = emptyMap(),
                sampleCount = 0
            )
        }

        val endAt = workout.finishedAt ?: (workout.startedAt + 2L * 3600L * 1000L)
        val strictSamples = validSamples.filter { it.first in workout.startedAt..endAt }
        val workoutSamples = if (strictSamples.isNotEmpty()) {
            strictSamples
        } else {
            validSamples.filter { it.first in (workout.startedAt - 60_000L)..(endAt + 60_000L) }
        }

        val workoutAvg = if (workoutSamples.isNotEmpty()) {
            workoutSamples.map { it.second }.average().roundToInt()
        } else null
        val workoutMax = workoutSamples.maxOfOrNull { it.second }

        val matches = mutableMapOf<Long, SetHrMatch>()
        val exerciseWindows = computeExerciseTimeWindows(workout)
        val batchSetIds = mutableSetOf<Long>()

        for (ex in workout.exercises) {
            val doneSorted = ex.sets
                .filter { it.completed && it.completedAt != null }
                .sortedWith(compareBy<GymWorkoutSet> { it.completedAt!! }.thenBy { it.setNumber })
            if (!isBatchTickedExercise(doneSorted)) continue
            val win = exerciseWindows[ex.id] ?: continue

            val orderedSets = doneSorted.sortedBy { it.setNumber }
            val n = orderedSets.size
            val spanMs = max(0L, win.endMs - win.startMs)
            val allWinSamples = validSamples.filter { it.first in win.startMs..(win.endMs + 15_000L) }

            for (i in orderedSets.indices) {
                val set = orderedSets[i]
                batchSetIds.add(set.id)

                val sliceStart = win.startMs + (spanMs * i) / n
                val sliceEnd = if (i == n - 1) {
                    win.endMs + 15_000L
                } else {
                    win.startMs + (spanMs * (i + 1)) / n
                }

                val inSlice = validSamples.filter { it.first in sliceStart..sliceEnd }
                if (inSlice.isNotEmpty()) {
                    matches[set.id] = SetHrMatch(
                        avgHrBpm = inSlice.map { it.second }.average().roundToInt(),
                        peakHrBpm = inSlice.maxOf { it.second }
                    )
                } else {
                    val mid = sliceStart + (sliceEnd - sliceStart) / 2L
                    val nearest = validSamples
                        .filter { abs(it.first - mid) <= 60_000L }
                        .minByOrNull { abs(it.first - mid) }
                    if (nearest != null) {
                        matches[set.id] = SetHrMatch(avgHrBpm = nearest.second, peakHrBpm = nearest.second)
                    } else if (allWinSamples.isNotEmpty()) {
                        matches[set.id] = SetHrMatch(
                            avgHrBpm = allWinSamples.map { it.second }.average().roundToInt(),
                            peakHrBpm = allWinSamples.maxOf { it.second }
                        )
                    }
                }
            }
        }

        val completedSets = workout.exercises
            .flatMap { it.sets }
            .filter { it.completed && it.completedAt != null }
            .sortedBy { it.completedAt!! }

        var prevCompletedAt: Long? = null

        for (set in completedSets) {
            val completedAt = set.completedAt ?: continue
            if (set.id in batchSetIds) {
                prevCompletedAt = completedAt
                continue
            }
            val windowEnd = completedAt + 15_000L
            val defaultDurationMs = if (set.durationSec != null && set.durationSec > 0) {
                set.durationSec * 1000L + 5_000L
            } else {
                45_000L
            }
            val rawStart = completedAt - defaultDurationMs
            val clampedStart = if (prevCompletedAt != null) {
                max(rawStart, prevCompletedAt + 10_000L)
            } else {
                rawStart
            }
            val windowStart = min(clampedStart, completedAt)

            val inWindow = validSamples.filter { it.first in windowStart..windowEnd }
            if (inWindow.isNotEmpty()) {
                val avg = inWindow.map { it.second }.average().roundToInt()
                val peak = inWindow.maxOf { it.second }
                matches[set.id] = SetHrMatch(avgHrBpm = avg, peakHrBpm = peak)
            } else {
                val nearest = validSamples
                    .filter { abs(it.first - completedAt) <= 60_000L }
                    .minByOrNull { abs(it.first - completedAt) }
                if (nearest != null) {
                    matches[set.id] = SetHrMatch(avgHrBpm = nearest.second, peakHrBpm = nearest.second)
                }
            }

            prevCompletedAt = completedAt
        }

        return WorkoutHrSyncResult(
            workoutAvgHrBpm = workoutAvg,
            workoutMaxHrBpm = workoutMax,
            setMatches = matches,
            sampleCount = validSamples.size
        )
    }

    fun computeExerciseTimeWindows(workout: GymWorkout): Map<Long, ExerciseTimeWindow> {
        val withDoneSets = workout.exercises.mapNotNull { ex ->
            val done = ex.sets.filter { it.completed && it.completedAt != null }
            if (done.isEmpty()) null else ex to done
        }.sortedWith(
            compareBy<Pair<GymWorkoutExercise, List<GymWorkoutSet>>> { (_, done) ->
                done.minOf { it.completedAt!! }
            }.thenBy { (ex, _) -> ex.orderIndex }
        )

        val windows = mutableMapOf<Long, ExerciseTimeWindow>()
        var prevEndMs: Long? = null

        for ((ex, doneSets) in withDoneSets) {
            val doneSorted = doneSets.sortedWith(
                compareBy<GymWorkoutSet> { it.completedAt!! }.thenBy { it.setNumber }
            )
            val firstSet = doneSorted.first()
            val firstAt = firstSet.completedAt!!
            val lastAt = doneSorted.maxOf { it.completedAt!! }

            val startMs = if (isBatchTickedExercise(doneSorted)) {
                val maxLookbackMs = doneSorted.sumOf { s ->
                    if (s.durationSec != null && s.durationSec > 0) {
                        s.durationSec * 1000L + BATCH_TIMED_SET_OVERHEAD_MS
                    } else {
                        BATCH_MAX_PER_REP_SET_MS
                    }
                }
                val lowerBound = if (prevEndMs != null && prevEndMs < firstAt) {
                    min(firstAt, prevEndMs + 10_000L)
                } else {
                    workout.startedAt
                }
                val cappedStart = max(workout.startedAt, lastAt - maxLookbackMs)
                min(firstAt, max(lowerBound, cappedStart))
            } else {
                val firstSetDurationMs = if (firstSet.durationSec != null && firstSet.durationSec > 0) {
                    firstSet.durationSec * 1000L + 5_000L
                } else {
                    45_000L
                }

                val rawStart = max(workout.startedAt, firstAt - firstSetDurationMs)
                if (prevEndMs != null && prevEndMs < firstAt) {
                    max(rawStart, min(firstAt, prevEndMs + 10_000L))
                } else {
                    rawStart
                }
            }
            val endMs = max(lastAt, startMs)

            windows[ex.id] = ExerciseTimeWindow(
                workoutExerciseId = ex.id,
                startMs = startMs,
                endMs = endMs
            )
            prevEndMs = max(prevEndMs ?: 0L, endMs)
        }

        return windows
    }
}
