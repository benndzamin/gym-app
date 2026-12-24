package com.benndzamin.gymapp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

data class TestBuildState(val account: String? = null, val text: String = "", val failed: Boolean = false)

/** Kad se prijavi glavni admin, baza se jednom napuni probnim podacima. Sve što se dešava vidi se u traci. */
@HiltViewModel
class TestBuildViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val db: FirebaseFirestore,
    private val data: TestData,
) : ViewModel() {
    private val _state = MutableStateFlow(TestBuildState())
    val state: StateFlow<TestBuildState> = _state.asStateFlow()
    private val attempt = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            val account = auth.authState.map { user -> user?.let { it.uid to it.email.orEmpty() } }.distinctUntilChanged()
            combine(account, attempt) { who, _ -> who }.collectLatest { who ->
                if (who == null) _state.value = TestBuildState(text = "Prijavi se kao glavni admin da se baza napuni.") else run(who.first, who.second)
            }
        }
    }

    fun retry() {
        attempt.value++
    }

    private suspend fun run(uid: String, email: String) {
        fun show(text: String, failed: Boolean = false) {
            _state.value = TestBuildState(email, text, failed)
        }
        var step = "provjera glavnog admina"
        show("Provjeravam bazu...")
        try {
            val isAdmin = withTimeout(TIMEOUT_MS) { db.collection("platformAdmins").document(uid).get(Source.SERVER).await().exists() }
            if (!isAdmin) return show(if (email.startsWith("proba-")) "" else "Ovaj račun nije glavni admin, pa ne puni bazu.")
            step = ""
            val filled = data.fill { done, total -> show("Punim bazu: $done od $total ljudi. Ostavi aplikaciju otvorenu.") }
            show((if (filled) "Baza je napunjena." else "Probni podaci su već dodani.") + " Lozinka za probne ljude: ${TestData.PASSWORD}")
        } catch (e: Exception) {
            // Kad se promijeni račun, ovo se prekida i nije greška.
            if (e !is TimeoutCancellationException) currentCoroutineContext().ensureActive()
            show("${explain(e)}\nStalo kod: ${step.ifEmpty { data.step }}\nGreška: ${code(e)}", failed = true)
        }
    }

    private fun explain(e: Exception): String = when {
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Baza je odbila upis. Pokušaj ponovo, a ako se ponovi na istom mjestu, provjeri jesu li objavljena zadnja pravila."
        e is FirebaseTooManyRequestsException ->
            "Firebase dopušta 100 novih računa na sat. Dodano je sačuvano, nastavi za sat vremena."
        e is TimeoutCancellationException || e is FirebaseNetworkException -> "Punjenje nije uspjelo: Firebase ne odgovara. Provjeri internet."
        else -> "Punjenje nije uspjelo."
    }

    private fun code(e: Exception): String {
        val code = when (e) {
            is FirebaseFirestoreException -> e.code.name
            is FirebaseAuthException -> e.errorCode
            else -> e.javaClass.simpleName
        }
        return "$code, ${e.message}"
    }

    private companion object {
        const val TIMEOUT_MS = 30_000L
    }
}

/** Traka iznad cijele aplikacije: verzija, prijavljeni račun, napredak i tačna greška. */
@Composable
internal fun TestBuildFrame(vm: TestBuildViewModel = hiltViewModel(), content: @Composable () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    Column {
        TestStrip(state, vm::retry)
        Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.statusBars)) { content() }
    }
}

@Composable
internal fun TestStrip(state: TestBuildState, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val textColor = if (state.failed) colors.onErrorContainer else colors.onSurfaceVariant
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (state.failed) colors.errorContainer else colors.surfaceVariant)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        val account = state.account?.let { ", prijavljen račun $it" }.orEmpty()
        Text("Probna verzija ${BuildConfig.VERSION_NAME}$account", style = MaterialTheme.typography.labelMedium, color = textColor)
        if (state.text.isNotEmpty()) Text(state.text, style = MaterialTheme.typography.bodyMedium, color = textColor)
        if (state.failed) TextButton(onClick = onRetry) { Text("Pokušaj ponovo") }
    }
}
