package cl.entrepatitas.app.ui.pantallas.coincidencias

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.entrepatitas.app.data.remoto.Errores
import cl.entrepatitas.app.domain.casosdeuso.ConfirmarCoincidencia
import cl.entrepatitas.app.domain.modelo.Coincidencia
import cl.entrepatitas.app.domain.modelo.DetalleCoincidencia
import cl.entrepatitas.app.domain.modelo.EstadoCoincidencia
import cl.entrepatitas.app.domain.modelo.EstadoContacto
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.modelo.RolCoincidencia
import cl.entrepatitas.app.domain.repositorio.MatchRepository
import cl.entrepatitas.app.domain.repositorio.ReporteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** La coincidencia espera una decisión de este usuario. */
fun Coincidencia.requiereAccion(): Boolean =
    (rol == RolCoincidencia.DUENO && estado == EstadoCoincidencia.PROPUESTA) ||
        (rol == RolCoincidencia.HALLAZGO && estado == EstadoCoincidencia.CONFIRMADA && contacto == EstadoContacto.SOLICITADO)

data class EstadoCoincidencias(
    val cargando: Boolean = true,
    val error: String? = null,
    val lista: List<Coincidencia> = emptyList(),
    val reportes: Map<String, Reporte> = emptyMap(),
)

/** 08 · Lista de coincidencias del usuario (RF-13, RF-14). */
@OptIn(kotlinx.coroutines.FlowPreview::class)
class CoincidenciasViewModel(private val match: MatchRepository, private val reportes: ReporteRepository) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoCoincidencias())
    val estado: StateFlow<EstadoCoincidencias> = _estado.asStateFlow()

    init {
        cargar()
        viewModelScope.launch { match.cambios().debounce(300).collect { cargar(silencioso = true) } }
    }

    fun cargar(silencioso: Boolean = false) = viewModelScope.launch {
        if (!silencioso) _estado.update { it.copy(cargando = true, error = null) }
        try {
            val lista = match.listar()
            val ids = lista.map { it.otroReporteId } + lista.map { it.miReporteId }
            val mapa = reportes.obtenerVarios(ids).associateBy { it.id }
            _estado.update { it.copy(cargando = false, lista = lista, reportes = mapa, error = null) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(cargando = false, error = Errores.mensaje(e)) }
        }
    }
}

data class EstadoDetalleCoincidencia(
    val cargando: Boolean = true,
    val error: String? = null,
    val detalle: DetalleCoincidencia? = null,
    val mio: Reporte? = null,
    val otro: Reporte? = null,
    val procesando: Boolean = false,
    val mensaje: String? = null,
    val abrirChat: String? = null,
)

/** 09 y 10 · Detalle de una coincidencia y solicitud de contacto (CU-09, CU-18, CU-19). */
class DetalleCoincidenciaViewModel(
    private val id: String,
    private val match: MatchRepository,
    private val reportes: ReporteRepository,
    private val confirmar: ConfirmarCoincidencia,
) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoDetalleCoincidencia())
    val estado: StateFlow<EstadoDetalleCoincidencia> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        _estado.update { it.copy(cargando = it.detalle == null, error = null) }
        try {
            val d = match.detalle(id)
            val rs = reportes.obtenerVarios(listOf(d.coincidencia.miReporteId, d.coincidencia.otroReporteId)).associateBy { it.id }
            _estado.update {
                it.copy(cargando = false, detalle = d, mio = rs[d.coincidencia.miReporteId], otro = rs[d.coincidencia.otroReporteId])
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(cargando = false, error = Errores.mensaje(e)) }
        }
    }

    private fun accion(exito: String? = null, bloque: suspend () -> String?) = viewModelScope.launch {
        _estado.update { it.copy(procesando = true) }
        try {
            val conversacion = bloque()
            cargar().join()
            _estado.update { it.copy(procesando = false, mensaje = exito, abrirChat = conversacion) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(procesando = false, mensaje = Errores.mensaje(e)) }
            cargar()
        }
    }

    fun siEs() = accion { confirmar(id) }
    fun noEs() = accion("Listo. Seguiremos buscando.") { match.descartar(id); null }
    fun pedirContacto() = accion("Le avisamos a quien lo vio. Te contaremos si acepta.") { match.solicitarContacto(id); null }
    fun responder(acepta: Boolean) = accion(if (acepta) null else "Rechazaste la solicitud. No sabrán quién eres.") {
        match.responderContacto(id, acepta)
    }

    fun chatAbierto() = _estado.update { it.copy(abrirChat = null) }
    fun mensajeMostrado() = _estado.update { it.copy(mensaje = null) }
}
