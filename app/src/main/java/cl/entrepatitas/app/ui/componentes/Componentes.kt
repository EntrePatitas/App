package cl.entrepatitas.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cl.entrepatitas.app.R
import cl.entrepatitas.app.data.remoto.ClienteSupabase
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.EstadoReporte
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.ui.theme.AmarilloAfiche
import cl.entrepatitas.app.ui.theme.LocalEstados
import cl.entrepatitas.app.ui.theme.Tinta
import coil3.compose.SubcomposeAsyncImage

// Componentes compartidos. Material Design 3 con la identidad «Umbral» (tinta y afiche):
// una sola forma de botón (píldora), radios 8/12/16/28 y áreas táctiles de 48 dp.

@Composable
fun Icono(@DrawableRes id: Int, descripcion: String?, modifier: Modifier = Modifier, tinte: Color = Color.Unspecified, tamano: Dp = 24.dp) {
    Icon(
        painter = painterResource(id),
        contentDescription = descripcion,
        modifier = modifier.size(tamano),
        tint = if (tinte == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else tinte,
    )
}

// -----------------------------------------------------------------------------
// Símbolo «Umbral»: silueta de un perro cuyo espacio entre las patas forma una casa.
// -----------------------------------------------------------------------------
private const val TRAZO_PERRO = "M12,91Q10 91 10,89L10,19.2Q10 17 11.91,18.09L21.4,23.51Q24 25 24,28L24,38Q24 41 27,41L46,41Q49 41 49,38L49,10.4Q49 8 50.75,9.64L63.54,21.63Q65 23 67,23L77,23Q82 23 85.5,26.5L86.88,27.88Q89 30 89,33L89,38Q89 42 85.84,44.46L83.16,46.54Q80 49 80,53L80,89Q80 91 78,91L60,91Q59 91 59,90L59,72.8Q59 72 58.42,71.44L45.86,59.33Q45 58.5 44.14,59.33L31.58,71.44Q31 72 31,72.8L31,90Q31 91 30,91ZM70 29.5a3.3 3.3 0 1 0 .01 0Z"
private const val TRAZO_CASA = "M31.2,91Q31 91 31,90.8L31,72.6Q31 72 31.43,71.58L44.28,59.19Q45 58.5 45.72,59.19L58.57,71.58Q59 72 59,72.6L59,90.8Q59 91 58.8,91Z"

@Composable
fun SimboloUmbral(modifier: Modifier = Modifier, tinta: Color = Tinta, casa: Color = Color.White) {
    val perro = remember { PathParser().parsePathString(TRAZO_PERRO).toPath().apply { fillType = PathFillType.EvenOdd } }
    val hogar = remember { PathParser().parsePathString(TRAZO_CASA).toPath() }
    Canvas(modifier.semantics { }) {
        val escala = size.minDimension / 100f
        drawContext.transform.scale(escala, escala, pivot = androidx.compose.ui.geometry.Offset.Zero)
        drawPath(perro, tinta)
        drawPath(hogar, casa)
    }
}

// -----------------------------------------------------------------------------
// Barras y botones
// -----------------------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarraSuperior(
    titulo: String,
    alVolver: (() -> Unit)? = null,
    iconoVolver: Int = R.drawable.ic_arrow_back,
    descripcionVolver: String = "Volver",
    acciones: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            Text(titulo, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() })
        },
        navigationIcon = {
            if (alVolver != null) {
                IconButton(onClick = alVolver) { Icono(iconoVolver, descripcionVolver) }
            }
        },
        actions = acciones,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
