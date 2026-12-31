package com.mj.liftlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WarmupTest {
    private val lbPlates = listOf(45.0, 35.0, 25.0, 10.0, 5.0, 2.5)
    private fun w(work: Double?, reps: Int, kind: Kind = Kind.BARBELL, name: String = "Squat", extra: Boolean = false, unit: String = "lb") =
        Calc.warmups(work, reps, kind, unit, if (unit == "kg") 20.0 else 45.0, if (unit == "kg") listOf(25.0, 20.0, 10.0) else lbPlates, name, extra)
            .map { "${Calc.fmt(it.weight)}x${it.reps}" + if (it.sets > 1) "*${it.sets}" else "" }

    @Test fun squatFives() = assertEquals(listOf("45x8", "160x5", "245x3", "305x2", "350x1"), w(405.0, 5))

    @Test fun benchFours() = assertEquals(listOf("45x8", "80x5", "120x3", "150x2", "175x1"), w(200.0, 4))

    @Test fun deadliftStartsAtFloorHeightAndSkipsATinyFirstJump() {
        val d = w(500.0, 3, name = "Deadlift")
        assertEquals("135x5", d.first())
        assertTrue(d.toString(), "200x5" !in d)
        assertEquals(listOf("135x5", "300x3", "375x2", "425x1", "460x1"), d)
        // Romanian deadlifts start from the bar like anything else.
        assertEquals("45x8", w(225.0, 8, name = "Romanian Deadlift").first())
    }

    @Test fun higherRepWorkGetsAShortRamp() = assertEquals(listOf("45x8", "115x5", "160x3"), w(225.0, 8))

    @Test fun lightWorkIsJustTheBar() = assertEquals(listOf("45x8"), w(65.0, 5))

    @Test fun plateMachinesStartEmpty() = assertEquals(listOf("0x10", "90x5", "125x3"), w(180.0, 12, Kind.PLATES_TWO, "Leg Press"))

    @Test fun noRampForUnknownWeightOrSmallDumbbellLifts() {
        assertTrue(w(null, 5).isEmpty())
        assertTrue(w(25.0, 12, Kind.DUMBBELL, "Lateral Raise").isEmpty())
        assertTrue(w(30.0, 12, Kind.DUMBBELL, "Tricep Kickback").isEmpty())
        assertTrue(w(100.0, 10, Kind.MACHINE, "Lat Pulldown").isEmpty())
    }

    @Test fun bigDumbbellLiftsGetTwoSets() {
        assertEquals(listOf("35x8", "55x3"), w(70.0, 10, Kind.DUMBBELL, "Incline Dumbbell Press"))
        assertEquals(listOf("40x8", "60x3"), w(80.0, 10, Kind.DUMBBELL, "Dumbbell RDL"))
        // Light dumbbells: just the one light set.
        assertEquals(listOf("15x8"), w(25.0, 10, Kind.DUMBBELL, "Dumbbell Row"))
    }

    @Test fun painThatFadedDoublesTheFirstLightSet() = assertEquals("45x8*2", w(405.0, 5, extra = true).first())

    @Test fun kilos() = assertEquals(listOf("20x8", "75x5", "110x3", "140x2", "160x1"), w(185.0, 5, unit = "kg"))
}
