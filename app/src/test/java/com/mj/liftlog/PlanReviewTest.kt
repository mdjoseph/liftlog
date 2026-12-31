package com.mj.liftlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanReviewTest {
    private var nextId = 0L
    private fun item(name: String, kind: Kind, sets: Int, min: Int, max: Int, rir: Double?, rest: Int?) =
        PlanItem(++nextId, 0, nextId, name, kind, Target(sets, min, max, rir, rest))

    private fun day(wd: Int, name: String, vararg items: PlanItem) = PlanDay(wd.toLong(), wd, name, items.toList())

    /** The athlete's actual week. */
    private fun myPlan() = listOf(
        day(1, "Squat",
            item("Squat", Kind.BARBELL, 3, 3, 5, 2.0, 180),
            item("Seated Leg Raise", Kind.PLATES_TWO, 3, 10, 15, 1.0, 60),
            item("Core Work", Kind.BODYWEIGHT, 3, 10, 15, 1.0, 60)),
        day(2, "Chest",
            item("Bench Press", Kind.BARBELL, 3, 3, 5, 2.0, 180),
            item("Incline Dumbbell Press", Kind.DUMBBELL, 3, 8, 12, 2.0, 120),
            item("Tricep Kickback", Kind.DUMBBELL, 3, 10, 15, 1.0, 60),
            item("Dumbbell Row", Kind.DUMBBELL, 3, 8, 12, 2.0, 90)),
        day(3, "Hinge",
            item("Dumbbell RDL", Kind.DUMBBELL, 3, 8, 12, 2.0, 120),
            item("Nordic Hamstring Curl", Kind.BODYWEIGHT, 3, 4, 8, 2.0, 120),
            item("Core Work", Kind.BODYWEIGHT, 3, 10, 15, 1.0, 60),
            item("Seated Leg Raise", Kind.PLATES_TWO, 3, 10, 15, 1.0, 60)),
        day(4, "OHP",
            item("Seated Overhead Press", Kind.BARBELL, 3, 6, 10, 2.0, 120),
            item("Rear Delt Fly", Kind.DUMBBELL, 3, 12, 20, 1.0, 60),
            item("Forearm Curl", Kind.DUMBBELL, 3, 12, 20, 1.0, 60),
            item("Lateral Raise", Kind.DUMBBELL, 3, 12, 20, 1.0, 60)),
        day(6, "Deadlift", item("Deadlift", Kind.BARBELL, 3, 3, 5, 2.0, 240)),
    )

    private fun texts(r: PlanReview.Result) = r.findings.map { it.text } + r.days.flatMap { d -> d.findings.map { it.text } }

    @Test fun recognisesExercises() {
        assertEquals(mapOf(PlanReview.Muscle.QUADS to 1.0), PlanReview.profile("Seated Leg Raise")!!.muscles)
        assertEquals(PlanReview.Muscle.HAMSTRINGS, PlanReview.profile("Nordic Hamstring Curl")!!.muscles.keys.single())
        assertEquals(PlanReview.Muscle.FOREARMS, PlanReview.profile("Forearm Curl")!!.muscles.keys.single())
        assertEquals(PlanReview.Pattern.H_PULL, PlanReview.profile("Dumbbell Row")!!.pattern)
        assertEquals(PlanReview.Pattern.V_PUSH, PlanReview.profile("Seated Overhead Press")!!.pattern)
        assertEquals(PlanReview.Muscle.TRICEPS, PlanReview.profile("Overhead Tricep Extension")!!.muscles.keys.single())
        assertEquals(PlanReview.Muscle.ABS, PlanReview.profile("Hanging Leg Raise")!!.muscles.keys.single())
        assertNull(PlanReview.profile("Zercher Carry Thing"))
        assertEquals(PlanReview.Lift.BENCH, PlanReview.lift("Close-Grip Bench Press"))
        assertNull(PlanReview.lift("Dumbbell RDL"))
        assertNull(PlanReview.lift("Incline Dumbbell Press"))
        assertEquals(PlanReview.Lift.SQUAT, PlanReview.lift("Pause Squat"))
    }

    @Test fun myPlanGetsTheExpectedAdvice() {
        val r = PlanReview.analyze(myPlan(), useRir = false)
        val t = texts(r)
        assertTrue(t.any { it.startsWith("Squat is trained once a week") && it.contains("on Thursday (OHP)") })
        assertTrue(t.any { it.startsWith("Bench is trained once a week") && it.contains("on Saturday (Deadlift)") })
        assertTrue(t.any { it.startsWith("Deadlift: only 3 working sets") })
        assertTrue(t.any { it.startsWith("No vertical pulling") && it.contains("Saturday (Deadlift)") })
        assertTrue(t.any { it.startsWith("Pressing outweighs pulling: 9 pressing sets vs 3") })
        assertTrue(t.any { it.startsWith("Only Deadlift (about 20 min)") })
        assertTrue(t.none { it.contains("comes before") || it.contains("rest is short") })
        assertEquals(1, r.notes.count { it.startsWith("Seated Leg Raise") })
        val muscles = r.muscles.associate { it.muscle to it }
        assertEquals(9.0, muscles[PlanReview.Muscle.QUADS]!!.sets, 0.0)
        assertEquals(PlanReview.Status.OK, muscles[PlanReview.Muscle.QUADS]!!.status)
        assertEquals(PlanReview.Status.LOW, muscles[PlanReview.Muscle.BICEPS]!!.status)
        assertEquals(PlanReview.Status.LOW, muscles[PlanReview.Muscle.CHEST]!!.status)
        assertEquals(7.5, muscles[PlanReview.Muscle.TRICEPS]!!.sets, 0.0)
        assertTrue(r.swaps.any { it.text.startsWith("Tricep Kickback →") })
        assertTrue(r.swaps.any { it.text.startsWith("Core Work →") })
        assertEquals(1, r.swaps.count { it.text.startsWith("Core Work") })
        assertTrue(r.notes.any { it.startsWith("Seated Leg Raise: counted as a leg extension") })
        assertEquals("Solid base, with room to improve", r.headline)
        assertEquals(r, PlanReview.analyze(myPlan(), useRir = false))
    }

    @Test fun warnsAboutOverreaching() {
        val days = (1..7).map { wd ->
            day(wd, "Day $wd",
                item("Bench Press", Kind.BARBELL, 4, 1, 3, 0.0, 90),
                item("Cable Fly", Kind.MACHINE, 3, 10, 15, 1.0, 60))
        }
        val r = PlanReview.analyze(days, useRir = false)
        val t = texts(r)
        assertTrue(t.contains("No rest days. Take at least one full day off a week."))
        assertTrue(t.any { it.startsWith("Chest: about 49 sets a week") })
        assertTrue(t.any { it.startsWith("Bench Press: planned at @10 every week") })
        assertTrue(t.any { it.startsWith("Bench Press: 1:30 rest is short") })
        assertEquals("A few things to fix", r.headline)
    }

    @Test fun orderAndRanges() {
        val r = PlanReview.analyze(listOf(day(1, "Legs",
            item("Leg Curl", Kind.MACHINE, 3, 8, 25, 1.0, 60),
            item("Squat", Kind.BARBELL, 8, 8, 12, 2.0, 180))), useRir = true)
        val t = texts(r)
        assertTrue(t.any { it.startsWith("Leg Curl comes before Squat") })
        assertTrue(t.any { it.startsWith("Leg Curl: 8–25 is a very wide range") })
        assertTrue(t.any { it.startsWith("Squat: 8–12 reps. For strength") })
        assertTrue(t.any { it.startsWith("Squat: 8 sets in a row") })
    }

    @Test fun blockPeakWarning() {
        val days = listOf(day(1, "Squat", item("Squat", Kind.BARBELL, 3, 3, 5, 1.0, 180)))
        assertTrue(PlanReview.analyze(days, false, -1.0).findings.any { it.text.startsWith("With the training block on") })
        assertFalse(PlanReview.analyze(days, false, null).findings.any { it.text.startsWith("With the training block on") })
    }

    @Test fun emptyPlan() {
        assertEquals("Your plan is empty", PlanReview.analyze(emptyList(), false).headline)
    }

    @Test fun aiPlanPrompt() {
        val r = PlanReview.analyze(myPlan(), useRir = false)
        val p = AiPrompt.buildPlan(myPlan(), r, blockOn = true)
        assertTrue(p.contains("Monday - Squat: Squat 3 x 3-5 at RPE 8, rest 3:00; Seated Leg Raise 3 x 10-15 at RPE 9, rest 1:00"))
        assertTrue(p.contains("Friday: rest"))
        assertTrue(p.contains("Training block with a deload week: on."))
        assertTrue(p.contains("- Saturday: Only Deadlift"))
        assertTrue(p.contains(AiPrompt.SUGGESTIONS_HEADER))
        val parts = AiPrompt.parse("SUMMARY: Good base.\nSUGGESTIONS:\n- Add lat pulldowns 3 x 10 on Saturday.", AiPrompt.SUGGESTIONS_HEADER)
        assertEquals(listOf("Add lat pulldowns 3 x 10 on Saturday."), parts.missed)
    }

    @Test fun askPromptCarriesThePlanTheQuestionAndEarlierTurns() {
        val r = PlanReview.analyze(myPlan(), useRir = false)
        val p = AiPrompt.buildAsk(
            "Where can I fit in more arm work?", myPlan(), r, blockOn = false,
            earlier = listOf(AiPrompt.Turn("Is my week balanced?", "Mostly; pulling is light.")),
        )
        assertTrue(p.contains("Monday - Squat: Squat 3 x 3-5 at RPE 8"))
        assertTrue(p.contains("The athlete asks: \"Where can I fit in more arm work?\""))
        assertTrue(p.contains("Athlete: Is my week balanced?"))
        assertTrue(p.contains("Coach: Mostly; pulling is light."))
        assertTrue(p, p.contains("Saturday") && p.contains("Estimated session lengths: ") && p.contains(" min"))
        assertTrue(p.contains("ADD | <day>"))
        // Plan review prompt is unchanged by the shared plan text.
        assertTrue(AiPrompt.buildPlan(myPlan(), r, false).contains("3 to 5 lines"))
    }

    @Test fun askAnswerWithNoChange() {
        val parts = AiPrompt.parse("SUMMARY: Your arms get enough.\nSUGGESTIONS:\n- Nothing to change.", AiPrompt.SUGGESTIONS_HEADER)
        assertEquals("Your arms get enough.", parts.summary)
        assertTrue(parts.missed.isEmpty())
        assertTrue(parts.changes.isEmpty())
    }
}
