package cl.entrepatitas.app.data.remoto

import cl.entrepatitas.app.domain.modelo.Coincidencia
import cl.entrepatitas.app.domain.modelo.Componentes
import cl.entrepatitas.app.domain.modelo.Conversacion
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.Cuenta
import cl.entrepatitas.app.domain.modelo.DenunciaAgrupada
import cl.entrepatitas.app.domain.modelo.EstadoCoincidencia
import cl.entrepatitas.app.domain.modelo.EstadoContacto
import cl.entrepatitas.app.domain.modelo.EstadoReporte
import cl.entrepatitas.app.domain.modelo.Mensaje
import cl.entrepatitas.app.domain.modelo.MotivoDenuncia
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.modelo.Rol
import cl.entrepatitas.app.domain.modelo.RolCoincidencia
import cl.entrepatitas.app.domain.modelo.Sexo
import cl.entrepatitas.app.domain.modelo.TipoReporte
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

// Objetos de transferencia con los nombres de columna de PostgreSQL (Tablas 17 a 19).

internal fun instante(texto: String): Instant = OffsetDateTime.parse(texto.replace(' ', 'T')).toInstant()
internal fun instanteONulo(texto: String?): Instant? = texto?.let(::instante)

@Serializable
data class ReporteDto(
    val id: String,
    val tipo: String,
    @SerialName("especie_id") val especieId: Int,
    val especie: String,
    @SerialName("color_id") val colorId: Int,
    val color: String,
    @SerialName("tamano_id") val tamanoId: Int,
    val tamano: String,
    @SerialName("raza_id") val razaId: Int? = null,
    val raza: String? = null,
    val sexo: String,
    @SerialName("nombre_mascota") val nombreMascota: String? = null,
    @SerialName("con_responsable") val conResponsable: Boolean? = null,
    @SerialName("fecha_evento") val fechaEvento: String,
    @SerialName("lat_aprox") val latAprox: Double,
    @SerialName("lng_aprox") val lngAprox: Double,
    val estado: String,
    @SerialName("caduca_en") val caducaEn: String,
    @SerialName("creado_en") val creadoEn: String,
    @SerialName("actualizado_en") val actualizadoEn: String? = null,
    @SerialName("es_mio") val esMio: Boolean = false,
    val fotos: List<String> = emptyList(),
    val etiquetas: List<String> = emptyList(),
) {
    fun aDominio() = Reporte(
        id = id,
        tipo = TipoReporte.valueOf(tipo),
        especieId = especieId, especie = especie,
        colorId = colorId, color = color,
        tamanoId = tamanoId, tamano = tamano,
        razaId = razaId, raza = raza,
        sexo = Sexo.valueOf(sexo),
        nombreMascota = nombreMascota,
        conResponsable = conResponsable,
        fechaEvento = instante(fechaEvento),
        ubicacionAprox = Coordenada(latAprox, lngAprox),
        estado = EstadoReporte.valueOf(estado),
        caducaEn = instante(caducaEn),
        creadoEn = instante(creadoEn),
        actualizadoEn = instanteONulo(actualizadoEn) ?: instante(creadoEn),
        esMio = esMio,
        fotos = fotos,
        etiquetas = etiquetas,
    )

    companion object {
        /** Columnas de la vista reporte_visible (sin geo_aprox). */
        const val COLUMNAS = "id,tipo,especie_id,especie,color_id,color,tamano_id,tamano,raza_id,raza,sexo," +
            "nombre_mascota,con_responsable,fecha_evento,lat_aprox,lng_aprox,estado,caduca_en,creado_en,actualizado_en," +
            "es_mio,fotos,etiquetas"
    }
}

@Serializable
data class CuentaDto(
    val id: String,
    @SerialName("nombre_visible") val nombreVisible: String,
    val rol: String,
    @SerialName("suspendido_hasta") val suspendidoHasta: String? = null,
    val suspendido: Boolean = false,
    @SerialName("creado_en") val creadoEn: String,
) {
    fun aDominio(correo: String?) = Cuenta(
        id = id,
        nombreVisible = nombreVisible,
        rol = Rol.valueOf(rol),
        suspendidoHasta = instanteONulo(suspendidoHasta),
        suspendido = suspendido,
        creadoEn = instante(creadoEn),
        correo = correo,
    )
}

@Serializable
data class CoincidenciaDto(
    val id: String,
    val rol: String,
    val estado: String,
    val contacto: String? = null,
    val puntaje: Double,
    @SerialName("distancia_m") val distanciaM: Int,
    @SerialName("creada_en") val creadaEn: String,
    @SerialName("resuelta_en") val resueltaEn: String? = null,
    @SerialName("conversacion_id") val conversacionId: String? = null,
    @SerialName("mi_reporte_id") val miReporteId: String,
    @SerialName("otro_reporte_id") val otroReporteId: String,
    @SerialName("con_responsable") val conResponsable: Boolean = false,
    @SerialName("nombre_mascota") val nombreMascota: String? = null,
) {
    fun aDominio() = Coincidencia(
        id = id,
        rol = RolCoincidencia.valueOf(rol),
        estado = EstadoCoincidencia.valueOf(estado),
        contacto = contacto?.let(EstadoContacto::valueOf),
        puntaje = puntaje,
        distanciaM = distanciaM,
        creadaEn = instante(creadaEn),
        resueltaEn = instanteONulo(resueltaEn),
        conversacionId = conversacionId,
        miReporteId = miReporteId,
        otroReporteId = otroReporteId,
        conResponsable = conResponsable,
        nombreMascota = nombreMascota,
    )
}

