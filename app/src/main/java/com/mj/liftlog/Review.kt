package com.mj.liftlog

import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Deterministic workout review. No AI and no randomness: the same log always produces the same
 * review. Everything here is plain Kotlin with no Android dependencies, so it's unit-tested
 * (app/src/test/.../ReviewTest.kt). Review.load() gathers the inputs from the database.
 */

// ---------- note scanning ----------

/** Scans free-text set notes for things a coach would pick up on. */
object Notes {
    enum class Tag { PAIN, SORE, FORM, SLOW, FAST, TIRED, MISSED, GOOD_DAY }

    /** One thing found in a note: what it is, the words that triggered it, and a cue for form issues. */
    data class Hit(
        val tag: Tag,
        val phrase: String,
        val bodyPart: String? = null,
        val cue: String? = null,
        /** The clause of the note the hit came from, for quoting back. */
        val context: String = phrase,
    )

    private class Rule(val tag: Tag, pattern: String, val cue: String? = null, val negatable: Boolean = true) {
        val regex = Regex("\\b(?:$pattern)\\b", RegexOption.IGNORE_CASE)
    }

    private val rules = listOf(
        Rule(Tag.PAIN, "pain\\w*|hurt\\w*|sharp|tweak\\w*|pinch\\w*|strain\\w*|twing\\w*|aches?|achy|aching|injur\\w*|stabbing|throbb\\w*|numb\\w*|tingl\\w*"),
        Rule(Tag.SORE, "sore\\w*|doms"),
        Rule(Tag.FORM, "cav(e|ed|es|ing)|valgus|knees? (came |went |caving |caved |collapsed )?in(ward)?",
            "Knees caving: cue \"knees out\" and spread the floor. Pause squats or a slightly lighter top set help."),
        Rule(Tag.FORM, "round(ed|ing)?( (back|over|upper back))?|butt ?wink|lost (my )?(back|lumbar)|flexed",
            "Back rounding: brace harder before every rep and drop the load until your back stays neutral."),
        Rule(Tag.FORM, "(fell|tipped|pitched|leaned|got pulled) forward|hips? (shot|rose|came) up( first)?|good ?morning(ed|ing)?",
            "Hips shooting up or falling forward: chest up, push your upper back into the bar. Tempo or pause work helps."),
        Rule(Tag.FORM, "lost (my )?(tightness|brace|bracing|tight|position|air)|(got|felt) loose|unbraced",
            "Lost tightness: big breath and full brace before each rep; re-set between reps if you need to."),
        Rule(Tag.FORM, "elbows? flar\\w*|flar(ed|ing) (my )?elbows?",
            "Elbows flaring: tuck slightly and keep the forearms vertical under the bar."),
        Rule(Tag.FORM, "shallow|above parallel|high squats?|half reps?|missed depth|short of depth|(didn't|did not|didnt) hit depth|not deep( enough)?",
            "Depth: every rep to depth. Drop the weight if that's what it takes.", negatable = false),
        Rule(Tag.FORM, "uneven|lopsided|shift(ed|ing)?|twist(ed|ing)?|tilt(ed|ing)?",
            "Uneven or shifting: check your foot and grip placement, and film a set from the front."),
        Rule(Tag.FORM, "bar ?path|bar (drifted|came|went|swung) (forward|away|out)|drift(ed|ing)",
            "Bar path: keep the bar over mid-foot (or stacked over the elbows when pressing). Film from the side."),
        Rule(Tag.FORM, "form (broke|was off|was bad|was sloppy|fell apart|broke down)|sloppy|ugly reps?|bad form",
            "Form broke down: cap the set where form holds. Film your top set to see where it slips."),
        Rule(Tag.SLOW, "slow\\w*|grind\\w*|ground (it |them )?out|stuck|sticking|struggl\\w*|barely|tough|heavy|hard|brutal"),
        Rule(Tag.FAST, "fast|quick|snappy|fl(ew|ying)|easy|smooth|crisp|explosive|moved well|speedy|light|zippy"),
        Rule(Tag.TIRED, "tired|fatigu\\w*|exhaust\\w*|drained|sick|gassed|wrecked|beat up|stress\\w*|run ?down|sluggish|lethargic|no energy|low energy"),
        Rule(Tag.TIRED, "(bad|poor|no|little|short|low|not much|terrible|crap) sleep|slept (bad|badly|poorly|terribly)|(didn't|did not|didnt) sleep", negatable = false),
        Rule(Tag.MISSED, "miss(ed)?(?: (?:a|the|my|last|final|that|one|top))* (rep|lift|attempt|lockout|single)|missed it|fail(ed|ure)?|bail(ed)?|dumped|couldn't (get|finish|lock)"),
        Rule(Tag.GOOD_DAY, "felt (great|strong|amazing|good)|strong|energi[sz]ed|fresh|best (session|day)|pr'?d|locked in"),
    )

