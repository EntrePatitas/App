package cl.entrepatitas.app.data.remoto

import cl.entrepatitas.app.domain.casosdeuso.ValidacionException
import cl.entrepatitas.app.domain.util.ErrorReporte
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Traduce cualquier error a un mensaje claro en español para el usuario. */
object Errores {

    private val CODIGOS_BD = mapOf(
        "FUERA_DEL_AREA" to ErrorReporte.FUERA_DEL_AREA.mensaje,
        "FECHA_FUTURA" to ErrorReporte.FECHA_FUTURA.mensaje,
        "RAZA_NO_CORRESPONDE" to ErrorReporte.RAZA_NO_CORRESPONDE.mensaje,
        "DEMASIADAS_FOTOS" to ErrorReporte.DEMASIADAS_FOTOS.mensaje,
        "FOTO_OBLIGATORIA" to ErrorReporte.SIN_FOTO.mensaje,
        "DATOS_OBLIGATORIOS" to "Faltan datos obligatorios: especie, color, tamaño y fecha.",
        "CUENTA_NO_HABILITADA" to "Tu cuenta está suspendida.",
        "NO_AUTORIZADO" to "No tienes permiso para hacer esto.",
        "NO_DISPONIBLE" to "Esta coincidencia ya no está disponible.",
        "NO_ENCONTRADA" to "No encontramos la coincidencia.",
        "NO_ENCONTRADO" to "No encontramos el reporte.",
        "NO_EDITABLE" to "Un reporte cerrado u oculto no se puede editar.",
        "FECHA_INVALIDA" to "La suspensión debe terminar en una fecha futura.",
        "NO_PERMITIDO" to "No puedes suspender tu propia cuenta.",
        "ACCION_INVALIDA" to "Elige una acción.",
        "duplicate key" to "Ya realizaste esta acción.",
    )

    fun mensaje(e: Throwable): String = when (e) {
        is CancellationException -> "Operación cancelada."
        is ValidacionException -> e.message ?: "Revisa los datos."
        is AuthRestException -> mensajeAuth(e)
        is PostgrestRestException -> CODIGOS_BD.entries.firstOrNull { (codigo, _) ->
            e.message?.contains(codigo) == true || e.hint?.contains(codigo) == true
        }?.value ?: e.hint ?: "No pudimos completar la acción. Intenta de nuevo."
        is HttpRequestTimeoutException -> "El servidor tardó demasiado. Revisa tu conexión e intenta de nuevo."
        is HttpRequestException, is IOException -> "Sin conexión. Revisa tu internet e intenta de nuevo."
        is RestException -> e.error.ifBlank { "No pudimos completar la acción. Intenta de nuevo." }
        is IllegalArgumentException -> e.message ?: "Revisa los datos."
        else -> e.message?.takeIf { it.length < 140 } ?: "Ocurrió un error inesperado. Intenta de nuevo."
    }

    private fun mensajeAuth(e: AuthRestException): String {
        val codigo = e.error.lowercase()
        val detalle = e.errorDescription.lowercase()
        return when {
            "invalid_credentials" in codigo || "invalid login" in detalle -> "Correo o contraseña incorrectos."
            "user_already_exists" in codigo || "email_exists" in codigo || "already registered" in detalle ->
                "Ya existe una cuenta con ese correo. Inicia sesión."
            "weak_password" in codigo || "password should" in detalle -> "La contraseña debe tener al menos 8 caracteres."
            "email_address_invalid" in codigo || "invalid format" in detalle -> "Escribe un correo válido."
            "over_request_rate_limit" in codigo || "rate limit" in detalle -> "Demasiados intentos. Espera un momento."
            "user_banned" in codigo -> "Tu cuenta está bloqueada."
            else -> "No pudimos iniciar sesión. Intenta de nuevo."
        }
    }
}
