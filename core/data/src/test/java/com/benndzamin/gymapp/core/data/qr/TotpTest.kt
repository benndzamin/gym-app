package com.benndzamin.gymapp.core.data.qr

import org.junit.Assert.assertEquals
import org.junit.Test

class TotpTest {
    // Vektori iz RFC 6238 (SHA256).
    private val secret = "12345678901234567890123456789012".toByteArray(Charsets.US_ASCII)

    @Test
    fun rfcVectors() {
        assertEquals("46119246", Totp.code(secret, Totp.stepFor(59_000)))
        assertEquals("68084774", Totp.code(secret, Totp.stepFor(1_111_111_109_000)))
    }

    @Test
    fun codeIsAcceptedOneStepAroundItsTime() {
        val code = Totp.code(secret, 100)
        assertEquals(100L, Totp.matchStep(secret, code, 100 * 30_000L))
        assertEquals(100L, Totp.matchStep(secret, code, 101 * 30_000L))
        assertEquals(null, Totp.matchStep(secret, code, 103 * 30_000L))
    }
}
