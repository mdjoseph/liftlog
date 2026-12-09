package com.mj.liftlog

import com.mj.liftlog.Review.Finding
import com.mj.liftlog.Review.Level
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Rule-based review of the weekly plan. Same plan in, same review out.
 *
 * Volume ranges are rough weekly working-set guides in the spirit of Renaissance Periodization's
 * volume landmarks (MEV = least that reliably grows, MRV = most you can recover from). Secondary
 * work counts as half a set (e.g. bench → half a set of triceps).
 */
object PlanReview {
    enum class Muscle(val label: String, val mev: Double, val mrv: Double, val flagLow: Boolean) {
        QUADS("Quads", 8.0, 20.0, true),
        HAMSTRINGS("Hamstrings", 6.0, 20.0, true),
        GLUTES("Glutes", 0.0, 16.0, false),
        CHEST("Chest", 8.0, 22.0, true),
        BACK("Back (lats, upper back)", 10.0, 25.0, true),
        FRONT_DELTS("Front delts", 0.0, 12.0, false),
        SIDE_DELTS("Side delts", 8.0, 26.0, true),
        REAR_DELTS("Rear delts", 6.0, 26.0, true),
        BICEPS("Biceps", 8.0, 26.0, true),
        TRICEPS("Triceps", 6.0, 18.0, true),
        ABS("Abs", 0.0, 25.0, false),
        LOWER_BACK("Lower back", 0.0, Double.MAX_VALUE, false),
        FOREARMS("Forearms", 0.0, 25.0, false),
        CALVES("Calves", 0.0, 20.0, false),
    }

    enum class Pattern { H_PUSH, V_PUSH, H_PULL, V_PULL, SQUAT, HINGE, NONE }

    enum class Lift(val label: String) { SQUAT("Squat"), BENCH("Bench"), DEADLIFT("Deadlift") }

    /** How one exercise is counted. */
    data class Profile(
        val muscles: Map<Muscle, Double>,
        val pattern: Pattern = Pattern.NONE,
        val compound: Boolean = false,
        /** Shown to the user so a wrong guess is visible. */
        val assumption: String? = null,
    )

    enum class Status { LOW, OK, HIGH, INFO_ONLY }

    data class MuscleRow(val muscle: Muscle, val sets: Double, val days: Int, val status: Status)

    data class DayReview(val weekday: Int, val name: String, val summary: String, val findings: List<Finding>)

    data class Result(
        val headline: String,
        val stats: List<Pair<String, String>>,
        val findings: List<Finding>,
        val muscles: List<MuscleRow>,
        val days: List<DayReview>,
        val swaps: List<Finding>,
        val notes: List<String>,
    )

    val DAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    // ---- exercise recognition ----

    private class Rule(val keys: List<String>, val profile: Profile, val exclude: List<String> = emptyList())

    private fun p(vararg m: Pair<Muscle, Double>, pattern: Pattern = Pattern.NONE, compound: Boolean = false, assumption: String? = null) =
        Profile(m.toMap(), pattern, compound, assumption)

    private fun rule(vararg keys: String, exclude: List<String> = emptyList(), profile: () -> Profile) =
        Rule(keys.toList(), profile(), exclude)