@Serializable
data class ComponentesDto(
    val color: Double, val tamano: Double, val etiquetas: Double,
    val sexo: Double, val raza: Double, val cercania: Double,
) {
    fun aDominio() = Componentes(color, tamano, etiquetas, sexo, raza, cercania)
}

@Serializable
data class DetalleCoincidenciaDto(
    val id: String,
    val rol: String,
    val estado: String,
    val contacto: String? = null,
    val puntaje: Double,
    @SerialName("distancia_m") val distanciaM: Int,
    @SerialName("creada_en") val creadaEn: String,
    @SerialName("reporte_perdida_id") val reportePerdidaId: String,
    @SerialName("reporte_hallazgo_id") val reporteHallazgoId: String,
    @SerialName("con_responsable") val conResponsable: Boolean = false,
    @SerialName("conversacion_id") val conversacionId: String? = null,
    val componentes: ComponentesDto,
)

@Serializable
data class ConversacionDto(
    val id: String,
    @SerialName("coincidencia_id") val coincidenciaId: String,
    @SerialName("creada_en") val creadaEn: String,
    @SerialName("cerrada_en") val cerradaEn: String? = null,
    val rol: String,
    @SerialName("otro_nombre") val otroNombre: String,
    @SerialName("nombre_mascota") val nombreMascota: String? = null,
    val especie: String,
    @SerialName("reporte_perdida_id") val reportePerdidaId: String,
    @SerialName("reporte_hallazgo_id") val reporteHallazgoId: String,
    val foto: String? = null,
    @SerialName("ultimo_mensaje") val ultimoMensaje: String? = null,
    @SerialName("ultimo_enviado_en") val ultimoEnviadoEn: String? = null,
    @SerialName("ultimo_es_mio") val ultimoEsMio: Boolean? = null,
    @SerialName("entrega_mia") val entregaMia: String? = null,
    @SerialName("entrega_otro") val entregaOtro: String? = null,
) {
    fun aDominio() = Conversacion(
        id = id,
        coincidenciaId = coincidenciaId,
        creadaEn = instante(creadaEn),
        cerradaEn = instanteONulo(cerradaEn),
        rol = RolCoincidencia.valueOf(rol),
        otroNombre = otroNombre,
        nombreMascota = nombreMascota,
        especie = especie,
        reportePerdidaId = reportePerdidaId,
        reporteHallazgoId = reporteHallazgoId,
        foto = foto,
        ultimoMensaje = ultimoMensaje,
        ultimoEnviadoEn = instanteONulo(ultimoEnviadoEn),
        ultimoEsMio = ultimoEsMio == true,
        entregaMia = instanteONulo(entregaMia),
        entregaOtro = instanteONulo(entregaOtro),
    )
}

@Serializable
data class MensajeDto(
    val id: String,
    @SerialName("conversacion_id") val conversacionId: String,
    @SerialName("emisor_id") val emisorId: String,
    val contenido: String,
    @SerialName("enviado_en") val enviadoEn: String,
) {
    fun aDominio() = Mensaje(id, conversacionId, emisorId, contenido, instante(enviadoEn))
}

@Serializable
data class DenunciaAgrupadaDto(
    @SerialName("reporte_id") val reporteId: String,
    val cantidad: Int,
    val motivo: String,
    val detalles: List<String> = emptyList(),
    @SerialName("primera_en") val primeraEn: String,
    @SerialName("autor_nombre") val autorNombre: String,
    @SerialName("autor_suspendido_hasta") val autorSuspendidoHasta: String? = null,
) {
    fun aDominio() = DenunciaAgrupada(
        reporteId = reporteId,
        cantidad = cantidad,
        motivo = MotivoDenuncia.valueOf(motivo),
        detalles = detalles,
        primeraEn = instante(primeraEn),
        autorNombre = autorNombre,
        autorSuspendidoHasta = instanteONulo(autorSuspendidoHasta),
    )
}

@Serializable
data class PrevisualizacionDto(
    @SerialName("reporte_id") val reporteId: String,
    val puntaje: Double,
    @SerialName("distancia_m") val distanciaM: Int,
)

// Catálogos
@Serializable data class EspecieDto(val id: Int, val nombre: String)
@Serializable data class ColorDto(val id: Int, val nombre: String, val hex: String, val orden: Int)
@Serializable data class TamanoDto(
    val id: Int, val nombre: String, val orden: Int,
    @SerialName("rango_perro") val rangoPerro: String,
    @SerialName("rango_gato") val rangoGato: String,
)
@Serializable data class RazaDto(
    val id: Int,
    @SerialName("especie_id") val especieId: Int,
    val nombre: String,
    @SerialName("es_mestizo") val esMestizo: Boolean,
    @SerialName("es_otra") val esOtra: Boolean,
    val orden: Int,
)
@Serializable data class SinonimoDto(
    val termino: String,
    val categoria: String,
    @SerialName("especie_id") val especieId: Int? = null,
    @SerialName("color_id") val colorId: Int? = null,
    @SerialName("tamano_id") val tamanoId: Int? = null,
    @SerialName("raza_id") val razaId: Int? = null,
)
@Serializable data class UbicacionDto(val lat: Double, val lng: Double)
