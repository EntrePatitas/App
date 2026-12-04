package cl.entrepatitas.app.data.dispositivo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.repositorio.ArchivoFoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.Instant
import cl.entrepatitas.app.domain.util.FormatoFecha

/** Metadatos útiles de una foto de la galería: se usan para precargar fecha y lugar. */
data class MetadatosFoto(val fecha: Instant?, val ubicacion: Coordenada?)

/** Resultado del procesamiento: la foto lista para subir y una versión reducida para el etiquetado. */
class FotoProcesada(val archivo: ArchivoFoto, val miniatura: Bitmap, val bytesOriginales: Long)

/**
 * Procesamiento local de fotografías (RF-07, RNF-06 y riesgo R7):
 * corrige la orientación, reduce el tamaño, comprime en JPEG y elimina los metadatos
 * EXIF (incluida la posición GPS, que podría revelar el domicilio) antes de subirla.
 */
class ProcesadorImagen(private val contexto: Context) {

    suspend fun procesar(uri: Uri): FotoProcesada = withContext(Dispatchers.IO) {
        val resolver = contexto.contentResolver
        val bytesOriginales = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L

        // 1) Dimensiones sin decodificar la imagen completa.
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, limites) }
        val muestreo = calcularMuestreo(limites.outWidth, limites.outHeight, LADO_MAXIMO)

        // 2) Decodificación reducida.
        val opciones = BitmapFactory.Options().apply { inSampleSize = muestreo }
        val original = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opciones) }
            ?: error("No pudimos leer la foto.")

        // 3) Orientación según EXIF (luego se descarta todo el EXIF).
        val orientacion = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val girada = rotar(original, orientacion)
        val escalada = escalar(girada, LADO_MAXIMO)

        // 4) JPEG nuevo: Bitmap.compress no escribe metadatos EXIF.
        val salida = ByteArrayOutputStream()
        escalada.compress(Bitmap.CompressFormat.JPEG, CALIDAD, salida)
        val miniatura = escalar(escalada, 512)
        FotoProcesada(ArchivoFoto(salida.toByteArray()), miniatura, bytesOriginales)
    }

    /** Lee la fecha y la ubicación de la foto, si las conserva (RF-05). */
    suspend fun leerMetadatos(uri: Uri): MetadatosFoto = withContext(Dispatchers.IO) {
        runCatching {
            contexto.contentResolver.openInputStream(uri)?.use { flujo ->
                val exif = ExifInterface(flujo)
                val texto = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                val fecha = texto?.let {
                    runCatching {
                        LocalDateTime.parse(it, DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss"))
                            .atZone(FormatoFecha.ZONA).toInstant()
                    }.getOrNull()
                }
                val ubicacion = exif.latLong?.let { Coordenada(it[0], it[1]) }
                MetadatosFoto(fecha, ubicacion)
            }
        }.getOrNull() ?: MetadatosFoto(null, null)
    }

    private fun calcularMuestreo(ancho: Int, alto: Int, ladoMaximo: Int): Int {
        var muestreo = 1
        while (ancho / (muestreo * 2) >= ladoMaximo && alto / (muestreo * 2) >= ladoMaximo) muestreo *= 2
        return muestreo
    }

    private fun rotar(bitmap: Bitmap, orientacion: Int): Bitmap {
        val matriz = Matrix()
        when (orientacion) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matriz.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matriz.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matriz.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matriz.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matriz.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matriz, true)
    }

    private fun escalar(bitmap: Bitmap, ladoMaximo: Int): Bitmap {
        val mayor = maxOf(bitmap.width, bitmap.height)
        if (mayor <= ladoMaximo) return bitmap
        val factor = ladoMaximo.toFloat() / mayor
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * factor).toInt(), (bitmap.height * factor).toInt(), true)
    }

    companion object {
        const val LADO_MAXIMO = 1600
        const val CALIDAD = 80
    }
}
