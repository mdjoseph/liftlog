package com.mj.liftlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextSetTest {
    private var id = 0L
    private fun set(w: Double, reps: Int, rpe: Double?, warmup: Boolean = false) =
        LiftSet(++id, 1, w, "lb", reps, rpe, warmup, id * 1000)

    private val squat = Target(sets = 3, repMin = 3, repMax = 5, rir = 2.0, rest = 180)
    private fun next(vararg s: LiftSet, t: Target? = squat, kind: Kind = Kind.BARBELL, deload: Boolean = false) =
        Calc.nextSet(t, s.toList(), kind, "lb", useRir = false, deload = deload)

    @Test fun nothingBeforeTheFirstWorkingSet() {
        assertNull(next())
        assertNull(next(set(135.0, 5, null, warmup = true)))
    }

    @Test fun onTargetRepeats() {
        val n = next(set(405.0, 3, 8.0))!!
        assertEquals(405.0, n.weight!!, 0.0)
        assertEquals(3, n.reps)
        assertTrue(n.why, n.why.contains("Same again"))
    }

    @Test fun easySetAddsWeight() {
        val n = next(set(405.0, 3, 7.0))!!
        assertEquals(415.0, n.weight!!, 0.0)
        assertEquals(3, n.reps)
        assertTrue(n.why, n.why.contains("easier than your @8"))
    }

    @Test fun hardSetDropsWeight() {
        val n = next(set(405.0, 5, 9.5))!!
        assertEquals(390.0, n.weight!!, 0.0)
        assertEquals(5, n.reps)
        assertTrue(n.why, n.why.contains("Drop to 390"))
    }

    @Test fun heavySingleBecomesBackOff() {
        val n = next(set(425.0, 1, 8.0))!!
        assertEquals(400.0, n.weight!!, 0.0)
        assertEquals(3, n.reps)
    }

    @Test fun easyButShortOfRangeKeepsWeightAndAddsReps() {
        val t = Target(3, 8, 12, 1.0, 90)
        val n = next(set(100.0, 6, 7.0), t = t, kind = Kind.DUMBBELL)!!
        assertEquals(100.0, n.weight!!, 0.0)
        assertEquals(8, n.reps)
    }

    @Test fun halfAnRpeOffIsStillOnTarget() {
        val n = next(set(405.0, 3, 8.5))!!
        assertEquals(405.0, n.weight!!, 0.0)
    }

    @Test fun neverAddsInADeload() {
        val n = next(set(300.0, 3, 5.0), deload = true)!!
        assertEquals(300.0, n.weight!!, 0.0)
    }

    @Test fun bodyweightMovesReps() {
        val t = Target(3, 8, 12, 1.0, 90)
        val n = next(set(0.0, 10, 7.0), t = t, kind = Kind.BODYWEIGHT)!!
        assertEquals(0.0, n.weight!!, 0.0)
        assertEquals(12, n.reps)
    }

    @Test fun noEffortLoggedRepeats() {
        val n = next(set(405.0, 3, null))!!
        assertEquals(405.0, n.weight!!, 0.0)
        assertTrue(n.why, n.why.contains("Log the effort"))
    }

    @Test fun allSetsDone() {
        val n = next(set(405.0, 3, 8.0), set(405.0, 3, 8.0), set(405.0, 3, 8.5))!!
        assertTrue(n.why, n.why.startsWith("All 3 sets done"))
    }
}
