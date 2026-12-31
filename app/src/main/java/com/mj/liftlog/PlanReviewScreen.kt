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
import androidx.compose.foundation.clickable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Rule-based review of the weekly plan, with the on-device AI's suggestions on top. */
@Composable
fun PlanReviewScreen(store: Store) {
    val useRir = Prefs.useRir
    val blockOn = Prefs.blockEnabled
    val weeks = Prefs.blockWeeks
    val days = remember(store.version) { store.db.planDays() }
    val peak = if (blockOn) (1 until weeks).minOf { Block.week(it, weeks).rirOffset } else null
    val have = Prefs.gear
    val r = remember(days, useRir, peak, have) { PlanReview.analyze(days, useRir, peak, have) }
    val task = remember(days, r, blockOn, have) { AiPrompt.planTask(days, r, blockOn, have) }
    val known = remember(store.version) { store.db.exercises().associate { it.name.lowercase() to it.kind } }
    val ruleChanges = remember(days, r, useRir, have) { PlanChanges.fromRules(days, r, useRir, have) }
    var aiParsed by remember(task) { mutableStateOf<PlanChanges.Parsed?>(null) }
    val changes = remember(ruleChanges, aiParsed) { PlanChanges.merge(ruleChanges, aiParsed?.changes.orEmpty()) }
    val checked = remember(changes) { mutableStateListOf<String>() }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "head") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(r.headline, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth()) {
                        r.stats.forEach { (label, value) ->
                            Column(Modifier.weight(1f)) {
                                Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (r.findings.isNotEmpty()) {
                        HorizontalDivider()
                        r.findings.forEach { FindingRow(it) }
                    }
                }
            }
        }
        if (days.any { it.items.isNotEmpty() }) {
            item(key = "ai") {
                AiCard(
                    task = task,
                    intro = "A coach-style read of your week, with a few concrete changes to consider.",
                    listTitle = "Suggested changes",
                    onResult = { parts -> aiParsed = PlanChanges.fromAi(parts.changes, days, known, useRir, have) },
                )
            }
            item(key = "apply") {
                ApplyCard(
                    changes = changes,
                    checked = checked,
                    rejected = aiParsed?.rejected?.size ?: 0,
                    applied = if (PlanUndo.available(store)) PlanUndo.count else null,
                    onApply = { PlanUndo.apply(store, changes.filter { it.key in checked }) },
                    onUndo = { PlanUndo.undo(store) },
                )
            }
        }
        if (r.muscles.isNotEmpty()) {
            item(key = "muscles") { MuscleCard(r.muscles) }
        }
        if (r.swaps.isNotEmpty()) {
            item(key = "swaps") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Exercise swaps to consider", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        r.swaps.forEach { FindingRow(it) }
                    }
                }
            }
        }
        items(r.days, key = { "day${it.weekday}" }) { d ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(d.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "  ${PlanReview.DAY_NAMES[d.weekday - 1]}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(d.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (d.findings.isEmpty()) {
                        FindingRow(Review.Finding(Review.Level.GOOD, "Sets, reps, effort and rest all look sensible."))
                    } else {
                        d.findings.forEach { FindingRow(it) }
                    }
                }
            }
        }
        item(key = "how") {
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                r.notes.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "Everything outside the AI coach card follows fixed rules: weekly sets per muscle against rough " +
                        "growth ranges (secondary work counts half a set), how often each competition lift is trained, " +
                        "push/pull balance, rep ranges, effort, rest, exercise order and rest days. These are guides, " +
                        "not laws: if something works for you, keep it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The checklist: tick suggestions, apply them to the plan in one go, undo if needed. */
@Composable
fun ApplyCard(
    changes: List<PlanChanges.Change>,
    checked: SnapshotStateList<String>,
    rejected: Int,
    applied: Int?,
    onApply: () -> Unit,
    onUndo: () -> Unit,
    adviceWhere: String = "the AI coach card",
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Apply changes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (applied != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "✓ Applied $applied change${if (applied == 1) "" else "s"} to your plan.",
                        color = Good,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onUndo) { Text("Undo") }
                }
            }
            if (changes.isEmpty()) {
                Text(
                    if (applied != null) "Nothing else to change right now." else "No changes to suggest.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "Tick the ones you want. Nothing changes until you tap Apply, and you can undo it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                changes.forEach { c ->
                    val on = c.key in checked
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { if (on) checked.remove(c.key) else checked.add(c.key) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = { if (it) checked.add(c.key) else checked.remove(c.key) })
                        Column(Modifier.weight(1f)) {
                            Text(c.label, style = MaterialTheme.typography.bodyMedium)
                            if (c.source == PlanChanges.Source.AI) {
                                Text("AI suggestion", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                Button(onClick = { onApply(); checked.clear() }, enabled = checked.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                    Text(if (checked.isEmpty()) "Apply changes" else "Apply ${checked.size} change${if (checked.size == 1) "" else "s"}")
                }
            }
            if (rejected > 0) {
                Text(
                    "$rejected AI idea${if (rejected == 1) "" else "s"} couldn't be turned into an exact change, so " +
                        "${if (rejected == 1) "it stays" else "they stay"} as advice in $adviceWhere.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MuscleCard(rows: List<PlanReview.MuscleRow>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Weekly sets per muscle", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row {
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Text("Muscle", style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.weight(1f))
                Text("Sets", style = MaterialTheme.typography.labelMedium, color = muted, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
                Text("Days", style = MaterialTheme.typography.labelMedium, color = muted, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
                Text("", modifier = Modifier.width(76.dp))
            }
            rows.forEach { m ->
                val (label, color) = when (m.status) {
                    PlanReview.Status.LOW -> "Low" to WarnAmber
                    PlanReview.Status.OK -> "OK" to Good
                    PlanReview.Status.HIGH -> "High" to MaterialTheme.colorScheme.error
                    PlanReview.Status.INFO_ONLY -> "" to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.muscle.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(PlanReview.num(m.sets), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
                    Text("${m.days}", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
                    Text(label, color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
                }
            }
            Text(
                "Rough weekly ranges for growth, in working sets: quads 8–20, hamstrings 6–20, chest 8–22, back 10–25, " +
                    "side delts 8–26, rear delts 6–26, biceps 8–26, triceps 6–18. \"Days\" counts days with at least 1.5 sets.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
