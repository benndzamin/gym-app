package com.benndzamin.gymapp

import android.content.Context
import android.os.Looper
import com.benndzamin.gymapp.core.data.qr.QrSecretStore
import com.benndzamin.gymapp.core.data.repo.AccountCreator
import com.benndzamin.gymapp.core.data.repo.AccountRepository
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.MemberRepository
import com.benndzamin.gymapp.core.data.repo.PlatformRepository
import com.benndzamin.gymapp.core.data.repo.SessionStore
import com.benndzamin.gymapp.core.domain.HomeScreen
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Dodavanje i brisanje probnih podataka uz lokalni Firebase. Preskače se ako on nije pokrenut (vidi README). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class TestDataFlowTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun fillsOnceSignsInAndRemovesOnlyTestData() = onMainFree {
        val admin = app(FirebaseApp.DEFAULT_APP_NAME)
        app("test-data")
        check(admin.options.projectId == "demo-gym")
        val db = FirebaseFirestore.getInstance(admin)
        val auth = FirebaseAuth.getInstance(admin)
        val session = SessionStore(context)
        val authRepo = AuthRepository(auth, db, session, QrSecretStore(context))
        val email = "admin-${UUID.randomUUID()}@primjer.ba"
        authRepo.register("Glavni Admin", email, "", PASSWORD, ownsGym = false)
        val adminUid = auth.currentUser!!.uid
        post("http://$HOST:9099/identitytoolkit.googleapis.com/v1/projects/demo-gym/accounts:update", """{"localId":"$adminUid","emailVerified":true}""")
        post("http://$HOST:8080/v1/projects/demo-gym/databases/(default)/documents/platformAdmins?documentId=$adminUid", """{"fields":{}}""")
        authRepo.reloadVerified()
        authRepo.ensureProfile()

        val platform = PlatformRepository(db, auth, AccountCreator(context, auth, db))
        val data = TestData(context, db, platform)
        val usersBefore = db.collection("users").get().await().size()
        val realGym = db.collection("gyms").document()
        realGym.set(mapOf("name" to "Prava", "status" to "active", "package" to "pro", "ownerUid" to "")).await()

        var progress = 0 to 0
        assertTrue(data.fill { done, total -> progress = done to total })
        assertEquals(99 to 99, progress)
        assertEquals(false, data.fill { _, _ -> })
        for (i in 1..10) {
            val gym = db.collection("gyms").document("proba-%02d".format(i))
            val counters = gym.collection("state").document("counters").get().await()
            assertEquals(counters.getLong("members"), gym.collection("members").get().await().size().toLong())
            assertEquals(counters.getLong("workers")!! + 1, gym.collection("staff").get().await().size().toLong())
        }

        // Svaka vrsta prijave otvori svoj ekran, iako e-mail nije potvrđen.
        val tester = app("tester")
        val testerAuth = FirebaseAuth.getInstance(tester)
        val testerDb = FirebaseFirestore.getInstance(tester)
        val testerRepo = AuthRepository(testerAuth, testerDb, session, QrSecretStore(context))
        suspend fun assertOpens(screen: HomeScreen, id: String) {
            testerRepo.signIn("proba-$id@example.com", TestData.PASSWORD)
            testerRepo.ensureProfile()
            assertTrue(id, testerRepo.canEnter())
            withTimeout(10_000) { AccountRepository(testerDb).account(testerAuth.currentUser!!.uid).first { it.screen == screen } }
        }
        assertOpens(HomeScreen.OWNER, "vlasnik1")
        assertOpens(HomeScreen.GYM_BLOCKED, "vlasnik10")
        assertOpens(HomeScreen.MEMBER, "clan1-1")
        assertOpens(HomeScreen.MEMBER, "clan1-3")
        assertOpens(HomeScreen.ACCOUNT_BLOCKED, "clan1-4")

        // Prvi radnik smije naplatiti, a drugi ne smije.
        val members = MemberRepository(testerDb, testerAuth, session)
        val gym = db.collection("gyms").document("proba-01")
        val expired = gym.collection("members").whereEqualTo("memberNo", 3).get().await().documents.single().id
        assertOpens(HomeScreen.WORKER, "radnik1-2")
        assertTrue(runCatching { members.recordPayment(expired, "mjesecna", "cash", gym.id) }.isFailure)
        assertOpens(HomeScreen.WORKER, "radnik1")
        members.recordPayment(expired, "mjesecna", "cash", gym.id)

        // Prekinuto punjenje se nastavi: jedna osoba i oznaka da je gotovo nedostaju.
        db.collection("testAccounts").document("gotovo").delete().await()
        val payments = gym.collection("payments").get().await().size()
        db.batch().delete(gym.collection("members").document(expired)).delete(db.collection("users").document(expired)).commit().await()
        assertTrue(data.fill { _, _ -> })
        assertTrue(gym.collection("members").document(expired).get().await().exists())
        assertEquals(payments + 1, gym.collection("payments").get().await().size())

        assertEquals(emptyList<String>(), data.remove())
        assertEquals(usersBefore, db.collection("users").get().await().size())
        assertEquals(0, db.collection("gyms").get().await().documents.count { it.id.startsWith("proba-") })
        assertTrue(db.collection("testAccounts").get().await().isEmpty)
        assertTrue(realGym.get().await().exists())
        assertTrue(runCatching { testerRepo.signIn("proba-vlasnik1@example.com", TestData.PASSWORD) }.isFailure)
        assertEquals(adminUid, auth.currentUser!!.uid)
        realGym.delete().await()
    }

    /** Glavna nit mora ostati slobodna, jer Firebase na njoj javlja rezultate. */
    private fun onMainFree(block: suspend () -> Unit) {
        assumeTrue("Lokalni Firebase nije pokrenut", listOf(9099, 8080).all { port -> runCatching { Socket(HOST, port).close() }.isSuccess })
        val result = CoroutineScope(Dispatchers.IO).async { block() }
        val deadline = System.currentTimeMillis() + 180_000
        while (!result.isCompleted && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        check(result.isCompleted) { "Test traje predugo." }
        runBlocking { result.await() }
    }

    private fun app(name: String): FirebaseApp {
        // Ako je u app/ prava google-services.json, Firebase se sam poveže s pravim projektom. Test ne smije tamo.
        FirebaseApp.getApps(context).firstOrNull { it.name == name }?.let { if (it.options.projectId == "demo-gym") return it else it.delete() }
        val options = FirebaseOptions.Builder().setProjectId("demo-gym").setApplicationId("1:1:android:1").setApiKey("lokalno").build()
        return FirebaseApp.initializeApp(context, options, name).also {
            FirebaseAuth.getInstance(it).useEmulator(HOST, 9099)
            FirebaseFirestore.getInstance(it).useEmulator(HOST, 8080)
        }
    }

    private fun post(url: String, body: String) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.setRequestProperty("Authorization", "Bearer owner")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.doOutput = true
        connection.outputStream.use { it.write(body.toByteArray()) }
        check(connection.responseCode in 200..299)
    }

    private companion object {
        const val HOST = "127.0.0.1"
        const val PASSWORD = "lozinka123"
    }
}
