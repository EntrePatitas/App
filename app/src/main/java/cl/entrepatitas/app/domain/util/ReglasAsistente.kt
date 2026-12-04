package cl.entrepatitas.app.domain.util

import cl.entrepatitas.app.domain.modelo.BorradorReporte
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.RazaCatalogo

/** Pasos del asistente de publicación (Informe 2, «Mapa de Navegación»; RNF-07). */
enum class PasoAsistente(val titulo: String) {
    QUE_PASO("¿Qué pasó?"),
    FOTOS_Y_RASGOS("Fotos y rasgos"),
    DETALLES("Más detalles"),
    LUGAR_Y_FECHA("¿Dónde y cuándo?"),
}

/**
 * Reglas de avance del asistente: cada paso solo permite seguir cuando sus datos
 * obligatorios están completos. Es lógica pura, cubierta por pruebas JUnit.
 */
object ReglasAsistente {
    val PASOS = PasoAsistente.entries

    fun numero(paso: PasoAsistente) = paso.ordinal + 1
    val total get() = PASOS.size

    fun tituloDetalles(clase: ClaseReporte?) = when (clase) {
        ClaseReporte.PERDIDA -> "Cuéntanos de tu mascota"
        ClaseReporte.HALLAZGO_CON_RESPONSABLE, ClaseReporte.AVISTAMIENTO -> "¿Puedes cuidarlo por ahora?"
        null -> PasoAsistente.DETALLES.titulo
    }

    fun tituloLugar(clase: ClaseReporte?) = when (clase) {
        ClaseReporte.PERDIDA -> "¿Dónde y cuándo se perdió?"
        else -> "¿Dónde y cuándo lo viste?"
    }

    fun erroresDelPaso(paso: PasoAsistente, b: BorradorReporte, razas: List<RazaCatalogo>): List<ErrorReporte> =
        when (paso) {
            PasoAsistente.QUE_PASO -> if (b.clase == null) listOf(ErrorReporte.SIN_CLASE) else emptyList()
            PasoAsistente.FOTOS_Y_RASGOS -> ValidadorReporte.validarRasgos(b, razas).filter {
                it in setOf(ErrorReporte.SIN_ESPECIE, ErrorReporte.SIN_COLOR, ErrorReporte.SIN_TAMANO,
                            ErrorReporte.SIN_FOTO, ErrorReporte.DEMASIADAS_FOTOS)
            }
            PasoAsistente.DETALLES -> ValidadorReporte.validarRasgos(b, razas).filter {
                it == ErrorReporte.NOMBRE_LARGO || it == ErrorReporte.RAZA_NO_CORRESPONDE
            }
            PasoAsistente.LUGAR_Y_FECHA -> emptyList() // se valida con el área de servicio al publicar
        }

    fun puedeAvanzar(paso: PasoAsistente, b: BorradorReporte, razas: List<RazaCatalogo>) =
        erroresDelPaso(paso, b, razas).isEmpty()

    fun siguiente(paso: PasoAsistente): PasoAsistente? = PASOS.getOrNull(paso.ordinal + 1)
    fun anterior(paso: PasoAsistente): PasoAsistente? = PASOS.getOrNull(paso.ordinal - 1)

    /** Al publicar un hallazgo se revisan antes las coincidencias (RF-13). */
    fun revisaCoincidenciasAntes(clase: ClaseReporte?) = clase != null && clase != ClaseReporte.PERDIDA
}
