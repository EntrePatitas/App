package cl.entrepatitas.app.notificaciones

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import cl.entrepatitas.app.MainActivity
import cl.entrepatitas.app.R
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Destino al que lleva una notificación (campo «destino» del mensaje FCM). */
data class DestinoNotificacion(val destino: String, val id: String)

/** Canales de notificación y eventos de navegación desde las notificaciones. */
object Notificaciones {
    const val CANAL_COINCIDENCIAS = "coincidencias"
    const val CANAL_MENSAJES = "mensajes"
    const val CANAL_REPORTES = "reportes"
    const val EXTRA_DESTINO = "destino"
    const val EXTRA_ID = "id"

    private val _destinos = MutableSharedFlow<DestinoNotificacion>(replay = 1, extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val destinos: SharedFlow<DestinoNotificacion> = _destinos.asSharedFlow()

    /** Conversación abierta en pantalla: sus mensajes no generan notificación. */
    @Volatile var conversacionAbierta: String? = null

    fun emitir(destino: DestinoNotificacion) { _destinos.tryEmit(destino) }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun consumido() { _destinos.resetReplayCache() }

    fun crearCanales(contexto: Context) {
        val gestor = contexto.getSystemService(NotificationManager::class.java)
        gestor.createNotificationChannels(listOf(
            NotificationChannel(CANAL_COINCIDENCIAS, contexto.getString(R.string.canal_coincidencias), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = contexto.getString(R.string.canal_coincidencias_desc) },
            NotificationChannel(CANAL_MENSAJES, contexto.getString(R.string.canal_mensajes), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = contexto.getString(R.string.canal_mensajes_desc) },
            NotificationChannel(CANAL_REPORTES, contexto.getString(R.string.canal_reportes), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = contexto.getString(R.string.canal_reportes_desc) },
        ))
    }

    fun mostrar(contexto: Context, titulo: String, cuerpo: String, canal: String, destino: String?, id: String?, etiqueta: String?) {
        if (ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33) return
        val intent = Intent(contexto, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_DESTINO, destino)
            putExtra(EXTRA_ID, id)
        }
        val pendiente = PendingIntent.getActivity(
            contexto, (etiqueta ?: titulo).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notificacion = NotificationCompat.Builder(contexto, canal)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setColor(ContextCompat.getColor(contexto, R.color.tinta))
            .setContentTitle(titulo)
            .setContentText(cuerpo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(cuerpo))
            .setAutoCancel(true)
            .setContentIntent(pendiente)
            .setPriority(if (canal == CANAL_REPORTES) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { NotificationManagerCompat.from(contexto).notify(etiqueta, 0, notificacion) }
    }
}
