package cl.entrepatitas.app.ui.pantallas.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import cl.entrepatitas.app.R
import cl.entrepatitas.app.data.remoto.Errores
import cl.entrepatitas.app.domain.modelo.DenunciaAgrupada
import cl.entrepatitas.app.domain.modelo.MotivoDenuncia
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.repositorio.AdminRepository
import cl.entrepatitas.app.domain.repositorio.ReporteRepository
import cl.entrepatitas.app.domain.util.FormatoFecha
import cl.entrepatitas.app.ui.componentes.AlVolver
import cl.entrepatitas.app.ui.componentes.BarraSuperior
import cl.entrepatitas.app.ui.componentes.BotonContorno
import cl.entrepatitas.app.ui.componentes.BotonPrincipal
import cl.entrepatitas.app.ui.componentes.BotonTexto
import cl.entrepatitas.app.ui.componentes.Cargando
import cl.entrepatitas.app.ui.componentes.ErrorConReintento
import cl.entrepatitas.app.ui.componentes.EstadoVacio
import cl.entrepatitas.app.ui.componentes.EtiquetaCampo
import cl.entrepatitas.app.ui.componentes.EtiquetaEstado
import cl.entrepatitas.app.ui.componentes.Icono
import cl.entrepatitas.app.ui.componentes.Miniatura
import cl.entrepatitas.app.ui.componentes.Tarjeta
import cl.entrepatitas.app.ui.componentes.Textos
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

fun MotivoDenuncia.texto() = when (this) {
    MotivoDenuncia.FALSA -> "Información falsa"
    MotivoDenuncia.ESTAFA -> "Posible estafa"
    MotivoDenuncia.OTRO -> "Otro motivo"
}

data class EstadoDenuncias(
    val cargando: Boolean = true,
    val error: String? = null,
    val lista: List<DenunciaAgrupada> = emptyList(),
    val reportes: Map<String, Reporte> = emptyMap(),
    val procesando: Boolean = false,
    val mensaje: String? = null,
    val resuelta: String? = null,
)

/** RF-18 · Moderación de denuncias por el rol ADMIN (CU-15). */
class DenunciasViewModel(private val admin: AdminRepository, private val reportes: ReporteRepository) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoDenuncias())
    val estado: StateFlow<EstadoDenuncias> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        _estado.update { it.copy(cargando = it.lista.isEmpty(), error = null) }
        try {
            val lista = admin.denunciasPendientes()
            val mapa = reportes.obtenerVarios(lista.map { it.reporteId }).associateBy { it.id }
            _estado.update { it.copy(cargando = false, lista = lista, reportes = mapa) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(cargando = false, error = Errores.mensaje(e)) }
        }
    }

    fun resolver(reporteId: String, acepta: Boolean, suspender: Boolean, hasta: Instant?) = viewModelScope.launch {
        _estado.update { it.copy(procesando = true) }
        try {
            admin.resolver(reporteId, acepta, suspender, hasta)
            _estado.update {
                it.copy(procesando = false, resuelta = reporteId,
                    mensaje = if (acepta) "Denuncia aplicada." else "Denuncia rechazada. El reporte sigue visible.")
            }
            cargar()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(procesando = false, mensaje = Errores.mensaje(e)) }
        }
    }

    fun mensajeMostrado() = _estado.update { it.copy(mensaje = null) }
    fun resueltaVista() = _estado.update { it.copy(resuelta = null) }
}

