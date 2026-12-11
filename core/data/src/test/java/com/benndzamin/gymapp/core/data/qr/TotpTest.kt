package com.benndzamin.gymapp.core.data.qr

import org.junit.Assert.assertEquals
import org.junit.Test

class TotpTest {
    // Isti vektori kao u functions/src/totp.test.ts (RFC 6238, SHA256).
    private val secret = "12345678901234567890123456789012".toByteArray(Charsets.US_ASCII)

    @Test
    fun rfcVectors() {
        assertEquals("46119246", Totp.code(secret, Totp.stepFor(59_000)))
        assertEquals("68084774", Totp.code(secret, Totp.stepFor(1_111_111_109_000)))
    }

    @Test
    fun payloadFormat() {
        val p = Totp.payload("abcDEF1234567", secret, 59_000)
        assertEquals("GYM1.abcDEF1234567.46119246", p)
    }
}
