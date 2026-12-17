package com.joy.puente

import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale

enum class Lang(val mlkit: String, val label: String, val short: String, val speechTag: String) {
    EN(TranslateLanguage.ENGLISH, "English", "EN", "en-US"),
    ES(TranslateLanguage.SPANISH, "Spanish", "ES", "es-ES");

    val other: Lang get() = if (this == EN) ES else EN

    fun locale(variant: SpanishVariant): Locale = when (this) {
        EN -> Locale.US
        ES -> if (variant == SpanishVariant.SPAIN) Locale("es", "ES") else Locale("es", "MX")
    }
}

/** Which direction the user wants. AUTO picks the direction from the detected source language. */
enum class Direction(val label: String) {
    AUTO("Auto"), EN_TO_ES("EN → ES"), ES_TO_EN("ES → EN");

    fun next() = entries[(ordinal + 1) % entries.size]
}

enum class Tone(val label: String) { NEUTRAL("Neutral"), CASUAL("Casual"), FORMAL("Formal") }

enum class SpanishVariant(val label: String) { LATAM("Latin America"), SPAIN("Spain") }
