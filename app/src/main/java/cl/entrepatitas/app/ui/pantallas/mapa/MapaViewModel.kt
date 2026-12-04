package cl.entrepatitas.app.ui.pantallas.mapa

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.entrepatitas.app.data.dispositivo.Preferencias
import cl.entrepatitas.app.data.dispositivo.ProveedorUbicacion
import cl.entrepatitas.app.data.remoto.Errores
import cl.entrepatitas.app.data.repositorio.CatalogoRepositoryImpl
import cl.entrepatitas.app.domain.casosdeuso.BuscarReportes
import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.Categoria
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.FiltrosBusqueda
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.repositorio.CatalogoRepository
import cl.entrepatitas.app.domain.util.Haversine
import cl.entrepatitas.app.domain.util.NormalizadorTexto
import cl.entrepatitas.app.domain.util.ValidadorReporte
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoMapaUi(
    val catalogos: Catalogos? = null,
    val filtros: FiltrosBusqueda = FiltrosBusqueda(),
    val centroBusqueda: Coordenada = CatalogoRepositoryImpl.CENTRO_CIUDAD,
    val reportes: List<Reporte> = emptyList(),
    val cargando: Boolean = false,
    val error: String? = null,
    val seleccionado: String? = null,
    val enLista: Boolean = false,
    val miUbicacion: Coordenada? = null,
    val buscandoUbicacion: Boolean = false,
    val texto: String = "",
    val avisoTexto: String? = null,
    val primeraCarga: Boolean = true,
) {
    val reporteSeleccionado: Reporte? get() = reportes.firstOrNull { it.id == seleccionado }
    fun distanciaM(r: Reporte): Double = Haversine.distanciaM(miUbicacion ?: centroBusqueda, r.ubicacionAprox)
}

/** CU-11 y CU-12: explorar el mapa comunitario y filtrar reportes por radio y rasgos (RF-10, RF-11). */
class MapaViewModel(
    private val buscarReportes: BuscarReportes,
    private val catalogos: CatalogoRepository,
    private val ubicacion: ProveedorUbicacion,
    private val preferencias: Preferencias,
) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoMapaUi(filtros = FiltrosBusqueda(radioKm = preferencias.radioKm)))
    val estado: StateFlow<EstadoMapaUi> = _estado.asStateFlow()
    private var busqueda: Job? = null

    init {
        viewModelScope.launch {
            runCatching { catalogos.catalogos() }.onSuccess { c -> _estado.update { it.copy(catalogos = c) } }
            buscar()
        }
    }

    /** Vuelve a consultar la zona actual sin mostrar el indicador de carga (al volver al mapa). */
    fun refrescar() {
        if (!_estado.value.primeraCarga) buscar(silencioso = true)
    }

    fun buscar(centro: Coordenada = _estado.value.centroBusqueda, silencioso: Boolean = false) {
        busqueda?.cancel()
        busqueda = viewModelScope.launch {
            _estado.update { it.copy(cargando = !silencioso, error = null, centroBusqueda = centro) }
            try {
                val lista = buscarReportes(centro, _estado.value.filtros)
                _estado.update { e ->
                    e.copy(reportes = lista, cargando = false, primeraCarga = false,
                        seleccionado = e.seleccionado?.takeIf { id -> lista.any { it.id == id } })
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _estado.update { it.copy(cargando = false, error = Errores.mensaje(e), primeraCarga = false) }
            }
        }
    }

    /** Obtiene la ubicación actual y busca alrededor de ella. Devuelve el punto si lo obtuvo. */
    suspend fun ubicarme(): Coordenada? {
        if (!ubicacion.tienePermiso()) return null
        _estado.update { it.copy(buscandoUbicacion = true) }
        val punto = ubicacion.actual()
        val area = _estado.value.catalogos?.area ?: CatalogoRepositoryImpl.AREA_SERVICIO
        _estado.update { it.copy(buscandoUbicacion = false, miUbicacion = punto) }
        if (punto == null) {
            _estado.update { it.copy(avisoTexto = "No pudimos obtener tu ubicación. Revisa que el GPS esté activado.") }
            return null
        }
        if (!ValidadorReporte.dentroDelArea(punto.lat, punto.lng, area)) {
            _estado.update { it.copy(avisoTexto = "Estás fuera del área de servicio. El mapa muestra San Fernando.") }
            return null
        }
        buscar(punto)
        return punto
    }

    fun cambiarFiltros(filtros: FiltrosBusqueda) {
        preferencias.radioKm = filtros.radioKm
        _estado.update { it.copy(filtros = filtros) }
        buscar()
    }

    fun especie(id: Int?) = cambiarFiltros(
        _estado.value.filtros.copy(especieId = id, razaId = _estado.value.filtros.razaId.takeIf { id == _estado.value.filtros.especieId }),
    )

    fun seleccionar(id: String?) = _estado.update { it.copy(seleccionado = id) }
    fun alternarVista() = _estado.update { it.copy(enLista = !it.enLista) }
    fun cerrarAviso() = _estado.update { it.copy(avisoTexto = null) }
    fun cambiarTexto(texto: String) = _estado.update { it.copy(texto = texto) }

    /** Búsqueda en lenguaje natural: «perra café mediana» se traduce a filtros del catálogo. */
    fun buscarTexto() {
        val e = _estado.value
        val c = e.catalogos ?: return
        val texto = e.texto.trim()
        if (texto.isEmpty()) {
            cambiarFiltros(e.filtros.copy(especieId = null, colorId = null, tamanoId = null, razaId = null))
            return
        }
        val r = NormalizadorTexto.interpretar(texto, c.sinonimos)
        val raza = r.valores[Categoria.RAZA]
        val especie = r.valores[Categoria.ESPECIE] ?: raza?.let { c.raza(it)?.especieId }
        val aviso = when {
            r.valores.isEmpty() -> "No reconocimos «$texto». Prueba con especie, color, tamaño o raza, por ejemplo «perro café mediano»."
            r.ambigua -> "Usamos solo el primer valor de cada rasgo."
            r.noReconocidas.isNotEmpty() -> "No usamos: ${r.noReconocidas.joinToString(", ")}."
            else -> null
        }
        _estado.update { it.copy(avisoTexto = aviso) }
        if (r.valores.isEmpty()) return
        cambiarFiltros(e.filtros.copy(
            especieId = especie,
            colorId = r.valores[Categoria.COLOR],
            tamanoId = r.valores[Categoria.TAMANO],
            razaId = raza,
        ))
    }

    fun limpiarTexto() {
        _estado.update { it.copy(texto = "", avisoTexto = null) }
        val f = _estado.value.filtros
        if (f.colorId != null || f.tamanoId != null || f.razaId != null || f.especieId != null) {
            cambiarFiltros(f.copy(especieId = null, colorId = null, tamanoId = null, razaId = null))
        }
    }
}
