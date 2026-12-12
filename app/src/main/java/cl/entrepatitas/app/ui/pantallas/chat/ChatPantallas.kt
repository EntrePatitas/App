package cl.entrepatitas.app.ui.pantallas.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.entrepatitas.app.R
import cl.entrepatitas.app.domain.casosdeuso.EnviarMensaje
import cl.entrepatitas.app.domain.modelo.Conversacion
import cl.entrepatitas.app.domain.modelo.RolCoincidencia
import cl.entrepatitas.app.domain.util.FormatoFecha
import cl.entrepatitas.app.notificaciones.Notificaciones
import cl.entrepatitas.app.ui.componentes.AlVolver
import cl.entrepatitas.app.ui.componentes.AvisoLinea
import cl.entrepatitas.app.ui.componentes.BotonPrincipal
import cl.entrepatitas.app.ui.componentes.BotonContorno
import cl.entrepatitas.app.ui.componentes.BarraSuperior
import cl.entrepatitas.app.ui.componentes.Cargando
import cl.entrepatitas.app.ui.componentes.ErrorConReintento
import cl.entrepatitas.app.ui.componentes.EstadoVacio
import cl.entrepatitas.app.ui.componentes.Icono
import cl.entrepatitas.app.ui.componentes.Miniatura
import cl.entrepatitas.app.ui.componentes.TarjetaAviso
import cl.entrepatitas.app.ui.pantallas.reporte.Confirmar
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// -----------------------------------------------------------------------------------------
// 11 · Chats
// -----------------------------------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsPantalla(alAbrir: (String) -> Unit, vm: ChatsViewModel = koinViewModel()) {
    AlVolver { vm.cargar(silencioso = true) }
    val e by vm.estado.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.cargar(silencioso = true) }
    Scaffold(topBar = { BarraSuperior("Chats") }) { relleno ->
        when {
            e.cargando && e.lista.isEmpty() -> Cargando(Modifier.padding(relleno))
            e.error != null && e.lista.isEmpty() -> ErrorConReintento(e.error!!, { vm.cargar() }, Modifier.padding(relleno))
            else -> PullToRefreshBox(e.cargando, { vm.cargar() }, Modifier.padding(relleno).fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.weight(1f)) {
                        if (e.lista.isEmpty()) item {
                            EstadoVacio(R.drawable.ic_forum, "Sin chats todavía",
                                "Los chats se abren cuando se confirma una coincidencia entre una pérdida y un hallazgo.")
                        }
                        items(e.lista, key = { it.id }) { c -> FilaChat(c, e.noLeido(c)) { alAbrir(c.id) } }
                    }
                    AvisoLinea(R.drawable.ic_lock, "Los chats solo se abren después de confirmar una coincidencia.", Modifier.padding(16.dp))
                }
            }
        }
    }
}

@Composable
private fun FilaChat(c: Conversacion, noLeido: Boolean, alPresionar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = alPresionar).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Miniatura(c.foto, null, 48.dp, Modifier.semantics { })
        Column(Modifier.weight(1f)) {
            Text(c.titulo(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val vista = when {
                c.ultimoMensaje == null -> c.subtitulo()
                c.ultimoEsMio -> "Tú: ${c.ultimoMensaje}"
                else -> c.ultimoMensaje
            }
            Text(vista, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (noLeido) FontWeight.Bold else FontWeight.Normal,
                color = if (noLeido) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(FormatoFecha.corto(c.ultimoEnviadoEn ?: c.creadaEn), style = MaterialTheme.typography.labelSmall,
                color = if (noLeido) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            if (noLeido) Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.error, CircleShape).semantics { contentDescription = "Mensaje sin leer" })
            else if (c.cerradaEn != null) Icono(R.drawable.ic_lock, "Chat cerrado", tinte = MaterialTheme.colorScheme.onSurfaceVariant, tamano = 14.dp)
        }
    }
}

