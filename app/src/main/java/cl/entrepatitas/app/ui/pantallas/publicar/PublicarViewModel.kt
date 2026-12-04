package cl.entrepatitas.app.ui.pantallas.publicar

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.entrepatitas.app.data.dispositivo.FotoProcesada
import cl.entrepatitas.app.data.dispositivo.ProcesadorImagen
import cl.entrepatitas.app.data.dispositivo.ProveedorUbicacion
import cl.entrepatitas.app.data.dispositivo.SugeridorEtiquetas
import cl.entrepatitas.app.data.dispositivo.Sugerencias
import cl.entrepatitas.app.data.remoto.Errores
import cl.entrepatitas.app.domain.casosdeuso.EditarReporte
import cl.entrepatitas.app.domain.casosdeuso.PublicarReporte
import cl.entrepatitas.app.domain.casosdeuso.ValidacionException
import cl.entrepatitas.app.domain.modelo.BorradorReporte
import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.EtiquetaConfirmada
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.modelo.Sexo
import cl.entrepatitas.app.domain.modelo.TipoReporte
import cl.entrepatitas.app.domain.repositorio.CatalogoRepository
import cl.entrepatitas.app.domain.repositorio.Previsualizacion
import cl.entrepatitas.app.domain.repositorio.ReporteRepository
import cl.entrepatitas.app.domain.util.ErrorReporte
import cl.entrepatitas.app.domain.util.PasoAsistente
import cl.entrepatitas.app.domain.util.ReglasAsistente
import cl.entrepatitas.app.domain.util.ValidadorReporte
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

/** Foto elegida en el asistente: se procesa en el teléfono antes de mostrarse como lista. */
data class FotoLocal(val clave: String, val uri: Uri, val procesada: FotoProcesada? = null, val error: Boolean = false)

/** Posible coincidencia encontrada antes de publicar un hallazgo (pantalla «Antes de publicar»). */
data class Parecido(val reporte: Reporte, val puntaje: Double, val distanciaM: Int)

data class EstadoPublicar(
    val catalogos: Catalogos? = null,
    val cargando: Boolean = true,
    val errorCarga: String? = null,
    val editando: Boolean = false,
    val paso: PasoAsistente = PasoAsistente.QUE_PASO,
    val borrador: BorradorReporte = BorradorReporte(fechaEvento = Instant.now()),
    val fotos: List<FotoLocal> = emptyList(),
    val fotosRemotas: List<String> = emptyList(),
    val analizando: Boolean = false,
    val sugerencias: Sugerencias? = null,
    val fechaFoto: Instant? = null,
    val ubicacionFoto: Coordenada? = null,
    val centroInicial: Coordenada? = null,
    val ubicacionCambiada: Boolean = false,
    val errores: List<ErrorReporte> = emptyList(),
    val revisando: Boolean = false,
    val parecidos: List<Parecido>? = null,
    val publicando: Boolean = false,
    val progreso: Float = 0f,
    val mensaje: String? = null,
    val terminado: String? = null,
) {
    val cantidadFotos get() = if (editando) fotosRemotas.size else fotos.count { it.procesada != null }
    val fotosListas get() = fotos.all { it.procesada != null || it.error }
}

