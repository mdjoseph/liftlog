package com.mj.liftlog

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What an exercise is loaded with: decides the weight step, plate maths and bodyweight handling. */
enum class Kind(val key: String, val label: String) {
    BARBELL("barbell", "Barbell"),
    DUMBBELL("dumbbell", "Dumbbell"),
    MACHINE("machine", "Machine / cable"),
    PLATES_TWO("plates2", "Plate machine, both sides"),
    PLATES_ONE("plates1", "Plate machine, one side"),
    BODYWEIGHT("bodyweight", "Bodyweight");

    /** Plate-loaded machines log only the plates loaded, never the machine itself. */
    val plateLoaded get() = this == PLATES_TWO || this == PLATES_ONE

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: BARBELL
    }
}

data class Exercise(val id: Long, val name: String, val kind: Kind = Kind.BARBELL)

/** A prescription: sets × rep range at a target RIR, with rest between sets in seconds. */
data class Target(val sets: Int, val repMin: Int, val repMax: Int, val rir: Double?, val rest: Int?)

data class PlanItem(
    val id: Long,
    val dayId: Long,
    val exerciseId: Long,
    val exerciseName: String,
    val kind: Kind,
    val target: Target,
)

/**
 * A weekly-plan session. weekday is 1 (Monday) to 7 (Sunday). Days sharing a non-null [link]
 * are the same workout on several days: an edit to one is copied to the others.
 */
data class PlanDay(val id: Long, val weekday: Int, val name: String, val items: List<PlanItem>, val link: Long? = null)

data class Workout(
    val id: Long,
    val startedAt: Long,
    val finishedAt: Long?,
    val note: String,
    val bodyweight: Double?,
    val title: String = "",
    val planDayId: Long? = null,
    val blockWeek: Int? = null,
    val deload: Boolean = false,
)

data class WorkoutSummary(
    val id: Long,
    val startedAt: Long,
    val finishedAt: Long?,
    val exercises: String,
    val workingSets: Int,
    val title: String = "",
    /** When the last set was logged, for a sane length when Finish was tapped hours later. */
    val lastSetAt: Long? = null,
    val firstSetAt: Long? = null,
    /** An AI coach take is saved for this workout. */
    val hasAi: Boolean = false,
)

/** One exercise within a workout: holds the "how did it feel" rating and notes. */
data class Entry(
    val id: Long,
    val workoutId: Long,
    val exerciseId: Long,
    val exerciseName: String,
    val feel: Int,
    val note: String,
    val kind: Kind = Kind.BARBELL,
    val target: Target? = null,
)

data class LiftSet(
    val id: Long,
    val entryId: Long,
    val weight: Double,
    val unit: String,
    val reps: Int,
    val rpe: Double?,
    val warmup: Boolean,
    val createdAt: Long,
    /** A note for just this set ("knees caved on rep 3"); blank for none. */
    val note: String = "",
)

/**
 * The exercise's overall note followed by its set notes ("Set 2: knees caved"), as one text:
 * what the review, the AI and the "Last time" line read.
 */
fun notesWithSets(note: String, sets: List<LiftSet>): String {
    var working = 0
    val lines = sets.mapNotNull { s ->
        val label = if (s.warmup) "Warm-up" else "Set ${++working}"
        s.note.trim().takeIf { it.isNotEmpty() }?.let { "$label: $it" }
    }
    return (listOf(note.trim()).filter { it.isNotEmpty() } + lines).joinToString("\n")
}

data class DatedSet(val workoutId: Long, val date: Long, val set: LiftSet)

data class LastTime(
    val date: Long,
    val feel: Int,
    val note: String,
    val sets: List<LiftSet>,
    val deload: Boolean = false,
)

private val DEFAULT_EXERCISES = listOf(
    "Squat", "Bench Press", "Deadlift",
    "Pause Squat", "Front Squat", "Paused Bench", "Close-Grip Bench", "Larsen Press",
    "Sumo Deadlift", "Deficit Deadlift", "Romanian Deadlift", "Block Pull",
    "Overhead Press", "Barbell Row", "Pull-up", "Dip", "Leg Press", "Good Morning",
)

private fun t(sets: Int, min: Int, max: Int, rir: Double?, rest: Int) = Target(sets, min, max, rir, rest)

