package cl.entrepatitas.app

import android.app.Application
import cl.entrepatitas.app.di.modulos
import cl.entrepatitas.app.notificaciones.Notificaciones
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import okhttp3.OkHttpClient
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.osmdroid.config.Configuration

class EntrePatitasApp : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@EntrePatitasApp)
            modules(modulos)
        }
        // osmdroid: agente de usuario propio (política de uso de los mosaicos de OpenStreetMap)
        // y caché de mosaicos en el almacenamiento privado de la app.
        Configuration.getInstance().apply {
            userAgentValue = "EntrePatitas/${BuildConfig.VERSION_NAME} (Android; San Fernando, Chile)"
            osmdroidBasePath = cacheDir.resolve("osmdroid")
            osmdroidTileCache = cacheDir.resolve("osmdroid/mosaicos")
            tileFileSystemCacheMaxBytes = 120L * 1024 * 1024
            tileFileSystemCacheTrimBytes = 100L * 1024 * 1024
        }
        Notificaciones.crearCanales(this)
    }

    /** Coil descarga las fotos del bucket privado con el token de la sesión (RLS de Storage). */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val supabase: SupabaseClient = get()
        val cliente = OkHttpClient.Builder()
            .addInterceptor { cadena ->
                val pedido = cadena.request()
                if (pedido.url.encodedPath.contains("/storage/v1/object/authenticated/")) {
                    val token = supabase.auth.currentAccessTokenOrNull()
                    val nuevo = pedido.newBuilder()
                        .header("apikey", BuildConfig.SUPABASE_KEY)
                        .apply { if (token != null) header("Authorization", "Bearer $token") }
                        .build()
                    cadena.proceed(nuevo)
                } else cadena.proceed(pedido)
            }
            .build()
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { cliente })) }
            .crossfade(true)
            .build()
    }
}
