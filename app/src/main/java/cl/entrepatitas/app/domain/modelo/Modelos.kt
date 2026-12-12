package cl.entrepatitas.app.domain.modelo

import java.time.Instant

// Modelos del dominio (Informe 2, Figura 12: diagrama de clases del dominio).

enum class TipoReporte { PERDIDA, HALLAZGO }

enum class Sexo { MACHO, HEMBRA, DESCONOCIDO }

enum class EstadoReporte { ACTIVO, REENCONTRADO, CADUCADO, OCULTO }

enum class EstadoCoincidencia { PROPUESTA, CONFIRMADA, DESCARTADA }

enum class EstadoContacto { SOLICITADO, ACEPTADO, RECHAZADO }

enum class MotivoDenuncia { FALSA, ESTAFA, OTRO }

enum class Rol { USUARIO, ADMIN }

/** Rol del usuario en una coincidencia: dueño de la mascota o quien reportó el hallazgo. */
enum class RolCoincidencia { DUENO, HALLAZGO }

enum class OrigenEtiqueta { MLKIT, PALETTE }

/** Qué ocurrió, según el primer paso del asistente de publicación. */
enum class ClaseReporte { PERDIDA, HALLAZGO_CON_RESPONSABLE, AVISTAMIENTO }

data class Coordenada(val lat: Double, val lng: Double)

data class AreaServicio(val centro: Coordenada, val radioM: Int)

data class Reporte(
    val id: String,
    val tipo: TipoReporte,
    val especieId: Int,
    val especie: String,
    val colorId: Int,
    val color: String,
    val tamanoId: Int,
    val tamano: String,
    val razaId: Int?,
    val raza: String?,
    val sexo: Sexo,
    val nombreMascota: String?,
    val conResponsable: Boolean?,
    val fechaEvento: Instant,
    val ubicacionAprox: Coordenada,
    val estado: EstadoReporte,
    val caducaEn: Instant,
    val creadoEn: Instant,
    val actualizadoEn: Instant = creadoEn,
    val esMio: Boolean,
    val fotos: List<String>,
    val etiquetas: List<String>,
) {
    val clase: ClaseReporte
        get() = when {
            tipo == TipoReporte.PERDIDA -> ClaseReporte.PERDIDA
            conResponsable == true -> ClaseReporte.HALLAZGO_CON_RESPONSABLE
            else -> ClaseReporte.AVISTAMIENTO
        }
}

data class Componentes(
    val color: Double,
    val tamano: Double,
    val etiquetas: Double,
    val sexo: Double,
    val raza: Double,
    val cercania: Double,
)

data class Coincidencia(
    val id: String,
    val rol: RolCoincidencia,
    val estado: EstadoCoincidencia,
    val contacto: EstadoContacto?,
    val puntaje: Double,
    val distanciaM: Int,
    val creadaEn: Instant,
    val resueltaEn: Instant?,
    val conversacionId: String?,
    val miReporteId: String,
    val otroReporteId: String,
    val conResponsable: Boolean,
    val nombreMascota: String?,
)

data class DetalleCoincidencia(
    val coincidencia: Coincidencia,
    val componentes: Componentes,
    val reportePerdidaId: String,
    val reporteHallazgoId: String,
)

data class Conversacion(
    val id: String,
    val coincidenciaId: String,
    val creadaEn: Instant,
    val cerradaEn: Instant?,
    val rol: RolCoincidencia,
    val otroNombre: String,
    val nombreMascota: String?,
    val especie: String,
    val reportePerdidaId: String,
    val reporteHallazgoId: String,
    val foto: String?,
    val ultimoMensaje: String?,
    val ultimoEnviadoEn: Instant?,
    val ultimoEsMio: Boolean,
    /** Cuándo marqué la entrega (dueño: «la recuperé»; quien la encontró: «la entregué»). */
    val entregaMia: Instant? = null,
    /** Cuándo la marcó la otra parte: si yo no lo he hecho, me toca confirmar. */
    val entregaOtro: Instant? = null,
)

data class Mensaje(
    val id: String,
    val conversacionId: String,
    val emisorId: String,
    val contenido: String,
    val enviadoEn: Instant,
)

data class Cuenta(
    val id: String,
    val nombreVisible: String,
    val rol: Rol,
    val suspendidoHasta: Instant?,
    val suspendido: Boolean,
    val creadoEn: Instant,
    val correo: String?,
)

data class DenunciaAgrupada(
    val reporteId: String,
    val cantidad: Int,
    val motivo: MotivoDenuncia,
    val detalles: List<String>,
    val primeraEn: Instant,
    val autorNombre: String,
    val autorSuspendidoHasta: Instant?,
)

data class EtiquetaConfirmada(val etiqueta: String, val origen: OrigenEtiqueta)

/** Datos que el usuario completa en el asistente antes de publicar o editar. */
data class BorradorReporte(
    val clase: ClaseReporte? = null,
    val especieId: Int? = null,
    val colorId: Int? = null,
    val tamanoId: Int? = null,
    val razaId: Int? = null,
    val sexo: Sexo = Sexo.DESCONOCIDO,
    val nombreMascota: String = "",
    val fechaEvento: Instant? = null,
    val ubicacion: Coordenada? = null,
    val cantidadFotos: Int = 0,
    val etiquetas: List<EtiquetaConfirmada> = emptyList(),
) {
    val tipo: TipoReporte?
        get() = when (clase) {
            null -> null
            ClaseReporte.PERDIDA -> TipoReporte.PERDIDA
            else -> TipoReporte.HALLAZGO
        }
    val conResponsable: Boolean?
        get() = when (clase) {
            ClaseReporte.HALLAZGO_CON_RESPONSABLE -> true
            ClaseReporte.AVISTAMIENTO -> false
            else -> null
        }
}

data class FiltrosBusqueda(
    val clase: ClaseReporte? = null,
    val especieId: Int? = null,
    val colorId: Int? = null,
    val tamanoId: Int? = null,
    val razaId: Int? = null,
    /** Solo eventos de los últimos N días (null: cualquier fecha). */
    val ultimosDias: Int? = null,
    val radioKm: Int = 2,
) {
    val cantidadActivos: Int
        get() = listOfNotNull(clase, colorId, tamanoId, razaId, ultimosDias).size
}
