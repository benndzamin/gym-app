package com.benndzamin.gymapp.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EntryCodeTest {
    @Test
    fun qrRoundTrip() {
        val text = EntryCode.qr("abcDEF1234567", "46119246")
        assertEquals("GYM1.abcDEF1234567.46119246", text)
        assertEquals(EntryCode.ByUid("abcDEF1234567", "46119246"), EntryCode.parse(text))
    }

    @Test
    fun barcodeRoundTripAndEvenLength() {
        assertEquals("021446119246", EntryCode.barcode(214, "46119246"))
        for (no in listOf(1L, 214L, 9_999L, 10_000L, 123_456L, 1_234_567L)) {
            val text = EntryCode.barcode(no, "00000042")
            assertEquals(0, text.length % 2)
            assertEquals(EntryCode.ByMemberNo(no, "00000042"), EntryCode.parse(text))
        }
    }

    @Test
    fun otherCodesAreRejected() {
        // Bar kod s proizvoda (EAN-13) ima neparan broj cifara.
        for (raw in listOf("", "https://primjer.ba", "GYM1.abc.123", "GYM2.abc.12345678", "3871234567894", "12345678")) {
            assertNull(EntryCode.parse(raw), raw)
        }
    }
}
