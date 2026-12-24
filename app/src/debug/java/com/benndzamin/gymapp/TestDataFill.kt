package com.benndzamin.gymapp

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.util.userMessage
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FillState(val text: String, val running: Boolean, val failed: Boolean = false)

@HiltViewModel
class TestDataFillViewModel @Inject constructor(private val data: TestData) : ViewModel() {
    private val _state = MutableStateFlow<FillState?>(null)
    val state: StateFlow<FillState?> = _state.asStateFlow()

    init {
        fill()
    }

    fun fill() {
        viewModelScope.launch {
            _state.value = null
            try {
                val filled = data.fill { done, total -> _state.value = FillState("Dodano ljudi: $done od $total. Ostavi aplikaciju otvorenu.", running = true) }
                _state.value = if (filled) FillState("Baza je puna. Lozinka za sve probne ljude je ${TestData.PASSWORD}.", running = false) else null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = FillState(message(e), running = false, failed = true)
            }
        }
    }

    fun close() {
        _state.value = null
    }

    private fun message(e: Exception): String = when {
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Baza još ima stara pravila. Objavi nova pravila u Firebase konzoli, pa pokušaj ponovo."
        e is FirebaseTooManyRequestsException ->
            "Firebase dopušta 100 novih računa na sat. Dodano ostaje sačuvano, a ostatak se nastavi kad pokušaš ponovo za sat vremena."
        else -> e.userMessage()
    }
}

/** Kad glavni admin prvi put otvori probnu verziju, baza se jednom napuni probnim podacima. */
@Composable
internal fun TestDataFill(vm: TestDataFillViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val current = state ?: return
    AlertDialog(
        onDismissRequest = { if (!current.running) vm.close() },
        title = { Text(if (current.running) "Punim bazu probnim podacima" else "Probni podaci") },
        text = { Text(current.text) },
        confirmButton = {
            when {
                current.failed -> TextButton(onClick = vm::fill) { Text("Pokušaj ponovo") }
                !current.running -> TextButton(onClick = vm::close) { Text("U redu") }
            }
        },
        dismissButton = { if (current.failed) TextButton(onClick = vm::close) { Text("Zatvori") } },
    )
}
