package com.benndzamin.gymapp.core.domain

/** Sadržaj koda koji član pokaže. Kod se mijenja svakih 30 s, a [ByUid] služi i kao lični kod bez teretane. */
sealed interface EntryCode {
    val code: String

    /** QR: `GYM1.<uid>.<8 cifara>`. */
    data class ByUid(val uid: String, override val code: String) : EntryCode

    /** Bar kod: broj člana i 8 cifara. Bar kod je kratak, pa ne može nositi cijeli uid. */
    data class ByMemberNo(val memberNo: Long, override val code: String) : EntryCode

    companion object {
        private const val PREFIX = "GYM1"
        private const val CODE_DIGITS = 8
        private const val MIN_MEMBER_DIGITS = 4
        private val QR = Regex("$PREFIX\\.([A-Za-z0-9_-]{1,128})\\.(\\d{$CODE_DIGITS})")
        private val BARCODE = Regex("((?:\\d\\d){2,6})(\\d{$CODE_DIGITS})")

        fun qr(uid: String, code: String): String = "$PREFIX.$uid.$code"

        /** Broj cifara je uvijek paran, jer Code 128 tada stavlja dvije cifre u jedan znak. */
        fun barcode(memberNo: Long, code: String): String {
            val number = memberNo.toString().padStart(MIN_MEMBER_DIGITS, '0')
            return (if (number.length % 2 == 0) number else "0$number") + code
        }

        fun parse(raw: String): EntryCode? {
            val text = raw.trim()
            QR.matchEntire(text)?.let { return ByUid(it.groupValues[1], it.groupValues[2]) }
            BARCODE.matchEntire(text)?.let { return ByMemberNo(it.groupValues[1].toLong(), it.groupValues[2]) }
            return null
        }
    }
}
