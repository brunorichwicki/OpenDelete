package com.opendelete.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZoneOffset
import java.time.ZonedDateTime

class ReminderMathTest {

    // 01/12/2026 é uma terça-feira.
    private val tuesday10h = ZonedDateTime.of(2026, 12, 1, 10, 0, 0, 0, ZoneOffset.UTC)

    @Test
    fun mesmoDiaMaisTarde() {
        val d = ReminderMath.initialDelay(tuesday10h, DayOfWeek.TUESDAY, 11, 30)
        assertEquals(Duration.ofMinutes(90), d)
    }

    @Test
    fun mesmoDiaHorarioJaPassou_vaiParaSemanaSeguinte() {
        val d = ReminderMath.initialDelay(tuesday10h, DayOfWeek.TUESDAY, 9, 0)
        assertEquals(Duration.ofDays(7).minusHours(1), d)
    }

    @Test
    fun horarioExato_vaiParaSemanaSeguinte() {
        val d = ReminderMath.initialDelay(tuesday10h, DayOfWeek.TUESDAY, 10, 0)
        assertEquals(Duration.ofDays(7), d)
    }

    @Test
    fun outroDiaDaSemana() {
        val d = ReminderMath.initialDelay(tuesday10h, DayOfWeek.SUNDAY, 19, 0)
        assertEquals(Duration.ofDays(5).plusHours(9), d)
    }
}
