package cl.entrepatitas.app.ui.navegacion

import kotlinx.serialization.Serializable

// Rutas con tipos (Navigation Compose). Ver «Mapa de Navegación» del Informe 2.
@Serializable data object RutaLogin
@Serializable data object RutaRegistro
@Serializable data object RutaPrivacidad
@Serializable data object RutaMapa
@Serializable data object RutaCoincidencias
@Serializable data object RutaChats
@Serializable data object RutaPerfil
@Serializable data class RutaDetalleReporte(val id: String)
@Serializable data class RutaPublicar(val editarId: String? = null, val basadoEn: String? = null)
@Serializable data class RutaDetalleCoincidencia(val id: String)
@Serializable data class RutaChat(val id: String)
@Serializable data object RutaDenuncias
@Serializable data class RutaRevisarDenuncia(val reporteId: String)
