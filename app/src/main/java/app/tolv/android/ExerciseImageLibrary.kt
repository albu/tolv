package app.tolv.android

import android.content.Context
import android.util.Log
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight bundled index of free-exercise-db image entries (`name\tid`) with
 * hybrid token + Levenshtein text-distance matching.
 */
object ExerciseImageLibrary {

    private const val TAG = "TOLV_EX_LIB"
    private const val ASSET_NAME = "exercise_images.tsv"

    const val IMAGE_BASE_URL =
        "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises/"
    const val AUTO_MATCH_MIN_SCORE = 0.82

    data class LibraryExercise(
        val name: String,
        val id: String
    ) {
        fun imageUrl(poseIndex: Int = 0): String = ExerciseImageLibrary.imageUrl(id, poseIndex)
    }

    data class LibraryMatch(
        val exercise: LibraryExercise,
        val score: Double
    )

    private val STOP_WORDS = setOf(
        "with", "on", "the", "a", "an", "of", "to", "from", "using", "and", "in", "at", "for"
    )

    private val ABBREVIATIONS = mapOf(
        "db" to listOf("dumbbell"),
        "bb" to listOf("barbell"),
        "kb" to listOf("kettlebell"),
        "rdl" to listOf("romanian", "deadlift"),
        "ohp" to listOf("overhead", "press"),
        "bw" to listOf("bodyweight"),
        "ez" to listOf("ez", "bar")
    )

    private val COMPOUND_REGEXES = listOf(
        Regex("\\bpull ups?\\b") to "pullup",
        Regex("\\bpush ups?\\b") to "pushup",
        Regex("\\bchin ups?\\b") to "chinup",
        Regex("\\bsit ups?\\b") to "situp",
        Regex("\\bstep ups?\\b") to "stepup",
        Regex("\\bpull downs?\\b") to "pulldown",
        Regex("\\bpush downs?\\b") to "pushdown",
        Regex("\\bwarm ups?\\b") to "warmup"
    )

    private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    @Volatile
    private var cachedEntries: List<LibraryExercise>? = null

    fun imageUrl(exerciseId: String, poseIndex: Int = 0): String =
        "$IMAGE_BASE_URL$exerciseId/${poseIndex.coerceIn(0, 1)}.jpg"

    fun getEntries(context: Context): List<LibraryExercise> {
        cachedEntries?.let { return it }
        return try {
            val text = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
            val parsed = parseTsv(text)
            cachedEntries = parsed
            parsed
        } catch (e: Exception) {
            Log.e(TAG, "Failed loading $ASSET_NAME", e)
            emptyList()
        }
    }

    fun parseTsv(tsvText: String): List<LibraryExercise> {
        if (tsvText.isBlank()) return emptyList()
        val out = ArrayList<LibraryExercise>(900)
        for (rawLine in tsvText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val tabIdx = line.indexOf('\t')
            if (tabIdx <= 0) continue
            val name = line.substring(0, tabIdx).trim()
            val id = line.substring(tabIdx + 1).trim()
            if (name.isNotEmpty() && id.isNotEmpty()) {
                out.add(LibraryExercise(name = name, id = id))
            }
        }
        return out
    }

    fun search(
        entries: List<LibraryExercise>,
        query: String,
        limit: Int = 8,
        minScore: Double = 0.25
    ): List<LibraryMatch> {
        if (entries.isEmpty() || query.isBlank() || limit <= 0) return emptyList()
        val (qt, qs) = normalizeTokens(query)
        if (qt.isEmpty()) return emptyList()

        val matches = ArrayList<LibraryMatch>()
        for (entry in entries) {
            val (ct, cs) = normalizeTokens(entry.name)
            val score = scoreNormalized(qt, qs, ct, cs)
            if (score >= minScore) {
                matches.add(LibraryMatch(exercise = entry, score = score))
            }
        }
        return matches
            .sortedWith(
                compareByDescending<LibraryMatch> { it.score }
                    .thenBy { it.exercise.name.length }
                    .thenBy { it.exercise.name }
            )
            .take(limit)
    }