    private val bodyPart = Regex(
        "\\b(?:(?:left|right) )?(knees?|lower back|low back|back|hips?|shoulders?|elbows?|wrists?|neck|hamstrings?|hammys?|groin|ankles?|pecs?|chest|biceps?|triceps?|quads?|glutes?|forearms?|si joint|rotator cuff|traps?|lats?|abs|core)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val negators = setOf("no", "not", "never", "without", "zero", "didn't", "didnt", "wasn't", "wasnt",
        "isn't", "isnt", "don't", "dont", "nothing", "none", "nor")

    /** Everything found in [text], in the order it appears. A tag found twice is reported once. */
    fun parse(text: String): List<Hit> {
        if (text.isBlank()) return emptyList()
        val hits = mutableListOf<Pair<Int, Hit>>()
        val seen = mutableSetOf<String>()
        for (rule in rules) {
            for (m in rule.regex.findAll(text)) {
                if (rule.negatable && negated(text, m.range)) continue
                val key = rule.tag.name + (rule.cue ?: "")
                if (!seen.add(key)) continue
                val part = if (rule.tag == Tag.PAIN || rule.tag == Tag.SORE) nearestBodyPart(text, m.range) else null
                hits += m.range.first to Hit(rule.tag, m.value.lowercase(), part, rule.cue, clause(text, m.range))
            }
        }
        // "Felt strong" shouldn't also count as hard work being heavy, nor "light" when talking about pain.
        return hits.sortedBy { it.first }.map { it.second }
    }

    private val clauseBreaks = charArrayOf('.', '!', '?', ';', ',', '\n')

    private fun clause(text: String, range: IntRange): String {
        val start = text.lastIndexOfAny(clauseBreaks, range.first).let { if (it < 0) 0 else it + 1 }
        val end = text.indexOfAny(clauseBreaks, range.last).let { if (it < 0) text.length else it }
        return text.substring(start, end).trim()
    }

    /** "no pain", "didn't hurt", "pain free", "wasn't slow" don't count. */
    private fun negated(text: String, range: IntRange): Boolean {
        val before = text.substring(0, range.first).lowercase()
            .split(Regex("[^a-z']+")).filter { it.isNotEmpty() }.takeLast(3)
        if (before.any { it in negators }) return true
        val after = text.substring(range.last + 1).trimStart().lowercase()
        return after.startsWith("free") || after.startsWith("-free")
    }

    // ---- how pain went over a session ----

    enum class PainCourse {
        /** Early sets only, and later working sets had no pain: likely needed more warm-up. */
        WARMED_OUT,
        /** Still there on the last set done (or nothing was done after it). */
        PERSISTED,
        /** Mentioned in the lift's overall note, with no way to tell which sets. */
        UNCLEAR,
    }

