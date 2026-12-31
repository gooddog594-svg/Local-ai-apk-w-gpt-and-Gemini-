package com.localai.workspace

import android.content.Context

/** Serialize reservations and durably record them before a provider can be invoked. */
internal class CloudAttemptLedger(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("cloud_attempt_budget", Context.MODE_PRIVATE)

    private fun nowDay() = CloudAttemptBudget.utcDay(System.currentTimeMillis())

    private fun read(day: Long): CloudAttemptBudget =
        CloudAttemptBudget(prefs.getLong("day", day), prefs.getInt("attempts", 0), prefs.getInt("limit", 0)).onDay(day)

    fun snapshot(): CloudAttemptBudget = synchronized(lock) { read(nowDay()) }

    fun setLimit(limit: Int): CloudAttemptBudget = synchronized(lock) {
        require(limit in 0..1000)
        val updated = read(nowDay()).copy(limit = limit)
        persist(updated)
        updated
    }

    fun reserve(): CloudAttemptBudget = synchronized(lock) {
        val day = nowDay()
        val next = read(day).reserve(day)
        persist(next)
        next
    }

    private fun persist(state: CloudAttemptBudget) {
        check(prefs.edit().putLong("day", state.day).putInt("attempts", state.attempts)
            .putInt("limit", state.limit).commit()) { "Could not save online request budget; no request sent" }
    }

    companion object { private val lock = Any() }
}
