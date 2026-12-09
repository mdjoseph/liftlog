package com.mj.liftlog

import com.mj.liftlog.PlanChanges.Add
import com.mj.liftlog.PlanChanges.Edit
import com.mj.liftlog.PlanChanges.Swap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanChangesTest {
    private var nextId = 0L
    private fun item(name: String, kind: Kind, sets: Int, min: Int, max: Int, rir: Double?, rest: Int?) =
        PlanItem(++nextId, 0, nextId, name, kind, Target(sets, min, max, rir, rest))

    private fun day(wd: Int, name: String, vararg items: PlanItem) = PlanDay(wd.toLong(), wd, name, items.toList())

    private val plan = listOf(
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
    private val review = PlanReview.analyze(plan, useRir = false)

    @Test fun ruleChangesForMyPlan() {
        val c = PlanChanges.fromRules(plan, review, useRir = false)
        val labels = c.map { it.label }
        assertEquals(labels.joinToString("\n"), 9, c.size)
        assertTrue(c.contains(Add(4, "Paused Squat", Kind.BARBELL, Target(3, 3, 5, 3.0, 180),
            "Add Paused Squat on Thursday (OHP): 3 × 3–5 @7, rest 3:00. A lighter second squat day.", PlanChanges.Source.RULES)))
        assertTrue(c.any { it is Add && it.weekday == 6 && it.exercise == "Paused Bench Press" })
        assertTrue(c.any { it is Add && it.weekday == 6 && it.exercise == "Lat Pulldown" && it.kind == Kind.MACHINE })
        assertTrue(c.any { it is Add && it.weekday == 6 && it.exercise == "Dumbbell Curl" })
        assertTrue(c.any { it is Edit && it.exercise == "Deadlift" && it.sets == 4 })
        assertTrue(c.any { it is Edit && it.exercise == "Lateral Raise" && it.sets == 5 })
        assertTrue(c.any { it is Edit && it.exercise == "Rear Delt Fly" && it.sets == 5 })
        // Chest and back are covered by the added paused bench and pulldowns, so no extra set changes for them.
        assertTrue(c.none { it is Edit && (it.exercise == "Incline Dumbbell Press" || it.exercise == "Dumbbell Row") })
        assertTrue(c.contains(Swap(listOf(1, 3), "Core Work", "Cable Crunch", Kind.MACHINE,
            "Swap Core Work for Cable Crunch (Monday and Wednesday). Same sets and reps.", PlanChanges.Source.RULES)))
        assertTrue(c.any { it is Swap && it.old == "Tricep Kickback" && it.weekdays == listOf(2) })
        assertEquals(c.size, c.map { it.key }.toSet().size)
    }

    @Test fun ruleTargetFixes() {
        val p = listOf(day(1, "Heavy",
            item("Bench Press", Kind.BARBELL, 8, 8, 12, 0.0, 60),
            item("Lateral Raise", Kind.DUMBBELL, 3, 10, 30, 4.0, 240)))
        val c = PlanChanges.fromRules(p, PlanReview.analyze(p, false), false).filterIsInstance<Edit>()
        val bench = c.filter { it.exercise == "Bench Press" }
        assertTrue(bench.any { it.repMin == 3 && it.repMax == 6 })
        assertTrue(bench.any { it.sets == 5 })
        assertTrue(bench.any { it.rest == 180 })
        assertTrue(bench.any { it.rir == 2.0 && it.label.endsWith("effort @10 → @8.") })
        val lat = c.filter { it.exercise == "Lateral Raise" }
        assertTrue(lat.any { it.repMax == 16 })
        assertTrue(lat.any { it.rest == 90 })
        assertTrue(lat.any { it.rir == 2.0 })
        // Edits to different fields of one exercise combine.
        val t = bench.fold(Target(8, 8, 12, 0.0, 60)) { acc, e -> e.applyTo(acc) }
        assertEquals(Target(5, 3, 6, 2.0, 180), t)
    }

    @Test fun aiLinesAreCheckedAgainstThePlan() {
        val lines = listOf(
            "- ADD | Saturday | lat pulldown | 3 | 8-12 | 8",
            "- SWAP | ALL | Tricep Kickback | Cable Pushdown",
            "- SETS | Tue | Bench Press | 4",
            "- ADD | Friday | Curl | 3 | 10-12 | 9",
            "- SWAP | Tuesday | Hammer Curl | Cable Curl",
            "- SETS | Chest | Incline Dumbbell Press | 12",
            "- ADD | Deadlift | Face Pull | 3 | 15–20",
            "- MAKE IT BETTER | please",
        )
        val parsed = PlanChanges.fromAi(lines, plan, mapOf("lat pulldown" to Kind.MACHINE), useRir = false)
        assertEquals(4, parsed.changes.size)
        assertEquals(4, parsed.rejected.size)
        assertTrue(parsed.rejected.any { it.startsWith("ADD | Friday") })
        val pulldown = parsed.changes.first() as Add
        assertEquals(Add(6, "Lat Pulldown", Kind.MACHINE, Target(3, 8, 12, 2.0, 120),
            "Add Lat Pulldown on Saturday (Deadlift): 3 × 8–12 @8, rest 2:00.", PlanChanges.Source.AI), pulldown)
        val face = parsed.changes.filterIsInstance<Add>().single { it.exercise == "Face Pull" }
        assertEquals(Target(3, 15, 20, 1.0, 60), face.target)
        assertTrue(parsed.changes.any { it is Edit && it.weekday == 2 && it.exercise == "Bench Press" && it.sets == 4 })

        // Merging drops the AI's duplicates of rule changes (the pulldown and the kickback swap).
        val merged = PlanChanges.merge(PlanChanges.fromRules(plan, review, false), parsed.changes)
        assertEquals(9 + 2, merged.size)
        assertEquals(PlanChanges.Source.RULES, merged.single { it.key == "add:6:lat pulldown" }.source)
    }

    @Test fun aiReplyWithChangesSection() {
        val parts = AiPrompt.parse(
            "SUMMARY: Good base.\nSUGGESTIONS:\n- Add pulldowns on Saturday.\n- Swap kickbacks.\nCHANGES:\n- ADD | Saturday | Lat Pulldown | 3 | 8-12 | 8\n- SWAP | Tuesday | Tricep Kickback | Cable Pushdown\n",
            AiPrompt.SUGGESTIONS_HEADER,
        )
        assertEquals("Good base.", parts.summary)
        assertEquals(listOf("Add pulldowns on Saturday.", "Swap kickbacks."), parts.missed)
        assertEquals(2, parts.changes.size)
        assertTrue(AiPrompt.buildPlan(plan, review, false).contains("SWAP | <day, or ALL>"))
    }

    @Test fun kindGuesses() {
        assertEquals(Kind.DUMBBELL, PlanChanges.guessKind("Dumbbell Curl"))
        assertEquals(Kind.MACHINE, PlanChanges.guessKind("Cable Pushdown"))
        assertEquals(Kind.BODYWEIGHT, PlanChanges.guessKind("Pull-Up"))
        assertEquals(Kind.BARBELL, PlanChanges.guessKind("Paused Bench Press"))
    }
}
