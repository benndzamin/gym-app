package com.benndzamin.gymapp.core.domain

private val PLAIN = mapOf('č' to "c", 'ć' to "c", 'š' to "s", 'ž' to "z", 'đ' to "dj")

private fun plain(text: String): String = buildString {
    text.lowercase().forEach { append(PLAIN[it] ?: it) }
}

/**
 * Traži po dijelu imena, prezimena, teretane... Svaka upisana riječ mora biti u nekom od [fields], bilo kojim redom.
 * Kvačice nisu bitne: "halilovic" nađe "Halilović".
 */
fun matchesSearch(query: String, vararg fields: String?): Boolean {
    val text = plain(fields.filterNotNull().joinToString(" "))
    return plain(query).split(' ').filter { it.isNotBlank() }.all { it in text }
}
