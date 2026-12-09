package com.mj.liftlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiftReviewTest {
    private fun set(id: Long, w: Double, reps: Int, rpe: Double?, warmup: Boolean = false, note: String = "") =
        LiftSet(id, 1, w, "lb", reps, rpe, warmup, id * 180_000, note)

    @Test fun setNotesJoinTheExerciseNote() {
        val sets = listOf(
            set(1, 135.0, 5, null, warmup = true, note = "felt stiff"),
            set(2, 315.0, 5, 8.0),
            set(3, 315.0, 5, 8.5, note = "knees caved on rep 4"),
        )
        assertEquals("Moved well\nWarm-up: felt stiff\nSet 2: knees caved on rep 4", notesWithSets("Moved well", sets))
        assertEquals("Set 2: knees caved on rep 4", notesWithSets("  ", sets.drop(1)))
        assertEquals("", notesWithSets("", listOf(set(4, 100.0, 5, null))))
    }

    @Test fun liftOnlyLeavesOutTheRestOfTheWorkout() {
        val squat = Review.ExerciseInput(
            "Squat", Kind.BARBELL, Target(3, 3, 5, 2.0, 180),
            listOf(set(1, 405.0, 5, 8.0), set(2, 405.0, 5, 8.0, note = "knee pain on the way up")),
            0, notesWithSets("", listOf(set(2, 405.0, 5, 8.0, note = "knee pain on the way up"))),
            emptyList(), emptyList(), null,
        )
        val legRaise = Review.ExerciseInput("Seated Leg Raise", Kind.PLATES_TWO, Target(3, 10, 15, 1.0, 60),
            emptyList(), 0, "", emptyList(), emptyList(), null)
        val s = Review.SessionInput("Squat", 0, null, "Slept badly", false, null, "lb", false, listOf(squat, legRaise))

        val full = Review.analyze(s)
        assertTrue(full.overall.any { "planned exercises" in it.text })

        val (input, r) = Review.liftOnly(s, "Squat")!!
        assertTrue(r.overall.isEmpty())
        assertEquals(listOf("Squat"), r.exercises.map { it.name })
        assertEquals("", input.note)
        assertTrue("set note is reviewed: ${r.exercises.single().findings}", r.exercises.single().findings.any { it.text.startsWith("Pain") })
        assertTrue(AiPrompt.workoutTask(input, r, liftOnly = true).prompt.contains("ONE exercise"))
        assertNull(Review.liftOnly(s, "Bench Press"))
    }

    @Test fun midWorkoutUnfinishedIsProgressNotAWarning() {
        val bench = Review.ExerciseInput("Bench Press", Kind.BARBELL, Target(3, 3, 5, 2.0, 180),
            listOf(set(1, 275.0, 5, 8.0)), 0, "", emptyList(), emptyList(), null)
        val row = Review.ExerciseInput("Dumbbell Row", Kind.DUMBBELL, Target(3, 8, 12, 2.0, 90),
            emptyList(), 0, "", emptyList(), emptyList(), null)
        val active = Review.SessionInput("Chest", 0, null, "", false, null, "lb", false, listOf(bench, row))
        val live = Review.analyze(active)
        assertTrue(live.overall.any { it.level == Review.Level.INFO && it.text == "1 of 2 planned exercises so far. Still to do: Dumbbell Row." })
        val benchLive = live.exercises.first().findings
        assertTrue(benchLive.any { it.level == Review.Level.INFO && it.text == "1 of 3 sets so far." })
        assertTrue(benchLive.none { "planned sets" in it.text })

        val done = Review.analyze(active.copy(finishedAt = 3_600_000))
        assertTrue(done.overall.any { it.level == Review.Level.WARN && "Skipped: Dumbbell Row" in it.text })
        assertTrue(done.exercises.first().findings.any { it.level == Review.Level.WARN && it.text == "Did 1 of 3 planned sets." })
    }
}
