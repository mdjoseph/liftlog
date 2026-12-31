package com.mj.liftlog

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

val FEELS = listOf("Awful", "Rough", "OK", "Good", "Great")

/** What to do next on an exercise. weight is null when there's no history to go on. */
data class Suggestion(val weight: Double?, val reps: Int, val why: String)

data class PlateResult(val perSide: List<Double>, val leftover: Double)
data class TrendPoint(val date: Long, val e1rm: Double)
data class RepMax(val reps: Int, val weight: Double, val date: Long)
data class PrEvent(val date: Long, val set: LiftSet, val kind: String)
data class PrInfo(val e1rmIds: Set<Long>, val repIds: Set<Long>, val events: List<PrEvent>)
data class Stats(
    val bestE1rm: Double,
    val bestE1rmDate: Long,
    val trend: List<TrendPoint>,
    val repMaxes: List<RepMax>,
    val prs: PrInfo,
)

object Calc {
    private const val LB_PER_KG = 2.2046226218

    fun convert(weight: Double, from: String, to: String): Double = when {
        from == to -> weight
        from == "kg" -> weight * LB_PER_KG
        else -> weight / LB_PER_KG
    }

    /**
     * Estimated 1RM. Uses Epley, counting reps in reserve when an RPE is given:
     * 3 reps at RPE 8 is treated as 5 reps to failure.
     */
    fun e1rm(weight: Double, reps: Int, rpe: Double?): Double {
        if (reps <= 0) return 0.0
        val toFailure = reps + (rpe?.let { (10.0 - it).coerceAtLeast(0.0) } ?: 0.0)
        return if (toFailure <= 1.0) weight else weight * (1 + toFailure / 30.0)
    }

    fun e1rm(s: LiftSet, unit: String) = e1rm(convert(s.weight, s.unit, unit), s.reps, s.rpe)

    fun fmt(d: Double): String {
        val r = (d * 100).roundToLong() / 100.0
        return if (r % 1.0 == 0.0) r.toLong().toString()
        else r.toString().trimEnd('0').trimEnd('.')
    }

    /** "4×45 + 10" style summary of the plates on one side. */
    fun plateText(perSide: List<Double>): String =
        perSide.groupingBy { it }.eachCount().entries
            .joinToString(" + ") { (p, n) -> if (n > 1) "$n×${fmt(p)}" else fmt(p) }

    fun roundTo(v: Double, step: Double) = if (step <= 0) v else (v / step).roundToLong() * step

    /** Smallest sensible jump for this kind of loading. */
    fun increment(kind: Kind, unit: String): Double {
        val kg = unit == "kg"
        return when (kind) {
            Kind.BARBELL, Kind.BODYWEIGHT, Kind.PLATES_TWO -> if (kg) 2.5 else 5.0
            Kind.PLATES_ONE -> if (kg) 1.25 else 2.5
            Kind.DUMBBELL -> if (kg) 2.0 else 5.0
            Kind.MACHINE -> if (kg) 5.0 else 10.0
        }
    }

