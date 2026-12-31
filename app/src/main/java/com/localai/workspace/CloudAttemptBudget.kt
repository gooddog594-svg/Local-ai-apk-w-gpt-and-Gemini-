package com.localai.workspace

/** Local request-attempt counter, not a provider quota, bill or token estimate. */
internal data class CloudAttemptBudget(val day: Long, val attempts: Int, val limit: Int) {
    init {
        require(day >= 0 && attempts >= 0 && limit in 0..1000)
    }
    val canSend: Boolean get() = limit == 0 || attempts < limit

    fun onDay(currentDay: Long): CloudAttemptBudget {
        require(currentDay >= 0)
        // Moving the clock backwards must not reset a used budget.
        return if (currentDay > day) copy(day = currentDay, attempts = 0) else this
    }

    fun reserve(currentDay: Long): CloudAttemptBudget {
        val current = onDay(currentDay)
        check(current.canSend) { "Daily online chat attempt limit reached. Use local AI or wait for a new UTC day." }
        check(current.attempts < Int.MAX_VALUE) { "Online attempt count exhausted" }
        return current.copy(attempts = current.attempts + 1)
    }

    fun summary(): String = if (limit == 0) "$attempts online chat attempts · no local limit"
        else "$attempts / $limit online chat attempts"

    companion object {
        fun utcDay(nowMillis: Long): Long {
            require(nowMillis >= 0)
            return nowMillis / 86400000L
        }
    }
}
