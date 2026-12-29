package com.mj.liftlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PainTest {
    private var id = 0L
    private fun set(w: Double, reps: Int, rpe: Double? = 8.0, note: String = "", warmup: Boolean = false) =
        LiftSet(++id, 1, w, "lb", reps, rpe, warmup, id * 1000, note)

    // The real case: right knee pain on set 1, nothing on the 3 sets after.
    private val faded = listOf(
        set(405.0, 5, note = "right knee pain"), set(405.0, 5), set(405.0, 5), set(405.0, 5),
    )

    @Test fun painOnTheFirstSetOnlyWarmedOut() {
        val p = Notes.pain(notesWithSets("", faded), faded)!!
        assertEquals(Notes.PainCourse.WARMED_OUT, p.course)
        assertEquals("right knee", p.bodyPart)
        assertEquals("Right knee pain on set 1, gone by set 2", p.summary)
        assertTrue(p.nextSession, p.nextSession.contains("Warm the right knee well"))
    }

    @Test fun painOnTheLastSetPersisted() {
        val sets = listOf(set(405.0, 5), set(405.0, 5, note = "knee hurt"), set(405.0, 4, note = "knee pain again"))
        val p = Notes.pain("", sets)!!
        assertEquals(Notes.PainCourse.PERSISTED, p.course)
        assertEquals("Knee pain from set 2, still there on set 3", p.summary)
    }

    @Test fun stoppingAfterAPainfulSetPersisted() {
        val p = Notes.pain("", listOf(set(405.0, 5, note = "sharp pain in my back")))!!
        assertEquals(Notes.PainCourse.PERSISTED, p.course)
    }

    @Test fun warmUpPainThatFaded() {
        val sets = listOf(set(135.0, 5, null, "knee achy", warmup = true), set(405.0, 5))
        assertEquals(Notes.PainCourse.WARMED_OUT, Notes.pain("", sets)!!.course)
    }

    @Test fun overallNoteOnly() {
        val sets = listOf(set(405.0, 5), set(405.0, 5))
        assertEquals(Notes.PainCourse.WARMED_OUT, Notes.pain("Knee pain at first, went away after", sets)!!.course)
        assertEquals(Notes.PainCourse.UNCLEAR, Notes.pain("Knee hurt today", sets)!!.course)
        assertNull(Notes.pain("No pain, felt strong", sets))
        val end = Notes.pain("Left shoulder pain on the last set, elbows flared", sets)!!
        assertEquals(Notes.PainCourse.PERSISTED, end.course)
        assertEquals("Left shoulder pain at the end (\"Left shoulder pain on the last set\")", end.summary)
    }

    @Test fun reviewTreatsFadedPainAsAWarmUpNote() {
        val e = Review.ExerciseInput("Squat", Kind.BARBELL, Target(4, 3, 5, 2.0, 180), faded, 0,
            notesWithSets("", faded), emptyList(), emptyList(), Suggestion(410.0, 3, ""))
        val r = Review.analyze(Review.SessionInput("Squat", 0, 3_600_000, "", false, 2, "lb", false, listOf(e)))
        val f = r.exercises.single()
        assertFalse(f.findings.toString(), f.findings.any { it.text.startsWith("Pain noted") })
        assertTrue(f.findings.toString(), f.findings.any { it.text.startsWith("Early pain that faded: Right knee pain on set 1") })
        assertTrue(f.nextTime!!, f.nextTime!!.startsWith("Warm the right knee well first. Coach's call: 410"))
        assertFalse(r.headline, r.headline.startsWith("Pain"))
    }

    @Test fun coachHoldsOnlyForPainThatLasted() {
        val s = Suggestion(410.0, 3, "Add 5.")
        val lasted = listOf(set(405.0, 5), set(405.0, 5, note = "knee pain"))
        val lastTime = LastTime(0, 0, "", lasted)
        assertEquals(405.0, Calc.holdForPain(s, Notes.pain("", lasted), lastTime, "lb").weight!!, 0.0)
        assertEquals(410.0, Calc.holdForPain(s, Notes.pain("", faded), LastTime(0, 0, "", faded), "lb").weight!!, 0.0)
    }

    @Test fun nextSetAfterAPainfulSet() {
        val t = Target(4, 3, 5, 2.0, 180)
        val one = Calc.nextSet(t, listOf(set(405.0, 5, 7.0, "knee pain")), Kind.BARBELL, "lb", false)!!
        assertEquals(405.0, one.weight!!, 0.0) // would have been a bump at @7
        assertTrue(one.why, one.why.contains("warms out"))
        val two = Calc.nextSet(t, listOf(set(405.0, 5, note = "knee pain"), set(405.0, 5, note = "still hurts")), Kind.BARBELL, "lb", false)!!
        assertEquals(365.0, two.weight!!, 0.0)
    }

    @Test fun blockStartCutsOnlyForPainThatLasted() {
        val day = 86_400_000L
        val now = 100 * day
        fun start(sets: List<LiftSet>) = BlockStart.analyze(
            listOf(BlockStart.LiftInput(1, "Squat", Kind.BARBELL, Target(3, 3, 5, 2.0, 180), listOf(LastTime(now - 3 * day, 0, notesWithSets("", sets), sets)))),
            now - 3 * day, now, Block.week(1, 5), "lb", false,
        ).lifts.single()
        val clean = Calc.e1rm(405.0, 5, 8.0)
        val f = start(faded)
        assertEquals(clean, f.e1rm!!, 0.01)
        assertTrue(f.why, f.why.contains("no cut, just warm up well"))
        val lasted = start(listOf(set(405.0, 5), set(405.0, 5, note = "knee pain")))
        assertEquals(clean * 0.95, lasted.e1rm!!, 0.01)
    }
}
