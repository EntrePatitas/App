package cl.entrepatitas.app.data.dispositivo

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

enum class ModoTema { SISTEMA, CLARO, OSCURO }

/** Preferencias locales del teléfono (no contienen datos personales). */
class Preferencias(contexto: Context) {
    private val prefs = contexto.getSharedPreferences("entrepatitas", Context.MODE_PRIVATE)

    private val _tema = MutableStateFlow(
        runCatching { ModoTema.valueOf(prefs.getString(TEMA, ModoTema.SISTEMA.name)!!) }.getOrDefault(ModoTema.SISTEMA),
    )
    val tema: StateFlow<ModoTema> = _tema.asStateFlow()

    fun cambiarTema(modo: ModoTema) {
        prefs.edit().putString(TEMA, modo.name).apply()
        _tema.value = modo
    }

    var radioKm: Int
        get() = prefs.getInt(RADIO, 2)
        set(valor) = prefs.edit().putInt(RADIO, valor).apply()

    /** Última vez que el usuario abrió cada chat: sirve para contar mensajes no leídos. */
    fun ultimaLectura(conversacionId: String): Instant? =
        prefs.getLong("$LECTURA$conversacionId", 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    fun marcarLeido(conversacionId: String, cuando: Instant = Instant.now()) {
        prefs.edit().putLong("$LECTURA$conversacionId", cuando.toEpochMilli()).apply()
    }

    var permisoNotificacionesPedido: Boolean
        get() = prefs.getBoolean(NOTIF, false)
        set(valor) = prefs.edit().putBoolean(NOTIF, valor).apply()

    private companion object {
        const val TEMA = "tema"
        const val RADIO = "radio_km"
        const val LECTURA = "lectura_"
        const val NOTIF = "permiso_notificaciones"
    }
}
