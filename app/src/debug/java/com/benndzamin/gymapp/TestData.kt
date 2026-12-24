package com.benndzamin.gymapp

import android.content.Context
import com.benndzamin.gymapp.core.data.model.PackagePreset
import com.benndzamin.gymapp.core.data.repo.PlatformRepository
import com.benndzamin.gymapp.core.data.util.toGym
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymStatus
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Deset izmišljenih teretana za isprobavanje, s ID-om "proba-01" do "proba-10".
 *
 * Svaka osoba ima pravu prijavu s adresom proba-...@example.com i lozinkom [PASSWORD], bez potvrde e-maila,
 * da se vidi kako rade dozvole. Prijave su zapisane u `testAccounts`. Lozinka je svima poznata, pa se ovi
 * podaci moraju obrisati ([remove]) prije nego što aplikaciju počnu koristiti prave teretane.
 */
class TestData @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: FirebaseFirestore,
    private val platform: PlatformRepository,
) {
    /** Šta se trenutno radi, da se kod greške vidi gdje je stalo. */
    var step = ""
        private set

    private suspend fun <T> step(name: String, block: suspend () -> T): T {
        step = name
        return withTimeout(STEP_TIMEOUT_MS) { block() }
    }

    private val marks get() = db.collection("testAccounts")

    /**
     * Puni bazu samo jednom i vraća true ako je nešto dodano. Prekinuto punjenje se nastavi gdje je stalo,
     * a ono što glavni admin kasnije obriše ne vraća se.
     */
    suspend fun fill(onProgress: (done: Int, total: Int) -> Unit): Boolean {
        val marked = step("čitanje probnih prijava") { marks.get(Source.SERVER).await().documents }
        if (marked.any { it.id == FINISHED }) return false
        val uids = marked.associate { it.getString("email").orEmpty() to it.id }.toMutableMap()

        val packages = step("čitanje paketa") { platform.packages().first() }
        val total = GYMS.sumOf { it.people.size }
        var done = 0
        GYMS.forEachIndexed { i, gym ->
            onProgress(done, total)
            val people = gym.people.map { person ->
                val uid = uids.getOrPut(person.email) { step("nova prijava ${person.email}") { createLogin(person.email) } }
                person.also { it.uid = uid }
            }
            fillGym(i, gym, people, packages.getValue(gym.pkg)) { onProgress(++done, total) }
        }
        step("završetak") {
            marks.document(FINISHED).set(mapOf("email" to "proba-gotovo@example.com", "at" to FieldValue.serverTimestamp())).await()
        }
        return true
    }

    private suspend fun fillGym(index: Int, gym: TestGym, people: List<TestPerson>, preset: PackagePreset, onAdded: () -> Unit) {
        val gymRef = db.collection("gyms").document("proba-%02d".format(index + 1))
        val owner = people.first { it.job == Job.OWNER }
        val members = people.filter { it.job == Job.MEMBER }
        val gymExists = step("teretana ${gym.name}") { gymRef.get(Source.SERVER).await().exists() }
        if (!gymExists) {
            val batch = db.batch()
            batch.set(
                gymRef,
                mapOf(
                    "name" to "Proba ${index + 1}: ${gym.name}",
                    "address" to "Probna ulica ${index + 1}",
                    "city" to gym.city,
                    "phone" to "061 000 0%02d".format(index + 1),
                    "note" to "",
                    "status" to (if (gym.blocked) GymStatus.BLOCKED else GymStatus.ACTIVE).key,
                    "package" to gym.pkg.key,
                    "settings" to preset.settings.toMap(),
                    "requestedPackage" to null,
                    "ownerUid" to owner.uid,
                    "ownerName" to owner.name,
                    "ownerEmail" to owner.email,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(
                gymRef.collection("state").document("counters"),
                mapOf(
                    "workers" to people.count { it.job == Job.WORKER },
                    "members" to members.size,
                    "nextMemberNo" to members.size + 1L,
                    "last" to "",
                ),
            )
            PLANS.forEach { batch.set(gymRef.collection("plans").document(it.id), it.data()) }
            step("teretana ${gym.name}") { batch.commit().await() }
        }
        for (person in people) {
            // Osoba i njeno mjesto u teretani upisuju se u istom koraku, pa je dovoljno provjeriti profil.
            step("upis osobe ${person.email}") {
                if (!db.collection("users").document(person.uid).get(Source.SERVER).await().exists()) {
                    if (person.job == Job.MEMBER) addMember(gymRef, members.indexOf(person), person, owner) else addStaff(gymRef, person)
                }
            }
            onAdded()
        }
    }

    private suspend fun addStaff(gymRef: DocumentReference, person: TestPerson) {
        val batch = db.batch()
        batch.addUser(person, homeGymId = null, staffGymId = gymRef.id)
        batch.set(
            gymRef.collection("staff").document(person.uid),
            mapOf(
                "role" to if (person.job == Job.OWNER) "owner" else "worker",
                "name" to person.name,
                "email" to person.email,
                "canTakePayments" to person.canTakePayments,
                "canEnterManually" to person.canEnterManually,
                "addedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
    }

    /** Drugom članu članarina ističe za tri dana, trećem je istekla, a četvrti je blokiran. Ostalima važi. */
    private suspend fun addMember(gymRef: DocumentReference, index: Int, person: TestPerson, owner: TestPerson) {
        val plan = if (index % 4 == 3) PLANS[1] else PLANS[0]
        val daysLeft = when (index) {
            1 -> 3
            2 -> -20
            else -> plan.days - 1 - index
        }
        val until = Timestamp(Date(System.currentTimeMillis() + daysLeft * DAY_MS))
        val from = Timestamp(Date(System.currentTimeMillis() + (daysLeft - plan.days) * DAY_MS))
        val payment = gymRef.collection("payments").document()
        val batch = db.batch()
        batch.addUser(person, homeGymId = gymRef.id, staffGymId = null)
        batch.set(
            gymRef.collection("members").document(person.uid),
            mapOf(
                "name" to person.name,
                "nameLower" to person.name.lowercase(),
                "email" to person.email,
                "phone" to "",
                "memberNo" to index + 1L,
                "activeUntil" to until,
                "planId" to plan.id,
                "planName" to plan.name,
                "lastPaymentId" to payment.id,
                "joinedAt" to from,
            ),
        )
        batch.set(
            payment,
            mapOf(
                "uid" to person.uid,
                "memberName" to person.name,
                "planId" to plan.id,
                "planName" to plan.name,
                "price" to plan.price,
                "days" to plan.days,
                "method" to if (index % 3 == 0) "card" else "cash",
                "from" to from,
                "to" to until,
                "createdBy" to owner.uid,
                "createdByName" to owner.name,
                "createdAt" to from,
            ),
        )
        if (index == 3) {
            batch.set(
                db.collection("blocked").document(person.uid),
                mapOf("name" to person.name, "email" to person.email, "deleted" to false, "at" to FieldValue.serverTimestamp()),
            )
        }
        batch.commit().await()
    }

    private fun WriteBatch.addUser(person: TestPerson, homeGymId: String?, staffGymId: String?) {
        set(
            db.collection("users").document(person.uid),
            mapOf(
                "name" to person.name,
                "nameLower" to person.name.lowercase(),
                "email" to person.email,
                "phone" to "",
                "photoUrl" to null,
                "homeGymId" to homeGymId,
                "staffGymId" to staffGymId,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    // ---- prijave ----

    /** Ako je ranije pravljenje prekinuto, prijava možda već postoji s istom lozinkom, pa se iskoristi. */
    private suspend fun createLogin(email: String): String = asOther { auth, otherDb ->
        val user = try {
            auth.createUserWithEmailAndPassword(email, PASSWORD).await().user
        } catch (_: FirebaseAuthUserCollisionException) {
            auth.signInWithEmailAndPassword(email, PASSWORD).await().user
        } ?: error("Prijava $email nije napravljena.")
        val index = otherDb.collection("emailIndex").document(email)
        retryDenied { if (!index.get(Source.SERVER).await().exists()) index.set(mapOf("uid" to user.uid)).await() }
        marks.document(user.uid).set(mapOf("email" to email, "at" to FieldValue.serverTimestamp())).await()
        user.uid
    }

    /** Odmah nakon promjene prijave baza nakratko može vidjeti prethodnu osobu i odbiti upis. */
    private suspend fun retryDenied(block: suspend () -> Unit) {
        repeat(DENIED_RETRIES) { attempt ->
            try {
                return block()
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                delay(500L * (attempt + 1))
            }
        }
        block()
    }

    /** Odvojena Firebase instanca, da glavni admin ostane prijavljen. */
    private suspend fun <T> asOther(block: suspend (FirebaseAuth, FirebaseFirestore) -> T): T {
        val app = FirebaseApp.getApps(context).firstOrNull { it.name == APP_NAME }
            ?: FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, APP_NAME)
        val auth = FirebaseAuth.getInstance(app)
        return try {
            block(auth, FirebaseFirestore.getInstance(app))
        } finally {
            auth.signOut()
        }
    }

    // ---- brisanje ----

    /**
     * Briše samo probne teretane, ljude i njihove prijave. Ako je u probnu teretanu dodana prava osoba,
     * njen račun ostaje, samo više nije u toj teretani. Vraća adrese prijava kojima je lozinka u međuvremenu
     * promijenjena, jer se one mogu obrisati samo u Firebase konzoli.
     */
    suspend fun remove(): List<String> {
        for (i in 1..GYMS.size) {
            val gym = db.collection("gyms").document("proba-%02d".format(i)).get(Source.SERVER).await()
            if (gym.exists()) platform.deleteGym(gym.toGym())
        }
        val people = marks.get(Source.SERVER).await().documents.filter { it.id != FINISHED }
        val left = people.mapNotNull { mark -> mark.getString("email")?.takeUnless { removePerson(mark.id, it) } }
        marks.document(FINISHED).delete().await()
        return left
    }

    private suspend fun removePerson(uid: String, email: String): Boolean {
        val batch = db.batch()
        for (collection in listOf("users", "blocked", "qrSecrets", "gymAccounts", "gymRequests", "testAccounts")) {
            batch.delete(db.collection(collection).document(uid))
        }
        batch.delete(db.collection("emailIndex").document(email))
        batch.commit().await()
        return asOther { auth, _ ->
            try {
                auth.signInWithEmailAndPassword(email, PASSWORD).await().user?.delete()?.await()
                true
            } catch (_: FirebaseAuthInvalidUserException) {
                true
            } catch (_: FirebaseAuthInvalidCredentialsException) {
                false
            }
        }
    }

    private enum class Job { OWNER, WORKER, MEMBER }

    private class TestPerson(
        id: String,
        val name: String,
        val job: Job,
        val canTakePayments: Boolean = true,
        val canEnterManually: Boolean = true,
    ) {
        val email = "proba-$id@example.com"
        var uid = ""
    }

    private class TestGym(
        val name: String,
        val city: String,
        val pkg: GymPackage,
        val people: List<TestPerson>,
        val blocked: Boolean = false,
    )

    private class TestPlan(val id: String, val name: String, val price: Double, val days: Int) {
        fun data() = mapOf("name" to name, "price" to price, "days" to days, "description" to "", "active" to true)
    }

    companion object {
        const val PASSWORD = "gymtest"

        private const val APP_NAME = "test-data"
        private const val FINISHED = "gotovo"

        // Ukupno 99 prijava, jer Firebase dopušta 100 novih na sat.
        private const val MEMBERS = 8
        private const val DENIED_RETRIES = 4
        private const val STEP_TIMEOUT_MS = 30_000L
        private const val DAY_MS = 24L * 60 * 60 * 1000

        private val PLANS = listOf(TestPlan("mjesecna", "Mjesečna", 50.0, 30), TestPlan("godisnja", "Godišnja", 420.0, 365))
        private val FIRST = listOf(
            "Adnan", "Amra", "Marko", "Lejla", "Nikola", "Emina", "Ivan", "Selma", "Tarik", "Ana", "Damir", "Jelena", "Haris", "Mia", "Đorđe",
        )
        private val LAST = listOf(
            "Hodžić", "Kovačević", "Begić", "Marić", "Halilović", "Petrović", "Delić", "Jurić", "Mehić", "Savić", "Kos", "Tomić", "Zukić",
        )

        private val GYMS = listOf(
            gym(1, "Kula Fitness", "Zenica", GymPackage.PRO, worker("radnik1"), worker("radnik1-2", payments = false, manual = false)),
            gym(2, "Most Gym", "Mostar", GymPackage.BASIC, worker("radnik2")),
            gym(3, "Olimp", "Sarajevo", GymPackage.FULL, worker("radnik3", manual = false)),
            gym(4, "Snaga", "Tuzla", GymPackage.FREE),
            gym(5, "Vitez Sport", "Travnik", GymPackage.PRO, worker("radnik5", payments = false)),
            gym(6, "Arena", "Banja Luka", GymPackage.BASIC, worker("radnik6")),
            gym(7, "Forma Plus", "Bihać", GymPackage.PRO, worker("radnik7")),
            gym(8, "Titan", "Sarajevo", GymPackage.FULL, worker("radnik8")),
            gym(9, "Energija", "Zenica", GymPackage.FREE),
            gym(10, "Ritam", "Brčko", GymPackage.BASIC, worker("radnik10"), blocked = true),
        )

        /** Radnik kojem ime još nije dodijeljeno. */
        private fun worker(id: String, payments: Boolean = true, manual: Boolean = true): (String) -> TestPerson =
            { name -> TestPerson(id, name, Job.WORKER, payments, manual) }

        private fun gym(
            no: Int,
            name: String,
            city: String,
            pkg: GymPackage,
            vararg workers: (String) -> TestPerson,
            blocked: Boolean = false,
        ): TestGym {
            var next = (no - 1) * (MEMBERS + 3)
            fun personName(): String = next++.let { "${FIRST[it % FIRST.size]} ${LAST[(it / FIRST.size + it) % LAST.size]}" }
            val people = listOf(TestPerson("vlasnik$no", personName(), Job.OWNER)) +
                workers.map { it(personName()) } +
                (1..MEMBERS).map { TestPerson("clan$no-$it", personName(), Job.MEMBER) }
            return TestGym(name, city, pkg, people, blocked)
        }
    }
}