    /**
     * The coach: double progression with an effort check. Work up through the rep range at the
     * target RIR; once every planned set reaches the top of the range without going past the
     * target effort, add the smallest jump and start again at the bottom of the range.
     */
    fun suggest(t: Target, last: LastTime?, kind: Kind, unit: String, deload: Boolean = false): Suggestion {
        val work = last?.sets?.filter { !it.warmup && it.reps > 0 }.orEmpty()
        val range = if (t.repMin == t.repMax) "${t.repMin}" else "${t.repMin}–${t.repMax}"
        if (deload) {
            val top = work.maxOfOrNull { convert(it.weight, it.unit, unit) } ?: 0.0
            val setsText = if (t.sets == 1) "1 easy set" else "${t.sets} easy sets"
            if (top <= 0) {
                return Suggestion(if (kind == Kind.BODYWEIGHT && work.isNotEmpty()) 0.0 else null, t.repMin,
                    "Deload week: $setsText of ${t.repMin}. Leave plenty in the tank.")
            }
            val w = roundTo(top * Block.DELOAD_LOAD, increment(kind, unit))
            return Suggestion(
                w, t.repMin,
                "Deload week: about 90% of your last working weight, $setsText of ${t.repMin}. " +
                    "The point is to recover, so stop well short of failure.",
            )
        }
        if (work.isEmpty()) {
            return if (kind == Kind.BODYWEIGHT) {
                Suggestion(null, t.repMin, "First time: aim for $range reps per set.")
            } else {
                val reach = t.repMax + (t.rir ?: 0.0).toInt()
                Suggestion(null, t.repMin, "First time: pick a weight you could lift about $reach times, then do $range.")
            }
        }
        val inc = increment(kind, unit)
        // Judge by the sets done inside the rep range: heavy singles or back-offs don't count.
        val inRange = work.filter { it.reps >= t.repMin }
        if (inRange.isEmpty()) {
            val best = work.maxOf { e1rm(it, unit) }
            if (best <= 0) return Suggestion(0.0, t.repMin, "Aim for $range reps per set.")
            val reps = t.repMin + (t.rir ?: 0.0)
            val est = roundTo(if (reps <= 1) best else best / (1 + reps / 30.0), inc)
            return Suggestion(
                est, t.repMin,
                "Last time's sets were under ${t.repMin} reps. About ${fmt(est)} gets ${t.repMin} reps${effortClause(t)} from your e1RM of ${fmt(roundTo(best, 1.0))}.",
            )
        }
        val top = inRange.maxOf { convert(it.weight, it.unit, unit) }
        val topSets = inRange.filter { kotlin.math.abs(convert(it.weight, it.unit, unit) - top) < 0.01 }
        val minReps = topSets.minOf { it.reps }
        val targetRpe = t.rir?.let { 10 - it }
        val easyEnough = targetRpe == null || topSets.all { it.rpe == null || it.rpe <= targetRpe + 1e-6 }
        val wayTooHard = targetRpe != null && topSets.any { it.rpe != null && it.rpe >= targetRpe + 1.5 }
        val hitTop = topSets.size >= t.sets && topSets.sortedByDescending { it.reps }.take(t.sets).all { it.reps >= t.repMax }
        val weightText = if (top > 0) fmt(top) else "BW"
        return when {
            hitTop && easyEnough && kind == Kind.BODYWEIGHT && top == 0.0 -> Suggestion(
                0.0, t.repMax,
                "You hit ${t.sets}×${t.repMax} last time. Add a little weight or slow the reps down to keep it in range.",
            )
            hitTop && easyEnough -> Suggestion(
                top + inc, t.repMin,
                "You hit ${t.sets}×${t.repMax} at $weightText last time${effortClause(t)}. Add ${fmt(inc)} $unit.",
            )
            minReps < t.repMin && wayTooHard && top > inc -> Suggestion(
                top - inc, t.repMin,
                "Last time ran well past the target effort and fell short of ${t.repMin} reps. Drop ${fmt(inc)} $unit and own the range.",
            )
            wayTooHard -> Suggestion(
                top, minReps.coerceIn(t.repMin, t.repMax),
                "Last time ran harder than planned. Same weight, same reps, closer to the target effort.",
            )
            else -> {
                val goal = (minReps + 1).coerceIn(t.repMin, t.repMax)
                Suggestion(
                    top, goal,
                    "Stay at $weightText and aim for $goal reps on all ${t.sets} sets. " +
                        "Once every set hits ${t.repMax}${effortClause(t)}, the weight goes up.",
                )
            }
        }
    }