    data class Pain(
        val course: PainCourse,
        /** "right knee", "knee", or null when no body part was named. */
        val bodyPart: String?,
        /** Set labels: where it showed up, the first set without it, the last set with it. */
        val from: String? = null,
        val goneBy: String? = null,
        val lastWith: String? = null,
        val quote: String,
    ) {
        private val what get() = bodyPart?.let { "$it pain" } ?: "pain"
        private val whatCap get() = what.replaceFirstChar { it.uppercase() }

        /** "Right knee pain on set 1, gone by set 2" */
        val summary: String get() = when (course) {
            PainCourse.WARMED_OUT -> if (from != null) "$whatCap on $from, gone by $goneBy" else "$whatCap early on that eased off (\"$quote\")"
            PainCourse.PERSISTED -> when {
                lastWith == null -> "$whatCap at the end (\"$quote\")"
                from == lastWith -> "$whatCap on $lastWith, with no pain-free set after it"
                else -> "$whatCap from $from, still there on $lastWith"
            }
            PainCourse.UNCLEAR -> "$whatCap: \"$quote\""
        }

        /** The heads-up for the next session of this lift. */
        val nextSession: String get() = when (course) {
            PainCourse.WARMED_OUT -> "Last time: ${summary.replaceFirstChar { it.lowercase() }}. Warm ${bodyPart?.let { "the $it" } ?: "up"} well before your working sets, and back off if it lingers this time."
            PainCourse.PERSISTED -> "Last time: ${summary.replaceFirstChar { it.lowercase() }}. The coach won't add weight today. Go lighter or stop if it comes back."
            PainCourse.UNCLEAR -> "Last time you noted ${summary.replaceFirstChar { it.lowercase() }}. Warm up well and go lighter if it comes back."
        }
    }

    private val setLine = Regex("^(Set \\d+|Warm-up): ")
    private val easedOff = Regex(
        "\\b(went away|goes away|gone|faded|eased( off)?|settled|fine after|was fine|felt fine|fine (the|for the) rest|loosened up|warmed (up|out|into it)|only (on |in )?(the )?(first|1st|warm))",
        RegexOption.IGNORE_CASE,
    )

    private val atTheEnd = Regex(
        "\\b((last|final) (set|rep|reps|few reps)|by the end|at the end|end of|every set|all sets|whole (time|session)|got worse|getting worse)",
        RegexOption.IGNORE_CASE,
    )

    /**
     * How pain went over one session of a lift. With set notes, pain on early sets that the later
     * working sets don't mention counts as warmed out; pain on the last set done counts as
     * persisting. Pain in the lift's overall note alone is unclear unless the note says it eased.
     * [note] may be the merged note from notesWithSets(); its "Set n:" lines are ignored here.
     */
    fun pain(note: String, sets: List<LiftSet>): Pain? {
        var working = 0
        val labelled = sets.map { s -> (if (s.warmup) "a warm-up set" else "set ${++working}") to s }
        val painAt = labelled.indices.mapNotNull { i -> parse(labelled[i].second.note).firstOrNull { it.tag == Tag.PAIN }?.let { i to it } }
        if (painAt.isNotEmpty()) {
            val (first, hit) = painAt.first()
            val last = painAt.last().first
            val part = painAt.firstNotNullOfOrNull { it.second.bodyPart }
            val laterWorking = labelled.drop(last + 1).filter { !it.second.warmup }
            return if (laterWorking.isNotEmpty()) {
                Pain(PainCourse.WARMED_OUT, part, labelled[first].first, laterWorking.first().first, labelled[last].first, hit.context)
            } else {
                Pain(PainCourse.PERSISTED, part, labelled[first].first, null, labelled[last].first, hit.context)
            }
        }
        val overall = note.lines().filterNot { setLine.containsMatchIn(it) }.joinToString("\n")
        val hit = parse(overall).firstOrNull { it.tag == Tag.PAIN } ?: return null
        val course = when {
            easedOff.containsMatchIn(overall) -> PainCourse.WARMED_OUT
            atTheEnd.containsMatchIn(overall) -> PainCourse.PERSISTED
            else -> PainCourse.UNCLEAR
        }
        return Pain(course, hit.bodyPart, quote = hit.context)
    }

