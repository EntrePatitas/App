package cl.entrepatitas.app.ui.pantallas.publicar

import android.Manifest
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.entrepatitas.app.R
import cl.entrepatitas.app.domain.modelo.BorradorReporte
import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.Sexo
import cl.entrepatitas.app.domain.util.ErrorReporte
import cl.entrepatitas.app.domain.util.FormatoFecha
import cl.entrepatitas.app.domain.util.PasoAsistente
import cl.entrepatitas.app.domain.util.ReglasAsistente
import cl.entrepatitas.app.domain.util.ValidadorReporte
import cl.entrepatitas.app.ui.componentes.AvisoLinea
import cl.entrepatitas.app.ui.componentes.BarraSuperior
import cl.entrepatitas.app.ui.componentes.BotonContorno
import cl.entrepatitas.app.ui.componentes.BotonPrincipal
import cl.entrepatitas.app.ui.componentes.BotonTexto
import cl.entrepatitas.app.ui.componentes.Cargando
import cl.entrepatitas.app.ui.componentes.ChipOpcion
import cl.entrepatitas.app.ui.componentes.ErrorConReintento
import cl.entrepatitas.app.ui.componentes.EtiquetaCampo
import cl.entrepatitas.app.ui.componentes.FotoRemota
import cl.entrepatitas.app.ui.componentes.Icono
import cl.entrepatitas.app.ui.componentes.ProgresoPasos
import cl.entrepatitas.app.ui.componentes.TarjetaOpcion
import cl.entrepatitas.app.ui.componentes.Textos
import cl.entrepatitas.app.ui.mapa.MapaOsm
import cl.entrepatitas.app.ui.mapa.rememberEstadoMapa
import cl.entrepatitas.app.ui.theme.LocalEstados
import cl.entrepatitas.app.data.repositorio.CatalogoRepositoryImpl
import cl.entrepatitas.app.domain.modelo.AreaServicio
import androidx.compose.foundation.layout.BoxScope
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID

/** 04–07 · Asistente para publicar (o editar) un reporte en 4 pasos. */
@Composable
fun PublicarPantalla(
    editarId: String?,
    basadoEn: String?,
    alCerrar: () -> Unit,
    alTerminar: (id: String, editado: Boolean) -> Unit,
    vm: PublicarViewModel = koinViewModel(key = "publicar-$editarId-$basadoEn") { parametersOf(editarId, basadoEn) },
) {
    val e by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    LaunchedEffect(e.mensaje) { e.mensaje?.let { avisos.showSnackbar(it); vm.mensajeMostrado() } }
    LaunchedEffect(e.terminado) { e.terminado?.let { alTerminar(it, e.editando) } }
    BackHandler(enabled = !e.publicando) { if (!vm.atras()) alCerrar() }

    val c = e.catalogos
    val titulo = when {
        e.editando -> "Editar reporte"
        e.parecidos != null -> "Antes de publicar"
        e.paso == PasoAsistente.QUE_PASO || e.borrador.clase == null -> "Publicar"
        e.borrador.clase == ClaseReporte.PERDIDA -> "Perdí a mi mascota"
        else -> "Encontré un animal"
    }

    Scaffold(
        topBar = {
            Column {
                BarraSuperior(
                    titulo,
                    alVolver = { if (e.parecidos != null || e.paso == PasoAsistente.QUE_PASO) { if (!vm.atras()) alCerrar() } else alCerrar() },
                    iconoVolver = if (e.parecidos != null) R.drawable.ic_arrow_back else R.drawable.ic_close,
                    descripcionVolver = if (e.parecidos != null) "Volver" else "Cerrar",
                )
                if (e.parecidos == null) ProgresoPasos(ReglasAsistente.numero(e.paso), ReglasAsistente.total)
            }
        },
        snackbarHost = { SnackbarHost(avisos) },
        bottomBar = {
            if (c != null && !e.cargando) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(16.dp)) {
                    if (e.publicando && !e.editando) {
                        LinearProgressIndicator({ e.progreso }, Modifier.fillMaxWidth().padding(bottom = 12.dp))
                    }
                    if (e.parecidos != null) {
                        val nombre = e.parecidos!!.first().reporte.nombreMascota
                        BotonPrincipal(if (nombre != null) "Publicar y avisar a su familia" else "Publicar y avisar",
                            vm::publicar, Modifier.fillMaxWidth(), cargando = e.publicando)
                        BotonTexto(if (nombre != null) "No es $nombre, publicar igual" else "No es, publicar igual",
                            vm::publicar, Modifier.fillMaxWidth(), habilitado = !e.publicando)
                    } else {
                        val ultimo = e.paso == PasoAsistente.LUGAR_Y_FECHA
                        BotonPrincipal(
                            when {
                                !ultimo -> "Siguiente"
                                e.editando -> "Guardar cambios"
                                else -> "Publicar"
                            },
                            vm::siguiente, Modifier.fillMaxWidth(), cargando = e.publicando || e.revisando,
                        )
                    }
                }
            }
        },
    ) { relleno ->
        when {
            e.cargando -> Cargando(Modifier.padding(relleno))
            c == null -> ErrorConReintento(e.errorCarga ?: "No pudimos cargar los catálogos.", { vm.cargar() }, Modifier.padding(relleno))
            e.parecidos != null -> AntesDePublicar(e, Modifier.padding(relleno))
            else -> Column(
                Modifier.fillMaxSize().padding(relleno).consumeWindowInsets(relleno)
                    .then(if (e.paso == PasoAsistente.LUGAR_Y_FECHA) Modifier else Modifier.verticalScroll(rememberScrollState()))
                    .padding(horizontal = 16.dp),
            ) {
                Text("Paso ${ReglasAsistente.numero(e.paso)} de ${ReglasAsistente.total}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
                Text(
                    when (e.paso) {
                        PasoAsistente.QUE_PASO -> PasoAsistente.QUE_PASO.titulo
                        PasoAsistente.FOTOS_Y_RASGOS -> PasoAsistente.FOTOS_Y_RASGOS.titulo
                        PasoAsistente.DETALLES -> ReglasAsistente.tituloDetalles(e.borrador.clase)
                        PasoAsistente.LUGAR_Y_FECHA -> ReglasAsistente.tituloLugar(e.borrador.clase)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(top = 4.dp, bottom = 16.dp).semantics { heading() },
                )
                Errores(e.errores)
                when (e.paso) {
                    PasoAsistente.QUE_PASO -> PasoQuePaso(e.borrador.clase, e.editando, vm::clase)
                    PasoAsistente.FOTOS_Y_RASGOS -> PasoFotos(e, c, vm)
                    PasoAsistente.DETALLES -> PasoDetalles(e.borrador, c, vm)
                    PasoAsistente.LUGAR_Y_FECHA -> PasoLugar(e, vm, Modifier.weight(1f))
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun Errores(errores: List<ErrorReporte>) {
    if (errores.isEmpty()) return
    Surface(
        Modifier.fillMaxWidth().padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            errores.forEach {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icono(R.drawable.ic_warning, null, tinte = MaterialTheme.colorScheme.onErrorContainer, tamano = 18.dp)
                    Text(it.mensaje, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    }
}

// --- Paso 1 ---------------------------------------------------------------------------------
@Composable
private fun PasoQuePaso(clase: ClaseReporte?, editando: Boolean, alElegir: (ClaseReporte) -> Unit) {
    val es = LocalEstados.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (editando) {
            AvisoLinea(R.drawable.ic_info, "El tipo de reporte no se puede cambiar. Si te equivocaste, elimínalo y publica uno nuevo.")
        }
        val opciones = listOf(
            Triple(ClaseReporte.PERDIDA, "Perdí a mi mascota", "Marca dónde la viste por última vez y avisaremos a quien la vea."),
            Triple(ClaseReporte.HALLAZGO_CON_RESPONSABLE, "Encontré un animal", "Está conmigo y quiero ubicar a su familia."),
            Triple(ClaseReporte.AVISTAMIENTO, "Vi un animal en la calle", "No está conmigo. Solo marco la zona donde lo vi."),
        )
        opciones.forEach { (c, t, d) ->
            val (icono, color, fondo) = when (c) {
                ClaseReporte.PERDIDA -> Triple(R.drawable.ic_help_fill1, es.perdida, es.perdidaContenedor)
                ClaseReporte.HALLAZGO_CON_RESPONSABLE -> Triple(R.drawable.ic_home_fill1, es.hallazgo, es.hallazgoContenedor)
                ClaseReporte.AVISTAMIENTO -> Triple(R.drawable.ic_visibility_fill1, es.avistamiento, es.avistamientoContenedor)
            }
            val permitido = !editando || (clase == ClaseReporte.PERDIDA) == (c == ClaseReporte.PERDIDA)
            if (permitido) TarjetaOpcion(t, d, icono, color, fondo, clase == c, { alElegir(c) })
        }
    }
}

// --- Paso 2 ---------------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasoFotos(e: EstadoPublicar, c: Catalogos, vm: PublicarViewModel) {
    val b = e.borrador
    val contexto = LocalContext.current
    var uriCamara by rememberSaveable { mutableStateOf<String?>(null) }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ValidadorReporte.MAX_FOTOS)) { uris ->
        vm.agregarFotos(uris)
    }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) uriCamara?.let { vm.agregarFotos(listOf(Uri.parse(it))) }
    }
    var menu by remember { mutableStateOf(false) }

    if (e.editando) {
        Text("Las fotos no se pueden cambiar al editar.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            e.fotosRemotas.forEach { FotoRemota(it, "Foto del reporte", Modifier.size(96.dp).clip(RoundedCornerShape(12.dp))) }
        }
    } else {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            e.fotos.forEachIndexed { i, f ->
                Box(Modifier.size(104.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    val p = f.procesada
                    when {
                        p != null -> Image(p.miniatura.asImageBitmap(), "Foto ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        f.error -> Icono(R.drawable.ic_warning, "Foto con error", Modifier.align(Alignment.Center), tinte = MaterialTheme.colorScheme.error)
                        else -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.dp)
                    }
                    IconButton(onClick = { vm.quitarFoto(f.clave) }, modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp)) {
                        Box(Modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                            Icono(R.drawable.ic_close, "Quitar foto ${i + 1}", tinte = Color.White, tamano = 16.dp)
                        }
                    }
                }
            }
            if (e.fotos.size < ValidadorReporte.MAX_FOTOS) {
                Box {
                    Column(
                        Modifier.size(104.dp).clip(RoundedCornerShape(12.dp))
                            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { menu = true },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Icono(R.drawable.ic_add_a_photo, null, tinte = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(4.dp))
                        Text("Agregar", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Tomar foto") }, leadingIcon = { Icono(R.drawable.ic_photo_camera, null) }, onClick = {
                            menu = false
                            val dir = File(contexto.cacheDir, "camara").apply { mkdirs() }
                            val archivo = File(dir, "${UUID.randomUUID()}.jpg")
                            val uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.archivos", archivo)
                            uriCamara = uri.toString()
                            runCatching { camara.launch(uri) }
                        })
                        DropdownMenuItem(text = { Text("Elegir de la galería") }, leadingIcon = { Icono(R.drawable.ic_photo_library, null) }, onClick = {
                            menu = false
                            galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                    }
                }
            }
        }
        Text(
            if (b.clase == ClaseReporte.PERDIDA) "Hasta 3 fotos (opcional, pero ayuda mucho)." else "Al menos 1 foto, hasta 3.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
        )
        Sugerencia(e, c)
    }

    EtiquetaCampo("Especie")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        c.especies.forEach { esp -> ChipOpcion(esp.nombre, b.especieId == esp.id, { vm.especie(esp.id) }) }
    }

    EtiquetaCampo("Color principal")
    var todos by rememberSaveable { mutableStateOf(false) }
    val sugerido = e.sugerencias?.color?.id
    val visibles = if (todos) c.colores else c.colores.sortedByDescending { it.id == sugerido || it.id == b.colorId }.take(3)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        visibles.forEach { col ->
            ChipOpcion(col.nombre, b.colorId == col.id, { vm.color(col.id) })
        }
        if (!todos) ChipOpcion("Más colores", false, { todos = true })
    }

    EtiquetaCampo("Tamaño")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        c.tamanos.forEach { t -> ChipOpcion(t.nombre, b.tamanoId == t.id, { vm.tamano(t.id) }) }
    }
    c.tamano(b.tamanoId)?.let { t ->
        Text(if (b.especieId == Catalogos.GATO) t.rangoGato else t.rangoPerro, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    if (b.etiquetas.isNotEmpty()) {
        EtiquetaCampo("Rasgos de la foto")
        Text("Quita los que no correspondan.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            b.etiquetas.forEach { et ->
                androidx.compose.material3.InputChip(
                    selected = true, onClick = { vm.quitarEtiqueta(et.etiqueta) },
                    label = { Text(Textos.etiqueta(et.etiqueta)) },
                    trailingIcon = { Icono(R.drawable.ic_close, "Quitar ${et.etiqueta}", tamano = 18.dp) },
                    colors = androidx.compose.material3.InputChipDefaults.inputChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                        selectedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    shape = RoundedCornerShape(8.dp),
                )
            }
        }
    }
}

