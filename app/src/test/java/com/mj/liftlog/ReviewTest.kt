package com.mj.liftlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NotesTest {
    private fun tags(text: String) = Notes.parse(text).map { it.tag }

    @Test fun painWithBodyPart() {
        val hit = Notes.parse("Left knee pain on the last rep").single { it.tag == Notes.Tag.PAIN }
        assertEquals("left knee", hit.bodyPart)
    }

    @Test fun negatedPainIsIgnored() {
        assertTrue(Notes.Tag.PAIN !in tags("No pain today, knees felt fine"))
        assertTrue(Notes.Tag.PAIN !in tags("pain free"))
        assertTrue(Notes.Tag.PAIN !in tags("didn't hurt at all"))
    }

    @Test fun formCues() {
        val hits = Notes.parse("Knees caved a bit on rep 3, hips shot up on the last one")
        assertEquals(2, hits.count { it.tag == Notes.Tag.FORM })
        assertTrue(hits.first().cue!!.startsWith("Knees caving"))
    }

    @Test fun depthIsNotNegatedAway() {
        assertTrue(Notes.Tag.FORM in tags("didn't hit depth on set 2"))
    }

    @Test fun speedAndEnergy() {
        assertEquals(listOf(Notes.Tag.TIRED, Notes.Tag.SLOW), tags("Bad sleep, every rep was a grind"))
        assertTrue(Notes.Tag.FAST in tags("Bar flew, felt easy"))
        assertTrue(Notes.Tag.SLOW !in tags("wasn't slow"))
    }

    @Test fun missedRep() {
        assertTrue(Notes.Tag.MISSED in tags("Missed the last rep at lockout"))
    }

    @Test fun emptyNote() {
        assertTrue(Notes.parse("   ").isEmpty())
    }
}

class BlockTest {
    @Test fun fiveWeekBlockBuildsEffortThenDeloads() {
        val weeks = (1..5).map { Block.week(it, 5) }
        assertEquals(listOf(1.0, 0.5, -0.5, -1.0), weeks.take(4).map { it.rirOffset })
        assertTrue(weeks[4].deload)
        assertFalse(weeks[3].deload)
    }

    @Test fun adjustTargets() {
        val t = Target(3, 3, 5, 2.0, 180)
        assertEquals(3.0, Block.adjust(t, Block.week(1, 5)).rir!!, 0.0)   // @7
        assertEquals(1.0, Block.adjust(t, Block.week(4, 5)).rir!!, 0.0)   // @9
        val deload = Block.adjust(t, Block.week(5, 5))
        assertEquals(2, deload.sets)
        assertEquals(5.0, deload.rir!!, 0.0)
        assertEquals(t, Block.adjust(t, null))
    }

    @Test fun blocksRepeat() {
        val start = LocalDate.of(2026, 12, 7) // a Monday
        assertEquals(1, Block.weekAt(start, 5, LocalDate.of(2026, 12, 9)).number)
        assertEquals(5, Block.weekAt(start, 5, LocalDate.of(2027, 1, 4)).number)
        assertEquals(1, Block.weekAt(start, 5, LocalDate.of(2027, 1, 11)).number)
    }
}

class ReviewTest {
    private var id = 0L
    private fun set(w: Double, reps: Int, rpe: Double?, atSec: Long, warmup: Boolean = false) =
        LiftSet(++id, 1, w, "lb", reps, rpe, warmup, atSec * 1000)

    private fun session(vararg ex: Review.ExerciseInput, note: String = "", deload: Boolean = false) =
        Review.SessionInput("Squat", 0, 3_600_000, note, deload, if (deload) 5 else 2, "lb", false, ex.toList())

    private fun squat(
        sets: List<LiftSet>,
        note: String = "",
        previous: List<LastTime> = emptyList(),
        feel: Int = 0,
    ) = Review.ExerciseInput(
        "Squat", Kind.BARBELL, Target(3, 3, 5, 2.0, 180), sets, feel, note, previous, emptyList(),
        Suggestion(420.0, 3, ""),
    )

    @Test fun cleanSessionOnTarget() {
        val r = Review.analyze(session(squat(listOf(set(415.0, 5, 8.0, 0), set(415.0, 5, 8.0, 200), set(415.0, 5, 8.0, 400)))))
        val ex = r.exercises.single()
        assertTrue(ex.findings.any { it.text.startsWith("Hit the top of the rep range") })
        assertTrue(ex.findings.any { it.text.startsWith("Effort on target") })
        assertTrue(ex.findings.none { it.level == Review.Level.WARN })
        assertEquals("Coach's call: 420 × 3.", ex.nextTime)
        assertEquals("415 × 5, 5, 5  (@8 avg)", ex.summary)
    }

    @Test fun fatigueAndShortRest() {
        val sets = listOf(set(415.0, 5, 8.0, 0), set(415.0, 4, 9.0, 60), set(415.0, 2, 10.0, 120))
        val ex = Review.analyze(session(squat(sets))).exercises.single()
        assertTrue(ex.findings.any { it.text.startsWith("Reps fell from 5 to 2") })
        assertTrue(ex.findings.any { it.text.startsWith("Rested about 1:00") && it.level == Review.Level.WARN })
        assertTrue(ex.findings.any { it.text.contains("fell short of 3 reps") })
        assertTrue(ex.findings.any { it.text.startsWith("Effort ran above target") })
    }

