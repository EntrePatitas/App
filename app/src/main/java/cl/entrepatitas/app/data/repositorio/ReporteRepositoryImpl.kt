package cl.entrepatitas.app.data.repositorio

import cl.entrepatitas.app.data.remoto.ClienteSupabase
import cl.entrepatitas.app.data.remoto.PrevisualizacionDto
import cl.entrepatitas.app.data.remoto.ReporteDto
import cl.entrepatitas.app.data.remoto.UbicacionDto
import cl.entrepatitas.app.data.remoto.instante
import cl.entrepatitas.app.domain.modelo.BorradorReporte
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.FiltrosBusqueda
import cl.entrepatitas.app.domain.modelo.MotivoDenuncia
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.modelo.TipoReporte
import cl.entrepatitas.app.domain.repositorio.ArchivoFoto
import cl.entrepatitas.app.domain.repositorio.Previsualizacion
import cl.entrepatitas.app.domain.repositorio.ReporteRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Módulos de Gestión de Reportes y de Geolocalización y Búsqueda. */
class ReporteRepositoryImpl(private val supabase: SupabaseClient) : ReporteRepository {

    private val columnas = Columns.raw(ReporteDto.COLUMNAS)

    override suspend fun buscar(centro: Coordenada, filtros: FiltrosBusqueda): List<Reporte> {
        val parametros = buildJsonObject {
            put("p_lat", centro.lat)
            put("p_lng", centro.lng)
            put("p_radio_m", filtros.radioKm * 1000)
            put("p_tipo", filtros.clase?.let {
                when (it) {
                    ClaseReporte.PERDIDA -> "PERDIDA"
                    ClaseReporte.HALLAZGO_CON_RESPONSABLE -> "HALLAZGO"
                    ClaseReporte.AVISTAMIENTO -> "AVISTAMIENTO"
                }
            })
            put("p_especie_id", filtros.especieId)
            put("p_color_id", filtros.colorId)
            put("p_tamano_id", filtros.tamanoId)
            put("p_raza_id", filtros.razaId)
            put("p_desde", filtros.ultimosDias?.let { Instant.now().minus(it.toLong(), ChronoUnit.DAYS).toString() })
        }
        return supabase.postgrest.rpc("buscar_reportes", parametros) { select(columnas) }
            .decodeList<ReporteDto>().map { it.aDominio() }
    }

    override suspend fun obtener(id: String): Reporte? =
        supabase.from("reporte_visible").select(columnas) {
            filter { eq("id", id) }
        }.decodeSingleOrNull<ReporteDto>()?.aDominio()

    override suspend fun obtenerVarios(ids: List<String>): List<Reporte> {
        if (ids.isEmpty()) return emptyList()
        return supabase.from("reporte_visible").select(columnas) {
            filter { isIn("id", ids.distinct()) }
        }.decodeList<ReporteDto>().map { it.aDominio() }
    }

    override suspend fun misReportes(): List<Reporte> =
        supabase.from("reporte_visible").select(columnas) {
            filter { eq("es_mio", true) }
            order("creado_en", Order.DESCENDING)
        }.decodeList<ReporteDto>().map { it.aDominio() }

    /**
     * Sube las fotos ya comprimidas y sin metadatos a {usuario}/{reporte}/{orden}.jpg y luego
     * guarda el reporte, sus fotos y sus etiquetas en una sola transacción (publicar_reporte).
     * Si algo falla, borra las fotos subidas para no dejar archivos huérfanos.
     */
    override suspend fun publicar(
        id: String,
        borrador: BorradorReporte,
        fotos: List<ArchivoFoto>,
        alAvanzar: (Float) -> Unit,
    ): String {
        val usuario = supabase.auth.currentUserOrNull()?.id ?: error("Inicia sesión para publicar.")
        val bucket = supabase.storage.from(ClienteSupabase.BUCKET_FOTOS)
        val rutas = mutableListOf<String>()
        try {
            fotos.forEachIndexed { i, foto ->
                val ruta = "$usuario/$id/${i + 1}.jpg"
                bucket.upload(ruta, foto.bytes) {
                    upsert = false
                    contentType = ContentType.Image.JPEG
                }
                rutas += ruta
                alAvanzar((i + 1f) / (fotos.size + 1f))
            }
            val tipo = borrador.tipo ?: error("Falta el tipo de reporte.")
            val ubicacion = borrador.ubicacion ?: error("Falta la ubicación.")
            val parametros = buildJsonObject {
                put("p_id", id)
                put("p_tipo", tipo.name)
                put("p_especie_id", borrador.especieId)
                put("p_color_id", borrador.colorId)
                put("p_tamano_id", borrador.tamanoId)
                put("p_raza_id", borrador.razaId)
                put("p_sexo", borrador.sexo.name)
                put("p_nombre_mascota", borrador.nombreMascota.trim().ifEmpty { null }.takeIf { tipo == TipoReporte.PERDIDA })
                put("p_con_responsable", borrador.conResponsable)
                put("p_fecha_evento", borrador.fechaEvento.toString())
                put("p_lat", ubicacion.lat)
                put("p_lng", ubicacion.lng)
                putJsonArray("p_fotos") { rutas.forEach { add(JsonPrimitive(it)) } }
                put("p_etiquetas", buildJsonArray {
                    borrador.etiquetas.forEach { e ->
                        add(buildJsonObject {
                            put("etiqueta", e.etiqueta)
                            put("origen", e.origen.name)
                        })
                    }
                })
            }
            supabase.postgrest.rpc("publicar_reporte", parametros)
            alAvanzar(1f)
            return id
        } catch (e: Throwable) {
            if (rutas.isNotEmpty()) runCatching { bucket.delete(rutas) }
            throw e
        }
    }

