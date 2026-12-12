package cl.entrepatitas.app.domain.repositorio

import cl.entrepatitas.app.domain.modelo.BorradorReporte
import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.Coincidencia
import cl.entrepatitas.app.domain.modelo.Conversacion
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.Cuenta
import cl.entrepatitas.app.domain.modelo.DenunciaAgrupada
import cl.entrepatitas.app.domain.modelo.DetalleCoincidencia
import cl.entrepatitas.app.domain.modelo.FiltrosBusqueda
import cl.entrepatitas.app.domain.modelo.Mensaje
import cl.entrepatitas.app.domain.modelo.MotivoDenuncia
import cl.entrepatitas.app.domain.modelo.Reporte
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant

// Interfaces de los repositorios (Informe 2, «Estructura del Código de la Aplicación»).
// La capa data las implementa con el cliente de Supabase para Kotlin.

sealed interface EstadoSesion {
    data object Cargando : EstadoSesion
    data object SinSesion : EstadoSesion
    data class ConSesion(val usuarioId: String, val correo: String?) : EstadoSesion
}

interface AuthRepository {
    val sesion: StateFlow<EstadoSesion>
    fun usuarioId(): String?
    suspend fun iniciarSesion(correo: String, clave: String)
    suspend fun registrarse(nombre: String, correo: String, clave: String)
    suspend fun iniciarConGoogleIdToken(idToken: String, nonce: String)
    suspend fun iniciarConGoogleEnNavegador()
    suspend fun cerrarSesion()
    suspend fun estadoCuenta(): Cuenta
    suspend fun cambiarNombre(nombre: String)
    suspend fun eliminarCuenta()
}

interface CatalogoRepository {
    suspend fun catalogos(): Catalogos
}

/** Foto ya comprimida y sin metadatos, lista para subir. */
class ArchivoFoto(val bytes: ByteArray)

data class Previsualizacion(val reporteId: String, val puntaje: Double, val distanciaM: Int)

interface ReporteRepository {
    suspend fun buscar(centro: Coordenada, filtros: FiltrosBusqueda): List<Reporte>
    suspend fun obtener(id: String): Reporte?
    suspend fun obtenerVarios(ids: List<String>): List<Reporte>
    suspend fun misReportes(): List<Reporte>
    suspend fun publicar(id: String, borrador: BorradorReporte, fotos: List<ArchivoFoto>, alAvanzar: (Float) -> Unit = {}): String
    suspend fun editar(id: String, borrador: BorradorReporte, ubicacionCambiada: Boolean)
    suspend fun eliminar(reporte: Reporte)
    /** Devuelve "ESPERANDO" si falta que la otra parte confirme la entrega. */
    suspend fun marcarReencontrado(id: String, coincidenciaId: String? = null): String?
    suspend fun renovar(id: String): Instant
    suspend fun miUbicacionExacta(id: String): Coordenada?
    suspend fun denunciar(id: String, motivo: MotivoDenuncia, detalle: String?)
    suspend fun yaDenunciado(id: String): Boolean
    suspend fun previsualizar(borrador: BorradorReporte): List<Previsualizacion>
}

interface MatchRepository {
    suspend fun listar(): List<Coincidencia>
    suspend fun detalle(id: String): DetalleCoincidencia
    suspend fun confirmar(id: String): String?
    suspend fun descartar(id: String)
    suspend fun solicitarContacto(id: String)
    suspend fun responderContacto(id: String, acepta: Boolean): String?
    /** Emite cada vez que cambian las coincidencias visibles para el usuario. */
    fun cambios(): Flow<Unit>
}

interface ChatRepository {
    suspend fun listar(): List<Conversacion>
    suspend fun obtener(id: String): Conversacion?
    suspend fun mensajes(conversacionId: String): List<Mensaje>
    suspend fun enviar(conversacionId: String, texto: String): Mensaje
    /** Mensajes nuevos en tiempo real (Supabase Realtime). */
    fun nuevosMensajes(conversacionId: String): Flow<Mensaje>
    /** Emite al llegar un mensaje a cualquier conversación del usuario. */
    fun actividad(): Flow<Unit>
    /** La otra parte marcó la entrega: se confirma o se indica que aún no ocurre. */
    suspend fun responderEntrega(coincidenciaId: String, confirma: Boolean): String?
}

interface AdminRepository {
    suspend fun denunciasPendientes(): List<DenunciaAgrupada>
    suspend fun resolver(reporteId: String, acepta: Boolean, suspender: Boolean, hasta: Instant?)
}

interface DispositivoRepository {
    suspend fun registrarTokenActual()
    suspend fun quitarTokenActual()
}