    /** "right knee" and "knee" are the same joint for spotting repeats. */
    fun samePart(a: String?, b: String?) = a == null || b == null || a.substringAfter(' ').let { it == b.substringAfter(' ') || a == b }

    /** The body part mentioned closest to a pain word, within the same sentence. */
    private fun nearestBodyPart(text: String, range: IntRange): String? {
        val sentenceStart = text.lastIndexOfAny(charArrayOf('.', '!', '?', ';', '\n'), range.first).let { if (it < 0) 0 else it + 1 }
        val sentenceEnd = text.indexOfAny(charArrayOf('.', '!', '?', ';', '\n'), range.last).let { if (it < 0) text.length else it }
        return bodyPart.findAll(text.substring(sentenceStart, sentenceEnd))
            .minByOrNull { abs(it.range.first + sentenceStart - range.first) }
            ?.value?.lowercase()
    }
}

// ---------- review ----------

object Review {
    enum class Level { GOOD, INFO, WARN }

    data class Finding(val level: Level, val text: String)

    data class ExerciseInput(
        val name: String,
        val kind: Kind,
        val target: Target?,
        val sets: List<LiftSet>,
        val feel: Int,
        val note: String,
        /** Earlier sessions of this exercise, newest first. */
        val previous: List<LastTime>,
        /** PR labels earned this session, e.g. "e1RM PR (512)". */
        val prs: List<String>,
        /** What the coach would prescribe next time, if this exercise is in the plan. */
        val next: Suggestion?,
    )

    data class SessionInput(
        val title: String,
        val startedAt: Long,
        val finishedAt: Long?,
        val note: String,
        val deload: Boolean,
        val blockWeek: Int?,
        val unit: String,
        val useRir: Boolean,
        val exercises: List<ExerciseInput>,
    )

    data class ExerciseReview(
        val name: String,
        val summary: String,
        val findings: List<Finding>,
        val nextTime: String?,
    )

    data class Result(
        val headline: String,
        val stats: List<Pair<String, String>>,
        val overall: List<Finding>,
        val exercises: List<ExerciseReview>,
    )

    /**
     * The review of one exercise on its own, e.g. mid-workout: just that lift's findings, with nothing
     * about the rest of the session (skipped exercises, session notes). Null if it isn't in the workout.
     */
    fun liftOnly(s: SessionInput, name: String): Pair<SessionInput, Result>? {
        val one = s.copy(note = "", exercises = s.exercises.filter { it.name == name })
        if (one.exercises.isEmpty()) return null
        return one to analyze(one).copy(overall = emptyList())
    }

