package cl.entrepatitas.app.ui.mapa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cl.entrepatitas.app.R
import cl.entrepatitas.app.domain.modelo.AreaServicio
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.ui.theme.Estados
import cl.entrepatitas.app.ui.theme.LocalEstados
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polygon

/** Radio de la zona aproximada que se muestra en lugar del punto exacto (RNF-02). */
const val RADIO_ZONA_M = 250.0

/** Permite mover la cámara del mapa desde la pantalla (por ejemplo, «Mi ubicación»). */
@Stable
class EstadoMapa(centroInicial: Coordenada, zoomInicial: Double) {
    var centro by mutableStateOf(centroInicial)
        internal set
    var zoom by mutableStateOf(zoomInicial)
        internal set
    internal var vista: MapView? = null

    fun moverA(destino: Coordenada, nuevoZoom: Double? = null, animado: Boolean = true) {
        val mapa = vista
        if (mapa == null) {
            centro = destino
            nuevoZoom?.let { zoom = it }
            return
        }
        val punto = GeoPoint(destino.lat, destino.lng)
        if (animado) mapa.controller.animateTo(punto, nuevoZoom ?: mapa.zoomLevelDouble, 500L)
        else {
            nuevoZoom?.let { mapa.controller.setZoom(it) }
            mapa.controller.setCenter(punto)
        }
    }

    /** Zoom adecuado para que el círculo de búsqueda quepa en pantalla. */
    fun zoomParaRadio(radioKm: Int): Double = when {
        radioKm <= 1 -> 15.0
        radioKm <= 2 -> 14.0
        radioKm <= 5 -> 12.7
        radioKm <= 10 -> 11.7
        else -> 10.5
    }
}

@Composable
fun rememberEstadoMapa(centro: Coordenada, zoom: Double = 14.0) = remember { EstadoMapa(centro, zoom) }

/**
 * Mapa de OpenStreetMap con osmdroid. Muestra los reportes activos como zonas
 * aproximadas de 250 m y un marcador que distingue el tipo por forma, ícono y color.
 */