    override suspend fun editar(id: String, borrador: BorradorReporte, ubicacionCambiada: Boolean) {
        val ubicacion = borrador.ubicacion.takeIf { ubicacionCambiada }
        supabase.postgrest.rpc("editar_reporte", buildJsonObject {
            put("p_id", id)
            put("p_especie_id", borrador.especieId)
            put("p_color_id", borrador.colorId)
            put("p_tamano_id", borrador.tamanoId)
            put("p_raza_id", borrador.razaId)
            put("p_sexo", borrador.sexo.name)
            put("p_nombre_mascota", borrador.nombreMascota.trim().ifEmpty { null })
            put("p_con_responsable", borrador.conResponsable)
            put("p_fecha_evento", borrador.fechaEvento.toString())
            put("p_lat", ubicacion?.lat)
            put("p_lng", ubicacion?.lng)
        })
    }

    override suspend fun eliminar(reporte: Reporte) {
        if (reporte.fotos.isNotEmpty()) {
            runCatching { supabase.storage.from(ClienteSupabase.BUCKET_FOTOS).delete(reporte.fotos) }
        }
        supabase.from("reporte").delete { filter { eq("id", reporte.id) } }
    }

    override suspend fun marcarReencontrado(id: String, coincidenciaId: String?): String? =
        supabase.postgrest.rpc("marcar_reencontrado", buildJsonObject {
            put("p_reporte_id", id)
            put("p_coincidencia_id", coincidenciaId)
        }).data.trim().trim('"').takeIf { it.isNotEmpty() && it != "null" }

    override suspend fun renovar(id: String): Instant {
        val respuesta = supabase.postgrest.rpc("renovar_reporte", buildJsonObject { put("p_reporte_id", id) })
        return instante(respuesta.data.trim('"'))
    }

    override suspend fun miUbicacionExacta(id: String): Coordenada? {
        val respuesta = supabase.postgrest.rpc("mi_ubicacion_exacta", buildJsonObject { put("p_reporte_id", id) })
        if (respuesta.data.isBlank() || respuesta.data == "null") return null
        return respuesta.decodeAs<UbicacionDto>().let { Coordenada(it.lat, it.lng) }
    }

    override suspend fun denunciar(id: String, motivo: MotivoDenuncia, detalle: String?) {
        supabase.from("denuncia").insert(buildJsonObject {
            put("reporte_id", id)
            put("motivo", motivo.name)
            put("detalle", detalle?.trim()?.ifEmpty { null })
        })
    }

    override suspend fun yaDenunciado(id: String): Boolean {
        val usuario = supabase.auth.currentUserOrNull()?.id ?: return false
        return supabase.from("denuncia").select(Columns.raw("id")) {
            filter {
                eq("reporte_id", id)
                eq("denunciante_id", usuario)
            }
        }.data.contains("\"id\"")
    }

    override suspend fun previsualizar(borrador: BorradorReporte): List<Previsualizacion> {
        val ubicacion = borrador.ubicacion ?: return emptyList()
        val parametros = buildJsonObject {
            put("p_especie_id", borrador.especieId)
            put("p_color_id", borrador.colorId)
            put("p_tamano_id", borrador.tamanoId)
            put("p_raza_id", borrador.razaId)
            put("p_sexo", borrador.sexo.name)
            put("p_fecha_evento", borrador.fechaEvento.toString())
            put("p_lat", ubicacion.lat)
            put("p_lng", ubicacion.lng)
            putJsonArray("p_etiquetas") { borrador.etiquetas.forEach { add(JsonPrimitive(it.etiqueta)) } }
        }
        return supabase.postgrest.rpc("previsualizar_coincidencias", parametros)
            .decodeList<PrevisualizacionDto>()
            .map { Previsualizacion(it.reporteId, it.puntaje, it.distanciaM) }
    }
}
