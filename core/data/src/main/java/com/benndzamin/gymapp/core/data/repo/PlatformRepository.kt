package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.AuditEntry
import com.benndzamin.gymapp.core.data.model.BlockedAccount
import com.benndzamin.gymapp.core.data.model.Gym
import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.GymRequest
import com.benndzamin.gymapp.core.data.model.Member
import com.benndzamin.gymapp.core.data.model.PackagePreset
import com.benndzamin.gymapp.core.data.model.Person
import com.benndzamin.gymapp.core.data.model.StaffMember
import com.benndzamin.gymapp.core.data.util.millis
import com.benndzamin.gymapp.core.data.util.num
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.str
import com.benndzamin.gymapp.core.data.util.toGym
import com.benndzamin.gymapp.core.data.util.toGymRequest
import com.benndzamin.gymapp.core.data.util.toMap
import com.benndzamin.gymapp.core.data.util.toMember
import com.benndzamin.gymapp.core.data.util.toPerson
import com.benndzamin.gymapp.core.data.util.toStaffMember
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymSettings
import com.benndzamin.gymapp.core.domain.GymStatus
import com.benndzamin.gymapp.core.domain.RequestStatus
import com.benndzamin.gymapp.core.domain.StaffRole
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/** Radnje glavnog admina, za sve teretane. Pravila baze ih dopuštaju samo računu iz `platformAdmins`. */
@Singleton
class PlatformRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val accounts: AccountCreator,
) {
    private val gymsRef get() = db.collection("gyms")

    // ---- teretane ----

    fun gyms(): Flow<List<Gym>> = gymsRef.snapshots().map { snap ->
        snap.documents.map { it.toGym() }.sortedBy { it.info.name.lowercase() }
    }

    fun pendingRequests(): Flow<List<GymRequest>> =
        db.collection("gymRequests").whereEqualTo("status", RequestStatus.PENDING.key).snapshots()
            .map { snap -> snap.documents.map { it.toGymRequest() }.sortedBy { it.createdAt ?: Long.MAX_VALUE } }

    suspend fun approve(request: GymRequest, pkg: GymPackage) {
        val person = db.collection("users").document(request.uid).get().await().toPerson()
        val info = GymInfo(name = request.gymName, address = request.address, city = request.city, phone = request.phone)
        createGym(person, info, pkg, "Odobrena teretana ${request.gymName}") {
            update(db.collection("gymRequests").document(request.uid), "status", RequestStatus.APPROVED.key)
        }
    }

    suspend fun reject(request: GymRequest, reason: String) {
        val batch = db.batch()
        batch.update(
            db.collection("gymRequests").document(request.uid),
            mapOf("status" to RequestStatus.REJECTED.key, "reason" to reason.trim()),
        )
        batch.log("Odbijena prijava ${request.gymName}")
        batch.commit().await()
    }

    /** Glavni admin sam dodaje teretanu. Vlasnik dobije link da postavi lozinku. Vraća ID teretane. */
    suspend fun addGym(name: String, ownerName: String, ownerEmail: String, phone: String, pkg: GymPackage): String {
        val uid = accounts.findOrCreate(ownerName, ownerEmail, phone)
        val person = db.collection("users").document(uid).get().await().toPerson()
        return createGym(person, GymInfo(name = name.trim(), phone = phone.trim()), pkg, "Dodana teretana ${name.trim()}")
    }

    private suspend fun createGym(
        owner: Person,
        info: GymInfo,
        pkg: GymPackage,
        log: String,
        extra: WriteBatch.() -> Unit = {},
    ): String {
        if (owner.staffGymId != null) error("${owner.name} već ima ili radi u jednoj teretani.")
        val gymRef = gymsRef.document()
        val batch = db.batch()
        batch.set(
            gymRef,
            info.toMap() + mapOf(
                "status" to GymStatus.ACTIVE.key,
                "package" to pkg.key,
                "settings" to currentSettings(pkg).toMap(),
                "requestedPackage" to null,
                "ownerUid" to owner.uid,
                "ownerName" to owner.name,
                "ownerEmail" to owner.email,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            gymRef.collection("state").document("counters"),
            mapOf("workers" to 0, "members" to 0, "nextMemberNo" to 1L, "last" to ""),
        )
        batch.set(
            gymRef.collection("staff").document(owner.uid),
            ownerData(owner),
        )
        batch.update(db.collection("users").document(owner.uid), "staffGymId", gymRef.id)
        batch.extra()
        batch.log(log)
        batch.commit().await()
        return gymRef.id
    }

    /** Postavlja vlasnika. Dosadašnji vlasnik gubi pristup, a radnik ove teretane može postati vlasnik. */
    suspend fun setOwner(gym: Gym, name: String, email: String) {
        val uid = accounts.findOrCreate(name, email, "")
        replaceOwner(gym, uid, "${gym.info.name}: novi vlasnik")
    }

    /** Teretana ostaje bez vlasnika i dalje radi dok glavni admin ne postavi novog. */
    suspend fun removeOwner(gym: Gym) = replaceOwner(gym, null, "${gym.info.name}: uklonjen vlasnik ${gym.ownerName}")

    private suspend fun replaceOwner(gym: Gym, newUid: String?, log: String) {
        val gymRef = gymsRef.document(gym.id)
        val staffRef = gymRef.collection("staff")
        val countersRef = gymRef.collection("state").document("counters")
        val users = db.collection("users")
        db.runTransaction { tx ->
            // Prvo sva čitanja, jer Firestore to traži.
            val oldUid = tx.get(gymRef).str("ownerUid").ifBlank { null }
            val oldUser = oldUid?.let { tx.get(users.document(it)) }
            val newUser = newUid?.let { tx.get(users.document(it)) }
            val newStaff = newUid?.let { tx.get(staffRef.document(it)) }
            val workers = tx.get(countersRef).num("workers").toInt()
            if (newUser != null) {
                if (!newUser.exists()) error("Račun ne postoji.")
                if (newUid == oldUid) error("${newUser.str("name")} je već vlasnik.")
                val worksIn = newUser.getString("staffGymId")
                if (worksIn != null && worksIn != gym.id) error("${newUser.str("name")} već ima ili radi u drugoj teretani.")
            }

            if (oldUid != null) {
                tx.delete(staffRef.document(oldUid))
                if (oldUser?.getString("staffGymId") == gym.id) tx.update(oldUser.reference, "staffGymId", null)
                // Bez stare prijave može kasnije prijaviti drugu teretanu.
                tx.delete(db.collection("gymRequests").document(oldUid))
            }
            if (newUser != null) {
                tx.set(staffRef.document(newUser.id), ownerData(newUser.toPerson()))
                tx.update(newUser.reference, "staffGymId", gym.id)
                if (newStaff?.exists() == true) tx.update(countersRef, mapOf("workers" to workers - 1, "last" to newUser.id))
            }
            tx.update(
                gymRef,
                mapOf(
                    "ownerUid" to newUid.orEmpty(),
                    "ownerName" to newUser?.str("name").orEmpty(),
                    "ownerEmail" to newUser?.str("email").orEmpty(),
                ),
            )
            tx.set(db.collection("auditLog").document(), logData(log))
            null
        }.await()
    }

    private fun ownerData(owner: Person) = mapOf(
        "role" to StaffRole.OWNER.key,
        "name" to owner.name,
        "email" to owner.email,
        "canTakePayments" to true,
        "canEnterManually" to true,
        "addedAt" to FieldValue.serverTimestamp(),
    )


    /** Blokirana teretana ostaje sačuvana, ali u njoj niko ništa ne može raditi dok se ne odblokira. */
    suspend fun setStatus(gym: Gym, status: GymStatus) {
        val batch = db.batch()
        batch.update(gymsRef.document(gym.id), "status", status.key)
        batch.log((if (status == GymStatus.BLOCKED) "Blokirana" else "Odblokirana") + " teretana ${gym.info.name}")
        batch.commit().await()
    }

    /** Novi paket vraća sve opcije na postavke tog paketa. Vrsta koda za ulaz ostaje. */
    suspend fun setPackage(gym: Gym, pkg: GymPackage) {
        val settings = currentSettings(pkg).copy(entryCode = gym.settings.entryCode)
        val batch = db.batch()
        batch.update(
            gymsRef.document(gym.id),
            mapOf("package" to pkg.key, "settings" to settings.toMap(), "requestedPackage" to null),
        )
        batch.log("${gym.info.name}: paket ${pkg.label}")
        batch.commit().await()
    }

    suspend fun saveSettings(gym: Gym, settings: GymSettings) {
        val batch = db.batch()
        batch.update(gymsRef.document(gym.id), "settings", settings.toMap())
        batch.log("${gym.info.name}: izmijenjene opcije")
        batch.commit().await()
    }

    /**
     * Briše teretanu i sve njene podatke. Računi ljudi ostaju, ali bez ove teretane.
     * Teretana se prvo blokira, a dokument teretane briše zadnji, pa se prekinuto brisanje može ponoviti.
     */
    suspend fun deleteGym(gym: Gym) {
        val gymRef = gymsRef.document(gym.id)
        gymRef.update("status", GymStatus.BLOCKED.key).await()
        for ((collection, field) in listOf("members" to "homeGymId", "staff" to "staffGymId")) {
            detach(gymRef.collection(collection), field, gym.id)
        }
        for (name in listOf("checkins", "payments", "plans")) deleteAll(gymRef.collection(name))
        val batch = db.batch()
        batch.delete(gymRef.collection("state").document("counters"))
        batch.delete(gymRef)
        if (gym.ownerUid.isNotBlank()) batch.delete(db.collection("gymRequests").document(gym.ownerUid))
        batch.log("Obrisana teretana ${gym.info.name}")
        batch.commit().await()
    }

    /** Briše članove ili osoblje i istovremeno im u računu gasi teretanu. */
    private suspend fun detach(collection: CollectionReference, field: String, gymId: String) {
        while (true) {
            val docs = collection.limit(PAGE).get().await().documents
            if (docs.isEmpty()) return
            val users = docs.map { db.collection("users").document(it.id).get().await() }
            val batch = db.batch()
            users.filter { it.exists() && it.getString(field) == gymId }.forEach { batch.update(it.reference, field, null) }
            docs.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
    }

    private suspend fun deleteAll(collection: CollectionReference) {
        while (true) {
            val docs = collection.limit(PAGE).get().await().documents
            if (docs.isEmpty()) return
            val batch = db.batch()
            docs.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
    }

    // ---- klijenti ----

    /** Osobe po imenu. Pretraga radi u aplikaciji, jer Firestore ne može tražiti po dijelu imena. */
    fun people(limit: Long = 1_000): Flow<List<Person>> =
        db.collection("users").orderBy("nameLower").limit(limit).snapshots().map { snap -> snap.documents.map { it.toPerson() } }

    /** Null kad je račun obrisan. */
    fun person(uid: String): Flow<Person?> =
        db.collection("users").document(uid).snapshots().map { if (it.exists()) it.toPerson() else null }

    fun staffMember(gymId: String, uid: String): Flow<StaffMember?> =
        gymsRef.document(gymId).collection("staff").document(uid).snapshots().map { if (it.exists()) it.toStaffMember() else null }

    fun member(gymId: String, uid: String): Flow<Member?> =
        gymsRef.document(gymId).collection("members").document(uid).snapshots().map { if (it.exists()) it.toMember() else null }

    /** Ime i telefon stoje i u teretanama, pa se svuda mijenjaju u istom koraku. */
    suspend fun updatePerson(uid: String, name: String, phone: String) {
        val userRef = db.collection("users").document(uid)
        db.runTransaction { tx ->
            val person = tx.get(userRef).toPerson()
            val workGym = person.staffGymId?.let { tx.get(gymsRef.document(it)) }?.takeIf { it.exists() }
            val staff = workGym?.let { tx.get(it.reference.collection("staff").document(uid)) }?.takeIf { it.exists() }
            val member = person.homeGymId?.let { tx.get(gymsRef.document(it).collection("members").document(uid)) }?.takeIf { it.exists() }
            val data = mapOf("name" to name.trim(), "nameLower" to name.trim().lowercase(), "phone" to phone.trim())
            tx.update(userRef, data)
            member?.let { tx.update(it.reference, data) }
            staff?.let { tx.update(it.reference, "name", name.trim()) }
            if (workGym?.str("ownerUid") == uid) tx.update(workGym.reference, "ownerName", name.trim())
            tx.set(db.collection("auditLog").document(), logData("Izmijenjeni podaci: ${name.trim()}"))
            null
        }.await()
    }

    /** Ispravka datuma isteka bez uplate. Smije samo glavni admin. */
    suspend fun setActiveUntil(gymId: String, member: Member, until: Long) {
        val batch = db.batch()
        batch.update(gymsRef.document(gymId).collection("members").document(member.uid), "activeUntil", Timestamp(Date(until)))
        batch.log("Ispravljen datum članarine: ${member.name}")
        batch.commit().await()
    }

    suspend fun uidByEmail(email: String): String? = accounts.existing(email)

    /** Član koji ulazi bez potvrde e-maila, isto kao kad ga doda sama teretana. */
    suspend fun createMember(name: String, email: String, phone: String, gymId: String): NewLogin =
        accounts.createMember(name, email, phone, gymId)

    suspend fun addPerson(name: String, email: String, phone: String) {
        if (accounts.existing(email) != null) error("Račun s tim e-mailom već postoji.")
        accounts.findOrCreate(name, email, phone)
        val batch = db.batch()
        batch.log("Dodan klijent ${name.trim()}")
        batch.commit().await()
    }

    fun blockedAccounts(): Flow<List<BlockedAccount>> = db.collection("blocked").snapshots().map { snap ->
        snap.documents.map { BlockedAccount(it.id, it.str("name"), it.str("email"), it.getBoolean("deleted") == true) }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun block(person: Person) {
        val batch = db.batch()
        batch.block(person, deleted = false)
        batch.log("Blokiran klijent ${person.name}")
        batch.commit().await()
    }

    suspend fun unblock(account: BlockedAccount) {
        val batch = db.batch()
        batch.delete(db.collection("blocked").document(account.uid))
        batch.log("Vraćen pristup: ${account.name}")
        batch.commit().await()
    }

    /**
     * Briše podatke osobe i njeno članstvo. Samu prijavu (e-mail i lozinku) bez servera ne može
     * obrisati niko osim vlasnika računa, pa račun ostaje blokiran.
     */
    suspend fun deletePerson(person: Person) {
        val staffGymId = person.staffGymId
        val staffRef = staffGymId?.let { gymsRef.document(it).collection("staff").document(person.uid) }
        if (staffRef != null && staffRef.get().await().getString("role") == StaffRole.OWNER.key) {
            error("${person.name} je vlasnik teretane. Prvo postavi drugog vlasnika ili obriši teretanu.")
        }
        val memberRef = person.homeGymId?.let { gymsRef.document(it).collection("members").document(person.uid) }

        db.runTransaction { tx ->
            // Prvo sva čitanja, jer Firestore to traži.
            val staff = staffRef?.let { tx.get(it) }?.takeIf { it.exists() }
            val member = memberRef?.let { tx.get(it) }?.takeIf { it.exists() }
            val changes = mutableMapOf<String, MutableMap<String, Any>>()
            for ((doc, field) in listOf(staff to "workers", member to "members")) {
                if (doc == null) continue
                val path = doc.reference.parent.parent!!.collection("state").document("counters").path
                val count = tx.get(db.document(path)).num(field).toInt()
                changes.getOrPut(path) { mutableMapOf("last" to person.uid) }[field] = count - 1
            }
            changes.forEach { (path, data) -> tx.update(db.document(path), data) }
            staff?.let { tx.delete(it.reference) }
            member?.let { tx.delete(it.reference) }
            for (collection in listOf("users", "qrSecrets", "gymRequests", "gymAccounts")) {
                tx.delete(db.collection(collection).document(person.uid))
            }
            if (person.email.isNotBlank()) tx.delete(db.collection("emailIndex").document(person.email))
            tx.set(db.collection("blocked").document(person.uid), blockedData(person, deleted = true))
            tx.set(db.collection("auditLog").document(), logData("Obrisan klijent ${person.name}"))
            null
        }.await()
    }

    suspend fun sendResetLink(email: String) {
        auth.sendPasswordResetEmail(email).await()
    }

    // ---- paketi ----

    fun packages(): Flow<Map<GymPackage, PackagePreset>> = db.collection("packages").snapshots().map { it.toPresets() }

    /** Prije upisa se čita sa servera, da se ne upotrijebi stari paket iz keša. */
    private suspend fun currentSettings(pkg: GymPackage): GymSettings =
        db.collection("packages").get(Source.SERVER).await().toPresets().getValue(pkg).settings

    private fun QuerySnapshot.toPresets(): Map<GymPackage, PackagePreset> = GymPackage.entries.associateWith { pkg ->
        val doc = documents.firstOrNull { it.id == pkg.key }
        PackagePreset(
            pkg = pkg,
            price = (doc?.get("price") as? Number)?.toDouble(),
            settings = (doc?.get("settings") as? Map<*, *>)?.let { GymSettings.fromMap(it) } ?: pkg.defaults,
        )
    }

    /** Izmjena važi za sve teretane s ovim paketom, osim za ono što im je posebno podešeno. */
    suspend fun savePackage(preset: PackagePreset) {
        val old = currentSettings(preset.pkg)
        val gyms = gymsRef.whereEqualTo("package", preset.pkg.key).get().await().documents.map { it.toGym() }
        val batch = db.batch()
        batch.set(
            db.collection("packages").document(preset.pkg.key),
            mapOf("price" to preset.price, "settings" to preset.settings.toMap()),
        )
        gyms.forEach { batch.update(gymsRef.document(it.id), "settings", it.settings.rebased(old, preset.settings).toMap()) }
        batch.log("Izmijenjen paket ${preset.pkg.label}")
        batch.commit().await()
    }

    // ---- historija radnji ----

    fun auditLog(limit: Long = 50): Flow<List<AuditEntry>> =
        db.collection("auditLog").orderBy("at", Query.Direction.DESCENDING).limit(limit).snapshots()
            .map { snap -> snap.documents.map { AuditEntry(it.id, it.str("text"), it.millis("at")) } }

    /** Zapis o radnji koju je glavni admin uradio u nekoj teretani. */
    suspend fun record(text: String) {
        db.collection("auditLog").document().set(logData(text)).await()
    }

    private fun WriteBatch.log(text: String) {
        set(db.collection("auditLog").document(), logData(text))
    }

    private fun WriteBatch.block(person: Person, deleted: Boolean) {
        set(db.collection("blocked").document(person.uid), blockedData(person, deleted))
    }

    private fun logData(text: String) = mapOf(
        "text" to text,
        "by" to auth.currentUser?.uid.orEmpty(),
        "at" to FieldValue.serverTimestamp(),
    )

    private fun blockedData(person: Person, deleted: Boolean) =
        mapOf("name" to person.name, "email" to person.email, "deleted" to deleted, "at" to FieldValue.serverTimestamp())

    private companion object {
        const val PAGE = 200L
    }
}