// -----------------------------------------------------------------------------------------
// 12 · Conversación
// -----------------------------------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatPantalla(
    id: String,
    alVolver: () -> Unit,
    alAbrirReporte: (String) -> Unit,
    vm: ChatViewModel = koinViewModel(key = "chat-$id") { parametersOf(id) },
) {
    val e by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    var texto by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf(false) }
    val lista = rememberLazyListState()

    DisposableEffect(id) {
        Notificaciones.conversacionAbierta = id
        onDispose { if (Notificaciones.conversacionAbierta == id) Notificaciones.conversacionAbierta = null; vm.marcarLeido() }
    }
    LaunchedEffect(e.mensaje) { e.mensaje?.let { avisos.showSnackbar(it); vm.mensajeMostrado() } }
    LaunchedEffect(e.mensajes.size) { if (e.mensajes.isNotEmpty()) lista.animateScrollToItem(e.mensajes.size) }

    val c = e.conversacion
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = alVolver) { Icono(R.drawable.ic_arrow_back, "Volver") } },
                title = {
                    if (c != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Miniatura(c.foto, null, 40.dp, Modifier.padding(end = 12.dp))
                        Column {
                            Text(c.titulo(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(c.subtitulo(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    if (c != null) Box {
                        IconButton(onClick = { menu = true }) { Icono(R.drawable.ic_more_vert, "Más opciones") }
                        DropdownMenu(menu, { menu = false }) {
                            val otro = if (c.rol == RolCoincidencia.DUENO) c.reporteHallazgoId else c.reportePerdidaId
                            DropdownMenuItem(text = { Text("Ver su reporte") }, leadingIcon = { Icono(R.drawable.ic_pets, null) },
                                onClick = { menu = false; alAbrirReporte(otro) })
                            if (c.cerradaEn == null && c.entregaMia == null && c.entregaOtro == null) {
                                val texto = if (c.rol == RolCoincidencia.DUENO) "Ya la recuperé" else "Ya la entregué"
                                DropdownMenuItem(text = { Text(texto) }, leadingIcon = { Icono(R.drawable.ic_check_circle, null) },
                                    onClick = { menu = false; confirmar = true })
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        snackbarHost = { SnackbarHost(avisos) },
        bottomBar = {
            if (c != null) {
                if (c.cerradaEn != null) {
                    TarjetaAviso(R.drawable.ic_lock, "Este chat se cerró porque la mascota volvió a casa.",
                        Modifier.navigationBarsPadding().padding(16.dp))
                } else {
                    Column {
                        AvisoEntrega(c, e.procesando, vm::responderEntrega)
                        CajaMensaje(texto, { if (it.length <= EnviarMensaje.MAX_CARACTERES) texto = it }) {
                            vm.enviar(texto); texto = ""
                        }
                    }
                }
            }
        },
    ) { relleno ->
        when {
            e.cargando -> Cargando(Modifier.padding(relleno))
            c == null -> ErrorConReintento(e.error ?: "No pudimos abrir el chat.", { vm.cargar() }, Modifier.padding(relleno))
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(relleno),
                state = lista,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { TarjetaAviso(R.drawable.ic_lock, "No compartas claves ni hagas transferencias.", Modifier.padding(bottom = 8.dp)) }
                items(e.mensajes, key = { it.mensaje.id }) { m -> Burbuja(m) { vm.reintentar(m) } }
            }
        }
    }

    if (confirmar && c != null) {
        val dueno = c.rol == RolCoincidencia.DUENO
        Confirmar(
            if (dueno) "¿Ya recuperaste a ${c.nombreOMascota()}?" else "¿Ya entregaste a ${c.nombreOMascota()}?",
            if (dueno) "Cerraremos tu reporte y le pediremos a ${c.otroNombre} que confirme la entrega. Si no responde en 3 días, el chat se cerrará solo."
            else "Cerraremos tu reporte y le pediremos a la familia que confirme que la recibió. Si no responde en 3 días, se cerrará solo.",
            if (dueno) "Sí, ya está en casa" else "Sí, la entregué", { confirmar = false },
        ) { confirmar = false; vm.marcarEntrega() }
    }
}

private fun Conversacion.nombreOMascota(): String = nombreMascota ?: "la mascota"

/**
 * Entrega marcada por una parte (prueba QA): a la otra se le pide confirmar; quien la marcó
 * ve que se espera la confirmación y cuándo se cerrará sola.
 */
@Composable
private fun AvisoEntrega(c: Conversacion, procesando: Boolean, alResponder: (Boolean) -> Unit) {
    val dueno = c.rol == RolCoincidencia.DUENO
    val nombre = c.nombreOMascota()
    when {
        c.entregaOtro != null && c.entregaMia == null -> Surface(
            color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (dueno) "${c.otroNombre} marcó que ya te entregó a $nombre. ¿La recibiste?"
                    else "La familia marcó que ya recibió a $nombre. ¿Se la entregaste?",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "Si no respondes, se cerrará solo el ${FormatoFecha.dia(c.entregaOtro.plus(java.time.Duration.ofDays(3)))}.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BotonContorno("Aún no", { alResponder(false) }, Modifier.weight(1f), habilitado = !procesando)
                    BotonPrincipal(if (dueno) "Sí, la recibí" else "Sí, la entregué", { alResponder(true) },
                        Modifier.weight(1.3f), cargando = procesando)
                }
            }
        }
        c.entregaMia != null && c.entregaOtro == null -> TarjetaAviso(
            R.drawable.ic_schedule,
            "Le pedimos a ${c.otroNombre} que confirme la entrega. Si no responde, se cerrará solo el " +
                "${FormatoFecha.dia(c.entregaMia.plus(java.time.Duration.ofDays(3)))}.",
            Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
        else -> Unit
    }
}

@Composable
private fun Burbuja(m: MensajeUi, alReintentar: () -> Unit) {
    val mio = m.mio
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mio) Arrangement.End else Arrangement.Start) {
        Surface(
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = if (mio) 16.dp else 4.dp, bottomEnd = if (mio) 4.dp else 16.dp),
            color = if (mio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (mio) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.widthIn(max = 300.dp)
                .then(if (m.fallido) Modifier.clickable(role = Role.Button, onClick = alReintentar) else Modifier),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(m.mensaje.contenido, style = MaterialTheme.typography.bodyLarge)
                Text(
                    when {
                        m.fallido -> "No se envió · toca para reintentar"
                        m.pendiente -> "Enviando…"
                        else -> FormatoFecha.hora(m.mensaje.enviadoEn)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
                    color = if (m.fallido) MaterialTheme.colorScheme.error else androidx.compose.material3.LocalContentColor.current.copy(alpha = 0.8f),
                )
            }
        }
    }
}

@Composable
private fun CajaMensaje(texto: String, alCambiar: (String) -> Unit, alEnviar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().imePadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp))
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (texto.isEmpty()) Text("Mensaje", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(
                texto, alCambiar,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                maxLines = 5,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Escribe un mensaje" },
            )
        }
        Spacer(Modifier.size(8.dp))
        FilledIconButton(
            onClick = alEnviar, enabled = texto.isNotBlank(), modifier = Modifier.size(48.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) { Icono(R.drawable.ic_send_fill1, "Enviar") }
    }
}
