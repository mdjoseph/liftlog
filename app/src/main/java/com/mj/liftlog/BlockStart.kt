package com.mj.liftlog

import kotlin.math.roundToInt

/**
 * Sets up week 1 of a new training block from recent training. For each lift in the plan it
 * averages the best e1RM of the last few normal sessions, eases off for time away and for signs
 * of fatigue, and turns that into a starting weight for week 1's easier effort, mid-range reps.
 * The coach uses it for each lift's first session of the block, then takes over as usual.
 */
object BlockStart {
    private const val DAY_MS = 86_400_000L

    data class LiftInput(
        val exerciseId: Long,
        val name: String,
        val kind: Kind,
        /** The plan's own target (before any block adjustment). */
        val target: Target,
        /** Recent normal (non-deload) sessions, newest first. */
        val sessions: List<LastTime>,
        /** When the lift was last done at all, deloads included: a deload isn't time off. */
        val lastDoneMs: Long? = null,
    )

    /** [e1rm] is the working estimate in [unit] (already eased off); null when there's no history. */
    data class Lift(
        val exerciseId: Long,
        val name: String,
        val kind: Kind,
        val e1rm: Double?,
        val bodyweight: Boolean,
        val why: String,
        val preview: Suggestion,
    )

    data class Result(val daysOff: Long?, val summary: String, val lifts: List<Lift>)

    /** How much strength to assume after [days] away from a lift: small for a week or two, more after a month. */
    fun layoff(days: Long): Double = when {
        days <= 10 -> 1.0
        days <= 21 -> 0.95
        days <= 42 -> 0.90
        days <= 84 -> 0.85
        else -> 0.80
    }

    fun analyze(
        lifts: List<LiftInput>,
        lastWorkoutMs: Long?,
        now: Long,
        week1: Block.Week,
        unit: String,
        useRir: Boolean,
    ): Result {
        fun eff(rpe: Double) = if (useRir) "${Calc.fmt(10 - rpe)} RIR" else "@${Calc.fmt(rpe)}"
        val daysOff = lastWorkoutMs?.let { ((now - it) / DAY_MS).coerceAtLeast(0) }
        val out = lifts.map { l ->
            val t1 = Block.adjust(l.target, week1)
            val recent = l.sessions
                .filter { s -> s.sets.any { !it.warmup && it.reps > 0 } }
                .let { all -> all.firstOrNull()?.let { first -> all.filter { first.date - it.date <= 42 * DAY_MS } } ?: all }
                .take(3)
            if (recent.isEmpty()) {
                val why = "No history yet: pick a weight that feels like ${eff(10 - (t1.rir ?: 2.0))} for ${t1.repMin}."
                return@map Lift(l.exerciseId, l.name, l.kind, null, false, why, Suggestion(null, t1.repMin, why))
            }
            val days = ((now - maxOf(l.lastDoneMs ?: 0L, recent.first().date)) / DAY_MS).coerceAtLeast(0)
            val working = recent.map { s -> s.sets.filter { !it.warmup && it.reps > 0 } }
            val bodyweight = working.first().all { it.weight <= 0.0 }
            val parts = mutableListOf<String>()
            val ago = if (days <= 1) "your last session" else "$days days ago"

            // Fatigue: recent sets well past the planned effort, or the lift rated rough.
            val planned = l.target.rir?.let { 10 - it }
            val rpes = working.take(2).flatten().mapNotNull { it.rpe }
            val overshot = planned != null && rpes.isNotEmpty() && rpes.average() >= planned + 1.0
            val rough = recent.first().feel in 1..2
            val tired = overshot || rough
            // Pain still there at the end of the last session: start lighter. Pain that faded: just a reminder.
            val pain = Notes.pain(recent.first().note, recent.first().sets)
            val hurt = pain?.course == Notes.PainCourse.PERSISTED
            val factor = layoff(days) * (if (tired) 0.975 else 1.0) * (if (hurt) 0.95 else 1.0)

            val painNote = pain?.let {
                when (it.course) {
                    Notes.PainCourse.PERSISTED -> " ${it.summary} last time, so 5% lighter."
                    Notes.PainCourse.WARMED_OUT -> " ${it.summary} last time: no cut, just warm up well."
                    Notes.PainCourse.UNCLEAR -> " You noted ${it.summary.replaceFirstChar { c -> c.lowercase() }} last time: go easy if it's still there."
                }
            } ?: ""
            if (bodyweight) {
                val reps = midReps(t1)
                val easier = if (factor < 1.0) " Ease in: stop a rep or two short." else ""
                val why = "Last done $ago.$easier$painNote"
                return@map Lift(l.exerciseId, l.name, l.kind, null, true, why, Suggestion(0.0, reps, why))
            }

            val best = working.map { sets -> sets.maxOf { Calc.e1rm(it, unit) } }
            val avg = best.average()
            val e1 = avg * factor
            parts += "Recent e1RM ${Calc.fmt(avg.roundToInt().toDouble())}" + if (best.size > 1) " (last ${best.size} sessions)" else ""
            parts += if (layoff(days) < 1.0) "last done $ago, so ${pct(layoff(days))} to ease back in" else "last done $ago"
            if (tired) parts += (if (overshot) "recent sets ran past target" else "last session felt ${FEELS[recent.first().feel - 1].lowercase()}") + ", 2.5% lighter"
            val why = parts.joinToString(", ") + "." + painNote
            Lift(l.exerciseId, l.name, l.kind, e1, false, why, prescribe(e1, t1, l.kind, unit, why))
        }

        val summary = when {
            daysOff == null -> "No workouts logged yet, so week 1 starts from scratch."
            daysOff <= 10 -> "Last workout ${daysText(daysOff)}. Week 1 starts from your recent strength at an easier effort, so the weeks after have room to build."
            else -> "Last workout $daysOff days ago, so week 1 starts ${pct(layoff(daysOff))} to ease back in. The coach builds from there."
        }
        return Result(daysOff, summary, out)
    }

    /** Week 1 weight for [target]: mid-range reps at the target effort, from a working e1RM. */
    fun prescribe(e1: Double, target: Target, kind: Kind, unit: String, why: String): Suggestion {
        val reps = midReps(target)
        val toFailure = reps + (target.rir ?: 2.0)
        val raw = if (toFailure <= 1.0) e1 else e1 / (1 + toFailure / 30.0)
        val w = Calc.roundTo(raw, Calc.increment(kind, unit)).coerceAtLeast(0.0)
        return Suggestion(w, reps, why)
    }

    private fun midReps(t: Target) = (t.repMin + t.repMax) / 2

    private fun pct(f: Double) = "about ${((1 - f) * 100).roundToInt()}% lighter"

    private fun daysText(d: Long) = when (d) {
        0L -> "today"
        1L -> "yesterday"
        else -> "$d days ago"
    }
}