    /** First match wins, so specific names come before general ones ("leg curl" before "curl"). */
    private val RULES = listOf(
        rule("rear delt", "reverse fly", "reverse flye", "face pull") { p(Muscle.REAR_DELTS to 1.0) },
        rule("upright row") { p(Muscle.SIDE_DELTS to 1.0, Muscle.FRONT_DELTS to 0.5) },
        rule("rdl", "romanian", "stiff leg", "stiff-leg", "good morning") {
            p(Muscle.HAMSTRINGS to 1.0, Muscle.GLUTES to 1.0, Muscle.LOWER_BACK to 0.5, pattern = Pattern.HINGE, compound = true)
        },
        rule("back extension", "hyperextension", "reverse hyper") {
            p(Muscle.LOWER_BACK to 1.0, Muscle.GLUTES to 0.5, Muscle.HAMSTRINGS to 0.5)
        },
        rule("nordic", "leg curl", "hamstring curl", "ham curl", "glute ham") { p(Muscle.HAMSTRINGS to 1.0) },
        rule("hip thrust", "glute bridge") { p(Muscle.GLUTES to 1.0) },
        rule("deadlift") {
            p(Muscle.GLUTES to 1.0, Muscle.HAMSTRINGS to 0.5, Muscle.LOWER_BACK to 1.0, Muscle.BACK to 0.5,
                pattern = Pattern.HINGE, compound = true)
        },
        rule("split squat", "lunge", "step up", "step-up") {
            p(Muscle.QUADS to 1.0, Muscle.GLUTES to 1.0, pattern = Pattern.SQUAT, compound = true)
        },
        rule("leg press", "hack squat", "pendulum", "belt squat", "goblet") {
            p(Muscle.QUADS to 1.0, Muscle.GLUTES to 0.5, pattern = Pattern.SQUAT, compound = true)
        },
        rule("squat") {
            p(Muscle.QUADS to 1.0, Muscle.GLUTES to 0.5, Muscle.LOWER_BACK to 0.5, pattern = Pattern.SQUAT, compound = true)
        },
        rule("leg extension", "seated leg raise", "leg lift") {
            p(Muscle.QUADS to 1.0, assumption = "counted as a leg extension (quads)")
        },
        rule("leg raise", "knee raise", "crunch", "sit-up", "situp", "sit up", "plank", "ab wheel", "rollout",
            "pallof", "core", " ab ", " abs ", "hollow") { p(Muscle.ABS to 1.0) },
        rule("calf") { p(Muscle.CALVES to 1.0) },
        rule("tricep", "kickback", "pushdown", "push-down", "skull", "french press", "jm press") { p(Muscle.TRICEPS to 1.0) },
        rule("forearm", "wrist", "reverse curl", "farmer", "grip") { p(Muscle.FOREARMS to 1.0) },
        rule("curl") { p(Muscle.BICEPS to 1.0) },
        rule("pulldown", "pull-down", "pull down", "pull-up", "pull up", "pullup", "chin") {
            p(Muscle.BACK to 1.0, Muscle.BICEPS to 0.5, pattern = Pattern.V_PULL, compound = true)
        },
        rule("row", exclude = listOf("narrow")) {
            p(Muscle.BACK to 1.0, Muscle.BICEPS to 0.5, Muscle.REAR_DELTS to 0.5, pattern = Pattern.H_PULL, compound = true)
        },
        rule("shrug", "pullover") { p(Muscle.BACK to 1.0) },
        rule("close grip", "close-grip") {
            p(Muscle.TRICEPS to 1.0, Muscle.CHEST to 0.5, Muscle.FRONT_DELTS to 0.5, pattern = Pattern.H_PUSH, compound = true)
        },
        rule("bench", "chest press", "incline", "decline", "push-up", "push up", "pushup", "floor press", "larsen") {
            p(Muscle.CHEST to 1.0, Muscle.FRONT_DELTS to 0.5, Muscle.TRICEPS to 0.5, pattern = Pattern.H_PUSH, compound = true)
        },
        rule("fly", "flye", "pec deck", "crossover") { p(Muscle.CHEST to 1.0) },
        rule("dip") { p(Muscle.TRICEPS to 1.0, Muscle.CHEST to 0.5, pattern = Pattern.H_PUSH, compound = true) },
        rule("lateral", "side raise") { p(Muscle.SIDE_DELTS to 1.0) },
        rule("overhead", "ohp", "shoulder press", "military", "push press", "arnold") {
            p(Muscle.FRONT_DELTS to 1.0, Muscle.SIDE_DELTS to 0.5, Muscle.TRICEPS to 0.5, pattern = Pattern.V_PUSH, compound = true)
        },
        rule("front raise") { p(Muscle.FRONT_DELTS to 1.0) },
    )

    fun profile(name: String): Profile? {
        val n = " " + name.lowercase().replace(Regex("[^a-z0-9-]+"), " ") + " "
        return RULES.firstOrNull { r -> r.keys.any { it in n } && r.exclude.none { it in n } }?.profile
    }

