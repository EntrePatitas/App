package cl.entrepatitas.app.ui.pantallas.mapa

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import cl.entrepatitas.app.data.dispositivo.Preferencias
import org.koin.compose.koinInject
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import cl.entrepatitas.app.data.repositorio.CatalogoRepositoryImpl
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.entrepatitas.app.R
import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.FiltrosBusqueda
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.util.FormatoFecha
import cl.entrepatitas.app.domain.util.Haversine
import cl.entrepatitas.app.ui.componentes.AlVolver
import cl.entrepatitas.app.ui.componentes.BotonContorno
import cl.entrepatitas.app.ui.componentes.BotonPrincipal
import cl.entrepatitas.app.ui.componentes.ChipOpcion
import cl.entrepatitas.app.ui.componentes.EstadoVacio
import cl.entrepatitas.app.ui.componentes.EtiquetaCampo
import cl.entrepatitas.app.ui.componentes.EtiquetaEstado
import cl.entrepatitas.app.ui.componentes.Icono
import cl.entrepatitas.app.ui.componentes.Miniatura
import cl.entrepatitas.app.ui.componentes.Textos
import cl.entrepatitas.app.ui.mapa.MapaOsm
import cl.entrepatitas.app.ui.mapa.rememberEstadoMapa
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

val RADIOS_KM = listOf(1, 2, 5, 10)

