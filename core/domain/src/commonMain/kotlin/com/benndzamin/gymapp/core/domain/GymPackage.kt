package com.benndzamin.gymapp.core.domain

/** Opcije koje glavni admin može uključiti ili isključiti za svaku teretanu. */
enum class GymOption(val key: String, val label: String) {
    BRANDING("branding", "Logo i boje teretane"),
    ENTRY_HISTORY("entryHistory", "Historija ulazaka za člana"),
    INSIDE_NOW("insideNow", "Ko je trenutno unutra"),
    STATISTICS("statistics", "Statistika"),
    EXPIRY_REMINDER("expiryReminder", "Podsjetnik prije isteka"),
    MEMBER_PHOTOS("memberPhotos", "Fotografije članova"),
    PHONE_ICON("phoneIcon", "Ikona teretane na telefonu"),
    ONLINE_PAYMENT("onlinePayment", "Online plaćanje"),
    OWN_APP("ownApp", "Vlastito ime i ikona na Google Playu"),
    ;

    companion object {
        fun fromKey(key: Any?): GymOption? = entries.firstOrNull { it.key == key }
    }
}

enum class EntryCodeType(val key: String, val label: String) {
    QR("qr", "QR kod"),
    BARCODE("barcode", "Bar kod"),
    ;

    companion object {
        fun fromKey(key: Any?): EntryCodeType = entries.firstOrNull { it.key == key } ?: QR
    }
}

/** Paket je početna postavka. Glavni admin zatim može mijenjati pojedine opcije jedne teretane. */
enum class GymPackage(val key: String, val label: String) {
    FREE("free", "Free"),
    BASIC("basic", "Basic"),
    PRO("pro", "Pro"),
    FULL("full", "Full"),
    ;

    /** Postavke paketa dok ih glavni admin ne izmijeni. */
    val defaults: GymSettings
        get() = when (this) {
            FREE -> GymSettings(options = emptySet(), ads = true, maxWorkers = 0, maxMembers = 50)
            BASIC -> GymSettings(options = setOf(GymOption.BRANDING), ads = false, maxWorkers = 1, maxMembers = null)
            PRO -> GymSettings(options = PRO_OPTIONS, ads = false, maxWorkers = 5, maxMembers = null)
            FULL -> GymSettings(options = GymOption.entries.toSet(), ads = false, maxWorkers = null, maxMembers = null)
        }

    companion object {
        private val PRO_OPTIONS = GymOption.entries.toSet() - GymOption.ONLINE_PAYMENT - GymOption.OWN_APP

        fun fromKey(key: Any?): GymPackage? = entries.firstOrNull { it.key == key }
    }
}

/** Šta jedna teretana ima. `null` kod ograničenja znači bez ograničenja. */
data class GymSettings(
    val options: Set<GymOption>,
    val ads: Boolean,
    val maxWorkers: Int?,
    val maxMembers: Int?,
    val entryCode: EntryCodeType = EntryCodeType.QR,
) {
    fun has(option: GymOption): Boolean = option in options

    fun with(option: GymOption, enabled: Boolean): GymSettings =
        copy(options = if (enabled) options + option else options - option)

    /** Vrsta koda za ulaz je izbor teretane, pa ne čini paket prilagođenim. */
    fun isCustomizedFrom(preset: GymSettings): Boolean = copy(entryCode = preset.entryCode) != preset

    /**
     * Kad se paket izmijeni iz [old] u [new], teretana dobije izmjenu, ali zadrži sve što joj je
     * glavni admin posebno podesio.
     */
    fun rebased(old: GymSettings, new: GymSettings): GymSettings = copy(
        options = GymOption.entries.filter { if (has(it) == old.has(it)) new.has(it) else has(it) }.toSet(),
        ads = if (ads == old.ads) new.ads else ads,
        maxWorkers = if (maxWorkers == old.maxWorkers) new.maxWorkers else maxWorkers,
        maxMembers = if (maxMembers == old.maxMembers) new.maxMembers else maxMembers,
    )

    fun canAddWorker(current: Int): Boolean = maxWorkers == null || current < maxWorkers
    fun canAddMember(current: Int): Boolean = maxMembers == null || current < maxMembers

    /** Zapis u bazi. Pravila baze (firestore.rules) čitaju ova imena polja. */
    fun toMap(): Map<String, Any> = mapOf(
        "options" to options.sorted().map { it.key },
        "ads" to ads,
        "maxWorkers" to (maxWorkers ?: UNLIMITED),
        "maxMembers" to (maxMembers ?: UNLIMITED),
        "entryCode" to entryCode.key,
    )

    companion object {
        private const val UNLIMITED = -1

        /** Nepoznate opcije se preskaču, a za polje koje nedostaje važi Free. */
        fun fromMap(map: Map<*, *>?): GymSettings {
            val fallback = GymPackage.FREE.defaults
            if (map == null) return fallback
            return GymSettings(
                options = (map["options"] as? List<*>)?.mapNotNull { GymOption.fromKey(it) }?.toSet() ?: fallback.options,
                ads = map["ads"] as? Boolean ?: fallback.ads,
                maxWorkers = limit(map["maxWorkers"], fallback.maxWorkers),
                maxMembers = limit(map["maxMembers"], fallback.maxMembers),
                entryCode = EntryCodeType.fromKey(map["entryCode"]),
            )
        }

        private fun limit(value: Any?, fallback: Int?): Int? {
            val number = (value as? Number)?.toInt() ?: return fallback
            return if (number < 0) null else number
        }
    }
}