/** Lista de reportes con denuncias pendientes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DenunciasPantalla(alVolver: () -> Unit, alRevisar: (String) -> Unit, vm: DenunciasViewModel = koinViewModel()) {
    AlVolver { vm.cargar() }
    val e by vm.estado.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.cargar() }
    Scaffold(topBar = { BarraSuperior("Denuncias", alVolver) }) { relleno ->
        when {
            e.cargando && e.lista.isEmpty() -> Cargando(Modifier.padding(relleno))
            e.error != null && e.lista.isEmpty() -> ErrorConReintento(e.error!!, { vm.cargar() }, Modifier.padding(relleno))
            else -> PullToRefreshBox(e.cargando, { vm.cargar() }, Modifier.padding(relleno).fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize()) {
                    if (e.lista.isEmpty()) item {
                        EstadoVacio(R.drawable.ic_gavel, "Sin denuncias pendientes", "Cuando alguien denuncie una publicación, aparecerá aquí.")
                    }
                    items(e.lista, key = { it.reporteId }) { d ->
                        val r = e.reportes[d.reporteId]
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) { alRevisar(d.reporteId) }.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Miniatura(r?.fotos?.firstOrNull(), null, 56.dp)
                            Column(Modifier.weight(1f)) {
                                Text(r?.let { Textos.titulo(it) } ?: "Reporte", style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${d.motivo.texto()} · ${d.cantidad} ${if (d.cantidad == 1) "denuncia" else "denuncias"}",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Desde ${FormatoFecha.dia(d.primeraEn)}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icono(R.drawable.ic_chevron_right, null)
                        }
                        HorizontalDivider(Modifier.padding(start = 88.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

/** 15 · Revisar denuncia: ocultar el reporte o, además, suspender la cuenta. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevisarDenunciaPantalla(
    reporteId: String,
    alVolver: () -> Unit,
    alAbrirReporte: (String) -> Unit,
    vm: DenunciasViewModel = koinViewModel(),
) {
    val e by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    var suspender by rememberSaveable { mutableStateOf(false) }
    var hasta by rememberSaveable { mutableStateOf(LocalDate.now(FormatoFecha.ZONA).plusDays(14).toEpochDay()) }
    var verFecha by remember { mutableStateOf(false) }
    LaunchedEffect(e.mensaje) { e.mensaje?.let { avisos.showSnackbar(it); vm.mensajeMostrado() } }
    LaunchedEffect(e.resuelta) { if (e.resuelta == reporteId) { vm.resueltaVista(); alVolver() } }

    val d = e.lista.firstOrNull { it.reporteId == reporteId }
    val r = e.reportes[reporteId]
    val fechaHasta = LocalDate.ofEpochDay(hasta)

    Scaffold(
        topBar = { BarraSuperior("Revisar denuncia", alVolver) },
        snackbarHost = { SnackbarHost(avisos) },
        bottomBar = {
            if (d != null) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BotonContorno("Rechazar", { vm.resolver(reporteId, false, false, null) }, Modifier.weight(1f), habilitado = !e.procesando)
                BotonPrincipal("Aplicar", {
                    vm.resolver(reporteId, true, suspender,
                        if (suspender) fechaHasta.plusDays(1).atStartOfDay(FormatoFecha.ZONA).toInstant() else null)
                }, Modifier.weight(1f), cargando = e.procesando)
            }
        },
    ) { relleno ->
        when {
            e.cargando && d == null -> Cargando(Modifier.padding(relleno))
            d == null -> EstadoVacio(R.drawable.ic_check_circle, "Denuncia resuelta", "Esta denuncia ya no está pendiente.", Modifier.padding(relleno))
            else -> Column(Modifier.padding(relleno).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icono(R.drawable.ic_flag_fill1, null, tamano = 18.dp)
                    Text("${d.motivo.texto()} · ${d.cantidad} ${if (d.cantidad == 1) "denuncia" else "denuncias"}",
                        style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { alAbrirReporte(reporteId) },
                ) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Miniatura(r?.fotos?.firstOrNull(), null, 72.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(r?.let { Textos.titulo(it) } ?: "Reporte", style = MaterialTheme.typography.titleMedium)
                            r?.let { EtiquetaEstado(it) }
                            Text("Publicado el ${r?.let { FormatoFecha.dia(it.creadoEn) } ?: "-"} por ${d.autorNombre}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                val detalles = d.detalles.filter { it.isNotBlank() }
                if (detalles.isNotEmpty()) {
                    EtiquetaCampo("Lo que dicen las denuncias")
                    Tarjeta {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            detalles.forEach { Text("«$it»", style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
                d.autorSuspendidoHasta?.takeIf { it.isAfter(Instant.now()) }?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("La cuenta ya está suspendida hasta el ${FormatoFecha.dia(it)}.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                EtiquetaCampo("Acción")
                OpcionAccion("Ocultar reporte", "No se avisa a quien lo publicó.", !suspender) { suspender = false }
                Spacer(Modifier.height(12.dp))
                OpcionAccion("Ocultar y suspender cuenta", "Hasta la fecha que definas.", suspender) { suspender = true }
                if (suspender) {
                    Spacer(Modifier.height(16.dp))
                    BotonContorno("Suspender hasta: ${FormatoFecha.dia(fechaHasta)}", { verFecha = true }, Modifier.fillMaxWidth(),
                        icono = R.drawable.ic_calendar_today)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (verFecha) {
        val manana = LocalDate.now(FormatoFecha.ZONA).plusDays(1)
        val estado = rememberDatePickerState(
            initialSelectedDateMillis = fechaHasta.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate() >= manana
            },
        )
        DatePickerDialog(
            onDismissRequest = { verFecha = false },
            confirmButton = {
                BotonTexto("Aceptar", {
                    estado.selectedDateMillis?.let { hasta = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                    verFecha = false
                })
            },
            dismissButton = { BotonTexto("Cancelar", { verFecha = false }) },
        ) { DatePicker(estado) }
    }
}

@Composable
private fun OpcionAccion(titulo: String, texto: String, elegida: Boolean, alElegir: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(if (elegida) 2.dp else 1.dp, if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        color = if (elegida) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().selectable(elegida, role = Role.RadioButton, onClick = alElegir),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(elegida, null, Modifier.padding(end = 12.dp))
            Column {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
