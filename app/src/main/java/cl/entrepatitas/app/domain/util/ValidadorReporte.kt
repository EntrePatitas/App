package cl.entrepatitas.app.domain.util

import cl.entrepatitas.app.domain.modelo.AreaServicio
import cl.entrepatitas.app.domain.modelo.BorradorReporte
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.RazaCatalogo
import java.time.Duration
import java.time.Instant

/** Errores de validación de un reporte, con el mensaje que ve el usuario. */
enum class ErrorReporte(val mensaje: String) {
    SIN_CLASE("Elige qué pasó."),
    SIN_ESPECIE("Elige si es perro o gato."),
    SIN_COLOR("Elige el color principal."),
    SIN_TAMANO("Elige el tamaño."),
    SIN_FOTO("Agrega al menos una foto del animal."),
    DEMASIADAS_FOTOS("Puedes subir hasta 3 fotos."),
    SIN_FECHA("Indica la fecha y la hora."),
    FECHA_FUTURA("La fecha no puede ser futura."),
    SIN_UBICACION("Marca el lugar en el mapa."),
    FUERA_DEL_AREA("El lugar está fuera del área de servicio de San Fernando."),
    LEJOS_DE_TI("El lugar debe estar a menos de 3 km de donde estás."),
    NOMBRE_LARGO("El nombre puede tener hasta 30 caracteres."),
    RAZA_NO_CORRESPONDE("La raza no corresponde a la especie."),
}

/**
 * Validaciones del formulario de publicación (RF-04, RF-05 y RNF-08).
 * Son las mismas reglas que aplica la base de datos; validarlas en el teléfono evita
 * enviar reportes que serían rechazados y explica el motivo al usuario.
 */
object ValidadorReporte {
    const val MAX_FOTOS = 3
    const val MAX_NOMBRE = 30
    private val TOLERANCIA_RELOJ: Duration = Duration.ofMinutes(5)

    fun validarRasgos(b: BorradorReporte, razas: List<RazaCatalogo>): List<ErrorReporte> = buildList {
        if (b.clase == null) add(ErrorReporte.SIN_CLASE)
        if (b.especieId == null) add(ErrorReporte.SIN_ESPECIE)
        if (b.colorId == null) add(ErrorReporte.SIN_COLOR)
        if (b.tamanoId == null) add(ErrorReporte.SIN_TAMANO)
        if (b.cantidadFotos > MAX_FOTOS) add(ErrorReporte.DEMASIADAS_FOTOS)
        // El hallazgo o avistamiento necesita una foto (RF-05); en la pérdida es opcional.
        if (b.clase != null && b.clase != ClaseReporte.PERDIDA && b.cantidadFotos == 0) add(ErrorReporte.SIN_FOTO)
        if (b.nombreMascota.trim().length > MAX_NOMBRE) add(ErrorReporte.NOMBRE_LARGO)
        if (b.razaId != null && razas.none { it.id == b.razaId && it.especieId == b.especieId }) {
            add(ErrorReporte.RAZA_NO_CORRESPONDE)
        }
    }

    /** Distancia máxima entre el pin y la ubicación de quien publica. */
    const val RADIO_PUBLICACION_M = 3_000

    /**
     * [cercaDe] es la ubicación actual de quien publica: si se indica, el pin debe estar a
     * menos de [RADIO_PUBLICACION_M] de ella (evita publicar desde cualquier parte).
     */
    fun validarLugarYFecha(
        b: BorradorReporte,
        area: AreaServicio,
        ahora: Instant,
        cercaDe: cl.entrepatitas.app.domain.modelo.Coordenada? = null,
    ): List<ErrorReporte> = buildList {
        val fecha = b.fechaEvento
        when {
            fecha == null -> add(ErrorReporte.SIN_FECHA)
            fecha.isAfter(ahora.plus(TOLERANCIA_RELOJ)) -> add(ErrorReporte.FECHA_FUTURA)
        }
        val lugar = b.ubicacion
        when {
            lugar == null -> add(ErrorReporte.SIN_UBICACION)
            !dentroDelArea(lugar.lat, lugar.lng, area) -> add(ErrorReporte.FUERA_DEL_AREA)
            cercaDe != null && Haversine.distanciaM(cercaDe, lugar) > RADIO_PUBLICACION_M -> add(ErrorReporte.LEJOS_DE_TI)
        }
    }

    fun validar(b: BorradorReporte, razas: List<RazaCatalogo>, area: AreaServicio, ahora: Instant) =
        validarRasgos(b, razas) + validarLugarYFecha(b, area, ahora)

    /** RNF-08: el pin debe estar dentro del área de servicio (10 km desde la Plaza de Armas). */
    fun dentroDelArea(lat: Double, lng: Double, area: AreaServicio): Boolean =
        Haversine.distanciaM(area.centro, cl.entrepatitas.app.domain.modelo.Coordenada(lat, lng)) <= area.radioM
}
