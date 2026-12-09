package com.mj.liftlog

/**
 * Similar exercises for swapping one out, filtered by the equipment the athlete has.
 * Plain Kotlin with no Android types, so it is unit-tested.
 *
 * Every exercise belongs to a [Slot] (the same job: "crunch-type abs", "overhead triceps") and each
 * slot to a [Group] ("abs", "triceps"). Same-slot options are the closest swaps; the rest of the
 * group comes after.
 */
object Alternatives {
    enum class Gear(val key: String, val label: String) {
        BARBELL("barbell", "Barbell"),
        DUMBBELL("dumbbell", "Dumbbells"),
        CABLE("cable", "Cables"),
        MACHINE("machine", "Machines"),
        PULLUP("pullup", "Pull-up / dip bars"),
        BANDS("bands", "Bands");

        companion object {
            val ALL: Set<Gear> = entries.toSet()
            fun parse(s: String?): Set<Gear>? = s?.split(',')?.mapNotNull { k -> entries.firstOrNull { it.key == k.trim() } }?.toSet()
            fun join(g: Set<Gear>) = g.joinToString(",") { it.key }
        }
    }

    enum class Group(val label: String) {
        SQUAT("squat"), QUADS("quads"), BENCH("bench"), CHEST("chest"), DEADLIFT("deadlift"), HINGE("hamstrings and glutes"),
        BACK("back"), SHOULDERS("shoulders"), TRICEPS("triceps"), BICEPS("biceps"), FOREARMS("forearms"), ABS("abs"), CALVES("calves"),
    }

    enum class Slot(val group: Group, val label: String) {
        SQUAT_VAR(Group.SQUAT, "Squat variations"),
        QUAD_COMPOUND(Group.QUADS, "Squat-pattern accessories"),
        QUAD_ISO(Group.QUADS, "Quad isolation"),
        BENCH_VAR(Group.BENCH, "Bench variations"),
        CHEST_PRESS(Group.CHEST, "Chest pressing"),
        CHEST_FLY(Group.CHEST, "Chest flys"),
        DEADLIFT_VAR(Group.DEADLIFT, "Deadlift variations"),
        HINGE(Group.HINGE, "Hinges"),
        HAM_CURL(Group.HINGE, "Hamstring curls"),
        GLUTES(Group.HINGE, "Glutes"),
        ROW(Group.BACK, "Rows"),
        V_PULL(Group.BACK, "Vertical pulls"),
        OHP(Group.SHOULDERS, "Overhead pressing"),
        LATERAL(Group.SHOULDERS, "Side delts"),
        REAR_DELT(Group.SHOULDERS, "Rear delts"),
        TRI_OVERHEAD(Group.TRICEPS, "Overhead triceps"),
        TRI_PRESSDOWN(Group.TRICEPS, "Triceps pressdowns and presses"),
        BICEPS(Group.BICEPS, "Curls"),
        FOREARMS(Group.FOREARMS, "Forearms and grip"),
        ABS_FLEX(Group.ABS, "Crunches"),
        ABS_LEG(Group.ABS, "Leg and knee raises"),
        ABS_BRACE(Group.ABS, "Bracing"),
        CALVES(Group.CALVES, "Calves"),
    }

    /** [gear]: needs all of these. Empty = nothing but a floor or a bench. */
    data class Alt(val name: String, val slot: Slot, val kind: Kind, val gear: Set<Gear>, val why: String = "")

    data class Option(val alt: Alt, val sameSlot: Boolean, val missing: Set<Gear>) {
        val available get() = missing.isEmpty()
    }

    private fun a(name: String, slot: Slot, kind: Kind, vararg gear: Gear, why: String = "") = Alt(name, slot, kind, gear.toSet(), why)

    private val B = Gear.BARBELL
    private val D = Gear.DUMBBELL
    private val C = Gear.CABLE
    private val M = Gear.MACHINE
    private val P = Gear.PULLUP
    private val BD = Gear.BANDS

