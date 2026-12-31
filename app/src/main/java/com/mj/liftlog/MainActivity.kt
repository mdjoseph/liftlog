@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.mj.liftlog

import androidx.compose.foundation.layout.FlowRow
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light icons on the dark app, whatever the phone's own theme is.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        Prefs.init(this)
        val store = Store(Db.get(this))
        setContent { LiftTheme { App(store) } }
    }

    override fun onStart() {
        super.onStart()
        Updater.foreground = true
        Updater.checkOnOpen(this)
    }

    /** Leaving the app is the quiet moment to update, unless a workout is running. */
    override fun onStop() {
        super.onStop()
        Updater.foreground = false
        if (Updater.ready && Db.get(this).activeWorkoutId() == null) Updater.install(this)
    }
}

/** Shows when an update is downloaded, or when Android wants a tap to finish installing it. */
@Composable
fun UpdateBanner() {
    val ctx = LocalContext.current
    val info = Updater.available
    val confirm = Updater.pendingConfirm
    var askPermission by remember { mutableStateOf(false) }
    if (confirm == null && !(Updater.ready && info != null)) return

    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (confirm != null) "Tap Finish to complete the update" else "LiftLog ${info?.versionName} is ready",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    Updater.busy ?: info?.notes?.takeIf { it.isNotBlank() } ?: "Installs when you leave the app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 2,
                )
            }
            TextButton(
                enabled = Updater.busy == null,
                onClick = {
                    when {
                        confirm != null -> {
                            Updater.pendingConfirm = null
                            ctx.startActivity(confirm)
                        }
                        !Updater.canInstall(ctx) -> askPermission = true
                        else -> Updater.install(ctx)
                    }
                },
            ) { Text(if (confirm != null) "Finish" else "Update now") }
        }
    }

    if (askPermission) {
        AlertDialog(
            onDismissRequest = { askPermission = false },
            title = { Text("Let LiftLog update itself") },
            text = {
                Text(
                    "Android needs your OK once. On the next screen, turn on \"Allow from this source\", " +
                        "then come back and tap Update now. LiftLog closes for a moment while it updates."
                )
            },
            confirmButton = {
                TextButton(onClick = { askPermission = false; Updater.openInstallPermission(ctx) }) { Text("Open settings") }
            },
            dismissButton = { TextButton(onClick = { askPermission = false }) { Text("Not now") } },
        )
    }
}

/** The database plus a version counter: screens re-query whenever it changes. */
class Store(val db: Db) {
    var version by mutableIntStateOf(0)
        private set

    fun changed() {
        version++
    }
}

val Accent = Color(0xFFFF6B3D)
val PrGold = Color(0xFFFFC94D)
/** Confirmation green: a logged set, a good review finding. */
val Good = Color(0xFF7BD88F)
val OnGood = Color(0xFF0B2A12)

@Composable
fun LiftTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color(0xFF1A0A04),
            primaryContainer = Color(0xFF4A2418),
            onPrimaryContainer = Color(0xFFFFDBCF),
            secondaryContainer = Accent,
            onSecondaryContainer = Color(0xFF1A0A04),
            tertiary = PrGold,
            onTertiary = Color(0xFF261A00),
            background = Color(0xFF121212),
            surface = Color(0xFF121212),
        ),
        content = content,
    )
}

sealed interface Route {
    data object Train : Route
    data object Plan : Route
    data class EditDay(val weekday: Int) : Route
    data object PlanReview : Route
    data object AskCoach : Route
    data object History : Route
    data object Progress : Route
    data object Plates : Route
    data object Settings : Route
    data class PastWorkout(val id: Long) : Route
    data class WorkoutReview(val workoutId: Long, val back: Route) : Route
}