    fun analyze(s: SessionInput): Result {
        val reviews = s.exercises.map { exercise(it, s) }
        val overall = mutableListOf<Finding>()
        val working = s.exercises.sumOf { e -> e.sets.count { !it.warmup } }
        val done = s.exercises.count { e -> e.sets.any { !it.warmup } }
        val planned = s.exercises.count { it.target != null }
        val prCount = s.exercises.sumOf { it.prs.size }

        if (s.deload) overall += Finding(Level.GOOD, "Deload week: keeping it light lets fatigue drop so the next block starts fresh.")
        if (planned > 0) {
            val plannedDone = s.exercises.count { e -> e.target != null && e.sets.any { !it.warmup } }
            overall += if (plannedDone == planned) {
                Finding(Level.GOOD, "Did all $planned planned exercises.")
            } else {
                val notYet = s.exercises.filter { e -> e.target != null && e.sets.none { !it.warmup } }.joinToString { it.name }
                // Mid-workout, unfinished isn't a problem: just say where things stand.
                if (s.finishedAt == null) Finding(Level.INFO, "$plannedDone of $planned planned exercises so far. Still to do: $notYet.")
                else Finding(Level.WARN, "Did $plannedDone of $planned planned exercises. Skipped: $notYet.")
            }
        }
        if (prCount > 0) overall += Finding(Level.GOOD, "$prCount PR${if (prCount > 1) "s" else ""} this session.")
        noteFindings(Notes.parse(s.note), emptyList(), "Session notes").forEach { overall += it }

        val warnings = reviews.sumOf { r -> r.findings.count { it.level == Level.WARN } } + overall.count { it.level == Level.WARN }
        val pain = reviews.any { r -> r.findings.any { it.text.startsWith("Pain") } } ||
            overall.any { it.text.startsWith("Pain") }
        val headline = when {
            working == 0 -> "Nothing logged yet"
            pain -> "Pain came up: read this first"
            warnings == 0 && prCount > 0 -> "Great session, with PRs"
            warnings == 0 -> "Solid session: everything on plan"
            warnings <= 2 -> "Good session, a couple of things to watch"
            else -> "Tough session: a few things to adjust"
        }

        val stats = buildList {
            s.finishedAt?.let { fin ->
                val times = s.exercises.flatMap { it.sets }.map { it.createdAt }
                Fmt.workoutLength(s.startedAt, fin, times.maxOrNull(), times.minOrNull())?.let { add("Time" to it) }
            }
            add("Working sets" to working.toString())
            add("Exercises" to done.toString())
            if (prCount > 0) add("PRs" to prCount.toString())
            when {
                s.deload -> add("Block" to "Deload")
                s.blockWeek != null -> add("Block" to "Week ${s.blockWeek}")
            }
        }
        return Result(headline, stats, overall, reviews)
    }