    /** Order within a slot = order shown: the usual best picks first. */
    val CATALOG: List<Alt> = listOf(
        // Squat
        a("Paused Squat", Slot.SQUAT_VAR, Kind.BARBELL, B, why = "Builds strength out of the hole"),
        a("Squat", Slot.SQUAT_VAR, Kind.BARBELL, B),
        a("High Bar Squat", Slot.SQUAT_VAR, Kind.BARBELL, B, why = "More quads"),
        a("Front Squat", Slot.SQUAT_VAR, Kind.BARBELL, B, why = "More quads and upper back"),
        a("Tempo Squat", Slot.SQUAT_VAR, Kind.BARBELL, B, why = "Position and control"),
        a("Pin Squat", Slot.SQUAT_VAR, Kind.BARBELL, B, why = "Starts from a dead stop"),
        a("Safety Bar Squat", Slot.SQUAT_VAR, Kind.BARBELL, B, why = "Easier on the shoulders"),
        // Quads
        a("Hack Squat", Slot.QUAD_COMPOUND, Kind.PLATES_TWO, M),
        a("Leg Press", Slot.QUAD_COMPOUND, Kind.PLATES_TWO, M),
        a("Bulgarian Split Squat", Slot.QUAD_COMPOUND, Kind.DUMBBELL, D, why = "One leg at a time, little back fatigue"),
        a("Goblet Squat", Slot.QUAD_COMPOUND, Kind.DUMBBELL, D),
        a("Dumbbell Walking Lunge", Slot.QUAD_COMPOUND, Kind.DUMBBELL, D),
        a("Dumbbell Step-Up", Slot.QUAD_COMPOUND, Kind.DUMBBELL, D),
        a("Belt Squat", Slot.QUAD_COMPOUND, Kind.PLATES_ONE, M, why = "Loads the legs, not the spine"),
        a("Leg Extension", Slot.QUAD_ISO, Kind.MACHINE, M),
        a("Seated Leg Raise", Slot.QUAD_ISO, Kind.PLATES_TWO, M),
        a("Reverse Nordic", Slot.QUAD_ISO, Kind.BODYWEIGHT, why = "Bodyweight quad isolation"),
        a("Sissy Squat", Slot.QUAD_ISO, Kind.BODYWEIGHT),
        a("Banded Spanish Squat", Slot.QUAD_ISO, Kind.BODYWEIGHT, BD),
        // Bench
        a("Paused Bench Press", Slot.BENCH_VAR, Kind.BARBELL, B, why = "Competition-style pause"),
        a("Bench Press", Slot.BENCH_VAR, Kind.BARBELL, B),
        a("Close-Grip Bench Press", Slot.BENCH_VAR, Kind.BARBELL, B, why = "More triceps"),
        a("Larsen Press", Slot.BENCH_VAR, Kind.BARBELL, B, why = "No leg drive, strict upper body"),
        a("Spoto Press", Slot.BENCH_VAR, Kind.BARBELL, B, why = "Pause just off the chest"),
        a("Pin Press", Slot.BENCH_VAR, Kind.BARBELL, B, why = "Lockout strength"),
        a("Floor Press", Slot.BENCH_VAR, Kind.BARBELL, B, why = "Lockout, easy on the shoulders"),
        // Chest
        a("Incline Dumbbell Press", Slot.CHEST_PRESS, Kind.DUMBBELL, D),
        a("Flat Dumbbell Press", Slot.CHEST_PRESS, Kind.DUMBBELL, D),
        a("Incline Bench Press", Slot.CHEST_PRESS, Kind.BARBELL, B),
        a("Machine Chest Press", Slot.CHEST_PRESS, Kind.MACHINE, M),
        a("Weighted Dip", Slot.CHEST_PRESS, Kind.BODYWEIGHT, P),
        a("Deficit Push-Up", Slot.CHEST_PRESS, Kind.BODYWEIGHT, why = "No equipment; add a plate on your back"),
        a("Dumbbell Fly", Slot.CHEST_FLY, Kind.DUMBBELL, D),
        a("Cable Fly", Slot.CHEST_FLY, Kind.MACHINE, C),
        a("Pec Deck", Slot.CHEST_FLY, Kind.MACHINE, M),
        a("Band Fly", Slot.CHEST_FLY, Kind.BODYWEIGHT, BD),
        // Deadlift
        a("Paused Deadlift", Slot.DEADLIFT_VAR, Kind.BARBELL, B, why = "Pause just off the floor"),
        a("Deadlift", Slot.DEADLIFT_VAR, Kind.BARBELL, B),
        a("Deficit Deadlift", Slot.DEADLIFT_VAR, Kind.BARBELL, B, why = "Strength off the floor"),
        a("Block Pull", Slot.DEADLIFT_VAR, Kind.BARBELL, B, why = "Lockout, heavier"),
        a("Sumo Deadlift", Slot.DEADLIFT_VAR, Kind.BARBELL, B),
        a("Romanian Deadlift", Slot.DEADLIFT_VAR, Kind.BARBELL, B, why = "Hamstrings, lighter on the back"),
        // Hinge
        a("Dumbbell RDL", Slot.HINGE, Kind.DUMBBELL, D),
        a("Romanian Deadlift", Slot.HINGE, Kind.BARBELL, B),
        a("Single-Leg Dumbbell RDL", Slot.HINGE, Kind.DUMBBELL, D),
        a("Good Morning", Slot.HINGE, Kind.BARBELL, B),
        a("Back Extension", Slot.HINGE, Kind.BODYWEIGHT, M),
        a("Cable Pull-Through", Slot.HINGE, Kind.MACHINE, C),
        a("Nordic Hamstring Curl", Slot.HAM_CURL, Kind.BODYWEIGHT),
        a("Seated Leg Curl", Slot.HAM_CURL, Kind.MACHINE, M),
        a("Lying Leg Curl", Slot.HAM_CURL, Kind.MACHINE, M),
        a("Slider Leg Curl", Slot.HAM_CURL, Kind.BODYWEIGHT, why = "Towel on a smooth floor works"),
        a("Dumbbell Leg Curl", Slot.HAM_CURL, Kind.DUMBBELL, D),
        a("Hip Thrust", Slot.GLUTES, Kind.BARBELL, B),
        a("Dumbbell Hip Thrust", Slot.GLUTES, Kind.DUMBBELL, D),
        a("Glute Bridge", Slot.GLUTES, Kind.BODYWEIGHT),
        // Back
        a("Dumbbell Row", Slot.ROW, Kind.DUMBBELL, D),
        a("Chest-Supported Dumbbell Row", Slot.ROW, Kind.DUMBBELL, D, why = "No lower-back fatigue"),
        a("Barbell Row", Slot.ROW, Kind.BARBELL, B),
        a("Seal Row", Slot.ROW, Kind.BARBELL, B),
        a("Seated Cable Row", Slot.ROW, Kind.MACHINE, C),
        a("Machine Row", Slot.ROW, Kind.MACHINE, M),
        a("Inverted Row", Slot.ROW, Kind.BODYWEIGHT, B, why = "Bar set low in a rack"),
        a("Band Row", Slot.ROW, Kind.BODYWEIGHT, BD),
        a("Pull-Up", Slot.V_PULL, Kind.BODYWEIGHT, P),
        a("Chin-Up", Slot.V_PULL, Kind.BODYWEIGHT, P),
        a("Lat Pulldown", Slot.V_PULL, Kind.MACHINE, C),
        a("Band-Assisted Pull-Up", Slot.V_PULL, Kind.BODYWEIGHT, P, BD),
        a("Dumbbell Pullover", Slot.V_PULL, Kind.DUMBBELL, D, why = "Lats without a bar"),
        // Shoulders
        a("Seated Overhead Press", Slot.OHP, Kind.BARBELL, B),
        a("Overhead Press", Slot.OHP, Kind.BARBELL, B),
        a("Seated Dumbbell Shoulder Press", Slot.OHP, Kind.DUMBBELL, D),
        a("Arnold Press", Slot.OHP, Kind.DUMBBELL, D),
        a("Machine Shoulder Press", Slot.OHP, Kind.MACHINE, M),
        a("Push Press", Slot.OHP, Kind.BARBELL, B),
        a("Lateral Raise", Slot.LATERAL, Kind.DUMBBELL, D),
        a("Lean-Away Lateral Raise", Slot.LATERAL, Kind.DUMBBELL, D, why = "Harder at the bottom"),
        a("Cable Lateral Raise", Slot.LATERAL, Kind.MACHINE, C),
        a("Machine Lateral Raise", Slot.LATERAL, Kind.MACHINE, M),
        a("Band Lateral Raise", Slot.LATERAL, Kind.BODYWEIGHT, BD),
        a("Rear Delt Fly", Slot.REAR_DELT, Kind.DUMBBELL, D),
        a("Chest-Supported Rear Delt Raise", Slot.REAR_DELT, Kind.DUMBBELL, D, why = "Strict, no swinging"),
        a("Face Pull", Slot.REAR_DELT, Kind.MACHINE, C),
        a("Reverse Pec Deck", Slot.REAR_DELT, Kind.MACHINE, M),
        a("Band Pull-Apart", Slot.REAR_DELT, Kind.BODYWEIGHT, BD),
        a("Band Face Pull", Slot.REAR_DELT, Kind.BODYWEIGHT, BD),
        // Triceps
        a("Overhead Dumbbell Triceps Extension", Slot.TRI_OVERHEAD, Kind.DUMBBELL, D, why = "Long head in a stretch"),
        a("Overhead Cable Triceps Extension", Slot.TRI_OVERHEAD, Kind.MACHINE, C),
        a("Skull Crusher", Slot.TRI_OVERHEAD, Kind.BARBELL, B),
        a("Dumbbell Skull Crusher", Slot.TRI_OVERHEAD, Kind.DUMBBELL, D),
        a("Band Overhead Triceps Extension", Slot.TRI_OVERHEAD, Kind.BODYWEIGHT, BD),
        a("Triceps Pushdown", Slot.TRI_PRESSDOWN, Kind.MACHINE, C),
        a("JM Press", Slot.TRI_PRESSDOWN, Kind.BARBELL, B, why = "Carries over to bench lockout"),
        a("Dumbbell Floor Press, Close Grip", Slot.TRI_PRESSDOWN, Kind.DUMBBELL, D),
        a("Weighted Dip", Slot.TRI_PRESSDOWN, Kind.BODYWEIGHT, P),
        a("Close-Grip Push-Up", Slot.TRI_PRESSDOWN, Kind.BODYWEIGHT),
        a("Tricep Kickback", Slot.TRI_PRESSDOWN, Kind.DUMBBELL, D),
        a("Band Pushdown", Slot.TRI_PRESSDOWN, Kind.BODYWEIGHT, BD),
        // Biceps
        a("Incline Dumbbell Curl", Slot.BICEPS, Kind.DUMBBELL, D, why = "Biceps in a stretch"),
        a("Dumbbell Curl", Slot.BICEPS, Kind.DUMBBELL, D),
        a("Hammer Curl", Slot.BICEPS, Kind.DUMBBELL, D, why = "Also forearms"),
        a("Barbell Curl", Slot.BICEPS, Kind.BARBELL, B),
        a("Cable Curl", Slot.BICEPS, Kind.MACHINE, C),
        a("Preacher Curl", Slot.BICEPS, Kind.MACHINE, M),
        a("Band Curl", Slot.BICEPS, Kind.BODYWEIGHT, BD),
        // Forearms
        a("Wrist Curl", Slot.FOREARMS, Kind.DUMBBELL, D),
        a("Reverse Wrist Curl", Slot.FOREARMS, Kind.DUMBBELL, D),
        a("Reverse Curl", Slot.FOREARMS, Kind.BARBELL, B),
        a("Behind-the-Back Wrist Curl", Slot.FOREARMS, Kind.BARBELL, B),
        a("Farmer's Carry", Slot.FOREARMS, Kind.DUMBBELL, D, why = "Grip for deadlifts"),
        a("Dead Hang", Slot.FOREARMS, Kind.BODYWEIGHT, P, why = "Grip for deadlifts"),
        // Abs
        a("Weighted Crunch", Slot.ABS_FLEX, Kind.DUMBBELL, D, why = "Hold a dumbbell or plate on your chest"),
        a("Weighted Decline Sit-Up", Slot.ABS_FLEX, Kind.DUMBBELL, D, why = "Easy to load; needs a decline bench"),
        a("Cable Crunch", Slot.ABS_FLEX, Kind.MACHINE, C),
        a("Machine Crunch", Slot.ABS_FLEX, Kind.MACHINE, M),
        a("Band Crunch", Slot.ABS_FLEX, Kind.BODYWEIGHT, BD, why = "Band over a high anchor, like a cable crunch"),
        a("Hanging Leg Raise", Slot.ABS_LEG, Kind.BODYWEIGHT, P),
        a("Captain's Chair Knee Raise", Slot.ABS_LEG, Kind.BODYWEIGHT, P),
        a("Reverse Crunch", Slot.ABS_LEG, Kind.BODYWEIGHT),
        a("Lying Leg Raise", Slot.ABS_LEG, Kind.BODYWEIGHT),
        a("Ab Wheel Rollout", Slot.ABS_BRACE, Kind.BODYWEIGHT, why = "Hard, and trains bracing for big lifts"),
        a("Suitcase Carry", Slot.ABS_BRACE, Kind.DUMBBELL, D, why = "One-sided bracing"),
        a("Pallof Press", Slot.ABS_BRACE, Kind.MACHINE, C),
        a("Band Pallof Press", Slot.ABS_BRACE, Kind.BODYWEIGHT, BD),
        a("Weighted Plank", Slot.ABS_BRACE, Kind.BODYWEIGHT),
        a("Dead Bug", Slot.ABS_BRACE, Kind.BODYWEIGHT),
        // Calves
        a("Standing Calf Raise", Slot.CALVES, Kind.MACHINE, M),
        a("Seated Calf Raise", Slot.CALVES, Kind.MACHINE, M),
        a("Single-Leg Dumbbell Calf Raise", Slot.CALVES, Kind.DUMBBELL, D),
        a("Leg Press Calf Raise", Slot.CALVES, Kind.PLATES_TWO, M),
    )