    /**
     * The next set, judged from the last working set logged in this session. Keeps the reps
     * (pulled into the plan's range) and moves the weight so the next set lands on the target
     * effort, using the same e1RM maths as the PR tracker: a heavy single turns into a back-off
     * weight, a set that ran easy gets a bump, one that ran hard gets a drop. Within half an RPE
     * of target, it's the same again. Null when there's no working set yet.
     */
    fun nextSet(t: Target?, done: List<LiftSet>, kind: Kind, unit: String, useRir: Boolean, deload: Boolean = false): Suggestion? {
        val work = done.filter { !it.warmup && it.reps > 0 }
        val s = work.lastOrNull() ?: return null
        val n = work.size
        val w = convert(s.weight, s.unit, unit)
        fun eff(rpe: Double) = if (useRir) "${fmt(10 - rpe)} RIR" else "@${fmt(rpe)}"
        fun load(v: Double) = if (v == 0.0) "BW" else fmt(v)
        val did = "Set $n: ${load(w)}×${s.reps}" + (s.rpe?.let { " ${eff(it)}" } ?: "")
        val goalReps = t?.let { s.reps.coerceIn(it.repMin, it.repMax) } ?: s.reps
        if (t != null && n >= t.sets) {
            return Suggestion(w, goalReps, "All ${t.sets} sets done. Repeat this if you want an extra set.")
        }
        // Pain in the set notes: one set may just need warming up; two in a row is a reason to back off.
        val painRun = work.reversed().takeWhile { set -> Notes.parse(set.note).any { it.tag == Notes.Tag.PAIN } }.size
        if (painRun >= 2) {
            if (w <= 0) return Suggestion(0.0, (s.reps - 2).coerceAtLeast(1), "Pain on your last $painRun sets. Cut the reps or stop this lift for today.")
            val drop = roundTo(w * 0.9, increment(kind, unit)).coerceAtMost(w - increment(kind, unit)).coerceAtLeast(0.0)
            return Suggestion(drop, goalReps, "Pain on your last $painRun sets. Drop to ${fmt(drop)} or stop this lift for today.")
        }
        if (painRun == 1) {
            return Suggestion(w, goalReps, "Pain noted on set $n. Same weight to see if it warms out; drop it or stop if it's still there.")
        }
        val rpe = s.rpe
        if (rpe == null) return Suggestion(w, goalReps, "$did. Log the effort and the next set adjusts to it.")
        if (t?.rir == null) return Suggestion(w, s.reps, "$did. Same again.")
        val targetRpe = 10 - t.rir
        val diff = rpe - targetRpe
        val onTarget = kotlin.math.abs(diff) <= 0.5
        val inRange = s.reps in t.repMin..t.repMax
        if (onTarget && inRange) return Suggestion(w, s.reps, "$did, right on your ${eff(targetRpe)} target. Same again.")
        if (deload && diff < 0 && inRange) return Suggestion(w, s.reps, "$did. Deload week: stay here even if it moves fast.")
        val easier = if (diff < 0) "easier than" else "harder than"
        val vsTarget = if (onTarget) "on target" else "$easier your ${eff(targetRpe)} target"

        // Bodyweight with nothing added: move the reps, not the load.
        if (w <= 0.0) {
            val reps = (s.reps - kotlin.math.round(diff).toInt()).coerceIn(1, maxOf(t.repMax, 1))
            val more = if (diff < 0 && s.reps >= t.repMax) " Add a little weight to keep it in range." else ""
            return Suggestion(0.0, reps, "$did, $vsTarget. Aim for $reps.$more")
        }

        val inc = increment(kind, unit)
        val e1 = e1rm(w, s.reps, rpe)
        val toFailure = goalReps + (10 - targetRpe)
        val exact = if (toFailure <= 1.0) e1 else e1 / (1 + toFailure / 30.0)
        var next = roundTo(exact.coerceIn(w * 0.85, w * 1.10), inc)
        if (deload) next = minOf(next, w)
        when {
            next > w && diff > 0 -> next = w // never add weight after a set that ran hard
            next < w && diff < 0 && goalReps <= s.reps -> next = w
            next == w && !onTarget && diff < 0 && goalReps == s.reps && !deload -> next = w + inc
            next == w && !onTarget && diff > 0 && goalReps == s.reps -> next = if (w - inc > 0) w - inc else w
        }
        val reps = if (next == w && !onTarget && diff > 0 && w - inc <= 0) (s.reps - 1).coerceAtLeast(1) else goalReps
        val change = when {
            next > w -> "Add ${fmt(next - w)} $unit"
            next < w -> "Drop to ${fmt(next)}"
            else -> "Same weight"
        }
        val repsText = if (reps != s.reps) " for $reps reps" else ""
        return Suggestion(next, reps, "$did, $vsTarget. $change$repsText.")
    }

    /**
     * Pain that was still there at the end of last session: don't add weight on top of it.
     * Pain that faded after the first sets (or none) leaves the suggestion alone.
     */
    fun holdForPain(s: Suggestion, pain: Notes.Pain?, last: LastTime?, unit: String): Suggestion {
        if (pain?.course != Notes.PainCourse.PERSISTED || s.weight == null || last == null) return s
        val top = last.sets.filter { !it.warmup }.ifEmpty { last.sets }.maxOfOrNull { convert(it.weight, it.unit, unit) } ?: return s
        if (s.weight <= top) return s
        val where = pain.bodyPart?.let { "the $it" } ?: "the pain"
        return s.copy(weight = top, why = "Held at last time's ${fmt(top)} because $where still hurt at the end of that session. " + s.why)
    }

    data class WarmSet(val weight: Double, val reps: Int, val sets: Int = 1)

