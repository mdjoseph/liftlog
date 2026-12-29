@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mj.liftlog

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

// ---------- History ----------

@Composable
fun HistoryScreen(store: Store, open: (Long) -> Unit) {
    val list = remember(store.version) { store.db.workouts() }
    if (list.isEmpty()) {
        EmptyState("No workouts yet. Start one from the Train tab.")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(list, key = { it.id }) { w -> WorkoutSummaryCard(w) { open(w.id) } }
    }
}

// ---------- Progress & PRs ----------

@Composable
fun ProgressScreen(store: Store) {
    val db = store.db
    val unit = Prefs.unit
    val exercises = remember(store.version) { db.exercisesWithSets() }
    if (exercises.isEmpty()) {
        EmptyState("Log some working sets and your PRs and e1RM trends show up here.")
        return
    }
    var selectedId by remember {
        mutableStateOf(exercises.firstOrNull { it.name.equals("Squat", true) }?.id ?: exercises.first().id)
    }
    val selected = exercises.firstOrNull { it.id == selectedId } ?: exercises.first()
    val stats = remember(store.version, selected.id, unit) { Calc.stats(db.history(selected.id), unit) }
    val bigThree = remember(store.version, unit) {
        listOf("Squat", "Bench Press", "Deadlift").map { name ->
            name to (db.exerciseIdByName(name)?.let { Calc.stats(db.history(it), unit).bestE1rm } ?: 0.0)
        }
    }
    var menu by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (bigThree.any { it.second > 0 }) {
            item { TotalCard(bigThree, unit) }
        }
        item {
            Box {
                OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selected.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose exercise")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    exercises.forEach { ex ->
                        DropdownMenuItem(text = { Text(ex.name) }, onClick = { selectedId = ex.id; menu = false })
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Best estimated 1RM", style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "${stats.bestE1rm.roundToInt()}",
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(" $unit", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    if (stats.bestE1rmDate > 0) {
                        Text(
                            "set on ${Fmt.date(stats.bestE1rmDate)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("e1RM by session ($unit)", style = MaterialTheme.typography.titleMedium)
                    TrendChart(stats.trend, unit)
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Rep maxes", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Heaviest weight moved for at least that many reps",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    stats.repMaxes.forEach { rm ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${rm.reps}RM", fontWeight = FontWeight.Bold, modifier = Modifier.width(56.dp))
                            Text("${Calc.fmt(rm.weight)} $unit", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(
                                Fmt.shortDate(rm.date),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        val events = stats.prs.events.asReversed().take(20)
        if (events.isNotEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("PR log", style = MaterialTheme.typography.titleMedium)
                        events.forEach { ev ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    Fmt.shortDate(ev.date),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(56.dp),
                                )
                                Text(Fmt.set(ev.set, unit), modifier = Modifier.weight(1f))
                                Text("★ ${ev.kind}", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TotalCard(lifts: List<Pair<String, Double>>, unit: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val complete = lifts.all { it.second > 0 }
            Text(
                if (complete) "Estimated total" else "Estimated total (needs all three lifts)",
                style = MaterialTheme.typography.labelLarge,
            )
            if (complete) {
                Text(
                    "${lifts.sumOf { it.second }.roundToInt()} $unit",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                lifts.forEach { (name, v) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            name.substringBefore(' '),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(if (v > 0) "${v.roundToInt()}" else "–", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
    }
}

/**
 * Single-series line of each session's best e1RM. Tap or drag across it to read any session;
 * the readout above shows the latest session by default.
 */
@Composable
private fun TrendChart(points: List<TrendPoint>, unit: String) {
    if (points.size < 2) {
        Text(
            "Log this lift in at least two sessions to see a trend.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    var selected by remember(points) { mutableStateOf(points.lastIndex) }
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val minV = points.minOf { it.e1rm }
    val maxV = points.maxOf { it.e1rm }
    // Pad the range so a flat line still sits mid-chart.
    val span = (maxV - minV).coerceAtLeast(maxV * 0.05).coerceAtLeast(1.0)
    val lo = minV - span * 0.1
    val hi = maxV + span * 0.1
    val t0 = points.first().date
    val tSpan = (points.last().date - t0).coerceAtLeast(1).toDouble()

    val sel = points[selected.coerceIn(0, points.lastIndex)]
    Row(verticalAlignment = Alignment.Bottom) {
        Text("${sel.e1rm.roundToInt()} $unit", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text(Fmt.date(sel.date), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(bottom = 3.dp))
    }

    Row {
        Column(
            Modifier.height(180.dp).padding(end = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            Text("${hi.roundToInt()}", style = MaterialTheme.typography.labelSmall, color = muted)
            Text("${((hi + lo) / 2).roundToInt()}", style = MaterialTheme.typography.labelSmall, color = muted)
            Text("${lo.roundToInt()}", style = MaterialTheme.typography.labelSmall, color = muted)
        }
        Canvas(
            Modifier
                .weight(1f)
                .height(180.dp)
                .pointerInput(points) {
                    detectTapGestures { pos -> selected = nearest(points, pos.x, size.width.toFloat(), t0, tSpan) }
                }
                .pointerInput(points) {
                    detectHorizontalDragGestures { change, _ ->
                        selected = nearest(points, change.position.x, size.width.toFloat(), t0, tSpan)
                    }
                }
        ) {
            val inset = 6.dp.toPx()
            val w = size.width - inset * 2
            val h = size.height
            fun x(t: Long) = inset + ((t - t0) / tSpan * w).toFloat()
            fun y(v: Double) = ((1 - (v - lo) / (hi - lo)) * h).toFloat()

            // Recessive grid at top, middle and bottom, lined up with the axis labels.
            listOf(0f, h / 2, h).forEach { gy ->
                drawLine(grid, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1.dp.toPx())
            }
            // Crosshair on the selected session.
            val sx = x(sel.date)
            drawLine(
                muted.copy(alpha = 0.6f), Offset(sx, 0f), Offset(sx, h),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
            )

            val path = Path()
            points.forEachIndexed { i, p ->
                if (i == 0) path.moveTo(x(p.date), y(p.e1rm)) else path.lineTo(x(p.date), y(p.e1rm))
            }
            drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Markers with a surface ring so they separate from the line.
            if (points.size <= 40) {
                points.forEach { p ->
                    val c = Offset(x(p.date), y(p.e1rm))
                    drawCircle(surface, radius = 5.dp.toPx(), center = c)
                    drawCircle(line, radius = 3.5.dp.toPx(), center = c)
                }
            }
            val sc = Offset(sx, y(sel.e1rm))
            drawCircle(surface, radius = 7.dp.toPx(), center = sc)
            drawCircle(line, radius = 5.dp.toPx(), center = sc)
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 36.dp)) {
        Text(Fmt.shortDate(points.first().date), style = MaterialTheme.typography.labelSmall, color = muted)
        Spacer(Modifier.weight(1f))
        Text(Fmt.shortDate(points.last().date), style = MaterialTheme.typography.labelSmall, color = muted)
    }
}

private fun nearest(points: List<TrendPoint>, px: Float, width: Float, t0: Long, tSpan: Double): Int {
    val t = t0 + (px / width).coerceIn(0f, 1f) * tSpan
    return points.indices.minByOrNull { abs(points[it].date - t) } ?: 0
}

// ---------- Plate calculator ----------

/**
 * The barbell weight last lined up in a workout (typed, stepped, tapped or filled in after a set),
 * so the Plates tab opens on it. Kept for 3 hours; in-memory only.
 */
object PlateHint {
    private var weight: Double? = null
    private var unit = "lb"
    var exercise: String = ""
        private set
    private var at = 0L

    fun set(w: Double, unit: String, exercise: String) {
        if (w <= 0) return
        weight = w; this.unit = unit; this.exercise = exercise; at = System.currentTimeMillis()
    }

    fun get(unit: String): Double? {
        val w = weight ?: return null
        if (System.currentTimeMillis() - at > 3 * 3_600_000L) return null
        return Calc.roundTo(Calc.convert(w, this.unit, unit), if (unit == "kg") 0.5 else 1.0)
    }
}

private val PlateColors = listOf(
    Color(0xFFD83A34), Color(0xFF2F6FD6), Color(0xFFE8C21F), Color(0xFF3E9E4E),
    Color(0xFFEDEDED), Color(0xFF3A3A3A), Color(0xFFA8A8A8), Color(0xFF6E6E6E),
)

@Composable
fun PlatesScreen() {
    val unit = Prefs.unit
    val hint = remember(unit) { PlateHint.get(unit) }
    var target by remember(unit) { mutableStateOf(hint?.let { Calc.fmt(it) } ?: "") }
    var bar by remember(unit) { mutableStateOf(Calc.fmt(Prefs.bar)) }
    val t = target.toDoubleOrNull()
    val b = bar.toDoubleOrNull() ?: Prefs.bar
    val available = Prefs.plates.sortedDescending()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        NumberField(target, { target = it }, "Target weight ($unit)", Prefs.step, decimal = true, modifier = Modifier.fillMaxWidth())
        if (hint != null && target == Calc.fmt(hint)) {
            Text(
                "Your next ${PlateHint.exercise} set, from the workout.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        NumberField(bar, { bar = it }, "Bar ($unit)", Prefs.step, decimal = true, modifier = Modifier.fillMaxWidth())

        if (t != null) {
            if (t < b) {
                Text("That's lighter than the bar.", color = MaterialTheme.colorScheme.error)
            } else {
                val res = Calc.plates(t, b, available)
                Text("Per side", style = MaterialTheme.typography.titleMedium)
                BarbellView(res.perSide, available)
                if (res.perSide.isEmpty()) {
                    Text("Just the bar.")
                } else {
                    Text(
                        Calc.plateText(res.perSide),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (res.leftover > 0) {
                    Text(
                        "Can't load exactly with your plates: ${Calc.fmt(t - res.leftover)} $unit on the bar, " +
                            "${Calc.fmt(res.leftover)} short.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                HorizontalDivider()
                Text("Percentages of ${Calc.fmt(t)}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Rounded to the nearest ${Calc.fmt(Prefs.step)} $unit",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                (50..100 step 5).reversed().forEach { pct ->
                    val v = Calc.roundTo(t * pct / 100.0, Prefs.step)
                    val ps = Calc.plates(v, b, available).perSide
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$pct%", modifier = Modifier.width(52.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Calc.fmt(v), fontWeight = FontWeight.Bold, modifier = Modifier.width(72.dp))
                        Text(
                            if (ps.isEmpty()) "bar" else Calc.plateText(ps),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BarbellView(perSide: List<Double>, available: List<Double>) {
    val biggest = available.maxOrNull() ?: 1.0
    val sleeve = MaterialTheme.colorScheme.outline
    Row(
        Modifier.horizontalScroll(rememberScrollState()).height(150.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(36.dp).height(12.dp).background(sleeve))
        Box(Modifier.width(8.dp).height(28.dp).background(sleeve))
        perSide.forEach { p ->
            val h: Dp = (36 + 110 * (p / biggest).pow(0.6)).dp
            val color = PlateColors.getOrElse(available.indexOf(p)) { PlateColors.last() }
            Box(
                Modifier
                    .padding(horizontal = 1.dp)
                    .width(if (p >= biggest * 0.3) 20.dp else 13.dp)
                    .height(h)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color)
                    .border(1.dp, Color.Black.copy(alpha = 0.4f), RoundedCornerShape(4.dp)),
            )
        }
        Box(Modifier.width(40.dp).height(12.dp).background(sleeve))
    }
}

// ---------- Settings ----------

@Composable
fun SettingsScreen(store: Store) {
    val ctx = LocalContext.current
    var bar by remember(Prefs.unit) { mutableStateOf(Calc.fmt(Prefs.bar)) }
    var plates by remember(Prefs.unit) { mutableStateOf(Prefs.platesText) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Section("Units") {
            Segmented(listOf("lb", "kg"), Prefs.unit) { Prefs.updateUnit(it) }
            Hint("Sets keep the unit they were logged in; everything is converted for display.")
        }
        Section("Effort scale") {
            Segmented(listOf("RPE", "RIR"), if (Prefs.useRir) "RIR" else "RPE") { Prefs.updateUseRir(it == "RIR") }
            Hint("RPE 8 = 2 reps in reserve. Switching only changes how effort is shown and picked.")
        }
        Section("Rest timer") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Start after each working set", modifier = Modifier.weight(1f))
                Switch(checked = Prefs.autoTimer, onCheckedChange = { Prefs.updateAutoTimer(it) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(60, 90, 120, 180, 240, 300, 420).forEach { s ->
                    FilterChip(
                        selected = Prefs.restSeconds == s,
                        onClick = { Prefs.updateRestSeconds(s) },
                        label = { Text(Fmt.clock(s.toLong())) },
                    )
                }
            }
        }
        Section("Bar & plates (${Prefs.unit})") {
            NumberField(
                bar,
                { bar = it; it.toDoubleOrNull()?.let(Prefs::updateBar) },
                "Bar weight", Prefs.step, decimal = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = plates,
                onValueChange = { plates = it; Prefs.updatePlates(it) },
                label = { Text("Plates you have (comma-separated)") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Section("Equipment you have") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Alternatives.Gear.entries.forEach { g ->
                    val on = g in Prefs.gear
                    FilterChip(
                        selected = on,
                        onClick = { Prefs.updateGear(if (on) Prefs.gear - g else Prefs.gear + g) },
                        label = { Text(g.label) },
                    )
                }
            }
            Hint(
                "Similar-exercise swaps in the plan editor, and the plan review's suggestions, only use what's ticked. " +
                    "Bodyweight moves are always included."
            )
        }
        Section("Data") {
            Button(onClick = { exportCsv(ctx, store.db) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Export all sets as CSV")
            }
            Hint("Opens the share sheet: save it to Drive, email it, or open it in Sheets.")
        }
        Section("AI coach") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Write the AI summary when a review opens", modifier = Modifier.weight(1f))
                Switch(checked = Prefs.aiAuto, onCheckedChange = { Prefs.updateAiAuto(it) })
            }
            Hint(
                "Uses Google's Gemini Nano, which runs on the phone itself: your notes never leave the device. " +
                    "When this is off, the review shows a button instead. The rule-based review always runs."
            )
        }
        Section("Updates") {
            Text("LiftLog ${Updater.versionName(ctx)}")
            OutlinedButton(
                onClick = { Updater.check(ctx, userAsked = true) },
                enabled = Updater.busy == null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(Updater.busy ?: "Check for updates") }
            Updater.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Hint(
                "New versions come from GitHub, over Wi-Fi or mobile data. They download when you open the app and " +
                    "install when you leave it, never during a workout."
            )
        }
        Section("How e1RM is estimated") {
            Hint(
                "Epley formula, counting reps left in the tank: 3 reps at RPE 8 is treated as 5 reps " +
                    "to failure. Singles with no RPE count as the weight itself. Warm-ups never count toward PRs."
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Segmented(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, opt ->
            SegmentedButton(
                selected = opt == selected,
                onClick = { onSelect(opt) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
            ) { Text(opt) }
        }
    }
}

private fun exportCsv(ctx: Context, db: Db) {
    val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
    val file = File(dir, "liftlog-${LocalDate.now()}.csv")
    file.writeText(db.exportCsv())
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "LiftLog export")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Export workouts"))
}
