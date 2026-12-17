package com.joy.puente

import android.app.Application
import android.content.Context
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.genai.common.FeatureStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("puente", Context.MODE_PRIVATE)

    val offline = OfflineTranslator()
    val nano = GeminiNanoRefiner()
    val local = LocalLlmRefiner(app)
    val smart = SmartTranslator(offline, nano, local)

    // Settings (persisted)
    var direction by mutableStateOf(Direction.valueOf(prefs.getString("direction", Direction.AUTO.name)!!))
        private set
    var enginePref by mutableStateOf(EnginePref.valueOf(prefs.getString("engine", EnginePref.AUTO.name)!!))
        private set
    var tone by mutableStateOf(Tone.valueOf(prefs.getString("tone", Tone.NEUTRAL.name)!!))
        private set
    var variant by mutableStateOf(SpanishVariant.valueOf(prefs.getString("variant", SpanishVariant.LATAM.name)!!))
        private set

    fun updateDirection(d: Direction) { direction = d; prefs.edit().putString("direction", d.name).apply() }
    fun updateEngine(e: EnginePref) { enginePref = e; prefs.edit().putString("engine", e.name).apply(); refreshAiStatus() }
    fun updateTone(t: Tone) { tone = t; prefs.edit().putString("tone", t.name).apply() }
    fun updateVariant(v: SpanishVariant) { variant = v; prefs.edit().putString("variant", v.name).apply() }

    // Status
    var langPacksReady by mutableStateOf<Boolean?>(null); private set
    var langPackStatus by mutableStateOf(""); private set
    var nanoStatus by mutableStateOf<Int?>(null); private set
    var nanoMessage by mutableStateOf(""); private set
    var localModelName by mutableStateOf(local.modelFile()?.name); private set
    var localMessage by mutableStateOf(""); private set
    var activeEngine by mutableStateOf<String?>(null); private set

    // Text screen
    var input by mutableStateOf("")
    var result by mutableStateOf<TranslationResult?>(null); private set
    var busy by mutableStateOf(false); private set
    var stage by mutableStateOf(""); private set
    private var job: Job? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        tts = TextToSpeech(app) { ttsReady = it == TextToSpeech.SUCCESS }
        viewModelScope.launch { checkLangPacks(autoDownload = true) }
        refreshAiStatus()
    }

    fun checkLangPacks(autoDownload: Boolean = false) = viewModelScope.launch {
        langPacksReady = try { offline.modelsReady() } catch (_: Throwable) { false }
        if (langPacksReady == false && autoDownload) downloadLangPacks()
    }

    fun downloadLangPacks() = viewModelScope.launch {
        langPackStatus = "Downloading English + Spanish packs (~60 MB, one time)…"
        try {
            offline.downloadModels()
            langPacksReady = true
            langPackStatus = "Ready. Translation now works offline."
        } catch (t: Throwable) {
            langPacksReady = false
            langPackStatus = "Download failed. Connect to the internet once and retry. (${t.message})"
        }
    }

    fun refreshAiStatus() = viewModelScope.launch {
        nanoStatus = smart.refreshNano()
        nanoMessage = when (nanoStatus) {
            FeatureStatus.AVAILABLE -> "Ready on this phone"
            FeatureStatus.DOWNLOADABLE -> "Supported. Tap download to fetch it through AICore"
            FeatureStatus.DOWNLOADING -> "AICore is downloading it…"
            else -> "Not offered on this phone or Android build yet"
        }
        localModelName = local.modelFile()?.name
        activeEngine = smart.pickRefiner(enginePref)?.name
    }

    fun downloadNano() = viewModelScope.launch {
        try {
            nano.download().collect { nanoMessage = it }
        } catch (t: Throwable) {
            nanoMessage = "Download failed: ${t.message}"
        }
        refreshAiStatus()
    }

    fun importModel(uri: Uri) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val name = queryName(uri) ?: "model.task"
        if (!name.endsWith(".task") && !name.endsWith(".litertlm")) {
            localMessage = "Pick a MediaPipe .task (or .litertlm) model file"
            return@launch
        }
        localMessage = "Copying $name into the app…"
        try {
            withContext(Dispatchers.IO) {
                local.unload()
                local.modelDir().listFiles()?.forEach { it.delete() }
                val dest = File(local.modelDir(), name)
                val total = ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                ctx.contentResolver.openInputStream(uri)!!.use { input ->
                    dest.outputStream().use { out ->
                        val buf = ByteArray(1 shl 20)
                        var copied = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            copied += n
                            if (total > 0) {
                                val pct = (copied * 100 / total).toInt()
                                if (pct != lastPct) { lastPct = pct; localMessage = "Copying $name… $pct%" }
                            }
                        }
                    }
                }
            }
            localMessage = "Loading model (first load takes a few seconds)…"
            local.warmUp()
            localMessage = "Ready"
        } catch (t: Throwable) {
            local.modelDir().listFiles()?.forEach { it.delete() }
            localMessage = "Could not load model: ${t.message}"
        }
        refreshAiStatus()
    }

    fun removeModel() {
        local.unload()
        local.modelDir().listFiles()?.forEach { it.delete() }
        localMessage = ""
        refreshAiStatus()
    }

    private fun queryName(uri: Uri): String? =
        getApplication<Application>().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }

    fun translate() {
        val text = input.trim()
        if (text.isEmpty()) return
        job?.cancel()
        job = viewModelScope.launch {
            busy = true
            try {
                if (langPacksReady != true) {
                    stage = "Getting language packs…"
                    offline.downloadModels(); langPacksReady = true
                }
                val from = smart.resolveSource(text, direction)
                val refiner = smart.pickRefiner(enginePref)
                stage = if (refiner != null) "Polishing with ${refiner.name}…" else "Translating…"
                // Show the literal draft immediately, then replace it with the polished one.
                val quick = smart.quick(text, from)
                result = TranslationResult(text, from, quick, quick, null, Idioms.find(text, from))
                if (refiner != null) {
                    result = smart.translate(text, from, enginePref, tone, variant)
                }
            } catch (t: Throwable) {
                stage = "Error: ${t.message}"
            } finally {
                busy = false
            }
        }
    }

    /** Swap: the translation becomes the new input. */
    fun swap() {
        val r = result
        if (r != null) {
            input = r.natural
            result = null
            if (direction != Direction.AUTO) updateDirection(if (r.from == Lang.EN) Direction.ES_TO_EN else Direction.EN_TO_ES)
        } else if (direction != Direction.AUTO) {
            updateDirection(if (direction == Direction.EN_TO_ES) Direction.ES_TO_EN else Direction.EN_TO_ES)
        }
    }

    fun speak(text: String, lang: Lang) {
        val t = tts ?: return
        if (!ttsReady) return
        t.language = lang.locale(variant)
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "puente")
    }

    override fun onCleared() {
        tts?.shutdown()
        local.unload()
    }
}
