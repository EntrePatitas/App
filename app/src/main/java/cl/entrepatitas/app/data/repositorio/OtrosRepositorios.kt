package cl.entrepatitas.app.data.repositorio

import android.util.Log
import cl.entrepatitas.app.data.remoto.DenunciaAgrupadaDto
import cl.entrepatitas.app.domain.modelo.DenunciaAgrupada
import cl.entrepatitas.app.domain.repositorio.AdminRepository
import cl.entrepatitas.app.domain.repositorio.DispositivoRepository
import com.google.firebase.messaging.FirebaseMessaging
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/** Moderación de denuncias (RF-18): solo el rol ADMIN puede usar estas funciones. */
class AdminRepositoryImpl(private val supabase: SupabaseClient) : AdminRepository {

    override suspend fun denunciasPendientes(): List<DenunciaAgrupada> =
        supabase.postgrest.rpc("listar_denuncias").decodeList<DenunciaAgrupadaDto>().map { it.aDominio() }

    override suspend fun resolver(reporteId: String, acepta: Boolean, suspender: Boolean, hasta: Instant?) {
        supabase.postgrest.rpc("resolver_denuncia", buildJsonObject {
            put("p_reporte_id", reporteId)
            put("p_acepta", JsonPrimitive(acepta))
            put("p_accion", if (!acepta) null else if (suspender) "SUSPENDER" else "OCULTAR")
            put("p_hasta", hasta?.toString())
        })
    }
}

/** Tokens de Firebase Cloud Messaging del teléfono (tabla dispositivo). */
class DispositivoRepositoryImpl(private val supabase: SupabaseClient) : DispositivoRepository {

    override suspend fun registrarTokenActual() {
        runCatching {
            val token = FirebaseMessaging.getInstance().token.await()
            registrar(token)
        }.onFailure { Log.w("EntrePatitas", "No se registró el token FCM", it) }
    }

    suspend fun registrar(token: String) {
        supabase.postgrest.rpc("registrar_dispositivo", buildJsonObject { put("p_token", token) })
    }

    override suspend fun quitarTokenActual() {
        runCatching {
            val token = FirebaseMessaging.getInstance().token.await()
            supabase.postgrest.rpc("quitar_dispositivo", buildJsonObject { put("p_token", token) })
        }
    }
}
