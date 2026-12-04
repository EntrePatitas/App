package cl.entrepatitas.app.domain

import cl.entrepatitas.app.domain.modelo.Categoria
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.util.ColorCercano
import cl.entrepatitas.app.domain.util.FormatoFecha
import cl.entrepatitas.app.domain.util.Haversine
import cl.entrepatitas.app.domain.util.NormalizadorTexto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class HaversineTest {
    @Test fun `distancia entre San Fernando y Santiago es cercana a 130 km`() {
        val d = Haversine.distanciaM(Datos.PLAZA_SAN_FERNANDO, Datos.SANTIAGO)
        assertTrue("fue $d", d in 125_000.0..135_000.0)
    }

    @Test fun `distancia de un punto consigo mismo es cero`() {
        assertEquals(0.0, Haversine.distanciaM(Datos.PLAZA_SAN_FERNANDO, Datos.PLAZA_SAN_FERNANDO), 1e-6)
    }

    @Test fun `aproximacion equirrectangular difiere menos de 0,5 por ciento a escala de barrio`() {
        val b = Coordenada(Datos.PLAZA_SAN_FERNANDO.lat + 0.02, Datos.PLAZA_SAN_FERNANDO.lng + 0.02)
        val exacta = Haversine.distanciaM(Datos.PLAZA_SAN_FERNANDO, b)
        val aprox = Haversine.distanciaEquirrectangularM(Datos.PLAZA_SAN_FERNANDO, b)
        assertTrue(kotlin.math.abs(exacta - aprox) / exacta < 0.005)
    }

    @Test fun `formato chileno de distancias`() {
        assertEquals("a menos de 50 m", Haversine.formatear(20.0))
        assertEquals("a 350 m", Haversine.formatear(347.0))
        assertEquals("a 1,2 km", Haversine.formatear(1_200.0))
        assertEquals("a 15 km", Haversine.formatear(15_300.0))
    }
}

class NormalizadorTextoTest {
    @Test fun `limpia tildes, mayusculas y signos`() {
        assertEquals("marron", NormalizadorTexto.limpiar("  Marrón! "))
        assertEquals("cafe claro", NormalizadorTexto.limpiar("Café   claro"))
        assertEquals("", NormalizadorTexto.limpiar(null))
    }

    @Test fun `resuelve sinonimos con y sin matices`() {
        assertEquals(6, NormalizadorTexto.resolver("Marrón", Categoria.COLOR, Datos.SINONIMOS))
        assertEquals(6, NormalizadorTexto.resolver("café oscuro", Categoria.COLOR, Datos.SINONIMOS))
        assertEquals(3, NormalizadorTexto.resolver("Plomo", Categoria.COLOR, Datos.SINONIMOS))
        assertEquals(1, NormalizadorTexto.resolver("Dog", Categoria.ESPECIE, Datos.SINONIMOS))
        assertEquals(1, NormalizadorTexto.resolver("quiltro", Categoria.RAZA, Datos.SINONIMOS))
    }

    @Test fun `sin equivalencia devuelve null`() {
        assertNull(NormalizadorTexto.resolver("azul", Categoria.COLOR, Datos.SINONIMOS))
        assertNull(NormalizadorTexto.resolver("", Categoria.COLOR, Datos.SINONIMOS))
    }

    @Test fun `ambiguedad no se resuelve automaticamente`() {
        assertNull(NormalizadorTexto.resolver("negro blanco", Categoria.COLOR, Datos.SINONIMOS))
    }

    @Test fun `interpreta la busqueda en lenguaje natural`() {
        val r = NormalizadorTexto.interpretar("Perra café mediana", Datos.SINONIMOS)
        assertEquals(mapOf(Categoria.ESPECIE to 1, Categoria.COLOR to 6, Categoria.TAMANO to 2), r.valores)
        assertTrue(r.noReconocidas.isEmpty())
        assertFalse(r.ambigua)
    }

    @Test fun `marca palabras no reconocidas y ambiguedad`() {
        val r = NormalizadorTexto.interpretar("gato negro blanco volador", Datos.SINONIMOS)
        assertEquals(2, r.valores[Categoria.ESPECIE])
        assertTrue(r.ambigua)
        assertTrue("volador" in r.noReconocidas)
    }
}

class ColorCercanoTest {
    @Test fun `asigna el color del catalogo mas cercano en CIELAB`() {
        assertEquals(6, ColorCercano.masCercano(0x7A4B2A, Datos.COLORES)?.id)   // café
        assertEquals(2, ColorCercano.masCercano(0x101010, Datos.COLORES)?.id)   // negro
        assertEquals(1, ColorCercano.masCercano(0xFFFFFF, Datos.COLORES)?.id)   // blanco
        assertEquals(3, ColorCercano.masCercano(0x909090, Datos.COLORES)?.id)   // gris
        assertEquals(5, ColorCercano.masCercano(0xE0A030, Datos.COLORES)?.id)   // amarillo/anaranjado
    }

    @Test fun `lista vacia devuelve null`() {
        assertNull(ColorCercano.masCercano(0x123456, emptyList()))
    }
}

class FormatoFechaTest {
    private fun instante(texto: String) = LocalDateTime.parse(texto).atZone(FormatoFecha.ZONA).toInstant()
    private val ahora = instante("2026-11-26T20:00")

    @Test fun `dia y hora relativos`() {
        assertEquals("hoy, 18:30", FormatoFecha.diaYHora(instante("2026-11-26T18:30"), ahora))
        assertEquals("ayer, 09:10", FormatoFecha.diaYHora(instante("2026-11-25T09:10"), ahora))
        assertEquals("20 nov, 07:05", FormatoFecha.diaYHora(instante("2026-11-20T07:05"), ahora))
    }

    @Test fun `hace cuanto`() {
        assertEquals("Ahora", FormatoFecha.haceCuanto(ahora, ahora))
        assertEquals("Hace 5 min", FormatoFecha.haceCuanto(ahora.minusSeconds(300), ahora))
        assertEquals("Hace 2 h", FormatoFecha.haceCuanto(ahora.minusSeconds(7_200), ahora))
        assertEquals("Hace 3 días", FormatoFecha.haceCuanto(ahora.minusSeconds(3 * 86_400), ahora))
    }

    @Test fun `vigencia del reporte`() {
        assertEquals("Quedan 29 días", FormatoFecha.quedan(instante("2026-12-25T20:00"), ahora))
        assertEquals("Queda 1 día", FormatoFecha.quedan(instante("2026-11-27T10:00"), ahora))
        assertEquals("Vence hoy", FormatoFecha.quedan(instante("2026-11-26T23:00"), ahora))
    }
}