    private fun exercise(e: ExerciseInput, s: SessionInput): ExerciseReview {
        val unit = s.unit
        val f = mutableListOf<Finding>()
        val ws = e.sets.filter { !it.warmup && it.reps > 0 }
        fun w(set: LiftSet) = Calc.convert(set.weight, set.unit, unit)
        fun effort(rpe: Double) = if (s.useRir) "${Calc.fmt(10 - rpe)} RIR" else "@${Calc.fmt(rpe)}"

        if (ws.isEmpty()) {
            return ExerciseReview(e.name, "No working sets logged", listOf(Finding(Level.INFO, "No working sets logged.")), null)
        }

        val t = e.target
        // 1. Volume and reps against the plan.
        if (t != null) {
            when {
                ws.size < t.sets -> f += if (s.finishedAt == null) {
                    Finding(Level.INFO, "${ws.size} of ${t.sets} sets so far.")
                } else {
                    Finding(Level.WARN, "Did ${ws.size} of ${t.sets} planned sets.")
                }
                ws.size > t.sets + 1 -> f += Finding(Level.INFO, "Did ${ws.size} sets against ${t.sets} planned: extra sets add fatigue for little gain.")
            }
            val short = ws.count { it.reps < t.repMin }
            when {
                short > 0 -> f += Finding(Level.WARN, "$short set${if (short > 1) "s" else ""} fell short of ${t.repMin} reps, the bottom of the range.")
                ws.size >= t.sets && ws.all { it.reps >= t.repMax } -> f += Finding(Level.GOOD, "Hit the top of the rep range (${t.repMax}) on every set.")
            }
        }

        // 2. Effort against the target.
        val rated = ws.mapNotNull { it.rpe }
        val avgRpe = if (rated.isNotEmpty()) rated.average() else null
        if (rated.isEmpty()) {
            f += Finding(Level.INFO, "No RPE logged, so effort can't be judged. Rate each working set.")
        } else {
            if (rated.size < ws.size) f += Finding(Level.INFO, "RPE missing on ${ws.size - rated.size} of ${ws.size} sets.")
            val targetRpe = t?.rir?.let { 10 - it }
            if (targetRpe != null && avgRpe != null) {
                val diff = avgRpe - targetRpe
                f += when {
                    diff >= 1.0 -> Finding(Level.WARN, "Effort ran above target: average ${effort(avgRpe)} vs ${effort(targetRpe)} planned. Hold the weight until it comes back to target.")
                    diff <= -1.5 -> Finding(Level.INFO, "Easier than planned: average ${effort(avgRpe)} vs ${effort(targetRpe)}. There's room to add weight.")
                    else -> Finding(Level.GOOD, "Effort on target (average ${effort(avgRpe)}).")
                }
            }
            if (rated.any { it >= 10.0 } && !(t?.rir == 0.0)) {
                f += Finding(Level.INFO, "At least one set went to RPE 10. Fine occasionally; regularly it eats into recovery.")
            }
        }

        // 3. Fatigue across sets at the top weight.
        val top = ws.maxOf { w(it) }
        val topSets = ws.filter { abs(w(it) - top) < 0.01 }
        var fatigued = false
        if (topSets.size >= 2) {
            val first = topSets.first()
            val lastSet = topSets.last()
            val drop = first.reps - lastSet.reps
            if (drop >= 3 || (drop >= 2 && first.reps <= 6)) {
                fatigued = true
                f += Finding(Level.WARN, "Reps fell from ${first.reps} to ${lastSet.reps} at ${weightText(top, e.kind)}: fatigue built up across sets.")
            }
            val r1 = first.rpe
            val r2 = lastSet.rpe
            if (r1 != null && r2 != null && r2 - r1 >= 1.5 && first.reps <= lastSet.reps + 1) {
                fatigued = true
                f += Finding(Level.INFO, "RPE climbed from ${effort(r1)} to ${effort(r2)} at the same weight.")
            }
        }

        // 4. Rest between working sets, from when each set was logged.
        val rest = t?.rest
        if (rest != null && ws.size >= 2) {
            val gaps = ws.zipWithNext { a, b -> (b.createdAt - a.createdAt) / 1000 }.filter { it in 15..1200 }
            if (gaps.isNotEmpty()) {
                val median = gaps.sorted()[gaps.size / 2]
                if (median < rest * 0.7) {
                    f += Finding(
                        if (fatigued) Level.WARN else Level.INFO,
                        "Rested about ${Fmt.clock(median)} between sets; the plan says ${Fmt.clock(rest.toLong())}." +
                            if (fatigued) " Short rests likely cost you reps." else "",
                    )
                }
            }
        }

        // 5. PRs and the feel rating.
        e.prs.forEach { f += Finding(Level.GOOD, it) }
        when (e.feel) {
            1, 2 -> f += Finding(Level.WARN, "You rated it ${FEELS[e.feel - 1]}.")
            5 -> f += Finding(Level.GOOD, "You rated it Great.")
        }

        // 6. Compared with last time (deloads aren't a fair comparison).
        val prev = e.previous.firstOrNull { !it.deload }
        val prevWork = prev?.sets?.filter { !it.warmup && it.reps > 0 }.orEmpty()
        if (!s.deload && prevWork.isNotEmpty() && top > 0) {
            val now = ws.maxOf { Calc.e1rm(it, unit) }
            val before = prevWork.maxOf { Calc.e1rm(it, unit) }
            if (before > 0) {
                val change = (now - before) / before
                when {
                    change >= 0.02 -> f += Finding(Level.GOOD, "Up from last time: e1RM ${before.roundToInt()} → ${now.roundToInt()}.")
                    change <= -0.07 -> f += Finding(Level.WARN, "Down from last time: e1RM ${before.roundToInt()} → ${now.roundToInt()}. One off day is normal; two in a row points at recovery.")
                }
            }
        }

        // 7. What the notes say, checked against the numbers and the last few sessions.
        val hits = Notes.parse(e.note)
        val pastHits = e.previous.take(3).map { Notes.parse(it.note) }
        val pain = Notes.pain(e.note, e.sets)
        f += noteFindings(hits, pastHits, null, pain)
        if (hits.any { it.tag == Notes.Tag.SLOW } && avgRpe != null && avgRpe <= 8.0) {
            f += Finding(Level.INFO, "Your note says the reps were slow, but you logged ${effort(avgRpe)}. Slow reps usually mean a higher RPE.")
        }
        if (hits.any { it.tag == Notes.Tag.FAST } && avgRpe != null && avgRpe >= 9.0) {
            f += Finding(Level.INFO, "Your note says it moved fast, but you logged ${effort(avgRpe)}. Double-check how you rate effort.")
        }

        return ExerciseReview(e.name, summary(ws, e.kind, unit, ::effort), f, nextTime(e, f, hits, pain, s.deload, unit))
    }

