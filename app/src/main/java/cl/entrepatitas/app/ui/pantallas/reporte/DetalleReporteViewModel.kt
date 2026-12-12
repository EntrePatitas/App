package cl.entrepatitas.app.ui.pantallas.reporte

import cl.entrepatitas.app.ui.componentes.mensajeEntrega
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.entrepatitas.app.data.dispositivo.ProveedorUbicacion
import cl.entrepatitas.app.data.remoto.Errores
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.MotivoDenuncia
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.repositorio.ReporteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoDetalle(
    val cargando: Boolean = true,
    val reporte: Reporte? = null,
    val error: String? = null,
    val miUbicacion: Coordenada? = null,
    val yaDenunciado: Boolean = false,
    val procesando: Boolean = false,
    val mensaje: String? = null,
    val eliminado: Boolean = false,
)

/** CU-06 (ver reporte), CU-13 (gestionar mis reportes) y CU-14 (denunciar). */
class DetalleReporteViewModel(
    private val id: String,
    private val reportes: ReporteRepository,
    private val ubicacion: ProveedorUbicacion,
) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoDetalle())
    val estado: StateFlow<EstadoDetalle> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        _estado.update { it.copy(cargando = it.reporte == null, error = null) }
        try {
            val r = reportes.obtener(id)
            if (r == null) {
                _estado.update { it.copy(cargando = false, error = "Este reporte ya no está disponible.") }
                return@launch
            }
            _estado.update { it.copy(cargando = false, reporte = r) }
            if (!r.esMio) {
                val ya = runCatching { reportes.yaDenunciado(id) }.getOrDefault(false)
                _estado.update { it.copy(yaDenunciado = ya) }
            }
            if (ubicacion.tienePermiso()) {
                val yo = runCatching { ubicacion.actual() }.getOrNull()
                _estado.update { it.copy(miUbicacion = yo) }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(cargando = false, error = Errores.mensaje(e)) }
        }
    }

    private fun accion(exito: String?, bloque: suspend () -> Unit) = viewModelScope.launch {
        _estado.update { it.copy(procesando = true) }
        try {
            bloque()
            _estado.update { it.copy(procesando = false, mensaje = exito ?: it.mensaje) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(procesando = false, mensaje = Errores.mensaje(e)) }
        }
    }

    fun denunciar(motivo: MotivoDenuncia, detalle: String) = accion("Gracias. Un administrador revisará la denuncia.") {
        reportes.denunciar(id, motivo, detalle)
        _estado.update { it.copy(yaDenunciado = true) }
    }

    fun marcarReencontrado() = accion(null) {
        val resultado = reportes.marcarReencontrado(id)
        _estado.update { it.copy(mensaje = mensajeEntrega(resultado)) }
        recargarSilencioso()
    }

    fun renovar() = accion("Reporte renovado por 30 días.") {
        reportes.renovar(id)
        recargarSilencioso()
    }

    fun eliminar() = accion(null) {
        val r = _estado.value.reporte ?: return@accion
        reportes.eliminar(r)
        _estado.update { it.copy(eliminado = true) }
    }

    fun mensajeMostrado() = _estado.update { it.copy(mensaje = null) }

    private suspend fun recargarSilencioso() {
        reportes.obtener(id)?.let { r -> _estado.update { it.copy(reporte = r) } }
    }
}