    fun lift(name: String): Lift? {
        val n = name.lowercase()
        return when {
            "squat" in n && listOf("split", "hack", "goblet", "belt", "sissy", "jump").none { it in n } -> Lift.SQUAT
            "bench" in n && listOf("dumbbell", "db ", "incline", "decline", "row").none { it in n } -> Lift.BENCH
            "deadlift" in n && listOf("romanian", "rdl", "stiff", "dumbbell", "single leg", "single-leg").none { it in n } -> Lift.DEADLIFT
            else -> null
        }
    }

    /** Swap ideas for exercises with a clearly better option in the same slot. */
    private val SWAPS = listOf(
        listOf("kickback") to "Overhead cable or dumbbell triceps extension, or cable pushdowns. Kickbacks are only hard at " +
            "lockout and are hard to load up; overhead work trains the long head in a stretch and progresses more easily.",
        listOf("core work", "core") to "Name a specific movement (cable crunch, ab wheel, hanging leg raise, Pallof press) " +
            "so the coach can track weight and reps. \"Core work\" can't progress.",
        listOf("upright row") to "Cable or dumbbell lateral raises hit the same side delts with less shoulder pinching.",
        listOf("sit-up", "situp", "sit up") to "Weighted cable crunches or ab wheel rollouts are easier to load progressively.",
    )

    // ---- the review ----

