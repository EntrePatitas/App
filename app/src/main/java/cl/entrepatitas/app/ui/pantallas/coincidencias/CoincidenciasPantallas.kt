package cl.entrepatitas.app.ui.pantallas.coincidencias

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.entrepatitas.app.R
import cl.entrepatitas.app.domain.modelo.Coincidencia
import cl.entrepatitas.app.domain.modelo.Componentes
import cl.entrepatitas.app.domain.modelo.EstadoCoincidencia
import cl.entrepatitas.app.domain.modelo.EstadoContacto
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.modelo.RolCoincidencia
import cl.entrepatitas.app.domain.util.FormatoFecha
import cl.entrepatitas.app.ui.componentes.AlVolver
import cl.entrepatitas.app.ui.componentes.AvisoLinea
import cl.entrepatitas.app.ui.componentes.BarraSuperior
import cl.entrepatitas.app.ui.componentes.BotonContorno
import cl.entrepatitas.app.ui.componentes.BotonPrincipal
import cl.entrepatitas.app.ui.componentes.Cargando
import cl.entrepatitas.app.ui.componentes.ErrorConReintento
import cl.entrepatitas.app.ui.componentes.EstadoVacio
import cl.entrepatitas.app.ui.componentes.EtiquetaEstado
import cl.entrepatitas.app.ui.componentes.FotoRemota
import cl.entrepatitas.app.ui.componentes.Miniatura
import cl.entrepatitas.app.ui.componentes.TarjetaAviso
import cl.entrepatitas.app.ui.componentes.Textos
import cl.entrepatitas.app.ui.componentes.TituloSeccion
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Nombre con que se presenta la mascota de la coincidencia («Canela» o «Perro café»). */
private fun nombreDe(c: Coincidencia, perdida: Reporte?): String =
    c.nombreMascota ?: perdida?.let { Textos.titulo(it) } ?: "la mascota"

