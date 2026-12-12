package cl.entrepatitas.app.domain

import cl.entrepatitas.app.domain.modelo.BorradorReporte
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.Coordenada
import cl.entrepatitas.app.domain.modelo.TipoReporte
import cl.entrepatitas.app.domain.util.ErrorReporte
import cl.entrepatitas.app.domain.util.PasoAsistente
import cl.entrepatitas.app.domain.util.ReglasAsistente
import cl.entrepatitas.app.domain.util.ValidadorReporte
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class ValidadorReporteTest {
    private val ahora = Instant.parse("2026-11-26T21:30:00Z")
    private val completo = BorradorReporte(
        clase = ClaseReporte.PERDIDA, especieId = 1, colorId = 6, tamanoId = 2,
        fechaEvento = ahora.minus(Duration.ofHours(2)), ubicacion = Datos.PLAZA_SAN_FERNANDO,
    )

    @Test fun `reporte de perdida completo no tiene errores`() {
        assertTrue(ValidadorReporte.validar(completo, Datos.RAZAS, Datos.AREA, ahora).isEmpty())
    }

    @Test fun `faltan datos obligatorios`() {
        val e = ValidadorReporte.validar(BorradorReporte(), Datos.RAZAS, Datos.AREA, ahora)
        assertTrue(e.containsAll(listOf(ErrorReporte.SIN_CLASE, ErrorReporte.SIN_ESPECIE, ErrorReporte.SIN_COLOR,
            ErrorReporte.SIN_TAMANO, ErrorReporte.SIN_FECHA, ErrorReporte.SIN_UBICACION)))
    }

    @Test fun `hallazgo exige foto y la perdida no`() {
        val hallazgo = completo.copy(clase = ClaseReporte.HALLAZGO_CON_RESPONSABLE)
        assertTrue(ErrorReporte.SIN_FOTO in ValidadorReporte.validarRasgos(hallazgo, Datos.RAZAS))
        assertFalse(ErrorReporte.SIN_FOTO in ValidadorReporte.validarRasgos(hallazgo.copy(cantidadFotos = 1), Datos.RAZAS))
        assertFalse(ErrorReporte.SIN_FOTO in ValidadorReporte.validarRasgos(completo, Datos.RAZAS))
    }

    @Test fun `maximo tres fotos`() {
        assertTrue(ErrorReporte.DEMASIADAS_FOTOS in ValidadorReporte.validarRasgos(completo.copy(cantidadFotos = 4), Datos.RAZAS))
    }

    @Test fun `fecha futura se rechaza con tolerancia de 5 minutos`() {
        assertTrue(ErrorReporte.FECHA_FUTURA in ValidadorReporte.validarLugarYFecha(
            completo.copy(fechaEvento = ahora.plus(Duration.ofMinutes(10))), Datos.AREA, ahora))
        assertTrue(ValidadorReporte.validarLugarYFecha(
            completo.copy(fechaEvento = ahora.plus(Duration.ofMinutes(3))), Datos.AREA, ahora).isEmpty())
    }

    @Test fun `punto fuera del area de servicio (RNF-08)`() {
        assertTrue(ErrorReporte.FUERA_DEL_AREA in ValidadorReporte.validarLugarYFecha(completo.copy(ubicacion = Datos.SANTIAGO), Datos.AREA, ahora))
        assertTrue(ValidadorReporte.dentroDelArea(-34.60, -70.95, Datos.AREA))   // a unos 4 km de la Plaza de Armas
        assertFalse(ValidadorReporte.dentroDelArea(-34.68, -71.02, Datos.AREA))  // Puente Negro: fuera de los 10 km
        assertFalse(ValidadorReporte.dentroDelArea(-33.45, -70.67, Datos.AREA))
    }

    @Test fun `el pin debe quedar a menos de 3 km de quien publica`() {
        val yo = cl.entrepatitas.app.domain.modelo.Coordenada(-34.5855, -70.9890)
        val cerca = completo.copy(ubicacion = cl.entrepatitas.app.domain.modelo.Coordenada(-34.5900, -70.9800))
        val lejos = completo.copy(ubicacion = cl.entrepatitas.app.domain.modelo.Coordenada(-34.6400, -70.9890))
        assertFalse(ErrorReporte.LEJOS_DE_TI in ValidadorReporte.validarLugarYFecha(cerca, Datos.AREA, ahora, yo))
        assertTrue(ErrorReporte.LEJOS_DE_TI in ValidadorReporte.validarLugarYFecha(lejos, Datos.AREA, ahora, yo))
        assertFalse(ErrorReporte.LEJOS_DE_TI in ValidadorReporte.validarLugarYFecha(lejos, Datos.AREA, ahora))
    }

    @Test fun `raza debe corresponder a la especie`() {
        assertTrue(ErrorReporte.RAZA_NO_CORRESPONDE in ValidadorReporte.validarRasgos(completo.copy(razaId = 52), Datos.RAZAS))
        assertFalse(ErrorReporte.RAZA_NO_CORRESPONDE in ValidadorReporte.validarRasgos(completo.copy(razaId = 2), Datos.RAZAS))
    }

    @Test fun `nombre de hasta 30 caracteres`() {
        assertTrue(ErrorReporte.NOMBRE_LARGO in ValidadorReporte.validarRasgos(completo.copy(nombreMascota = "x".repeat(31)), Datos.RAZAS))
    }

    @Test fun `clase define tipo y responsable`() {
        assertEquals(TipoReporte.PERDIDA, completo.tipo)
        assertNull(completo.conResponsable)
        assertEquals(true, completo.copy(clase = ClaseReporte.HALLAZGO_CON_RESPONSABLE).conResponsable)
        assertEquals(false, completo.copy(clase = ClaseReporte.AVISTAMIENTO).conResponsable)
        assertEquals(TipoReporte.HALLAZGO, completo.copy(clase = ClaseReporte.AVISTAMIENTO).tipo)
    }
}

