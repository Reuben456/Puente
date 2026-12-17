package com.joy.puente

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

/** Literal translation + language detection, fully on-device via ML Kit. */
class OfflineTranslator {
    private val enEs = Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(Lang.EN.mlkit).setTargetLanguage(Lang.ES.mlkit).build()
    )
    private val esEn = Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(Lang.ES.mlkit).setTargetLanguage(Lang.EN.mlkit).build()
    )
    private val langId = LanguageIdentification.getClient(
        LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.3f).build()
    )
    private val modelManager = RemoteModelManager.getInstance()
    private val cache = ConcurrentHashMap<String, String>()

    private fun client(from: Lang): Translator = if (from == Lang.EN) enEs else esEn

    suspend fun modelsReady(): Boolean {
        val downloaded = modelManager.getDownloadedModels(TranslateRemoteModel::class.java).await()
        val codes = downloaded.map { it.language }.toSet()
        return Lang.ES.mlkit in codes && Lang.EN.mlkit in codes
    }

    /** One-time ~30 MB download per language; everything after this works in airplane mode. */
    suspend fun downloadModels() {
        val conditions = DownloadConditions.Builder().build()
        enEs.downloadModelIfNeeded(conditions).await()
        esEn.downloadModelIfNeeded(conditions).await()
    }

    suspend fun translate(text: String, from: Lang): String {
        if (text.isBlank()) return ""
        val key = "${from.short}|$text"
        cache[key]?.let { return it }
        val out = client(from).translate(text).await()
        if (cache.size > 2000) cache.clear()
        cache[key] = out
        return out
    }

    /** Returns EN or ES, or null if the text is neither / too short to tell. */
    suspend fun detect(text: String): Lang? {
        if (text.isBlank()) return null
        val candidates = langId.identifyPossibleLanguages(text).await()
        for (c in candidates) {
            when (c.languageTag) {
                "en" -> return Lang.EN
                "es" -> return Lang.ES
            }
        }
        return guessBySpanishMarkers(text)
    }

    private fun guessBySpanishMarkers(text: String): Lang? {
        if (text.any { it in "ñáéíóúü¿¡" }) return Lang.ES
        val words = text.lowercase().split(Regex("[^\\p{L}]+")).toSet()
        val es = setOf("el", "la", "los", "las", "de", "que", "y", "es", "por", "para", "con", "una", "un", "está", "pero", "muy", "qué", "hola")
        val en = setOf("the", "and", "is", "of", "to", "for", "with", "a", "are", "this", "that", "you", "it", "hello", "what")
        val e = words.count { it in es }
        val n = words.count { it in en }
        return when { e > n -> Lang.ES; n > e -> Lang.EN; else -> null }
    }
}
