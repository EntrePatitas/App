package cl.entrepatitas.app.data.dispositivo

import android.graphics.Bitmap
import androidx.palette.graphics.Palette
import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.Categoria
import cl.entrepatitas.app.domain.modelo.ColorCatalogo
import cl.entrepatitas.app.domain.modelo.EtiquetaConfirmada
import cl.entrepatitas.app.domain.modelo.OrigenEtiqueta
import cl.entrepatitas.app.domain.util.ColorCercano
import cl.entrepatitas.app.domain.util.NormalizadorTexto
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Sugerencias que el usuario debe confirmar o corregir antes de publicar (RF-08). */
data class Sugerencias(
    val especieId: Int?,
    val color: ColorCatalogo?,
    val etiquetas: List<EtiquetaConfirmada>,
)

/**
 * Etiquetado asistido en el dispositivo (Informe 2, «Procesamiento Multimedia e IA»):
 * el modelo base de Google ML Kit (Image Labeling) sugiere la especie y rasgos generales,
 * y la biblioteca Palette de Android sugiere el color dominante. Ambos resultados se
 * normalizan al catálogo con la misma tabla de sinónimos («Dog» → Perro).
 */
class SugeridorEtiquetas {

    private val etiquetador = ImageLabeling.getClient(
        ImageLabelerOptions.Builder().setConfidenceThreshold(UMBRAL).build(),
    )

    suspend fun sugerir(foto: Bitmap, catalogos: Catalogos): Sugerencias = withContext(Dispatchers.Default) {
        val etiquetas = runCatching {
            etiquetador.process(InputImage.fromBitmap(foto, 0)).await()
        }.getOrDefault(emptyList())

        // Especie: la primera etiqueta que el catálogo reconoce («Dog», «Cat»).
        val especieId = etiquetas.firstNotNullOfOrNull {
            NormalizadorTexto.resolver(it.text, Categoria.ESPECIE, catalogos.sinonimos)
        }

        // Rasgos generales del animal, traducidos cuando existe equivalencia conocida.
        val rasgos = etiquetas
            .map { traducir(it.text) }
            .filter { it.isNotEmpty() && it !in IGNORAR }
            .distinct()
            .take(5)
            .map { EtiquetaConfirmada(it, OrigenEtiqueta.MLKIT) }

        // Color dominante del centro de la foto (donde suele estar el animal).
        val color = colorDominante(foto)?.let { ColorCercano.masCercano(it, catalogos.colores) }
        val etiquetaColor = color?.let { EtiquetaConfirmada(NormalizadorTexto.limpiar(it.nombre), OrigenEtiqueta.PALETTE) }

        Sugerencias(especieId, color, rasgos + listOfNotNull(etiquetaColor))
    }

    private fun colorDominante(foto: Bitmap): Int? {
        val recorte = Bitmap.createBitmap(
            foto,
            (foto.width * 0.2f).toInt(), (foto.height * 0.2f).toInt(),
            (foto.width * 0.6f).toInt().coerceAtLeast(1), (foto.height * 0.6f).toInt().coerceAtLeast(1),
        )
        val paleta = Palette.from(recorte).maximumColorCount(16).generate()
        return (paleta.dominantSwatch ?: paleta.mutedSwatch ?: paleta.vibrantSwatch)?.rgb?.and(0xFFFFFF)
    }

    private fun traducir(texto: String): String {
        val limpio = NormalizadorTexto.limpiar(texto)
        return TRADUCCIONES[limpio] ?: limpio
    }

    companion object {
        const val UMBRAL = 0.6f

        /** Etiquetas del entorno que no describen al animal. */
        private val IGNORAR = setOf(
            "suelo", "cesped", "pasto", "cielo", "arbol", "planta", "edificio", "calle", "vehiculo",
            "auto", "mueble", "habitacion", "foto", "fotografia", "ropa", "piel humana",
        )

        private val TRADUCCIONES = mapOf(
            "dog" to "perro", "cat" to "gato", "pet" to "mascota", "puppy" to "cachorro",
            "kitten" to "gatito", "fur" to "pelaje", "whiskers" to "bigotes", "collar" to "collar",
            "snout" to "hocico", "ear" to "orejas", "tail" to "cola", "paw" to "patas",
            "grass" to "cesped", "sky" to "cielo", "tree" to "arbol", "plant" to "planta",
            "building" to "edificio", "road" to "calle", "car" to "auto", "vehicle" to "vehiculo",
            "furniture" to "mueble", "room" to "habitacion", "couch" to "mueble", "bed" to "mueble",
            "hand" to "piel humana", "skin" to "piel humana", "clothing" to "ropa", "jacket" to "ropa",
            "ground" to "suelo", "floor" to "suelo", "sand" to "suelo", "carnivore" to "carnivoro",
            "mammal" to "mamifero", "dog breed" to "perro de raza", "companion dog" to "perro de compania",
            "small animal" to "animal pequeno", "big cat" to "felino grande", "bird" to "ave",
        )
    }
}
