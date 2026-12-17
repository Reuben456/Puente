package com.joy.puente

import android.util.Log
import com.google.mlkit.genai.common.FeatureStatus

enum class EnginePref(val label: String) { AUTO("Auto"), NANO("Gemini Nano"), LOCAL("Imported model"), OFF("Off (literal only)") }

data class TranslationResult(
    val source: String,
    val from: Lang,
    val literal: String,
    val natural: String,
    val engine: String?,        // null = no AI used
    val idioms: List<IdiomHit>,
    val aiNote: String? = null, // why the AI result was not used, if it wasn't
) {
    val to: Lang get() = from.other
    val changed: Boolean get() = engine != null && normalize(natural) != normalize(literal)

    private fun normalize(s: String) = s.lowercase().replace(Regex("[\\p{Punct}¿¡\\s]+"), " ").trim()
}

/**
 * The "intelligence" pipeline:
 *  1. detect the language,
 *  2. spot idioms from the phrasebook and paraphrase them so the literal engine gets the meaning,
 *  3. get a fast literal draft from ML Kit,
 *  4. ask an on-device LLM to keep the draft if it's natural, or rewrite it if it's awkward,
 *  5. sanity-check the LLM output and fall back to the draft if it looks wrong.
 */
class SmartTranslator(
    private val offline: OfflineTranslator,
    private val nano: GeminiNanoRefiner,
    private val local: LocalLlmRefiner,
) {
    private var nanoAvailable: Boolean? = null

    suspend fun refreshNano(): Int {
        val s = nano.status()
        nanoAvailable = s == FeatureStatus.AVAILABLE
        return s
    }

    suspend fun pickRefiner(pref: EnginePref): Refiner? {
        if (nanoAvailable == null) refreshNano()
        return when (pref) {
            EnginePref.OFF -> null
            EnginePref.NANO -> nano.takeIf { nanoAvailable == true }
            EnginePref.LOCAL -> local.takeIf { it.isInstalled() }
            EnginePref.AUTO -> when {
                nanoAvailable == true -> nano
                local.isInstalled() -> local
                else -> null
            }
        }
    }

    suspend fun resolveSource(text: String, direction: Direction): Lang = when (direction) {
        Direction.EN_TO_ES -> Lang.EN
        Direction.ES_TO_EN -> Lang.ES
        Direction.AUTO -> offline.detect(text) ?: Lang.EN
    }

    /** Fast path used for live camera frames: phrasebook + ML Kit only. */
    suspend fun quick(text: String, from: Lang): String {
        val hits = Idioms.find(text, from)
        Idioms.wholePhrase(text, hits)?.let { return it }
        return offline.translate(Idioms.paraphrase(text, hits), from)
    }

    suspend fun translate(
        text: String,
        from: Lang,
        pref: EnginePref,
        tone: Tone,
        variant: SpanishVariant,
    ): TranslationResult {
        val hits = Idioms.find(text, from)
        val literal = Idioms.wholePhrase(text, hits) ?: offline.translate(Idioms.paraphrase(text, hits), from)
        val refiner = pickRefiner(pref)
            ?: return TranslationResult(text, from, literal, literal, null, hits)

        return try {
            val chunks = chunk(text)
            val natural = if (chunks.size == 1) {
                refineOne(refiner, text, literal, from, hits, tone, variant)
            } else {
                val parts = mutableListOf<String>()
                for (c in chunks) {
                    val cHits = Idioms.find(c, from)
                    val cLit = offline.translate(Idioms.paraphrase(c, cHits), from)
                    parts += refineOne(refiner, c, cLit, from, cHits, tone, variant) ?: cLit
                }
                parts.joinToString("\n\n")
            }
            if (natural == null) {
                TranslationResult(text, from, literal, literal, null, hits, aiNote = "AI answer looked off, kept the literal translation")
            } else {
                TranslationResult(text, from, literal, natural, refiner.name, hits)
            }
        } catch (t: Throwable) {
            Log.w("SmartTranslator", "Refine failed", t)
            TranslationResult(text, from, literal, literal, null, hits, aiNote = "AI unavailable: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private suspend fun refineOne(
        refiner: Refiner, text: String, literal: String, from: Lang,
        hits: List<IdiomHit>, tone: Tone, variant: SpanishVariant,
    ): String? {
        val prompt = Prompts.refine(text, from, literal, hits, tone, variant)
        val out = Prompts.clean(refiner.generate(prompt), from.other)
        return out.takeIf { looksValid(it, literal, from.other) }
    }

    /** Guards against hallucinations: empty output, runaway length, or the wrong language. */
    private suspend fun looksValid(out: String, literal: String, to: Lang): Boolean {
        if (out.isBlank()) return false
        val ratio = out.length.toFloat() / literal.length.coerceAtLeast(1)
        if (literal.length > 12 && (ratio > 3f || ratio < 0.33f)) return false
        if (out.length > 20) {
            val detected = offline.detect(out)
            if (detected != null && detected != to) return false
        }
        return true
    }

    private fun chunk(text: String, max: Int = 700): List<String> {
        if (text.length <= max) return listOf(text)
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        for (para in text.split(Regex("\\n\\s*\\n"))) {
            if (cur.isNotEmpty() && cur.length + para.length > max) { out += cur.toString(); cur.clear() }
            if (para.length > max) {
                para.split(Regex("(?<=[.!?])\\s+")).forEach { s ->
                    if (cur.isNotEmpty() && cur.length + s.length > max) { out += cur.toString(); cur.clear() }
                    cur.append(s).append(' ')
                }
            } else {
                if (cur.isNotEmpty()) cur.append("\n\n")
                cur.append(para)
            }
        }
        if (cur.isNotBlank()) out += cur.toString().trim()
        return out
    }
}
