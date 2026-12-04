package cl.entrepatitas.app.domain.util

import cl.entrepatitas.app.domain.modelo.ColorCatalogo
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Asigna el color dominante que entrega Palette al más cercano de los siete colores
 * de referencia del catálogo (Informe 2: «El color de Palette se asigna al más cercano
 * de los siete colores de referencia, y el usuario lo confirma»).
 *
 * La distancia se mide en el espacio CIELAB, que se aproxima a la percepción humana
 * mejor que la distancia directa entre valores RGB.
 */
object ColorCercano {

    fun masCercano(rgb: Int, colores: List<ColorCatalogo>): ColorCatalogo? {
        if (colores.isEmpty()) return null
        val lab = aLab(rgb)
        return colores.minBy { distancia(lab, aLab(it.rgb)) }
    }

    /** Distancia perceptual (ΔE CIE76) entre dos colores 0xRRGGBB. */
    fun distancia(rgb1: Int, rgb2: Int): Double = distancia(aLab(rgb1), aLab(rgb2))

    private fun distancia(a: DoubleArray, b: DoubleArray): Double {
        val dl = a[0] - b[0]
        val da = a[1] - b[1]
        val db = a[2] - b[2]
        return sqrt(dl * dl + da * da + db * db)
    }

    /** Convierte un color sRGB (0xRRGGBB) a CIELAB (iluminante D65). */
    fun aLab(rgb: Int): DoubleArray {
        fun lineal(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        val r = lineal((rgb shr 16) and 0xFF)
        val g = lineal((rgb shr 8) and 0xFF)
        val b = lineal(rgb and 0xFF)

        val x = (r * 0.4124 + g * 0.3576 + b * 0.1805) / 0.95047
        val y = (r * 0.2126 + g * 0.7152 + b * 0.0722) / 1.00000
        val z = (r * 0.0193 + g * 0.1192 + b * 0.9505) / 1.08883

        fun f(t: Double) = if (t > 0.008856) cbrt(t) else (7.787 * t) + 16.0 / 116.0
        val fx = f(x)
        val fy = f(y)
        val fz = f(z)
        return doubleArrayOf(116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))
    }
}
