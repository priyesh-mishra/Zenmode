package com.urbanmonk.zenmode.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassBox
import com.urbanmonk.zenmode.ui.components.ZenScaffold
import com.urbanmonk.zenmode.ui.wallpaper.PhotoStore
import com.urbanmonk.zenmode.ui.wallpaper.ZenBackground
import com.urbanmonk.zenmode.ui.wallpaper.ZenWallpaper

class WallpaperActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { WallpaperScreen(onDone = { finish() }) }
    }
}

@Composable
private fun WallpaperScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { ZenPrefs(context) }

    var wallpaper by remember { mutableStateOf(prefs.wallpaper) }
    var photoStamp by remember { mutableLongStateOf(PhotoStore.stamp(context)) }

    // PickVisualMedia needs no storage permission and shows only images, so the
    // user never grants access to their whole gallery just to set a background.
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && PhotoStore.save(context, uri)) {
            prefs.wallpaper = ZenWallpaper.USER_PHOTO
            wallpaper = ZenWallpaper.USER_PHOTO
            photoStamp = PhotoStore.stamp(context)
        }
    }

    ZenScaffold(
        title = stringResource(R.string.wallpaper_title),
        subtitle = stringResource(R.string.wallpaper_subtitle),
        wallpaper = wallpaper,
        onAction = onDone
    ) {
        ZenWallpaper.entries.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { option ->
                    val isUserPhoto = option == ZenWallpaper.USER_PHOTO
                    val hasPhoto = photoStamp > 0L
                    Column(modifier = Modifier.weight(1f)) {
                        GlassBox(
                            modifier = Modifier.fillMaxWidth().aspectRatio(0.72f),
                            corner = 16.dp,
                            selected = option == wallpaper,
                            onClick = {
                                // First tap on "Your photo" picks an image;
                                // tapping it again once selected replaces it.
                                if (isUserPhoto && (!hasPhoto || wallpaper == option)) {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                } else {
                                    wallpaper = option
                                    prefs.wallpaper = option
                                }
                            }
                        ) {
                            // Every live thumbnail animates. A still preview of a
                            // moving wallpaper tells you nothing, and several are
                            // indistinguishable frozen.
                            ZenBackground(wallpaper = option, animated = true)
                        }
                        Row(
                            modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                stringResource(option.label),
                                color = if (option == wallpaper) Glass.textPrimary else Glass.textFaint,
                                fontSize = 11.sp
                            )
                            val badge = when {
                                isUserPhoto && !hasPhoto -> stringResource(R.string.wallpaper_badge_choose)
                                isUserPhoto && option == wallpaper -> stringResource(R.string.wallpaper_badge_change)
                                option.isLive -> stringResource(R.string.wallpaper_badge_live)
                                else -> null
                            }
                            if (badge != null) {
                                Text(badge, color = Glass.accent, fontSize = 9.sp)
                            }
                        }
                    }
                }
                // Keep the last row aligned when it is not a full three.
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
