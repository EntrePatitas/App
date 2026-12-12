package cl.entrepatitas.app.ui.pantallas.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.entrepatitas.app.data.dispositivo.Preferencias
import cl.entrepatitas.app.data.remoto.Errores
import cl.entrepatitas.app.domain.casosdeuso.EnviarMensaje
import cl.entrepatitas.app.domain.modelo.Conversacion
import cl.entrepatitas.app.domain.modelo.Mensaje
import cl.entrepatitas.app.domain.modelo.RolCoincidencia
import cl.entrepatitas.app.domain.repositorio.AuthRepository
import cl.entrepatitas.app.domain.repositorio.ChatRepository
import cl.entrepatitas.app.domain.repositorio.ReporteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

/** Título del chat: la familia de la mascota o el nombre visible de quien la encontró. */
fun Conversacion.titulo(): String =
    if (rol == RolCoincidencia.HALLAZGO && nombreMascota != null) "Familia de $nombreMascota" else otroNombre

fun Conversacion.subtitulo(): String = "Reencuentro de ${nombreMascota ?: especie.lowercase()}"

data class EstadoChats(
    val cargando: Boolean = true,
    val error: String? = null,
    val lista: List<Conversacion> = emptyList(),
    val lecturas: Map<String, Instant?> = emptyMap(),
) {
    fun noLeido(c: Conversacion): Boolean {
        val ultimo = c.ultimoEnviadoEn ?: return false
        return !c.ultimoEsMio && (lecturas[c.id]?.let { ultimo.isAfter(it) } ?: true)
    }
}

/** 11 · Lista de chats (RF-15). */
@OptIn(kotlinx.coroutines.FlowPreview::class)
class ChatsViewModel(private val chat: ChatRepository, private val preferencias: Preferencias) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoChats())
    val estado: StateFlow<EstadoChats> = _estado.asStateFlow()

    init {
        cargar()
        viewModelScope.launch { chat.actividad().debounce(300).collect { cargar(silencioso = true) } }
    }

    fun cargar(silencioso: Boolean = false) = viewModelScope.launch {
        if (!silencioso) _estado.update { it.copy(cargando = true, error = null) }
        try {
            val lista = chat.listar().sortedByDescending { it.ultimoEnviadoEn ?: it.creadaEn }
            _estado.update {
                it.copy(cargando = false, lista = lista, error = null, lecturas = lista.associate { c -> c.id to preferencias.ultimaLectura(c.id) })
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(cargando = false, error = Errores.mensaje(e)) }
        }
    }
}

/** Mensaje en pantalla: los propios se muestran al instante y se confirman al guardarse. */
data class MensajeUi(val mensaje: Mensaje, val mio: Boolean, val pendiente: Boolean = false, val fallido: Boolean = false)

data class EstadoChat(
    val cargando: Boolean = true,
    val error: String? = null,
    val conversacion: Conversacion? = null,
    val mensajes: List<MensajeUi> = emptyList(),
    val mensaje: String? = null,
    val procesando: Boolean = false,
)

