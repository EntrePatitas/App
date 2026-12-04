// EntrePatitas — tema Material 3 del rediseño (Nuevo diseño/02 Sistema de diseño/Tema.kt).
package cl.entrepatitas.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cl.entrepatitas.app.R

/** Amarillo afiche de la identidad «Umbral». */
val AmarilloAfiche = Color(0xFFFFCB2E)
/** Tinta de la identidad «Umbral». */
val Tinta = Color(0xFF1F2A6B)

private val Claro = lightColorScheme(
    primary = Color(0xFF1F2A6B), onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE3F7), onPrimaryContainer = Color(0xFF141A3D),
    secondary = Color(0xFF1F2A6B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFCB2E), onSecondaryContainer = Color(0xFF1D1A08),
    background = Color(0xFFF8F9FC), onBackground = Color(0xFF161A33),
    surface = Color(0xFFF8F9FC), surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F3F9),
    surfaceContainer = Color(0xFFEBEEF6), surfaceContainerHigh = Color(0xFFE4E7F1), surfaceContainerHighest = Color(0xFFDDE1EC),
    surfaceVariant = Color(0xFFE4E7F1),
    onSurface = Color(0xFF161A33), onSurfaceVariant = Color(0xFF464B66),
    outline = Color(0xFF737896), outlineVariant = Color(0xFFC6CADB),
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    inverseSurface = Color(0xFF2F3142), inverseOnSurface = Color(0xFFF1F0F7), inversePrimary = Color(0xFFBAC3FF),
    scrim = Color(0xFF161A33),
)

private val Oscuro = darkColorScheme(
    primary = Color(0xFFBAC3FF), onPrimary = Color(0xFF17205A),
    primaryContainer = Color(0xFF2F3A7C), onPrimaryContainer = Color(0xFFDEE1FF),
    secondary = Color(0xFFBAC3FF), onSecondary = Color(0xFF17205A),
    secondaryContainer = Color(0xFFFFCB2E), onSecondaryContainer = Color(0xFF1D1A08),
    background = Color(0xFF12141C), onBackground = Color(0xFFE3E4EE),
    surface = Color(0xFF12141C), surfaceContainerLowest = Color(0xFF0D0F16), surfaceContainerLow = Color(0xFF1A1C25),
    surfaceContainer = Color(0xFF1E2029), surfaceContainerHigh = Color(0xFF282A34), surfaceContainerHighest = Color(0xFF33353F),
    surfaceVariant = Color(0xFF282A34),
    onSurface = Color(0xFFE3E4EE), onSurfaceVariant = Color(0xFFC5C6D6),
    outline = Color(0xFF8F90A0), outlineVariant = Color(0xFF454655),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE3E4EE), inverseOnSurface = Color(0xFF2F3142), inversePrimary = Color(0xFF1F2A6B),
    scrim = Color.Black,
)

/** Estados del reporte. Siempre acompañados de ícono y texto: el color nunca va solo. */
@Immutable
data class Estados(
    val perdida: Color, val perdidaContenedor: Color,
    val hallazgo: Color, val hallazgoContenedor: Color,
    val avistamiento: Color, val avistamientoContenedor: Color,
    /** Trazo del círculo de búsqueda en el mapa. */
    val tintaMapa: Color,
    val esOscuro: Boolean,
)
private val EstadosClaro = Estados(
    Color(0xFFB83220), Color(0xFFFBE3DD), Color(0xFF0A7350), Color(0xFFD5EFE3), Color(0xFF5A45B8), Color(0xFFE7E2F8),
    Color(0xFF1F2A6B), false,
)
private val EstadosOscuro = Estados(
    Color(0xFFFF8A75), Color(0xFF4A1D15), Color(0xFF5AD3A6), Color(0xFF0F3A2C), Color(0xFFC2B5FF), Color(0xFF2E2659),
    Color(0xFFFFCB2E), true,
)
val LocalEstados = staticCompositionLocalOf { EstadosClaro }

val Archivo = FontFamily(Font(R.font.archivo_700, FontWeight.Bold), Font(R.font.archivo_800, FontWeight.ExtraBold))
val Atkinson = FontFamily(Font(R.font.atkinson_400, FontWeight.Normal), Font(R.font.atkinson_700, FontWeight.Bold))

private fun estilo(f: FontFamily, w: FontWeight, size: Int, lh: Int) =
    TextStyle(fontFamily = f, fontWeight = w, fontSize = size.sp, lineHeight = lh.sp)

val Tipografia = Typography(
    displaySmall = estilo(Archivo, FontWeight.ExtraBold, 36, 44),
    headlineLarge = estilo(Archivo, FontWeight.ExtraBold, 28, 36),
    headlineMedium = estilo(Archivo, FontWeight.ExtraBold, 26, 34),
    headlineSmall = estilo(Archivo, FontWeight.ExtraBold, 24, 32),
    titleLarge = estilo(Archivo, FontWeight.Bold, 22, 28),
    titleMedium = estilo(Archivo, FontWeight.Bold, 16, 24),
    titleSmall = estilo(Archivo, FontWeight.Bold, 14, 20),
    bodyLarge = estilo(Atkinson, FontWeight.Normal, 16, 24),
    bodyMedium = estilo(Atkinson, FontWeight.Normal, 14, 20),
    bodySmall = estilo(Atkinson, FontWeight.Normal, 12, 16),
    labelLarge = estilo(Atkinson, FontWeight.Bold, 16, 24),   // botones: 16 por uso en la calle
    labelMedium = estilo(Atkinson, FontWeight.Bold, 14, 20),
    labelSmall = estilo(Atkinson, FontWeight.Bold, 12, 16),
)

val Formas = Shapes(
    extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun EntrePatitasTheme(oscuro: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalEstados provides if (oscuro) EstadosOscuro else EstadosClaro) {
        MaterialTheme(colorScheme = if (oscuro) Oscuro else Claro, typography = Tipografia, shapes = Formas, content = content)
    }
}
// Áreas táctiles: Compose aplica minimumInteractiveComponentSize (48 dp) a IconButton, Chip, Checkbox y RadioButton.
// Botones de texto y elementos propios: Modifier.heightIn(min = 48.dp) o .minimumInteractiveComponentSize().