fun BotonPrincipal(
    texto: String,
    alPresionar: () -> Unit,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true,
    cargando: Boolean = false,
    @DrawableRes icono: Int? = null,
    grande: Boolean = false,
    colores: androidx.compose.material3.ButtonColors = ButtonDefaults.buttonColors(),
) {
    Button(
        onClick = alPresionar,
        enabled = habilitado && !cargando,
        modifier = modifier.heightIn(min = if (grande) 56.dp else 48.dp),
        shape = CircleShape,
        colors = colores,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    ) {
        if (cargando) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(12.dp))
        } else if (icono != null) {
            Icono(icono, null, tamano = 20.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(texto, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun BotonContorno(
    texto: String,
    alPresionar: () -> Unit,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true,
    @DrawableRes icono: Int? = null,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    OutlinedButton(
        onClick = alPresionar,
        enabled = habilitado,
        modifier = modifier.heightIn(min = 48.dp),
        shape = CircleShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    ) {
        if (icono != null) {
            Icono(icono, null, tamano = 20.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(texto, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun BotonTexto(texto: String, alPresionar: () -> Unit, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, habilitado: Boolean = true) {
    TextButton(onClick = alPresionar, modifier = modifier.heightIn(min = 48.dp), enabled = habilitado,
        colors = ButtonDefaults.textButtonColors(contentColor = color)) {
        Text(texto, style = MaterialTheme.typography.labelLarge)
    }
}

/** Chip de filtro M3: 32 dp visibles dentro de 48 dp táctiles; seleccionado con ✓. */
@Composable
fun ChipOpcion(texto: String, seleccionado: Boolean, alPresionar: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icono: Int? = null) {
    FilterChip(
        selected = seleccionado,
        onClick = alPresionar,
        label = { Text(texto, style = MaterialTheme.typography.labelMedium) },
        modifier = modifier,
        leadingIcon = when {
            seleccionado -> ({ Icono(R.drawable.ic_check, null, tamano = 18.dp) })
            icono != null -> ({ Icono(icono, null, tamano = 18.dp) })
            else -> null
        },
        shape = RoundedCornerShape(8.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = seleccionado,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = Color.Transparent,
        ),
    )
}

// -----------------------------------------------------------------------------
// Etiqueta de estado del reporte: color + ícono + texto (el color nunca va solo).
// -----------------------------------------------------------------------------
@Composable
fun EtiquetaEstado(reporte: Reporte, modifier: Modifier = Modifier) {
    val e = LocalEstados.current
    val (icono, color, fondo) = when {
        reporte.estado == EstadoReporte.REENCONTRADO ->
            Triple(R.drawable.ic_check, MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.surfaceContainerHighest)
        reporte.estado == EstadoReporte.CADUCADO -> Triple(R.drawable.ic_schedule, MaterialTheme.colorScheme.onSurfaceVariant, Color.Transparent)
        reporte.estado == EstadoReporte.OCULTO -> Triple(R.drawable.ic_visibility_off, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer)
        reporte.clase == ClaseReporte.PERDIDA -> Triple(R.drawable.ic_help_fill1, e.perdida, e.perdidaContenedor)
        reporte.clase == ClaseReporte.HALLAZGO_CON_RESPONSABLE -> Triple(R.drawable.ic_home_fill1, e.hallazgo, e.hallazgoContenedor)
        else -> Triple(R.drawable.ic_visibility_fill1, e.avistamiento, e.avistamientoContenedor)
    }
    EtiquetaBase(Textos.etiquetaEstado(reporte), icono, color, fondo, modifier,
        borde = reporte.estado == EstadoReporte.CADUCADO)
}

@Composable
fun EtiquetaBase(texto: String, @DrawableRes icono: Int?, color: Color, fondo: Color, modifier: Modifier = Modifier, borde: Boolean = false) {
    Row(
        modifier
            .height(24.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(fondo)
            .then(if (borde) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)) else Modifier)
            .padding(start = 6.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icono != null) Icono(icono, null, tinte = color, tamano = 14.dp)
        Text(texto, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

// -----------------------------------------------------------------------------
// Fotos del bucket privado (se descargan con la sesión; ver ImagenesConSesion)
// -----------------------------------------------------------------------------
@Composable
fun FotoRemota(ruta: String?, descripcion: String?, modifier: Modifier = Modifier, escala: ContentScale = ContentScale.Crop) {
    val fondo = MaterialTheme.colorScheme.surfaceContainerHigh
    if (ruta == null) {
        Box(modifier.background(fondo), contentAlignment = Alignment.Center) {
            Icono(R.drawable.ic_pets, descripcion, tinte = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    SubcomposeAsyncImage(
        model = ClienteSupabase.urlFoto(ruta),
        contentDescription = descripcion,
        contentScale = escala,
        modifier = modifier.background(fondo),
        loading = { Box(Modifier.fillMaxSize().background(fondo)) },
        error = {
            Box(Modifier.fillMaxSize().background(fondo), contentAlignment = Alignment.Center) {
                Icono(R.drawable.ic_pets, null, tinte = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

@Composable
fun Miniatura(ruta: String?, descripcion: String?, tamano: Dp = 56.dp, modifier: Modifier = Modifier) {
    FotoRemota(ruta, descripcion, modifier.size(tamano).clip(RoundedCornerShape(12.dp)))
}

@Composable
fun Avatar(nombre: String, modifier: Modifier = Modifier, tamano: Dp = 56.dp) {
    Box(
        modifier.size(tamano).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(Textos.iniciales(nombre), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

// -----------------------------------------------------------------------------
// Bloques de contenido
// -----------------------------------------------------------------------------
/** Aviso de una línea con ícono (privacidad, ayudas). */
@Composable
fun AvisoLinea(@DrawableRes icono: Int, texto: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icono(icono, null, tinte = color, tamano = 18.dp, modifier = Modifier.padding(top = 1.dp))
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** Aviso destacado dentro de una tarjeta tonal. */
@Composable
fun TarjetaAviso(@DrawableRes icono: Int, texto: String, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icono(icono, null, tinte = MaterialTheme.colorScheme.onSurfaceVariant, tamano = 20.dp)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Fila de dato con ícono, etiqueta y valor (tarjeta de datos del reporte). */
@Composable
fun FilaDato(@DrawableRes icono: Int, etiqueta: String, valor: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icono(icono, null, tinte = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(etiqueta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valor, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun TituloSeccion(texto: String, modifier: Modifier = Modifier) {
    Text(texto, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() })
}

@Composable
fun Cargando(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun EstadoVacio(
    @DrawableRes icono: Int,
    titulo: String,
    texto: String,
    modifier: Modifier = Modifier,
    accion: String? = null,
    alAccionar: () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icono(icono, null, tinte = MaterialTheme.colorScheme.onSurfaceVariant, tamano = 28.dp)
        }
        Text(titulo, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (accion != null) BotonContorno(accion, alAccionar)
    }
}

@Composable
fun ErrorConReintento(mensaje: String, alReintentar: () -> Unit, modifier: Modifier = Modifier) {
    EstadoVacio(R.drawable.ic_warning, "No pudimos cargar", mensaje, modifier, accion = "Reintentar", alAccionar = alReintentar)
}

/** Progreso del asistente: segmentos llenos hasta el paso actual. */
@Composable
fun ProgresoPasos(actual: Int, total: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp).height(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { i ->
            Box(
                Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(2.dp))
                    .background(if (i < actual) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer),
            )
        }
    }
}

/** Opción seleccionable en tarjeta (asistente): una sola elegida, con radio o chevron. */
@Composable
fun TarjetaOpcion(
    titulo: String,
    texto: String,
    @DrawableRes icono: Int,
    colorIcono: Color,
    fondoIcono: Color,
    seleccionada: Boolean,
    alPresionar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borde = if (seleccionada) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Surface(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = alPresionar),
        shape = RoundedCornerShape(12.dp),
        color = if (seleccionada) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(if (seleccionada) 2.dp else 1.dp, borde),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(fondoIcono), contentAlignment = Alignment.Center) {
                Icono(icono, null, tinte = colorIcono, tamano = 22.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(titulo, style = MaterialTheme.typography.titleMedium)
                Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icono(
                if (seleccionada) R.drawable.ic_check_circle_fill1 else R.drawable.ic_chevron_right,
                null,
                tinte = if (seleccionada) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Contenedor de tarjeta tonal (sin sombra en reposo). */
@Composable
fun Tarjeta(modifier: Modifier = Modifier, contenido: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        contenido()
    }
}

/** Texto de etiqueta para formularios. */
@Composable
fun EtiquetaCampo(texto: String, modifier: Modifier = Modifier, opcional: Boolean = false) {
    Row(modifier.padding(top = 16.dp, bottom = 4.dp)) {
        Text(texto, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        if (opcional) Text("  (opcional)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


/**
 * Ejecuta [accion] cada vez que la pantalla vuelve a primer plano (al regresar de otra
 * pantalla, cambiar de pestaña o reabrir la app), pero no la primera vez: la carga
 * inicial ya la hace el ViewModel.
 */
@Composable
fun AlVolver(accion: () -> Unit) {
    var primera by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(true) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        if (primera) primera = false else accion()
        onPauseOrDispose { }
    }
}