/** 12 · Conversación privada en tiempo real (CU-10). */
class ChatViewModel(
    private val id: String,
    private val chat: ChatRepository,
    private val enviarMensaje: EnviarMensaje,
    private val auth: AuthRepository,
    private val preferencias: Preferencias,
    private val reportes: ReporteRepository,
) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoChat())
    val estado: StateFlow<EstadoChat> = _estado.asStateFlow()
    private val yo get() = auth.usuarioId()

    init {
        cargar()
        viewModelScope.launch {
            chat.nuevosMensajes(id).collect { m -> agregar(m) }
        }
    }

    fun cargar() = viewModelScope.launch {
        _estado.update { it.copy(cargando = it.conversacion == null, error = null) }
        try {
            val conversacion = chat.obtener(id) ?: error("Este chat ya no está disponible.")
            val mensajes = chat.mensajes(id)
            _estado.update { e ->
                val pendientes = e.mensajes.filter { it.pendiente || it.fallido }
                e.copy(
                    cargando = false, conversacion = conversacion,
                    mensajes = mensajes.map { MensajeUi(it, it.emisorId == yo) } + pendientes,
                )
            }
            marcarLeido()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(cargando = false, error = Errores.mensaje(e)) }
        }
    }

    private fun agregar(m: Mensaje) {
        _estado.update { e ->
            if (e.mensajes.any { it.mensaje.id == m.id }) e
            else e.copy(mensajes = e.mensajes + MensajeUi(m, m.emisorId == yo))
        }
        marcarLeido()
    }

    fun marcarLeido() {
        val ultimo = _estado.value.mensajes.lastOrNull()?.mensaje?.enviadoEn ?: Instant.now()
        preferencias.marcarLeido(id, maxOf(ultimo, Instant.now()))
    }

    fun enviar(texto: String) {
        val limpio = texto.trim()
        if (limpio.isEmpty()) return
        val temporal = Mensaje("local-${UUID.randomUUID()}", id, yo.orEmpty(), limpio, Instant.now())
        _estado.update { it.copy(mensajes = it.mensajes + MensajeUi(temporal, mio = true, pendiente = true)) }
        viewModelScope.launch {
            try {
                val guardado = enviarMensaje(id, limpio) ?: return@launch
                _estado.update { e ->
                    val sinTemporal = e.mensajes.filterNot { it.mensaje.id == temporal.id }
                    if (sinTemporal.any { it.mensaje.id == guardado.id }) e.copy(mensajes = sinTemporal)
                    else e.copy(mensajes = sinTemporal + MensajeUi(guardado, true))
                }
                marcarLeido()
            } catch (ex: Exception) {
                if (ex is kotlinx.coroutines.CancellationException) throw ex
                _estado.update { e ->
                    e.copy(
                        mensajes = e.mensajes.map { if (it.mensaje.id == temporal.id) it.copy(pendiente = false, fallido = true) else it },
                        mensaje = Errores.mensaje(ex),
                    )
                }
            }
        }
    }

    fun reintentar(m: MensajeUi) {
        _estado.update { e -> e.copy(mensajes = e.mensajes.filterNot { it.mensaje.id == m.mensaje.id }) }
        enviar(m.mensaje.contenido)
    }

    /**
     * Una parte marca la entrega (el dueño «la recuperé»; quien la encontró «la entregué»).
     * Se cierra su reporte y se le pide confirmar a la otra parte; si no responde en 3 días,
     * el reencuentro se cierra solo (prueba QA: antes quedaba abierto el reporte de la pérdida).
     */
    fun marcarEntrega() = viewModelScope.launch {
        val c = _estado.value.conversacion ?: return@launch
        _estado.update { it.copy(procesando = true) }
        try {
            val miReporte = if (c.rol == RolCoincidencia.DUENO) c.reportePerdidaId else c.reporteHallazgoId
            val r = reportes.marcarReencontrado(miReporte, c.coincidenciaId)
            _estado.update {
                it.copy(procesando = false, mensaje = if (r == "COMPLETA") "¡Qué alegría! Marcamos el reencuentro y cerramos el chat."
                    else "Listo. Le pedimos a ${c.otroNombre} que confirme la entrega.")
            }
            cargar()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(procesando = false, mensaje = Errores.mensaje(e)) }
        }
    }

    /** Respuesta a la entrega que marcó la otra parte. */
    fun responderEntrega(confirma: Boolean) = viewModelScope.launch {
        val c = _estado.value.conversacion ?: return@launch
        _estado.update { it.copy(procesando = true) }
        try {
            chat.responderEntrega(c.coincidenciaId, confirma)
            _estado.update {
                it.copy(procesando = false, mensaje = if (confirma) "¡Qué alegría! Marcamos el reencuentro y cerramos el chat."
                    else "Le avisamos a ${c.otroNombre} que la entrega aún no ocurre.")
            }
            cargar()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(procesando = false, mensaje = Errores.mensaje(e)) }
        }
    }

    fun mensajeMostrado() = _estado.update { it.copy(mensaje = null) }
}
