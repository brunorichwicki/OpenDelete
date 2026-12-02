package com.opendelete.app.domain

import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

object ReminderMath {
    /** Tempo até a próxima ocorrência de [day] às [hour]:[minute] (sempre no futuro). */
    fun initialDelay(now: ZonedDateTime, day: DayOfWeek, hour: Int, minute: Int): Duration {
        var next = now.with(TemporalAdjusters.nextOrSame(day))
            .withHour(hour)
            .withMinute(minute)
            .withSecond(0)
            .withNano(0)
        if (!next.isAfter(now)) {
            next = next.plusWeeks(1)
        }
        return Duration.between(now, next)
    }
}
