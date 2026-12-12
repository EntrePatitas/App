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
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.pow

/** Sugerencias que el usuario debe confirmar o corregir antes de publicar (RF-08). */
data class Sugerencias(
    val especieId: Int?,
    val color: ColorCatalogo?,
    val etiquetas: List<EtiquetaConfirmada>,
)

/**
 * Etiquetado asistido en el dispositivo (Informe 2, «Procesamiento Multimedia e IA»):
 * el modelo base de Google ML Kit (Image Labeling) sugiere la especie y rasgos generales,
 * y la biblioteca Palette de Android sugiere el color dominante del animal, separado del
 * fondo con la segmentación de sujetos de ML Kit. Ambos resultados se
 * normalizan al catálogo con la misma tabla de sinónimos («Dog» → Perro).
 */
class SugeridorEtiquetas {

    private val segmentador = SubjectSegmentation.getClient(
        SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build(),
    )

    private val etiquetador = ImageLabeling.getClient(
        ImageLabelerOptions.Builder().setConfidenceThreshold(UMBRAL).build(),
    )

    private val detectorAnimal = ImageLabeling.getClient(
        ImageLabelerOptions.Builder().setConfidenceThreshold(UMBRAL_ANIMAL).build(),
    )

    /**
     * ¿Se ve un perro o un gato en la foto? Usa el mismo modelo de ML Kit, en el teléfono.
     * Devuelve null si el modelo no respondió: en ese caso no se bloquea la foto.
     */
    suspend fun esPerroOGato(foto: Bitmap): Boolean? = withContext(Dispatchers.Default) {
        val etiquetas = runCatching {
            withTimeoutOrNull(6_000) { detectorAnimal.process(InputImage.fromBitmap(foto, 0)).await() }
        }.getOrNull() ?: return@withContext null
        etiquetas.any { NormalizadorTexto.limpiar(it.text) in ETIQUETAS_ANIMAL }
    }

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
            .filter { it.isNotEmpty() && it !in IGNORAR && it !in GENERICAS }
            .distinct()
            .take(5)
            .map { EtiquetaConfirmada(it, OrigenEtiqueta.MLKIT) }

        // Color principal: ML Kit separa al animal del fondo y Palette agrupa los colores de
        // sus píxeles; cada grupo se lleva al catálogo con distancia CIELAB.
        val color = colorPrincipal(foto, catalogos.colores)
        val etiquetaColor = color?.let { EtiquetaConfirmada(NormalizadorTexto.limpiar(it.nombre), OrigenEtiqueta.PALETTE) }

        Sugerencias(especieId, color, rasgos + listOfNotNull(etiquetaColor))
    }

    private suspend fun colorPrincipal(foto: Bitmap, colores: List<ColorCatalogo>): ColorCatalogo? {
        if (colores.isEmpty()) return null
        val muestra = escalar(foto, LADO_MUESTRA)
        val w = muestra.width
        val h = muestra.height
        val pixeles = IntArray(w * h).also { muestra.getPixels(it, 0, w, 0, 0, w, h) }

        // 1) Píxeles del animal según la máscara de ML Kit; si el modelo no está disponible,
        //    una elipse central (donde suele estar el animal al fotografiarlo).
        val mascara = mascaraAnimal(muestra)
        val seleccion = ArrayList<Int>(pixeles.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val dentro = if (mascara != null) mascara[i] >= 0.5f else {
                val dx = (x - w / 2f) / (w * 0.32f)
                val dy = (y - h / 2f) / (h * 0.36f)
                dx * dx + dy * dy <= 1f
            }
            if (dentro) seleccion += pixeles[i]
        }
        if (seleccion.size < 50) return null

        // 2) Palette agrupa los colores de esos píxeles (se empaquetan en una tira).
        val tira = Bitmap.createBitmap(seleccion.toIntArray(), seleccion.size, 1, Bitmap.Config.ARGB_8888)
        val paleta = Palette.from(tira).maximumColorCount(16).clearFilters().resizeBitmapArea(-1).generate()

        // 3) Votación por población; los grupos que no se parecen a ningún color del
        //    catálogo (restos de fondo) pesan menos.
        val votos = mutableMapOf<ColorCatalogo, Double>()
        var total = 0.0
        paleta.swatches.forEach { m ->
            val rgb = m.rgb and 0xFFFFFF
            val c = ColorCercano.masCercano(rgb, colores) ?: return@forEach
            val d = ColorCercano.distancia(rgb, c.rgb)
            val peso = m.population / (1.0 + (d / 25.0).pow(2))
            votos[c] = (votos[c] ?: 0.0) + peso
            total += peso
        }
        // Las sombras del pelaje caen en «Negro»: solo gana si cubre buena parte del animal.
        val negro = colores.firstOrNull { NormalizadorTexto.limpiar(it.nombre) == "negro" }
        if (negro != null && total > 0 && (votos[negro] ?: 0.0) / total < UMBRAL_NEGRO) {
            votos[negro] = (votos[negro] ?: 0.0) * 0.3
        }
        return votos.maxByOrNull { it.value }?.key
    }

    /** Confianza por píxel de que pertenece al animal, o null si el modelo no está disponible. */
    private suspend fun mascaraAnimal(foto: Bitmap): FloatArray? = runCatching {
        withTimeoutOrNull(4_000) {
            val resultado = segmentador.process(InputImage.fromBitmap(foto, 0)).await()
            val buffer = resultado.foregroundConfidenceMask ?: return@withTimeoutOrNull null
            buffer.rewind()
            FloatArray(foto.width * foto.height).also { buffer.get(it) }
        }
    }.getOrNull()?.takeIf { m -> m.count { it >= 0.5f } >= m.size / 50 }

    private fun escalar(foto: Bitmap, lado: Int): Bitmap {
        val escala = lado.toFloat() / maxOf(foto.width, foto.height)
        if (escala >= 1f) return foto
        return Bitmap.createScaledBitmap(foto, (foto.width * escala).toInt().coerceAtLeast(1), (foto.height * escala).toInt().coerceAtLeast(1), true)
    }

    private fun traducir(texto: String): String {
        val limpio = NormalizadorTexto.limpiar(texto)
        return TRADUCCIONES[limpio] ?: limpio
    }

    companion object {
        const val UMBRAL = 0.6f
        /** Confianza mínima para aceptar que la foto muestra un perro o un gato. */
        const val UMBRAL_ANIMAL = 0.5f

        /** Etiquetas de ML Kit (en inglés) que indican un perro o un gato en la foto. */
        private val ETIQUETAS_ANIMAL = setOf("dog", "cat", "pet", "puppy", "kitten", "whiskers")
        private const val LADO_MUESTRA = 256
        private const val UMBRAL_NEGRO = 0.55

        /** Etiquetas que ya están cubiertas por la especie y no aportan al match. */
        private val GENERICAS = setOf("perro", "gato", "mascota", "animal", "mamifero", "carnivoro", "cachorro", "gatito")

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