    /**
     * A lean warm-up ramp to [work] × [workReps]: few sets, reps dropping as the weight climbs, so
     * the work sets get the energy. Barbell lifts start from the empty bar (deadlifts from the
     * bar with the biggest plates, at floor height); plate-loaded machines from the empty machine.
     * Heavier work sets (5 reps or fewer) end with a single around 85–90%. [extraEasy] doubles the
     * first light set, for a joint that hurt early last time. Empty for other kinds of loading.
     */
    /** Lifts that get a suggested warm-up: barbell and plate-machine lifts, and the big dumbbell lifts. */
    fun getsWarmup(kind: Kind, name: String): Boolean =
        kind == Kind.BARBELL || kind.plateLoaded || (kind == Kind.DUMBBELL && DB_COMPOUND.containsMatchIn(name))

    private val DB_COMPOUND = Regex(
        "press|row|rdl|romanian|deadlift|squat|lunge|split|step.?up|thruster|clean|snatch|swing",
        RegexOption.IGNORE_CASE,
    )

    fun warmups(work: Double?, workReps: Int, kind: Kind, unit: String, bar: Double, plates: List<Double>, name: String, extraEasy: Boolean = false): List<WarmSet> {
        if (work == null || work <= 0 || !getsWarmup(kind, name)) return emptyList()
        val inc = if (unit == "kg") 2.5 else 5.0
        if (kind == Kind.DUMBBELL) {
            // Dumbbells: a light set to groove it, then one closer to the work weight if there's room.
            val out = mutableListOf<WarmSet>()
            var prev = 0.0
            for ((pct, reps) in listOf(0.5 to 8, 0.75 to 3)) {
                val w = roundTo(work * pct, inc)
                if (w < prev + 2 * inc || w > work - 2 * inc) continue
                out += WarmSet(w, reps, if (extraEasy && out.isEmpty()) 2 else 1)
                prev = w
            }
            return out
        }
        val pulled = Regex("\\bdeadlift", RegexOption.IGNORE_CASE).containsMatchIn(name) &&
            !Regex("romanian|rdl|stiff", RegexOption.IGNORE_CASE).containsMatchIn(name)
        val start = when {
            kind == Kind.BARBELL && pulled -> bar + 2 * (plates.maxOrNull() ?: if (unit == "kg") 20.0 else 45.0)
            kind == Kind.BARBELL -> bar
            else -> 0.0
        }
        val steps = when {
            workReps <= 3 -> listOf(0.4 to 5, 0.6 to 3, 0.75 to 2, 0.85 to 1, 0.92 to 1)
            workReps <= 5 -> listOf(0.4 to 5, 0.6 to 3, 0.75 to 2, 0.87 to 1)
            else -> listOf(0.5 to 5, 0.7 to 3)
        }
        val out = mutableListOf<WarmSet>()
        if (start < work - inc) out += WarmSet(start, if (pulled) 5 else if (start == 0.0) 10 else 8, if (extraEasy) 2 else 1)
        // Too light for a ramp: the bar (or machine) is the warm-up.
        if (work - start < 2 * inc * 3 && start > 0) return out
        var prev = start
        for ((pct, reps) in steps) {
            val w = roundTo(work * pct, inc)
            // Each step clearly heavier than the last, and clearly lighter than the work sets.
            if (w < prev + 2 * inc || w > work - 2 * inc || w > work * 0.93) continue
            // Deadlifts already start at 135: skip a first step that's barely heavier.
            if (pulled && prev == start && w < start * 1.5) continue
            out += WarmSet(w, reps)
            prev = w
        }
        return out
    }

    private fun effortClause(t: Target) = t.rir?.let { " at or under ${effortLabel(10 - it)}" } ?: ""

    /** "3 × 3–5 · @8 · rest 3:00" */
    fun targetText(t: Target): String = buildString {
        append("${t.sets} × ")
        append(if (t.repMin == t.repMax) "${t.repMin}" else "${t.repMin}–${t.repMax}")
        t.rir?.let { append(" · ").append(effortLabel(10 - it)) }
        t.rest?.let { append(" · rest ").append(Fmt.clock(it.toLong())) }
    }

    /** Plates for one side (or the only peg, with sides = 1), heaviest first. */
    fun plates(target: Double, bar: Double, available: List<Double>, sides: Int = 2): PlateResult {
        var side = (target - bar) / sides
        if (side <= 0) return PlateResult(emptyList(), 0.0)
        val out = mutableListOf<Double>()
        for (p in available.filter { it > 0 }.sortedDescending()) {
            while (side >= p - 1e-9) {
                out += p
                side -= p
            }
        }
        return PlateResult(out, if (side < 1e-6) 0.0 else side * sides)
    }

