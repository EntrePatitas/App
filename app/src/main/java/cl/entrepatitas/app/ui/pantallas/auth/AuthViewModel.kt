package cl.entrepatitas.app.ui.pantallas.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.entrepatitas.app.data.remoto.Errores
import cl.entrepatitas.app.domain.repositorio.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoAuth(
    val cargando: Boolean = false,
    val cargandoGoogle: Boolean = false,
    /** El selector de Google se cerró sin cuenta: se ofrece continuar en el navegador. */
    val ofrecerNavegador: Boolean = false,
    val error: String? = null,
)

/** CU-01 (registro) y CU-02 (inicio de sesión con correo o con Google). */
class AuthViewModel(private val auth: AuthRepository) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoAuth())
    val estado: StateFlow<EstadoAuth> = _estado.asStateFlow()

    fun limpiarError() = _estado.update { it.copy(error = null) }
    fun mostrarError(mensaje: String) = _estado.update { it.copy(error = mensaje, cargandoGoogle = false, cargando = false) }

    fun iniciarSesion(correo: String, clave: String) {
        val error = when {
            !CORREO.matches(correo.trim()) -> "Escribe un correo válido."
            clave.isEmpty() -> "Escribe tu contraseña."
            else -> null
        }
        if (error != null) return mostrarError(error)
        ejecutar { auth.iniciarSesion(correo, clave) }
    }

    fun registrarse(nombre: String, correo: String, clave: String, acepta: Boolean) {
        val error = when {
            nombre.trim().length !in 2..40 -> "Tu nombre debe tener entre 2 y 40 caracteres."
            !CORREO.matches(correo.trim()) -> "Escribe un correo válido."
            clave.length < 8 -> "La contraseña debe tener al menos 8 caracteres."
            !acepta -> "Debes aceptar la política de privacidad para crear la cuenta."
            else -> null
        }
        if (error != null) return mostrarError(error)
        ejecutar { auth.registrarse(nombre, correo, clave) }
    }

    fun empezarGoogle() = _estado.update { it.copy(cargandoGoogle = true, error = null) }

    fun conGoogle(idToken: String, nonce: String) = ejecutar(google = true) { auth.iniciarConGoogleIdToken(idToken, nonce) }

    /** Alternativa si el teléfono no tiene cuentas de Google o falla el selector nativo. */
    fun conGoogleEnNavegador() = ejecutar(google = true, mantenerCargando = false) { auth.iniciarConGoogleEnNavegador() }

    // Prueba QA: el selector aparecía pero no dejaba entrar (si la app no está registrada en
    // Google, el selector se cierra como si se hubiera cancelado). Se ofrece el navegador.
    fun cancelarGoogle() = _estado.update { it.copy(cargandoGoogle = false, ofrecerNavegador = true) }

    private fun ejecutar(google: Boolean = false, mantenerCargando: Boolean = true, accion: suspend () -> Unit) {
        viewModelScope.launch {
            _estado.update { if (google) it.copy(cargandoGoogle = true, error = null) else it.copy(cargando = true, error = null) }
            try {
                accion()
                if (!mantenerCargando) _estado.update { it.copy(cargandoGoogle = false) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                mostrarError(Errores.mensaje(e))
                return@launch
            }
            _estado.update { it.copy(cargando = false, cargandoGoogle = false) }
        }
    }

    private companion object {
        val CORREO = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]{2,}$""")
    }
}
