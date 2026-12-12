package cl.entrepatitas.app.ui.componentes

import cl.entrepatitas.app.domain.modelo.Catalogos
import cl.entrepatitas.app.domain.modelo.ClaseReporte
import cl.entrepatitas.app.domain.modelo.EstadoReporte
import cl.entrepatitas.app.domain.modelo.Reporte
import cl.entrepatitas.app.domain.modelo.Sexo
import cl.entrepatitas.app.domain.modelo.TipoReporte

/** Textos derivados de un reporte, con concordancia de género («Perra mestiza · mediana · café»). */
object Textos {

    /** Las etiquetas se guardan sin tildes para compararlas; aquí se restauran para mostrarlas. */
    fun etiqueta(e: String): String = e.split(' ').joinToString(" ") { TILDES[it] ?: it }

    private val TILDES = mapOf(
        "cafe" to "café", "pequeno" to "pequeño", "compania" to "compañía", "mamifero" to "mamífero",
        "carnivoro" to "carnívoro", "cesped" to "césped", "arbol" to "árbol", "fotografia" to "fotografía",
        "anaranjado" to "anaranjado", "habitacion" to "habitación", "vehiculo" to "vehículo",
    )


    private fun femenino(sexo: Sexo) = sexo == Sexo.HEMBRA

    fun especie(especieId: Int, sexo: Sexo): String = when (especieId) {
        Catalogos.GATO -> if (femenino(sexo)) "Gata" else "Gato"
        else -> if (femenino(sexo)) "Perra" else "Perro"
    }

    fun tamano(tamano: String, sexo: Sexo): String {
        val t = tamano.lowercase()
        if (!femenino(sexo)) return t
        return when (t) {
            "pequeño" -> "pequeña"
            "mediano" -> "mediana"
            else -> t
        }
    }

    private fun raza(raza: String?, sexo: Sexo): String? = when {
        raza == null -> null
        raza == "Mestizo" -> if (femenino(sexo)) "mestiza" else "mestizo"
        raza == "Otra raza" -> null
        raza.startsWith("Doméstico") -> raza.lowercase().let { if (femenino(sexo)) it.replace("doméstico", "doméstica") else it }
        else -> raza
    }

    /** Título del reporte: el nombre de la mascota o una descripción breve. */
    fun titulo(r: Reporte): String {
        r.nombreMascota?.takeIf { it.isNotBlank() }?.let { return it }
        val animal = especie(r.especieId, r.sexo)
        val fem = femenino(r.sexo)
        return when (r.clase) {
            ClaseReporte.PERDIDA -> "$animal ${if (fem) "perdida" else "perdido"}"
            ClaseReporte.HALLAZGO_CON_RESPONSABLE -> "$animal ${if (fem) "encontrada" else "encontrado"}"
            ClaseReporte.AVISTAMIENTO -> "$animal ${if (fem) "vista" else "visto"} en la calle"
        }
    }

    /** «Perra mestiza · mediana · café». */
    fun descripcion(r: Reporte): String {
        val primera = listOfNotNull(especie(r.especieId, r.sexo), raza(r.raza, r.sexo)).joinToString(" ")
        return listOf(primera, tamano(r.tamano, r.sexo), r.color.lowercase()).joinToString(" · ")
    }

    /** «Canela · perra mediana» para la hoja inferior del mapa. */
    fun resumen(r: Reporte): String {
        val animal = especie(r.especieId, r.sexo).lowercase()
        val base = "$animal ${tamano(r.tamano, r.sexo)}"
        return r.nombreMascota?.let { "$it · $base" } ?: base.replaceFirstChar { it.uppercase() }
    }

    fun etiquetaEvento(r: Reporte): String = when (r.clase) {
        ClaseReporte.PERDIDA -> "Se perdió"
        ClaseReporte.HALLAZGO_CON_RESPONSABLE -> "Lo encontraron"
        ClaseReporte.AVISTAMIENTO -> "Lo vieron"
    }

    fun etiquetaEstado(r: Reporte): String = when (r.estado) {
        EstadoReporte.ACTIVO -> when (r.clase) {
            ClaseReporte.PERDIDA -> if (femenino(r.sexo)) "Perdida" else "Perdido"
            ClaseReporte.HALLAZGO_CON_RESPONSABLE -> if (femenino(r.sexo)) "Encontrada" else "Encontrado"
            ClaseReporte.AVISTAMIENTO -> "Avistamiento"
        }
        EstadoReporte.REENCONTRADO -> if (r.tipo == TipoReporte.PERDIDA) {
            if (femenino(r.sexo)) "Reencontrada" else "Reencontrado"
        } else "Devuelto"
        EstadoReporte.CADUCADO -> "Caducado"
        EstadoReporte.OCULTO -> "Oculto"
    }

    fun sexo(s: Sexo) = when (s) {
        Sexo.MACHO -> "Macho"
        Sexo.HEMBRA -> "Hembra"
        Sexo.DESCONOCIDO -> "No se sabe"
    }

    fun iniciales(nombre: String): String =
        nombre.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
            .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

    fun porcentaje(valor: Double): String = "${Math.round(valor)} %"

    fun puntos(valor: Double): String =
        if (valor % 1.0 == 0.0) valor.toInt().toString() else "%.1f".format(java.util.Locale.forLanguageTag("es-CL"), valor)

    fun distancia(metros: Int): String = cl.entrepatitas.app.domain.util.Haversine.formatear(metros.toDouble())
}

/** Mensaje tras marcar un reporte como reencontrado o devuelto, según lo que respondió el servidor. */
fun mensajeEntrega(resultado: String?): String = when (resultado) {
    "ESPERANDO" -> "Listo. Cerramos tu reporte y le pedimos a la otra persona que confirme la entrega."
    else -> "¡Qué buena noticia! El reporte quedó cerrado."
}
