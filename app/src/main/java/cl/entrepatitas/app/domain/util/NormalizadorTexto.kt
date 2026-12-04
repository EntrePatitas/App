package cl.entrepatitas.app.domain.util

import cl.entrepatitas.app.domain.modelo.Categoria
import cl.entrepatitas.app.domain.modelo.Sinonimo
import java.text.Normalizer

/**
 * Normalización de colores y palabras (Informe 2, «Normalización de colores y palabras»).
 * Reduce cada término a un único valor del catálogo. Replica la función
 * normalizar_termino de la base de datos, para usarla sin conexión con las
 * etiquetas de ML Kit y en el buscador.
 */
object NormalizadorTexto {

    /** Matices que se omiten al buscar palabras clave («café claro» → «café»). */
    private val MATICES = setOf("claro", "clara", "oscuro", "oscura", "de", "del", "color", "tono", "muy", "medio")

    /** Palabras que no aportan al buscador y no se informan como «no reconocidas». */
    private val OMITIR = setOf(
        "de", "del", "la", "el", "los", "las", "un", "una", "y", "con", "en", "color", "tono",
        "claro", "clara", "oscuro", "oscura", "muy", "perdido", "perdida", "encontrado",
        "encontrada", "visto", "vista", "mi", "su",
    )

    private val DIACRITICOS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NO_ALFANUMERICO = Regex("[^a-z0-9 ]")
    private val ESPACIOS = Regex("\\s+")

    /** Limpieza: minúsculas, sin tildes, sin signos y sin espacios sobrantes («Marrón» → «marron»). */
    fun limpiar(texto: String?): String {
        if (texto == null) return ""
        val sinTildes = Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD).replace(DIACRITICOS, "")
        return sinTildes.replace(NO_ALFANUMERICO, " ").replace(ESPACIOS, " ").trim()
    }

    /**
     * Devuelve el identificador del catálogo al que equivale el texto, o null si no hay
     * equivalencia o si hay más de una (en ese caso el usuario debe elegir del catálogo).
     */
    fun resolver(texto: String?, categoria: Categoria, sinonimos: List<Sinonimo>): Int? {
        val limpio = limpiar(texto)
        if (limpio.isEmpty()) return null
        val deCategoria = sinonimos.filter { it.categoria == categoria }

        // 1) Frase completa.
        var ids = deCategoria.filter { it.termino == limpio }.map { it.valorId }.toSet()

        // 2) Palabras clave, omitiendo matices.
        if (ids.isEmpty()) {
            val palabras = limpio.split(' ').filter { it !in MATICES }
            val sinMatiz = palabras.joinToString(" ")
            ids = deCategoria.filter { it.termino == sinMatiz || it.termino in palabras }.map { it.valorId }.toSet()
        }

        // 3) Sin equivalencia o ambigüedad: no se decide automáticamente.
        return ids.singleOrNull()
    }

    data class Interpretacion(
        val valores: Map<Categoria, Int>,
        val noReconocidas: List<String>,
        val ambigua: Boolean,
    )

    /** Interpreta el texto del buscador: «perro café claro pequeño» → especie, color y tamaño. */
    fun interpretar(texto: String?, sinonimos: List<Sinonimo>): Interpretacion {
        val palabras = limpiar(texto).split(' ').filter { it.isNotEmpty() }
        val valores = mutableMapOf<Categoria, Int>()
        val noReconocidas = mutableListOf<String>()
        var ambigua = false
        val porTermino = sinonimos.groupBy { it.termino }

        var i = 0
        while (i < palabras.size) {
            var avance = 0
            // Busca primero la frase más larga (hasta 3 palabras) y luego palabras sueltas.
            for (largo in minOf(3, palabras.size - i) downTo 1) {
                val frase = palabras.subList(i, i + largo).joinToString(" ")
                val coincidencias = porTermino[frase] ?: continue
                for (s in coincidencias) {
                    val previo = valores[s.categoria]
                    if (previo != null && previo != s.valorId) ambigua = true else valores[s.categoria] = s.valorId
                }
                avance = largo
                break
            }
            if (avance == 0) {
                if (palabras[i] !in OMITIR) noReconocidas += palabras[i]
                avance = 1
            }
            i += avance
        }
        return Interpretacion(valores, noReconocidas, ambigua)
    }
}
