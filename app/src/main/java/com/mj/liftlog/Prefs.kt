package com.mj.liftlog

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** User settings, backed by SharedPreferences and observable by Compose. */
object Prefs {
    private lateinit var sp: SharedPreferences

    var unit by mutableStateOf("lb")
        private set
    var useRir by mutableStateOf(false)
        private set
    var restSeconds by mutableIntStateOf(180)
        private set
    var autoTimer by mutableStateOf(true)
        private set
    private var barLb by mutableStateOf(45.0)
    private var barKg by mutableStateOf(20.0)
    private var platesLb by mutableStateOf("45, 35, 25, 10, 5, 2.5")
    private var platesKg by mutableStateOf("25, 20, 15, 10, 5, 2.5, 1.25")

    /** Training blocks: on/off, the Monday week 1 began (epoch day), and weeks per block incl. the deload. */
    var blockEnabled by mutableStateOf(false)
        private set

    /** Write the on-device AI summary as soon as a review opens (when the model is ready). */
    var aiAuto by mutableStateOf(true)
        private set
    /** Equipment the athlete has; swaps and suggestions stick to it. Cables off: this gym has none. */
    var gear by mutableStateOf(Alternatives.Gear.ALL - Alternatives.Gear.CABLE)
        private set
    var blockStart by mutableStateOf(0L)
        private set
    var blockWeeks by mutableIntStateOf(5)
        private set

    fun init(ctx: Context) {
        if (::sp.isInitialized) return
        sp = ctx.applicationContext.getSharedPreferences("liftlog", Context.MODE_PRIVATE)
        unit = sp.getString("unit", unit) ?: unit
        useRir = sp.getBoolean("useRir", useRir)
        restSeconds = sp.getInt("restSeconds", restSeconds)
        autoTimer = sp.getBoolean("autoTimer", autoTimer)
        barLb = sp.getString("barLb", null)?.toDoubleOrNull() ?: barLb
        barKg = sp.getString("barKg", null)?.toDoubleOrNull() ?: barKg
        platesLb = sp.getString("platesLb", platesLb) ?: platesLb
        platesKg = sp.getString("platesKg", platesKg) ?: platesKg
        blockEnabled = sp.getBoolean("blockEnabled", blockEnabled)
        aiAuto = sp.getBoolean("aiAuto", aiAuto)
        gear = Alternatives.Gear.parse(sp.getString("gear", null)) ?: gear
        blockStart = sp.getLong("blockStart", blockStart)
        blockWeeks = sp.getInt("blockWeeks", blockWeeks)
    }

    fun updateGear(v: Set<Alternatives.Gear>) { gear = v; sp.edit().putString("gear", Alternatives.Gear.join(v)).apply() }
    fun updateAiAuto(v: Boolean) { aiAuto = v; sp.edit().putBoolean("aiAuto", v).apply() }
    fun updateBlockEnabled(v: Boolean) { blockEnabled = v; sp.edit().putBoolean("blockEnabled", v).apply() }
    fun updateBlockStart(epochDay: Long) { blockStart = epochDay; sp.edit().putLong("blockStart", epochDay).apply() }
    fun updateBlockWeeks(v: Int) { blockWeeks = v; sp.edit().putInt("blockWeeks", v).apply() }

    /** Week 1 of a block as set up when it started: a working e1RM (or bodyweight) per exercise. */
    data class StartLift(val e1rm: Double?, val unit: String, val bodyweight: Boolean, val why: String)
    data class BlockPlan(val created: Long, val lifts: Map<Long, StartLift>)

    fun saveBlockPlan(created: Long, unit: String, lifts: List<BlockStart.Lift>) {
        val arr = org.json.JSONArray()
        lifts.filter { it.e1rm != null || it.bodyweight }.forEach { l ->
            arr.put(org.json.JSONObject().apply {
                put("id", l.exerciseId)
                if (l.e1rm != null) put("e1", l.e1rm)
                put("unit", unit)
                put("bw", l.bodyweight)
                put("why", l.why)
            })
        }
        val o = org.json.JSONObject().put("created", created).put("lifts", arr)
        sp.edit().putString("blockPlan", o.toString()).apply()
    }

    fun blockPlan(): BlockPlan? = runCatching {
        val o = org.json.JSONObject(sp.getString("blockPlan", null) ?: return null)
        val arr = o.getJSONArray("lifts")
        val lifts = (0 until arr.length()).associate { i ->
            val l = arr.getJSONObject(i)
            l.getLong("id") to StartLift(
                if (l.has("e1")) l.getDouble("e1") else null, l.getString("unit"), l.getBoolean("bw"), l.getString("why"),
            )
        }
        BlockPlan(o.getLong("created"), lifts)
    }.getOrNull()

    val isKg get() = unit == "kg"
    val bar get() = if (isKg) barKg else barLb
    val platesText get() = if (isKg) platesKg else platesLb
    val plates: List<Double>
        get() = platesText.split(',', ' ').mapNotNull { it.trim().toDoubleOrNull() }.filter { it > 0 }
    /** Increment for the +/- buttons and for rounding percentages. */
    val step get() = if (isKg) 2.5 else 5.0

    fun updateUnit(v: String) { unit = v; sp.edit().putString("unit", v).apply() }
    fun updateUseRir(v: Boolean) { useRir = v; sp.edit().putBoolean("useRir", v).apply() }
    fun updateRestSeconds(v: Int) { restSeconds = v; sp.edit().putInt("restSeconds", v).apply() }
    fun updateAutoTimer(v: Boolean) { autoTimer = v; sp.edit().putBoolean("autoTimer", v).apply() }

    fun updateBar(v: Double) {
        if (isKg) { barKg = v; sp.edit().putString("barKg", v.toString()).apply() }
        else { barLb = v; sp.edit().putString("barLb", v.toString()).apply() }
    }

    fun updatePlates(text: String) {
        if (isKg) { platesKg = text; sp.edit().putString("platesKg", text).apply() }
        else { platesLb = text; sp.edit().putString("platesLb", text).apply() }
    }
}
