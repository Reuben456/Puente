package com.joy.puente

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.mlkit.genai.common.FeatureStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val importModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importModel(uri)
    }
    fun open(url: String) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Setup", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)

        Section(Icons.Outlined.CloudDownload, "1 · Offline language packs") {
            StatusLine(
                when (vm.langPacksReady) {
                    true -> "English and Spanish are on the phone. Works in airplane mode."
                    false -> "Not downloaded yet (~60 MB total, one time)."
                    null -> "Checking…"
                },
                ok = vm.langPacksReady == true
            )
            if (vm.langPackStatus.isNotBlank()) Text(vm.langPackStatus, style = MaterialTheme.typography.bodySmall)
            if (vm.langPacksReady != true) Button(onClick = { vm.downloadLangPacks() }) { Text("Download packs") }
        }

        Section(Icons.Outlined.AutoAwesome, "2 · On-device AI (makes it sound human)") {
            Text(
                "A fast offline engine writes a literal draft. Then a small AI model on your phone checks it. " +
                    "It keeps the draft when it's already natural, and rewrites idioms, slang and awkward phrasing when it isn't. " +
                    "Nothing leaves the phone.",
                style = MaterialTheme.typography.bodyMedium
            )
            Text("Engine", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EnginePref.entries.forEach { e ->
                    FilterChip(selected = vm.enginePref == e, onClick = { vm.updateEngine(e) }, label = { Text(e.label) })
                }
            }
            StatusLine(
                vm.activeEngine?.let { "Active: $it" } ?: "No AI model active. Translations are literal (idiom phrasebook still applies).",
                ok = vm.activeEngine != null
            )
        }

        Section(Icons.Outlined.Memory, "Gemini Nano (built into Android)") {
            StatusLine(vm.nanoMessage.ifBlank { "Checking…" }, ok = vm.nanoStatus == FeatureStatus.AVAILABLE)
            if (vm.nanoStatus == FeatureStatus.DOWNLOADABLE) {
                Button(onClick = { vm.downloadNano() }) { Text("Download Gemini Nano") }
            }
            if (vm.nanoStatus == FeatureStatus.UNAVAILABLE) {
                Text(
                    "Google rolls Gemini Nano out to apps on the Pixel 8 gradually. Keep Android System Intelligence and AICore " +
                        "up to date in the Play Store and tap Re-check later. Until then, import a Gemma model below. It works great on the Pixel 8.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedButton(onClick = { vm.refreshAiStatus() }) { Text("Re-check") }
        }

        Section(Icons.Outlined.FolderOpen, "Imported model (Gemma, fully offline)") {
            StatusLine(
                vm.localModelName?.let { "Installed: $it" } ?: "No model imported",
                ok = vm.localModelName != null
            )
            if (vm.localMessage.isNotBlank()) Text(vm.localMessage, style = MaterialTheme.typography.bodySmall)
            Text(
                "Recommended for the Pixel 8:\n" +
                    "• Gemma 3n E2B (gemma-3n-E2B-it-int4.task, ~3 GB): best quality, a couple of seconds per sentence\n" +
                    "• Gemma 3 1B (gemma3-1b-it-int4.task, ~0.5 GB): faster, a bit less fluent\n\n" +
                    "Download the file on your phone from Hugging Face (free account, accept the Gemma license), then tap Import.",
                style = MaterialTheme.typography.bodySmall
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { open("https://huggingface.co/google/gemma-3n-E2B-it-litert-preview/tree/main") }) { Text("Get Gemma 3n") }
                OutlinedButton(onClick = { open("https://huggingface.co/litert-community/Gemma3-1B-IT/tree/main") }) { Text("Get Gemma 3 1B") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { importModel.launch(arrayOf("*/*")) }) { Text("Import .task file") }
                if (vm.localModelName != null) TextButton(onClick = { vm.removeModel() }) { Text("Remove") }
            }
        }

        Section(Icons.Outlined.RecordVoiceOver, "Style") {
            Text("Tone", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tone.entries.forEach { t -> FilterChip(selected = vm.tone == t, onClick = { vm.updateTone(t) }, label = { Text(t.label) }) }
            }
            Text("Spanish flavor", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpanishVariant.entries.forEach { v ->
                    FilterChip(selected = vm.variant == v, onClick = { vm.updateVariant(v) }, label = { Text(v.label) })
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Section(icon: ImageVector, title: String, content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun StatusLine(text: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null,
            Modifier.size(18.dp),
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