    /** Findings from parsed notes. [past] holds earlier sessions' hits, newest first, to spot repeats. */
    private fun noteFindings(hits: List<Notes.Hit>, past: List<List<Notes.Hit>>, prefix: String?, pain: Notes.Pain? = null): List<Finding> {
        val out = mutableListOf<Finding>()
        val lead = prefix?.let { "$it: " } ?: ""
        for (h in hits) {
            when (h.tag) {
                Notes.Tag.PAIN -> {
                    val where = h.bodyPart?.let { " ($it)" } ?: ""
                    val repeats = past.count { session ->
                        session.any { it.tag == Notes.Tag.PAIN && Notes.samePart(h.bodyPart, it.bodyPart) }
                    }
                    out += if (pain?.course == Notes.PainCourse.WARMED_OUT) {
                        Finding(Level.INFO, "Early pain that faded: ${pain.summary}. Likely needed a longer warm-up; you'll get a reminder next session.")
                    } else {
                        Finding(Level.WARN, "Pain noted$where: \"${h.context}\". Don't train through sharp or joint pain: lower the load, cut the range or swap the exercise until it settles.")
                    }
                    if (repeats > 0) {
                        out += Finding(Level.WARN, "Pain$where also came up in $repeats of your last ${past.size} sessions of this lift. Consider swapping it or deloading, and get it checked if it keeps up.")
                    }
                }
                Notes.Tag.SORE -> out += Finding(Level.INFO, "${lead}Soreness noted${h.bodyPart?.let { " ($it)" } ?: ""}. Normal after hard training; keep an eye on it if it's in a joint.")
                Notes.Tag.FORM -> {
                    val again = past.any { session -> session.any { it.tag == Notes.Tag.FORM && it.cue == h.cue } }
                    out += Finding(Level.WARN, "${lead}Form: \"${h.phrase}\". ${h.cue ?: ""}" +
                        if (again) " This came up last time too: make it the focus next session." else "")
                }
                Notes.Tag.MISSED -> out += Finding(Level.WARN, "${lead}Missed or failed a rep. Take 5–10% off next time and rebuild, or check that the target effort isn't too aggressive.")
                Notes.Tag.TIRED -> {
                    val again = past.any { session -> session.any { it.tag == Notes.Tag.TIRED } }
                    out += Finding(Level.INFO, "${lead}Low energy or poor recovery noted." +
                        if (again) " It's come up before: look at sleep and food, or take the deload early." else " One off day is normal.")
                }
                Notes.Tag.GOOD_DAY -> out += Finding(Level.GOOD, "${lead}Felt strong.")
                Notes.Tag.SLOW, Notes.Tag.FAST -> Unit // compared against the logged RPE instead
            }
        }
        return out
    }

