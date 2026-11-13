package com.subtube.app

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** The arithmetic behind the habit tracker and its statistics. No Android, so it is tested directly. */
object Habits {
    fun key(id: String, day: LocalDate) = "$id|${day.toEpochDay()}"

    /** Whether [h] is meant to be done on [day]. Days before it existed never count. */
    fun planned(h: Habit, day: LocalDate) = day.dayOfWeek.value in h.days && day.toEpochDay() >= h.createdDay

    fun done(s: AppState, h: Habit, day: LocalDate) = key(h.id, day) in s.habitDone

    fun weekOf(day: LocalDate): List<LocalDate> {
        val monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return (0L..6L).map(monday::plusDays)
    }

    fun monthOf(day: LocalDate): List<LocalDate> = (1..day.lengthOfMonth()).map(day::withDayOfMonth)

    /** Share of that day's planned habits that were done, 0..1; null when nothing was planned. */
    fun dayRate(s: AppState, day: LocalDate): Float? {
        val planned = s.habits.filter { planned(it, day) }
        if (planned.isEmpty()) return null
        return planned.count { done(s, it, day) }.toFloat() / planned.size
    }

    class Tally(val done: Int, val planned: Int) {
        val rate get() = if (planned == 0) 0f else done.toFloat() / planned
    }

    /** One habit's score over [days], counting only days up to [today]. */
    fun tally(s: AppState, h: Habit, days: List<LocalDate>, today: LocalDate): Tally {
        val due = days.filter { !it.isAfter(today) && planned(h, it) }
        return Tally(due.count { done(s, h, it) }, due.size)
    }

    /** Everything planned over [days] up to [today], all habits together. */
    fun overall(s: AppState, days: List<LocalDate>, today: LocalDate): Tally {
        val each = s.habits.map { tally(s, it, days, today) }
        return Tally(each.sumOf { it.done }, each.sumOf { it.planned })
    }

    /**
     * Days in a row on which everything planned was done. Today only counts once it is complete,
     * so an unfinished today does not break yesterday's streak. Days with nothing planned are skipped.
     */
    fun streak(s: AppState, today: LocalDate): Int {
        var count = 0
        var day = today
        if (dayRate(s, today)?.let { it < 1f } == true) day = today.minusDays(1)
        repeat(400) {
            when (dayRate(s, day)) {
                null -> {}
                1f -> count++
                else -> return count
            }
            day = day.minusDays(1)
        }
        return count
    }
}
