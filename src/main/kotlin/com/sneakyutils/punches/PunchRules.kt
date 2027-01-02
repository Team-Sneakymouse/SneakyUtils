package com.sneakyutils.punches

import java.util.UUID

/**
 * Who has punched whom how often lately. The first [FREE] punches at somebody do nothing; whoever keeps swinging hurts
 * them. [REST_MILLIS] without a punch at them and the free ones are back.
 */
internal class PunchRules(private val now: () -> Long) {
    private class Streak(var punches: Int, var last: Long)

    private val streaks = HashMap<UUID, HashMap<UUID, Streak>>()

    /** Counts a punch of [puncher]'s at [target]: true when it is one of the free ones, that do nothing. */
    fun isFree(puncher: UUID, target: UUID): Boolean {
        val time = now()
        val theirs = streaks.getOrPut(puncher) { HashMap() }
        theirs.values.removeIf { time - it.last >= REST_MILLIS }
        val streak = theirs.getOrPut(target) { Streak(0, time) }
        streak.last = time
        if (streak.punches >= FREE) return false
        streak.punches++
        return true
    }

    fun forget(puncher: UUID) {
        streaks.remove(puncher)
    }

    companion object {
        const val FREE = 5
        const val REST_MILLIS = 60_000L
    }
}
