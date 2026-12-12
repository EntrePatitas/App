package cl.entrepatitas.app.ui.pantallas.reporte

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.entrepatitas.app.R
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.EstadoReporte
import cl.entrepatitas.app.domain.modelo.MotivoDenuncia
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.util.FormatoFecha
import cl.entrepatitas.app.domain.util.Haversine
import cl.entrepatitas.app.ui.componentes.AlVolver
import cl.entrepatitas.app.ui.componentes.AvisoLinea
import cl.entrepatitas.app.ui.componentes.BotonContorno
import cl.entrepatitas.app.ui.componentes.BotonPrincipal
import cl.entrepatitas.app.ui.componentes.BotonTexto
import cl.entrepatitas.app.ui.componentes.Cargando
import cl.entrepatitas.app.ui.componentes.EtiquetaBase
import cl.entrepatitas.app.ui.componentes.EtiquetaEstado
import cl.entrepatitas.app.ui.componentes.ErrorConReintento
import cl.entrepatitas.app.ui.componentes.FilaDato
import cl.entrepatitas.app.ui.componentes.FotoRemota
import cl.entrepatitas.app.ui.componentes.Icono
import cl.entrepatitas.app.ui.componentes.BarraSuperior
import cl.entrepatitas.app.ui.componentes.Tarjeta
import cl.entrepatitas.app.ui.componentes.Textos
import cl.entrepatitas.app.ui.mapa.MapaOsm
import cl.entrepatitas.app.ui.mapa.rememberEstadoMapa
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** 03 · Detalle del reporte. */
@Composable
fun DetalleReportePantalla(
    id: String,
    alVolver: () -> Unit,
    alEditar: (String) -> Unit,
    alResponder: (String) -> Unit,
    vm: DetalleReporteViewModel = koinViewModel(key = "reporte-$id") { parametersOf(id) },
) {
    AlVolver { vm.cargar() }
    val e by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    var dialogo by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(e.mensaje) { e.mensaje?.let { avisos.showSnackbar(it); vm.mensajeMostrado() } }
    LaunchedEffect(e.eliminado) { if (e.eliminado) alVolver() }

    val r = e.reporte
    Scaffold(
        snackbarHost = { SnackbarHost(avisos) },
        bottomBar = { if (r != null) BarraAcciones(r, e.procesando, alEditar, alResponder, { dialogo = it }) },
        topBar = { if (r == null) BarraSuperior("Reporte", alVolver) },
    ) { relleno ->
        when {
            e.cargando && r == null -> Cargando(Modifier.padding(relleno))
            r == null -> ErrorConReintento(e.error ?: "No pudimos cargar el reporte.", { vm.cargar() }, Modifier.padding(relleno))
            else -> Contenido(r, e, Modifier.padding(bottom = relleno.calculateBottomPadding()), alVolver) { dialogo = it }
        }
    }

    when (dialogo) {
        "denunciar" -> DialogoDenuncia({ dialogo = null }) { m, d -> vm.denunciar(m, d); dialogo = null }
        "reencontrado" -> Confirmar(
            "¿Marcar como ${if (r?.clase == ClaseReporte.PERDIDA) "reencontrada" else "devuelto"}?",
            "El reporte dejará de mostrarse en el mapa y de buscar coincidencias. Si coordinaste la entrega por chat, le pediremos a la otra persona que la confirme.",
            "Marcar", { dialogo = null },
        ) { vm.marcarReencontrado(); dialogo = null }
        "renovar" -> Confirmar(
            "¿Renovar el reporte?", "Volverá al mapa por otros 30 días y se buscarán coincidencias de nuevo.",
            "Renovar", { dialogo = null },
        ) { vm.renovar(); dialogo = null }
        "eliminar" -> Confirmar(
            "¿Eliminar el reporte?", "Se borrarán sus fotos y sus coincidencias. No se puede deshacer.",
            "Eliminar", { dialogo = null }, peligro = true,
        ) { vm.eliminar(); dialogo = null }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun Contenido(r: Reporte, e: EstadoDetalle, modifier: Modifier, alVolver: () -> Unit, alDialogo: (String) -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // Fotos (hasta 3) con contador «1 / 3».
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f)) {
            val paginas = rememberPagerState { r.fotos.size.coerceAtLeast(1) }
            HorizontalPager(paginas, Modifier.fillMaxSize()) { i ->
                FotoRemota(r.fotos.getOrNull(i), "Foto ${i + 1} de ${r.fotos.size} de ${Textos.titulo(r)}", Modifier.fillMaxSize())
            }
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp)) {
                IconButton(onClick = alVolver, colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.9f),
                    contentColor = Color(0xFF161A33))) { Icono(R.drawable.ic_arrow_back, "Volver") }
                Spacer(Modifier.weight(1f))
                MenuReporte(r, e.yaDenunciado, alDialogo)
            }
            if (r.fotos.size > 1) {
                Text("${paginas.currentPage + 1} / ${r.fotos.size}", style = MaterialTheme.typography.labelSmall, color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }

        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EtiquetaEstado(r)
            Text(Textos.titulo(r), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            Text(Textos.descripcion(r), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Tarjeta(Modifier.padding(horizontal = 16.dp)) {
            Column(Modifier.padding(vertical = 6.dp)) {
                FilaDato(R.drawable.ic_schedule, Textos.etiquetaEvento(r), FormatoFecha.diaYHora(r.fechaEvento))
                val distancia = e.miUbicacion?.let { " · " + Haversine.formatear(Haversine.distanciaM(it, r.ubicacionAprox)) }.orEmpty()
                FilaDato(R.drawable.ic_location_on, "Zona aproximada", "Radio de 250 m$distancia")
                FilaDato(if (r.sexo == cl.entrepatitas.app.domain.modelo.Sexo.MACHO) R.drawable.ic_male else R.drawable.ic_female,
                    "Sexo", Textos.sexo(r.sexo))
                if (r.raza != null) FilaDato(R.drawable.ic_pets, "Raza", r.raza)
                if (r.esMio) FilaDato(R.drawable.ic_calendar_today,
                    if (r.estado == EstadoReporte.ACTIVO) "Vigencia" else "Estado",
                    if (r.estado == EstadoReporte.ACTIVO) FormatoFecha.quedan(r.caducaEn) else Textos.etiquetaEstado(r))
            }
        }

        if (r.etiquetas.isNotEmpty()) {
            Text("Rasgos de la foto", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp))
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                r.etiquetas.forEach { EtiquetaBase(Textos.etiqueta(it), R.drawable.ic_sell, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHigh) }
            }
        }

        // Mapa pequeño con la zona aproximada (nunca el punto exacto).
        val mapa = rememberEstadoMapa(r.ubicacionAprox, 15.0)
        MapaOsm(mapa, Modifier.padding(16.dp).fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)), reportes = listOf(r), seleccionado = r.id)

        AvisoLinea(R.drawable.ic_shield, "El mapa muestra una zona de 250 m, nunca el punto exacto.", Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MenuReporte(r: Reporte, yaDenunciado: Boolean, alDialogo: (String) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { abierto = true }, colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.9f),
            contentColor = Color(0xFF161A33))) { Icono(R.drawable.ic_more_vert, "Más opciones") }
        DropdownMenu(abierto, { abierto = false }) {
            if (r.esMio) {
                DropdownMenuItem(text = { Text("Eliminar reporte") }, leadingIcon = { Icono(R.drawable.ic_delete, null) },
                    onClick = { abierto = false; alDialogo("eliminar") })
            } else {
                DropdownMenuItem(
                    text = { Text(if (yaDenunciado) "Ya lo denunciaste" else "Denunciar publicación") },
                    leadingIcon = { Icono(R.drawable.ic_flag, null) },
                    enabled = !yaDenunciado,
                    onClick = { abierto = false; alDialogo("denunciar") },
                )
            }
        }
    }
}