    /**
     * Walks an exercise's history in order and marks PR sets. A set is an e1RM PR when it beats
     * every earlier estimate, and a rep PR when it is heavier than anything done for at least
     * as many reps. Warm-ups never count, and the very first session sets no PRs.
     */
    fun prs(history: List<DatedSet>, unit: String): PrInfo {
        var best = 0.0
        val heaviestForReps = HashMap<Int, Double>()
        val e1 = HashSet<Long>()
        val rep = HashSet<Long>()
        val events = ArrayList<PrEvent>()
        val firstWorkout = history.firstOrNull { !it.set.warmup }?.workoutId
        for (d in history) {
            val s = d.set
            if (s.warmup || s.reps <= 0) continue
            val w = convert(s.weight, s.unit, unit)
            val e = e1rm(w, s.reps, s.rpe)
            val prevAtLeast = heaviestForReps.filterKeys { it >= s.reps }.values.maxOrNull()
            val counts = d.workoutId != firstWorkout
            if (counts && e > best + 1e-6) {
                e1 += s.id
                events += PrEvent(d.date, s, "e1RM")
            } else if (counts && prevAtLeast != null && w > prevAtLeast + 1e-6) {
                rep += s.id
                events += PrEvent(d.date, s, "${s.reps}RM")
            }
            if (e > best) best = e
            if (w > (heaviestForReps[s.reps] ?: 0.0)) heaviestForReps[s.reps] = w
        }
        return PrInfo(e1, rep, events)
    }

    fun stats(history: List<DatedSet>, unit: String): Stats {
        val working = history.filter { !it.set.warmup && it.set.reps > 0 }
        var best = 0.0
        var bestDate = 0L
        val trend = working.groupBy { it.workoutId }.values.map { sets ->
            val top = sets.maxOf { e1rm(it.set, unit) }
            TrendPoint(sets.first().date, top)
        }
        working.forEach {
            val e = e1rm(it.set, unit)
            if (e > best) { best = e; bestDate = it.date }
        }
        val repMaxes = listOf(1, 2, 3, 4, 5, 6, 8, 10).mapNotNull { r ->
            working.filter { it.set.reps >= r }
                .maxByOrNull { convert(it.set.weight, it.set.unit, unit) }
                ?.let { RepMax(r, convert(it.set.weight, it.set.unit, unit), it.date) }
        }
        return Stats(best, bestDate, trend, repMaxes, prs(history, unit))
    }
}

/** RPE 8 shows as "@8", or as "2 RIR" when the effort scale is set to RIR. */
fun effortLabel(rpe: Double?): String? =
    rpe?.let { if (Prefs.useRir) "${Calc.fmt(10 - it)} RIR" else "@${Calc.fmt(it)}" }

object Fmt {
    private fun f(pattern: String, ms: Long): String =
        DateTimeFormatter.ofPattern(pattern).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

    fun date(ms: Long) = f("EEE, MMM d, yyyy", ms)
    fun shortDate(ms: Long) = f("MMM d", ms)
    fun dateTime(ms: Long) = f("EEE, MMM d · h:mm a", ms)

    /**
     * A workout's length. If it spans more than 4 hours (started early, or Finish tapped the next
     * day), count from the first set to the last instead; with no sets there's nothing to show.
     */
    fun workoutLength(start: Long, finish: Long, lastSet: Long?, firstSet: Long? = null): String? {
        val span = finish - start
        if (span <= 4 * 3_600_000L) return duration(span)
        if (lastSet == null || lastSet <= start) return null
        val from = if (firstSet != null && lastSet - start > 4 * 3_600_000L) firstSet else start
        return duration(lastSet - from)
    }

    fun duration(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    fun clock(seconds: Long) = "%d:%02d".format(seconds / 60, seconds % 60)

    /** "315" or "BW" for an unloaded bodyweight set. */
    fun weight(s: LiftSet, unit: String): String =
        if (s.weight == 0.0) "BW" else Calc.fmt(Calc.convert(s.weight, s.unit, unit))

    fun set(s: LiftSet, unit: String): String =
        "${weight(s, unit)}×${s.reps}" + (effortLabel(s.rpe)?.let { " $it" } ?: "")
}
