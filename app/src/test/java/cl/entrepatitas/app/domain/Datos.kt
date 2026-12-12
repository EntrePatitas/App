package cl.entrepatitas.app.domain

import cl.entrepatitas.app.domain.modelo.AreaServicio
import cl.entrepatitas.app.domain.modelo.Categoria
import cl.entrepatitas.app.domain.modelo.ColorCatalogo
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.RazaCatalogo
import cl.entrepatitas.app.domain.modelo.Sinonimo

/** Datos de prueba con los mismos valores que los catálogos de la base de datos. */
object Datos {
    val AREA = AreaServicio(Coordenada(-34.5855, -70.9890), 10_000)
    val PLAZA_SAN_FERNANDO = Coordenada(-34.5855, -70.9890)
    val SANTIAGO = Coordenada(-33.4489, -70.6693)

    val COLORES = listOf(
        ColorCatalogo(1, "Blanco", 0xF2F0EA), ColorCatalogo(2, "Negro", 0x1E1E1E), ColorCatalogo(3, "Gris", 0x8C8C8C),
        ColorCatalogo(4, "Crema", 0xE6D2A8), ColorCatalogo(5, "Amarillo/anaranjado", 0xD9962B),
        ColorCatalogo(6, "Café", 0x6E4527), ColorCatalogo(7, "Rojo", 0xA3452A),
    )

    val RAZAS = listOf(
        RazaCatalogo(1, 1, "Mestizo", true, false, 1),
        RazaCatalogo(2, 1, "Labrador", false, false, 2),
        RazaCatalogo(50, 2, "Mestizo", true, false, 1),
        RazaCatalogo(52, 2, "Siamés", false, false, 3),
    )

    val SINONIMOS = listOf(
        Sinonimo("perro", Categoria.ESPECIE, 1), Sinonimo("perra", Categoria.ESPECIE, 1), Sinonimo("dog", Categoria.ESPECIE, 1),
        Sinonimo("gato", Categoria.ESPECIE, 2), Sinonimo("gata", Categoria.ESPECIE, 2), Sinonimo("cat", Categoria.ESPECIE, 2),
        Sinonimo("cafe", Categoria.COLOR, 6), Sinonimo("marron", Categoria.COLOR, 6), Sinonimo("chocolate", Categoria.COLOR, 6),
        Sinonimo("plomo", Categoria.COLOR, 3), Sinonimo("gris", Categoria.COLOR, 3), Sinonimo("negro", Categoria.COLOR, 2),
        Sinonimo("blanco", Categoria.COLOR, 1),
        Sinonimo("mediano", Categoria.TAMANO, 2), Sinonimo("mediana", Categoria.TAMANO, 2), Sinonimo("pequeno", Categoria.TAMANO, 1),
        Sinonimo("quiltro", Categoria.RAZA, 1), Sinonimo("labrador", Categoria.RAZA, 2),
    )
}
