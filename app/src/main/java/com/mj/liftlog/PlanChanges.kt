package com.mj.liftlog

import com.mj.liftlog.PlanReview.DAY_NAMES
import com.mj.liftlog.PlanReview.Muscle

/**
 * Concrete, applicable plan changes: from the rules (exact) and from the AI (parsed from a strict
 * line format and checked against the real plan; anything that doesn't fit is dropped).
 * Plain Kotlin, unit-tested. Applying them is Db.applyPlanChanges.
 */
object PlanChanges {
    enum class Source { RULES, AI }

    sealed interface Change {
        val source: Source
        /** What the checklist shows. */
        val label: String
        /** Same key = same change, so the AI can't duplicate a rule suggestion. */
        val key: String
    }

    /** Adds an exercise to the end of a training day. */
    data class Add(
        val weekday: Int, val exercise: String, val kind: Kind, val target: Target,
        override val label: String, override val source: Source,
    ) : Change {
        override val key get() = "add:$weekday:${exercise.lowercase()}"
    }

    /** Replaces an exercise on the given days, keeping its sets, reps and position. */
    data class Swap(
        val weekdays: List<Int>, val old: String, val new: String, val kind: Kind,
        override val label: String, override val source: Source,
    ) : Change {
        override val key get() = "swap:${old.lowercase()}"
    }

    /** Changes some of one exercise's targets on one day; null fields stay as they are. */
    data class Edit(
        val weekday: Int, val exercise: String,
        val sets: Int? = null, val repMin: Int? = null, val repMax: Int? = null, val rir: Double? = null, val rest: Int? = null,
        override val label: String, override val source: Source,
    ) : Change {
        override val key get() = "edit:$weekday:${exercise.lowercase()}:" +
            listOfNotNull(sets?.let { "sets" }, repMin?.let { "reps" }, rir?.let { "rir" }, rest?.let { "rest" }).joinToString(",")

        fun applyTo(t: Target) = Target(sets ?: t.sets, repMin ?: t.repMin, repMax ?: t.repMax, rir ?: t.rir, rest ?: t.rest)
    }

    // ---- from the rules ----

    /** Default exercise to add for a muscle that has no direct work. */
    private val DEFAULT_FOR = mapOf(
        Muscle.BICEPS to Triple("Dumbbell Curl", Kind.DUMBBELL, Target(3, 10, 15, 1.0, 60)),
        Muscle.CHEST to Triple("Cable Fly", Kind.MACHINE, Target(3, 10, 15, 1.0, 60)),
        Muscle.BACK to Triple("Lat Pulldown", Kind.MACHINE, Target(3, 8, 12, 2.0, 120)),
        Muscle.SIDE_DELTS to Triple("Lateral Raise", Kind.DUMBBELL, Target(3, 12, 20, 1.0, 60)),
        Muscle.REAR_DELTS to Triple("Rear Delt Fly", Kind.DUMBBELL, Target(3, 12, 20, 1.0, 60)),
        Muscle.QUADS to Triple("Leg Extension", Kind.MACHINE, Target(3, 10, 15, 1.0, 60)),
        Muscle.HAMSTRINGS to Triple("Seated Leg Curl", Kind.MACHINE, Target(3, 10, 15, 1.0, 60)),
        Muscle.TRICEPS to Triple("Overhead Cable Triceps Extension", Kind.MACHINE, Target(3, 10, 15, 1.0, 60)),
    )

    private val SWAP_TO = listOf(
        listOf("kickback") to ("Overhead Cable Triceps Extension" to Kind.MACHINE),
        listOf("core work") to ("Cable Crunch" to Kind.MACHINE),
        listOf("upright row") to ("Cable Lateral Raise" to Kind.MACHINE),
        listOf("sit-up", "situp", "sit up") to ("Cable Crunch" to Kind.MACHINE),
    )

