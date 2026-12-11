package com.benndzamin.gymapp.feature.member

import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.OpeningHours
import java.time.LocalDateTime
import java.time.LocalTime

internal data class OpenStatus(val open: Boolean, val text: String)

internal fun todayIndex(now: LocalDateTime = LocalDateTime.now()): Int = now.dayOfWeek.value - 1 // 0 = ponedjeljak

private fun parse(t: String): LocalTime? = runCatching { LocalTime.parse(t.trim()) }.getOrNull()

internal fun GymInfo.openStatus(now: LocalDateTime = LocalDateTime.now()): OpenStatus {
    val today: OpeningHours = hours.getOrNull(todayIndex(now)) ?: return OpenStatus(false, "Radno vrijeme nije uneseno")
    val open = parse(today.open)
    val close = parse(today.close)
    if (today.closed || open == null || close == null) return OpenStatus(false, "Danas zatvoreno")
    val t = now.toLocalTime()
    return when {
        t.isBefore(open) -> OpenStatus(false, "Otvara se danas u ${today.open}")
        t.isBefore(close) -> OpenStatus(true, "Otvoreno danas do ${today.close}")
        else -> OpenStatus(false, "Zatvoreno, danas je radilo do ${today.close}")
    }
}