// -----------------------------------------------------------------------------------------
// 08 · Lista
// -----------------------------------------------------------------------------------------
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CoincidenciasPantalla(alAbrir: (String) -> Unit, vm: CoincidenciasViewModel = koinViewModel()) {
    AlVolver { vm.cargar(silencioso = true) }
    val e by vm.estado.collectAsStateWithLifecycle()
    Scaffold(topBar = { BarraSuperior("Coincidencias") }) { relleno ->
        when {
            e.cargando && e.lista.isEmpty() -> Cargando(Modifier.padding(relleno))
            e.error != null && e.lista.isEmpty() -> ErrorConReintento(e.error!!, { vm.cargar() }, Modifier.padding(relleno))
            else -> PullToRefreshBox(e.cargando, { vm.cargar() }, Modifier.padding(relleno).fillMaxSize()) {
                val porRevisar = e.lista.filter { it.requiereAccion() }
                val resto = e.lista.filterNot { it.requiereAccion() }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (e.lista.isEmpty()) item {
                        EstadoVacio(R.drawable.ic_join, "Aún no hay coincidencias",
                            "Cuando alguien publique un animal parecido a tu reporte, aparecerá aquí y te avisaremos.")
                    }
                    if (porRevisar.isNotEmpty()) {
                        item { TituloSeccion("Por revisar") }
                        items(porRevisar, key = { it.id }) { c -> FilaCoincidencia(c, e.reportes, nueva = true) { alAbrir(c.id) } }
                    }
                    if (resto.isNotEmpty()) {
                        item { TituloSeccion(if (porRevisar.isEmpty()) "Tus coincidencias" else "Revisadas") }
                        items(resto, key = { it.id }) { c -> FilaCoincidencia(c, e.reportes, nueva = false) { alAbrir(c.id) } }
                    }
                    item {
                        TarjetaAviso(R.drawable.ic_notifications,
                            "Te avisamos cuando un hallazgo supera 70 % de parecido con tu reporte.",
                            Modifier.padding(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FilaCoincidencia(c: Coincidencia, reportes: Map<String, Reporte>, nueva: Boolean, alPresionar: () -> Unit) {
    val otro = reportes[c.otroReporteId]
    val perdida = if (c.rol == RolCoincidencia.DUENO) reportes[c.miReporteId] else otro
    val nombre = nombreDe(c, perdida)
    val tipo = when {
        c.rol == RolCoincidencia.HALLAZGO -> "pérdida"
        c.conResponsable -> "hallazgo"
        else -> "avistamiento"
    }
    val (titulo, detalle) = when {
        c.estado == EstadoCoincidencia.DESCARTADA && c.rol == RolCoincidencia.DUENO ->
            "No era $nombre" to "Descartada el ${FormatoFecha.dia(c.resueltaEn ?: c.creadaEn)}"
        c.estado == EstadoCoincidencia.DESCARTADA -> nombre to "La familia indicó que no era su mascota"
        c.rol == RolCoincidencia.HALLAZGO && c.contacto == EstadoContacto.SOLICITADO -> nombre to "Su familia quiere hablar contigo"
        c.estado == EstadoCoincidencia.CONFIRMADA && c.conversacionId != null -> nombre to "Confirmada · chat abierto"
        c.estado == EstadoCoincidencia.CONFIRMADA -> nombre to "Confirmada · ${Textos.porcentaje(c.puntaje)}"
        c.rol == RolCoincidencia.HALLAZGO -> nombre to "${Textos.porcentaje(c.puntaje)} · su familia está revisando"
        else -> nombre to "${Textos.porcentaje(c.puntaje)} · $tipo ${Textos.distancia(c.distanciaM)}"
    }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = alPresionar).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Miniatura(otro?.fotos?.firstOrNull() ?: reportes[c.miReporteId]?.fotos?.firstOrNull(), null, 56.dp)
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val reciente = java.time.Duration.between(c.creadaEn, java.time.Instant.now()).toHours() < 24
        if (nueva) Text(if (reciente) "Nueva" else FormatoFecha.haceCuanto(c.creadaEn),
            style = MaterialTheme.typography.labelSmall,
            color = if (reciente) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// -----------------------------------------------------------------------------------------
// 09 · Detalle de coincidencia y 10 · Solicitud de contacto
// -----------------------------------------------------------------------------------------
@Composable
fun DetalleCoincidenciaPantalla(
    id: String,
    alVolver: () -> Unit,
    alAbrirChat: (String) -> Unit,
    alAbrirReporte: (String) -> Unit,
    vm: DetalleCoincidenciaViewModel = koinViewModel(key = "coincidencia-$id") { parametersOf(id) },
) {
    val e by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    LaunchedEffect(e.mensaje) { e.mensaje?.let { avisos.showSnackbar(it); vm.mensajeMostrado() } }
    LaunchedEffect(e.abrirChat) { e.abrirChat?.let { vm.chatAbierto(); alAbrirChat(it) } }

    val d = e.detalle
    val c = d?.coincidencia
    val solicitud = c != null && c.rol == RolCoincidencia.HALLAZGO && c.estado == EstadoCoincidencia.CONFIRMADA &&
        c.contacto == EstadoContacto.SOLICITADO
    val perdida = if (c?.rol == RolCoincidencia.DUENO) e.mio else e.otro
    val nombre = c?.let { nombreDe(it, perdida) } ?: ""

    Scaffold(
        topBar = { BarraSuperior(if (solicitud) "Solicitud de contacto" else "Coincidencia", alVolver) },
        snackbarHost = { SnackbarHost(avisos) },
        bottomBar = {
            if (c != null) Acciones(c, nombre, e.procesando, vm, alAbrirChat)
        },
    ) { relleno ->
        when {
            e.cargando -> Cargando(Modifier.padding(relleno))
            d == null -> ErrorConReintento(e.error ?: "No pudimos cargar la coincidencia.", { vm.cargar() }, Modifier.padding(relleno))
            solicitud -> Solicitud(perdida, nombre, c!!, Modifier.padding(relleno))
            else -> Column(Modifier.padding(relleno).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FotoConPie(e.mio, "Tu reporte", Modifier.weight(1f), alAbrirReporte)
                    val pie = e.otro?.let {
                        val tipo = when {
                            c?.rol == RolCoincidencia.HALLAZGO -> "Pérdida"
                            it.conResponsable == true -> "Hallazgo"
                            else -> "Avistamiento"
                        }
                        "$tipo · ${FormatoFecha.dia(it.fechaEvento)}"
                    } ?: ""
                    FotoConPie(e.otro, pie, Modifier.weight(1f), alAbrirReporte)
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    buildAnnotatedString {
                        withStyle(MaterialTheme.typography.displaySmall.toSpanStyle().copy(color = MaterialTheme.colorScheme.primary)) {
                            append(Textos.porcentaje(c!!.puntaje))
                        }
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append("  de parecido · ${Textos.distancia(c!!.distanciaM)}") }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(16.dp))
                Barras(d.componentes)
                Spacer(Modifier.height(16.dp))
                EstadoTexto(c!!, nombre)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun FotoConPie(r: Reporte?, pie: String, modifier: Modifier, alAbrir: (String) -> Unit) {
    Column(modifier) {
        FotoRemota(r?.fotos?.firstOrNull(), pie, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
            .then(if (r != null) Modifier.clickable(role = Role.Button) { alAbrir(r.id) } else Modifier))
        Text(pie, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Desglose del puntaje por criterio (Informe 2, «Algoritmo de match»). */
@Composable
private fun Barras(c: Componentes) {
    val filas = listOf(
        Triple("Color", c.color, 30.0), Triple("Tamaño", c.tamano, 20.0), Triple("Rasgos de la foto", c.etiquetas, 15.0),
        Triple("Sexo", c.sexo, 15.0), Triple("Raza", c.raza, 10.0), Triple("Cercanía", c.cercania, 10.0),
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        filas.forEach { (nombre, valor, maximo) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clearAndSetSemantics { contentDescription = "$nombre: ${Textos.puntos(valor)} de ${maximo.toInt()} puntos" },
            ) {
                Text(nombre, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.42f))
                Box(Modifier.weight(0.4f).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)) {
                    Box(Modifier.fillMaxWidth((valor / maximo).toFloat().coerceIn(0f, 1f)).height(6.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary))
                }
                Text("${Textos.puntos(valor)} / ${maximo.toInt()}", style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(0.22f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}

@Composable
private fun EstadoTexto(c: Coincidencia, nombre: String) {
    val texto = when {
        c.estado == EstadoCoincidencia.DESCARTADA && c.rol == RolCoincidencia.DUENO -> "Indicaste que no era $nombre."
        c.estado == EstadoCoincidencia.DESCARTADA -> "La familia indicó que no era su mascota. Gracias por ayudar."
        c.rol == RolCoincidencia.HALLAZGO && c.estado == EstadoCoincidencia.PROPUESTA ->
            "La familia está revisando tu reporte. Te avisaremos si confirma que es su mascota."
        c.rol == RolCoincidencia.HALLAZGO && c.contacto == EstadoContacto.RECHAZADO -> "Rechazaste la solicitud de contacto."
        c.rol == RolCoincidencia.DUENO && c.estado == EstadoCoincidencia.CONFIRMADA && !c.conResponsable -> when (c.contacto) {
            null -> "Quien lo vio no lo tiene consigo. Puedes pedirle contacto: si acepta, se abre un chat privado."
            EstadoContacto.SOLICITADO -> "Pediste contacto. Te avisaremos cuando responda."
            EstadoContacto.RECHAZADO -> "Quien lo vio prefirió no compartir contacto. El avistamiento te indica la zona."
            EstadoContacto.ACEPTADO -> "Aceptó tu solicitud. Ya pueden hablar por chat."
        }
        c.estado == EstadoCoincidencia.CONFIRMADA -> "Coincidencia confirmada. Coordinen el reencuentro por chat."
        else -> null
    }
    if (texto != null) TarjetaAviso(R.drawable.ic_info, texto)
}

@Composable
private fun Acciones(c: Coincidencia, nombre: String, procesando: Boolean, vm: DetalleCoincidenciaViewModel, alAbrirChat: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            c.conversacionId != null ->
                BotonPrincipal("Abrir chat", { alAbrirChat(c.conversacionId) }, Modifier.fillMaxWidth(), icono = R.drawable.ic_chat_bubble)
            c.rol == RolCoincidencia.DUENO && c.estado == EstadoCoincidencia.PROPUESTA -> {
                BotonContorno("No es", vm::noEs, Modifier.weight(1f), habilitado = !procesando)
                BotonPrincipal("Sí, es ${nombre.take(18)}", vm::siEs, Modifier.weight(1.4f), cargando = procesando)
            }
            c.rol == RolCoincidencia.DUENO && c.estado == EstadoCoincidencia.CONFIRMADA && !c.conResponsable && c.contacto == null ->
                BotonPrincipal("Pedir contacto", vm::pedirContacto, Modifier.fillMaxWidth(), cargando = procesando, icono = R.drawable.ic_forum)
            c.rol == RolCoincidencia.HALLAZGO && c.estado == EstadoCoincidencia.CONFIRMADA && c.contacto == EstadoContacto.SOLICITADO -> {
                BotonContorno("Rechazar", { vm.responder(false) }, Modifier.weight(1f), habilitado = !procesando)
                BotonPrincipal("Aceptar y abrir chat", { vm.responder(true) }, Modifier.weight(1.4f), cargando = procesando)
            }
            else -> Unit
        }
    }
}

@Composable
private fun Solicitud(perdida: Reporte?, nombre: String, @Suppress("UNUSED_PARAMETER") c: Coincidencia, modifier: Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FotoRemota(perdida?.fotos?.firstOrNull(), "Foto de $nombre", Modifier.fillMaxWidth().aspectRatio(1.4f).clip(RoundedCornerShape(16.dp)))
        perdida?.let { EtiquetaEstado(it) }
        Text("La familia de $nombre quiere hablar contigo", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(
            "Confirmaron que el animal que viste es su mascota. Si aceptas, se abre un chat privado. " +
                "Tu correo y tu teléfono no se comparten.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AvisoLinea(R.drawable.ic_shield, "Si rechazas, no sabrán quién eres.")
        Spacer(Modifier.width(1.dp))
    }
}