    /**
     * [blockPeakRirOffset]: the hardest week's RIR shift when the training block is on (e.g. -1.0), else null.
     */
    fun analyze(
        days: List<PlanDay>, useRir: Boolean, blockPeakRirOffset: Double? = null,
        have: Set<Alternatives.Gear> = Alternatives.Gear.ALL,
    ): Result {
        val trainingDays = days.filter { it.items.isNotEmpty() }.sortedBy { it.weekday }
        if (trainingDays.isEmpty()) {
            return Result("Your plan is empty", emptyList(),
                listOf(Finding(Level.INFO, "Add exercises to at least one day on the Plan tab, then review again.")),
                emptyList(), emptyList(), emptyList(), emptyList())
        }
        fun effort(rir: Double) = if (useRir) "${num(rir)} RIR" else "@${num(10 - rir)}"

        val findings = mutableListOf<Finding>()
        val swaps = mutableListOf<Finding>()
        val notes = mutableListOf<String>()
        val notCounted = linkedSetOf<String>()

        // Per-day muscle sets, so we can count both weekly volume and how many days hit each muscle.
        val perDay = trainingDays.associate { d ->
            val m = HashMap<Muscle, Double>()
            for (i in d.items) profile(i.exerciseName)?.muscles?.forEach { (mu, f) -> m[mu] = (m[mu] ?: 0.0) + f * i.target.sets }
            d.weekday to m
        }
        trainingDays.flatMap { it.items }.forEach { i ->
            val pr = profile(i.exerciseName)
            if (pr == null) notCounted += i.exerciseName
            pr?.assumption?.let { notes += "${i.exerciseName}: $it." }
        }
        if (notCounted.isNotEmpty()) {
            notes += "Not recognised, so left out of the muscle counts: ${notCounted.joinToString()}."
        }
        val shortest = trainingDays.minBy { minutes(it) }

        // 1. Competition lifts: present, how often, how much.
        for (lift in Lift.entries) {
            val liftDays = trainingDays.filter { d -> d.items.any { lift(it.exerciseName) == lift } }
            val sets = liftDays.sumOf { d -> d.items.filter { lift(it.exerciseName) == lift }.sumOf { it.target.sets } }
            when {
                liftDays.isEmpty() -> findings += Finding(Level.WARN,
                    "No ${lift.label.lowercase()} in the plan. As a powerlifter you need regular practice with all three competition lifts.")
                liftDays.size == 1 && lift != Lift.DEADLIFT -> {
                    val where = bestExtraDay(trainingDays, liftDays.map { it.weekday })
                    val idea = if (lift == Lift.BENCH) "paused or close-grip bench" else "paused or tempo squats"
                    findings += Finding(Level.INFO,
                        "${lift.label} is trained once a week ($sets sets). Most powerlifting programs train " +
                            "${if (lift == Lift.BENCH) "bench 2–3" else "squat 2"} times a week; more practice is the simplest way " +
                            "to get better at a lift. Idea: 2–3 lighter sets of $idea on ${DAY_NAMES[where.weekday - 1]} (${where.name}).")
                }
                sets < 4 -> findings += Finding(Level.INFO,
                    "${lift.label}: only $sets working sets a week. That's little practice for a competition lift; 4–8 is more typical.")
                else -> Unit
            }
        }

        // 2. Weekly volume per muscle.
        val muscles = Muscle.entries.mapNotNull { mu ->
            val sets = perDay.values.sumOf { it[mu] ?: 0.0 }
            val dayCount = perDay.values.count { (it[mu] ?: 0.0) >= 1.5 }
            if (sets == 0.0 && !mu.flagLow) return@mapNotNull null
            val status = when {
                !mu.flagLow && sets <= mu.mrv -> Status.INFO_ONLY
                sets < mu.mev -> Status.LOW
                sets > mu.mrv -> Status.HIGH
                else -> Status.OK
            }
            MuscleRow(mu, sets, dayCount, status)
        }
        val low = muscles.filter { it.status == Status.LOW }
        if (low.isNotEmpty()) {
            findings += Finding(Level.INFO,
                "Probably too little weekly volume to grow: " +
                    low.joinToString { "${it.muscle.label.substringBefore(" (").lowercase()} ${num(it.sets)} sets (aim ${num(it.muscle.mev)}+)" } +
                    ". Bigger muscles help your lifts, so it's worth adding a few sets over time.")
        }
        muscles.filter { it.status == Status.HIGH }.forEach {
            findings += Finding(Level.WARN,
                "${it.muscle.label}: about ${num(it.sets)} sets a week, more than most people recover from (~${num(it.muscle.mrv)}). Trim a set or two here.")
        }
        val onceAWeek = muscles.filter { it.muscle.flagLow && it.sets >= 4 && it.days == 1 }
        if (onceAWeek.size >= 2) {
            findings += Finding(Level.INFO,
                "Trained on only one day a week: ${onceAWeek.joinToString { it.muscle.label.substringBefore(" (").lowercase() }}. " +
                    "Splitting the same sets over two days usually grows more than one big session.")
        }

        // 3. Push/pull balance and missing patterns.
        val items = trainingDays.flatMap { it.items }
        fun patternSets(vararg pt: Pattern) = items.filter { profile(it.exerciseName)?.pattern in pt }.sumOf { it.target.sets }
        val push = patternSets(Pattern.H_PUSH, Pattern.V_PUSH)
        val pull = patternSets(Pattern.H_PULL, Pattern.V_PULL)
        if (patternSets(Pattern.V_PULL) == 0) {
            findings += Finding(Level.INFO,
                "No vertical pulling (pull-ups or lat pulldowns). Strong lats keep the bar path tight on bench and the bar close " +
                    "on deadlifts. Idea: 3 sets of pulldowns or pull-ups on ${DAY_NAMES[shortest.weekday - 1]} (${shortest.name}).")
        }
        if (push > 0 && pull * 1.5 < push) {
            findings += Finding(Level.INFO,
                "Pressing outweighs pulling: $push pressing sets vs $pull rowing/pulling sets a week. " +
                    "Closer to 1:1 is easier on the shoulders; add rows or pulldowns.")
        }

        // 4. Recovery across the week.
        val dayNums = trainingDays.map { it.weekday }.toSet()
        val restDays = 7 - dayNums.size
        when {
            restDays == 0 -> findings += Finding(Level.WARN, "No rest days. Take at least one full day off a week.")
            longestRun(dayNums) >= 5 -> findings += Finding(Level.INFO,
                "${longestRun(dayNums)} training days in a row. A rest day in the middle makes the later sessions better.")
        }
        val heavyBack = trainingDays.filter { (perDay[it.weekday]?.get(Muscle.LOWER_BACK) ?: 0.0) >= 3.0 }.map { it.weekday }
        for (a in heavyBack) for (b in heavyBack) if (b == a % 7 + 1) {
            findings += Finding(Level.INFO,
                "${DAY_NAMES[a - 1]} and ${DAY_NAMES[b - 1]} both load the lower back heavily on back-to-back days. " +
                    "Space them out if your back feels beat up.")
        }
        if (blockPeakRirOffset != null) {
            val hot = items.filter { (profile(it.exerciseName)?.compound ?: (it.kind == Kind.BARBELL)) && it.target.rir != null &&
                it.target.rir + blockPeakRirOffset < 0.5 }.map { it.exerciseName }.distinct()
            if (hot.isNotEmpty()) findings += Finding(Level.INFO,
                "With the training block on, the hardest week pushes ${hot.joinToString()} to all-out sets. " +
                    "That's fine for a week, but plan them at ${effort(2.0)} or easier if that feels too much.")
        }

        // 5. Each day and its exercises.
        val dayReviews = trainingDays.map { d ->
            val f = mutableListOf<Finding>()
            val seen = HashSet<String>()
            // "Big" = competition lifts and barbell compounds: the ones worth doing fresh.
            fun isBig(i: PlanItem) = lift(i.exerciseName) != null || (i.kind == Kind.BARBELL && isCompound(i))
            var lastCompoundIdx = -1
            d.items.forEachIndexed { idx, i -> if (isBig(i)) lastCompoundIdx = idx }
            d.items.forEachIndexed { idx, i ->
                val t = i.target
                val compound = isCompound(i)
                val main = lift(i.exerciseName) != null
                if (!seen.add(i.exerciseName.lowercase())) f += Finding(Level.INFO, "${i.exerciseName} is in this day twice.")
                if (t.repMin > t.repMax) f += Finding(Level.WARN, "${i.exerciseName}: rep range ${t.repMin}–${t.repMax} is backwards.")
                if (main && t.repMax > 8) f += Finding(Level.INFO,
                    "${i.exerciseName}: ${t.repMin}–${t.repMax} reps. For strength, most competition-lift work sits in 1–6 reps.")
                if (t.repMax - t.repMin > 10) f += Finding(Level.INFO,
                    "${i.exerciseName}: ${t.repMin}–${t.repMax} is a very wide range. Something like ${t.repMin}–${t.repMin + 6} " +
                        "gives the coach a clearer point to add weight.")
                if (t.sets >= 7) f += Finding(Level.INFO,
                    "${i.exerciseName}: ${t.sets} sets in a row. After about 5, quality drops; split it across two exercises or two days.")
                val rest = t.rest
                if (rest != null && isBig(i) && rest < 120) f += Finding(Level.INFO,
                    "${i.exerciseName}: ${clock(rest)} rest is short for a big lift. 2–3 minutes or more keeps the next set strong.")
                if (rest != null && compound && !isBig(i) && rest < 60) f += Finding(Level.INFO,
                    "${i.exerciseName}: ${clock(rest)} rest is short for a compound. 1:30–2:00 lets you keep the weight up.")
                if (rest != null && !compound && rest > 180) f += Finding(Level.INFO,
                    "${i.exerciseName}: ${clock(rest)} rest is longer than a small exercise needs; 1–2 minutes saves time.")
                val rir = t.rir
                if (rir != null && compound && rir < 0.5) f += Finding(Level.WARN,
                    "${i.exerciseName}: planned at ${effort(rir)} every week. All-out sets on heavy compounds pile up fatigue; ${effort(2.0)} " +
                        "keeps you progressing.")
                if (rir != null && rir >= 4) f += Finding(Level.INFO,
                    "${i.exerciseName}: ${effort(rir)} is quite easy. Working sets grow muscle best within about 3 reps of failure.")
                if (!compound && idx < lastCompoundIdx) {
                    f += Finding(Level.INFO,
                        "${i.exerciseName} comes before ${d.items[lastCompoundIdx].exerciseName}. Do big lifts first while you're fresh.")
                }
            }
            val mins = minutes(d)
            if (d.items.size == 1) f += Finding(Level.INFO,
                "Only ${d.items.single().exerciseName} (about $mins min). There's room here for the extra work suggested above.")
            if (mins > 90) f += Finding(Level.INFO, "About $mins minutes. Long sessions get sloppy near the end; consider trimming.")
            val sets = d.items.sumOf { it.target.sets }
            DayReview(d.weekday, d.name, "${d.items.size} exercise${if (d.items.size == 1) "" else "s"} · $sets sets · about $mins min", f)
        }

        // 6. Equipment you don't have.
        for (i in items.distinctBy { it.exerciseName.lowercase() }) {
            val missing = Alternatives.missingGear(i.exerciseName, i.kind, have)
            if (missing.isEmpty()) continue
            val onDays = trainingDays.filter { d -> d.items.any { it.exerciseName.equals(i.exerciseName, true) } }.flatMap { d -> d.items.map { it.exerciseName } }
            val alt = Alternatives.bestAvailable(i.exerciseName, have, onDays)
            findings += Finding(Level.WARN, "${i.exerciseName} needs ${Alternatives.gearText(missing)}, which you've marked you don't have." +
                (alt?.let { " Closest swap: ${it.name}." } ?: ""))
        }

        // 7. Swap ideas.
        val swapped = HashSet<String>()
        for (i in items) {
            val n = i.exerciseName.lowercase()
            val idea = SWAPS.firstOrNull { (keys, _) -> keys.any { it in n } }?.second ?: continue
            if (swapped.add(n)) swaps += Finding(Level.INFO, "${i.exerciseName} → $idea")
        }

        val warn = findings.count { it.level == Level.WARN } + dayReviews.sumOf { d -> d.findings.count { it.level == Level.WARN } }
        val info = findings.size + swaps.size + dayReviews.sumOf { it.findings.size } - warn
        val headline = when {
            warn > 0 -> "A few things to fix"
            info > 0 -> "Solid base, with room to improve"
            else -> "Your plan looks balanced"
        }
        val stats = listOf(
            "Days" to "${trainingDays.size}",
            "Sets/week" to "${items.sumOf { it.target.sets }}",
            "Longest" to "${trainingDays.maxOf { minutes(it) }} min",
            "Ideas" to "${warn + info}",
        )
        return Result(headline, stats, findings, muscles, dayReviews, swaps, notes.distinct())
    }

    private fun isCompound(i: PlanItem) = profile(i.exerciseName)?.compound ?: (i.kind == Kind.BARBELL)

    /** Rough session length: each set's work plus its rest, plus warm-up time for barbell compounds. */
    fun minutes(d: PlanDay): Int {
        val sec = d.items.sumOf { i ->
            val warmUp = if (i.kind == Kind.BARBELL && isCompound(i)) 6 * 60 else 0
            i.target.sets * (40 + (i.target.rest ?: 90)) + warmUp
        }
        return ((sec / 60.0) / 5).roundToInt().coerceAtLeast(1) * 5
    }

    /** The training day farthest (round the week) from the days that already have the lift. */
    fun bestExtraDay(days: List<PlanDay>, have: List<Int>): PlanDay =
        days.filter { it.weekday !in have }.ifEmpty { days }
            .sortedWith(compareBy({ d -> -have.minOf { circDist(it, d.weekday) } }, { it.weekday }))
            .first()

    private fun circDist(a: Int, b: Int) = abs(a - b).let { min(it, 7 - it) }

    private fun longestRun(days: Set<Int>): Int {
        if (days.size == 7) return 7
        var best = 0
        for (start in 1..7) {
            var n = 0
            while (n < 7 && ((start - 1 + n) % 7 + 1) in days) n++
            best = maxOf(best, n)
        }
        return best
    }

    private fun clock(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

    fun num(d: Double) = if (d % 1.0 == 0.0) d.toInt().toString() else "%.1f".format(d)
}