@Composable
private fun Sugerencia(e: EstadoPublicar, c: Catalogos) {
    val s = e.sugerencias
    if (!e.analizando && s == null) return
    Surface(Modifier.fillMaxWidth().padding(top = 16.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (e.analizando) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Analizando la foto en tu teléfono…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            } else if (s != null) {
                Icono(R.drawable.ic_info, null, tinte = MaterialTheme.colorScheme.onPrimaryContainer, tamano = 20.dp)
                val especie = c.especie(s.especieId)?.nombre?.lowercase()
                val color = s.color?.nombre?.lowercase()
                Text(
                    buildAnnotatedString {
                        if (especie == null && color == null) append("No reconocimos rasgos en la foto. Elige los datos abajo.")
                        else {
                            append("Sugerimos ")
                            listOfNotNull(especie, color).forEachIndexed { i, t ->
                                if (i > 0) append(" y ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(t) }
                            }
                            append(" según la foto. Revisa antes de seguir.")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

// --- Paso 3 ---------------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasoDetalles(b: BorradorReporte, c: Catalogos, vm: PublicarViewModel) {
    val es = LocalEstados.current
    if (b.clase == ClaseReporte.PERDIDA) {
        OutlinedTextField(
            b.nombreMascota, vm::nombre, label = { Text("Nombre de tu mascota") }, singleLine = true,
            supportingText = { Text("${b.nombreMascota.length} / ${ValidadorReporte.MAX_NOMBRE} · opcional") },
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TarjetaOpcion("Sí, está conmigo", "Te avisaremos si su familia lo reconoce y podrán hablar por chat.",
                R.drawable.ic_home_fill1, es.hallazgo, es.hallazgoContenedor,
                b.clase == ClaseReporte.HALLAZGO_CON_RESPONSABLE, { vm.clase(ClaseReporte.HALLAZGO_CON_RESPONSABLE) })
            TarjetaOpcion("No, solo lo vi", "Se publica como avistamiento. Tu identidad queda oculta.",
                R.drawable.ic_visibility_fill1, es.avistamiento, es.avistamientoContenedor,
                b.clase == ClaseReporte.AVISTAMIENTO, { vm.clase(ClaseReporte.AVISTAMIENTO) })
        }
    }

    EtiquetaCampo("Sexo")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Sexo.MACHO, Sexo.HEMBRA, Sexo.DESCONOCIDO).forEach { s -> ChipOpcion(Textos.sexo(s), b.sexo == s, { vm.sexo(s) }) }
    }

    EtiquetaCampo("Raza", opcional = true)
    var abierto by remember { mutableStateOf(false) }
    Box {
        BotonContorno(c.raza(b.razaId)?.nombre ?: "No sé / elegir raza", { abierto = true }, icono = R.drawable.ic_expand_more)
        DropdownMenu(abierto, { abierto = false }) {
            DropdownMenuItem(text = { Text("No sé") }, onClick = { vm.raza(null); abierto = false })
            c.razasDe(b.especieId).forEach { r ->
                DropdownMenuItem(text = { Text(r.nombre) }, onClick = { vm.raza(r.id); abierto = false })
            }
        }
    }
    Spacer(Modifier.height(24.dp))
    AvisoLinea(R.drawable.ic_schedule, "El reporte dura 30 días y puedes renovarlo.")
}

// --- Paso 4 ---------------------------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PasoLugar(e: EstadoPublicar, vm: PublicarViewModel, modifier: Modifier) {
    val b = e.borrador
    val centro = e.centroInicial ?: b.ubicacion ?: CatalogoRepositoryImpl.CENTRO_CIUDAD
    val mapa = rememberEstadoMapa(centro, 16.0)
    var verFecha by remember { mutableStateOf(false) }
    var verHora by remember { mutableStateOf(false) }
    val contexto = LocalContext.current
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) vm.ubicarUsuario()
    }
    val pedirPermiso = {
        permiso.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    LaunchedEffect(e.centroInicial) { e.centroInicial?.let { mapa.moverA(it, 16.5, animado = false) } }
    // Zona donde se puede dejar el pin: 3 km alrededor de quien publica (prueba QA).
    val zona = e.ubicacionUsuario?.takeIf { e.lugarEditable }?.let { AreaServicio(it, ValidadorReporte.RADIO_PUBLICACION_M) }

    Column(modifier) {
        when {
            zona != null -> {
                Text("Mueve el mapa hasta dejar el pin en el lugar, a menos de 3 km de donde estás. Los demás verán solo una zona de 250 m.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp))) {
                    MapaOsm(mapa, Modifier.fillMaxSize(), area = zona, limite = zona, miUbicacion = e.ubicacionUsuario, alMoverse = vm::lugar)
                    PinCentral()
                    Surface(
                        onClick = { e.ubicacionUsuario?.let { yo -> vm.lugar(yo); mapa.moverA(yo, 16.5) } },
                        shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 3.dp,
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icono(R.drawable.ic_my_location, null, tamano = 18.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Mi ubicación", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            e.editando -> {
                // Al editar sin poder mover el pin, se muestra el lugar actual y se pueden guardar los demás cambios.
                Text(
                    if (e.estadoUbicacion == EstadoUbicacionUsuario.LISTA)
                        "Estás a más de 3 km del lugar del reporte, así que no puedes moverlo. Puedes guardar los demás cambios."
                    else "Para mover el pin debes estar en San Fernando, a menos de 3 km del lugar. Puedes guardar los demás cambios.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp))) {
                    MapaOsm(mapa, Modifier.fillMaxSize(), bloqueado = true)
                    PinCentral()
                }
                if (e.estadoUbicacion == EstadoUbicacionUsuario.SIN_PERMISO) BotonTexto("Permitir ubicación", pedirPermiso)
            }
            else -> AvisoUbicacion(e.estadoUbicacion, pedirPermiso, { vm.ubicarUsuario(fresca = true) }, {
                contexto.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", contexto.packageName, null)))
            }, Modifier.fillMaxWidth().weight(1f))
        }

        EtiquetaCampo(if (b.clase == ClaseReporte.PERDIDA) "¿Cuándo se perdió?" else "¿Cuándo lo viste?")
        val fecha = b.fechaEvento ?: Instant.now()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BotonContorno(FormatoFecha.dia(fecha), { verFecha = true }, Modifier.weight(1f), icono = R.drawable.ic_calendar_today)
            BotonContorno(FormatoFecha.hora(fecha), { verHora = true }, Modifier.weight(1f), icono = R.drawable.ic_schedule)
        }
        e.fechaFoto?.takeIf { it != b.fechaEvento && !it.isAfter(Instant.now()) }?.let { f ->
            BotonTexto("Usar la fecha de la foto (${FormatoFecha.diaYHora(f)})", { vm.fecha(f) })
        }
    }

    if (verFecha) {
        val zona = FormatoFecha.ZONA
        val hoy = LocalDate.now(zona)
        val estado = rememberDatePickerState(
            initialSelectedDateMillis = fecha(b).atZone(zona).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate() <= hoy
            },
        )
        DatePickerDialog(
            onDismissRequest = { verFecha = false },
            confirmButton = {
                BotonTexto("Aceptar", {
                    estado.selectedDateMillis?.let { ms ->
                        val dia = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        val hora = fecha(b).atZone(zona).toLocalTime()
                        vm.fecha(limitar(dia.atTime(hora).atZone(zona).toInstant()))
                    }
                    verFecha = false
                })
            },
            dismissButton = { BotonTexto("Cancelar", { verFecha = false }) },
        ) { DatePicker(estado) }
    }
    if (verHora) {
        val zona = FormatoFecha.ZONA
        val actual = fecha(b).atZone(zona)
        val estado = rememberTimePickerState(actual.hour, actual.minute, is24Hour = true)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { verHora = false },
            title = { Text("Hora") },
            text = { TimePicker(estado) },
            confirmButton = {
                BotonTexto("Aceptar", {
                    vm.fecha(limitar(actual.toLocalDate().atTime(LocalTime.of(estado.hour, estado.minute)).atZone(zona).toInstant()))
                    verHora = false
                })
            },
            dismissButton = { BotonTexto("Cancelar", { verHora = false }) },
        )
    }
}

private fun fecha(b: BorradorReporte) = b.fechaEvento ?: Instant.now()
private fun limitar(f: Instant) = if (f.isAfter(Instant.now())) Instant.now() else f

// --- 07 · Antes de publicar -------------------------------------------------------------------
@Composable
private fun AntesDePublicar(e: EstadoPublicar, modifier: Modifier) {
    val lista = e.parecidos.orEmpty()
    val p = lista.firstOrNull() ?: return
    val r = p.reporte
    val foto = e.fotos.firstOrNull()?.procesada
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Se parece a ${r.nombreMascota ?: Textos.titulo(r).lowercase()}", style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        Text("Reportada como perdida ${Textos.distancia(p.distanciaM)}, el ${FormatoFecha.dia(r.fechaEvento)}.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    if (foto != null) Image(foto.miniatura.asImageBitmap(), "Tu foto", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Text("Tu foto", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            Column(Modifier.weight(1f)) {
                FotoRemota(r.fotos.firstOrNull(), "Foto de ${Textos.titulo(r)}", Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(12.dp)))
                Text("${r.nombreMascota ?: "Perdida"} · ${FormatoFecha.dia(r.fechaEvento)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(buildAnnotatedString {
                    withStyle(MaterialTheme.typography.headlineLarge.toSpanStyle().copy(color = MaterialTheme.colorScheme.primary)) { append("${Math.round(p.puntaje)}") }
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append(" %") }
                }, modifier = Modifier.semantics { contentDescription = "${Math.round(p.puntaje)} por ciento de parecido" })
                Text(explicacion(e.borrador, r), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (lista.size > 1) {
            Text("Y ${lista.size - 1} ${if (lista.size == 2) "reporte más" else "reportes más"} con parecido. Si publicas, sus dueños recibirán un aviso.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AvisoLinea(R.drawable.ic_shield, "Su familia verá tu reporte, pero no tu nombre ni tu ubicación exacta hasta que aceptes hablar por chat.")
    }
}

private fun explicacion(b: BorradorReporte, r: cl.entrepatitas.app.domain.modelo.Reporte): String {
    val iguales = buildList {
        if (b.colorId == r.colorId) add("color")
        if (b.tamanoId == r.tamanoId) add("tamaño")
    }
    val base = when (iguales.size) {
        2 -> "Mismo color y tamaño."
        1 -> "Mismo ${iguales[0]}."
        else -> "Rasgos parecidos."
    }
    val comunes = b.etiquetas.map { it.etiqueta }.toSet().intersect(r.etiquetas.toSet()).size
    return if (r.etiquetas.isNotEmpty()) "$base Coinciden $comunes de ${r.etiquetas.size} rasgos de la foto." else base
}

/** Pin fijo en el centro del mapa: el lugar es el centro del encuadre. */
@Composable
private fun BoxScope.PinCentral() {
    Icono(R.drawable.ic_location_on_fill1, "Lugar marcado", Modifier.align(Alignment.Center).offset(y = (-18).dp),
        tinte = LocalEstados.current.perdida, tamano = 40.dp)
}

/** Lo que se muestra en lugar del mapa mientras no se tenga la ubicación de quien publica. */
@Composable
private fun AvisoUbicacion(
    estado: EstadoUbicacionUsuario,
    alPermitir: () -> Unit,
    alReintentar: () -> Unit,
    alAbrirAjustes: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (estado == EstadoUbicacionUsuario.BUSCANDO) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text("Buscando tu ubicación…", style = MaterialTheme.typography.titleMedium)
            return@Column
        }
        val (titulo, texto) = when (estado) {
            EstadoUbicacionUsuario.SIN_PERMISO -> "Necesitamos tu ubicación" to
                "Para que los reportes sean confiables, solo puedes marcar lugares a menos de 3 km de donde estás. Nadie más verá tu ubicación."
            EstadoUbicacionUsuario.FUERA_DE_LA_CIUDAD -> "Estás fuera de San Fernando" to
                "EntrePatitas funciona en San Fernando: solo puedes publicar desde la ciudad o sus alrededores (10 km desde la Plaza de Armas)."
            else -> "No pudimos obtener tu ubicación" to "Revisa que la ubicación del teléfono esté activada e intenta de nuevo."
        }
        Icono(R.drawable.ic_location_on_fill1, null, tinte = MaterialTheme.colorScheme.primary, tamano = 40.dp)
        Spacer(Modifier.height(12.dp))
        Text(titulo, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        if (estado == EstadoUbicacionUsuario.SIN_PERMISO) {
            BotonPrincipal("Permitir ubicación", alPermitir, Modifier.fillMaxWidth())
            BotonTexto("Abrir ajustes del teléfono", alAbrirAjustes, Modifier.fillMaxWidth())
        } else {
            BotonContorno("Intentar de nuevo", alReintentar, Modifier.fillMaxWidth(), icono = R.drawable.ic_my_location)
        }
    }
}
