package com.mj.liftlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutLengthTest {
    private val m = 60_000L
    @Test fun normal() = assertEquals("1h 14m", Fmt.workoutLength(0, 74 * m, 70 * m))
    @Test fun leftOpenOvernightCountsToTheLastSet() = assertEquals("52m", Fmt.workoutLength(0, 37 * 60 * m, 52 * m))
    @Test fun setsLoggedTheNextDayCountFirstToLast() =
        assertEquals("14m", Fmt.workoutLength(0, 38 * 60 * m, 37 * 60 * m, 37 * 60 * m - 14 * m))
    @Test fun leftOpenWithNoSets() = assertNull(Fmt.workoutLength(0, 37 * 60 * m, null))
}
