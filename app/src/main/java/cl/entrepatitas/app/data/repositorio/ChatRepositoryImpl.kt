package cl.entrepatitas.app.data.repositorio

import cl.entrepatitas.app.data.remoto.ConversacionDto
import cl.entrepatitas.app.data.remoto.MensajeDto
import cl.entrepatitas.app.domain.modelo.Conversacion
import cl.entrepatitas.app.domain.modelo.Mensaje
import cl.entrepatitas.app.domain.repositorio.ChatRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/** Módulo de Comunicación Privada (RF-15): chat en tiempo real con Supabase Realtime. */
@OptIn(DelicateCoroutinesApi::class)
class ChatRepositoryImpl(private val supabase: SupabaseClient) : ChatRepository {

    override suspend fun listar(): List<Conversacion> =
        supabase.postgrest.rpc("listar_conversaciones").decodeList<ConversacionDto>().map { it.aDominio() }

    override suspend fun obtener(id: String): Conversacion? = listar().firstOrNull { it.id == id }

    override suspend fun responderEntrega(coincidenciaId: String, confirma: Boolean): String? =
        supabase.postgrest.rpc("responder_entrega", buildJsonObject {
            put("p_id", coincidenciaId)
            put("p_confirma", confirma)
        }).data.trim().trim('"').takeIf { it.isNotEmpty() && it != "null" }

    override suspend fun mensajes(conversacionId: String): List<Mensaje> =
        supabase.from("mensaje").select {
            filter { eq("conversacion_id", conversacionId) }
            order("enviado_en", Order.ASCENDING)
            limit(500)
        }.decodeList<MensajeDto>().map { it.aDominio() }

    override suspend fun enviar(conversacionId: String, texto: String): Mensaje =
        supabase.from("mensaje").insert(buildJsonObject {
            put("conversacion_id", conversacionId)
            put("contenido", texto)
        }) { select() }.decodeSingle<MensajeDto>().aDominio()

    override fun nuevosMensajes(conversacionId: String): Flow<Mensaje> = callbackFlow {
        val canal = supabase.channel("chat-$conversacionId-${UUID.randomUUID()}")
        val flujo = canal.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "mensaje"
            filter("conversacion_id", FilterOperator.EQ, conversacionId)
        }
        val trabajo = launch {
            flujo.collect { accion -> runCatching { accion.decodeRecord<MensajeDto>().aDominio() }.onSuccess { trySend(it) } }
        }
        canal.subscribe()
        awaitClose {
            trabajo.cancel()
            GlobalScope.launch { withContext(NonCancellable) { runCatching { supabase.realtime.removeChannel(canal) } } }
        }
    }

    override fun actividad(): Flow<Unit> = callbackFlow {
        val canal = supabase.channel("actividad-${UUID.randomUUID()}")
        val mensajes = canal.postgresChangeFlow<PostgresAction.Insert>(schema = "public") { table = "mensaje" }
        val conversaciones = canal.postgresChangeFlow<PostgresAction>(schema = "public") { table = "conversacion" }
        val t1 = launch { mensajes.collect { trySend(Unit) } }
        val t2 = launch { conversaciones.collect { trySend(Unit) } }
        canal.subscribe()
        awaitClose {
            t1.cancel(); t2.cancel()
            GlobalScope.launch { withContext(NonCancellable) { runCatching { supabase.realtime.removeChannel(canal) } } }
        }
    }
}