    @Test fun painInNotesTakesPriorityAndRepeatsAreFlagged() {
        val before = LastTime(-86_400_000, 0, "knee pain again", listOf(set(405.0, 5, 8.0, -1)))
        val ex = squat(listOf(set(415.0, 5, 8.0, 0), set(415.0, 5, 8.0, 200), set(415.0, 5, 8.0, 400)),
            note = "Sharp pain in my knee on the last set", previous = listOf(before))
        val r = Review.analyze(session(ex))
        assertEquals("Pain came up: read this first", r.headline)
        val f = r.exercises.single().findings
        assertTrue(f.any { it.text.startsWith("Pain noted (knee)") })
        assertTrue(f.any { it.text.startsWith("Pain (knee) also came up in 1 of your last 1") })
        assertTrue(r.exercises.single().nextTime!!.startsWith("Go lighter or swap"))
    }

    @Test fun slowNoteContradictsLowRpe() {
        val ex = squat(listOf(set(415.0, 5, 7.0, 0), set(415.0, 5, 7.0, 200), set(415.0, 5, 7.0, 400)), note = "every rep was a grind")
        val f = Review.analyze(session(ex)).exercises.single().findings
        assertTrue(f.any { it.text.startsWith("Your note says the reps were slow") })
    }

    @Test fun progressComparedWithLastNormalSession() {
        val deload = LastTime(-86_400_000, 0, "", listOf(set(375.0, 3, 6.0, -10)), deload = true)
        val normal = LastTime(-2 * 86_400_000L, 0, "", listOf(set(405.0, 5, 8.0, -20)), deload = false)
        val ex = squat(listOf(set(415.0, 5, 8.0, 0), set(415.0, 5, 8.0, 200), set(415.0, 5, 8.0, 400)), previous = listOf(deload, normal))
        val f = Review.analyze(session(ex)).exercises.single().findings
        assertTrue(f.any { it.text.startsWith("Up from last time: e1RM 500 → 512") })
    }

    @Test fun skippedPlannedExercise() {
        val skipped = Review.ExerciseInput("Core Work", Kind.BODYWEIGHT, Target(3, 10, 15, 1.0, 60), emptyList(), 0, "",
            emptyList(), emptyList(), null)
        val r = Review.analyze(session(squat(listOf(set(415.0, 5, 8.0, 0))), skipped))
        assertTrue(r.overall.any { it.text == "Did 1 of 2 planned exercises. Skipped: Core Work." })
    }

    @Test fun sameInputSameReview() {
        val s = session(squat(listOf(set(415.0, 5, 8.0, 0), set(415.0, 3, 9.5, 90)), note = "knees caved, tired"))
        assertEquals(Review.analyze(s), Review.analyze(s))
    }
}

class NoteContextTest {
    @Test fun painQuotesItsClause() {
        val hit = Notes.parse("Left shoulder pain on the last set, elbows flared").single { it.tag == Notes.Tag.PAIN }
        assertEquals("Left shoulder pain on the last set", hit.context)
        assertEquals("left shoulder", hit.bodyPart)
    }
}

class AiPromptTest {
    private fun sampleSession(): Review.SessionInput {
        val sets = listOf(
            LiftSet(1, 1, 225.0, "lb", 3, 8.0, false, 0),
            LiftSet(2, 1, 225.0, "lb", 2, 9.5, false, 200_000),
        )
        val bench = Review.ExerciseInput(
            "Bench Press", Kind.BARBELL, Target(3, 3, 5, 3.0, 180), sets, 2,
            "Left shoulder pain on the last set, felt a twinge in my pec", emptyList(), emptyList(), null,
        )
        return Review.SessionInput("Chest", 0, 3_600_000, "slept 5 hours", false, 1, "lb", false, listOf(bench))
    }

    @Test fun promptCarriesNumbersNotesAndFindings() {
        val s = sampleSession()
        val p = AiPrompt.workoutTask(s, Review.analyze(s)).prompt
        assertTrue(p.contains("Workout: Chest (training block week 1)"))
        assertTrue(p.contains("Planned: 3 sets of 3–5 at RPE 7"))
        assertTrue(p.contains("Rated: Rough"))
        assertTrue(p.contains("felt a twinge in my pec"))
        assertTrue(p.contains("Session note: \"slept 5 hours\""))
        assertTrue(p.contains("- Pain noted (left shoulder)"))
        assertTrue(p.contains(AiPrompt.MISSED_HEADER))
    }

    @Test fun longNotesAreClipped() {
        val s = sampleSession().let { it.copy(note = "x".repeat(2000)) }
        val p = AiPrompt.workoutTask(s, Review.analyze(s)).prompt
        assertTrue(p.contains("x".repeat(400) + "…"))
        assertFalse(p.contains("x".repeat(401)))
    }

    @Test fun parsesWellFormedReply() {
        val parts = AiPrompt.parse(
            "SUMMARY: Solid start, but the shoulder comes first.\n\nMISSED BY RULES:\n- Pec twinge: keep an eye on it.\n- Short sleep likely raised the RPE."
        )
        assertEquals("Solid start, but the shoulder comes first.", parts.summary)
        assertEquals(listOf("Pec twinge: keep an eye on it.", "Short sleep likely raised the RPE."), parts.missed)
    }

    @Test fun parsesMessyReply() {
        val parts = AiPrompt.parse("**Summary:** Good work today.\n**Missed by rules:**\n* Nothing extra.")
        assertEquals("Good work today.", parts.summary)
        assertTrue(parts.missed.isEmpty())
        assertEquals("Just text.", AiPrompt.parse("Just text.").summary)
    }
}