/** 02 · Mapa comunitario con OpenStreetMap (osmdroid). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapaPantalla(
    alAbrirReporte: (String) -> Unit,
    alPublicar: () -> Unit,
    vm: MapaViewModel = koinViewModel(),
) {
    AlVolver { vm.refrescar() }
    val e by vm.estado.collectAsStateWithLifecycle()
    val mapa = rememberEstadoMapa(e.centroBusqueda, 14.0)
    val alcance = rememberCoroutineScope()
    var verFiltros by rememberSaveable { mutableStateOf(false) }
    var centroVisible by remember { mutableStateOf(e.centroBusqueda) }
    var pidioPermiso by rememberSaveable { mutableStateOf(false) }

    val contexto = LocalContext.current
    val preferencias: Preferencias = koinInject()
    val permisoNotificaciones = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // RF-20: el permiso de notificaciones se pide una sola vez, después del de ubicación (Android 13+).
    val pedirNotificaciones = {
        if (Build.VERSION.SDK_INT >= 33 && !preferencias.permisoNotificacionesPedido &&
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            preferencias.permisoNotificacionesPedido = true
            permisoNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) alcance.launch {
            vm.ubicarme()?.let { mapa.moverA(it, mapa.zoomParaRadio(e.filtros.radioKm)) }
        }
        pedirNotificaciones()
    }
    val pedirUbicacion = {
        permiso.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    // El permiso de ubicación se pide al abrir el mapa, que es donde se consultan los reportes.
    LaunchedEffect(Unit) {
        if (!pidioPermiso) {
            pidioPermiso = true
            val concedido = ContextCompat.checkSelfPermission(contexto, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(contexto, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (concedido) {
                vm.ubicarme()?.let { mapa.moverA(it, mapa.zoomParaRadio(e.filtros.radioKm)) }
                pedirNotificaciones()
            } else pedirUbicacion()
        }
    }
    LaunchedEffect(e.filtros.radioKm) { mapa.moverA(e.centroBusqueda, mapa.zoomParaRadio(e.filtros.radioKm)) }

    // «Buscar en esta zona» solo aparece dentro del área de servicio de San Fernando.
    val area = CatalogoRepositoryImpl.AREA_SERVICIO
    val lejos = Haversine.distanciaM(centroVisible, e.centroBusqueda) > e.filtros.radioKm * 1000 * 0.4 &&
        Haversine.distanciaM(centroVisible, area.centro) <= area.radioM

    Box(Modifier.fillMaxSize()) {
        if (!e.enLista) {
            MapaOsm(
                estado = mapa,
                modifier = Modifier.fillMaxSize(),
                reportes = e.reportes,
                seleccionado = e.seleccionado,
                centroBusqueda = e.centroBusqueda,
                radioBusquedaM = e.filtros.radioKm * 1000,
                miUbicacion = e.miUbicacion,
                limite = CatalogoRepositoryImpl.AREA_SERVICIO,
                alSeleccionar = { vm.seleccionar(it.id) },
                alTocarMapa = { vm.seleccionar(null) },
                alMoverse = { centroVisible = it },
            )
        } else {
            ListaReportes(e.reportes, e, alAbrirReporte, Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        }

        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            BarraBusqueda(
                texto = e.texto,
                alCambiar = vm::cambiarTexto,
                alBuscar = vm::buscarTexto,
                alLimpiar = vm::limpiarTexto,
                enLista = e.enLista,
                alAlternar = vm::alternarVista,
            )
            FilaChips(e.filtros, vm::especie) { verFiltros = true }
            if (e.cargando) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(2.dp))
            if (!e.enLista) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    Spacer(Modifier.weight(1f))
                    AnimatedVisibility(lejos && !e.cargando) {
                        Surface(onClick = { vm.buscar(centroVisible) }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shadowElevation = 3.dp, modifier = Modifier.heightIn(min = 40.dp)) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icono(R.drawable.ic_refresh, null, tamano = 18.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Buscar en esta zona", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SelectorRadio(e.filtros.radioKm) { vm.cambiarFiltros(e.filtros.copy(radioKm = it)) }
                        SmallFloatingActionButton(
                            onClick = {
                                alcance.launch {
                                    val punto = vm.ubicarme()
                                    if (punto != null) mapa.moverA(punto, mapa.zoomParaRadio(e.filtros.radioKm)) else pedirUbicacion()
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            shape = CircleShape,
                        ) { Icono(R.drawable.ic_my_location, "Mi ubicación") }
                    }
                }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            e.avisoTexto?.let { aviso ->
                Snackbar(
                    modifier = Modifier.padding(16.dp),
                    action = { androidx.compose.material3.TextButton(onClick = vm::cerrarAviso) { Text("Entendido") } },
                ) { Text(aviso) }
            }
            e.error?.let { err ->
                Snackbar(
                    modifier = Modifier.padding(16.dp),
                    action = { androidx.compose.material3.TextButton(onClick = { vm.buscar() }) { Text("Reintentar") } },
                ) { Text(err) }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp)) {
                Spacer(Modifier.weight(1f))
                ExtendedFloatingActionButton(
                    onClick = alPublicar,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    icon = { Icono(R.drawable.ic_add, null) },
                    text = { Text("Publicar", style = MaterialTheme.typography.labelLarge) },
                )
            }
            if (!e.enLista) {
                AnimatedVisibility(e.reporteSeleccionado != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                    e.reporteSeleccionado?.let { HojaReporte(it, e.distanciaM(it)) { alAbrirReporte(it.id) } }
                }
                if (e.reporteSeleccionado == null && !e.primeraCarga) ResumenResultados(e.reportes.size, e.filtros.radioKm)
            }
        }
    }

    if (verFiltros && e.catalogos != null) {
        ModalBottomSheet(onDismissRequest = { verFiltros = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            HojaFiltros(e.filtros, e.catalogos!!, alAplicar = { vm.cambiarFiltros(it); verFiltros = false })
        }
    }
}

@Composable
private fun BarraBusqueda(texto: String, alCambiar: (String) -> Unit, alBuscar: () -> Unit, alLimpiar: () -> Unit, enLista: Boolean, alAlternar: () -> Unit) {
    val foco = LocalFocusManager.current
    Surface(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp).height(56.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 2.dp,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icono(R.drawable.ic_search, null)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (texto.isEmpty()) Text("Buscar en San Fernando", style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                BasicTextField(
                    value = texto,
                    onValueChange = alCambiar,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { foco.clearFocus(); alBuscar() }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Buscar por especie, color, tamaño o raza" },
                )
            }
            if (texto.isNotEmpty()) IconButton(onClick = { foco.clearFocus(); alLimpiar() }) { Icono(R.drawable.ic_close, "Borrar búsqueda") }
            IconButton(onClick = alAlternar) {
                Icono(if (enLista) R.drawable.ic_map else R.drawable.ic_view_list, if (enLista) "Ver mapa" else "Ver lista")
            }
        }
    }
}

@Composable
private fun FilaChips(filtros: FiltrosBusqueda, alEspecie: (Int?) -> Unit, alFiltros: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChipOpcion("Todas", filtros.especieId == null, { alEspecie(null) })
        ChipOpcion("Perros", filtros.especieId == Catalogos.PERRO, { alEspecie(Catalogos.PERRO) })
        ChipOpcion("Gatos", filtros.especieId == Catalogos.GATO, { alEspecie(Catalogos.GATO) })
        val n = filtros.cantidadActivos
        ChipOpcion(if (n > 0) "Filtros · $n" else "Filtros", n > 0, alFiltros, icono = R.drawable.ic_tune)
    }
}

@Composable
private fun SelectorRadio(radioKm: Int, alCambiar: (Int) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { abierto = true },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shadowElevation = 2.dp,
            modifier = Modifier.heightIn(min = 40.dp).semantics { contentDescription = "Radio de búsqueda: $radioKm km. Cambiar" },
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icono(R.drawable.ic_near_me, null, tamano = 18.dp)
                Spacer(Modifier.width(6.dp))
                Text("$radioKm km", style = MaterialTheme.typography.labelMedium)
            }
        }
        DropdownMenu(abierto, { abierto = false }) {
            RADIOS_KM.forEach { r ->
                DropdownMenuItem(
                    text = { Text("$r km") },
                    onClick = { abierto = false; alCambiar(r) },
                    leadingIcon = if (r == radioKm) ({ Icono(R.drawable.ic_check, null) }) else null,
                )
            }
        }
    }
}

/** Hoja inferior con el reporte elegido en el mapa. */
@Composable
private fun HojaReporte(r: Reporte, distanciaM: Double, alAbrir: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = alAbrir),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(32.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
            }
            FilaReporte(r, Haversine.formatear(distanciaM), Modifier.padding(bottom = 8.dp))
        }
    }
}