class ReglasAsistenteTest {
    @Test fun `no avanza sin elegir que paso`() {
        assertFalse(ReglasAsistente.puedeAvanzar(PasoAsistente.QUE_PASO, BorradorReporte(), Datos.RAZAS))
        assertTrue(ReglasAsistente.puedeAvanzar(PasoAsistente.QUE_PASO, BorradorReporte(clase = ClaseReporte.PERDIDA), Datos.RAZAS))
    }

    @Test fun `paso de fotos exige especie, color, tamano y foto en hallazgos`() {
        val b = BorradorReporte(clase = ClaseReporte.AVISTAMIENTO, especieId = 1, colorId = 6, tamanoId = 2)
        assertEquals(listOf(ErrorReporte.SIN_FOTO), ReglasAsistente.erroresDelPaso(PasoAsistente.FOTOS_Y_RASGOS, b, Datos.RAZAS))
        assertTrue(ReglasAsistente.puedeAvanzar(PasoAsistente.FOTOS_Y_RASGOS, b.copy(cantidadFotos = 1), Datos.RAZAS))
    }

    @Test fun `orden de los pasos`() {
        assertEquals(PasoAsistente.FOTOS_Y_RASGOS, ReglasAsistente.siguiente(PasoAsistente.QUE_PASO))
        assertNull(ReglasAsistente.siguiente(PasoAsistente.LUGAR_Y_FECHA))
        assertNull(ReglasAsistente.anterior(PasoAsistente.QUE_PASO))
        assertEquals(4, ReglasAsistente.total)
    }

    @Test fun `titulos segun la clase`() {
        assertEquals("¿Puedes cuidarlo por ahora?", ReglasAsistente.tituloDetalles(ClaseReporte.AVISTAMIENTO))
        assertEquals("¿Dónde y cuándo se perdió?", ReglasAsistente.tituloLugar(ClaseReporte.PERDIDA))
    }

    @Test fun `solo los hallazgos revisan coincidencias antes de publicar`() {
        assertTrue(ReglasAsistente.revisaCoincidenciasAntes(ClaseReporte.HALLAZGO_CON_RESPONSABLE))
        assertFalse(ReglasAsistente.revisaCoincidenciasAntes(ClaseReporte.PERDIDA))
    }

    @Suppress("unused") private val punto = Coordenada(0.0, 0.0)
}
