package cl.entrepatitas.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.entrepatitas.app.data.dispositivo.Preferencias
import cl.entrepatitas.app.data.remoto.Errores
import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.Cuenta
import cl.entrepatitas.app.ui.pantallas.coincidencias.requiereAccion
import cl.entrepatitas.app.domain.repositorio.AuthRepository
import cl.entrepatitas.app.domain.repositorio.CatalogoRepository
import cl.entrepatitas.app.domain.repositorio.ChatRepository
import cl.entrepatitas.app.domain.repositorio.DispositivoRepository
import cl.entrepatitas.app.domain.repositorio.EstadoSesion
import cl.entrepatitas.app.domain.repositorio.MatchRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

sealed interface EstadoApp {
    data object Cargando : EstadoApp
    data object SinSesion : EstadoApp
    data class Error(val mensaje: String) : EstadoApp
    data class Suspendida(val cuenta: Cuenta) : EstadoApp
    data class Lista(val cuenta: Cuenta, val catalogos: Catalogos) : EstadoApp
}

/** Estado global: sesión, cuenta (rol y suspensión), catálogos e insignias de la barra inferior. */
@OptIn(kotlinx.coroutines.FlowPreview::class)
class SesionViewModel(
    private val auth: AuthRepository,
    private val catalogos: CatalogoRepository,
    private val dispositivos: DispositivoRepository,
    private val match: MatchRepository,
    private val chat: ChatRepository,
    private val preferencias: Preferencias,
) : ViewModel() {

    private val _estado = MutableStateFlow<EstadoApp>(EstadoApp.Cargando)
    val estado: StateFlow<EstadoApp> = _estado.asStateFlow()

    private val _porRevisar = MutableStateFlow(0)
    val porRevisar: StateFlow<Int> = _porRevisar.asStateFlow()

    private val _noLeidos = MutableStateFlow(0)
    val noLeidos: StateFlow<Int> = _noLeidos.asStateFlow()

    private var tiempoReal: Job? = null
    private var usuarioActual: String? = null

    init {
        viewModelScope.launch {
            auth.sesion.collectLatest { sesion ->
                when (sesion) {
                    // Al volver a la app (p. ej., desde la cámara) Supabase revisa la sesión y pasa un
                    // instante por «cargando». Si ya había una cuenta lista se conserva: cambiar a la
                    // pantalla de carga reconstruía la navegación y cerraba la publicación (prueba QA).
                    EstadoSesion.Cargando ->
                        if (_estado.value !is EstadoApp.Lista && _estado.value !is EstadoApp.Suspendida) {
                            _estado.value = EstadoApp.Cargando
                        }
                    EstadoSesion.SinSesion -> {
                        usuarioActual = null
                        tiempoReal?.cancel()
                        _estado.value = EstadoApp.SinSesion
                    }
                    is EstadoSesion.ConSesion -> if (sesion.usuarioId != usuarioActual || _estado.value !is EstadoApp.Lista) {
                        usuarioActual = sesion.usuarioId
                        cargar()
                    }
                }
            }
        }
    }

    fun reintentar() = viewModelScope.launch { cargar() }

    private suspend fun cargar() {
        if (_estado.value !is EstadoApp.Lista) _estado.value = EstadoApp.Cargando
        try {
            val cuenta = auth.estadoCuenta()
            if (cuenta.suspendido) {
                _estado.value = EstadoApp.Suspendida(cuenta)
                return
            }
            _estado.value = EstadoApp.Lista(cuenta, catalogos.catalogos())
            viewModelScope.launch { dispositivos.registrarTokenActual() }
            escucharCambios()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.value = EstadoApp.Error(Errores.mensaje(e))
        }
    }

    /** Recarga la cuenta (por ejemplo, tras cambiar el nombre). */
    fun refrescarCuenta() = viewModelScope.launch {
        runCatching { auth.estadoCuenta() }.onSuccess { cuenta ->
            val actual = _estado.value
            _estado.value = when {
                cuenta.suspendido -> EstadoApp.Suspendida(cuenta)
                actual is EstadoApp.Lista -> actual.copy(cuenta = cuenta)
                else -> actual
            }
        }
    }

    private fun escucharCambios() {
        tiempoReal?.cancel()
        tiempoReal = viewModelScope.launch {
            launch { actualizarInsignias() }
            merge(match.cambios(), chat.actividad())
                .debounce(400)
                .collect { actualizarInsignias() }
        }
        // Respaldo por si se corta la conexión en tiempo real.
        viewModelScope.launch {
            while (tiempoReal?.isActive == true) {
                delay(60_000)
                actualizarInsignias()
            }
        }
    }

    fun actualizarInsignias() = viewModelScope.launch {
        runCatching { match.listar() }.onSuccess { lista ->
            _porRevisar.value = lista.count { it.requiereAccion() }
        }
        runCatching { chat.listar() }.onSuccess { lista ->
            _noLeidos.value = lista.count { c ->
                val ultimo = c.ultimoEnviadoEn ?: return@count false
                !c.ultimoEsMio && c.cerradaEn == null && (preferencias.ultimaLectura(c.id)?.let { ultimo.isAfter(it) } ?: true)
            }
        }
    }

    fun cerrarSesion() = viewModelScope.launch {
        tiempoReal?.cancel()
        runCatching { dispositivos.quitarTokenActual() }
        runCatching { auth.cerrarSesion() }
        _estado.value = EstadoApp.SinSesion
    }
}
