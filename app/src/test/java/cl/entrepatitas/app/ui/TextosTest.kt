package cl.entrepatitas.app.ui

import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.EstadoReporte
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.modelo.Sexo
import cl.entrepatitas.app.domain.modelo.TipoReporte
import cl.entrepatitas.app.ui.componentes.Textos
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class TextosTest {
    private fun reporte(tipo: TipoReporte, sexo: Sexo, nombre: String? = null, responsable: Boolean? = null, raza: String? = "Mestizo") = Reporte(
        id = "1", tipo = tipo, especieId = 1, especie = "Perro", colorId = 6, color = "Café", tamanoId = 2, tamano = "Mediano",
        razaId = 1, raza = raza, sexo = sexo, nombreMascota = nombre, conResponsable = responsable, fechaEvento = Instant.EPOCH,
        ubicacionAprox = Coordenada(0.0, 0.0), estado = EstadoReporte.ACTIVO, caducaEn = Instant.EPOCH, creadoEn = Instant.EPOCH,
        esMio = false, fotos = emptyList(), etiquetas = emptyList(),
    )

    @Test fun `descripcion con concordancia de genero`() {
        assertEquals("Perra mestiza · mediana · café", Textos.descripcion(reporte(TipoReporte.PERDIDA, Sexo.HEMBRA, "Canela")))
        assertEquals("Perro mestizo · mediano · café", Textos.descripcion(reporte(TipoReporte.PERDIDA, Sexo.MACHO)))
    }

    @Test fun `resumen y titulo`() {
        assertEquals("Canela · perra mediana", Textos.resumen(reporte(TipoReporte.PERDIDA, Sexo.HEMBRA, "Canela")))
        assertEquals("Perro encontrado", Textos.titulo(reporte(TipoReporte.HALLAZGO, Sexo.MACHO, responsable = true)))
        assertEquals("Perra vista en la calle", Textos.titulo(reporte(TipoReporte.HALLAZGO, Sexo.HEMBRA, responsable = false)))
    }

    @Test fun `etiqueta de estado`() {
        assertEquals("Perdida", Textos.etiquetaEstado(reporte(TipoReporte.PERDIDA, Sexo.HEMBRA)))
        assertEquals("Avistamiento", Textos.etiquetaEstado(reporte(TipoReporte.HALLAZGO, Sexo.MACHO, responsable = false)))
    }

    @Test fun `iniciales y porcentajes`() {
        assertEquals("FR", Textos.iniciales("Francisca R."))
        assertEquals("80 %", Textos.porcentaje(80.1))
        assertEquals("7,5", Textos.puntos(7.5))
        assertEquals("30", Textos.puntos(30.0))
    }
}