    fun findAutoMatch(
        entries: List<LibraryExercise>,
        exerciseName: String,
        minScore: Double = AUTO_MATCH_MIN_SCORE
    ): LibraryMatch? {
        return search(entries, exerciseName, limit = 1, minScore = minScore).firstOrNull()
    }

    fun scoreMatch(query: String, candidate: String): Double {
        val (qt, qs) = normalizeTokens(query)
        val (ct, cs) = normalizeTokens(candidate)
        return scoreNormalized(qt, qs, ct, cs)
    }

    private fun scoreNormalized(
        qt: List<String>,
        qs: String,
        ct: List<String>,
        cs: String
    ): Double {
        if (qt.isEmpty() || ct.isEmpty()) return 0.0
        if (qs == cs) return 1.0

        val queryCoverage = qt.sumOf { q ->
            var best = 0.0
            for (c in ct) {
                val sim = tokenSimilarity(q, c)
                if (sim > best) best = sim
            }
            best
        } / qt.size

        val candPrecision = ct.sumOf { c ->
            var best = 0.0
            for (q in qt) {
                val sim = tokenSimilarity(c, q)
                if (sim > best) best = sim
            }
            best
        } / ct.size

        val maxJoinedLen = max(qs.length, cs.length)
        val strSim = if (maxJoinedLen == 0) {
            1.0
        } else {
            (1.0 - levenshtein(qs, cs).toDouble() / maxJoinedLen).coerceAtLeast(0.0)
        }

        val subBonus = if (cs.contains(qs) || qs.contains(cs)) 0.08 else 0.0
        val prefixBonus = if (cs.startsWith(qs)) 0.05 else 0.0

        return (0.62 * queryCoverage + 0.23 * candPrecision + 0.15 * strSim + subBonus + prefixBonus)
            .coerceAtMost(0.99)
    }

    internal fun normalizeTokens(text: String): Pair<List<String>, String> {
        var s = text.lowercase().replace('-', ' ').replace('/', ' ')
        s = NON_ALNUM_REGEX.replace(s, " ")
        s = MULTI_SPACE_REGEX.replace(s, " ").trim()
        if (s.isEmpty()) return emptyList<String>() to ""

        for ((regex, replacement) in COMPOUND_REGEXES) {
            s = regex.replace(s, replacement)
        }

        val tokens = ArrayList<String>()
        for (raw in s.split(' ')) {
            if (raw.isEmpty()) continue
            val expanded = ABBREVIATIONS[raw]
            if (expanded != null) {
                tokens.addAll(expanded)
            } else if (raw !in STOP_WORDS) {
                val stemmed = stemToken(raw)
                if (stemmed.isNotEmpty()) {
                    tokens.add(stemmed)
                }
            }
        }
        return tokens to tokens.joinToString(" ")
    }

    private fun stemToken(w: String): String {
        if (w == "flyes" || w == "flies") return "fly"
        if (w.length > 4 && w.endsWith("es") &&
            (w.endsWith("sses") || w.endsWith("shes") || w.endsWith("ches") || w.endsWith("xes"))
        ) {
            return w.dropLast(2)
        }
        if (w.length > 3 && w.endsWith('s') && !w.endsWith("ss")) {
            return w.dropLast(1)
        }
        return w
    }

    internal fun tokenSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        if (a.length >= 3 && b.length >= 3 && (a.contains(b) || b.contains(a))) {
            return 0.85 + 0.15 * (min(a.length, b.length).toDouble() / maxLen)
        }
        return (1.0 - levenshtein(a, b).toDouble() / maxLen).coerceAtLeast(0.0)
    }

    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)

        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                val del = prev[j] + 1
                val ins = curr[j - 1] + 1
                val sub = prev[j - 1] + cost
                curr[j] = min(del, min(ins, sub))
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }
}
