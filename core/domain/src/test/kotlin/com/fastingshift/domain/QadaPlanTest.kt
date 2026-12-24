package com.fastingshift.domain

import com.fastingshift.domain.ramadan.Hijri
import com.fastingshift.domain.ramadan.QadaPlan
import com.fastingshift.domain.ramadan.QadaPlan.Pace
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class QadaPlanTest {
    // A Wednesday, well after Ramadan 1447 and before Ramadan 1448.
    private val today = LocalDate.of(2026, 6, 3)

    @Test fun `nothing remaining has no plan`() {
        assertNull(QadaPlan.estimate(0, Pace.TWO_A_WEEK, today))
    }

    @Test fun `two a week lands on the fourth Monday or Thursday`() {
        val e = assertNotNull(QadaPlan.estimate(4, Pace.TWO_A_WEEK, today))
        // Thu 4, Mon 8, Thu 11, Mon 15 June.
        assertEquals(LocalDate.of(2026, 6, 15), e.finish)
        assertTrue(e.finish.dayOfWeek in setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))
        assertEquals(true, e.beforeNextRamadan)
    }

    @Test fun `faster pace finishes sooner and never on today`() {
        val slow = assertNotNull(QadaPlan.estimate(6, Pace.ONE_A_WEEK, today)).finish
        val fast = assertNotNull(QadaPlan.estimate(6, Pace.THREE_A_WEEK, today)).finish
        assertTrue(fast.isBefore(slow))
        val monday = LocalDate.of(2026, 6, 8)
        assertTrue(assertNotNull(QadaPlan.estimate(1, Pace.ONE_A_WEEK, monday)).finish.isAfter(monday))
    }

    @Test fun `Ramadan and Eid days are skipped`() {
        val ramadanStart = assertNotNull(Hijri.toGregorian(1448, com.fastingshift.domain.ramadan.HijriMonth.RAMADAN, 1))
        val before = ramadanStart.minusDays(3)
        val e = assertNotNull(QadaPlan.estimate(3, Pace.THREE_A_WEEK, before))
        assertFalse(Hijri.isRamadan(e.finish))
        assertTrue(e.finish.isAfter(ramadanStart.plusDays(29)), "the plan resumes after Ramadan and Eid")
        assertEquals(false, e.beforeNextRamadan)
    }

    @Test fun `next Ramadan is the coming one`() {
        val next = assertNotNull(QadaPlan.nextRamadanStart(today))
        assertTrue(next.isAfter(today))
        assertTrue(Hijri.isRamadan(next))
        assertFalse(Hijri.isRamadan(next.minusDays(1)))
    }
}