    private fun nextTime(e: ExerciseInput, f: List<Finding>, hits: List<Notes.Hit>, painCourse: Notes.Pain?, deload: Boolean, unit: String): String? {
        val warmedOut = painCourse?.course == Notes.PainCourse.WARMED_OUT
        val pain = hits.any { it.tag == Notes.Tag.PAIN } && !warmedOut
        val form = hits.any { it.tag == Notes.Tag.FORM }
        val missed = hits.any { it.tag == Notes.Tag.MISSED }
        val overEffort = f.any { it.text.startsWith("Effort ran above target") }
        val short = f.any { it.text.contains("fell short of") }
        val fatigue = f.any { it.text.startsWith("Reps fell from") }
        val coach = e.next?.let { s ->
            s.weight?.let { w -> "${weightText(w, e.kind)} × ${s.reps}${if (e.kind == Kind.DUMBBELL && w > 0) " each" else ""}" }
        }
        val warm = if (warmedOut) "Warm ${painCourse?.bodyPart?.let { "the $it" } ?: "up"} well first. " else ""
        val main = when {
            pain -> "Go lighter or swap the exercise until the pain settles; don't chase the coach's number."
            deload -> "Back to normal training next week."
            missed || (overEffort && short) -> "Hold or drop the weight and own the rep range at the target effort." +
                (coach?.let { " Coach's call: $it." } ?: "")
            form -> "Keep the weight and fix the form point above." + (coach?.let { " Coach's call: $it." } ?: "")
            fatigue -> "Rest the full time between sets; if reps still drop, do one fewer set." +
                (coach?.let { " Coach's call: $it." } ?: "")
            coach != null -> "Coach's call: $coach."
            else -> null
        }
        return if (warm.isEmpty()) main else (warm + (main ?: "")).trim()
    }

    private fun weightText(w: Double, kind: Kind) = if (w == 0.0 && kind == Kind.BODYWEIGHT) "BW" else Calc.fmt(w)

    /** "415 × 5, 5, 4 @8 avg" — sets grouped by weight. */
    private fun summary(ws: List<LiftSet>, kind: Kind, unit: String, effort: (Double) -> String): String {
        val groups = mutableListOf<Pair<Double, MutableList<Int>>>()
        for (set in ws) {
            val wt = Calc.convert(set.weight, set.unit, unit)
            if (groups.isNotEmpty() && abs(groups.last().first - wt) < 0.01) groups.last().second += set.reps
            else groups += wt to mutableListOf(set.reps)
        }
        val sets = groups.joinToString(" · ") { (wt, reps) -> "${weightText(wt, kind)} × ${reps.joinToString(", ")}" }
        val rated = ws.mapNotNull { it.rpe }
        return sets + if (rated.isNotEmpty()) "  (${effort(rated.average())} avg)" else ""
    }

    /** Gathers a workout and its context from the database. */
    fun load(db: Db, workoutId: Long, unit: String, useRir: Boolean): SessionInput? {
        val w = db.workout(workoutId) ?: return null
        val exercises = db.entries(workoutId).map { e ->
            val sets = db.sets(e.id)
            val prs = Calc.prs(db.history(e.exerciseId), unit)
            val prLabels = sets.mapNotNull { s ->
                when (s.id) {
                    in prs.e1rmIds -> "PR: e1RM ${Calc.e1rm(s, unit).roundToInt()} (${Fmt.set(s, unit)})"
                    in prs.repIds -> "PR: ${s.reps}RM at ${Fmt.weight(s, unit)}"
                    else -> null
                }
            }
            val notes = notesWithSets(e.note, sets)
            val thisSession = LastTime(w.startedAt, e.feel, notes, sets, w.deload)
            val next = e.target?.let { t ->
                // Next session's call from today's sets (or the last normal session's after a deload).
                val base = if (w.deload) db.lastTime(e.exerciseId, w.startedAt, skipDeload = true) else thisSession
                Calc.suggest(t, base, e.kind, unit)
            }
            ExerciseInput(
                e.exerciseName, e.kind, e.target, sets, e.feel, notes,
                db.recentSessions(e.exerciseId, w.startedAt, 3), prLabels, next,
            )
        }
        return SessionInput(w.title, w.startedAt, w.finishedAt, w.note, w.deload, w.blockWeek, unit, useRir, exercises)
    }
}