/** CU-04, CU-05 y CU-13: asistente de 4 pasos para publicar o editar un reporte (RNF-07). */
class PublicarViewModel(
    private val editarId: String?,
    private val basadoEn: String?,
    private val publicarReporte: PublicarReporte,
    private val editarReporte: EditarReporte,
    private val reportes: ReporteRepository,
    private val catalogos: CatalogoRepository,
    private val procesador: ProcesadorImagen,
    private val sugeridor: SugeridorEtiquetas,
    private val ubicacion: ProveedorUbicacion,
) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoPublicar(editando = editarId != null))
    val estado: StateFlow<EstadoPublicar> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        _estado.update { it.copy(cargando = true, errorCarga = null) }
        try {
            val c = catalogos.catalogos()
            _estado.update { it.copy(catalogos = c) }
            when {
                editarId != null -> {
                    val r = reportes.obtener(editarId) ?: error("El reporte ya no está disponible.")
                    val exacta = runCatching { reportes.miUbicacionExacta(editarId) }.getOrNull()
                    _estado.update {
                        it.copy(
                            borrador = BorradorReporte(
                                clase = r.clase, especieId = r.especieId, colorId = r.colorId, tamanoId = r.tamanoId,
                                razaId = r.razaId, sexo = r.sexo, nombreMascota = r.nombreMascota.orEmpty(),
                                fechaEvento = r.fechaEvento, ubicacion = exacta ?: r.ubicacionAprox,
                                cantidadFotos = r.fotos.size,
                            ),
                            fotosRemotas = r.fotos,
                            centroInicial = exacta ?: r.ubicacionAprox,
                        )
                    }
                }
                basadoEn != null -> {
                    // «La vi o la encontré»: se precargan los rasgos del reporte que se está viendo.
                    reportes.obtener(basadoEn)?.let { r ->
                        _estado.update {
                            it.copy(borrador = it.borrador.copy(
                                clase = if (r.tipo == TipoReporte.PERDIDA) ClaseReporte.HALLAZGO_CON_RESPONSABLE else ClaseReporte.PERDIDA,
                                especieId = r.especieId, colorId = r.colorId, tamanoId = r.tamanoId,
                                razaId = r.razaId, sexo = r.sexo,
                            ))
                        }
                    }
                }
            }
            _estado.update { it.copy(cargando = false) }
            if (editarId == null) ubicarInicial()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _estado.update { it.copy(cargando = false, errorCarga = Errores.mensaje(e)) }
        }
    }

    private suspend fun ubicarInicial() {
        if (!ubicacion.tienePermiso()) return
        val punto = ubicacion.actual() ?: return
        _estado.update {
            if (it.borrador.ubicacion != null) it
            else it.copy(centroInicial = punto, borrador = it.borrador.copy(ubicacion = punto))
        }
    }

    /** Se llama tras conceder el permiso de ubicación. */
    fun usarMiUbicacion(alObtener: (Coordenada) -> Unit = {}) = viewModelScope.launch {
        val punto = ubicacion.actual()
        if (punto == null) {
            _estado.update { it.copy(mensaje = "No pudimos obtener tu ubicación. Mueve el mapa hasta el lugar.") }
            return@launch
        }
        _estado.update { it.copy(borrador = it.borrador.copy(ubicacion = punto), ubicacionCambiada = true, centroInicial = it.centroInicial ?: punto) }
        alObtener(punto)
    }

    fun tienePermisoUbicacion() = ubicacion.tienePermiso()

    // --- Edición del borrador -------------------------------------------------------------

    private fun editar(cambio: (BorradorReporte) -> BorradorReporte) =
        _estado.update { it.copy(borrador = cambio(it.borrador), errores = emptyList()) }

    fun clase(c: ClaseReporte) = editar { it.copy(clase = c, nombreMascota = if (c == ClaseReporte.PERDIDA) it.nombreMascota else "") }
    fun especie(id: Int) = editar { it.copy(especieId = id, razaId = it.razaId.takeIf { _ -> it.especieId == id }) }
    fun color(id: Int) = editar { it.copy(colorId = id) }
    fun tamano(id: Int) = editar { it.copy(tamanoId = id) }
    fun raza(id: Int?) = editar { it.copy(razaId = id) }
    fun sexo(s: Sexo) = editar { it.copy(sexo = s) }
    fun nombre(n: String) = editar { it.copy(nombreMascota = n.take(ValidadorReporte.MAX_NOMBRE)) }
    fun fecha(f: Instant) = editar { it.copy(fechaEvento = f) }
    fun lugar(c: Coordenada) {
        _estado.update { it.copy(borrador = it.borrador.copy(ubicacion = c), ubicacionCambiada = true, errores = emptyList()) }
    }

    fun quitarEtiqueta(etiqueta: String) = editar { b -> b.copy(etiquetas = b.etiquetas.filterNot { it.etiqueta == etiqueta }) }

    // --- Fotos -------------------------------------------------------------------------------

    fun agregarFotos(uris: List<Uri>) {
        val libres = ValidadorReporte.MAX_FOTOS - _estado.value.fotos.size
        if (libres <= 0) return
        val nuevas = uris.take(libres).map { FotoLocal(UUID.randomUUID().toString(), it) }
        _estado.update { it.copy(fotos = it.fotos + nuevas, errores = emptyList()) }
        nuevas.forEach { procesar(it) }
    }

    private fun procesar(foto: FotoLocal) = viewModelScope.launch {
        val primera = _estado.value.fotos.firstOrNull()?.clave == foto.clave
        try {
            val procesada = procesador.procesar(foto.uri)
            reemplazar(foto.clave) { it.copy(procesada = procesada) }
            if (primera) {
                // Fecha y ubicación de la foto de galería, si las conserva (RF-05).
                val meta = procesador.leerMetadatos(foto.uri)
                _estado.update { it.copy(fechaFoto = meta.fecha, ubicacionFoto = meta.ubicacion) }
                if (meta.ubicacion != null && !_estado.value.ubicacionCambiada) {
                    _estado.update { it.copy(centroInicial = meta.ubicacion, borrador = it.borrador.copy(ubicacion = meta.ubicacion)) }
                }
                sugerir(procesada)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            reemplazar(foto.clave) { it.copy(error = true) }
            _estado.update { it.copy(mensaje = "No pudimos leer una de las fotos. Prueba con otra.") }
        }
    }

    private fun reemplazar(clave: String, cambio: (FotoLocal) -> FotoLocal) =
        _estado.update { e -> e.copy(fotos = e.fotos.map { if (it.clave == clave) cambio(it) else it }) }

    fun quitarFoto(clave: String) {
        val eraPrimera = _estado.value.fotos.firstOrNull()?.clave == clave
        _estado.update { e -> e.copy(fotos = e.fotos.filterNot { it.clave == clave }) }
        if (eraPrimera) {
            // Lo que venía de la sugerencia anterior se descarta; lo que el usuario eligió se mantiene.
            _estado.update { e ->
                val s = e.sugerencias
                val b = e.borrador
                e.copy(
                    sugerencias = null,
                    borrador = b.copy(
                        especieId = b.especieId.takeUnless { s != null && it == s.especieId },
                        colorId = b.colorId.takeUnless { s != null && it == s.color?.id },
                        etiquetas = emptyList(),
                    ),
                )
            }
            _estado.value.fotos.firstOrNull()?.procesada?.let { sugerir(it) }
        }
    }

    /** Etiquetado asistido: ML Kit sugiere la especie y rasgos; Palette, el color. El usuario confirma (RF-08). */
    private fun sugerir(foto: FotoProcesada) = viewModelScope.launch {
        val c = _estado.value.catalogos ?: return@launch
        _estado.update { it.copy(analizando = true) }
        val s = runCatching { sugeridor.sugerir(foto.miniatura, c) }.getOrNull()
        _estado.update { e ->
            if (s == null) return@update e.copy(analizando = false)
            val b = e.borrador
            e.copy(
                analizando = false,
                sugerencias = s,
                borrador = b.copy(
                    especieId = b.especieId ?: s.especieId,
                    colorId = b.colorId ?: s.color?.id,
                    etiquetas = s.etiquetas,
                ),
            )
        }
    }

    // --- Navegación del asistente --------------------------------------------------------------

    fun siguiente() {
        val e = _estado.value
        val c = e.catalogos ?: return
        val b = e.borrador.copy(cantidadFotos = e.cantidadFotos)
        val errores = ReglasAsistente.erroresDelPaso(e.paso, b, c.razas)
        if (errores.isNotEmpty()) {
            _estado.update { it.copy(errores = errores) }
            return
        }
        if (e.paso == PasoAsistente.FOTOS_Y_RASGOS && !e.fotosListas) {
            _estado.update { it.copy(mensaje = "Espera a que terminen de procesarse las fotos.") }
            return
        }
        val siguiente = ReglasAsistente.siguiente(e.paso)
        if (siguiente != null) {
            _estado.update { it.copy(paso = siguiente, errores = emptyList()) }
        } else {
            finalizar()
        }
    }

    /** Devuelve false si ya está en el primer paso (la pantalla debe cerrarse). */
    fun atras(): Boolean {
        val e = _estado.value
        if (e.parecidos != null) {
            _estado.update { it.copy(parecidos = null) }
            return true
        }
        val anterior = ReglasAsistente.anterior(e.paso) ?: return false
        _estado.update { it.copy(paso = anterior, errores = emptyList()) }
        return true
    }

    private fun finalizar() {
        val e = _estado.value
        val c = e.catalogos ?: return
        val b = e.borrador.copy(cantidadFotos = e.cantidadFotos)
        val errores = ValidadorReporte.validarLugarYFecha(b, c.area, Instant.now())
        if (errores.isNotEmpty()) {
            _estado.update { it.copy(errores = errores) }
            return
        }
        when {
            e.editando -> guardarEdicion()
            ReglasAsistente.revisaCoincidenciasAntes(b.clase) -> revisarAntes()
            else -> publicar()
        }
    }

    /** RF-13: antes de publicar un hallazgo se muestran las pérdidas parecidas. */
    private fun revisarAntes() = viewModelScope.launch {
        _estado.update { it.copy(revisando = true) }
        val lista = runCatching {
            val previas = reportes.previsualizar(_estado.value.borrador)
            val porId = reportes.obtenerVarios(previas.map(Previsualizacion::reporteId)).associateBy { it.id }
            previas.mapNotNull { p -> porId[p.reporteId]?.let { Parecido(it, p.puntaje, p.distanciaM) } }
        }.getOrDefault(emptyList())
        _estado.update { it.copy(revisando = false) }
        if (lista.isEmpty()) publicar() else _estado.update { it.copy(parecidos = lista) }
    }

    fun publicar() = viewModelScope.launch {
        val e = _estado.value
        val c = e.catalogos ?: return@launch
        _estado.update { it.copy(publicando = true, progreso = 0f) }
        try {
            val fotos = e.fotos.mapNotNull { it.procesada?.archivo }
            val id = publicarReporte(e.borrador, fotos, c) { p -> _estado.update { it.copy(progreso = p) } }
            _estado.update { it.copy(publicando = false, terminado = id) }
        } catch (ex: Exception) {
            if (ex is kotlinx.coroutines.CancellationException) throw ex
            _estado.update {
                it.copy(publicando = false, mensaje = Errores.mensaje(ex),
                    errores = (ex as? ValidacionException)?.errores.orEmpty())
            }
        }
    }

    private fun guardarEdicion() = viewModelScope.launch {
        val e = _estado.value
        val c = e.catalogos ?: return@launch
        val id = editarId ?: return@launch
        _estado.update { it.copy(publicando = true) }
        try {
            editarReporte(id, e.borrador.copy(cantidadFotos = e.fotosRemotas.size), c, e.ubicacionCambiada)
            _estado.update { it.copy(publicando = false, terminado = id) }
        } catch (ex: Exception) {
            if (ex is kotlinx.coroutines.CancellationException) throw ex
            _estado.update { it.copy(publicando = false, mensaje = Errores.mensaje(ex)) }
        }
    }

    fun mensajeMostrado() = _estado.update { it.copy(mensaje = null) }

    @Suppress("unused")
    private fun etiquetasDe(s: Sugerencias?): List<EtiquetaConfirmada> = s?.etiquetas.orEmpty()
}