/** The starting weekly plan: the user's Mon–Thu split plus Saturday deadlifts. Editable in the app. */
// Seated leg raises are on a plate-loaded leg lift machine.
private val STARTER_PLAN: List<Triple<Int, String, List<Triple<String, Kind, Target>>>> = listOf(
    Triple(1, "Squat", listOf(
        Triple("Squat", Kind.BARBELL, t(3, 3, 5, 2.0, 180)),
        Triple("Seated Leg Raise", Kind.PLATES_TWO, t(3, 10, 15, 1.0, 60)),
        Triple("Core Work", Kind.BODYWEIGHT, t(3, 10, 15, 1.0, 60)),
    )),
    Triple(2, "Chest", listOf(
        Triple("Bench Press", Kind.BARBELL, t(3, 3, 5, 2.0, 180)),
        Triple("Incline Dumbbell Press", Kind.DUMBBELL, t(3, 8, 12, 2.0, 120)),
        Triple("Tricep Kickback", Kind.DUMBBELL, t(3, 10, 15, 1.0, 60)),
        Triple("Dumbbell Row", Kind.DUMBBELL, t(3, 8, 12, 2.0, 90)),
    )),
    Triple(3, "Hinge", listOf(
        Triple("Dumbbell RDL", Kind.DUMBBELL, t(3, 8, 12, 2.0, 120)),
        Triple("Nordic Hamstring Curl", Kind.BODYWEIGHT, t(3, 4, 8, 2.0, 120)),
        Triple("Core Work", Kind.BODYWEIGHT, t(3, 10, 15, 1.0, 60)),
        Triple("Seated Leg Raise", Kind.PLATES_TWO, t(3, 10, 15, 1.0, 60)),
    )),
    Triple(4, "OHP", listOf(
        Triple("Seated Overhead Press", Kind.BARBELL, t(3, 6, 10, 2.0, 120)),
        Triple("Rear Delt Fly", Kind.DUMBBELL, t(3, 12, 20, 1.0, 60)),
        Triple("Forearm Curl", Kind.DUMBBELL, t(3, 12, 20, 1.0, 60)),
        Triple("Lateral Raise", Kind.DUMBBELL, t(3, 12, 20, 1.0, 60)),
    )),
    Triple(6, "Deadlift", listOf(
        Triple("Deadlift", Kind.BARBELL, t(3, 3, 5, 2.0, 240)),
    )),
)

/** Sensible starting prescription when an exercise is added to a plan day. */
fun defaultTarget(kind: Kind): Target = when (kind) {
    Kind.BARBELL -> t(3, 3, 5, 2.0, 180)
    Kind.BODYWEIGHT -> t(3, 8, 15, 1.0, 60)
    else -> t(3, 8, 12, 2.0, 90)
}

private const val SET_COLS = "s.id, s.entry_id, s.weight, s.unit, s.reps, s.rpe, s.warmup, s.created_at, s.note"

private fun readSet(c: Cursor, o: Int = 0) = LiftSet(
    id = c.getLong(o),
    entryId = c.getLong(o + 1),
    weight = c.getDouble(o + 2),
    unit = c.getString(o + 3),
    reps = c.getInt(o + 4),
    rpe = if (c.isNull(o + 5)) null else c.getDouble(o + 5),
    warmup = c.getInt(o + 6) == 1,
    createdAt = c.getLong(o + 7),
    note = c.getString(o + 8) ?: "",
)

