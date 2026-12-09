package com.mj.liftlog

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Training blocks: effort builds across the accumulation weeks, then a deload week lets fatigue
 * drop before the next block starts. A lift planned at 2 RIR (@8) in a 5-week block runs
 * @7 → @7.5 → @8.5 → @9, then deloads with half the sets, ~90% load and easy effort.
 */
object Block {
    data class Week(val number: Int, val of: Int, val deload: Boolean, val rirOffset: Double)

    private const val DELOAD_RIR_BUMP = 3.0
    const val DELOAD_LOAD = 0.9

    fun thisMonday(today: LocalDate = LocalDate.now()): LocalDate = today.with(DayOfWeek.MONDAY)

    /** Where today falls in the block, or null when blocks are off. Blocks repeat automatically. */
    fun current(today: LocalDate = LocalDate.now()): Week? {
        if (!Prefs.blockEnabled) return null
        return weekAt(LocalDate.ofEpochDay(Prefs.blockStart), Prefs.blockWeeks, today)
    }

    fun weekAt(start: LocalDate, weeks: Int, today: LocalDate): Week {
        val elapsed = ChronoUnit.WEEKS.between(thisMonday(start), thisMonday(today))
        return week(Math.floorMod(elapsed, weeks.toLong()).toInt() + 1, weeks)
    }

    /** Week [number] of a block [of] weeks long; the last week is the deload. */
    fun week(number: Int, of: Int): Week {
        if (number == of) return Week(number, of, deload = true, rirOffset = DELOAD_RIR_BUMP)
        val accumulation = of - 1
        // Spread from 1 RIR easier than planned to 1 RIR harder, in half-rep steps.
        val offset = if (accumulation <= 1) 0.0 else 1.0 - 2.0 * (number - 1) / (accumulation - 1)
        return Week(number, of, deload = false, rirOffset = (offset * 2).roundToInt() / 2.0)
    }

    /** The plan's prescription adjusted for this week of the block. */
    fun adjust(t: Target, w: Week?): Target = when {
        w == null -> t
        w.deload -> t.copy(sets = max(1, (t.sets + 1) / 2), rir = ((t.rir ?: 2.0) + DELOAD_RIR_BUMP).coerceAtMost(5.0))
        else -> t.copy(rir = t.rir?.let { (it + w.rirOffset).coerceIn(0.0, 5.0) })
    }
}
