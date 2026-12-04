package cl.entrepatitas.app.notificaciones

import cl.entrepatitas.app.data.repositorio.DispositivoRepositoryImpl
import cl.entrepatitas.app.domain.repositorio.AuthRepository
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * Recibe las notificaciones push de Firebase Cloud Messaging que envía la Edge Function
 * notificar-coincidencia (RF-13, RF-15 y RF-20).
 */
class ServicioMensajeria : FirebaseMessagingService() {

    private val dispositivos: DispositivoRepositoryImpl by inject()
    private val auth: AuthRepository by inject()
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        if (auth.usuarioId() == null) return
        alcance.launch { runCatching { dispositivos.registrar(token) } }
    }

    override fun onMessageReceived(mensaje: RemoteMessage) {
        val datos = mensaje.data
        val destino = datos["destino"]
        val id = datos["id"]
        // No se avisa de un mensaje del chat que el usuario tiene abierto.
        if (destino == "chat" && id != null && id == Notificaciones.conversacionAbierta) return
        val titulo = mensaje.notification?.title ?: datos["titulo"] ?: return
        val cuerpo = mensaje.notification?.body ?: datos["cuerpo"].orEmpty()
        val canal = mensaje.notification?.channelId ?: when (destino) {
            "chat", "solicitud" -> Notificaciones.CANAL_MENSAJES
            "reporte" -> Notificaciones.CANAL_REPORTES
            else -> Notificaciones.CANAL_COINCIDENCIAS
        }
        Notificaciones.mostrar(this, titulo, cuerpo, canal, destino, id, mensaje.notification?.tag ?: "$destino-$id")
    }
}
