package com.joy.puente

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShare(intent)
        setContent { PuenteTheme { PuenteApp(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.input = it; vm.translate() }
        }
    }
}

@Composable
fun PuenteTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFF5EEAD4), secondary = Color(0xFFFDBA74))
        else -> lightColorScheme(primary = Color(0xFF0F766E), secondary = Color(0xFFC2410C))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

private enum class Tab(val label: String) { TEXT("Text"), CAMERA("Camera"), SETUP("Setup") }

@Composable
fun PuenteApp(vm: AppViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.TEXT) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.TEXT -> Icons.Outlined.Translate
                                    Tab.CAMERA -> Icons.Outlined.CameraAlt
                                    Tab.SETUP -> Icons.Outlined.Tune
                                },
                                contentDescription = null
                            )
                        },
                        label = { Text(t.label) }
                    )
                }
            }
        }
    ) { pad ->
        val m = Modifier.padding(pad)
        when (tab) {
            Tab.TEXT -> TextScreen(vm, m)
            Tab.CAMERA -> CameraScreen(vm, m)
            Tab.SETUP -> SetupScreen(vm, m)
        }
    }
}
