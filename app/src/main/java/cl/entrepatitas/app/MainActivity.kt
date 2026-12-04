package cl.entrepatitas.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.entrepatitas.app.data.dispositivo.ModoTema
import cl.entrepatitas.app.data.dispositivo.Preferencias
import cl.entrepatitas.app.notificaciones.DestinoNotificacion
import cl.entrepatitas.app.notificaciones.Notificaciones
import cl.entrepatitas.app.ui.EstadoApp
import cl.entrepatitas.app.ui.SesionViewModel
import cl.entrepatitas.app.ui.navegacion.AppRaiz
import cl.entrepatitas.app.ui.theme.EntrePatitasTheme
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.handleDeeplinks
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {

    private val supabase: SupabaseClient by inject()
    private val preferencias: Preferencias by inject()
    private val sesion: SesionViewModel by viewModel()

    private val permisoNotificaciones = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        procesarIntent(intent)
        setContent {
            val tema by preferencias.tema.collectAsStateWithLifecycle()
            val oscuro = when (tema) {
                ModoTema.SISTEMA -> isSystemInDarkTheme()
                ModoTema.CLARO -> false
                ModoTema.OSCURO -> true
            }
            val estado by sesion.estado.collectAsStateWithLifecycle()
            val fondoAmarillo = estado is EstadoApp.SinSesion || estado is EstadoApp.Cargando || estado is EstadoApp.Error
            LaunchedEffect(oscuro, fondoAmarillo) {
                val claros = !oscuro || fondoAmarillo
                enableEdgeToEdge(
                    statusBarStyle = if (claros) SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = if (!oscuro) SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                )
            }
            LaunchedEffect(estado is EstadoApp.Lista) { if (estado is EstadoApp.Lista) pedirPermisoNotificaciones() }
            EntrePatitasTheme(oscuro = oscuro) { AppRaiz(sesion) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        procesarIntent(intent)
    }

    private fun procesarIntent(intent: Intent?) {
        intent ?: return
        // Regreso del inicio de sesión con Google en el navegador (cl.entrepatitas.app://auth-callback).
        if (intent.data?.scheme == "cl.entrepatitas.app") {
            supabase.handleDeeplinks(intent)
            return
        }
        // Toque en una notificación: destino e id vienen como extras.
        val destino = intent.getStringExtra(Notificaciones.EXTRA_DESTINO)
        val id = intent.getStringExtra(Notificaciones.EXTRA_ID)
        if (destino != null && id != null) {
            Notificaciones.emitir(DestinoNotificacion(destino, id))
            intent.removeExtra(Notificaciones.EXTRA_DESTINO)
        }
    }

    /** RF-20: el permiso de notificaciones se pide una vez, tras iniciar sesión (Android 13+). */
    private fun pedirPermisoNotificaciones() {
        if (Build.VERSION.SDK_INT < 33 || preferencias.permisoNotificacionesPedido) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        preferencias.permisoNotificacionesPedido = true
        permisoNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
