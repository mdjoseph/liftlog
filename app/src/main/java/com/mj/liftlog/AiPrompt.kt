package com.mj.liftlog

/**
 * Builds the text the on-device model reads, and splits its answer into parts.
 * Plain Kotlin with no Android or AI-library types, so it is unit-tested.
 *
 * The rule-based review stays the source of truth: the model gets the logged numbers, the
 * athlete's own notes and the rules' findings, and is asked to (1) summarise them in plain
 * language and (2) point out anything in the notes the rules didn't cover.
 */
object AiPrompt {
    /** Everything the model needs for one job: its instructions, the input, and the list header to split on. */
    data class Task(val system: String, val prompt: String, val listHeader: String)

    const val MISSED_HEADER = "MISSED BY RULES:"
    const val SUGGESTIONS_HEADER = "SUGGESTIONS:"
    private const val SUMMARY_HEADER = "SUMMARY:"
    private const val NOTE_LIMIT = 400

    val SYSTEM = """
        You are a concise strength coach reviewing one logged workout for a powerlifter who trains with RPE
        (rate of perceived exertion; RPE 8 means 2 reps left in reserve).
        Rules:
        - Use only the numbers, exercises and notes given. Never invent weights, reps or exercises.
        - The "Rule-based findings" and "Next time" lines were computed from the log. Do not contradict
          the "Next time" prescription; you may explain it.
        - Do not diagnose injuries. If pain is mentioned, say to back off or swap the movement and to see
          a professional if it persists.
        - Plain, direct language, like a coach talking between sets. No hype, no emojis, no markdown bold.
    """.trimIndent()

    /** [changes]: raw machine-readable lines (plan review only), checked by PlanChanges.fromAi. */
    data class Parts(val summary: String, val missed: List<String>, val changes: List<String> = emptyList())

    fun workoutTask(s: Review.SessionInput, r: Review.Result, liftOnly: Boolean = false) =
        Task(SYSTEM, build(s, r, liftOnly), MISSED_HEADER)

    val PLAN_SYSTEM = """
        You are an experienced powerlifting coach reviewing an athlete's weekly training plan. The athlete is a
        powerlifter who follows evidence-based advice: enough weekly sets per muscle, working sets close to failure
        measured with RPE, exercises with a good stimulus-to-fatigue ratio, and regular deloads.
        Rules:
        - Base everything on the plan and the rule-based findings given. Do not invent numbers.
        - Squat, bench press and deadlift stay the priority. Suggestions must fit the athlete's existing training days.
        - Be specific: name the exercise, the day, and sets x reps.
        - Do not quote or attribute advice to specific people.
        - Plain, direct language. No markdown bold, no emojis.
    """.trimIndent()

    fun planTask(days: List<PlanDay>, r: PlanReview.Result, blockOn: Boolean, have: Set<Alternatives.Gear> = Alternatives.Gear.ALL) =
        Task(PLAN_SYSTEM, buildPlan(days, r, blockOn, have), SUGGESTIONS_HEADER)

    fun buildPlan(days: List<PlanDay>, r: PlanReview.Result, blockOn: Boolean, have: Set<Alternatives.Gear> = Alternatives.Gear.ALL): String = buildString {
        append(planContext(days, r, blockOn, have))
        appendLine()
        appendLine("Reply in exactly this format:")
        appendLine("$SUMMARY_HEADER 2 to 4 sentences: what the plan does well and the single biggest thing to change.")
        appendLine("$SUGGESTIONS_HEADER 3 to 5 lines, each starting with \"- \", each one concrete change (exercise, day, sets x reps).")
        appendLine("Prefer the changes the rule-based findings point to; you may add one idea they don't cover.")
        appendLine(PlanChanges.AI_FORMAT)
    }

    val ASK_SYSTEM = """
        You are an experienced powerlifting coach answering the athlete's question about their weekly training plan.
        The athlete is a powerlifter who follows evidence-based advice: enough weekly sets per muscle, working sets
        close to failure measured with RPE, exercises with a good stimulus-to-fatigue ratio, and regular deloads.
        Rules:
        - Answer the question asked, using the plan given. Do not invent numbers about the athlete.
        - Squat, bench press and deadlift stay the priority: don't suggest changes that would hurt them.
        - When you suggest changes, be specific: name the exercise, the day, and sets x reps. Prefer days with time to spare.
        - Only suggest exercises the athlete has the equipment for.
        - If the question isn't about training, say briefly that you can only help with the training plan.
        - Do not diagnose injuries; for pain, suggest backing off or swapping and seeing a professional if it persists.
        - Do not quote or attribute advice to specific people.
        - Plain, direct language. No markdown bold, no emojis.
    """.trimIndent()

