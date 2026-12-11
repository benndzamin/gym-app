package com.benndzamin.gymapp.core.designsystem

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formatiranje datuma i vremena na bosanskom. */
object Fmt {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val locale = Locale.forLanguageTag("bs-BA")
    private val date = DateTimeFormatter.ofPattern("dd.MM.yyyy.", locale)
    private val shortDate = DateTimeFormatter.ofPattern("dd.MM.", locale)
    private val time = DateTimeFormatter.ofPattern("HH:mm", locale)
    private val dayLong = DateTimeFormatter.ofPattern("EEEE, d. MMMM", locale)

    fun date(millis: Long): String = date.format(Instant.ofEpochMilli(millis).atZone(zone))
    fun shortDate(millis: Long): String = shortDate.format(Instant.ofEpochMilli(millis).atZone(zone))
    fun time(millis: Long): String = time.format(Instant.ofEpochMilli(millis).atZone(zone))
    fun today(): String = dayLong.format(Instant.now().atZone(zone)).replaceFirstChar { it.uppercase() }
    fun km(amount: Double): String =
        if (amount % 1.0 == 0.0) "${amount.toLong()} KM" else String.format(locale, "%.2f KM", amount)
}
