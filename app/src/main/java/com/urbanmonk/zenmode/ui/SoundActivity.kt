package com.urbanmonk.zenmode.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.audio.AmbientPlayer
import com.urbanmonk.zenmode.audio.AmbientSound
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassCard
import com.urbanmonk.zenmode.ui.components.ZenScaffold

class SoundActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    /** Auditioning a texture is the only way to choose one meaningfully. */
    private val preview by lazy { AmbientPlayer(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            SoundScreen(onPreview = ::playPreview, onDone = { finish() })
        }
    }

    private fun playPreview(sound: AmbientSound) {
        preview.stop()
        // NONE is a no-op inside the player, which also releases audio focus and
        // hands the user's own music back.
        preview.start(sound)
    }

    override fun onPause() {
        super.onPause()
        // Never let a preview outlive this screen - it holds audio focus.
        preview.stop()
    }

    override fun onDestroy() {
        preview.stop()
        super.onDestroy()
    }
}

@Composable
private fun SoundScreen(
    onPreview: (AmbientSound) -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { ZenPrefs(context) }
    var sound by remember { mutableStateOf(prefs.sound) }

    ZenScaffold(
        title = stringResource(R.string.sound_title),
        subtitle = stringResource(R.string.sound_subtitle),
        wallpaper = remember { prefs.wallpaper },
        onAction = onDone
    ) {
        AmbientSound.entries.forEach { option ->
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                corner = 18.dp,
                contentPadding = 14.dp,
                selected = option == sound,
                onClick = {
                    sound = option
                    prefs.sound = option
                    onPreview(option)
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(option.label),
                            color = Glass.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (option == sound) FontWeight.Medium else FontWeight.Normal
                        )
                        Text(
                            stringResource(option.description),
                            color = Glass.textFaint,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    if (option == sound) {
                        Text("✓", color = Glass.accent, fontSize = 18.sp)
                    }
                }
            }
        }
    }
}
