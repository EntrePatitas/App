package cl.entrepatitas.app.data.repositorio

import cl.entrepatitas.app.data.remoto.CoincidenciaDto
import cl.entrepatitas.app.data.remoto.DetalleCoincidenciaDto
import cl.entrepatitas.app.data.remoto.instante
import cl.entrepatitas.app.domain.modelo.Coincidencia
import cl.entrepatitas.app.domain.modelo.DetalleCoincidencia
import cl.entrepatitas.app.domain.modelo.EstadoCoincidencia
import cl.entrepatitas.app.domain.modelo.EstadoContacto
import cl.entrepatitas.app.domain.modelo.RolCoincidencia
import cl.entrepatitas.app.domain.repositorio.MatchRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/** Módulo Central de Match (RF-13, RF-14 y RF-19). */
class MatchRepositoryImpl(private val supabase: SupabaseClient) : MatchRepository {

    override suspend fun listar(): List<Coincidencia> =
        supabase.postgrest.rpc("listar_coincidencias").decodeList<CoincidenciaDto>().map { it.aDominio() }

    override suspend fun detalle(id: String): DetalleCoincidencia {
        val d = supabase.postgrest.rpc("detalle_coincidencia", buildJsonObject { put("p_id", id) })
            .decodeAs<DetalleCoincidenciaDto>()
        val rol = RolCoincidencia.valueOf(d.rol)
        return DetalleCoincidencia(
            coincidencia = Coincidencia(
                id = d.id,
                rol = rol,
                estado = EstadoCoincidencia.valueOf(d.estado),
                contacto = d.contacto?.let(EstadoContacto::valueOf),
                puntaje = d.puntaje,
                distanciaM = d.distanciaM,
                creadaEn = instante(d.creadaEn),
                resueltaEn = null,
                conversacionId = d.conversacionId,
                miReporteId = if (rol == RolCoincidencia.DUENO) d.reportePerdidaId else d.reporteHallazgoId,
                otroReporteId = if (rol == RolCoincidencia.DUENO) d.reporteHallazgoId else d.reportePerdidaId,
                conResponsable = d.conResponsable,
                nombreMascota = null,
            ),
            componentes = d.componentes.aDominio(),
            reportePerdidaId = d.reportePerdidaId,
            reporteHallazgoId = d.reporteHallazgoId,
        )
    }

    private fun textoONulo(data: String): String? =
        data.trim().trim('"').takeIf { it.isNotEmpty() && it != "null" }

    override suspend fun confirmar(id: String): String? =
        textoONulo(supabase.postgrest.rpc("confirmar_coincidencia", buildJsonObject { put("p_id", id) }).data)

    override suspend fun descartar(id: String) {
        supabase.postgrest.rpc("descartar_coincidencia", buildJsonObject { put("p_id", id) })
    }

    override suspend fun solicitarContacto(id: String) {
        supabase.postgrest.rpc("solicitar_contacto", buildJsonObject { put("p_id", id) })
    }

    override suspend fun responderContacto(id: String, acepta: Boolean): String? =
        textoONulo(
            supabase.postgrest.rpc("responder_contacto", buildJsonObject {
                put("p_id", id)
                put("p_acepta", JsonPrimitive(acepta))
            }).data,
        )

    /** Supabase Realtime: las políticas RLS filtran qué coincidencias recibe cada usuario. */
    override fun cambios(): Flow<Unit> = callbackFlow {
        val canal = supabase.channel("coincidencias-${UUID.randomUUID()}")
        val flujo = canal.postgresChangeFlow<PostgresAction>(schema = "public") { table = "coincidencia" }
        val trabajo = launch { flujo.collect { trySend(Unit) } }
        canal.subscribe()
        awaitClose {
            trabajo.cancel()
            kotlinx.coroutines.GlobalScope.launch {
                withContext(NonCancellable) { runCatching { supabase.realtime.removeChannel(canal) } }
            }
        }
    }
}