    /** One earlier exchange, so follow-up questions ("what about Thursday?") make sense. */
    data class Turn(val question: String, val answer: String)

    /** A free-form question about the plan. [earlier]: the last few exchanges, oldest first. */
    fun askTask(
        question: String, days: List<PlanDay>, r: PlanReview.Result, blockOn: Boolean,
        have: Set<Alternatives.Gear> = Alternatives.Gear.ALL, earlier: List<Turn> = emptyList(),
    ) = Task(ASK_SYSTEM, buildAsk(question, days, r, blockOn, have, earlier), SUGGESTIONS_HEADER)

    fun buildAsk(
        question: String, days: List<PlanDay>, r: PlanReview.Result, blockOn: Boolean,
        have: Set<Alternatives.Gear> = Alternatives.Gear.ALL, earlier: List<Turn> = emptyList(),
    ): String = buildString {
        append(planContext(days, r, blockOn, have))
        appendLine("Estimated session lengths: " + r.days.joinToString { "${PlanReview.DAY_NAMES[it.weekday - 1]} ${it.summary.substringAfter("about ", "?")}" } + ".")
        if (earlier.isNotEmpty()) {
            appendLine()
            appendLine("Earlier in this conversation:")
            earlier.takeLast(MAX_TURNS).forEach { t ->
                appendLine("Athlete: ${t.question.clip()}")
                appendLine("Coach: ${t.answer.clip()}")
            }
        }
        appendLine()
        appendLine("The athlete asks: \"${question.trim().clip()}\"")
        appendLine()
        appendLine("Reply in exactly this format:")
        appendLine("$SUMMARY_HEADER your answer in 2 to 5 sentences.")
        appendLine("$SUGGESTIONS_HEADER if your answer involves changing the plan, 1 to 5 lines, each starting with \"- \", " +
            "each one concrete change (exercise, day, sets x reps). If no change is needed, write \"- Nothing to change.\"")
        appendLine(PlanChanges.AI_FORMAT)
    }

    const val MAX_TURNS = 2

    private fun planContext(days: List<PlanDay>, r: PlanReview.Result, blockOn: Boolean, have: Set<Alternatives.Gear>): String = buildString {
        appendLine("Weekly plan (sets x reps at RPE, rest between sets):")
        for (wd in 1..7) {
            val d = days.firstOrNull { it.weekday == wd && it.items.isNotEmpty() }
            val day = PlanReview.DAY_NAMES[wd - 1]
            if (d == null) { appendLine("$day: rest"); continue }
            appendLine("$day - ${d.name}: " + d.items.joinToString("; ") { i ->
                val t = i.target
                val reps = if (t.repMin == t.repMax) "${t.repMin}" else "${t.repMin}-${t.repMax}"
                val rpe = t.rir?.let { " at RPE ${num(10 - it)}" } ?: ""
                val rest = t.rest?.let { ", rest ${it / 60}:%02d".format(it % 60) } ?: ""
                "${i.exerciseName} ${t.sets} x $reps$rpe$rest"
            })
        }
        appendLine("Training block with a deload week: ${if (blockOn) "on" else "off"}.")
        val lacking = Alternatives.Gear.entries.filter { it !in have }
        appendLine("Equipment available: " + (have.sortedBy { it.ordinal }.joinToString { it.label.lowercase() } + ", bodyweight").removePrefix(", ") + ".")
        if (lacking.isNotEmpty()) {
            appendLine("NOT available: ${lacking.joinToString { it.label.lowercase() }}. Never suggest exercises that need them.")
        }
        appendLine()
        appendLine("Weekly working sets per muscle (secondary work counts half): " +
            r.muscles.joinToString { "${it.muscle.label} ${PlanReview.num(it.sets)}" })
        appendLine("Rule-based findings:")
        (r.findings + r.days.flatMap { d -> d.findings.map { Review.Finding(it.level, "${PlanReview.DAY_NAMES[d.weekday - 1]}: ${it.text}") } } + r.swaps)
            .ifEmpty { listOf(Review.Finding(Review.Level.GOOD, "No problems found.")) }
            .forEach { appendLine("- ${it.text}") }
    }

