package com.joy.puente

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

private val examples = listOf(
    "Break a leg tonight, you've got this!",
    "It's raining cats and dogs, let's just hang out at home.",
    "No me tomes el pelo, ¿de verdad cuesta un ojo de la cara?",
    "Ponte las pilas, que mañana tenemos examen.",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val result = vm.result

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
            vm.input = it; vm.translate()
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Puente", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            EngineBadge(vm.activeEngine)
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Direction.entries.forEach { d ->
                FilterChip(selected = vm.direction == d, onClick = { vm.updateDirection(d) }, label = { Text(d.label) })
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.swap() }) { Icon(Icons.Outlined.SwapHoriz, "Swap") }
        }

        OutlinedTextField(
            value = vm.input,
            onValueChange = { vm.input = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
            placeholder = { Text("Type or speak in English or Spanish…") },
            textStyle = MaterialTheme.typography.titleMedium,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { focus.clearFocus(); vm.translate() }),
            trailingIcon = {
                if (vm.input.isNotEmpty()) IconButton(onClick = { vm.input = "" }) { Icon(Icons.Outlined.Close, "Clear") }
            }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = {
                val lang = when (vm.direction) {
                    Direction.ES_TO_EN -> Lang.ES
                    Direction.EN_TO_ES -> Lang.EN
                    Direction.AUTO -> vm.result?.from ?: Lang.EN
                }
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.speechTag)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak ${lang.label}")
                try { speech.launch(i) } catch (_: Exception) {
                    Toast.makeText(ctx, "No speech recognizer found", Toast.LENGTH_SHORT).show()
                }
            }) { Icon(Icons.Outlined.Mic, "Speak") }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { focus.clearFocus(); vm.translate() },
                enabled = vm.input.isNotBlank() && !vm.busy,
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Translate")
            }
        }

        if (vm.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(vm.stage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (result != null) {
            ResultCard(result, vm, refining = vm.busy)
        } else if (vm.input.isBlank()) {
            Text("Try one", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                examples.forEach { e ->
                    SuggestionChip(onClick = { vm.input = e; vm.translate() }, label = { Text(e, maxLines = 2) })
                }
            }
        }

        if (vm.langPacksReady == false) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(
                    vm.langPackStatus.ifBlank { "Language packs not downloaded yet. Open Setup while online once." },
                    Modifier.padding(16.dp)
                )
            }
        }
    }
}

@Composable
fun EngineBadge(engine: String?) {
    AssistChip(
        onClick = {},
        label = { Text(engine?.let { "AI: $it" } ?: "Literal mode", maxLines = 1) },
        leadingIcon = { Icon(if (engine != null) Icons.Outlined.AutoAwesome else Icons.Outlined.Translate, null, Modifier.size(16.dp)) }
    )
}

@Composable
private fun ResultCard(r: TranslationResult, vm: AppViewModel, refining: Boolean) {
    val ctx = LocalContext.current
    var showLiteral by remember(r) { mutableStateOf(false) }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${r.from.label} → ${r.to.label}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { vm.speak(r.natural, r.to) }) { Icon(Icons.Outlined.VolumeUp, "Listen") }
                IconButton(onClick = { copy(ctx, r.natural) }) { Icon(Icons.Outlined.ContentCopy, "Copy") }
            }
            Text(r.natural, style = MaterialTheme.typography.headlineSmall)

            val label = when {
                refining -> "Literal draft · polishing…"
                r.engine == null -> r.aiNote ?: "Literal translation (no AI model active)"
                r.changed -> "Rewritten for natural phrasing by ${r.engine}"
                else -> "Checked by ${r.engine}: the direct translation already reads naturally"
            }
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = FontStyle.Italic)

            if (r.changed) {
                TextButton(onClick = { showLiteral = !showLiteral }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (showLiteral) "Hide word-for-word version" else "Show word-for-word version")
                }
                AnimatedVisibility(showLiteral) {
                    Text(r.literal, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (r.idioms.isNotEmpty()) {
                HorizontalDivider()
                Text("Idioms spotted", style = MaterialTheme.typography.labelLarge)
                r.idioms.forEach { h ->
                    Text(
                        "“${h.idiom.phrase}”: means “${h.idiom.plain}”. In ${h.source.other.label}: “${h.idiom.equivalent}”",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

fun copy(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("translation", text))
}
