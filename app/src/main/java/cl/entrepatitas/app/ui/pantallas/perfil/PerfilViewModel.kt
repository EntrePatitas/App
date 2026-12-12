package cl.entrepatitas.app.ui.pantallas.perfil

import cl.entrepatitas.app.ui.componentes.mensajeEntrega
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.entrepatitas.app.data.dispositivo.ModoTema
import cl.entrepatitas.app.data.dispositivo.Preferencias
import cl.entrepatitas.app.data.remoto.Errores
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.repositorio.AuthRepository
import cl.entrepatitas.app.domain.repositorio.DispositivoRepository
import cl.entrepatitas.app.domain.repositorio.ReporteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoPerfil(
    val cargando: Boolean = true,
    val error: String? = null,
    val reportes: List<Reporte> = emptyList(),
    val procesando: String? = null,
    val mensaje: String? = null,
    val cuentaEliminada: Boolean = false,
    val nombreCambiado: Boolean = false,
)

/** 13 · Perfil, «Mis reportes» y eliminación de la cuenta (RF-09, RF-16, RF-17). */
class PerfilViewModel(
    private val auth: AuthRepository,
    private val reportes: ReporteRepository,
    private val dispositivos: DispositivoRepository,
    private val preferencias: Preferencias,
) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoPerfil())
    val estado: StateFlow<EstadoPerfil> = _estado.asStateFlow()
    val tema: StateFlow<ModoTema> = preferencias.tema

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        _estado.update { it.copy(cargando = it.reportes.isEmpty(), error = null) }
        try {
            val lista = reportes.misReportes()
            _estado.update { it.copy(cargando = false, reportes = lista) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(cargando = false, error = Errores.mensaje(e)) }
        }
    }

    private fun accion(id: String, exito: String?, bloque: suspend () -> Unit) = viewModelScope.launch {
        _estado.update { it.copy(procesando = id) }
        try {
            bloque()
            _estado.update { it.copy(procesando = null, mensaje = exito ?: it.mensaje) }
            cargar()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(procesando = null, mensaje = Errores.mensaje(e)) }
        }
    }

    fun renovar(r: Reporte) = accion(r.id, "Reporte renovado por 30 días.") { reportes.renovar(r.id) }
    fun reencontrado(r: Reporte) = accion(r.id, null) {
        val resultado = reportes.marcarReencontrado(r.id)
        _estado.update { it.copy(mensaje = mensajeEntrega(resultado)) }
    }

    fun cambiarNombre(nombre: String) {
        if (nombre.trim().length !in 2..40) {
            _estado.update { it.copy(mensaje = "Tu nombre debe tener entre 2 y 40 caracteres.") }
            return
        }
        accion("nombre", "Nombre actualizado.") {
            auth.cambiarNombre(nombre)
            _estado.update { it.copy(nombreCambiado = true) }
        }
    }

    fun nombreActualizado() = _estado.update { it.copy(nombreCambiado = false) }

    fun cambiarTema(modo: ModoTema) = preferencias.cambiarTema(modo)

    fun eliminarCuenta() = viewModelScope.launch {
        _estado.update { it.copy(procesando = "cuenta") }
        try {
            runCatching { dispositivos.quitarTokenActual() }
            auth.eliminarCuenta()
            _estado.update { it.copy(procesando = null, cuentaEliminada = true) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(procesando = null, mensaje = Errores.mensaje(e)) }
        }
    }

    fun mensajeMostrado() = _estado.update { it.copy(mensaje = null) }
}
