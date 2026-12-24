package app.tolv.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExerciseImageLibraryTest {

    private fun loadBundledEntries(): List<ExerciseImageLibrary.LibraryExercise> {
        val candidates = listOf(
            File("src/main/assets/exercise_images.tsv"),
            File("app/src/main/assets/exercise_images.tsv")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate exercise_images.tsv from ${File(".").absolutePath}")
        return ExerciseImageLibrary.parseTsv(file.readText())
    }

    @Test
    fun parseTsvHandlesValidAndMalformedLines() {
        val raw = """
            
            3/4 Sit-Up	3_4_Sit-Up
            MalformedWithoutTab
            	EmptyName
            EmptyId	
            Plank	Plank
        """.trimIndent()

        val parsed = ExerciseImageLibrary.parseTsv(raw)
        assertEquals(2, parsed.size)
        assertEquals(ExerciseImageLibrary.LibraryExercise("3/4 Sit-Up", "3_4_Sit-Up"), parsed[0])
        assertEquals(ExerciseImageLibrary.LibraryExercise("Plank", "Plank"), parsed[1])
        assertEquals(
            "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises/Plank/0.jpg",
            parsed[1].imageUrl(0)
        )
        assertEquals(
            "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises/Plank/1.jpg",
            parsed[1].imageUrl(1)
        )
    }

    @Test
    fun bundledAssetContainsExpectedCountAndMatchesCommonGeminiNames() {
        val entries = loadBundledEntries()
        assertEquals(873, entries.size)

        fun topNames(query: String, limit: Int = 5): List<String> =
            ExerciseImageLibrary.search(entries, query, limit = limit).map { it.exercise.name }

        assertEquals("Barbell Bench Press - Medium Grip", topNames("Barbell Bench Press").first())
        assertEquals("Incline Dumbbell Press", topNames("Incline DB Press").first())
        assertEquals("Pushups", topNames("Push-Ups").first())
        assertEquals("Pullups", topNames("Pull-Ups").first())
        assertEquals("Plank", topNames("Plank").first())
        assertEquals("Face Pull", topNames("Face Pulls").first())

        assertTrue(topNames("Bulgarian Split Squat", 3).contains("Split Squats"))
        assertTrue(topNames("Cable Lateral Raise", 3).contains("Cable Seated Lateral Raise"))
        assertTrue(topNames("DB RDL", 3).contains("Romanian Deadlift"))

        val typoMatches = topNames("bnech press", 4)
        assertTrue(
            "Expected a Bench Press match in $typoMatches",
            typoMatches.any { it.contains("Bench Press", ignoreCase = true) }
        )
    }

    @Test
    fun blankQueryReturnsEmptyList() {
        val entries = loadBundledEntries()
        assertTrue(ExerciseImageLibrary.search(entries, "").isEmpty())
        assertTrue(ExerciseImageLibrary.search(entries, "   ").isEmpty())
    }

    @Test
    fun findAutoMatchAcceptsHighConfidenceAndRejectsAmbiguous() {
        val entries = loadBundledEntries()

        val shouldMatch = listOf(
            "Elliptical Trainer",
            "Banded Single-Leg Glute Bridge",
            "Back Extension (Hyperextension)",
            "Bench Press (Dumbbell)",
            "Face Pull",
            "Seated Cable Row (Bar Grip)",
            "Barbell Bench Press",
            "Push-Ups",
            "Plank"
        )
        for (name in shouldMatch) {
            val match = ExerciseImageLibrary.findAutoMatch(entries, name)
            assertNotNull("Expected auto-match for $name", match)
        }

        val shouldSkip = listOf(
            "Copenhagen Side Plank",
            "Weird Made Up Exercise"
        )
        for (name in shouldSkip) {
            val match = ExerciseImageLibrary.findAutoMatch(entries, name)
            assertNull("Expected no auto-match for $name, got ${match?.exercise?.name}", match)
        }
    }
}
