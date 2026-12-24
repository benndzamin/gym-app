package com.benndzamin.gymapp.core.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchTest {
    private fun find(query: String) = matchesSearch(query, "Mirza Halilović", "mirza@primjer.ba", "Kula Fitness", null)

    @Test
    fun findsByAnyPart() {
        listOf("", "mir", "Halilović", "halilovic", "halilovic mirza", "kula", "mirza kula", "primjer.ba").forEach { assertTrue(find(it), it) }
        listOf("maja", "mirza most").forEach { assertFalse(find(it), it) }
    }

    @Test
    fun djWithoutDiacritics() = assertTrue(matchesSearch("djordje", "Đorđe"))
}
