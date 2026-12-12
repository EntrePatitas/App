package cl.entrepatitas.app.ui.pantallas.perfil

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.entrepatitas.app.R
import cl.entrepatitas.app.data.dispositivo.ModoTema
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.Cuenta
import cl.entrepatitas.app.domain.modelo.EstadoReporte
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.modelo.Rol
import cl.entrepatitas.app.domain.util.FormatoFecha
import cl.entrepatitas.app.ui.componentes.AlVolver
import cl.entrepatitas.app.ui.componentes.Avatar
import cl.entrepatitas.app.ui.componentes.BarraSuperior
import cl.entrepatitas.app.ui.componentes.BotonTexto
import cl.entrepatitas.app.ui.componentes.Cargando
import cl.entrepatitas.app.ui.componentes.EstadoVacio
import cl.entrepatitas.app.ui.componentes.Icono
import cl.entrepatitas.app.ui.componentes.Tarjeta
import cl.entrepatitas.app.ui.componentes.TituloSeccion
import cl.entrepatitas.app.ui.pantallas.mapa.FilaReporte
import cl.entrepatitas.app.ui.pantallas.reporte.Confirmar
import org.koin.compose.viewmodel.koinViewModel

/** 13 · Perfil con «Mis reportes». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerfilPantalla(
    cuenta: Cuenta,
    alAbrirReporte: (String) -> Unit,
    alPublicar: () -> Unit,
    alDenuncias: () -> Unit,
    alPrivacidad: () -> Unit,
    alCerrarSesion: () -> Unit,
    alCuentaCambiada: () -> Unit,
    vm: PerfilViewModel = koinViewModel(),
) {
    AlVolver { vm.cargar() }
    val e by vm.estado.collectAsStateWithLifecycle()
    val tema by vm.tema.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf(false) }
    var dialogo by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmarReporte by remember { mutableStateOf<Reporte?>(null) }

    LaunchedEffect(Unit) { vm.cargar() }
    LaunchedEffect(e.mensaje) { e.mensaje?.let { avisos.showSnackbar(it); vm.mensajeMostrado() } }
    LaunchedEffect(e.nombreCambiado) { if (e.nombreCambiado) { alCuentaCambiada(); vm.nombreActualizado() } }
    LaunchedEffect(e.cuentaEliminada) { if (e.cuentaEliminada) alCerrarSesion() }

    Scaffold(
        topBar = {
            BarraSuperior("Perfil", acciones = {
                Box {
                    IconButton(onClick = { menu = true }) { Icono(R.drawable.ic_more_vert, "Más opciones") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Cambiar nombre") }, leadingIcon = { Icono(R.drawable.ic_edit, null) },
                            onClick = { menu = false; dialogo = "nombre" })
                        DropdownMenuItem(text = { Text("Tema") }, leadingIcon = { Icono(R.drawable.ic_palette, null) },
                            onClick = { menu = false; dialogo = "tema" })
                        DropdownMenuItem(text = { Text("Privacidad") }, leadingIcon = { Icono(R.drawable.ic_shield, null) },
                            onClick = { menu = false; alPrivacidad() })
                        DropdownMenuItem(text = { Text("Cerrar sesión") }, leadingIcon = { Icono(R.drawable.ic_logout, null) },
                            onClick = { menu = false; alCerrarSesion() })
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Eliminar mi cuenta", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icono(R.drawable.ic_delete, null, tinte = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; dialogo = "eliminar" },
                        )
                    }
                }
            })
        },
        snackbarHost = { SnackbarHost(avisos) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = alPublicar,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                icon = { Icono(R.drawable.ic_add, null) },
                text = { Text("Publicar", style = MaterialTheme.typography.labelLarge) },
            )
        },
    ) { relleno ->
        PullToRefreshBox(e.cargando && e.reportes.isNotEmpty(), { vm.cargar() }, Modifier.padding(relleno).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Avatar(cuenta.nombreVisible)
                        Column {
                            Text(cuenta.nombreVisible, style = MaterialTheme.typography.titleMedium)
                            Text("Miembro desde ${FormatoFecha.mesYAnio(cuenta.creadoEn)}", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            cuenta.correo?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (cuenta.rol == Rol.ADMIN) item {
                    Tarjeta(Modifier.padding(horizontal = 16.dp)) {
                        Row(
                            Modifier.fillMaxWidth().selectable(false, role = Role.Button, onClick = alDenuncias).padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Icono(R.drawable.ic_gavel, null, tinte = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text("Revisar denuncias", style = MaterialTheme.typography.titleSmall)
                                Text("Eres administrador", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icono(R.drawable.ic_chevron_right, null)
                        }
                    }
                }
                item { TituloSeccion("Mis reportes") }
                when {
                    e.cargando && e.reportes.isEmpty() -> item { Box(Modifier.fillMaxWidth().padding(32.dp)) { Cargando() } }
                    e.error != null && e.reportes.isEmpty() -> item {
                        EstadoVacio(R.drawable.ic_warning, "No pudimos cargar", e.error!!, accion = "Reintentar", alAccionar = { vm.cargar() })
                    }
                    e.reportes.isEmpty() -> item {
                        EstadoVacio(R.drawable.ic_pets, "Aún no publicas reportes",
                            "Si perdiste a tu mascota o encontraste un animal, publícalo y te avisaremos de las coincidencias.")
                    }
                    else -> items(e.reportes, key = { it.id }) { r ->
                        FilaMiReporte(r, e.procesando == r.id, { alAbrirReporte(r.id) }) { confirmarReporte = r }
                    }
                }
            }
        }
    }

    confirmarReporte?.let { r ->
        if (r.estado == EstadoReporte.CADUCADO) Confirmar(
            "¿Renovar el reporte?", "Volverá al mapa por otros 30 días y se buscarán coincidencias de nuevo.", "Renovar",
            { confirmarReporte = null },
        ) { vm.renovar(r); confirmarReporte = null }
        else Confirmar(
            "¿Marcar como ${if (r.clase == ClaseReporte.PERDIDA) "reencontrada" else "devuelto"}?",
            "El reporte dejará de mostrarse en el mapa y de buscar coincidencias. Si coordinaste la entrega por chat, le pediremos a la otra persona que la confirme.", "Marcar", { confirmarReporte = null },
        ) { vm.reencontrado(r); confirmarReporte = null }
    }

    when (dialogo) {
        "nombre" -> DialogoNombre(cuenta.nombreVisible, { dialogo = null }) { vm.cambiarNombre(it); dialogo = null }
        "tema" -> DialogoTema(tema, { dialogo = null }) { vm.cambiarTema(it); dialogo = null }
        "eliminar" -> Confirmar(
            "¿Eliminar tu cuenta?",
            "Se borrarán para siempre tus reportes, fotos, coincidencias y chats. Esta acción no se puede deshacer.",
            "Eliminar cuenta", { dialogo = null }, peligro = true,
        ) { dialogo = null; vm.eliminarCuenta() }
    }
    if (e.procesando == "cuenta") {
        AlertDialog(onDismissRequest = {}, confirmButton = {}, text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp)); Text("Eliminando tu cuenta…")
            }
        })
    }
}

@Composable
private fun FilaMiReporte(r: Reporte, procesando: Boolean, alAbrir: () -> Unit, alAccion: () -> Unit) {
    val detalle = when (r.estado) {
        EstadoReporte.ACTIVO -> FormatoFecha.quedan(r.caducaEn)
        EstadoReporte.CADUCADO -> "Caducó el ${FormatoFecha.dia(r.caducaEn)}"
        EstadoReporte.REENCONTRADO -> "Cerrado el ${FormatoFecha.dia(r.actualizadoEn)}"
        EstadoReporte.OCULTO -> "Oculto por un administrador"
    }
    FilaReporte(r, null, alPresionar = alAbrir, detalle = detalle) {
        when {
            procesando -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            r.estado == EstadoReporte.ACTIVO -> IconButton(onClick = alAccion) {
                Icono(R.drawable.ic_check, if (r.clase == ClaseReporte.PERDIDA) "Marcar como reencontrada" else "Marcar como devuelto")
            }
            r.estado == EstadoReporte.CADUCADO -> IconButton(onClick = alAccion) { Icono(R.drawable.ic_refresh, "Renovar por 30 días") }
        }
    }
}

@Composable
private fun DialogoNombre(actual: String, alCerrar: () -> Unit, alGuardar: (String) -> Unit) {
    var nombre by rememberSaveable { mutableStateOf(actual) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Cambiar nombre") },
        text = {
            OutlinedTextField(nombre, { if (it.length <= 40) nombre = it }, label = { Text("Nombre visible") }, singleLine = true,
                supportingText = { Text("${nombre.length} / 40") })
        },
        confirmButton = { BotonTexto("Guardar", { alGuardar(nombre) }) },
        dismissButton = { BotonTexto("Cancelar", alCerrar) },
    )
}

@Composable
private fun DialogoTema(actual: ModoTema, alCerrar: () -> Unit, alElegir: (ModoTema) -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Tema") },
        text = {
            Column {
                listOf(ModoTema.SISTEMA to "Según el teléfono", ModoTema.CLARO to "Claro", ModoTema.OSCURO to "Oscuro").forEach { (m, t) ->
                    Row(Modifier.fillMaxWidth().selectable(actual == m, role = Role.RadioButton) { alElegir(m) },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(actual == m, null, Modifier.padding(12.dp))
                        Text(t, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { BotonTexto("Cerrar", alCerrar) },
    )
}
