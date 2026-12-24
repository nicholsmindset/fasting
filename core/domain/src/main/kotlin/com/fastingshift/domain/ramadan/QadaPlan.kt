package com.fastingshift.domain.ramadan

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * A gentle make-up plan for qada days: fast on fixed weekdays until the remaining days are done.
 * Days on which fasting isn't suggested (Ramadan, both Eids, the days of tashreeq) are skipped.
 * It is an estimate for planning, not a religious ruling, and it never schedules anything.
 */
object QadaPlan {
    enum class Pace(val days: Set<DayOfWeek>) {
        ONE_A_WEEK(setOf(DayOfWeek.MONDAY)),
        TWO_A_WEEK(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)),
        THREE_A_WEEK(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY)),
        ;

        val perWeek: Int get() = days.size
    }

    /**
     * @param finish the date of the last make-up day.
     * @param nextRamadan the first day of the next Ramadan (calculated), if known.
     */
    data class Estimate(val finish: LocalDate, val nextRamadan: LocalDate?) {
        /** Whether the plan finishes before the next Ramadan, or null if that date is unknown. */
        val beforeNextRamadan: Boolean? get() = nextRamadan?.let { finish.isBefore(it) }
    }

    /** Longest stretch searched; 30 days at one a week fits comfortably. */
    private const val HORIZON_DAYS = 3L * 366

    /**
     * When [remaining] make-up days would be done at [pace], starting the day after [today].
     * Returns null when nothing remains or the calendar is out of range.
     */
    fun estimate(remaining: Int, pace: Pace, today: LocalDate, offsetDays: Int = 0): Estimate? {
        if (remaining <= 0) return null
        var day = today
        var counted = 0
        val last = today.plusDays(HORIZON_DAYS)
        while (counted < remaining) {
            day = day.plusDays(1)
            if (day.isAfter(last)) return null
            if (day.dayOfWeek in pace.days && Sunnah.noFastReason(day, offsetDays) == null) counted++
        }
        return Estimate(day, nextRamadanStart(today, offsetDays))
    }

    /** The first day of the next Ramadan that starts after [today]. */
    fun nextRamadanStart(today: LocalDate, offsetDays: Int = 0): LocalDate? {
        val h = Hijri.of(today, offsetDays) ?: return null
        val thisYear = Hijri.toGregorian(h.year, HijriMonth.RAMADAN, 1, offsetDays)
        return if (thisYear != null && thisYear.isAfter(today)) thisYear
        else Hijri.toGregorian(h.year + 1, HijriMonth.RAMADAN, 1, offsetDays)
    }
}
