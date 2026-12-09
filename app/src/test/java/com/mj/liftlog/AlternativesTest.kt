package com.mj.liftlog

import com.mj.liftlog.Alternatives.Gear
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlternativesTest {
    private val noCables = Gear.ALL - Gear.CABLE

    @Test fun cableCrunchWithoutCablesOffersLoadableAbs() {
        val opts = Alternatives.similar("Cable Crunch", noCables)
        val first = opts.first()
        assertTrue(first.sameSlot && first.available)
        assertEquals("Weighted Crunch", first.alt.name)
        assertTrue(opts.none { it.alt.name == "Cable Crunch" })
        // Cable-only options are still listed, but marked as missing gear and after the doable ones.
        val pallof = opts.first { it.alt.name == "Pallof Press" }
        assertEquals(setOf(Gear.CABLE), pallof.missing)
        assertTrue(opts.indexOf(pallof) > opts.indexOfFirst { it.alt.name == "Ab Wheel Rollout" })
    }

    @Test fun recognisesNamesNotInTheCatalog() {
        assertEquals(Alternatives.Slot.ABS_FLEX, Alternatives.slotOf("Core Work"))
        assertEquals(Alternatives.Slot.FOREARMS, Alternatives.slotOf("Forearm Curls"))
        assertEquals(Alternatives.Slot.HAM_CURL, Alternatives.slotOf("Nordic Curl"))
        assertEquals(Alternatives.Slot.ROW, Alternatives.slotOf("Pendlay Row"))
        assertEquals(Alternatives.Slot.QUAD_ISO, Alternatives.slotOf("Seated Leg Raise"))
        assertEquals(null, Alternatives.slotOf("Narrow Stance Something"))
    }

    @Test fun gearGuesses() {
        assertEquals(setOf(Gear.CABLE), Alternatives.gearFor("Cable Crunch"))
        assertEquals(setOf(Gear.CABLE), Alternatives.gearFor("Rope Cable Overhead Thing", Kind.MACHINE))
        assertEquals(setOf(Gear.DUMBBELL), Alternatives.gearFor("Some DB Move", Kind.DUMBBELL))
        assertTrue(Alternatives.gearFor("Core Work", Kind.BODYWEIGHT).isEmpty())
        assertEquals(setOf(Gear.MACHINE), Alternatives.gearFor("Seated Leg Raise", Kind.PLATES_TWO))
    }

    @Test fun excludesWhatIsAlreadyOnTheDay() {
        val opts = Alternatives.similar("Tricep Kickback", noCables, exclude = listOf("Overhead Dumbbell Triceps Extension"))
        assertTrue(opts.none { it.alt.name == "Overhead Dumbbell Triceps Extension" })
        assertNotNull(opts.firstOrNull { it.available })
    }

    @Test fun planSuggestionsRespectEquipment() {
        var id = 0L
        fun item(n: String, k: Kind) = PlanItem(++id, 0, id, n, k, Target(3, 10, 15, 1.0, 60))
        val plan = listOf(
            PlanDay(1, 1, "Squat", listOf(item("Squat", Kind.BARBELL), item("Cable Crunch", Kind.MACHINE))),
            PlanDay(2, 2, "Chest", listOf(item("Bench Press", Kind.BARBELL), item("Tricep Kickback", Kind.DUMBBELL), item("Dumbbell Row", Kind.DUMBBELL))),
            PlanDay(6, 6, "Deadlift", listOf(item("Deadlift", Kind.BARBELL))),
        )
        val r = PlanReview.analyze(plan, useRir = false, have = noCables)
        assertTrue(r.findings.any { "Cable Crunch needs cables" in it.text })
        val changes = PlanChanges.fromRules(plan, r, useRir = false, have = noCables)
        val names = changes.flatMap {
            when (it) { is PlanChanges.Add -> listOf(it.exercise); is PlanChanges.Swap -> listOf(it.new); else -> emptyList() }
        }
        assertTrue("no suggestion needs cables: $names", names.none { Alternatives.missingGear(it, null, noCables).isNotEmpty() })
        val crunch = changes.filterIsInstance<PlanChanges.Swap>().first { it.old == "Cable Crunch" }
        assertEquals("Weighted Crunch", crunch.new)
        assertTrue(changes.filterIsInstance<PlanChanges.Swap>().any { it.old == "Tricep Kickback" && it.new == "Overhead Dumbbell Triceps Extension" })
        // No lat pulldown without cables: a pull-up instead.
        assertFalse(names.contains("Lat Pulldown"))
        assertTrue(names.contains("Pull-Up"))

        val ai = PlanChanges.fromAi(listOf("ADD | Saturday | Cable Fly | 3 | 10-15 | 9"), plan, emptyMap(), false, noCables)
        assertTrue(ai.changes.isEmpty())
        assertEquals(1, ai.rejected.size)
    }
}
