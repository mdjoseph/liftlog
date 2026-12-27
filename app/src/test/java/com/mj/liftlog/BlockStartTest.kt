package com.mj.liftlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockStartTest {
    private val day = 86_400_000L
    private val now = 1_000 * day
    private var id = 0L
    private fun set(w: Double, reps: Int, rpe: Double?) = LiftSet(++id, 1, w, "lb", reps, rpe, false, 0)
    private fun session(daysAgo: Long, vararg sets: LiftSet, feel: Int = 0) = LastTime(now - daysAgo * day, feel, "", sets.toList())

    private val squat = Target(3, 3, 5, 2.0, 180) // @8
    private val week1 = Block.week(1, 5) // one RIR easier: @7

    private fun run(vararg s: LastTime, lastDone: Long? = null, target: Target = squat, kind: Kind = Kind.BARBELL) =
        BlockStart.analyze(
            listOf(BlockStart.LiftInput(1, "Squat", kind, target, s.toList(), lastDone)),
            s.firstOrNull()?.date, now, week1, "lb", useRir = false,
        )

    @Test fun recentTrainingStartsAtFullStrengthAndEasierEffort() {
        // 405×5 @8 → e1RM 499.5; week 1 is 4 reps @7 → 499.5 / (1 + 7/30) = 405.
        val r = run(session(3, set(405.0, 5, 8.0)))
        val l = r.lifts.single()
        assertEquals(499.5, l.e1rm!!, 0.01)
        assertEquals(405.0, l.preview.weight!!, 0.0)
        assertEquals(4, l.preview.reps)
        assertTrue(r.summary, r.summary.startsWith("Last workout 3 days ago"))
    }

    @Test fun timeOffEasesIn() {
        val r = run(session(30, set(405.0, 5, 8.0)))
        val l = r.lifts.single()
        assertEquals(499.5 * 0.9, l.e1rm!!, 0.01)
        assertTrue(l.why, l.why.contains("30 days ago, so about 10% lighter"))
        assertTrue(r.summary, r.summary.contains("30 days ago"))
    }

    @Test fun deloadIsNotTimeOff() {
        // Last normal session 12 days ago, but the deload was 4 days ago.
        val l = run(session(12, set(405.0, 5, 8.0)), lastDone = now - 4 * day).lifts.single()
        assertEquals(499.5, l.e1rm!!, 0.01)
    }

    @Test fun averagesRecentSessions() {
        val l = run(session(3, set(405.0, 5, 8.0)), session(10, set(385.0, 5, 8.0))).lifts.single()
        val expected = (Calc.e1rm(405.0, 5, 8.0) + Calc.e1rm(385.0, 5, 8.0)) / 2
        assertEquals(expected, l.e1rm!!, 0.01)
        assertTrue(l.why, l.why.contains("last 2 sessions"))
    }

    @Test fun fatigueTakesOffABit() {
        val l = run(session(3, set(405.0, 5, 9.5))).lifts.single()
        assertEquals(Calc.e1rm(405.0, 5, 9.5) * 0.975, l.e1rm!!, 0.01)
        assertTrue(l.why, l.why.contains("ran past target"))
        val rough = run(session(3, set(405.0, 5, 8.0), feel = 2)).lifts.single()
        assertTrue(rough.why, rough.why.contains("felt rough"))
    }

    @Test fun noHistory() {
        val r = run()
        assertNull(r.lifts.single().e1rm)
        assertNull(r.lifts.single().preview.weight)
        assertTrue(r.summary.startsWith("No workouts"))
    }

    @Test fun bodyweightUsesMidRangeReps() {
        val l = run(session(2, set(0.0, 10, 8.0)), target = Target(3, 8, 12, 1.0, 90), kind = Kind.BODYWEIGHT).lifts.single()
        assertTrue(l.bodyweight)
        assertEquals(10, l.preview.reps)
    }
}