    /**
     * [have]: the athlete's equipment. A suggestion that needs something missing is replaced by the
     * closest exercise they can do, or dropped if there's none.
     */
    fun fromRules(days: List<PlanDay>, r: PlanReview.Result, useRir: Boolean, have: Set<Alternatives.Gear> = Alternatives.Gear.ALL): List<Change> {
        val training = days.filter { it.items.isNotEmpty() }.sortedBy { it.weekday }
        if (training.isEmpty()) return emptyList()
        val out = mutableListOf<Change>()
        val shortest = training.minBy { PlanReview.minutes(it) }
        val items = training.flatMap { d -> d.items.map { d to it } }
        fun has(day: PlanDay, name: String) = day.items.any { it.exerciseName.equals(name, ignoreCase = true) }
        fun fit(name: String, kind: Kind, exclude: Collection<String> = emptyList()): Pair<String, Kind>? =
            if (Alternatives.missingGear(name, kind, have).isEmpty()) name to kind
            else Alternatives.bestAvailable(name, have, exclude)?.let { it.name to it.kind }
        fun add(day: PlanDay, wanted: String, wantedKind: Kind, t: Target, why: String) {
            val (name, kind) = fit(wanted, wantedKind, day.items.map { it.exerciseName }) ?: return
            if (!has(day, name) && out.none { it is Add && it.weekday == day.weekday && it.exercise.equals(name, true) }) {
                out += Add(day.weekday, name, kind, t, "Add $name on ${dayLabel(day)}: ${targetText(t, useRir)}. $why", Source.RULES)
            }
        }
        fun edit(day: PlanDay, i: PlanItem, sets: Int? = null, repMin: Int? = null, repMax: Int? = null, rir: Double? = null, rest: Int? = null, what: String) {
            val e = Edit(day.weekday, i.exerciseName, sets, repMin, repMax, rir, rest, "${i.exerciseName} on ${dayLabel(day)}: $what", Source.RULES)
            if (out.none { it.key == e.key }) out += e
        }

        // Competition-lift practice.
        for (lift in PlanReview.Lift.entries) {
            val liftDays = training.filter { d -> d.items.any { PlanReview.lift(it.exerciseName) == lift } }
            if (liftDays.isEmpty()) continue
            val sets = liftDays.sumOf { d -> d.items.filter { PlanReview.lift(it.exerciseName) == lift }.sumOf { it.target.sets } }
            if (liftDays.size == 1 && lift != PlanReview.Lift.DEADLIFT) {
                val where = PlanReview.bestExtraDay(training, liftDays.map { it.weekday })
                val name = if (lift == PlanReview.Lift.BENCH) "Paused Bench Press" else "Paused Squat"
                add(where, name, Kind.BARBELL, Target(3, 3, 5, 3.0, 180), "A lighter second ${lift.label.lowercase()} day.")
            } else if (sets < 4) {
                val (d, i) = items.first { PlanReview.lift(it.second.exerciseName) == lift }
                edit(d, i, sets = i.target.sets + (4 - sets), what = "${i.target.sets} → ${i.target.sets + 4 - sets} sets.")
            }
        }

        // Pulling.
        val pattern = { i: PlanItem -> PlanReview.profile(i.exerciseName)?.pattern }
        if (items.none { pattern(it.second) == PlanReview.Pattern.V_PULL }) {
            val (n, k, t) = DEFAULT_FOR.getValue(Muscle.BACK)
            add(shortest, n, k, t, "Adds the missing vertical pull.")
        } else {
            val push = items.filter { pattern(it.second) in listOf(PlanReview.Pattern.H_PUSH, PlanReview.Pattern.V_PUSH) }.sumOf { it.second.target.sets }
            val pull = items.filter { pattern(it.second) in listOf(PlanReview.Pattern.H_PULL, PlanReview.Pattern.V_PULL) }.sumOf { it.second.target.sets }
            items.firstOrNull { pattern(it.second) == PlanReview.Pattern.H_PULL }?.takeIf { push > 0 && pull * 1.5 < push }?.let { (d, i) ->
                edit(d, i, sets = minOf(i.target.sets + 1, 6), what = "${i.target.sets} → ${minOf(i.target.sets + 1, 6)} sets, to balance pressing.")
            }
        }

        // Weekly volume: low → +1 set on the main direct exercise, or add one; high → −1 set.
        val added = out.filterIsInstance<Add>().flatMap { a -> PlanReview.profile(a.exercise)?.muscles?.filterValues { it >= 1.0 }?.keys.orEmpty() }.toSet()
        for (row in r.muscles) {
            val direct = items.filter { (_, i) -> (PlanReview.profile(i.exerciseName)?.muscles?.get(row.muscle) ?: 0.0) >= 1.0 }
                .sortedWith(compareBy({ PlanReview.lift(it.second.exerciseName) != null }, { PlanReview.profile(it.second.exerciseName)?.compound == true }))
            when (row.status) {
                PlanReview.Status.LOW -> {
                    if (row.muscle in added) continue
                    val pick = direct.firstOrNull { it.second.target.sets < 5 }
                    if (pick != null) {
                        val (d, i) = pick
                        // Jump straight to what closes the gap (capped at 5 sets), not one set per review.
                        val need = kotlin.math.ceil(row.muscle.mev - row.sets).toInt().coerceAtLeast(1)
                        val to = minOf(5, i.target.sets + need)
                        edit(d, i, sets = to, what = "${i.target.sets} → $to sets, for more ${row.muscle.label.substringBefore(" (").lowercase()} volume.")
                    } else if (direct.isEmpty()) {
                        DEFAULT_FOR[row.muscle]?.let { (n, k, t) -> add(shortest, n, k, t, "Direct ${row.muscle.label.substringBefore(" (").lowercase()} work.") }
                    }
                }
                PlanReview.Status.HIGH -> direct.maxByOrNull { it.second.target.sets }?.takeIf { it.second.target.sets > 2 }?.let { (d, i) ->
                    edit(d, i, sets = i.target.sets - 1, what = "${i.target.sets} → ${i.target.sets - 1} sets, to cut back on volume.")
                }
                else -> Unit
            }
        }

        // Swaps, across every day the exercise appears. Equipment you don't have comes first.
        fun swap(old: String, to: Pair<String, Kind>, why: String) {
            val dayList = items.filter { it.second.exerciseName.equals(old, true) }.map { it.first }.distinctBy { it.weekday }
            if (dayList.isEmpty() || to.first.equals(old, true) || out.any { it is Swap && it.old.equals(old, true) }) return
            out += Swap(dayList.map { it.weekday }, old, to.first, to.second,
                "Swap $old for ${to.first} (${dayList.joinToString(" and ") { DAY_NAMES[it.weekday - 1] }}). $why", Source.RULES)
        }
        for ((_, i) in items.distinctBy { it.second.exerciseName.lowercase() }) {
            val missing = Alternatives.missingGear(i.exerciseName, i.kind, have)
            if (missing.isEmpty()) continue
            val onDays = items.filter { it.second.exerciseName.equals(i.exerciseName, true) }.flatMap { (d, _) -> d.items.map { it.exerciseName } }
            Alternatives.bestAvailable(i.exerciseName, have, onDays)?.let {
                swap(i.exerciseName, it.name to it.kind, "You don't have ${Alternatives.gearText(missing)}; same sets and reps.")
            }
        }
        for ((keys, to) in SWAP_TO) {
            val hit = items.firstOrNull { (_, i) -> keys.any { it in i.exerciseName.lowercase() } } ?: continue
            val old = hit.second.exerciseName
            val onDays = items.filter { it.second.exerciseName.equals(old, true) }.flatMap { (d, _) -> d.items.map { it.exerciseName } }
            fit(to.first, to.second, onDays)?.let { swap(old, it, "Same sets and reps.") }
        }

        // Per-exercise targets.
        for ((d, i) in items) {
            val t = i.target
            val prof = PlanReview.profile(i.exerciseName)
            val compound = prof?.compound ?: (i.kind == Kind.BARBELL)
            val big = PlanReview.lift(i.exerciseName) != null || (i.kind == Kind.BARBELL && compound)
            if (t.repMin > t.repMax) edit(d, i, repMin = t.repMax, repMax = t.repMin, what = "fix the rep range to ${t.repMax}–${t.repMin}.")
            else if (PlanReview.lift(i.exerciseName) != null && t.repMax > 8) edit(d, i, repMin = 3, repMax = 6, what = "reps ${t.repMin}–${t.repMax} → 3–6.")
            else if (t.repMax - t.repMin > 10) edit(d, i, repMax = t.repMin + 6, what = "reps ${t.repMin}–${t.repMax} → ${t.repMin}–${t.repMin + 6}.")
            if (t.sets >= 7) edit(d, i, sets = 5, what = "${t.sets} → 5 sets.")
            val rest = t.rest
            if (rest != null && big && rest < 120) edit(d, i, rest = 180, what = "rest ${clock(rest)} → 3:00.")
            if (rest != null && compound && !big && rest < 60) edit(d, i, rest = 90, what = "rest ${clock(rest)} → 1:30.")
            if (rest != null && !compound && rest > 180) edit(d, i, rest = 90, what = "rest ${clock(rest)} → 1:30.")
            val rir = t.rir
            if (rir != null && compound && rir < 0.5) edit(d, i, rir = 2.0, what = "effort ${effort(rir, useRir)} → ${effort(2.0, useRir)}.")
            if (rir != null && rir >= 4) edit(d, i, rir = 2.0, what = "effort ${effort(rir, useRir)} → ${effort(2.0, useRir)}.")
        }
        return out
    }

    // ---- from the AI ----

    const val CHANGES_HEADER = "CHANGES:"

    /** The format the model is asked to use; anything else is ignored. */
    val AI_FORMAT = """
        $CHANGES_HEADER the same suggestions as machine-readable lines, one per line, using only these forms:
        ADD | <day> | <exercise name> | <sets> | <min reps>-<max reps> | <RPE>
        SWAP | <day, or ALL> | <exercise exactly as written in the plan> | <new exercise name>
        SETS | <day> | <exercise exactly as written in the plan> | <new number of sets>
        <day> is a weekday that already has training (for example Saturday). Leave out anything that doesn't fit these forms.
    """.trimIndent()

    data class Parsed(val changes: List<Change>, val rejected: List<String>)

    /**
     * Turns the model's lines into changes, checking every one against the plan.
     * [knownKinds]: existing exercises (lowercase name → equipment), so a known exercise keeps its type.
     */
    fun fromAi(
        lines: List<String>, days: List<PlanDay>, knownKinds: Map<String, Kind>, useRir: Boolean,
        have: Set<Alternatives.Gear> = Alternatives.Gear.ALL,
    ): Parsed {
        val training = days.filter { it.items.isNotEmpty() }
        val out = mutableListOf<Change>()
        val rejected = mutableListOf<String>()
        for (raw in lines) {
            val line = raw.trim().removePrefix("-").removePrefix("*").trim()
            if (line.isEmpty()) continue
            val parts = line.split("|").map { it.trim() }
            val change = when (parts.firstOrNull()?.uppercase()) {
                "ADD" -> parseAdd(parts, training, knownKinds, useRir)
                "SWAP" -> parseSwap(parts, training, knownKinds)
                "SETS" -> parseSets(parts, training)
                else -> null
            }
            val needs = when (change) {
                is Add -> Alternatives.missingGear(change.exercise, change.kind, have)
                is Swap -> Alternatives.missingGear(change.new, change.kind, have)
                else -> emptySet()
            }
            if (change == null || needs.isNotEmpty() || out.any { it.key == change.key }) rejected += line else out += change
        }
        return Parsed(out, rejected)
    }

    private fun parseAdd(p: List<String>, days: List<PlanDay>, known: Map<String, Kind>, useRir: Boolean): Change? {
        if (p.size < 5) return null
        val day = findDay(p[1], days) ?: return null
        val name = cleanName(p[2]) ?: return null
        if (day.items.any { it.exerciseName.equals(name, true) }) return null
        val sets = p[3].filter { it.isDigit() }.toIntOrNull()?.takeIf { it in 1..6 } ?: return null
        val reps = Regex("(\\d+)\\s*(?:-|–|to)\\s*(\\d+)").find(p[4])?.destructured
            ?.let { (a, b) -> a.toInt() to b.toInt() }
            ?: p[4].filter { it.isDigit() }.toIntOrNull()?.let { it to it }
            ?: return null
        if (reps.first !in 1..30 || reps.second !in reps.first..30) return null
        val kind = known[name.lowercase()] ?: guessKind(name)
        val compound = PlanReview.profile(name)?.compound ?: (kind == Kind.BARBELL)
        val rpe = p.getOrNull(5)?.let { Regex("\\d+(\\.\\d+)?").find(it)?.value?.toDoubleOrNull() }?.takeIf { it in 5.0..10.0 }
        val rir = rpe?.let { (10 - it).coerceIn(0.0, 4.0) } ?: if (compound) 2.0 else 1.0
        val rest = when { kind == Kind.BARBELL && compound -> 180; compound -> 120; else -> 60 }
        val t = Target(sets, reps.first, reps.second, rir, rest)
        return Add(day.weekday, name, kind, t, "Add $name on ${dayLabel(day)}: ${targetText(t, useRir)}.", Source.AI)
    }

    private fun parseSwap(p: List<String>, days: List<PlanDay>, known: Map<String, Kind>): Change? {
        if (p.size < 4) return null
        val oldName = p[2].trim()
        val new = cleanName(p[3]) ?: return null
        if (new.equals(oldName, true)) return null
        val where = if (p[1].equals("all", true)) {
            days.filter { d -> d.items.any { it.exerciseName.equals(oldName, true) } }
        } else {
            listOfNotNull(findDay(p[1], days)?.takeIf { d -> d.items.any { it.exerciseName.equals(oldName, true) } })
        }
        if (where.isEmpty()) return null
        val old = where.first().items.first { it.exerciseName.equals(oldName, true) }.exerciseName
        val kind = known[new.lowercase()] ?: guessKind(new)
        return Swap(where.map { it.weekday }, old, new, kind,
            "Swap $old for $new (${where.joinToString(" and ") { DAY_NAMES[it.weekday - 1] }}). Same sets and reps.", Source.AI)
    }

    private fun parseSets(p: List<String>, days: List<PlanDay>): Change? {
        if (p.size < 4) return null
        val day = findDay(p[1], days) ?: return null
        val item = day.items.firstOrNull { it.exerciseName.equals(p[2].trim(), true) } ?: return null
        val sets = p[3].filter { it.isDigit() }.toIntOrNull()?.takeIf { it in 1..6 && it != item.target.sets } ?: return null
        return Edit(day.weekday, item.exerciseName, sets = sets,
            label = "${item.exerciseName} on ${dayLabel(day)}: ${item.target.sets} → $sets sets.", source = Source.AI)
    }

    /** Accepts "Saturday", "Sat" or the session name ("Deadlift"); only days that already have training. */
    private fun findDay(s: String, days: List<PlanDay>): PlanDay? {
        val q = s.trim().lowercase()
        if (q.isEmpty()) return null
        return days.firstOrNull { DAY_NAMES[it.weekday - 1].lowercase().let { n -> n == q || (q.length >= 3 && n.startsWith(q)) } }
            ?: days.firstOrNull { it.name.equals(q, true) }
    }

    private fun cleanName(s: String): String? {
        val n = s.replace(Regex("[^A-Za-z0-9 ()'/-]"), "").replace(Regex("\\s+"), " ").trim()
        if (n.length !in 3..40 || n.none { it.isLetter() }) return null
        return n.split(" ").joinToString(" ") { w -> if (w.all { it.isLowerCase() }) w.replaceFirstChar { it.uppercase() } else w }
    }

    fun guessKind(name: String): Kind {
        val n = " ${name.lowercase()} "
        return when {
            listOf("dumbbell", " db ").any { it in n } -> Kind.DUMBBELL
            listOf("cable", "machine", "pulldown", "pull-down", "leg press", "pec deck", "leg extension", "leg curl", "smith", "hack squat").any { it in n } -> Kind.MACHINE
            listOf("pull-up", "pull up", "pullup", "chin", "push-up", "push up", "pushup", "dip", "nordic", "plank", "hanging", "bodyweight").any { it in n } -> Kind.BODYWEIGHT
            listOf("barbell", "bench", "squat", "deadlift", "overhead press", "ohp", "row", "good morning").any { it in n } -> Kind.BARBELL
            else -> Kind.MACHINE
        }
    }

    /** Rule changes first; AI changes that duplicate one are dropped. */
    fun merge(rules: List<Change>, ai: List<Change>): List<Change> = rules + ai.filter { a -> rules.none { it.key == a.key } }

    private fun dayLabel(d: PlanDay) = "${DAY_NAMES[d.weekday - 1]} (${d.name})"

    private fun targetText(t: Target, useRir: Boolean): String {
        val reps = if (t.repMin == t.repMax) "${t.repMin}" else "${t.repMin}–${t.repMax}"
        return "${t.sets} × $reps" + (t.rir?.let { " ${effort(it, useRir)}" } ?: "") + (t.rest?.let { ", rest ${clock(it)}" } ?: "")
    }

    private fun effort(rir: Double, useRir: Boolean) = if (useRir) "${PlanReview.num(rir)} RIR" else "@${PlanReview.num(10 - rir)}"

    private fun clock(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)
}
