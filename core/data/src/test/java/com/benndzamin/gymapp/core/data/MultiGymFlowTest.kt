package com.benndzamin.gymapp.core.data

import android.content.Context
import android.os.Looper
import com.benndzamin.gymapp.core.data.model.Account
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.qr.QrSecretStore
import com.benndzamin.gymapp.core.data.qr.Totp
import com.benndzamin.gymapp.core.data.repo.AccountCreator
import com.benndzamin.gymapp.core.data.repo.AccountRepository
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.CachedSession
import com.benndzamin.gymapp.core.data.repo.CheckInRepository
import com.benndzamin.gymapp.core.data.repo.GymRepository
import com.benndzamin.gymapp.core.data.repo.GymRequestRepository
import com.benndzamin.gymapp.core.data.repo.MemberRepository
import com.benndzamin.gymapp.core.data.repo.PlatformRepository
import com.benndzamin.gymapp.core.data.repo.SessionStore
import com.benndzamin.gymapp.core.data.repo.StaffRepository
import com.benndzamin.gymapp.core.data.util.toGym
import com.benndzamin.gymapp.core.domain.EntryCode
import com.benndzamin.gymapp.core.domain.GymOption
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymStatus
import com.benndzamin.gymapp.core.domain.HomeScreen
import com.benndzamin.gymapp.core.domain.StaffRole
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Prolazi cijeli put kroz pravi kod aplikacije, uz lokalni Firebase i prava pravila baze.
 * Preskače se ako lokalni Firebase nije pokrenut. Pokretanje je opisano u README-u.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class MultiGymFlowTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val run = UUID.randomUUID().toString().take(8)

    /** Jedna osoba na svom telefonu: vlastita Firebase instanca i vlastiti repozitoriji. */
    private inner class Phone(name: String) {
        val email = "$name-$run@primjer.ba"
        private val app = firebaseApp(if (name == DEFAULT) FirebaseApp.DEFAULT_APP_NAME else "$name-$run")
        val auth: FirebaseAuth = FirebaseAuth.getInstance(app)
        val db: FirebaseFirestore = FirebaseFirestore.getInstance(app)
        val session = SessionStore(context)
        val creator = AccountCreator(context, auth, db)
        val authRepo = AuthRepository(auth, db, session, QrSecretStore(context))
        val accounts = AccountRepository(db)
        val requests = GymRequestRepository(db, auth)
        val platform = PlatformRepository(db, auth, creator)
        val gym = GymRepository(db, session)
        val staff = StaffRepository(db, auth, session, creator)
        val members = MemberRepository(db, auth, session)
        val checkIns = CheckInRepository(db, auth, session)
        val uid get() = auth.currentUser!!.uid

        suspend fun register(name: String) {
            authRepo.register(name, email, "061", PASSWORD, ownsGym = false)
            verify()
        }

        suspend fun verify() {
            verifyEmail(uid)
            assertTrue(authRepo.reloadVerified())
            authRepo.ensureProfile()
        }

        /** Čeka da aplikacija sama pokaže ekran [screen], kao što ga čeka i korisnik. */
        suspend fun waitFor(screen: HomeScreen): Account = withTimeout(10_000) {
            accounts.account(uid).first { it.screen == screen }.also { session.save(uid, CachedSession(it.screen, it.gym?.id)) }
        }
    }

    @Before
    fun needsLocalFirebase() = assumeTrue("Lokalni Firebase nije pokrenut", isRunning(AUTH_PORT) && isRunning(DB_PORT))

    @Test
    fun ownerRegistersGymAndMemberJoinsByPayment() = onPhone {
        val boss = Phone(DEFAULT).apply { register("Glavni Admin") }
        makePlatformAdmin(boss.uid)
        boss.waitFor(HomeScreen.PLATFORM_ADMIN)

        // Vlasnik prijavi teretanu, a glavni admin je odobri.
        val owner = Phone("vlasnik").apply { register("Vlasnik Prvi") }
        owner.waitFor(HomeScreen.NO_GYM)
        owner.requests.submit("Teretana $run", "Zenica", "Ulica 1", "061", "")
        owner.waitFor(HomeScreen.REQUEST_PENDING)
        val request = boss.platform.pendingRequests().first { list -> list.any { it.uid == owner.uid } }.first { it.uid == owner.uid }
        boss.platform.approve(request, GymPackage.BASIC)
        val gym = owner.waitFor(HomeScreen.OWNER).gym!!
        assertEquals("Teretana $run", gym.info.name)
        assertEquals(1, gym.settings.maxWorkers)

        owner.gym.savePlan(Plan("", "Mjesečna", 50.0, 30))
        val plan = owner.gym.plans().first { it.isNotEmpty() }.single()

        // Basic dozvoljava jednog radnika. Vlasnik ostaje prijavljen dok pravi račun.
        val workerPhone = Phone("radnik")
        firebaseApp("account-creator")
        val ownerUid = owner.uid
        owner.staff.addWorker("Radnik Jedan", workerPhone.email, canTakePayments = true, canEnterManually = false)
        assertEquals(ownerUid, owner.uid)
        assertEquals(1, owner.staff.staff().first { it.size == 2 }.count { it.role == StaffRole.WORKER })
        assertFailsWith("nema više mjesta") { owner.staff.addWorker("Radnik Dva", "dva-$run@primjer.ba", true, true) }
        assertNull(owner.creator.existing("dva-$run@primjer.ba"))

        // Radnik postavi lozinku preko linka iz e-maila i uđe u svoju teretanu.
        workerPhone.auth.confirmPasswordReset(passwordResetCode(workerPhone.email), PASSWORD).await()
        workerPhone.authRepo.signIn(workerPhone.email, PASSWORD)
        workerPhone.verify()
        assertEquals(gym.id, workerPhone.waitFor(HomeScreen.WORKER).gym!!.id)

        // Član nema teretanu, pa ga skener ne pušta, ali ga nudi za dodavanje.
        val member = Phone("clan").apply { register("Član Prvi") }
        member.waitFor(HomeScreen.NO_GYM)
        val secret = ByteArray(32) { it.toByte() }
        member.db.collection("qrSecrets").document(member.uid)
            .set(mapOf("secret" to android.util.Base64.encodeToString(secret, android.util.Base64.NO_WRAP), "lastStep" to 0L, "issuedAt" to FieldValue.serverTimestamp()))
            .await()
        val t0 = System.currentTimeMillis()
        fun code(at: Long) = Totp.code(secret, Totp.stepFor(at))
        val before = workerPhone.checkIns.checkIn(EntryCode.qr(member.uid, code(t0)), null, newId(), t0)
        assertEquals(CheckInStatus.DENIED, before.status)
        assertEquals(member.uid, before.newPersonUid)

        // Radnik upiše uplatu i teretana se članu sama pojavi.
        val found = workerPhone.members.findPerson(member.email.uppercase())
        assertEquals(member.uid, found.uid)
        val appears = CoroutineScope(Dispatchers.IO).async { member.waitFor(HomeScreen.MEMBER) }
        val until = workerPhone.members.recordPayment(member.uid, plan.id, "cash")
        assertEquals(gym.id, appears.await().gym!!.id)
        val profile = member.members.myProfile().first()
        assertEquals(1L, profile.memberNo)
        assertEquals(until, profile.activeUntil)

        // Isti kod više ne prolazi, a sljedeći daje upozorenje jer je član već unutra.
        val entered = workerPhone.checkIns.checkIn(EntryCode.barcode(1, code(t0)), null, newId(), t0)
        assertEquals(entered.reason, CheckInStatus.ALLOWED, entered.status)
        assertEquals(CheckInStatus.DENIED, workerPhone.checkIns.checkIn(EntryCode.qr(member.uid, code(t0)), null, newId(), t0).status)
        val t1 = t0 + 30_000
        assertEquals(CheckInStatus.REPEAT, workerPhone.checkIns.checkIn(EntryCode.qr(member.uid, code(t1)), null, newId(), t1).status)
        assertNotNull(assertFailsWith(null) { workerPhone.checkIns.checkIn(null, member.uid, newId(), t1) }) // nema pravo na ručni ulaz

        // Produženje se dodaje na postojeći datum.
        val extended = owner.members.recordPayment(member.uid, plan.id, "card")
        assertEquals(until + 30L * 24 * 60 * 60 * 1000, extended)
        assertEquals(2, member.members.myMemberships().first { it.size == 2 }.size)
        member.members.updateMyProfile("Član Novo Ime", "062")
        assertEquals("Član Novo Ime", owner.members.member(member.uid).first { it.phone == "062" }.name)

        // Glavni admin mijenja paket, opcije i status.
        boss.platform.setPackage(gym, GymPackage.PRO)
        owner.accounts.account(owner.uid).first { it.gym?.settings?.has(GymOption.STATISTICS) == true && it.gym?.settings?.maxWorkers == 5 }
        boss.platform.setStatus(gym, GymStatus.BLOCKED)
        owner.waitFor(HomeScreen.GYM_BLOCKED)
        member.waitFor(HomeScreen.GYM_BLOCKED)
        boss.platform.setStatus(gym, GymStatus.ACTIVE)
        owner.waitFor(HomeScreen.OWNER)
        member.waitFor(HomeScreen.MEMBER)

        // Uklonjen radnik i uklonjen član gube teretanu.
        owner.staff.removeWorker(workerPhone.uid)
        workerPhone.waitFor(HomeScreen.NO_GYM)
        owner.members.removeMember(member.uid)
        member.waitFor(HomeScreen.NO_GYM)
        owner.waitFor(HomeScreen.OWNER)
        owner.members.recordPayment(member.uid, plan.id, "cash")
        member.waitFor(HomeScreen.MEMBER)
        assertEquals(2L, member.members.myProfile().first { it.memberNo != 1L }.memberNo)

        // Brisanje klijenta i teretane.
        val person = boss.platform.people().first { list -> list.any { it.uid == member.uid } }.first { it.uid == member.uid }
        boss.platform.deletePerson(person)
        member.waitFor(HomeScreen.ACCOUNT_BLOCKED)
        assertEquals(0, owner.gym.counters().first { it.members == 0 }.members)
        boss.platform.deleteGym(gym)
        owner.waitFor(HomeScreen.NO_GYM)
        assertTrue(boss.platform.gyms().first { list -> list.none { it.id == gym.id } }.none { it.id == gym.id })
    }

    @Test
    fun platformAdminAddsGymAndChangesPackageForAll() = onPhone {
        val boss = Phone(DEFAULT).apply { register("Glavni Admin") }
        makePlatformAdmin(boss.uid)
        boss.waitFor(HomeScreen.PLATFORM_ADMIN)
        firebaseApp("account-creator")

        boss.platform.addGym("Kula $run", "Vlasnik Kule", "kula-$run@primjer.ba", "061", GymPackage.FREE)
        val gym = boss.platform.gyms().first { list -> list.any { it.info.name == "Kula $run" } }.first { it.info.name == "Kula $run" }
        assertTrue(gym.settings.ads)
        assertFailsWith("već ima") { boss.platform.addGym("Druga", "Vlasnik Kule", "kula-$run@primjer.ba", "061", GymPackage.FREE) }

        // Isključene reklame za jednu teretanu ostaju isključene i kad se paket izmijeni.
        boss.platform.saveSettings(gym, gym.settings.copy(ads = false))
        val free = boss.platform.packages().first().getValue(GymPackage.FREE)
        boss.platform.savePackage(free.copy(price = 0.0, settings = free.settings.copy(maxMembers = 80)))
        val changed = boss.platform.gyms().first { list -> list.any { it.id == gym.id && it.settings.maxMembers == 80 } }.first { it.id == gym.id }
        assertEquals(false, changed.settings.ads)
        boss.platform.savePackage(free)
        assertTrue(boss.platform.auditLog().first().isNotEmpty())
        boss.platform.deleteGym(gym)
    }

    @Test
    fun platformAdminManagesPeopleInsideGym() = onPhone {
        val boss = Phone(DEFAULT).apply { register("Glavni Admin") }
        makePlatformAdmin(boss.uid)
        boss.waitFor(HomeScreen.PLATFORM_ADMIN)
        firebaseApp("account-creator")
        val owner = Phone("stari").apply { register("Stari Vlasnik") }
        val member = Phone("gost").apply { register("Gost Prvi") }
        val id = boss.platform.addGym("Most $run", "Stari Vlasnik", owner.email, "", GymPackage.BASIC)
        suspend fun gym() = boss.db.collection("gyms").document(id).get(Source.SERVER).await().toGym()
        owner.waitFor(HomeScreen.OWNER)

        // Glavni admin nije u osoblju, ali smije dodati članarinu, člana i radnika.
        boss.gym.savePlan(Plan("", "Mjesečna", 50.0, 30), id)
        val plan = boss.gym.plans(gymId = id).first { it.isNotEmpty() }.single()
        boss.members.recordPayment(member.uid, plan.id, "cash", id)
        assertEquals(id, member.waitFor(HomeScreen.MEMBER).gym!!.id)
        assertEquals("Glavni admin", member.members.myMemberships().first { it.isNotEmpty() }.single().createdByName)
        boss.staff.addWorker("Radnik Novi", "novi-$run@primjer.ba", true, true, id)
        val worker = boss.staff.staff(id).first { it.size == 2 }.single { it.role == StaffRole.WORKER }
        assertFailsWith("nema više mjesta") { boss.staff.addWorker("Radnik Dva", "dva2-$run@primjer.ba", true, true, id) }

        // Radnik postaje vlasnik: stari vlasnik gubi pristup, a mjesto radnika se oslobodi.
        boss.platform.setOwner(gym(), worker.name, worker.email)
        owner.waitFor(HomeScreen.NO_GYM)
        assertEquals(worker.uid, gym().ownerUid)
        assertEquals(StaffRole.OWNER, boss.staff.staff(id).first { it.size == 1 }.single().role)
        assertFailsWith("već vlasnik") { boss.platform.setOwner(gym(), worker.name, worker.email) }
        boss.staff.addWorker("Stari Vlasnik", owner.email, false, false, id)
        owner.waitFor(HomeScreen.WORKER)
        boss.staff.removeWorker(owner.uid, id)
        owner.waitFor(HomeScreen.NO_GYM)

        // Bez vlasnika teretana i dalje radi, a obrisati se može i takva.
        boss.platform.removeOwner(gym())
        assertEquals("", gym().ownerUid)
        assertEquals(HomeScreen.MEMBER, member.waitFor(HomeScreen.MEMBER).screen)
        boss.platform.setOwner(gym(), "Stari Vlasnik", owner.email)
        owner.waitFor(HomeScreen.OWNER)
        boss.platform.removeOwner(gym())
        boss.members.removeMember(member.uid, id)
        member.waitFor(HomeScreen.NO_GYM)
        boss.platform.deleteGym(gym())
    }

    @Test
    fun memberAddedByGymSkipsEmailVerification() = onPhone {
        val boss = Phone(DEFAULT).apply { register("Glavni Admin") }
        makePlatformAdmin(boss.uid)
        boss.waitFor(HomeScreen.PLATFORM_ADMIN)
        firebaseApp("account-creator")
        val owner = Phone("vlasnica").apply { register("Vlasnica Treća") }
        val id = boss.platform.addGym("Breza $run", "Vlasnica Treća", owner.email, "", GymPackage.BASIC)
        owner.waitFor(HomeScreen.OWNER)
        owner.gym.savePlan(Plan("", "Mjesečna", 50.0, 30))
        val plan = owner.gym.plans().first { it.isNotEmpty() }.single()

        val added = Phone("dodan")
        val login = owner.creator.createMember("Dodan Član", added.email, "061", id)
        owner.members.recordPayment(login.uid, plan.id, "cash")
        added.authRepo.signIn(login.email, login.password)
        assertEquals(false, added.auth.currentUser!!.isEmailVerified)
        assertTrue(added.authRepo.canEnter())
        assertEquals(id, added.waitFor(HomeScreen.MEMBER).gym!!.id)

        // Ko se sam registruje, ne ulazi dok ne potvrdi e-mail.
        val self = Phone("sam")
        self.authRepo.register("Sam Registrovan", self.email, "", PASSWORD, ownsGym = false)
        assertEquals(false, self.authRepo.canEnter())
        self.verify()
        assertTrue(self.authRepo.canEnter())

        // Glavni admin mijenja podatke svuda gdje stoje.
        boss.platform.updatePerson(login.uid, "Novo Ime", "062")
        val member = boss.platform.member(id, login.uid).first { it?.name == "Novo Ime" }!!
        assertEquals("062", member.phone)
        boss.platform.updatePerson(owner.uid, "Nova Vlasnica", "")
        assertEquals("Nova Vlasnica", boss.platform.gyms().first { list -> list.any { it.ownerName == "Nova Vlasnica" } }.first { it.id == id }.ownerName)
        val until = System.currentTimeMillis() + 90L * 24 * 60 * 60 * 1000
        boss.platform.setActiveUntil(id, member, until)
        assertEquals(until, added.members.myProfile().first { it.activeUntil == until }.activeUntil)

        // Kad počne raditi u teretani, i on mora potvrditi e-mail.
        owner.staff.addWorker("Novo Ime", added.email, true, true)
        assertEquals(false, added.authRepo.canEnter())
        boss.platform.deleteGym(boss.platform.gyms().first().first { it.id == id })
    }

    // ---- pomoćno ----

    /** Glavna nit mora ostati slobodna, jer Firebase na njoj javlja rezultate. */
    private fun onPhone(block: suspend () -> Unit) {
        val result = CoroutineScope(Dispatchers.IO).async { block() }
        val deadline = System.currentTimeMillis() + 90_000
        while (!result.isCompleted && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        check(result.isCompleted) { "Test traje predugo." }
        runBlocking { result.await() }
    }

    private suspend fun assertFailsWith(text: String?, block: suspend () -> Unit): Throwable {
        val error = runCatching { block() }.exceptionOrNull() ?: throw AssertionError("Očekivana je greška.")
        if (text != null) assertTrue("${error.message}", error.message.orEmpty().contains(text))
        return error
    }

    private fun newId() = UUID.randomUUID().toString()

    private fun firebaseApp(name: String): FirebaseApp {
        FirebaseApp.getApps(context).firstOrNull { it.name == name }?.let { return it }
        val options = FirebaseOptions.Builder().setProjectId(PROJECT).setApplicationId("1:1:android:1").setApiKey("lokalno").build()
        val app = FirebaseApp.initializeApp(context, options, name)
        FirebaseAuth.getInstance(app).useEmulator(HOST, AUTH_PORT)
        FirebaseFirestore.getInstance(app).useEmulator(HOST, DB_PORT)
        return app
    }

    /** U pravoj bazi se ovo radi ručno u Firebase konzoli. */
    private fun makePlatformAdmin(uid: String) {
        http("POST", "http://$HOST:$DB_PORT/v1/projects/$PROJECT/databases/(default)/documents/platformAdmins?documentId=$uid", """{"fields":{}}""")
    }

    private fun verifyEmail(uid: String) {
        http("POST", "http://$HOST:$AUTH_PORT/identitytoolkit.googleapis.com/v1/projects/$PROJECT/accounts:update", """{"localId":"$uid","emailVerified":true}""")
    }

    private fun passwordResetCode(email: String): String {
        val codes = http("GET", "http://$HOST:$AUTH_PORT/emulator/v1/projects/$PROJECT/oobCodes", null)
        val entry = codes.split("{").last { it.contains(email) && it.contains("PASSWORD_RESET") }
        return Regex("\"oobCode\"\\s*:\\s*\"([^\"]+)\"").find(entry)!!.groupValues[1]
    }

    private fun http(method: String, url: String, body: String?): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.setRequestProperty("Authorization", "Bearer owner")
        connection.setRequestProperty("Content-Type", "application/json")
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        check(connection.responseCode in 200..299) { "$url: ${connection.responseCode} ${connection.errorStream?.reader()?.readText()}" }
        return connection.inputStream.reader().readText()
    }

    private fun isRunning(port: Int): Boolean = runCatching { java.net.Socket(HOST, port).close() }.isSuccess

    private companion object {
        const val DEFAULT = "admin"
        const val HOST = "127.0.0.1"
        const val AUTH_PORT = 9099
        const val DB_PORT = 8080
        const val PROJECT = "demo-gym"
        const val PASSWORD = "lozinka123"
    }
}
