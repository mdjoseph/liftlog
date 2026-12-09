package com.mj.liftlog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Undo for the plan review's "Apply changes". It lasts until anything else in the app changes
 * (a manual plan edit, a logged set), so undoing can never wipe out later work.
 */
object PlanUndo {
    private var snapshot by mutableStateOf<List<PlanDay>?>(null)
    var count by mutableStateOf(0)
        private set
    private var atVersion = -1

    fun apply(store: Store, changes: List<PlanChanges.Change>): Int {
        val before = store.db.planDays()
        val n = store.db.applyPlanChanges(changes)
        store.changed()
        if (n > 0) {
            snapshot = before
            count = n
            atVersion = store.version
        }
        return n
    }

    fun available(store: Store) = snapshot != null && store.version == atVersion

    fun undo(store: Store) {
        val s = snapshot ?: return
        if (!available(store)) return
        store.db.restorePlanItems(s)
        snapshot = null
        store.changed()
    }
}