    /** For names not in the catalog. First match wins, so specific keys come first. */
    private val KEYS: List<Pair<List<String>, Slot>> = listOf(
        listOf("paused squat", "pause squat", "front squat", "high bar", "safety bar", "ssb", "pin squat", "tempo squat", "box squat") to Slot.SQUAT_VAR,
        listOf("leg press", "hack squat", "goblet", "split squat", "lunge", "step up", "step-up", "belt squat", "pendulum") to Slot.QUAD_COMPOUND,
        listOf("leg extension", "seated leg raise", "leg lift", "sissy", "reverse nordic", "spanish squat") to Slot.QUAD_ISO,
        listOf("calf") to Slot.CALVES,
        listOf("rdl", "romanian", "stiff leg", "stiff-leg", "good morning", "back extension", "hyperextension", "pull-through", "pull through", "reverse hyper") to Slot.HINGE,
        listOf("nordic", "leg curl", "hamstring curl", "ham curl", "glute ham", "glute-ham") to Slot.HAM_CURL,
        listOf("hip thrust", "glute bridge", "glute kickback") to Slot.GLUTES,
        listOf("deadlift", "block pull", "rack pull") to Slot.DEADLIFT_VAR,
        listOf("squat") to Slot.SQUAT_VAR,
        listOf("hanging leg", "leg raise", "knee raise", "reverse crunch", "captain", "toes to bar") to Slot.ABS_LEG,
        listOf("crunch", "sit-up", "situp", "sit up") to Slot.ABS_FLEX,
        listOf("plank", "ab wheel", "rollout", "pallof", "dead bug", "hollow", "suitcase", "woodchop", "anti-rotation") to Slot.ABS_BRACE,
        listOf("core", "abs", "ab work") to Slot.ABS_FLEX,
        listOf("rear delt", "reverse fly", "reverse flye", "face pull", "pull-apart", "pull apart", "reverse pec") to Slot.REAR_DELT,
        listOf("lateral", "side raise", "upright row") to Slot.LATERAL,
        listOf("overhead tricep", "overhead extension", "skull", "french press", "tricep extension", "triceps extension") to Slot.TRI_OVERHEAD,
        listOf("kickback", "pushdown", "push-down", "pressdown", "jm press", "tricep", "triceps") to Slot.TRI_PRESSDOWN,
        listOf("forearm", "wrist", "reverse curl", "farmer", "dead hang", "grip") to Slot.FOREARMS,
        listOf("curl") to Slot.BICEPS,
        listOf("pulldown", "pull-down", "pull down", "pull-up", "pull up", "pullup", "chin", "pullover") to Slot.V_PULL,
        listOf("row") to Slot.ROW,
        listOf("close grip bench", "close-grip bench", "larsen", "spoto", "floor press", "pin press", "paused bench", "pause bench") to Slot.BENCH_VAR,
        listOf("fly", "flye", "pec deck", "crossover") to Slot.CHEST_FLY,
        listOf("overhead", "ohp", "shoulder press", "military", "push press", "arnold") to Slot.OHP,
        listOf("incline", "decline", "dumbbell press", "db press", "chest press", "push-up", "push up", "pushup", "dip") to Slot.CHEST_PRESS,
        listOf("bench") to Slot.BENCH_VAR,
    )

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9-]+"), " ").trim()

    /** Key at the start of a word, so "row" doesn't match "narrow" and "dip" doesn't match "hardip". */
    private fun hasKey(n: String, key: String) = Regex("(^|[^a-z])" + Regex.escape(key)).containsMatchIn(n)

    private fun catalogEntry(name: String): Alt? {
        val n = norm(name)
        return CATALOG.firstOrNull { norm(it.name) == n }
    }

    fun slotOf(name: String): Slot? {
        catalogEntry(name)?.let { return it.slot }
        val n = norm(name)
        return KEYS.firstOrNull { (keys, _) -> keys.any { hasKey(n, it) } }?.second
    }

    /**
     * The equipment an exercise needs. Catalog entries are exact; otherwise guessed from the name and
     * how it's logged. Returns only what can be told: an unknown "Machine" exercise needs machines.
     */
    fun gearFor(name: String, kind: Kind? = null): Set<Gear> {
        catalogEntry(name)?.let { return it.gear }
        val n = norm(name)
        val g = mutableSetOf<Gear>()
        if (hasKey(n, "cable") || hasKey(n, "pulldown") || hasKey(n, "pushdown") || hasKey(n, "face pull")) g += Gear.CABLE
        if (hasKey(n, "band")) g += Gear.BANDS
        if (listOf("machine", "pec deck", "leg press", "hack squat", "leg extension", "leg curl", "smith", "pendulum", "belt squat").any { hasKey(n, it) }) g += Gear.MACHINE
        if (listOf("pull-up", "pull up", "pullup", "chin", "hanging", "dip", "dead hang").any { hasKey(n, it) }) g += Gear.PULLUP
        if (g.isEmpty()) when (kind) {
            Kind.BARBELL -> g += Gear.BARBELL
            Kind.DUMBBELL -> g += Gear.DUMBBELL
            Kind.PLATES_ONE, Kind.PLATES_TWO -> g += Gear.MACHINE
            Kind.MACHINE -> g += if (hasKey(n, "lat") || hasKey(n, "crunch") || hasKey(n, "crossover")) Gear.CABLE else Gear.MACHINE
            else -> {
                if (hasKey(n, "barbell")) g += Gear.BARBELL
                if (hasKey(n, "dumbbell") || hasKey(n, "db")) g += Gear.DUMBBELL
            }
        }
        return g
    }

    fun missingGear(name: String, kind: Kind?, have: Set<Gear>): Set<Gear> = gearFor(name, kind) - have

    /** How it's logged when picked: the catalog's type, else a guess from the name. */
    fun kindFor(name: String): Kind? = catalogEntry(name)?.kind

    /**
     * Swaps for [name], closest first: same slot, then the rest of its group; within each, ones the
     * athlete can do (with [have]) before ones that need missing equipment. [exclude]: names to leave out,
     * like the other exercises already on that day.
     */
    fun similar(name: String, have: Set<Gear>, exclude: Collection<String> = emptyList()): List<Option> {
        val slot = slotOf(name) ?: return emptyList()
        val skip = (exclude + name).map(::norm).toSet()
        val seen = HashSet<String>()
        return CATALOG
            .filter { it.slot.group == slot.group && norm(it.name) !in skip && seen.add(norm(it.name)) }
            .map { Option(it, it.slot == slot, it.gear - have) }
            .sortedWith(compareBy({ !it.sameSlot }, { !it.available }))
    }

    /** The best swap the athlete can actually do, or null. Used to replace suggestions that need missing gear. */
    fun bestAvailable(name: String, have: Set<Gear>, exclude: Collection<String> = emptyList()): Alt? =
        similar(name, have, exclude).firstOrNull { it.available && it.sameSlot }?.alt
            ?: similar(name, have, exclude).firstOrNull { it.available }?.alt

    fun gearText(g: Set<Gear>) = g.joinToString(" and ") { it.label.lowercase() }
}
