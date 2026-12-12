package cl.entrepatitas.app.data.dispositivo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import cl.entrepatitas.app.domain.modelo.Coordenada
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * Ubicación del dispositivo con el LocationManager de Android. El permiso se pide solo
 * cuando se necesita para crear o consultar reportes (Informe 2, Marco Legal).
 */
class ProveedorUbicacion(private val contexto: Context) {

    private val gestor = contexto.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val ejecutor = Executors.newSingleThreadExecutor()

    fun tienePermiso(): Boolean =
        ContextCompat.checkSelfPermission(contexto, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun ubicacionActivada(): Boolean = LocationManagerCompat.isLocationEnabled(gestor)

    /**
     * Última ubicación conocida si tiene menos de 2 minutos; si no, pide una nueva (máximo 12 s).
     * Con [fresca] siempre pide una nueva (p. ej., al reintentar tras llegar a la ciudad).
     */
    @SuppressLint("MissingPermission")
    suspend fun actual(fresca: Boolean = false): Coordenada? {
        if (!tienePermiso()) return null
        val reciente = if (fresca) null else proveedores()
            .mapNotNull { runCatching { gestor.getLastKnownLocation(it) }.getOrNull() }
            .filter { System.currentTimeMillis() - it.time < 120_000 }
            .minByOrNull { it.accuracy }
        if (reciente != null) return reciente.aCoordenada()

        for (proveedor in proveedores()) {
            val ubicacion = withTimeoutOrNull(12_000) { pedir(proveedor) }
            if (ubicacion != null) return ubicacion.aCoordenada()
        }
        return proveedores()
            .mapNotNull { runCatching { gestor.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.aCoordenada()
    }

    private fun proveedores(): List<String> = buildList {
        val disponibles = gestor.getProviders(true)
        if (LocationManager.GPS_PROVIDER in disponibles) add(LocationManager.GPS_PROVIDER)
        if (LocationManager.NETWORK_PROVIDER in disponibles) add(LocationManager.NETWORK_PROVIDER)
        if (isEmpty() && LocationManager.PASSIVE_PROVIDER in disponibles) add(LocationManager.PASSIVE_PROVIDER)
    }

    @SuppressLint("MissingPermission")
    private suspend fun pedir(proveedor: String): Location? = suspendCancellableCoroutine { cont ->
        val cancelacion = CancellationSignal()
        cont.invokeOnCancellation { cancelacion.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(gestor, proveedor, cancelacion, ejecutor) { ubicacion ->
                if (cont.isActive) cont.resume(ubicacion)
            }
        } catch (_: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    private fun Location.aCoordenada() = Coordenada(latitude, longitude)
}