    fun build(s: Review.SessionInput, r: Review.Result, liftOnly: Boolean = false): String = buildString {
        if (liftOnly) appendLine("This is a review of ONE exercise, often mid-workout. Talk only about this exercise, not the rest of the session.")
        appendLine("Workout: ${s.title}" + when {
            s.deload -> " (deload week)"
            s.blockWeek != null -> " (training block week ${s.blockWeek})"
            else -> ""
        })
        appendLine("Units: ${s.unit}. Effort: ${if (s.useRir) "reps in reserve (RIR)" else "RPE"}.")
        s.note.clip()?.let { appendLine("Session note: \"$it\"") }
        r.overall.forEach { appendLine("Overall finding: ${it.text}") }
        appendLine()
        for (ex in r.exercises) {
            val input = s.exercises.firstOrNull { it.name == ex.name }
            appendLine("Exercise: ${ex.name}")
            input?.target?.let { appendLine("  Planned: ${targetText(it, s.useRir)}") }
            appendLine("  Logged: ${ex.summary}")
            input?.feel?.takeIf { it in 1..FEELS.size }?.let { appendLine("  Rated: ${FEELS[it - 1]}") }
            input?.note.clip()?.let { appendLine("  Athlete's note: \"$it\"") }
            input?.previous?.firstOrNull()?.note.clip()?.let { appendLine("  Note from last time: \"$it\"") }
            if (ex.findings.isNotEmpty()) {
                appendLine("  Rule-based findings:")
                ex.findings.forEach { appendLine("  - ${it.text}") }
            }
            ex.nextTime?.let { appendLine("  Next time: $it") }
            appendLine()
        }
        appendLine("Reply in exactly this format:")
        appendLine("$SUMMARY_HEADER 2 to 4 sentences on how ${if (liftOnly) "this lift" else "the session"} went and the single most important thing for next time.")
        appendLine("$MISSED_HEADER one line per point, each starting with \"- \", for anything in the athlete's notes that the")
        appendLine("rule-based findings above do not already cover. If there is nothing, write \"- Nothing extra.\"")
    }

    /** Splits the reply; tolerant of the model adding bullets, bold markers or skipping a header. */
    fun parse(reply: String, listHeader: String = MISSED_HEADER): Parts {
        val text = reply.replace("**", "").trim()
        val at = text.indexOf(listHeader, ignoreCase = true)
        val summaryPart = (if (at >= 0) text.substring(0, at) else text)
            .replace(Regex("^\\s*$SUMMARY_HEADER", RegexOption.IGNORE_CASE), "")
            .trim()
        val ch = text.indexOf(PlanChanges.CHANGES_HEADER, ignoreCase = true).takeIf { it > at && at >= 0 } ?: -1
        val changes = if (ch < 0) emptyList() else text.substring(ch + PlanChanges.CHANGES_HEADER.length).lines().filter { "|" in it }
        val missed = if (at < 0) emptyList() else text.substring(at + listHeader.length, if (ch < 0) text.length else ch)
            .lines()
            .map { it.trim().removePrefix("-").removePrefix("•").removePrefix("*").trim() }
            .filter { it.isNotEmpty() && !it.startsWith("Nothing extra", ignoreCase = true) && !it.startsWith("Nothing to change", ignoreCase = true) }
        return Parts(summaryPart, missed, changes)
    }

    private fun targetText(t: Target, useRir: Boolean): String {
        val reps = if (t.repMin == t.repMax) "${t.repMin}" else "${t.repMin}–${t.repMax}"
        val effort = t.rir?.let { if (useRir) " at ${num(it)} RIR" else " at RPE ${num(10 - it)}" } ?: ""
        return "${t.sets} sets of $reps$effort"
    }

    private fun num(d: Double) = if (d % 1.0 == 0.0) d.toInt().toString() else d.toString()

    private fun String?.clip(): String? =
        this?.trim()?.takeIf { it.isNotEmpty() }?.let { if (it.length > NOTE_LIMIT) it.take(NOTE_LIMIT) + "…" else it }
}
