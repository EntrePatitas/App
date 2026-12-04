package cl.entrepatitas.app.domain.util

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Formatos de fecha en español de Chile, en la zona horaria de San Fernando. */
object FormatoFecha {
    val ZONA: ZoneId = ZoneId.of("America/Santiago")
    private val LOCALE: Locale = Locale.forLanguageTag("es-CL")
    private val HORA = DateTimeFormatter.ofPattern("HH:mm", LOCALE)
    private val DIA_MES = DateTimeFormatter.ofPattern("d MMM", LOCALE)
    private val DIA_MES_ANIO = DateTimeFormatter.ofPattern("d MMM yyyy", LOCALE)
    private val MES_ANIO = DateTimeFormatter.ofPattern("MMM yyyy", LOCALE)

    private fun mes(texto: String) = texto.replace(".", "")

    /** «hoy, 18:30», «ayer, 09:10», «26 nov, 18:30». */
    fun diaYHora(instante: Instant, ahora: Instant = Instant.now()): String {
        val fecha = instante.atZone(ZONA)
        val hoy = ahora.atZone(ZONA).toLocalDate()
        val dia = when (fecha.toLocalDate()) {
            hoy -> "hoy"
            hoy.minusDays(1) -> "ayer"
            else -> mes(fecha.format(if (fecha.year == hoy.year) DIA_MES else DIA_MES_ANIO))
        }
        return "$dia, ${fecha.format(HORA)}"
    }

    /** «26 nov» o «26 nov 2025». */
    fun dia(instante: Instant, ahora: Instant = Instant.now()): String {
        val fecha = instante.atZone(ZONA)
        val anio = ahora.atZone(ZONA).year
        return mes(fecha.format(if (fecha.year == anio) DIA_MES else DIA_MES_ANIO))
    }

    fun dia(fecha: LocalDate): String = mes(fecha.format(DIA_MES_ANIO))

    /** «nov 2026» para «Miembro desde». */
    fun mesYAnio(instante: Instant): String = mes(instante.atZone(ZONA).format(MES_ANIO))

    /** Hora o día corto para listas de chats: «10:21», «Ayer», «26 nov». */
    fun corto(instante: Instant, ahora: Instant = Instant.now()): String {
        val fecha = instante.atZone(ZONA)
        val hoy = ahora.atZone(ZONA).toLocalDate()
        return when (fecha.toLocalDate()) {
            hoy -> fecha.format(HORA)
            hoy.minusDays(1) -> "Ayer"
            else -> mes(fecha.format(DIA_MES))
        }
    }

    fun hora(instante: Instant): String = instante.atZone(ZONA).format(HORA)

    /** «Hace 5 min», «Hace 2 h», «Hace 3 días», «Nueva». */
    fun haceCuanto(instante: Instant, ahora: Instant = Instant.now()): String {
        val d = Duration.between(instante, ahora)
        return when {
            d.toMinutes() < 1 -> "Ahora"
            d.toMinutes() < 60 -> "Hace ${d.toMinutes()} min"
            d.toHours() < 24 -> "Hace ${d.toHours()} h"
            d.toDays() == 1L -> "Hace 1 día"
            else -> "Hace ${d.toDays()} días"
        }
    }

    /** «Quedan 29 días», «Queda 1 día», «Vence hoy». */
    fun quedan(caduca: Instant, ahora: Instant = Instant.now()): String {
        val dias = ChronoUnit.DAYS.between(ahora.atZone(ZONA).toLocalDate(), caduca.atZone(ZONA).toLocalDate())
        return when {
            dias <= 0 -> "Vence hoy"
            dias == 1L -> "Queda 1 día"
            else -> "Quedan $dias días"
        }
    }
}
