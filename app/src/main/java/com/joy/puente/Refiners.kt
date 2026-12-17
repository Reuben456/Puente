package com.joy.puente

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** An on-device LLM that rewrites a literal draft into natural phrasing. */
interface Refiner {
    val name: String
    suspend fun generate(prompt: String): String
}

// ---------------------------------------------------------------------------------------------
// Gemini Nano through Android AICore (ML Kit GenAI Prompt API). Zero setup when the phone
// supports it; on unsupported devices checkStatus() reports UNAVAILABLE and we fall back.
// ---------------------------------------------------------------------------------------------
class GeminiNanoRefiner : Refiner {
    override val name = "Gemini Nano"
    private var model: GenerativeModel? = null

    private fun client(): GenerativeModel = model ?: Generation.getClient().also { model = it }

    /** One of FeatureStatus.AVAILABLE / DOWNLOADABLE / DOWNLOADING / UNAVAILABLE. */
    suspend fun status(): Int = try {
        client().checkStatus()
    } catch (t: Throwable) {
        Log.w(TAG, "Gemini Nano status check failed", t)
        FeatureStatus.UNAVAILABLE
    }

    fun download(): Flow<String> = client().download().map {
        when (it) {
            is DownloadStatus.DownloadStarted -> "Starting download…"
            is DownloadStatus.DownloadProgress -> "Downloading… ${it.totalBytesDownloaded / 1_000_000} MB"
            is DownloadStatus.DownloadCompleted -> "Ready"
            is DownloadStatus.DownloadFailed -> "Failed: ${it.e.message}"
            else -> ""
        }
    }

    override suspend fun generate(prompt: String): String =
        client().generateContent(prompt).candidates.firstOrNull()?.text.orEmpty()

    companion object { private const val TAG = "GeminiNano" }
}

// ---------------------------------------------------------------------------------------------
// Any MediaPipe .task LLM the user imports (Gemma 3n E2B, Gemma 3 1B, …). Runs on the Pixel's
// GPU when possible, CPU otherwise. Fully offline once the file is on the phone.
// ---------------------------------------------------------------------------------------------
class LocalLlmRefiner(private val context: Context) : Refiner {
    override val name: String get() = modelFile()?.nameWithoutExtension ?: "Local model"

    private var engine: LlmInference? = null
    private var loadedPath: String? = null
    private val lock = Mutex()

    fun modelDir(): File = File(context.filesDir, "llm").apply { mkdirs() }

    fun modelFile(): File? = modelDir().listFiles()
        ?.firstOrNull { it.isFile && (it.extension == "task" || it.extension == "litertlm") && it.length() > 0 }

    fun isInstalled() = modelFile() != null

    suspend fun warmUp() = lock.withLock { withContext(Dispatchers.IO) { ensureEngine() } }

    fun unload() {
        engine?.close(); engine = null; loadedPath = null
    }

    private fun ensureEngine(): LlmInference {
        val file = modelFile() ?: error("No model imported")
        engine?.let { if (loadedPath == file.path) return it }
        unload()
        fun build(backend: LlmInference.Backend) = LlmInference.createFromOptions(
            context,
            LlmInference.LlmInferenceOptions.builder()
                .setModelPath(file.path)
                .setMaxTokens(1024)
                .setMaxTopK(40)
                .setPreferredBackend(backend)
                .build()
        )
        val e = try {
            build(LlmInference.Backend.GPU)
        } catch (t: Throwable) {
            Log.w(TAG, "GPU backend failed, using CPU", t)
            build(LlmInference.Backend.CPU)
        }
        engine = e; loadedPath = file.path
        return e
    }

    override suspend fun generate(prompt: String): String = lock.withLock {
        withContext(Dispatchers.IO) {
            val llm = ensureEngine()
            val session = LlmInferenceSession.createFromOptions(
                llm,
                LlmInferenceSession.LlmInferenceSessionOptions.builder()
                    .setTemperature(0.2f)
                    .setTopK(20)
                    .setTopP(0.9f)
                    .build()
            )
            try {
                session.addQueryChunk(prompt)
                session.generateResponse()
            } finally {
                session.close()
            }
        }
    }

    companion object { private const val TAG = "LocalLlm" }
}

// ---------------------------------------------------------------------------------------------
// Prompt + output cleanup shared by every engine.
// ---------------------------------------------------------------------------------------------
object Prompts {
    fun refine(
        text: String,
        from: Lang,
        literal: String,
        hits: List<IdiomHit>,
        tone: Tone,
        variant: SpanishVariant,
    ): String = buildString {
        val to = from.other
        val target = if (to == Lang.ES) "${variant.label} Spanish" else "natural American English"
        appendLine("You are a professional ${from.label}-to-${to.label} translator and a native $target speaker.")
        appendLine("Translate the ${from.label} text into $target the way a real person would actually say it.")
        appendLine("Rules:")
        appendLine("- Translate the meaning, not word by word. Idioms, slang and set phrases must become the natural equivalent.")
        appendLine("- If the draft below is already correct and natural, keep it as is.")
        appendLine("- If the draft is awkward, too literal, or wrong, fix it.")
        appendLine("- Keep names, numbers, prices, addresses and brand names exactly.")
        appendLine("- Keep the same line breaks and roughly the same length.")
        when (tone) {
            Tone.CASUAL -> appendLine(if (to == Lang.ES) "- Use a friendly, casual tone (tú)." else "- Use a friendly, casual tone.")
            Tone.FORMAL -> appendLine(if (to == Lang.ES) "- Use a polite, formal tone (usted)." else "- Use a polite, formal tone.")
            Tone.NEUTRAL -> appendLine("- Match the tone of the original.")
        }
        appendLine("- Output ONLY the translation. No quotes, notes or explanations.")
        if (hits.isNotEmpty()) {
            appendLine()
            appendLine("Idiom hints:")
            hits.forEach { appendLine("- \"${it.idiom.phrase}\" means \"${it.idiom.plain}\"; natural ${to.label}: \"${it.idiom.equivalent}\"") }
        }
        appendLine()
        appendLine("Draft (machine translation, may be too literal): $literal")
        appendLine()
        appendLine("${from.label}: $text")
        append("${to.label}:")
    }

    /** Small models like to add labels, quotes, or commentary. Strip all of that. */
    fun clean(raw: String, to: Lang): String {
        var s = raw.trim()
        s = s.removePrefix("```").removeSuffix("```").trim()
        listOf("${to.label} translation:", "Translation:", "Traducción:", "${to.label}:", "Español:", "Inglés:")
            .forEach { p -> if (s.startsWith(p, ignoreCase = true)) s = s.substring(p.length).trim() }
        // Drop anything after the model starts explaining itself.
        val stopMarkers = listOf("\n\nNote", "\n\n(", "\n\nExplanation", "\n\nNota", "\n\n**", "\n\nThis translation", "\n\nEsta traducción", "\nNote:", "\nNota:")
        stopMarkers.forEach { m -> s.indexOf(m).takeIf { it > 0 }?.let { s = s.substring(0, it) } }
        s = s.trim()
        if (s.length >= 2 && ((s.first() == '"' && s.last() == '"') || (s.first() == '“' && s.last() == '”'))) {
            s = s.substring(1, s.length - 1).trim()
        }
        return s.replace("*", "").trim()
    }
}
