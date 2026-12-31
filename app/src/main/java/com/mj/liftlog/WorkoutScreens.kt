@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.mj.liftlog

import androidx.compose.material3.CardDefaults
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.PlayArrow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

val WEEKDAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

@Composable
fun TrainScreen(store: Store, openWorkout: (Long) -> Unit, openPlan: () -> Unit, openReview: (Long) -> Unit) {
    val db = store.db
    val active = remember(store.version) { db.activeWorkoutId() }
    if (active != null) {
        WorkoutEditor(store, active, isActive = true, onDeleted = {}, openReview = openReview)
        return
    }
    val recent = remember(store.version) { db.workouts().take(5) }
    val plan = remember(store.version) { db.planDays() }
    val today = LocalDate.now()
    val todayDow = today.dayOfWeek.value
    val weekStart = today.with(DayOfWeek.MONDAY).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val done = remember(store.version, weekStart) { db.planDaysDoneSince(weekStart) }
    val todayPlan = plan.firstOrNull { it.weekday == todayDow }
    val next = plan.firstOrNull { it.weekday > todayDow && it.id !in done } ?: plan.firstOrNull()
    var choosing by remember { mutableStateOf(false) }
    val week = Block.current(today)
    val start = { day: PlanDay -> db.startPlanned(day, week); store.changed() }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (plan.isNotEmpty()) {
            item { WeekStrip(plan, done, todayDow) }
            if (week != null) item { BlockLine(week) }
        }
        item {
            when {
                plan.isEmpty() -> Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No weekly plan yet", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Set your training days once and each session is ready to start from here.")
                        Button(onClick = openPlan) { Text("Set up my week") }
                    }
                }
                todayPlan != null && todayPlan.id !in done ->
                    PlanDayCard("Today · ${WEEKDAYS[todayDow - 1]}", todayPlan, week) {
                        Button(onClick = { start(todayPlan) }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Start ${todayPlan.name}", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                next != null -> {
                    val heading = if (todayPlan != null) "Done today ✓  Next up · ${WEEKDAYS[next.weekday - 1]}"
                    else "Rest day  ·  Next up · ${WEEKDAYS[next.weekday - 1]}"
                    PlanDayCard(heading, next, week) {
                        OutlinedButton(onClick = { start(next) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Start ${next.name} now")
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (plan.isNotEmpty()) {
                    OutlinedButton(onClick = { choosing = true }, modifier = Modifier.weight(1f)) { Text("Other session") }
                }
                OutlinedButton(onClick = { db.startWorkout(); store.changed() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Empty workout")
                }
            }
        }
        if (recent.isNotEmpty()) {
            item { Text("Recent", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
        }
        items(recent, key = { it.id }) { w -> WorkoutSummaryCard(w) { openWorkout(w.id) } }
    }

    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("Start which session?") },
            text = {
                Column {
                    plan.forEach { day ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { choosing = false; start(day) }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(day.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    WEEKDAYS[day.weekday - 1],
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (day.id in done) {
                                Text("done this week", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            } else if (day.weekday < todayDow) {
                                Text("missed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
        )
    }
}

/** Mon–Sun with a mark for each planned session: filled when done, ringed for today. */
@Composable
private fun WeekStrip(plan: List<PlanDay>, done: Set<Long>, todayDow: Int) {
    val byDay = plan.associateBy { it.weekday }
    val planned = plan.size
    val doneCount = plan.count { it.id in done }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (d in 1..7) {
                val day = byDay[d]
                val isToday = d == todayDow
                val isDone = day != null && day.id in done
                val accent = MaterialTheme.colorScheme.primary
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        WEEKDAYS[d - 1].take(3),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (isToday) accent else muted,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .then(
                                when {
                                    isDone -> Modifier.background(accent)
                                    day == null -> Modifier
                                    isToday -> Modifier.border(2.dp, accent, CircleShape)
                                    d < todayDow -> Modifier.border(1.dp, muted.copy(alpha = 0.4f), CircleShape)
                                    else -> Modifier.border(1.dp, muted, CircleShape)
                                }
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            isDone -> Icon(
                                Icons.Filled.Check, contentDescription = "done",
                                tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp),
                            )
                            day == null -> Text("·", color = muted)
                            else -> Text(
                                day.name.take(1).uppercase(),
                                fontWeight = FontWeight.Bold,
                                color = if (d < todayDow && !isToday) muted.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        day?.name ?: "rest",
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Text(
            "$doneCount of $planned sessions done this week",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

/** "Block week 2 of 5 · main lifts @7.5" or the deload notice, under the week strip. */
@Composable
private fun BlockLine(w: Block.Week) {
    val text = if (w.deload) {
        "Deload week (${w.number} of ${w.of}): half the sets, lighter, easy effort"
    } else {
        val main = effortLabel(10 - (2.0 + w.rirOffset).coerceIn(0.0, 5.0))
        val acc = effortLabel(10 - (1.0 + w.rirOffset).coerceIn(0.0, 5.0))
        "Block week ${w.number} of ${w.of} · main lifts $main, accessories $acc"
    }
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth(),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

/** A planned session: heading, each exercise with its prescription, and an action below. */
@Composable
private fun PlanDayCard(heading: String, day: PlanDay, week: Block.Week?, action: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(heading, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(day.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            day.items.forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.exerciseName, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        Block.adjust(item.target, week).let { t ->
                            "${t.sets} × " + if (t.repMin == t.repMax) "${t.repMin}" else "${t.repMin}–${t.repMax}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (day.items.isEmpty()) {
                Text("No exercises yet: add some in the Plan tab.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}

@Composable
fun WorkoutSummaryCard(w: WorkoutSummary, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (w.title.isNotBlank()) {
                Text(w.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Fmt.date(w.startedAt),
                    fontWeight = if (w.title.isBlank()) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                )
                if (w.finishedAt == null) {
                    val stale = System.currentTimeMillis() - w.startedAt > 12 * 3_600_000L
                    Text(
                        if (stale) "not finished" else "in progress",
                        color = if (stale) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                } else {
                    Fmt.workoutLength(w.startedAt, w.finishedAt, w.lastSetAt, w.firstSetAt)?.let {
                        Text(it, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Text(
                w.exercises.ifEmpty { "No exercises" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${w.workingSets} working sets", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                if (w.hasAi) {
                    Text("AI take saved", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** A finished workout's saved AI coach take, at the top of the workout in History. */
@Composable
private fun SavedAiCard(saved: Db.SavedAi, onOpenReview: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("AI coach take", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(Fmt.date(saved.createdAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(saved.parts.summary, style = MaterialTheme.typography.bodyLarge)
            if (saved.parts.missed.isNotEmpty()) {
                Text("From your notes", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                saved.parts.missed.forEach { line ->
                    Row {
                        Text("•", fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                        Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
            }
            TextButton(onClick = onOpenReview) { Text("Full review") }
        }
    }
}

@Composable
fun WorkoutEditor(
    store: Store,
    workoutId: Long,
    isActive: Boolean,
    onDeleted: () -> Unit,
    openReview: (Long) -> Unit,
) {
    val db = store.db
    val workout = remember(store.version, workoutId) { db.workout(workoutId) } ?: return
    val entries = remember(store.version, workoutId) { db.entries(workoutId) }
    val savedAi = remember(store.version, workoutId, isActive) { if (isActive) null else db.aiReview(workoutId) }
    var picking by remember { mutableStateOf(false) }
    var confirmFinish by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (isActive) {
        // Keep the screen awake mid-session so the rest timer and log stay up between sets.
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isActive && System.currentTimeMillis() - workout.startedAt > 12 * 3_600_000L) {
            item(key = "stale") {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "This workout was started ${Fmt.dateTime(workout.startedAt)} and never finished.",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                db.finishWorkout(workoutId, db.lastSetAt(workoutId) ?: workout.startedAt)
                                store.changed()
                            }) { Text("Finish it") }
                            TextButton(onClick = { confirmDelete = true }) { Text("Discard") }
                        }
                    }
                }
            }
        }
        item(key = "header") { WorkoutHeader(store, workout) }
        if (savedAi != null) item(key = "ai") { SavedAiCard(savedAi) { openReview(workoutId) } }
        items(entries, key = { it.id }) { e -> ExerciseCard(store, e, workout.startedAt, workout.deload) }
        item(key = "add") {
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add exercise")
            }
        }
        item(key = "end") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { openReview(workoutId) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(if (isActive) "Review so far" else "Review this workout")
                }
                if (isActive) {
                    Button(onClick = { confirmFinish = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Finish workout")
                    }
                }
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (isActive) "Discard workout" else "Delete workout", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (picking) {
        val all = remember(store.version) { db.exercises() }
        ExercisePicker(all, onDismiss = { picking = false }) { name ->
            db.addEntry(workoutId, db.addExercise(name))
            picking = false
            store.changed()
        }
    }
    if (confirmFinish) {
        ConfirmDialog(
            "Finish workout?", "It moves to History, where you can still edit it.", "Finish",
            onConfirm = { db.finishWorkout(workoutId); RestTimer.cancel(); store.changed(); openReview(workoutId) },
            onDismiss = { confirmFinish = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            if (isActive) "Discard workout?" else "Delete workout?",
            "This removes every set logged in it. It can't be undone.", "Delete",
            onConfirm = {
                if (isActive) RestTimer.cancel()
                db.deleteWorkout(workoutId)
                store.changed()
                onDeleted()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun WorkoutHeader(store: Store, w: Workout) {
    var note by remember(w.id) { mutableStateOf(w.note) }
    var bw by remember(w.id) { mutableStateOf(w.bodyweight?.let(Calc::fmt) ?: "") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (w.title.isNotBlank()) {
            Text(w.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Text(
            Fmt.dateTime(w.startedAt) + when {
                w.deload -> "  ·  Deload week"
                w.blockWeek != null -> "  ·  Block week ${w.blockWeek}"
                else -> ""
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = bw,
                onValueChange = { raw ->
                    val v = raw.replace(',', '.')
                    if (v.all { it.isDigit() || it == '.' }) {
                        bw = v
                        store.db.updateWorkout(w.id, note, v.toDoubleOrNull())
                    }
                },
                label = { Text("Bodyweight") },
                suffix = { Text(Prefs.unit) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(140.dp),
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it; store.db.updateWorkout(w.id, it, bw.toDoubleOrNull()) },
                label = { Text("Session notes") },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun ExerciseCard(store: Store, entry: Entry, startedAt: Long, deload: Boolean) {
    val db = store.db
    val ctx = LocalContext.current
    val view = LocalView.current
    val focus = LocalFocusManager.current
    val unit = Prefs.unit
    val sets = remember(store.version, entry.id) { db.sets(entry.id) }
    val last = remember(store.version, entry.exerciseId, startedAt) { db.lastTime(entry.exerciseId, startedAt) }
    val prs = remember(store.version, entry.exerciseId, unit) { Calc.prs(db.history(entry.exerciseId), unit) }
    val kind = entry.kind
    val target = entry.target
    // The coach compares against the last normal session: a deload isn't a fair baseline.
    val baseline = remember(store.version, entry.exerciseId, startedAt) {
        db.lastTime(entry.exerciseId, startedAt, skipDeload = true)
    }
    // How pain went last time: faded after the first sets → a reminder; still there at the end → no added weight.
    val lastPain = remember(last) { last?.let { Notes.pain(it.note, it.sets) } }
    val suggestion = remember(entry.id, baseline, last, unit) {
        (blockStartSuggestion(entry, last, startedAt, unit, deload) ?: target?.let { Calc.suggest(it, baseline, kind, unit, deload) })
            ?.let { Calc.holdForPain(it, lastPain, last, unit) }
    }

    // New-set inputs start from the last set logged here, else the coach's suggestion,
    // else last session's first working set.
    fun shown(v: Double) = if (v == 0.0 && kind == Kind.BODYWEIGHT) "" else Calc.fmt(v)
    val logged = sets.lastOrNull()
    val prior = last?.sets?.firstOrNull { !it.warmup }
    // The next set, adjusted from the effort of the last working set logged here.
    val next = remember(sets, target, unit, Prefs.useRir, deload) { Calc.nextSet(target, sets, kind, unit, Prefs.useRir, deload) }
    // Suggested warm-up, one entry per set, toward the coach's weight (or last time's top set,
    // or, for a lift with no history, the working weight typed in today).
    val historyWork = suggestion?.weight
        ?: last?.sets?.filter { !it.warmup }?.maxOfOrNull { Calc.convert(it.weight, it.unit, unit) }
    val typedWork = WarmBase.typed[entry.id]
    val warmPlan = remember(entry.id, historyWork, typedWork, suggestion, last, unit, Prefs.bar, Prefs.plates, lastPain) {
        val work = historyWork ?: typedWork
        val workReps = suggestion?.reps ?: target?.repMin ?: last?.sets?.firstOrNull { !it.warmup }?.reps ?: 5
        Calc.warmups(work, workReps, kind, unit, Prefs.bar, Prefs.plates, entry.exerciseName,
            extraEasy = lastPain?.course == Notes.PainCourse.WARMED_OUT)
            .flatMap { ws -> List(ws.sets) { ws } }
    }
    // Opening the card mid-warm-up (say, after the app restarted): carry on with the next warm-up set.
    val pendingWarm = warmPlan.getOrNull(sets.count { it.warmup })
        ?.takeIf { sets.isNotEmpty() && sets.none { !it.warmup } }
    var weight by remember(entry.id) {
        mutableStateOf(
            pendingWarm?.weight?.let(::shown)
                ?: next?.weight?.let(::shown)
                ?: logged?.let { shown(Calc.convert(it.weight, it.unit, unit)) }
                ?: suggestion?.weight?.let(::shown)
                ?: prior?.takeIf { suggestion == null }?.let { shown(Calc.convert(it.weight, it.unit, unit)) }
                ?: ""
        )
    }
    var reps by remember(entry.id) {
        mutableStateOf((pendingWarm?.reps ?: next?.reps ?: logged?.reps ?: suggestion?.reps ?: prior?.reps)?.toString() ?: "")
    }
    var rpe by remember(entry.id) { mutableStateOf<Double?>(null) }
    // Whatever barbell weight gets lined up here (not just what the card opens with) is what the
    // Plates tab opens on.
    if (kind == Kind.BARBELL) {
        var opened by remember(entry.id) { mutableStateOf(false) }
        LaunchedEffect(weight) {
            if (opened) weight.toDoubleOrNull()?.let { PlateHint.set(it, unit, entry.exerciseName) }
            opened = true
        }
    }
    var warmup by remember(entry.id) { mutableStateOf(pendingWarm != null) }
    // No history to aim at: the weight typed before any set is logged is today's working weight.
    val canWarm = Calc.getsWarmup(kind, entry.exerciseName)
    if (canWarm && historyWork == null) {
        LaunchedEffect(weight, warmup, sets.isEmpty()) {
            if (!warmup && sets.isEmpty()) {
                val w = weight.toDoubleOrNull()
                if (w == null || w <= 0) WarmBase.typed.remove(entry.id) else WarmBase.typed[entry.id] = w
            }
        }
    }
    var setNote by remember(entry.id) { mutableStateOf("") }
    var feel by remember(entry.id) { mutableIntStateOf(entry.feel) }
    var note by remember(entry.id) { mutableStateOf(entry.note) }
    var editing by remember { mutableStateOf<LiftSet?>(null) }
    var menu by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf(false) }
    // Once every planned set is done the card folds down to its sets and rating; "Extra set" opens it again.
    var extra by remember(entry.id) { mutableStateOf(false) }
    // The set just logged: highlights its row and turns the button into a confirmation for 2 s.
    var justLogged by remember { mutableStateOf<Pair<Long, String>?>(null) }
    LaunchedEffect(justLogged) {
        if (justLogged != null) {
            delay(2000)
            justLogged = null
        }
    }

    val w = weight.toDoubleOrNull() ?: if (kind == Kind.BODYWEIGHT && weight.isBlank()) 0.0 else null
    val r = reps.toIntOrNull()
    val canLog = w != null && r != null && r > 0
    val workingDone = sets.count { !it.warmup }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.exerciseName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (target != null) {
                    val complete = workingDone >= target.sets
                    Text(
                        if (complete) "✓ $workingDone/${target.sets}" else "$workingDone/${target.sets} sets",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (complete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Remove from workout") },
                            onClick = { menu = false; confirmRemove = true },
                        )
                    }
                }
            }

            val compact = target != null && workingDone >= target.sets && !extra && justLogged == null
            if (!compact) {
                if (lastPain != null) PainBox(lastPain)
                if (target != null && suggestion != null) CoachBox(target, suggestion, unit)
                if (last != null) LastTimeLine(last, unit)
                if (warmPlan.isEmpty() && canWarm && historyWork == null && sets.isEmpty()) {
                    Text(
                        "Type today's working weight below and a suggested warm-up appears here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (warmPlan.isNotEmpty() && workingDone == 0) {
                    WarmupRow(warmPlan, sets.count { it.warmup }, kind, unit, lastPain, typed = historyWork == null) { ws ->
                        weight = shown(ws.weight)
                        reps = ws.reps.toString()
                        rpe = null
                        warmup = true
                    }
                }
            }

            var working = 0
            sets.forEach { s ->
                val label = if (s.warmup) "W" else (++working).toString()
                SetRow(
                    label, s, unit, highlight = s.id == justLogged?.first,
                    pr = when (s.id) {
                        in prs.e1rmIds -> "e1RM PR"
                        in prs.repIds -> "${s.reps}RM PR"
                        else -> null
                    },
                ) { editing = s }
            }

            if (compact) {
                TextButton(onClick = { extra = true }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Extra set")
                }
            } else {
                if (next != null) NextSetBox(next, unit)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        weight, { weight = it }, weightLabel(kind), Calc.increment(kind, unit), decimal = true,
                        modifier = Modifier.weight(1.25f), suffix = unit,
                    )
                    NumberField(reps, { reps = it }, "Reps", 1.0, decimal = false, modifier = Modifier.weight(1f))
                }
                EffortPicker(rpe) { rpe = it }
                val bar = if (kind == Kind.BARBELL) Prefs.bar else 0.0
                if ((kind == Kind.BARBELL || kind.plateLoaded) && w != null && w > bar) {
                    val sides = if (kind == Kind.PLATES_ONE) 1 else 2
                    val p = Calc.plates(w, bar, Prefs.plates, sides)
                    Text(
                        (if (sides == 1) "Load: " else "Per side: ") + Calc.plateText(p.perSide) +
                            if (p.leftover > 0) "  (${Calc.fmt(p.leftover)} short)" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = setNote,
                    onValueChange = { setNote = it },
                    label = { Text("Note for this set (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { warmup = !warmup }.padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = warmup, onCheckedChange = { warmup = it })
                        Text("Warm-up")
                    }
                    Spacer(Modifier.weight(1f))
                    val confirmed = justLogged
                    Button(
                        enabled = canLog || confirmed != null,
                        colors = if (confirmed != null) {
                            ButtonDefaults.buttonColors(containerColor = Good, contentColor = OnGood)
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        onClick = {
                            if (confirmed != null || !canLog) return@Button
                            val id = db.addSet(entry.id, w!!, unit, r!!, rpe, warmup, setNote)
                            if (!warmup && Prefs.autoTimer) {
                                RestTimer.start(ctx, target?.rest ?: Prefs.restSeconds,
                                    RestTimer.Owner(entry.id, entry.exerciseId, entry.exerciseName))
                            }
                            justLogged = id to if (warmup) "Warm-up logged" else "Set ${workingDone + 1} logged"
                            view.performHapticFeedback(
                                if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
                            )
                            focus.clearFocus()
                            // Fresh inputs for the next set: adjusted from this set's effort (before the first
                            // working set, the coach's numbers), no RPE, not a warm-up, no note.
                            val now = db.sets(entry.id)
                            val nx = Calc.nextSet(target, now, kind, unit, Prefs.useRir, deload)
                            // Mid warm-up: line up the next warm-up set. Otherwise the working set.
                            val nextWarm = warmPlan.getOrNull(now.count { it.warmup })
                                ?.takeIf { warmup && now.none { !it.warmup } }
                            weight = (nextWarm?.weight ?: nx?.weight ?: suggestion?.weight)?.let(::shown) ?: shown(w)
                        if (kind == Kind.BARBELL) weight.toDoubleOrNull()?.let { PlateHint.set(it, unit, entry.exerciseName) }
                            reps = (nextWarm?.reps ?: nx?.reps ?: suggestion?.reps ?: r).toString()
                            rpe = null
                            warmup = nextWarm != null
                            setNote = ""
                            store.changed()
                        },
                    ) {
                        if (confirmed != null) {
                            Icon(Icons.Filled.Check, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(confirmed.second)
                        } else {
                            Text("Log set")
                        }
                    }
                }

            }
            HorizontalDivider()
            Text("How did it feel?", style = MaterialTheme.typography.labelLarge)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FEELS.forEachIndexed { i, label ->
                    FilterChip(
                        selected = feel == i + 1,
                        onClick = {
                            feel = if (feel == i + 1) 0 else i + 1
                            db.updateEntry(entry.id, feel, note)
                        },
                        label = { Text(label) },
                    )
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it; db.updateEntry(entry.id, feel, it) },
                label = { Text("Overall notes for this lift: form, pain, cues…") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (sets.isNotEmpty()) {
                OutlinedButton(onClick = { focus.clearFocus(); reviewing = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Review this lift")
                }
            }
        }
    }

    if (reviewing) {
        ModalBottomSheet(
            onDismissRequest = { reviewing = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            LiftReview(store, entry.workoutId, entry.exerciseName)
        }
    }

    editing?.let { s ->
        EditSetDialog(
            s, unit, kind,
            onSave = { nw, nr, nrpe, nwarm, nnote ->
                db.updateSet(s.id, nw, unit, nr, nrpe, nwarm, nnote)
                editing = null
                store.changed()
            },
            onDelete = { db.deleteSet(s.id); editing = null; store.changed() },
            onDismiss = { editing = null },
        )
    }
    if (confirmRemove) {
        ConfirmDialog(
            "Remove ${entry.exerciseName}?",
            if (sets.isEmpty()) "It has no sets yet." else "Its ${sets.size} logged sets will be deleted.",
            "Remove",
            onConfirm = { db.deleteEntry(entry.id); store.changed() },
            onDismiss = { confirmRemove = false },
        )
    }
}

fun weightLabel(kind: Kind) = when (kind) {
    Kind.DUMBBELL -> "Each DB"
    Kind.PLATES_TWO, Kind.PLATES_ONE -> "Plates"
    Kind.BODYWEIGHT -> "Added"
    else -> "Weight"
}

/**
 * A lift's first session of a new block (its first run through, before the deload): the week 1
 * start worked out from recent training when the block began. Null once the lift has been done
 * in the block, or when there's no setup for it; the coach's usual call applies then.
 */
private fun blockStartSuggestion(entry: Entry, last: LastTime?, startedAt: Long, unit: String, deload: Boolean): Suggestion? {
    val target = entry.target ?: return null
    if (deload || !Prefs.blockEnabled) return null
    val plan = Prefs.blockPlan() ?: return null
    if (startedAt < plan.created || (last != null && last.date >= plan.created)) return null
    fun monday(ms: Long) = Block.thisMonday(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate())
    if (ChronoUnit.WEEKS.between(monday(plan.created), monday(startedAt)) >= Prefs.blockWeeks) return null
    val start = plan.lifts[entry.exerciseId] ?: return null
    val why = "Block start: ${start.why}"
    if (start.bodyweight) return Suggestion(0.0, (target.repMin + target.repMax) / 2, why)
    val e1 = Calc.convert(start.e1rm ?: return null, start.unit, unit)
    return BlockStart.prescribe(e1, target, entry.kind, unit, why)
}

/** The suggested warm-up as tappable sets: done ones are ticked, tapping fills the inputs. */
@Composable
private fun WarmupRow(plan: List<Calc.WarmSet>, done: Int, kind: Kind, unit: String, pain: Notes.Pain?, typed: Boolean = false, onPick: (Calc.WarmSet) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "Suggested warm-up · ${plan.size} sets",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            plan.forEachIndexed { i, ws ->
                val load = when {
                    ws.weight == 0.0 -> "Empty"
                    kind == Kind.BARBELL && ws.weight == Prefs.bar -> "Bar"
                    else -> Calc.fmt(ws.weight)
                }
                FilterChip(
                    selected = i < done,
                    onClick = { onPick(ws) },
                    label = { Text("$load × ${ws.reps}") },
                    leadingIcon = if (i < done) ({ Icon(Icons.Filled.Check, contentDescription = "Done", modifier = Modifier.size(16.dp)) }) else null,
                )
            }
        }
        Text(
            (if (typed) "Built from the working weight you typed. " else "") +
            "Tap a set to fill it in. About a minute's rest between; reps drop as the weight climbs, " +
                "so the work sets get your energy." +
                (pain?.takeIf { it.course == Notes.PainCourse.WARMED_OUT }?.bodyPart?.let { " One extra light set for the $it." } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Working weights typed in for lifts with no history, so their warm-up survives leaving the screen. */
object WarmBase {
    val typed = androidx.compose.runtime.mutableStateMapOf<Long, Double>()
}

/** A heads-up about pain noted last session of this lift. */
@Composable
private fun PainBox(p: Notes.Pain) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF3A2E10))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("⚠", color = PrGold, style = MaterialTheme.typography.titleMedium)
        Text(p.nextSession, color = Color(0xFFFFE6A8), style = MaterialTheme.typography.bodyMedium)
    }
}

/** What to load for the next set, and why, from the effort of the last one. */
@Composable
private fun NextSetBox(s: Suggestion, unit: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            "Next set: ${if (s.weight == null || s.weight == 0.0) "BW" else Calc.fmt(s.weight) + " $unit"} × ${s.reps}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(s.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Today's prescription and the coach's call for this exercise. */
@Composable
private fun CoachBox(target: Target, s: Suggestion, unit: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            "Target  " + Calc.targetText(target),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        if (s.weight != null) {
            Text(
                "Today: ${if (s.weight == 0.0) "BW" else Calc.fmt(s.weight) + " $unit"} × ${s.reps}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Text(s.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun LastTimeLine(last: LastTime, unit: String) {
    val working = last.sets.filter { !it.warmup }.ifEmpty { last.sets }
    val feel = if (last.feel in 1..FEELS.size) " · felt ${FEELS[last.feel - 1].lowercase()}" else ""
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(8.dp)
    ) {
        Text(
            "Last time (${Fmt.shortDate(last.date)})$feel",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(working.joinToString(",  ") { Fmt.set(it, unit) }, style = MaterialTheme.typography.bodyMedium)
        if (last.note.isNotBlank()) {
            Text(
                "“${last.note.trim()}”",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SetRow(label: String, s: LiftSet, unit: String, highlight: Boolean, pr: String?, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val bg by animateColorAsState(if (highlight) Good.copy(alpha = 0.22f) else Color.Transparent, label = "logged")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.width(28.dp),
            fontWeight = FontWeight.Bold,
            color = if (s.warmup) muted else MaterialTheme.colorScheme.primary,
        )
        Text(
            "${Fmt.weight(s, unit)} × ${s.reps}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (s.warmup) muted else MaterialTheme.colorScheme.onSurface,
        )
        effortLabel(s.rpe)?.let { Text("  $it", color = muted) }
        Spacer(Modifier.weight(1f))
        if (pr != null) {
            Text(
                "★ $pr",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.tertiary)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        if (!s.warmup && s.weight > 0) {
            Text(
                "e1RM ${Calc.e1rm(s, unit).roundToInt()}",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
        }
    }
    if (s.note.isNotBlank()) {
        Text(
            "“${s.note}”",
            style = MaterialTheme.typography.bodySmall,
            color = muted,
            modifier = Modifier.padding(start = 28.dp),
        )
    }
    }
}

@Composable
private fun EditSetDialog(
    s: LiftSet,
    unit: String,
    kind: Kind,
    onSave: (Double, Int, Double?, Boolean, String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val bw = kind == Kind.BODYWEIGHT
    var w by remember { mutableStateOf(if (bw && s.weight == 0.0) "" else Calc.fmt(Calc.convert(s.weight, s.unit, unit))) }
    var r by remember { mutableStateOf(s.reps.toString()) }
    var rpe by remember { mutableStateOf(s.rpe) }
    var warm by remember { mutableStateOf(s.warmup) }
    var n by remember { mutableStateOf(s.note) }
    val ww = w.toDoubleOrNull() ?: if (bw && w.isBlank()) 0.0 else null
    val rr = r.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit set") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(
                    w, { w = it }, weightLabel(kind), Calc.increment(kind, unit), decimal = true,
                    modifier = Modifier.fillMaxWidth(), suffix = unit,
                )
                NumberField(r, { r = it }, "Reps", 1.0, decimal = false, modifier = Modifier.fillMaxWidth())
                EffortPicker(rpe) { rpe = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = warm, onCheckedChange = { warm = it })
                    Text("Warm-up")
                }
                OutlinedTextField(
                    value = n,
                    onValueChange = { n = it },
                    label = { Text("Note for this set") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = ww != null && rr != null && rr > 0,
                onClick = { onSave(ww!!, rr!!, rpe, warm, n) },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
fun ExercisePicker(all: List<Exercise>, onDismiss: () -> Unit, title: String = "Add exercise", onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val shown = all.filter { it.name.contains(q, ignoreCase = true) }
    val exact = all.any { it.name.equals(q, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search or create") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (q.isNotEmpty() && !exact) {
                        item {
                            Text(
                                "+ Create “$q”",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth().clickable { onPick(q) }.padding(vertical = 12.dp),
                            )
                        }
                    }
                    items(shown, key = { it.id }) { ex ->
                        Text(
                            ex.name,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.fillMaxWidth().clickable { onPick(ex.name) }.padding(vertical = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
