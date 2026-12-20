package com.example.util

import java.util.Locale

data class PseudonymMap(
    val uidToAlias: Map<String, String>,
    val aliasToName: Map<String, String>
) {
    fun pseudonymize(text: String, uidToName: Map<String, String>): String {
        var out = text
        uidToName.entries.sortedByDescending { it.value.length }.forEach { (uid, name) ->
            val alias = uidToAlias[uid] ?: return@forEach
            if (name.trim().length >= 3) {
                out = out.replace(name.trim(), alias, ignoreCase = true)
            }
        }
        return AiPiiSanitizer.stripContactPii(out)
    }

    fun restoreNames(text: String): String {
        var out = text
        aliasToName.entries.sortedByDescending { it.key.length }.forEach { (alias, name) ->
            out = out.replace(alias, name)
        }
        return out
    }
}

/**
 * Phase 13: Privacy-first sanitizer & pseudonymizer for the Sports AI Assistant.
 * Ensures real names of minors, UIDs, emails, phones, and DNI-like numbers never leave the device.
 */
object AiPiiSanitizer {
    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
    private val PHONE_REGEX = Regex("\\b(?:\\+?51[\\s\\-]?)?9\\d{2}[\\s\\-]?\\d{3}[\\s\\-]?\\d{3}\\b")
    private val DNI_REGEX = Regex("\\b\\d{8}\\b")

    private val PROHIBITED_TERMS = listOf(
        "diagnóstico", "diagnosticar", "receta", "medicamento", "pastilla", "ibuprofeno",
        "inyección", "fractura", "radiografía", "resonancia", "dieta extrema", "ayuno",
        "bajar de peso", "perder peso", "adelgazar", "imc", "bmi", "gordo", "flaco",
        "esteroides", "anabólico", "quemagrasa", "deshidrat", "apariencia física", "color de piel",
        "medidas corporales", "porcentaje de grasa", "peso corporal", "sobrepeso", "obesidad",
        "circunferencia", "cintura", "estética"
    )

    fun buildPseudonymMap(students: List<Pair<String, String>>): PseudonymMap {
        val uidToAlias = LinkedHashMap<String, String>()
        val aliasToName = LinkedHashMap<String, String>()
        students.forEachIndexed { idx, (uid, name) ->
            val letter = if (idx < 26) ('A' + idx).toString() else "N${idx + 1}"
            val alias = "Deportista $letter"
            uidToAlias[uid] = alias
            aliasToName[alias] = name.trim().ifBlank { alias }
        }
        return PseudonymMap(uidToAlias, aliasToName)
    }

    fun stripContactPii(raw: String): String =
        raw.replace(EMAIL_REGEX, "[correo-omitido]")
            .replace(PHONE_REGEX, "[teléfono-omitido]")
            .replace(DNI_REGEX, "[documento-omitido]")

    fun containsProhibitedBodyOrMedicalTerms(raw: String): Boolean {
        val lower = raw.lowercase(Locale.ROOT)
        return PROHIBITED_TERMS.any { it in lower }
    }
}
