package com.mj.liftlog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Ask the on-device AI about the weekly plan in your own words ("where can I fit more arm work?").
 * It reads the whole plan and the rule-based review; any concrete changes it suggests are checked
 * against the plan and offered as a tick-and-apply list, with Undo.
 * The conversation lasts while the app is open.
 */
object AskCoach {
    class Exchange(val question: String) {
        var state by mutableStateOf<AiCoach.State>(AiCoach.State.Checking)
        var parsed by mutableStateOf<PlanChanges.Parsed?>(null)
        var applied by mutableStateOf(false)
        val checked = mutableStateListOf<String>()
        val answer get() = (state as? AiCoach.State.Done)?.parts
    }

    val history = mutableStateListOf<Exchange>()
    /** Outlives the screen, so leaving mid-answer doesn't lose it. */
    private val scope = MainScope()

    val busy get() = history.any { it.state == AiCoach.State.Checking || it.state == AiCoach.State.Writing || it.state is AiCoach.State.Downloading }

    fun ask(store: Store, question: String) {
        val q = question.trim()
        if (q.isEmpty() || busy) return
        val earlier = history.mapNotNull { e -> e.answer?.let { AiPrompt.Turn(e.question, it.summary) } }
        val ex = Exchange(q)
        history += ex
        run(store, ex, earlier, allowDownload = false)
    }

    fun retry(store: Store, ex: Exchange, allowDownload: Boolean) {
        val before = history.takeWhile { it !== ex }.mapNotNull { e -> e.answer?.let { AiPrompt.Turn(e.question, it.summary) } }
        run(store, ex, before, allowDownload)
    }

    private fun run(store: Store, ex: Exchange, earlier: List<AiPrompt.Turn>, allowDownload: Boolean) {
        val days = store.db.planDays()
        val useRir = Prefs.useRir
        val blockOn = Prefs.blockEnabled
        val weeks = Prefs.blockWeeks
        val peak = if (blockOn) (1 until weeks).minOf { Block.week(it, weeks).rirOffset } else null
        val have = Prefs.gear
        val r = PlanReview.analyze(days, useRir, peak, have)
        val task = AiPrompt.askTask(ex.question, days, r, blockOn, have, earlier)
        val known = store.db.exercises().associate { it.name.lowercase() to it.kind }
        ex.state = AiCoach.State.Checking
        scope.launch {
            AiCoach.run(task, allowDownload) { st ->
                if (st is AiCoach.State.Done) ex.parsed = PlanChanges.fromAi(st.parts.changes, days, known, useRir, have)
                ex.state = st
            }
        }
    }
}

private val EXAMPLES = listOf(
    "Where can I fit in more arm work?",
    "My Saturday is short. What should I add?",
    "How can I get more upper back work?",
    "Is my weekly volume too high for a meet prep?",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskCoachScreen(store: Store) {
    var text by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val history = AskCoach.history
    LaunchedEffect(history.size) { if (history.isNotEmpty()) list.animateScrollToItem(history.size) }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = list,
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Ask about your plan in your own words. The coach reads your whole week, your sets per muscle and " +
                            "the plan review, and anything concrete it suggests shows up as changes you can tick and apply.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (history.isEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            EXAMPLES.forEach { q -> SuggestionChip(onClick = { text = q }, label = { Text(q) }) }
                        }
                    }
                }
            }
            items(history, key = { System.identityHashCode(it) }) { ex -> ExchangeCard(store, ex) }
            if (history.isNotEmpty()) {
                item(key = "clear") {
                    TextButton(onClick = { history.clear() }, enabled = !AskCoach.busy) { Text("Start over") }
                }
            }
        }
        Surface(tonalElevation = 3.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(if (history.isEmpty()) "Ask the coach…" else "Ask a follow-up…") },
                    maxLines = 4,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { AskCoach.ask(store, text); text = "" },
                    enabled = text.isNotBlank() && !AskCoach.busy,
                ) { Text("Ask") }
            }
        }
    }
}

@Composable
private fun ExchangeCard(store: Store, ex: AskCoach.Exchange) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(0.15f))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(0.85f, fill = false),
            ) {
                Text(ex.question, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(12.dp))
            }
        }
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (val st = ex.state) {
                    AiCoach.State.Idle, AiCoach.State.Checking, AiCoach.State.Writing -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(if (st == AiCoach.State.Writing) "Thinking it over…" else "Checking the on-device model…")
                    }
                    is AiCoach.State.Unavailable -> Text(
                        "This phone doesn't offer Google's on-device AI (AICore), so the coach can't answer questions here. " +
                            "\"Review my plan\" still works.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AiCoach.State.NeedsDownload -> {
                        Text("Google's on-device model needs a one-time download first. Wi-Fi recommended; it's shared with other apps that use it.")
                        Button(onClick = { AskCoach.retry(store, ex, allowDownload = true) }, modifier = Modifier.fillMaxWidth()) { Text("Download and answer") }
                    }
                    is AiCoach.State.Downloading -> {
                        Text(if (st.total > 0) "Downloading model… ${st.done * 100 / st.total}%" else "Downloading model…")
                        if (st.total > 0) {
                            LinearProgressIndicator(progress = { (st.done.toFloat() / st.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                    is AiCoach.State.Failed -> {
                        Text("Couldn't answer: ${st.why}", color = WarnAmber)
                        TextButton(onClick = { AskCoach.retry(store, ex, allowDownload = false) }) { Text("Try again") }
                    }
                    is AiCoach.State.Done -> {
                        Text(st.parts.summary, style = MaterialTheme.typography.bodyLarge)
                        if (st.parts.missed.isNotEmpty()) {
                            st.parts.missed.forEach { line ->
                                Row {
                                    Text("•", fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                                    Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        Text(
                            "Written on your phone by Gemini Nano; nothing leaves the device. AI can get things wrong.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        val parsed = ex.parsed
        if (parsed != null && (parsed.changes.isNotEmpty() || parsed.rejected.isNotEmpty())) {
            ApplyCard(
                changes = parsed.changes,
                checked = ex.checked,
                rejected = parsed.rejected.size,
                applied = if (ex.applied && PlanUndo.available(store)) PlanUndo.count else null,
                onApply = {
                    PlanUndo.apply(store, parsed.changes.filter { it.key in ex.checked })
                    AskCoach.history.forEach { it.applied = false }
                    ex.applied = true
                },
                onUndo = { PlanUndo.undo(store) },
                adviceWhere = "the answer above",
            )
        }
    }
}