@Composable
fun App(store: Store) {
    var route by remember { mutableStateOf<Route>(Route.Train) }
    val tabs = listOf(
        Triple(Route.Train, "Train", Icons.Filled.Home),
        Triple(Route.Plan, "Plan", Icons.Filled.DateRange),
        Triple(Route.History, "History", Icons.AutoMirrored.Filled.List),
        Triple(Route.Progress, "PRs", Icons.Filled.Star),
        Triple(Route.Plates, "Plates", Icons.Filled.Build),
    )
    val goBack = {
        route = when (val r = route) {
            is Route.PastWorkout -> Route.History
            is Route.EditDay -> Route.Plan
            Route.PlanReview -> Route.Plan
            Route.AskCoach -> Route.Plan
            is Route.WorkoutReview -> r.back
            else -> Route.Train
        }
    }
    BackHandler(enabled = route != Route.Train) { goBack() }

    val title = when (val r = route) {
        Route.Train -> "LiftLog"
        Route.Plan -> "Weekly plan"
        is Route.EditDay -> "${WEEKDAYS[r.weekday - 1]} plan"
        Route.PlanReview -> "Plan review"
        Route.AskCoach -> "Ask the coach"
        Route.History -> "History"
        Route.Progress -> "Progress & PRs"
        Route.Plates -> "Plate calculator"
        Route.Settings -> "Settings"
        is Route.PastWorkout -> "Workout"
        is Route.WorkoutReview -> "Workout review"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (route is Route.PastWorkout || route is Route.EditDay || route is Route.WorkoutReview || route == Route.PlanReview || route == Route.AskCoach || route == Route.Settings) {
                        IconButton(onClick = goBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (route != Route.Settings) {
                        IconButton(onClick = { route = Route.Settings }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings")
                        }
                    }
                },
            )
        },
        bottomBar = {
            Column {
                RestTimerBar(store)
                NavigationBar {
                    tabs.forEach { (r, label, icon) ->
                        NavigationBarItem(
                            selected = route == r ||
                                (r == Route.History && route is Route.PastWorkout) ||
                                (route as? Route.WorkoutReview)?.back?.let { b ->
                                    r == b || (r == Route.History && b is Route.PastWorkout)
                                } == true ||
                                (r == Route.Plan && (route is Route.EditDay || route == Route.PlanReview || route == Route.AskCoach)),
                            onClick = { route = r },
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .consumeWindowInsets(pad)
                .imePadding()
                .fillMaxSize()
        ) {
            UpdateBanner()
            Box(Modifier.fillMaxSize()) {
                when (val r = route) {
                    Route.Train -> TrainScreen(
                        store,
                        openWorkout = { route = Route.PastWorkout(it) },
                        openPlan = { route = Route.Plan },
                        openReview = { route = Route.WorkoutReview(it, Route.Train) },
                    )
                    Route.Plan -> PlanScreen(store, openReview = { route = Route.PlanReview }, openAsk = { route = Route.AskCoach }) { route = Route.EditDay(it) }
                    Route.PlanReview -> PlanReviewScreen(store)
                    Route.AskCoach -> AskCoachScreen(store)
                    is Route.EditDay -> PlanDayEditor(store, r.weekday) { route = Route.Plan }
                    Route.History -> HistoryScreen(store) { id ->
                        route = if (id == store.db.activeWorkoutId()) Route.Train else Route.PastWorkout(id)
                    }
                    Route.Progress -> ProgressScreen(store)
                    Route.Plates -> PlatesScreen()
                    Route.Settings -> SettingsScreen(store)
                    is Route.PastWorkout -> WorkoutEditor(
                        store, r.id, isActive = false,
                        onDeleted = { route = Route.History },
                        openReview = { route = Route.WorkoutReview(it, Route.PastWorkout(it)) },
                    )
                    is Route.WorkoutReview -> ReviewScreen(store, r.workoutId)
                }
            }
        }
    }
}

@Composable
fun RestTimerBar(store: Store) {
    val ctx = LocalContext.current
    val end = RestTimer.endAt
    if (end == 0L) return
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(end) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(200)
        }
    }
    val leftMs = (end - now).coerceAtLeast(0)
    val total = RestTimer.total.coerceAtLeast(1) * 1000f
    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rest", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(44.dp))
                Text(
                    Fmt.clock((leftMs + 999) / 1000),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                // Adjusting the rest makes it that lift's rest from now on, on every day it's in.
                fun adjust(by: Int) {
                    val secs = RestTimer.add(ctx, by)
                    RestTimer.owner?.let { o ->
                        store.db.setExerciseRest(o.exerciseId, secs)
                        RestTimer.markSaved(secs)
                        store.changed()
                    }
                }
                TextButton(onClick = { adjust(-30) }) { Text("−30") }
                TextButton(onClick = { adjust(30) }) { Text("+30") }
                TextButton(onClick = { RestTimer.cancel() }) { Text("Skip") }
            }
            LinearProgressIndicator(
                progress = { (leftMs / total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            val saved = RestTimer.saved
            RestTimer.owner?.takeIf { saved > 0 }?.let { o ->
                Text(
                    "${o.name} rest is now ${Fmt.clock(saved.toLong())} on every day it's in.",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

// ---------- shared widgets ----------

/** Text field for a weight or rep count with − / + buttons. */
@Composable
fun NumberField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    step: Double,
    decimal: Boolean,
    modifier: Modifier = Modifier,
    suffix: String? = null,
) {
    fun bump(d: Double) {
        val n = ((value.toDoubleOrNull() ?: 0.0) + d).coerceAtLeast(0.0)
        onChange(if (decimal) Calc.fmt(n) else n.toInt().toString())
    }
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val v = raw.replace(',', '.')
            if (v.all { it.isDigit() || (decimal && it == '.') } && v.count { it == '.' } <= 1) onChange(v)
        },
        label = { Text(label, maxLines = 1) },
        suffix = suffix?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
        leadingIcon = {
            IconButton(onClick = { bump(-step) }, modifier = Modifier.size(40.dp)) { Text("−", style = MaterialTheme.typography.titleLarge) }
        },
        trailingIcon = {
            IconButton(onClick = { bump(step) }, modifier = Modifier.size(40.dp)) { Text("+", style = MaterialTheme.typography.titleLarge) }
        },
        modifier = modifier,
    )
}

/** RPE chips (6–10 in halves) or RIR chips (5–0), always stored as RPE. Tap again to clear. */
@Composable
fun EffortPicker(rpe: Double?, onChange: (Double?) -> Unit) {
    val options: List<Pair<String, Double>> =
        if (Prefs.useRir) listOf(5, 4, 3, 2, 1, 0).map { "$it" to 10.0 - it }
        else listOf(6.0, 6.5, 7.0, 7.5, 8.0, 8.5, 9.0, 9.5, 10.0).map { Calc.fmt(it) to it }
    // Wraps rather than scrolls, so the hard end of the scale (9–10) is never off-screen.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (Prefs.useRir) "RIR" else "RPE",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.CenterVertically).padding(end = 2.dp),
        )
        options.forEach { (label, v) ->
            FilterChip(
                selected = rpe == v,
                onClick = { onChange(if (rpe == v) null else v) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