@Composable
private fun ResumenResultados(cantidad: Int, radioKm: Int) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
            Text(
                when (cantidad) {
                    0 -> "No hay reportes activos a $radioKm km"
                    1 -> "1 reporte activo a $radioKm km"
                    else -> "$cantidad reportes activos a $radioKm km"
                },
                style = MaterialTheme.typography.titleSmall,
            )
            Text("Toca una zona para ver el reporte. El mapa muestra zonas de 250 m, nunca el punto exacto.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Fila de reporte: foto, título, estado, distancia y fecha del evento. */
@Composable
fun FilaReporte(
    r: Reporte,
    distancia: String?,
    modifier: Modifier = Modifier,
    alPresionar: (() -> Unit)? = null,
    detalle: String? = null,
    final: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (alPresionar != null) Modifier.clickable(role = Role.Button, onClick = alPresionar) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Miniatura(r.fotos.firstOrNull(), null, 56.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(Textos.resumen(r), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EtiquetaEstado(r)
                if (distancia != null) Text(distancia, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                detalle ?: "${if (r.clase == ClaseReporte.PERDIDA) "Se perdió" else "Vista"} ${FormatoFecha.diaYHora(r.fechaEvento).replaceFirstChar { it.lowercase() }}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        final()
    }
}

@Composable
private fun ListaReportes(reportes: List<Reporte>, e: EstadoMapaUi, alAbrir: (String) -> Unit, modifier: Modifier) {
    LazyColumn(modifier, contentPadding = PaddingValues(top = 180.dp, bottom = 120.dp)) {
        if (reportes.isEmpty() && !e.cargando) item {
            EstadoVacio(R.drawable.ic_pets, "Sin reportes en esta zona",
                "Prueba con un radio mayor o quita filtros. Los reportes duran 30 días.")
        }
        items(reportes, key = { it.id }) { r ->
            FilaReporte(r, Haversine.formatear(e.distanciaM(r)), alPresionar = { alAbrir(r.id) }) {
                Icono(R.drawable.ic_chevron_right, null, tinte = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(Modifier.padding(start = 88.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** Hoja de filtros (RF-11): tipo, color, tamaño, raza, fecha y radio. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HojaFiltros(inicial: FiltrosBusqueda, c: Catalogos, alAplicar: (FiltrosBusqueda) -> Unit) {
    var f by remember { mutableStateOf(inicial) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding()) {
        Text("Filtros", style = MaterialTheme.typography.titleLarge)

        EtiquetaCampo("Tipo de reporte")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipOpcion("Todos", f.clase == null, { f = f.copy(clase = null) })
            ChipOpcion("Perdidos", f.clase == ClaseReporte.PERDIDA, { f = f.copy(clase = ClaseReporte.PERDIDA) })
            ChipOpcion("Encontrados", f.clase == ClaseReporte.HALLAZGO_CON_RESPONSABLE, { f = f.copy(clase = ClaseReporte.HALLAZGO_CON_RESPONSABLE) })
            ChipOpcion("Avistamientos", f.clase == ClaseReporte.AVISTAMIENTO, { f = f.copy(clase = ClaseReporte.AVISTAMIENTO) })
        }

        EtiquetaCampo("Color principal")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            c.colores.forEach { col ->
                ChipOpcion(col.nombre, f.colorId == col.id, { f = f.copy(colorId = if (f.colorId == col.id) null else col.id) })
            }
        }

        EtiquetaCampo("Tamaño")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            c.tamanos.forEach { t ->
                ChipOpcion(t.nombre, f.tamanoId == t.id, { f = f.copy(tamanoId = if (f.tamanoId == t.id) null else t.id) })
            }
        }

        if (f.especieId != null) {
            EtiquetaCampo("Raza")
            var abierto by remember { mutableStateOf(false) }
            Box {
                BotonContorno(c.raza(f.razaId)?.nombre ?: "Cualquier raza", { abierto = true }, icono = R.drawable.ic_expand_more)
                DropdownMenu(abierto, { abierto = false }) {
                    DropdownMenuItem(text = { Text("Cualquier raza") }, onClick = { f = f.copy(razaId = null); abierto = false })
                    c.razasDe(f.especieId).forEach { r ->
                        DropdownMenuItem(text = { Text(r.nombre) }, onClick = { f = f.copy(razaId = r.id); abierto = false })
                    }
                }
            }
        }

        EtiquetaCampo("Fecha del reporte")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(null to "Cualquiera", 1 to "Último día", 7 to "Últimos 7 días", 30 to "Últimos 30 días").forEach { (d, t) ->
                ChipOpcion(t, f.ultimosDias == d, { f = f.copy(ultimosDias = d) })
            }
        }

        EtiquetaCampo("Radio de búsqueda")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RADIOS_KM.forEach { r -> ChipOpcion("$r km", f.radioKm == r, { f = f.copy(radioKm = r) }) }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BotonContorno("Limpiar", { f = FiltrosBusqueda(especieId = f.especieId, radioKm = f.radioKm) }, Modifier.weight(1f))
            BotonPrincipal("Aplicar", { alAplicar(f) }, Modifier.weight(1f))
        }
    }
}
