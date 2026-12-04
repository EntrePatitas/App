package cl.entrepatitas.app.domain.util

import cl.entrepatitas.app.domain.modelo.Coordenada
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cálculo espacial (Informe 2, «Lógica Técnica de Cálculo Espacial»).
 *
 * El filtro por radio se ejecuta en la base de datos con PostGIS (ST_DWithin).
 * En la aplicación, Haversine se usa solo para mostrar distancias aproximadas
 * al usuario («a 1,2 km») y para validar el área de servicio antes de enviar.
 */
object Haversine {
    /** Radio medio de la Tierra en metros. */
    const val RADIO_TIERRA_M = 6_371_000.0

    /**
     * a = sin²(Δφ/2) + cos φ₁ · cos φ₂ · sin²(Δλ/2)
     * d = 2R · atan2(√a, √(1 − a))
     */
    fun distanciaM(a: Coordenada, b: Coordenada): Double {
        val phi1 = Math.toRadians(a.lat)
        val phi2 = Math.toRadians(b.lat)
        val dPhi = Math.toRadians(b.lat - a.lat)
        val dLambda = Math.toRadians(b.lng - a.lng)
        val h = sin(dPhi / 2) * sin(dPhi / 2) + cos(phi1) * cos(phi2) * sin(dLambda / 2) * sin(dLambda / 2)
        return 2 * RADIO_TIERRA_M * atan2(sqrt(h), sqrt(1 - h))
    }

    /**
     * Aproximación equirrectangular: x = Δλ · cos φₘ, y = Δφ, d = R · √(x² + y²).
     * Adecuada para distancias urbanas cortas.
     */
    fun distanciaEquirrectangularM(a: Coordenada, b: Coordenada): Double {
        val phiM = Math.toRadians((a.lat + b.lat) / 2)
        val x = Math.toRadians(b.lng - a.lng) * cos(phiM)
        val y = Math.toRadians(b.lat - a.lat)
        return RADIO_TIERRA_M * sqrt(x * x + y * y)
    }

    /** «a 350 m», «a 1,2 km», «a 15 km» (formato chileno, coma decimal). */
    fun formatear(distanciaM: Double): String = when {
        distanciaM < 50 -> "a menos de 50 m"
        distanciaM < 1000 -> "a ${((distanciaM / 50).roundToInt() * 50)} m"
        distanciaM < 10_000 -> "a ${"%.1f".format(java.util.Locale.forLanguageTag("es-CL"), distanciaM / 1000)} km"
        else -> "a ${(distanciaM / 1000).roundToInt()} km"
    }
}
