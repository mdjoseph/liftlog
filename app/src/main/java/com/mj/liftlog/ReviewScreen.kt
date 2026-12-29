package com.mj.liftlog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** The rule-based review of one workout: headline, stats, then each exercise's findings. */
@Composable
fun ReviewScreen(store: Store, workoutId: Long) {
    val unit = Prefs.unit
    val useRir = Prefs.useRir
    val input = remember(store.version, workoutId, unit, useRir) { Review.load(store.db, workoutId, unit, useRir) }
    val result = remember(input) { input?.let(Review::analyze) }
    if (input == null || result == null) {
        EmptyState("That workout no longer exists.")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "head") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(result.headline, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth()) {
                        result.stats.forEach { (label, value) ->
                            Column(Modifier.weight(1f)) {
                                Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (result.overall.isNotEmpty()) {
                        HorizontalDivider()
                        result.overall.forEach { FindingRow(it) }
                    }
                }
            }
        }
        item(key = "ai") {
            // A finished workout keeps its AI take, so History shows the same advice later.
            // Mid-workout ("so far") takes aren't kept: the finished review replaces them.
            val finished = input.finishedAt != null
            val saved = remember(store.version, workoutId) { if (finished) store.db.aiReview(workoutId) else null }
            AiCard(
                task = remember(input, result) { AiPrompt.workoutTask(input, result) },
                intro = "A plain-language summary of this review, plus anything in your notes the rules missed.",
                listTitle = "From your notes",
                saved = saved,
                onResult = { parts ->
                    if (finished) {
                        store.db.saveAiReview(workoutId, parts)
                        store.changed()
                    }
                },
            )
        }
        items(result.exercises, key = { it.name }) { ex -> ExerciseReviewCard(ex) }
        item(key = "how") {
            Text(
                "Everything outside the AI coach card follows fixed rules, so the same log always gets the same review. It checks sets and " +
                    "reps against your plan, effort against the target, rep drop-off and rest between sets, PRs, " +
                    "and how you compare with last time. Notes are scanned for pain, form problems, bar speed, " +
                    "energy and missed reps (\"no pain\" and \"pain free\" are understood).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun ExerciseReviewCard(ex: Review.ExerciseReview) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(ex.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(ex.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ex.findings.isEmpty()) FindingRow(Review.Finding(Review.Level.GOOD, "Nothing to flag on this lift."))
            ex.findings.forEach { FindingRow(it) }
            ex.nextTime?.let {
                HorizontalDivider()
                Text("Next time", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(it, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** One lift's review on its own, for mid-workout: shown in a sheet over the workout. */
@Composable
fun LiftReview(store: Store, workoutId: Long, liftName: String) {
    val unit = Prefs.unit
    val useRir = Prefs.useRir
    val pair = remember(store.version, workoutId, liftName, unit, useRir) {
        Review.load(store.db, workoutId, unit, useRir)?.let { Review.liftOnly(it, liftName) }
    }
    if (pair == null) {
        EmptyState("Log a set first.")
        return
    }
    val (input, result) = pair
    LazyColumn(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "title") {
            Text(
                "Review: $liftName",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        result.exercises.forEach { ex -> item(key = "ex") { ExerciseReviewCard(ex) } }
        item(key = "ai") {
            AiCard(
                task = remember(input, result) { AiPrompt.workoutTask(input, result, liftOnly = true) },
                intro = "A plain-language take on this lift, plus anything in your notes the rules missed.",
                listTitle = "From your notes",
            )
        }
        item(key = "how") {
            Text(
                "Just this lift: sets and reps against the plan, effort against the target, rep drop-off, rest, PRs, " +
                    "last time, and your notes for it. The full workout review is on the Finish screen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
fun FindingRow(f: Review.Finding) {
    val (mark, color) = when (f.level) {
        Review.Level.GOOD -> "✓" to Good
        Review.Level.INFO -> "•" to MaterialTheme.colorScheme.onSurfaceVariant
        Review.Level.WARN -> "!" to WarnAmber
    }
    Row {
        Text(
            mark,
            color = color,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp),
        )
        Text(f.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** Warning marks in the review: amber reads as "look at this" without the alarm of red. */
val WarnAmber = Color(0xFFFFB04D)
