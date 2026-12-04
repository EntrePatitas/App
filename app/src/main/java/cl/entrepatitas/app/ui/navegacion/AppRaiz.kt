package cl.entrepatitas.app.ui.navegacion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import cl.entrepatitas.app.R
import cl.entrepatitas.app.domain.modelo.Cuenta
import cl.entrepatitas.app.notificaciones.Notificaciones
import cl.entrepatitas.app.ui.EstadoApp
import cl.entrepatitas.app.ui.SesionViewModel
import cl.entrepatitas.app.ui.componentes.Icono
import cl.entrepatitas.app.ui.pantallas.admin.DenunciasPantalla
import cl.entrepatitas.app.ui.pantallas.admin.RevisarDenunciaPantalla
import cl.entrepatitas.app.ui.pantallas.auth.InicioPantalla
import cl.entrepatitas.app.ui.pantallas.auth.LoginPantalla
import cl.entrepatitas.app.ui.pantallas.auth.PrivacidadPantalla
import cl.entrepatitas.app.ui.pantallas.auth.RegistroPantalla
import cl.entrepatitas.app.ui.pantallas.auth.SuspendidaPantalla
import cl.entrepatitas.app.ui.pantallas.chat.ChatPantalla
import cl.entrepatitas.app.ui.pantallas.chat.ChatsPantalla
import cl.entrepatitas.app.ui.pantallas.coincidencias.CoincidenciasPantalla
import cl.entrepatitas.app.ui.pantallas.coincidencias.DetalleCoincidenciaPantalla
import cl.entrepatitas.app.ui.pantallas.mapa.MapaPantalla
import cl.entrepatitas.app.ui.pantallas.perfil.PerfilPantalla
import cl.entrepatitas.app.ui.pantallas.publicar.PublicarPantalla
import cl.entrepatitas.app.ui.pantallas.reporte.DetalleReportePantalla
import kotlin.reflect.KClass

/** Raíz de la interfaz: decide entre inicio de sesión, cuenta suspendida o la app (Mapa de Navegación). */
@Composable
fun AppRaiz(sesion: SesionViewModel) {
    val estado by sesion.estado.collectAsStateWithLifecycle()
    when (val e = estado) {
        EstadoApp.Cargando -> InicioPantalla(null, {}, {})
        is EstadoApp.Error -> InicioPantalla(e.mensaje, sesion::reintentar, sesion::cerrarSesion)
        EstadoApp.SinSesion -> NavegacionAuth()
        is EstadoApp.Suspendida -> SuspendidaPantalla(e.cuenta, sesion::cerrarSesion)
        is EstadoApp.Lista -> NavegacionPrincipal(e.cuenta, sesion)
    }
}

@Composable
private fun NavegacionAuth() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = RutaLogin) {
        composable<RutaLogin> { LoginPantalla(alCrearCuenta = { nav.navigate(RutaRegistro) }) }
        composable<RutaRegistro> { RegistroPantalla(alVolver = { nav.popBackStack() }, alVerPrivacidad = { nav.navigate(RutaPrivacidad) }) }
        composable<RutaPrivacidad> { PrivacidadPantalla(alVolver = { nav.popBackStack() }) }
    }
}

private data class Pestana(val ruta: Any, val clase: KClass<*>, val texto: String, val icono: Int, val iconoActivo: Int)

private val PESTANAS = listOf(
    Pestana(RutaMapa, RutaMapa::class, "Mapa", R.drawable.ic_map, R.drawable.ic_map_fill1),
    Pestana(RutaCoincidencias, RutaCoincidencias::class, "Coincidencias", R.drawable.ic_join, R.drawable.ic_join_fill1),
    Pestana(RutaChats, RutaChats::class, "Chats", R.drawable.ic_chat_bubble, R.drawable.ic_chat_bubble_fill1),
    Pestana(RutaPerfil, RutaPerfil::class, "Perfil", R.drawable.ic_person, R.drawable.ic_person_fill1),
)

