package cl.entrepatitas.app.domain.casosdeuso

import cl.entrepatitas.app.domain.modelo.BorradorReporte
import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.FiltrosBusqueda
import cl.entrepatitas.app.domain.modelo.Mensaje
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.repositorio.ArchivoFoto
import cl.entrepatitas.app.domain.repositorio.ChatRepository
import cl.entrepatitas.app.domain.repositorio.MatchRepository
import cl.entrepatitas.app.domain.repositorio.ReporteRepository
import cl.entrepatitas.app.domain.util.ErrorReporte
import cl.entrepatitas.app.domain.util.ValidadorReporte
import java.time.Instant
import java.util.UUID

/** Error de validación que se muestra tal cual al usuario. */
class ValidacionException(val errores: List<ErrorReporte>) : Exception(errores.first().mensaje)

/** CU-04 y CU-05: publicar una pérdida, un hallazgo con responsable o un avistamiento. */
class PublicarReporte(private val reportes: ReporteRepository) {
    suspend operator fun invoke(
        borrador: BorradorReporte,
        fotos: List<ArchivoFoto>,
        catalogos: Catalogos,
        alAvanzar: (Float) -> Unit = {},
    ): String {
        val completo = borrador.copy(cantidadFotos = fotos.size)
        val errores = ValidadorReporte.validar(completo, catalogos.razas, catalogos.area, Instant.now())
        if (errores.isNotEmpty()) throw ValidacionException(errores)
        return reportes.publicar(UUID.randomUUID().toString(), completo, fotos, alAvanzar)
    }
}

/** CU-13: editar un reporte propio. */
class EditarReporte(private val reportes: ReporteRepository) {
    suspend operator fun invoke(id: String, borrador: BorradorReporte, catalogos: Catalogos, ubicacionCambiada: Boolean) {
        val errores = ValidadorReporte.validarRasgos(borrador.copy(cantidadFotos = maxOf(1, borrador.cantidadFotos)), catalogos.razas) +
            ValidadorReporte.validarLugarYFecha(borrador, catalogos.area, Instant.now())
        if (errores.isNotEmpty()) throw ValidacionException(errores)
        reportes.editar(id, borrador, ubicacionCambiada)
    }
}

/** CU-11 y CU-12: explorar el mapa por radio y filtrar. */
class BuscarReportes(private val reportes: ReporteRepository) {
    suspend operator fun invoke(centro: Coordenada, filtros: FiltrosBusqueda): List<Reporte> =
        reportes.buscar(centro, filtros)
}

/** CU-09: confirmar una coincidencia. Devuelve la conversación si se creó. */
class ConfirmarCoincidencia(private val match: MatchRepository) {
    suspend operator fun invoke(id: String): String? = match.confirmar(id)
}

/** CU-10: enviar un mensaje por el chat privado. */
class EnviarMensaje(private val chat: ChatRepository) {
    suspend operator fun invoke(conversacionId: String, texto: String): Mensaje? {
        val limpio = texto.trim()
        if (limpio.isEmpty()) return null
        require(limpio.length <= MAX_CARACTERES) { "El mensaje puede tener hasta $MAX_CARACTERES caracteres." }
        return chat.enviar(conversacionId, limpio)
    }

    companion object {
        const val MAX_CARACTERES = 1000
    }
}