@Composable
fun MapaOsm(
    estado: EstadoMapa,
    modifier: Modifier = Modifier,
    reportes: List<Reporte> = emptyList(),
    seleccionado: String? = null,
    centroBusqueda: Coordenada? = null,
    radioBusquedaM: Int? = null,
    miUbicacion: Coordenada? = null,
    area: AreaServicio? = null,
    /** Si se indica, el mapa no deja salir de este círculo (el centro queda dentro). */
    limite: AreaServicio? = null,
    /** Mapa solo de consulta: no responde a gestos. */
    bloqueado: Boolean = false,
    alSeleccionar: (Reporte) -> Unit = {},
    alTocarMapa: () -> Unit = {},
    alMoverse: (Coordenada) -> Unit = {},
) {
    val contexto = LocalContext.current
    val estados = LocalEstados.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val alSeleccionarActual by rememberUpdatedState(alSeleccionar)
    val alTocarActual by rememberUpdatedState(alTocarMapa)
    val alMoverseActual by rememberUpdatedState(alMoverse)
    val iconos = remember(estados) { IconosMapa(contexto, estados) }

    val mapa = remember {
        MapView(contexto).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 9.0
            maxZoomLevel = 19.0
            isVerticalMapRepetitionEnabled = false
            isHorizontalMapRepetitionEnabled = false
            setScrollableAreaLimitLatitude(-33.6, -35.9, 0)
            setScrollableAreaLimitLongitude(-72.2, -69.6, 0)
            controller.setZoom(estado.zoom)
            controller.setCenter(GeoPoint(estado.centro.lat, estado.centro.lng))
            addMapListener(object : MapListener {
                override fun onScroll(event: ScrollEvent?): Boolean { notificar(); return false }
                override fun onZoom(event: ZoomEvent?): Boolean { notificar(); return false }
                private fun notificar() {
                    val c = mapCenter
                    estado.centro = Coordenada(c.latitude, c.longitude)
                    estado.zoom = zoomLevelDouble
                    alMoverseActual(estado.centro)
                }
            })
        }
    }

    LaunchedEffect(limite) {
        val l = limite ?: return@LaunchedEffect
        val dLat = l.radioM / 111_320.0
        val dLng = l.radioM / (111_320.0 * kotlin.math.cos(Math.toRadians(l.centro.lat)))
        mapa.setScrollableAreaLimitLatitude(l.centro.lat + dLat, l.centro.lat - dLat, 0)
        mapa.setScrollableAreaLimitLongitude(l.centro.lng - dLng, l.centro.lng + dLng, 0)
        mapa.minZoomLevel = when {
            l.radioM <= 3_000 -> 13.0
            l.radioM <= 10_000 -> 11.0
            else -> 9.0
        }
    }

    DisposableEffect(ciclo, mapa) {
        estado.vista = mapa
        val observador = LifecycleEventObserver { _, evento ->
            when (evento) {
                Lifecycle.Event.ON_RESUME -> mapa.onResume()
                Lifecycle.Event.ON_PAUSE -> mapa.onPause()
                else -> Unit
            }
        }
        ciclo.addObserver(observador)
        if (ciclo.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapa.onResume()
        onDispose {
            ciclo.removeObserver(observador)
            mapa.onPause()
            mapa.onDetach()
            if (estado.vista === mapa) estado.vista = null
        }
    }

    Box(modifier) {
        AndroidView(
            factory = { mapa },
            update = { vista ->
                vista.setOnTouchListener(if (bloqueado) android.view.View.OnTouchListener { _, _ -> true } else null)
                // Tema oscuro adaptado (no invertido sin más): tonos azulados y contraste reducido.
                vista.overlayManager.tilesOverlay.setColorFilter(if (estados.esOscuro) FILTRO_OSCURO else null)
                vista.overlays.clear()
                vista.overlays += CapturaToques { alTocarActual() }

                area?.let {
                    vista.overlays += Polygon(vista).apply {
                        points = Polygon.pointsAsCircle(GeoPoint(it.centro.lat, it.centro.lng), it.radioM.toDouble())
                        fillPaint.color = android.graphics.Color.TRANSPARENT
                        outlinePaint.color = estados.tintaMapa.copy(alpha = 0.55f).toArgb()
                        outlinePaint.strokeWidth = vista.resources.displayMetrics.density * 2
                        outlinePaint.pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
                        setOnClickListener { _, _, _ -> false }
                        infoWindow = null
                    }
                }

                if (centroBusqueda != null && radioBusquedaM != null) {
                    vista.overlays += Polygon(vista).apply {
                        points = Polygon.pointsAsCircle(GeoPoint(centroBusqueda.lat, centroBusqueda.lng), radioBusquedaM.toDouble())
                        fillPaint.color = estados.tintaMapa.copy(alpha = 0.04f).toArgb()
                        outlinePaint.color = estados.tintaMapa.copy(alpha = 0.85f).toArgb()
                        outlinePaint.strokeWidth = vista.resources.displayMetrics.density * 2
                        outlinePaint.pathEffect = DashPathEffect(floatArrayOf(6f, 10f), 0f)
                        outlinePaint.strokeCap = Paint.Cap.ROUND
                        setOnClickListener { _, _, _ -> false }
                        infoWindow = null
                    }
                }

                reportes.forEach { r ->
                    val color = colorDe(r, estados)
                    val punto = GeoPoint(r.ubicacionAprox.lat, r.ubicacionAprox.lng)
                    vista.overlays += Polygon(vista).apply {
                        points = Polygon.pointsAsCircle(punto, RADIO_ZONA_M)
                        fillPaint.color = color.copy(alpha = if (r.id == seleccionado) 0.22f else 0.12f).toArgb()
                        outlinePaint.color = color.copy(alpha = 0.7f).toArgb()
                        outlinePaint.strokeWidth = vista.resources.displayMetrics.density * 1.5f
                        if (r.clase == ClaseReporte.AVISTAMIENTO) outlinePaint.pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
                        setOnClickListener { _, _, _ -> alSeleccionarActual(r); true }
                        infoWindow = null
                    }
                    vista.overlays += Marker(vista).apply {
                        position = punto
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = iconos.para(r.clase, r.id == seleccionado)
                        title = null
                        infoWindow = null
                        contentDescription(this, r)
                        setOnMarkerClickListener { _, _ -> alSeleccionarActual(r); true }
                    }
                }

                miUbicacion?.let { yo ->
                    vista.overlays += Marker(vista).apply {
                        position = GeoPoint(yo.lat, yo.lng)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = iconos.miUbicacion
                        infoWindow = null
                        setOnMarkerClickListener { _, _ -> true }
                    }
                }
                vista.invalidate()
            },
        )

        // Atribución visible de OpenStreetMap (requisito de su licencia ODbL).
        Text(
            "© OpenStreetMap",
            fontSize = 10.sp,
            color = if (estados.esOscuro) Color(0xFF9BA1B8) else Color(0xFF5E5A52),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (estados.esOscuro) Color(0xD9171A24) else Color(0xD9F2F0EB))
                .padding(horizontal = 4.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
        )
    }
}

private fun contentDescription(marker: Marker, r: Reporte) {
    marker.title = when (r.clase) {
        ClaseReporte.PERDIDA -> "Mascota perdida"
        ClaseReporte.HALLAZGO_CON_RESPONSABLE -> "Animal encontrado"
        ClaseReporte.AVISTAMIENTO -> "Avistamiento"
    }
}

private fun colorDe(r: Reporte, e: Estados): Color = when (r.clase) {
    ClaseReporte.PERDIDA -> e.perdida
    ClaseReporte.HALLAZGO_CON_RESPONSABLE -> e.hallazgo
    ClaseReporte.AVISTAMIENTO -> e.avistamiento
}

