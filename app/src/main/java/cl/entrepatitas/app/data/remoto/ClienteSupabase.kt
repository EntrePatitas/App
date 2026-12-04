package cl.entrepatitas.app.data.remoto

import cl.entrepatitas.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.ExternalAuthAction
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.github.jan.supabase.storage.Storage
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

/**
 * Cliente de Supabase para Kotlin (supabase-kt): Auth, PostgREST, Realtime, Storage y
 * Functions. Todas las conexiones usan HTTPS o WebSockets seguros (RNF-03).
 */
object ClienteSupabase {
    const val ESQUEMA_DEEPLINK = "cl.entrepatitas.app"
    const val HOST_DEEPLINK = "auth-callback"
    const val BUCKET_FOTOS = "fotos"

    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = true
    }

    fun crear(): SupabaseClient = createSupabaseClient(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        supabaseKey = BuildConfig.SUPABASE_KEY,
    ) {
        httpEngine = OkHttp.create()
        defaultSerializer = KotlinXSerializer(json)
        requestTimeout = 30.seconds

        install(Auth) {
            flowType = FlowType.PKCE
            scheme = ESQUEMA_DEEPLINK
            host = HOST_DEEPLINK
            defaultExternalAuthAction = ExternalAuthAction.CustomTabs()
        }
        install(Postgrest)
        install(Realtime)
        install(Storage)
        install(Functions)
    }

    /** URL de una foto del bucket privado: se descarga con la sesión del usuario (RLS de Storage). */
    fun urlFoto(ruta: String) = "${BuildConfig.SUPABASE_URL}/storage/v1/object/authenticated/$BUCKET_FOTOS/$ruta"
}
