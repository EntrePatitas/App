package cl.entrepatitas.app.data.repositorio

import cl.entrepatitas.app.data.remoto.CuentaDto
import cl.entrepatitas.app.domain.modelo.Cuenta
import cl.entrepatitas.app.domain.repositorio.AuthRepository
import cl.entrepatitas.app.domain.repositorio.EstadoSesion
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Módulo de Autenticación y Cuenta (RF-01, RF-02, RF-16 y RF-17). */
class AuthRepositoryImpl(
    private val supabase: SupabaseClient,
    alcance: CoroutineScope,
) : AuthRepository {

    override val sesion: StateFlow<EstadoSesion> = supabase.auth.sessionStatus
        .map { estado ->
            when (estado) {
                is SessionStatus.Authenticated -> {
                    val usuario = estado.session.user
                    if (usuario == null) EstadoSesion.Cargando
                    else EstadoSesion.ConSesion(usuario.id, usuario.email)
                }
                is SessionStatus.NotAuthenticated -> EstadoSesion.SinSesion
                // Sin conexión para renovar el token: se conserva la sesión guardada.
                is SessionStatus.RefreshFailure -> supabase.auth.currentUserOrNull()
                    ?.let { EstadoSesion.ConSesion(it.id, it.email) } ?: EstadoSesion.SinSesion
                SessionStatus.Initializing -> EstadoSesion.Cargando
            }
        }
        .stateIn(alcance, SharingStarted.Eagerly, EstadoSesion.Cargando)

    override fun usuarioId(): String? = supabase.auth.currentUserOrNull()?.id

    override suspend fun iniciarSesion(correo: String, clave: String) {
        supabase.auth.signInWith(Email) {
            email = correo.trim().lowercase()
            password = clave
        }
    }

    override suspend fun registrarse(nombre: String, correo: String, clave: String) {
        // El correo no se verifica en el MVP: los usuarios de prueba los controla el equipo.
        supabase.auth.signUpWith(Email) {
            email = correo.trim().lowercase()
            password = clave
            data = buildJsonObject { put("nombre_visible", nombre.trim()) }
        }
        if (supabase.auth.currentSessionOrNull() == null) {
            iniciarSesion(correo, clave)
        }
    }

    override suspend fun iniciarConGoogleIdToken(idToken: String, nonce: String) {
        supabase.auth.signInWith(IDToken) {
            this.idToken = idToken
            provider = Google
            this.nonce = nonce
        }
    }

    override suspend fun iniciarConGoogleEnNavegador() {
        // Alternativa: flujo OAuth en una pestaña personalizada que vuelve con
        // cl.entrepatitas.app://auth-callback (MainActivity llama a handleDeeplinks).
        supabase.auth.signInWith(Google)
    }

    override suspend fun cerrarSesion() {
        supabase.auth.signOut()
    }

    override suspend fun estadoCuenta(): Cuenta {
        val dto = supabase.postgrest.rpc("estado_cuenta").decodeAs<CuentaDto>()
        return dto.aDominio(supabase.auth.currentUserOrNull()?.email)
    }

    override suspend fun cambiarNombre(nombre: String) {
        val id = usuarioId() ?: return
        supabase.from("perfil").update({ set("nombre_visible", nombre.trim()) }) {
            filter { eq("id", id) }
        }
    }

    override suspend fun eliminarCuenta() {
        val respuesta = supabase.functions.invoke("eliminar-cuenta")
        if (!respuesta.status.isSuccess()) {
            error("No pudimos eliminar la cuenta (${respuesta.status.value}): ${respuesta.bodyAsText().take(120)}")
        }
        runCatching { supabase.auth.clearSession() }
    }
}