@Composable
private fun BarraAcciones(r: Reporte, procesando: Boolean, alEditar: (String) -> Unit, alResponder: (String) -> Unit, alDialogo: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    r.esMio && r.estado == EstadoReporte.ACTIVO -> {
                        BotonContorno("Editar", { alEditar(r.id) }, Modifier.weight(1f), icono = R.drawable.ic_edit)
                        BotonPrincipal(if (r.clase == ClaseReporte.PERDIDA) "Reencontrada" else "Devuelto",
                            { alDialogo("reencontrado") }, Modifier.weight(1f), cargando = procesando, icono = R.drawable.ic_check)
                    }
                    r.esMio && r.estado == EstadoReporte.CADUCADO ->
                        BotonPrincipal("Renovar por 30 días", { alDialogo("renovar") }, Modifier.fillMaxWidth(), cargando = procesando, icono = R.drawable.ic_refresh)
                    r.esMio -> Text("Este reporte está cerrado.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                    r.clase == ClaseReporte.PERDIDA ->
                        BotonPrincipal("La vi o la encontré", { alResponder(r.id) }, Modifier.fillMaxWidth(), icono = R.drawable.ic_visibility)
                    else ->
                        BotonPrincipal("Creo que es mi mascota", { alResponder(r.id) }, Modifier.fillMaxWidth(), icono = R.drawable.ic_pets)
                }
            }
        }
    }
}

@Composable
private fun DialogoDenuncia(alCerrar: () -> Unit, alEnviar: (MotivoDenuncia, String) -> Unit) {
    var motivo by rememberSaveable { mutableStateOf<MotivoDenuncia?>(null) }
    var detalle by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCerrar,
        icon = { Icono(R.drawable.ic_flag, null) },
        title = { Text("Denunciar publicación") },
        text = {
            Column {
                Text("Un administrador revisará la denuncia. Quien publicó no sabrá que fuiste tú.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                listOf(MotivoDenuncia.FALSA to "Información falsa", MotivoDenuncia.ESTAFA to "Posible estafa (pide dinero)",
                    MotivoDenuncia.OTRO to "Otro motivo").forEach { (m, t) ->
                    Row(Modifier.fillMaxWidth().selectable(motivo == m, role = Role.RadioButton) { motivo = m },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(motivo == m, null, Modifier.padding(12.dp))
                        Text(t, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                OutlinedTextField(detalle, { if (it.length <= 300) detalle = it }, label = { Text("Detalle (opcional)") },
                    supportingText = { Text("${detalle.length} / 300") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
        },
        confirmButton = { BotonTexto("Enviar", { motivo?.let { alEnviar(it, detalle) } }, habilitado = motivo != null) },
        dismissButton = { BotonTexto("Cancelar", alCerrar) },
    )
}

@Composable
fun Confirmar(titulo: String, texto: String, accion: String, alCerrar: () -> Unit, peligro: Boolean = false, alConfirmar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = { Text(texto, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            BotonTexto(accion, alConfirmar, color = if (peligro) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        },
        dismissButton = { BotonTexto("Cancelar", alCerrar) },
    )
}
