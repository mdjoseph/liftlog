@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.mj.liftlog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The week at a glance: tap a day to edit it. */
@Composable
fun PlanScreen(store: Store, openReview: () -> Unit, openAsk: () -> Unit = {}, openDay: (Int) -> Unit) {
    val all = remember(store.version) { store.db.planDays() }
    val plan = remember(all) { all.associateBy { it.weekday } }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "block") { BlockCard(store) }
        item(key = "review") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = openReview, modifier = Modifier.weight(1f)) { Text("Review my plan") }
                OutlinedButton(onClick = openAsk, modifier = Modifier.weight(1f)) { Text("Ask the coach") }
            }
        }
        if (PlanUndo.available(store)) {
            item(key = "undo") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "✓ Applied ${PlanUndo.count} change${if (PlanUndo.count == 1) "" else "s"} from the review.",
                        color = Good,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { PlanUndo.undo(store) }) { Text("Undo") }
                }
            }
        }
        item {
            Text(
                "Each session starts with these exercises and targets. The coach suggests weights from your last session.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        for (weekday in 1..7) {
            val day = plan[weekday]
            item(key = weekday) {
                Card(onClick = { openDay(weekday) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                WEEKDAYS[weekday - 1],
                                style = MaterialTheme.typography.labelLarge,
                                color = if (day != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(96.dp),
                            )
                            Text(
                                day?.name ?: "Rest",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (day != null) FontWeight.Bold else FontWeight.Normal,
                                color = if (day != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val linked = day?.let { d -> all.filter { it.link != null && it.link == d.link && it.id != d.id } }.orEmpty()
                        if (linked.isNotEmpty()) {
                            Text(
                                "Same workout as " + linked.joinToString(", ") { WEEKDAYS[it.weekday - 1].take(3) },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 96.dp),
                            )
                        }
                        if (day != null && day.items.isNotEmpty()) {
                            Text(
                                day.items.joinToString(", ") { it.exerciseName },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 96.dp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Training-block settings: on/off, length, and what each week asks for. */
@Composable
private fun BlockCard(store: Store) {
    val current = Block.current()
    var starting by remember { mutableStateOf(false) }
    var showWeeks by remember { mutableStateOf(false) }
    if (starting) BlockStartDialog(store) { starting = false }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Training block", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            current == null -> "Off: every week uses the plan as written"
                            current.deload -> "Deload week (${current.number} of ${current.of})"
                            else -> "Week ${current.number} of ${current.of}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (current != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = Prefs.blockEnabled,
                    onCheckedChange = { on -> if (on) starting = true else Prefs.updateBlockEnabled(false) },
                )
            }
            if (current == null) {
                Text(
                    "Turn it on to build effort week by week, then deload so you recover and come back stronger.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            // This week's ask up front; the whole block and its length behind a toggle.
            val now = current
            Text(
                if (now.deload) "This week: deload. Half the sets, ~90% weight, easy."
                else "This week: main lifts ${effortLabel(10 - (2.0 + now.rirOffset).coerceIn(0.0, 5.0))}, " +
                    "accessories ${effortLabel(10 - (1.0 + now.rirOffset).coerceIn(0.0, 5.0))}",
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = { showWeeks = !showWeeks }, contentPadding = PaddingValues(0.dp)) {
                Text(if (showWeeks) "Hide the block" else "Show all ${current.of} weeks and block length")
            }
            if (showWeeks) {
                Text("Block length, deload included", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(4, 5, 6).forEach { n ->
                        FilterChip(
                            selected = Prefs.blockWeeks == n,
                            onClick = { Prefs.updateBlockWeeks(n) },
                            label = { Text("$n weeks") },
                        )
                    }
                }
                for (n in 1..current.of) {
                    val wk = Block.week(n, current.of)
                    val isNow = n == current.number
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Week $n",
                            fontWeight = if (isNow) FontWeight.Bold else FontWeight.Normal,
                            color = if (isNow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.width(72.dp),
                        )
                        Text(
                            if (wk.deload) {
                                "Deload: half the sets, ~90% weight, easy"
                            } else {
                                "Main lifts ${effortLabel(10 - (2.0 + wk.rirOffset).coerceIn(0.0, 5.0))}, " +
                                    "accessories ${effortLabel(10 - (1.0 + wk.rirOffset).coerceIn(0.0, 5.0))}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isNow) FontWeight.Bold else FontWeight.Normal,
                            color = if (isNow) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    "Shown for lifts planned at @8 (main) and @9 (accessories); each lift shifts from its own target. " +
                        "After the deload a new block starts by itself.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (current.number != 1) {
                OutlinedButton(
                    onClick = { starting = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Restart at week 1 this week") }
            }
        }
    }
}

/**
 * Starting a block: looks at recent sessions and time off, shows week 1's starting weight for
 * each lift in the plan, and starts the block (week 1 = this week) on confirm.
 */
@Composable
private fun BlockStartDialog(store: Store, onDone: () -> Unit) {
    val db = store.db
    val unit = Prefs.unit
    var weeks by remember { mutableStateOf(Prefs.blockWeeks) }
    val now = remember { System.currentTimeMillis() }
    val inputs = remember(store.version) {
        db.planDays().flatMap { it.items }.distinctBy { it.exerciseId }.map { item ->
            BlockStart.LiftInput(
                item.exerciseId, item.exerciseName, item.kind, item.target,
                db.recentSessions(item.exerciseId, now, 3, skipDeload = true),
                db.lastTime(item.exerciseId, now)?.date,
            )
        }
    }
    val lastWorkout = remember(store.version) { db.workouts().firstOrNull { it.workingSets > 0 }?.startedAt }
    val result = remember(inputs, weeks, unit, Prefs.useRir) {
        BlockStart.analyze(inputs, lastWorkout, now, Block.week(1, weeks), unit, Prefs.useRir)
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Start a training block") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(4, 5, 6).forEach { n ->
                        FilterChip(selected = weeks == n, onClick = { weeks = n }, label = { Text("$n weeks") })
                    }
                }
                val w1 = Block.week(1, weeks)
                Text(
                    "Week 1 is this week: main lifts ${effortLabel(10 - (2.0 + w1.rirOffset).coerceIn(0.0, 5.0))}, " +
                        "accessories ${effortLabel(10 - (1.0 + w1.rirOffset).coerceIn(0.0, 5.0))}. ${result.summary}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (result.lifts.isEmpty()) {
                    Text("Your plan has no exercises yet.", style = MaterialTheme.typography.bodySmall)
                }
                result.lifts.forEach { l ->
                    val p = l.preview
                    val t1 = inputs.first { it.exerciseId == l.exerciseId }.target.let { Block.adjust(it, w1) }
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(l.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(
                                when {
                                    p.weight == null -> "${p.reps} reps"
                                    p.weight == 0.0 -> "BW × ${p.reps}"
                                    else -> "${Calc.fmt(p.weight)} $unit × ${p.reps}"
                                } + (t1.rir?.let { " " + effortLabel(10 - it) } ?: ""),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(l.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "Each lift's first session of the block starts here; after that the coach builds from what you log.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                Prefs.updateBlockWeeks(weeks)
                Prefs.updateBlockStart(Block.thisMonday().toEpochDay())
                Prefs.saveBlockPlan(System.currentTimeMillis(), unit, result.lifts)
                Prefs.updateBlockEnabled(true)
                store.changed()
                onDone()
            }) { Text("Start block") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

/** One weekday: its session name and exercises, or a rest day. */
@Composable
fun PlanDayEditor(store: Store, weekday: Int, onDone: () -> Unit) {
    val db = store.db
    val day = remember(store.version, weekday) { db.planDay(weekday) }
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PlanItem?>(null) }
    var confirmRest by remember { mutableStateOf(false) }
    var askLink by remember { mutableStateOf<Int?>(null) }
    var askUnlink by remember { mutableStateOf<PlanDay?>(null) }

    if (day == null) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))
            Text("${WEEKDAYS[weekday - 1]} is a rest day", style = MaterialTheme.typography.titleLarge)
            Button(onClick = { db.createPlanDay(weekday, "Workout"); store.changed() }) {
                Text("Plan a session for ${WEEKDAYS[weekday - 1]}")
            }
        }
        return
    }

    var name by remember(day.id) { mutableStateOf(day.name) }
    val allDays = remember(store.version) { db.planDays() }
    val linked = remember(allDays, day) { db.linkedDays(day, allDays) }
    /** Edits to this day also go to the days it's linked with. */
    fun changed() {
        db.syncLinkedDays(day.id)
        store.changed()
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "name") {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    if (it.isNotBlank()) db.renamePlanDay(day.id, it.trim())
                },
                label = { Text("Session name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "link") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Same workout on", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..7).filter { it != weekday }.forEach { wd ->
                        val other = linked.firstOrNull { it.weekday == wd }
                        FilterChip(
                            selected = other != null,
                            onClick = { if (other != null) askUnlink = other else askLink = wd },
                            label = { Text(WEEKDAYS[wd - 1].take(3)) },
                        )
                    }
                }
                Text(
                    if (linked.isEmpty()) "Repeat this workout on other days. Edits here then update them too."
                    else "Changes here also update " + linked.joinToString(", ") { WEEKDAYS[it.weekday - 1] } + ".",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (linked.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
            }
        }
        itemsIndexed(day.items, key = { _, it -> it.id }) { i, item ->
            Card(onClick = { editing = item }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.exerciseName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            Calc.targetText(item.target) + " · " + item.kind.label.lowercase(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { db.movePlanItem(day, i, -1); changed() }, enabled = i > 0) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
                    }
                    IconButton(onClick = { db.movePlanItem(day, i, 1); changed() }, enabled = i < day.items.lastIndex) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
                    }
                }
            }
        }
        item(key = "add") {
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add exercise")
            }
        }
        item(key = "rest") {
            TextButton(onClick = { confirmRest = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Make ${WEEKDAYS[weekday - 1]} a rest day", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (picking) {
        val all = remember(store.version) { db.exercises() }
        ExercisePicker(all, onDismiss = { picking = false }) { picked ->
            val id = db.addExercise(picked)
            db.addPlanItem(day.id, id, defaultTarget(db.exercises().firstOrNull { it.id == id }?.kind ?: Kind.BARBELL))
            picking = false
            changed()
        }
    }
    editing?.let { item ->
        // Other workouts (not linked to this one) that also have this exercise.
        val linkedIds = linked.map { it.id }.toSet()
        val elsewhere = allDays
            .filter { it.id != day.id && it.id !in linkedIds && it.items.any { i -> i.exerciseId == item.exerciseId } }
            .distinctBy { it.link ?: -it.id }
        PlanItemDialog(
            item,
            others = day.items.filter { it.id != item.id }.map { it.exerciseName },
            allExercises = { db.exercises() },
            elsewhere = elsewhere.map { it.id to "${WEEKDAYS[it.weekday - 1]} (${it.name})" },
            onSave = { t, kind, swapTo, alsoDays ->
                db.updatePlanItem(item.id, t)
                db.updateExerciseOnDays(item.exerciseId, t, alsoDays)
                if (swapTo != null && !swapTo.equals(item.exerciseName, ignoreCase = true)) {
                    db.swapPlanItem(item.id, swapTo, kind)
                    db.swapExerciseOnDays(item.exerciseId, swapTo, kind, alsoDays)
                    db.exerciseIdByName(swapTo)?.let { db.setExerciseKind(it, kind) }
                } else {
                    db.setExerciseKind(item.exerciseId, kind)
                }
                editing = null
                changed()
            },
            onRemove = { db.deletePlanItem(item.id); editing = null; changed() },
            onDismiss = { editing = null },
        )
    }
    askLink?.let { wd ->
        val there = allDays.firstOrNull { it.weekday == wd }
        val dayName = WEEKDAYS[wd - 1]
        if (there == null) {
            // A rest day: nothing to lose, so just do it.
            LaunchedEffect(wd) {
                db.linkDayTo(day, wd)
                askLink = null
                store.changed()
            }
        } else {
            ConfirmDialog(
                "Replace $dayName's ${there.name}?",
                "$dayName becomes ${day.name}, with the same ${day.items.size} exercises, and stays in step with " +
                    "${WEEKDAYS[weekday - 1]}. Past $dayName workouts stay in History.",
                "Replace",
                onConfirm = { db.linkDayTo(day, wd); askLink = null; store.changed() },
                onDismiss = { askLink = null },
            )
        }
    }
    askUnlink?.let { other ->
        val dayName = WEEKDAYS[other.weekday - 1]
        AlertDialog(
            onDismissRequest = { askUnlink = null },
            title = { Text("$dayName: ${other.name}") },
            text = { Text("Keep $dayName as its own copy (later edits stay separate), or make it a rest day?") },
            confirmButton = {
                TextButton(onClick = { db.unlinkDay(other.id); askUnlink = null; store.changed() }) { Text("Keep separate copy") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { db.deletePlanDay(other.id); askUnlink = null; store.changed() }) {
                        Text("Rest day", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { askUnlink = null }) { Text("Cancel") }
                }
            },
        )
    }
    if (confirmRest) {
        ConfirmDialog(
            "Make it a rest day?",
            "${day.name} and its ${day.items.size} exercises come off ${WEEKDAYS[weekday - 1]}." +
                (if (linked.isNotEmpty()) " " + linked.joinToString(", ") { WEEKDAYS[it.weekday - 1] } + " keep it." else "") +
                " Past workouts stay in History.",
            "Make rest day",
            onConfirm = { db.deletePlanDay(day.id); store.changed(); onDone() },
            onDismiss = { confirmRest = false },
        )
    }
}

@Composable
private fun PlanItemDialog(
    item: PlanItem,
    others: List<String>,
    allExercises: () -> List<Exercise>,
    elsewhere: List<Pair<Long, String>>,
    onSave: (Target, Kind, String?, Set<Long>) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var swapTo by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    val t = item.target
    var sets by remember { mutableStateOf(t.sets.toString()) }
    var min by remember { mutableStateOf(t.repMin.toString()) }
    var max by remember { mutableStateOf(t.repMax.toString()) }
    var rir by remember { mutableStateOf(t.rir) }
    var rest by remember { mutableStateOf(t.rest) }
    var kind by remember { mutableStateOf(item.kind) }
    var alsoDays by remember { mutableStateOf(elsewhere.map { it.first }.toSet()) }
    val s = sets.toIntOrNull()
    val lo = min.toIntOrNull()
    val hi = max.toIntOrNull()
    val valid = s != null && s > 0 && lo != null && lo > 0 && hi != null && hi >= lo

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(swapTo ?: item.exerciseName) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SwapSection(
                    current = item.exerciseName,
                    others = others,
                    selected = swapTo,
                    onSelect = { name, k ->
                        swapTo = name
                        kind = if (name == null) item.kind else k ?: kind
                    },
                    onSearch = { searching = true },
                )
                HorizontalDivider()
                NumberField(sets, { sets = it }, "Sets", 1.0, decimal = false, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(min, { min = it }, "Reps from", 1.0, decimal = false, modifier = Modifier.weight(1f))
                    NumberField(max, { max = it }, "to", 1.0, decimal = false, modifier = Modifier.weight(1f))
                }
                if (lo != null && hi != null && hi < lo) {
                    Text("The top of the range must be at least the bottom.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Text("Target effort", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(4.0, 3.0, 2.0, 1.0, 0.0).forEach { v ->
                        FilterChip(
                            selected = rir == v,
                            onClick = { rir = if (rir == v) null else v },
                            label = { Text(if (Prefs.useRir) "${Calc.fmt(v)} RIR" else "@${Calc.fmt(10 - v)}") },
                        )
                    }
                }

                Text("Rest between sets", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(60, 90, 120, 180, 240, 300).forEach { v ->
                        FilterChip(
                            selected = rest == v,
                            onClick = { rest = if (rest == v) null else v },
                            label = { Text(Fmt.clock(v.toLong())) },
                        )
                    }
                }

                Text("Equipment", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Kind.entries.forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) })
                    }
                }
                Text(
                    "Dumbbell weights are per dumbbell. Plate machines log the total plates loaded, not the machine. " +
                        "Bodyweight lifts log added weight, blank for none.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (elsewhere.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Also update ${item.exerciseName} on", style = MaterialTheme.typography.labelLarge)
                    elsewhere.forEach { (id, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = id in alsoDays,
                                onCheckedChange = { alsoDays = if (it) alsoDays + id else alsoDays - id },
                            )
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text(
                        "Sets, reps, effort, rest and any swap. Equipment is always shared.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onSave(Target(s!!, lo!!, hi!!, rir, rest), kind, swapTo, alsoDays) }) {
                Text(if (swapTo != null) "Save & swap" else "Save")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onRemove) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
    if (searching) {
        val all = remember { allExercises() }
        ExercisePicker(all, onDismiss = { searching = false }, title = "Swap for…") { picked ->
            swapTo = picked
            kind = all.firstOrNull { it.name.equals(picked, true) }?.kind ?: Alternatives.kindFor(picked) ?: kind
            searching = false
        }
    }
}

/** Similar exercises for this slot, ones you have the equipment for first. Tap one to swap on Save. */
@Composable
private fun SwapSection(
    current: String,
    others: List<String>,
    selected: String?,
    onSelect: (String?, Kind?) -> Unit,
    onSearch: () -> Unit,
) {
    val have = Prefs.gear
    val options = remember(current, others, have) { Alternatives.similar(current, have, others) }
    var more by remember { mutableStateOf(false) }
    val closest = options.filter { it.sameSlot && it.available }.take(5)
    val rest = options - closest.toSet()
    val missing = remember(current, have) { Alternatives.missingGear(current, null, have) }

    Text("Swap for something similar", style = MaterialTheme.typography.labelLarge)
    if (missing.isNotEmpty() && selected == null) {
        Text(
            "$current needs ${Alternatives.gearText(missing)}, which isn't ticked in Settings → Equipment.",
            style = MaterialTheme.typography.bodySmall,
            color = WarnAmber,
        )
    }
    if (selected != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Swapping $current → $selected on Save. Sets, reps and rest stay the same.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onSelect(null, null) }) { Text("Keep") }
        }
    }
    if (options.isEmpty()) {
        Text(
            "No similar exercises on file for this one. Search to pick any exercise instead.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val collapsed = closest.ifEmpty { rest.filter { it.available }.take(5) }
    (if (more) options else collapsed).forEach { o ->
        SwapRow(o, o.alt.name.equals(selected, true)) { onSelect(o.alt.name, o.alt.kind) }
    }
    Row {
        if (options.size > collapsed.size) {
            TextButton(onClick = { more = !more }) {
                Text(if (more) "Fewer" else "More options (${options.size - collapsed.size})")
            }
        }
        TextButton(onClick = onSearch) { Text("Search all…") }
    }
}

@Composable
private fun SwapRow(o: Alternatives.Option, selected: Boolean, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        enabled = o.available,
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    o.alt.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (o.available) MaterialTheme.colorScheme.onSurface else muted,
                )
                val sub = when {
                    !o.available -> "Needs ${Alternatives.gearText(o.missing)}"
                    o.alt.why.isNotEmpty() -> o.alt.why
                    !o.sameSlot -> o.alt.slot.label
                    o.alt.gear.isEmpty() -> "Bodyweight"
                    else -> Alternatives.gearText(o.alt.gear).replaceFirstChar { it.uppercase() }
                }
                Text(sub, style = MaterialTheme.typography.labelSmall, color = if (o.available) muted else WarnAmber)
            }
            if (selected) Icon(Icons.Filled.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
        }
    }
}
