package com.benndzamin.gymapp.core.data.qr

import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Rotirajući kod za ulaz (TOTP, RFC 6238, HMAC-SHA256, 8 cifara, 30 s).
 * Mora računati isto kao server: functions/src/totp.ts.
 */
object Totp {
    const val STEP_SECONDS = 30L
    const val DIGITS = 8
    const val PREFIX = "GYM1"

    fun stepFor(epochMillis: Long): Long = epochMillis / 1000 / STEP_SECONDS

    /** Koliko je još sekundi ostalo do sljedećeg koda. */
    fun secondsLeft(epochMillis: Long): Int = (STEP_SECONDS - (epochMillis / 1000) % STEP_SECONDS).toInt()

    fun code(secret: ByteArray, step: Long): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array())
        val offset = hash.last().toInt() and 0x0f
        val binary = ((hash[offset].toInt() and 0x7f) shl 24) or
            ((hash[offset + 1].toInt() and 0xff) shl 16) or
            ((hash[offset + 2].toInt() and 0xff) shl 8) or
            (hash[offset + 3].toInt() and 0xff)
        var mod = 1
        repeat(DIGITS) { mod *= 10 }
        return (binary % mod).toString().padStart(DIGITS, '0')
    }

    /** Rastavlja sadržaj QR koda na (uid, kod); null ako to nije naš QR. */
    fun parsePayload(payload: String): Pair<String, String>? {
        val match = PAYLOAD_REGEX.matchEntire(payload.trim()) ?: return null
        return match.groupValues[1] to match.groupValues[2]
    }

    /** Korak kojem kod odgovara (uz toleranciju ±1 korak) ili null. */
    fun matchStep(secret: ByteArray, code: String, epochMillis: Long): Long? {
        val now = stepFor(epochMillis)
        return (now - 1..now + 1).firstOrNull { code(secret, it) == code }
    }

    private val PAYLOAD_REGEX = Regex("$PREFIX\\.([A-Za-z0-9_-]{1,128})\\.(\\d{$DIGITS})")

    fun payload(uid: String, secret: ByteArray, epochMillis: Long): String =
        "$PREFIX.$uid.${code(secret, stepFor(epochMillis))}"
}