@Composable
private fun NavegacionPrincipal(cuenta: Cuenta, sesion: SesionViewModel) {
    val nav = rememberNavController()
    val entrada by nav.currentBackStackEntryAsState()
    val destino = entrada?.destination
    val enPestana = PESTANAS.any { p -> destino?.hierarchy?.any { it.hasRoute(p.clase) } == true }
    val porRevisar by sesion.porRevisar.collectAsStateWithLifecycle()
    val noLeidos by sesion.noLeidos.collectAsStateWithLifecycle()

    // Navegación desde una notificación push.
    LaunchedEffect(Unit) {
        Notificaciones.destinos.collect { d ->
            when (d.destino) {
                "coincidencia", "solicitud" -> nav.navigate(RutaDetalleCoincidencia(d.id))
                "chat" -> nav.navigate(RutaChat(d.id))
                "reporte" -> nav.navigate(RutaDetalleReporte(d.id))
            }
            Notificaciones.consumido()
            sesion.actualizarInsignias()
        }
    }
    LaunchedEffect(destino) { if (enPestana) sesion.actualizarInsignias() }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(enPestana, enter = fadeIn(), exit = fadeOut()) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    PESTANAS.forEach { p ->
                        val activa = destino?.hierarchy?.any { it.hasRoute(p.clase) } == true
                        val insignia = when (p.ruta) {
                            RutaCoincidencias -> porRevisar
                            RutaChats -> noLeidos
                            else -> 0
                        }
                        NavigationBarItem(
                            selected = activa,
                            onClick = { irAPestana(nav, p.ruta) },
                            icon = {
                                BadgedBox(badge = {
                                    if (insignia > 0) Badge(Modifier.semantics { contentDescription = "$insignia pendientes" }) {
                                        Text(if (insignia > 9) "9+" else "$insignia")
                                    }
                                }) { Icono(if (activa) p.iconoActivo else p.icono, null) }
                            },
                            label = { Text(p.texto, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { relleno ->
        val abajo = relleno.calculateBottomPadding()
        Box(Modifier.fillMaxSize().padding(bottom = abajo).consumeWindowInsets(PaddingValues(bottom = abajo))) {
            NavHost(nav, startDestination = RutaMapa) {
                composable<RutaMapa> {
                    MapaPantalla(
                        alAbrirReporte = { nav.navigate(RutaDetalleReporte(it)) },
                        alPublicar = { nav.navigate(RutaPublicar()) },
                    )
                }
                composable<RutaCoincidencias> {
                    CoincidenciasPantalla(alAbrir = { nav.navigate(RutaDetalleCoincidencia(it)) })
                }
                composable<RutaChats> { ChatsPantalla(alAbrir = { nav.navigate(RutaChat(it)) }) }
                composable<RutaPerfil> {
                    PerfilPantalla(
                        cuenta = cuenta,
                        alAbrirReporte = { nav.navigate(RutaDetalleReporte(it)) },
                        alPublicar = { nav.navigate(RutaPublicar()) },
                        alDenuncias = { nav.navigate(RutaDenuncias) },
                        alPrivacidad = { nav.navigate(RutaPrivacidad) },
                        alCerrarSesion = sesion::cerrarSesion,
                        alCuentaCambiada = sesion::refrescarCuenta,
                    )
                }
                composable<RutaPrivacidad> { PrivacidadPantalla(alVolver = { nav.popBackStack() }) }
                composable<RutaDetalleReporte> { e ->
                    val id = e.toRoute<RutaDetalleReporte>().id
                    DetalleReportePantalla(
                        id = id,
                        alVolver = { nav.popBackStack() },
                        alEditar = { nav.navigate(RutaPublicar(editarId = it)) },
                        alResponder = { nav.navigate(RutaPublicar(basadoEn = it)) },
                    )
                }
                composable<RutaPublicar> { e ->
                    val ruta = e.toRoute<RutaPublicar>()
                    PublicarPantalla(
                        editarId = ruta.editarId,
                        basadoEn = ruta.basadoEn,
                        alCerrar = { nav.popBackStack() },
                        alTerminar = { id, editado ->
                            nav.popBackStack()
                            if (!editado) nav.navigate(RutaDetalleReporte(id))
                            sesion.actualizarInsignias()
                        },
                    )
                }
                composable<RutaDetalleCoincidencia> { e ->
                    DetalleCoincidenciaPantalla(
                        id = e.toRoute<RutaDetalleCoincidencia>().id,
                        alVolver = { nav.popBackStack() },
                        alAbrirChat = { nav.navigate(RutaChat(it)) },
                        alAbrirReporte = { nav.navigate(RutaDetalleReporte(it)) },
                    )
                }
                composable<RutaChat> { e ->
                    ChatPantalla(
                        id = e.toRoute<RutaChat>().id,
                        alVolver = { nav.popBackStack() },
                        alAbrirReporte = { nav.navigate(RutaDetalleReporte(it)) },
                    )
                }
                composable<RutaDenuncias> {
                    DenunciasPantalla(alVolver = { nav.popBackStack() }, alRevisar = { nav.navigate(RutaRevisarDenuncia(it)) })
                }
                composable<RutaRevisarDenuncia> { e ->
                    RevisarDenunciaPantalla(
                        reporteId = e.toRoute<RutaRevisarDenuncia>().reporteId,
                        alVolver = { nav.popBackStack() },
                        alAbrirReporte = { nav.navigate(RutaDetalleReporte(it)) },
                    )
                }
            }
        }
    }
}

private fun irAPestana(nav: NavHostController, ruta: Any) {
    nav.navigate(ruta) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