class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "liftlog.db", null, 7) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE exercise(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE COLLATE NOCASE,
                archived INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL(
            """CREATE TABLE workout(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                started_at INTEGER NOT NULL,
                finished_at INTEGER,
                note TEXT NOT NULL DEFAULT '',
                bodyweight REAL)"""
        )
        db.execSQL(
            """CREATE TABLE entry(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                workout_id INTEGER NOT NULL REFERENCES workout(id) ON DELETE CASCADE,
                exercise_id INTEGER NOT NULL REFERENCES exercise(id),
                position INTEGER NOT NULL,
                feel INTEGER NOT NULL DEFAULT 0,
                note TEXT NOT NULL DEFAULT '')"""
        )
        db.execSQL(
            """CREATE TABLE lift_set(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                entry_id INTEGER NOT NULL REFERENCES entry(id) ON DELETE CASCADE,
                position INTEGER NOT NULL,
                weight REAL NOT NULL,
                unit TEXT NOT NULL,
                reps INTEGER NOT NULL,
                rpe REAL,
                warmup INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                note TEXT NOT NULL DEFAULT '')"""
        )
        db.execSQL("CREATE INDEX entry_workout ON entry(workout_id)")
        db.execSQL("CREATE INDEX entry_exercise ON entry(exercise_id)")
        db.execSQL("CREATE INDEX set_entry ON lift_set(entry_id)")
        DEFAULT_EXERCISES.forEach { name ->
            db.insert("exercise", null, ContentValues().apply { put("name", name) })
        }
        upgradeTo2(db)
        upgradeTo3(db)
        upgradeTo4(db)
        upgradeTo6(db)
        upgradeTo7(db)
    }

    /** Version 7: plan days with the same link number are one workout repeated on several days. */
    private fun upgradeTo7(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE plan_day ADD COLUMN link INTEGER")
    }

    /** Version 6: the AI coach's take on each finished workout, kept so History can show it later. */
    private fun upgradeTo6(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE ai_review(
                workout_id INTEGER PRIMARY KEY REFERENCES workout(id) ON DELETE CASCADE,
                summary TEXT NOT NULL,
                missed TEXT NOT NULL DEFAULT '[]',
                created_at INTEGER NOT NULL
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) upgradeTo2(db)
        if (oldVersion < 3) upgradeTo3(db)
        if (oldVersion < 4) upgradeTo4(db)
        if (oldVersion < 5) db.execSQL("ALTER TABLE lift_set ADD COLUMN note TEXT NOT NULL DEFAULT ''")
        if (oldVersion < 6) upgradeTo6(db)
        if (oldVersion < 7) upgradeTo7(db)
    }

    /** Version 4: each workout remembers its training-block week and whether it was a deload. */
    private fun upgradeTo4(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE workout ADD COLUMN block_week INTEGER")
        db.execSQL("ALTER TABLE workout ADD COLUMN deload INTEGER NOT NULL DEFAULT 0")
    }

    /**
     * Version 3: the user's real day order (Mon Squat, Tue Chest, Wed Hinge, Thu OHP) and the
     * plate-loaded leg raise machine. Days are matched by name, so it's safe on any plan.
     */
    private fun upgradeTo3(db: SQLiteDatabase) {
        val moves = listOf("Squat" to 1, "Chest" to 2, "Hinge" to 3, "OHP" to 4, "Overhead press" to 4)
        // weekday is UNIQUE: park the moved days out of range first, then drop them into place.
        moves.forEach { (name, day) ->
            db.execSQL(
                "UPDATE plan_day SET weekday=? WHERE name=? AND weekday BETWEEN 1 AND 4",
                arrayOf<Any>(day + 100, name),
            )
        }
        db.execSQL("UPDATE plan_day SET weekday=weekday-100 WHERE weekday>100")
        db.execSQL("UPDATE plan_day SET name='OHP' WHERE name='Overhead press'")
        db.execSQL("UPDATE exercise SET kind='plates2' WHERE name='Seated Leg Raise' AND kind='bodyweight'")
    }

    /** Version 2: exercise equipment, the weekly plan, and per-entry targets copied from it. */
    private fun upgradeTo2(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE exercise ADD COLUMN kind TEXT NOT NULL DEFAULT 'barbell'")
        db.execSQL("ALTER TABLE workout ADD COLUMN title TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE workout ADD COLUMN plan_day_id INTEGER")
        db.execSQL("ALTER TABLE entry ADD COLUMN target_sets INTEGER")
        db.execSQL("ALTER TABLE entry ADD COLUMN target_rep_min INTEGER")
        db.execSQL("ALTER TABLE entry ADD COLUMN target_rep_max INTEGER")
        db.execSQL("ALTER TABLE entry ADD COLUMN target_rir REAL")
        db.execSQL("ALTER TABLE entry ADD COLUMN target_rest INTEGER")
        db.execSQL(
            """CREATE TABLE plan_day(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                weekday INTEGER NOT NULL UNIQUE,
                name TEXT NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE plan_item(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                day_id INTEGER NOT NULL REFERENCES plan_day(id) ON DELETE CASCADE,
                exercise_id INTEGER NOT NULL REFERENCES exercise(id),
                position INTEGER NOT NULL,
                sets INTEGER NOT NULL,
                rep_min INTEGER NOT NULL,
                rep_max INTEGER NOT NULL,
                rir REAL,
                rest INTEGER)"""
        )
        db.execSQL("CREATE INDEX plan_item_day ON plan_item(day_id)")
        db.execSQL("UPDATE exercise SET kind='bodyweight' WHERE name IN ('Pull-up', 'Dip')")
        db.execSQL("UPDATE exercise SET kind='machine' WHERE name='Leg Press'")

        fun exerciseId(name: String, kind: Kind): Long {
            db.rawQuery("SELECT id FROM exercise WHERE name=? COLLATE NOCASE", arrayOf(name)).use { c ->
                if (c.moveToFirst()) return c.getLong(0)
            }
            return db.insert("exercise", null, ContentValues().apply {
                put("name", name)
                put("kind", kind.key)
            })
        }
        STARTER_PLAN.forEach { (weekday, dayName, items) ->
            val dayId = db.insert("plan_day", null, ContentValues().apply {
                put("weekday", weekday)
                put("name", dayName)
            })
            items.forEachIndexed { i, (name, kind, target) ->
                db.insert("plan_item", null, planItemValues(target).apply {
                    put("day_id", dayId)
                    put("exercise_id", exerciseId(name, kind))
                    put("position", i)
                })
            }
        }
    }

    private fun planItemValues(t: Target) = ContentValues().apply {
        put("sets", t.sets)
        put("rep_min", t.repMin)
        put("rep_max", t.repMax)
        put("rir", t.rir)
        put("rest", t.rest)
    }

    private fun <T> query(sql: String, vararg args: Any, map: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { c ->
            val out = ArrayList<T>(c.count)
            while (c.moveToNext()) out += map(c)
            out
        }

    private fun exec(sql: String, vararg args: Any?) = writableDatabase.execSQL(sql, args)

    // ---- exercises ----

    /** Most-used first; on a fresh install the competition lifts lead, then A–Z. */
    fun exercises(): List<Exercise> = query(
        """SELECT x.id, x.name, x.kind FROM exercise x
           LEFT JOIN entry e ON e.exercise_id=x.id
           WHERE x.archived=0
           GROUP BY x.id
           ORDER BY COUNT(e.id) DESC,
                    CASE WHEN x.name IN ('Squat', 'Bench Press', 'Deadlift') THEN 0 ELSE 1 END,
                    x.name COLLATE NOCASE"""
    ) { Exercise(it.getLong(0), it.getString(1), Kind.of(it.getString(2))) }

    /** Exercises with loaded working sets: bodyweight-only work has no e1RM to chart. */
    fun exercisesWithSets(): List<Exercise> = query(
        """SELECT DISTINCT x.id, x.name, x.kind FROM exercise x
           JOIN entry e ON e.exercise_id=x.id
           JOIN lift_set s ON s.entry_id=e.id
           WHERE s.warmup=0 AND s.weight>0 ORDER BY x.name COLLATE NOCASE"""
    ) { Exercise(it.getLong(0), it.getString(1), Kind.of(it.getString(2))) }

    fun setExerciseKind(id: Long, kind: Kind) = exec("UPDATE exercise SET kind=? WHERE id=?", kind.key, id)

    fun exerciseIdByName(name: String): Long? =
        query("SELECT id FROM exercise WHERE name=? COLLATE NOCASE", name) { it.getLong(0) }.firstOrNull()

    /** Returns the id of the exercise with this name, creating it if needed. */
    fun addExercise(name: String): Long {
        val n = name.trim()
        exerciseIdByName(n)?.let { id ->
            exec("UPDATE exercise SET archived=0 WHERE id=?", id)
            return id
        }
        return writableDatabase.insert("exercise", null, ContentValues().apply { put("name", n) })
    }

    fun archiveExercise(id: Long) = exec("UPDATE exercise SET archived=1 WHERE id=?", id)

    // ---- workouts ----

    fun activeWorkoutId(): Long? =
        query("SELECT id FROM workout WHERE finished_at IS NULL ORDER BY started_at DESC LIMIT 1") {
            it.getLong(0)
        }.firstOrNull()

    /** Starts a workout; with [copyFrom], pre-adds that workout's exercises (and targets) in order. */
    fun startWorkout(copyFrom: Long? = null): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val src = copyFrom?.let { workout(it) }
            val id = db.insert("workout", null, ContentValues().apply {
                put("started_at", System.currentTimeMillis())
                if (src != null) {
                    put("title", src.title)
                    put("plan_day_id", src.planDayId)
                }
            })
            if (copyFrom != null) {
                entries(copyFrom).forEach { addEntry(id, it.exerciseId, it.target) }
            }
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Starts a session from the weekly plan, with each exercise's targets copied in, adjusted
     * for [week] of the training block (when blocks are on).
     */
    fun startPlanned(day: PlanDay, week: Block.Week?): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val id = db.insert("workout", null, ContentValues().apply {
                put("started_at", System.currentTimeMillis())
                put("title", day.name)
                put("plan_day_id", day.id)
                put("block_week", week?.number)
                put("deload", if (week?.deload == true) 1 else 0)
            })
            day.items.forEach { addEntry(id, it.exerciseId, Block.adjust(it.target, week)) }
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    /** Plan days done (finished or in progress) since [fromMs]: the week's check marks. */
    fun planDaysDoneSince(fromMs: Long): Set<Long> =
        query("SELECT DISTINCT plan_day_id FROM workout WHERE plan_day_id IS NOT NULL AND started_at>=?", fromMs) {
            it.getLong(0)
        }.toSet()

    // ---- weekly plan ----

    fun planDays(): List<PlanDay> {
        val items = query(
            """SELECT i.id, i.day_id, i.exercise_id, x.name, x.kind, i.sets, i.rep_min, i.rep_max, i.rir, i.rest
               FROM plan_item i JOIN exercise x ON x.id=i.exercise_id
               ORDER BY i.position, i.id"""
        ) {
            PlanItem(
                it.getLong(0), it.getLong(1), it.getLong(2), it.getString(3), Kind.of(it.getString(4)),
                Target(
                    it.getInt(5), it.getInt(6), it.getInt(7),
                    if (it.isNull(8)) null else it.getDouble(8),
                    if (it.isNull(9)) null else it.getInt(9),
                ),
            )
        }.groupBy { it.dayId }
        return query("SELECT id, weekday, name, link FROM plan_day ORDER BY weekday") {
            PlanDay(
                it.getLong(0), it.getInt(1), it.getString(2), items[it.getLong(0)].orEmpty(),
                if (it.isNull(3)) null else it.getLong(3),
            )
        }
    }

    fun planDay(weekday: Int): PlanDay? = planDays().firstOrNull { it.weekday == weekday }

    fun createPlanDay(weekday: Int, name: String): Long =
        writableDatabase.insert("plan_day", null, ContentValues().apply {
            put("weekday", weekday)
            put("name", name)
        })

    /** Renames a day, and every day linked to it. */
    fun renamePlanDay(id: Long, name: String) = exec(
        "UPDATE plan_day SET name=? WHERE id=? OR link=(SELECT link FROM plan_day WHERE id=?)", name, id, id,
    )

    fun deletePlanDay(id: Long) {
        val link = planDays().firstOrNull { it.id == id }?.link
        exec("DELETE FROM plan_day WHERE id=?", id)
        if (link != null) dropLonelyLink(link)
    }

    // ---- linked days: one workout on several days ----

    /** The other days that are the same workout as [day]. */
    fun linkedDays(day: PlanDay, all: List<PlanDay> = planDays()): List<PlanDay> =
        if (day.link == null) emptyList() else all.filter { it.link == day.link && it.id != day.id }

    /** Copies [dayId]'s name and exercises onto every day linked to it. Call after any edit to a day. */
    fun syncLinkedDays(dayId: Long) {
        val all = planDays()
        val day = all.firstOrNull { it.id == dayId } ?: return
        val others = linkedDays(day, all)
        if (others.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (o in others) copyDayInto(day, o.id)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun copyDayInto(from: PlanDay, toId: Long) {
        exec("DELETE FROM plan_item WHERE day_id=?", toId)
        exec("UPDATE plan_day SET name=? WHERE id=?", from.name, toId)
        from.items.forEachIndexed { pos, i ->
            writableDatabase.insert("plan_item", null, planItemValues(i.target).apply {
                put("day_id", toId)
                put("exercise_id", i.exerciseId)
                put("position", pos)
            })
        }
    }

    /**
     * Puts [source]'s workout on [weekday] too, linked so later edits apply to both. A workout
     * already on that weekday is replaced (its past sessions stay in History).
     */
    fun linkDayTo(source: PlanDay, weekday: Int) {
        if (weekday == source.weekday) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val link = source.link ?: source.id
            exec("UPDATE plan_day SET link=? WHERE id=?", link, source.id)
            val existing = planDays().firstOrNull { it.weekday == weekday }
            val oldLink = existing?.link
            val targetId = existing?.id ?: createPlanDay(weekday, source.name)
            exec("UPDATE plan_day SET link=? WHERE id=?", link, targetId)
            copyDayInto(source, targetId)
            if (oldLink != null && oldLink != link) dropLonelyLink(oldLink)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Makes [dayId] its own workout again, keeping its current exercises. */
    fun unlinkDay(dayId: Long) {
        val link = planDays().firstOrNull { it.id == dayId }?.link ?: return
        exec("UPDATE plan_day SET link=NULL WHERE id=?", dayId)
        dropLonelyLink(link)
    }

    /** A link left on just one day means nothing: clear it. */
    private fun dropLonelyLink(link: Long) {
        val n = query("SELECT COUNT(*) FROM plan_day WHERE link=?", link) { it.getInt(0) }.first()
        if (n < 2) exec("UPDATE plan_day SET link=NULL WHERE link=?", link)
    }

    /** Sets this exercise's targets on the other days in [dayIds] (and their linked days). */
    fun updateExerciseOnDays(exerciseId: Long, t: Target, dayIds: Collection<Long>) {
        if (dayIds.isEmpty()) return
        dayIds.forEach { d ->
            exec(
                "UPDATE plan_item SET sets=?, rep_min=?, rep_max=?, rir=?, rest=? WHERE exercise_id=? AND day_id=?",
                t.sets, t.repMin, t.repMax, t.rir, t.rest, exerciseId, d,
            )
            syncLinkedDays(d)
        }
    }

    /** Swaps [oldExerciseId] for [name] on the other days in [dayIds] (and their linked days). */
    fun swapExerciseOnDays(oldExerciseId: Long, name: String, kind: Kind, dayIds: Collection<Long>) {
        if (dayIds.isEmpty()) return
        val newId = exerciseFor(name.trim(), kind)
        dayIds.forEach { d ->
            exec("UPDATE plan_item SET exercise_id=? WHERE exercise_id=? AND day_id=?", newId, oldExerciseId, d)
            syncLinkedDays(d)
        }
    }

    fun addPlanItem(dayId: Long, exerciseId: Long, target: Target): Long {
        val pos = query("SELECT COALESCE(MAX(position), -1) + 1 FROM plan_item WHERE day_id=?", dayId) {
            it.getInt(0)
        }.first()
        return writableDatabase.insert("plan_item", null, planItemValues(target).apply {
            put("day_id", dayId)
            put("exercise_id", exerciseId)
            put("position", pos)
        })
    }

    fun updatePlanItem(id: Long, t: Target) =
        writableDatabase.update("plan_item", planItemValues(t), "id=?", arrayOf(id.toString()))

    fun deletePlanItem(id: Long) = exec("DELETE FROM plan_item WHERE id=?", id)

    /** Puts a different exercise in this plan slot, keeping its sets, reps, effort, rest and position. */
    fun swapPlanItem(itemId: Long, name: String, kind: Kind) =
        exec("UPDATE plan_item SET exercise_id=? WHERE id=?", exerciseFor(name.trim(), kind), itemId)

    /** The id of the exercise with this name, creating it with [kind] if it's new (existing ones keep theirs). */
    private fun exerciseFor(name: String, kind: Kind): Long =
        exerciseIdByName(name) ?: addExercise(name).also { setExerciseKind(it, kind) }

    /**
     * Applies checklist changes in one transaction. Edits and adds go first, swaps last, so an edit
     * still finds the exercise by its current name. Changes that no longer fit are skipped.
     * Returns how many were applied.
     */
    fun applyPlanChanges(changes: List<PlanChanges.Change>): Int {
        val db = writableDatabase
        var applied = 0
        db.beginTransaction()
        try {
            val ordered = changes.sortedBy { if (it is PlanChanges.Swap) 1 else 0 }
            for (c in ordered) {
                val days = planDays()
                when (c) {
                    is PlanChanges.Add -> {
                        val day = days.firstOrNull { it.weekday == c.weekday } ?: continue
                        if (day.items.any { it.exerciseName.equals(c.exercise, true) }) continue
                        addPlanItem(day.id, exerciseFor(c.exercise, c.kind), c.target)
                        syncLinkedDays(day.id)
                    }
                    is PlanChanges.Edit -> {
                        val item = days.firstOrNull { it.weekday == c.weekday }?.items
                            ?.firstOrNull { it.exerciseName.equals(c.exercise, true) } ?: continue
                        updatePlanItem(item.id, c.applyTo(item.target))
                        syncLinkedDays(item.dayId)
                    }
                    is PlanChanges.Swap -> {
                        val newId = exerciseFor(c.new, c.kind)
                        val hits = days.filter { it.weekday in c.weekdays }.flatMap { it.items }
                            .filter { it.exerciseName.equals(c.old, true) }
                        if (hits.isEmpty()) continue
                        hits.forEach { exec("UPDATE plan_item SET exercise_id=? WHERE id=?", newId, it.id) }
                        hits.map { it.dayId }.distinct().forEach { syncLinkedDays(it) }
                    }
                }
                applied++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return applied
    }

    /** Puts every day's exercises back exactly as in [snapshot] (for Undo). Days themselves are untouched. */
    fun restorePlanItems(snapshot: List<PlanDay>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            exec("DELETE FROM plan_item")
            for (d in snapshot) d.items.forEachIndexed { pos, i ->
                db.insert("plan_item", null, planItemValues(i.target).apply {
                    put("id", i.id)
                    put("day_id", d.id)
                    put("exercise_id", i.exerciseId)
                    put("position", pos)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Moves an item up (-1) or down (+1) within its day by swapping positions with its neighbour. */
    fun movePlanItem(day: PlanDay, index: Int, delta: Int) {
        val other = index + delta
        if (other !in day.items.indices) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            day.items.forEachIndexed { i, item ->
                val pos = when (i) { index -> other; other -> index; else -> i }
                exec("UPDATE plan_item SET position=? WHERE id=?", pos, item.id)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun finishWorkout(id: Long, at: Long = System.currentTimeMillis()) =
        exec("UPDATE workout SET finished_at=? WHERE id=?", at, id)

    fun lastSetAt(workoutId: Long): Long? = query(
        "SELECT MAX(s.created_at) FROM lift_set s JOIN entry e ON e.id=s.entry_id WHERE e.workout_id=?", workoutId,
    ) { if (it.isNull(0)) null else it.getLong(0) }.firstOrNull()

    // ---- saved AI coach takes ----

    data class SavedAi(val parts: AiPrompt.Parts, val createdAt: Long)

    fun aiReview(workoutId: Long): SavedAi? =
        query("SELECT summary, missed, created_at FROM ai_review WHERE workout_id=?", workoutId) { c ->
            val arr = runCatching { org.json.JSONArray(c.getString(1)) }.getOrNull()
            val missed = if (arr == null) emptyList() else List(arr.length()) { arr.getString(it) }
            SavedAi(AiPrompt.Parts(c.getString(0), missed), c.getLong(2))
        }.firstOrNull()

    fun saveAiReview(workoutId: Long, parts: AiPrompt.Parts, at: Long = System.currentTimeMillis()) =
        exec(
            "INSERT OR REPLACE INTO ai_review(workout_id, summary, missed, created_at) VALUES(?,?,?,?)",
            workoutId, parts.summary, org.json.JSONArray(parts.missed).toString(), at,
        )

    fun deleteWorkout(id: Long) = exec("DELETE FROM workout WHERE id=?", id)

    fun updateWorkout(id: Long, note: String, bodyweight: Double?) =
        exec("UPDATE workout SET note=?, bodyweight=? WHERE id=?", note, bodyweight, id)

    fun workout(id: Long): Workout? =
        query(
            "SELECT id, started_at, finished_at, note, bodyweight, title, plan_day_id, block_week, deload FROM workout WHERE id=?",
            id,
        ) {
            Workout(
                it.getLong(0), it.getLong(1),
                if (it.isNull(2)) null else it.getLong(2),
                it.getString(3),
                if (it.isNull(4)) null else it.getDouble(4),
                it.getString(5),
                if (it.isNull(6)) null else it.getLong(6),
                if (it.isNull(7)) null else it.getInt(7),
                it.getInt(8) == 1,
            )
        }.firstOrNull()

    fun workouts(): List<WorkoutSummary> {
        val rows = query(
            """SELECT w.id, w.started_at, w.finished_at,
                 (SELECT COUNT(*) FROM lift_set s JOIN entry e ON e.id=s.entry_id
                  WHERE e.workout_id=w.id AND s.warmup=0),
                 w.title,
                 (SELECT MAX(s.created_at) FROM lift_set s JOIN entry e ON e.id=s.entry_id WHERE e.workout_id=w.id),
                 (SELECT MIN(s.created_at) FROM lift_set s JOIN entry e ON e.id=s.entry_id WHERE e.workout_id=w.id),
                 EXISTS(SELECT 1 FROM ai_review a WHERE a.workout_id=w.id)
               FROM workout w ORDER BY w.started_at DESC"""
        ) { c ->
            WorkoutSummary(
                id = c.getLong(0),
                startedAt = c.getLong(1),
                finishedAt = if (c.isNull(2)) null else c.getLong(2),
                exercises = "",
                workingSets = c.getInt(3),
                title = c.getString(4),
                lastSetAt = if (c.isNull(5)) null else c.getLong(5),
                firstSetAt = if (c.isNull(6)) null else c.getLong(6),
                hasAi = c.getInt(7) == 1,
            )
        }
        return rows.map { w -> w.copy(exercises = entries(w.id).joinToString(", ") { it.exerciseName }) }
    }

    // ---- entries (exercise within a workout) ----

    fun entries(workoutId: Long): List<Entry> = query(
        """SELECT e.id, e.workout_id, e.exercise_id, x.name, e.feel, e.note, x.kind,
                  e.target_sets, e.target_rep_min, e.target_rep_max, e.target_rir, e.target_rest
           FROM entry e JOIN exercise x ON x.id=e.exercise_id
           WHERE e.workout_id=? ORDER BY e.position, e.id""", workoutId
    ) {
        Entry(
            it.getLong(0), it.getLong(1), it.getLong(2), it.getString(3), it.getInt(4), it.getString(5),
            Kind.of(it.getString(6)),
            if (it.isNull(7)) null else Target(
                it.getInt(7), it.getInt(8), it.getInt(9),
                if (it.isNull(10)) null else it.getDouble(10),
                if (it.isNull(11)) null else it.getInt(11),
            ),
        )
    }

    /**
     * Makes [seconds] this exercise's rest from now on: in the plan on every day it's in, and in
     * any workout still in progress that has it (so the next set's timer uses it too).
     */
    fun setExerciseRest(exerciseId: Long, seconds: Int) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            exec("UPDATE plan_item SET rest=? WHERE exercise_id=?", seconds, exerciseId)
            exec(
                """UPDATE entry SET target_rest=? WHERE exercise_id=? AND target_sets IS NOT NULL
                   AND workout_id IN (SELECT id FROM workout WHERE finished_at IS NULL)""",
                seconds, exerciseId,
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun addEntry(workoutId: Long, exerciseId: Long, target: Target? = null): Long {
        val pos = query("SELECT COALESCE(MAX(position), -1) + 1 FROM entry WHERE workout_id=?", workoutId) {
            it.getInt(0)
        }.first()
        return writableDatabase.insert("entry", null, ContentValues().apply {
            put("workout_id", workoutId)
            put("exercise_id", exerciseId)
            put("position", pos)
            if (target != null) {
                put("target_sets", target.sets)
                put("target_rep_min", target.repMin)
                put("target_rep_max", target.repMax)
                put("target_rir", target.rir)
                put("target_rest", target.rest)
            }
        })
    }

    fun updateEntry(id: Long, feel: Int, note: String) =
        exec("UPDATE entry SET feel=?, note=? WHERE id=?", feel, note, id)

    fun deleteEntry(id: Long) = exec("DELETE FROM entry WHERE id=?", id)

    /**
     * The most recent earlier session of this exercise that has at least one logged set.
     * With [skipDeload], deload sessions are passed over: they're not a fair baseline for progress.
     */
    fun lastTime(exerciseId: Long, before: Long, skipDeload: Boolean = false): LastTime? =
        recentSessions(exerciseId, before, 1, skipDeload).firstOrNull()

    /** Up to [limit] earlier sessions of this exercise with logged sets, newest first. */
    fun recentSessions(exerciseId: Long, before: Long, limit: Int, skipDeload: Boolean = false): List<LastTime> =
        query(
            """SELECT e.id, w.started_at, e.feel, e.note, w.deload FROM entry e
               JOIN workout w ON w.id=e.workout_id
               WHERE e.exercise_id=? AND w.started_at<? ${if (skipDeload) "AND w.deload=0" else ""}
                 AND EXISTS(SELECT 1 FROM lift_set s WHERE s.entry_id=e.id)
               ORDER BY w.started_at DESC LIMIT ${limit.coerceAtLeast(1)}""", exerciseId, before
        ) { c -> LastTime(c.getLong(1), c.getInt(2), c.getString(3), emptyList(), c.getInt(4) == 1) to c.getLong(0) }
            .map { (head, entryId) -> sets(entryId).let { s -> head.copy(sets = s, note = notesWithSets(head.note, s)) } }

    // ---- sets ----

    fun sets(entryId: Long): List<LiftSet> =
        query("SELECT $SET_COLS FROM lift_set s WHERE s.entry_id=? ORDER BY s.position, s.id", entryId) {
            readSet(it)
        }

    fun addSet(entryId: Long, weight: Double, unit: String, reps: Int, rpe: Double?, warmup: Boolean, note: String = ""): Long {
        val pos = query("SELECT COALESCE(MAX(position), -1) + 1 FROM lift_set WHERE entry_id=?", entryId) {
            it.getInt(0)
        }.first()
        return writableDatabase.insert("lift_set", null, ContentValues().apply {
            put("entry_id", entryId)
            put("position", pos)
            put("weight", weight)
            put("unit", unit)
            put("reps", reps)
            put("rpe", rpe)
            put("warmup", if (warmup) 1 else 0)
            put("created_at", System.currentTimeMillis())
            put("note", note.trim())
        })
    }

    fun updateSet(id: Long, weight: Double, unit: String, reps: Int, rpe: Double?, warmup: Boolean, note: String) =
        exec(
            "UPDATE lift_set SET weight=?, unit=?, reps=?, rpe=?, warmup=?, note=? WHERE id=?",
            weight, unit, reps, rpe, if (warmup) 1 else 0, note.trim(), id,
        )

    fun deleteSet(id: Long) = exec("DELETE FROM lift_set WHERE id=?", id)

    /** Every set of an exercise, oldest first: the input for PRs and trends. */
    fun history(exerciseId: Long): List<DatedSet> = query(
        """SELECT w.id, w.started_at, $SET_COLS FROM lift_set s
           JOIN entry e ON e.id=s.entry_id
           JOIN workout w ON w.id=e.workout_id
           WHERE e.exercise_id=?
           ORDER BY w.started_at, e.position, s.position, s.id""", exerciseId
    ) { DatedSet(it.getLong(0), it.getLong(1), readSet(it, 2)) }

    // ---- export ----

    fun exportCsv(): String {
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        val sb = StringBuilder("date,exercise,set_type,weight,unit,reps,rpe,feel,exercise_note,session_note,bodyweight,set_note\n")
        readableDatabase.rawQuery(
            """SELECT w.started_at, x.name, s.warmup, s.weight, s.unit, s.reps, s.rpe,
                      e.feel, e.note, w.note, w.bodyweight, s.note
               FROM lift_set s
               JOIN entry e ON e.id=s.entry_id
               JOIN exercise x ON x.id=e.exercise_id
               JOIN workout w ON w.id=e.workout_id
               ORDER BY w.started_at, e.position, s.position, s.id""", null
        ).use { c ->
            while (c.moveToNext()) {
                val date = fmt.format(Instant.ofEpochMilli(c.getLong(0)).atZone(ZoneId.systemDefault()))
                val feel = c.getInt(7)
                sb.append(date).append(',')
                    .append(q(c.getString(1))).append(',')
                    .append(if (c.getInt(2) == 1) "warmup" else "working").append(',')
                    .append(Calc.fmt(c.getDouble(3))).append(',')
                    .append(c.getString(4)).append(',')
                    .append(c.getInt(5)).append(',')
                    .append(if (c.isNull(6)) "" else Calc.fmt(c.getDouble(6))).append(',')
                    .append(if (feel in 1..FEELS.size) FEELS[feel - 1] else "").append(',')
                    .append(q(c.getString(8))).append(',')
                    .append(q(c.getString(9))).append(',')
                    .append(if (c.isNull(10)) "" else Calc.fmt(c.getDouble(10))).append(',')
                    .append(q(c.getString(11) ?: ""))
                    .append('\n')
            }
        }
        return sb.toString()
    }

    companion object {
        @Volatile private var instance: Db? = null
        fun get(ctx: Context): Db =
            instance ?: synchronized(this) { instance ?: Db(ctx.applicationContext).also { instance = it } }
    }
}
