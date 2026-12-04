package cl.entrepatitas.app.domain.modelo

// Catálogos cerrados (Informe 2, «Catálogos cerrados y área de servicio»).

enum class Categoria { ESPECIE, COLOR, TAMANO, RAZA }

data class ItemCatalogo(val id: Int, val nombre: String)

data class ColorCatalogo(val id: Int, val nombre: String, val rgb: Int)

data class TamanoCatalogo(val id: Int, val nombre: String, val orden: Int, val rangoPerro: String, val rangoGato: String)

data class RazaCatalogo(
    val id: Int,
    val especieId: Int,
    val nombre: String,
    val esMestizo: Boolean,
    val esOtra: Boolean,
    val orden: Int,
)

data class Sinonimo(val termino: String, val categoria: Categoria, val valorId: Int)

data class Catalogos(
    val especies: List<ItemCatalogo>,
    val colores: List<ColorCatalogo>,
    val tamanos: List<TamanoCatalogo>,
    val razas: List<RazaCatalogo>,
    val sinonimos: List<Sinonimo>,
    val area: AreaServicio,
) {
    fun especie(id: Int?) = especies.firstOrNull { it.id == id }
    fun color(id: Int?) = colores.firstOrNull { it.id == id }
    fun tamano(id: Int?) = tamanos.firstOrNull { it.id == id }
    fun raza(id: Int?) = razas.firstOrNull { it.id == id }
    fun razasDe(especieId: Int?) = razas.filter { it.especieId == especieId }.sortedBy { it.orden }

    companion object {
        const val PERRO = 1
        const val GATO = 2
    }
}
