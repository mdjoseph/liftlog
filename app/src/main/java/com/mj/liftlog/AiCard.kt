package com.mj.liftlog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Gemini Nano's plain-language take, shown above the rule-based findings it was given.
 * [saved] is a take written earlier and kept with the workout: it's shown as-is (no new run),
 * with a Rewrite button. [onResult] gets only newly written takes.
 */
@Composable
fun AiCard(
    task: AiPrompt.Task,
    intro: String,
    listTitle: String,
    saved: Db.SavedAi? = null,
    onResult: (AiPrompt.Parts) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var savedAt by remember(task, saved) { mutableStateOf(saved?.createdAt) }
    var state by remember(task, saved) {
        mutableStateOf(
            saved?.let { AiCoach.State.Done(it.parts) }
                ?: AiCoach.cached(task)?.let { AiCoach.State.Done(it) }
                ?: AiCoach.State.Idle
        )
    }
    var job by remember { mutableStateOf<Job?>(null) }
    var rewriteError by remember(task, saved) { mutableStateOf<String?>(null) }
    fun start(allowDownload: Boolean, fresh: Boolean = false) {
        job?.cancel()
        savedAt = null
        rewriteError = null
        job = scope.launch {
            AiCoach.run(task, allowDownload, fresh) { st ->
                // A rewrite that can't run keeps the saved take on screen.
                val why = (st as? AiCoach.State.Unavailable)?.why ?: (st as? AiCoach.State.Failed)?.why
                if (saved != null && why != null) {
                    state = AiCoach.State.Done(saved.parts)
                    savedAt = saved.createdAt
                    rewriteError = "Couldn't rewrite it: $why"
                } else {
                    state = st
                }
            }
        }
    }
    LaunchedEffect(task, saved) {
        if (state is AiCoach.State.Idle && Prefs.aiAuto) AiCoach.run(task, allowDownload = false) { state = it }
    }
    LaunchedEffect(state) {
        val done = state as? AiCoach.State.Done ?: return@LaunchedEffect
        if (savedAt == null) onResult(done.parts)
    }
    // Phones without on-device AI just don't show the card after the first check.
    if (state is AiCoach.State.Unavailable && !Prefs.aiAuto) return

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("AI coach", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("on-device", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when (val st = state) {
                AiCoach.State.Idle -> {
                    Text(intro,
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { start(allowDownload = false) }, modifier = Modifier.fillMaxWidth()) { Text("Write AI take") }
                }
                AiCoach.State.Checking, AiCoach.State.Writing -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(if (st == AiCoach.State.Writing) "Writing…" else "Checking the on-device model…")
                }
                is AiCoach.State.Unavailable -> Text(st.why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AiCoach.State.NeedsDownload -> {
                    Text("Google's on-device model needs a one-time download first. Wi-Fi recommended; it's shared with other apps that use it.",
                        style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { start(allowDownload = true) }, modifier = Modifier.fillMaxWidth()) { Text("Download and write summary") }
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
                    Text("Couldn't write the summary: ${st.why}", style = MaterialTheme.typography.bodyMedium, color = WarnAmber)
                    OutlinedButton(onClick = { start(allowDownload = false) }, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                }
                is AiCoach.State.Done -> {
                    Text(st.parts.summary, style = MaterialTheme.typography.bodyLarge)
                    if (st.parts.missed.isNotEmpty()) {
                        Text(listTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        st.parts.missed.forEach { line ->
                            Row {
                                Text("•", fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(22.dp))
                                Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    Text("Written on your phone by Gemini Nano; nothing leaves the device. AI can get things wrong: " +
                        "everything else on this page comes from the rules.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    rewriteError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = WarnAmber) }
                    savedAt?.let { at ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Saved ${Fmt.dateTime(at)}", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            TextButton(onClick = { start(allowDownload = false, fresh = true) }) { Text("Rewrite") }
                        }
                    }
                }
            }
        }
    }
}

