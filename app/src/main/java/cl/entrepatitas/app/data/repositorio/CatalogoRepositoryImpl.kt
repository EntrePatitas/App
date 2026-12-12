package cl.entrepatitas.app.data.repositorio

import cl.entrepatitas.app.data.remoto.ColorDto
import cl.entrepatitas.app.data.remoto.EspecieDto
import cl.entrepatitas.app.data.remoto.RazaDto
import cl.entrepatitas.app.data.remoto.SinonimoDto
import cl.entrepatitas.app.data.remoto.TamanoDto
import cl.entrepatitas.app.domain.modelo.AreaServicio
import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.Categoria
import cl.entrepatitas.app.domain.modelo.ColorCatalogo
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.ItemCatalogo
import cl.entrepatitas.app.domain.modelo.RazaCatalogo
import cl.entrepatitas.app.domain.modelo.Sinonimo
import cl.entrepatitas.app.domain.modelo.TamanoCatalogo
import cl.entrepatitas.app.domain.repositorio.CatalogoRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Catálogos cerrados y tabla de sinónimos. Se descargan una vez por sesión. */
class CatalogoRepositoryImpl(private val supabase: SupabaseClient) : CatalogoRepository {

    private val candado = Mutex()
    private var cache: Catalogos? = null

    override suspend fun catalogos(): Catalogos = candado.withLock {
        cache ?: descargar().also { cache = it }
    }

    private suspend fun descargar(): Catalogos = coroutineScope {
        val especies = async { supabase.from("especie").select().decodeList<EspecieDto>() }
        val colores = async { supabase.from("color").select().decodeList<ColorDto>() }
        val tamanos = async { supabase.from("tamano").select().decodeList<TamanoDto>() }
        val razas = async { supabase.from("raza").select().decodeList<RazaDto>() }
        val sinonimos = async {
            supabase.from("sinonimo").select {
                range(0L, 999L)
            }.decodeList<SinonimoDto>()
        }
        Catalogos(
            especies = especies.await().sortedBy { it.id }.map { ItemCatalogo(it.id, it.nombre) },
            colores = colores.await().sortedBy { it.orden }.map {
                ColorCatalogo(it.id, it.nombre, it.hex.removePrefix("#").toInt(16))
            },
            tamanos = tamanos.await().sortedBy { it.orden }.map {
                TamanoCatalogo(it.id, it.nombre, it.orden, it.rangoPerro, it.rangoGato)
            },
            razas = razas.await().map { RazaCatalogo(it.id, it.especieId, it.nombre, it.esMestizo, it.esOtra, it.orden) },
            sinonimos = sinonimos.await().mapNotNull { s ->
                val valor = s.especieId ?: s.colorId ?: s.tamanoId ?: s.razaId ?: return@mapNotNull null
                Sinonimo(s.termino, Categoria.valueOf(s.categoria), valor)
            },
            area = AREA_SERVICIO,
        )
    }

    companion object {
        /** Área de servicio: 10 km desde la Plaza de Armas de San Fernando (tabla area_servicio). */
        val AREA_SERVICIO = AreaServicio(Coordenada(-34.5855, -70.9890), 10_000)

        /** Plaza de Armas de San Fernando: centro del mapa si no hay ubicación. */
        val CENTRO_CIUDAD = Coordenada(-34.5855, -70.9890)
    }
}