/** Captura los toques sobre el mapa vacío (por ejemplo, para cerrar la hoja inferior). */
private class CapturaToques(private val alTocar: () -> Unit) : Overlay() {
    override fun onSingleTapConfirmed(e: MotionEvent?, mapView: MapView?): Boolean {
        alTocar()
        return false
    }
}

/** Matriz de color para el mapa oscuro: invierte la luminosidad y tiñe hacia azul tinta. */
private val FILTRO_OSCURO = ColorMatrixColorFilter(
    ColorMatrix().apply {
        val invertir = ColorMatrix(floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ))
        val saturacion = ColorMatrix().apply { setSaturation(0.25f) }
        val tinte = ColorMatrix(floatArrayOf(
            0.78f, 0f, 0f, 0f, 4f,
            0f, 0.80f, 0f, 0f, 8f,
            0f, 0f, 0.92f, 0f, 22f,
            0f, 0f, 0f, 1f, 0f,
        ))
        set(saturacion)
        postConcat(invertir)
        postConcat(tinte)
    },
)

/** Íconos de los marcadores, dibujados una vez por tema. */
private class IconosMapa(private val contexto: Context, private val e: Estados) {
    private val densidad = contexto.resources.displayMetrics.density
    private val cache = mutableMapOf<Pair<ClaseReporte, Boolean>, Drawable>()

    fun para(clase: ClaseReporte, grande: Boolean): Drawable = cache.getOrPut(clase to grande) { dibujar(clase, grande) }

    val miUbicacion: Drawable by lazy {
        val lado = (22 * densidad).toInt()
        val bmp = createBitmap(lado, lado)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = android.graphics.Color.WHITE
        c.drawCircle(lado / 2f, lado / 2f, lado / 2f, p)
        p.color = 0xFF2F6FED.toInt()
        c.drawCircle(lado / 2f, lado / 2f, lado / 2f - 3 * densidad, p)
        BitmapDrawable(contexto.resources, bmp)
    }

    private fun dibujar(clase: ClaseReporte, grande: Boolean): Drawable {
        val dp = if (grande) 52 else 42
        val lado = (dp * densidad).toInt()
        val bmp: Bitmap = createBitmap(lado, lado)
        val c = Canvas(bmp)
        val centro = lado / 2f
        val color = when (clase) {
            ClaseReporte.PERDIDA -> e.perdida
            ClaseReporte.HALLAZGO_CON_RESPONSABLE -> e.hallazgo
            ClaseReporte.AVISTAMIENTO -> e.avistamiento
        }.toArgb()
        val contenedor = when (clase) {
            ClaseReporte.PERDIDA -> e.perdidaContenedor
            ClaseReporte.HALLAZGO_CON_RESPONSABLE -> e.hallazgoContenedor
            ClaseReporte.AVISTAMIENTO -> e.avistamientoContenedor
        }.toArgb()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val radio = centro - 2 * densidad

        when (clase) {
            // Pérdida: círculo lleno con «?».
            ClaseReporte.PERDIDA -> {
                p.color = android.graphics.Color.WHITE
                c.drawCircle(centro, centro, radio, p)
                p.color = color
                c.drawCircle(centro, centro, radio - 2.5f * densidad, p)
                dibujarIcono(c, R.drawable.ic_help_fill1, android.graphics.Color.WHITE, lado, 0.62f)
            }
            // Hallazgo con responsable: casa con ✓ sobre contenedor y borde.
            ClaseReporte.HALLAZGO_CON_RESPONSABLE -> {
                p.color = contenedor
                c.drawCircle(centro, centro, radio, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3 * densidad
                p.color = color
                c.drawCircle(centro, centro, radio - 1.5f * densidad, p)
                dibujarIcono(c, R.drawable.ic_home_fill1, color, lado, 0.52f)
                dibujarIcono(c, R.drawable.ic_check, contenedor, lado, 0.28f, desplazamientoY = 0.06f)
            }
            // Avistamiento: anillo discontinuo con ojo.
            ClaseReporte.AVISTAMIENTO -> {
                p.color = contenedor
                c.drawCircle(centro, centro, radio, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3 * densidad
                p.color = color
                p.pathEffect = DashPathEffect(floatArrayOf(6 * densidad, 4 * densidad), 0f)
                c.drawCircle(centro, centro, radio - 1.5f * densidad, p)
                dibujarIcono(c, R.drawable.ic_visibility_fill1, color, lado, 0.5f)
            }
        }
        return BitmapDrawable(contexto.resources, bmp)
    }

    private fun dibujarIcono(c: Canvas, id: Int, color: Int, lado: Int, proporcion: Float, desplazamientoY: Float = 0f) {
        val icono = ContextCompat.getDrawable(contexto, id)?.mutate() ?: return
        icono.setTint(color)
        val tam = (lado * proporcion).toInt()
        val x = (lado - tam) / 2
        val y = (lado - tam) / 2 + (lado * desplazamientoY).toInt()
        icono.setBounds(x, y, x + tam, y + tam)
        icono.draw(c)
    }
}
