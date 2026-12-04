package cl.entrepatitas.app.ui.pantallas.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import cl.entrepatitas.app.BuildConfig
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.MessageDigest
import java.util.UUID

/** Resultado del selector de cuentas de Google. */
sealed interface ResultadoGoogle {
    data class Token(val idToken: String, val nonce: String) : ResultadoGoogle
    data object Cancelado : ResultadoGoogle
    /** El selector nativo no está disponible: se usa el navegador. */
    data object UsarNavegador : ResultadoGoogle
}

/**
 * Inicio de sesión con Google mediante Credential Manager. Se envía a Google el SHA-256 del
 * nonce y a Supabase el nonce original, que lo comprueba contra el token recibido.
 */
object InicioGoogle {
    suspend fun solicitar(contexto: Context): ResultadoGoogle {
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) return ResultadoGoogle.UsarNavegador
        val nonce = UUID.randomUUID().toString()
        val hash = MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray()).joinToString("") { "%02x".format(it) }
        val opcion = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).setNonce(hash).build()
        val pedido = GetCredentialRequest.Builder().addCredentialOption(opcion).build()
        return try {
            val respuesta = CredentialManager.create(contexto).getCredential(contexto, pedido)
            val credencial = respuesta.credential
            if (credencial is CustomCredential && credencial.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                ResultadoGoogle.Token(GoogleIdTokenCredential.createFrom(credencial.data).idToken, nonce)
            } else ResultadoGoogle.UsarNavegador
        } catch (_: GetCredentialCancellationException) {
            ResultadoGoogle.Cancelado
        } catch (_: NoCredentialException) {
            ResultadoGoogle.UsarNavegador
        } catch (_: GetCredentialException) {
            ResultadoGoogle.UsarNavegador
        } catch (_: Exception) {
            ResultadoGoogle.UsarNavegador
        }
    }
}
