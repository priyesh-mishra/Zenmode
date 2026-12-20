package com.urbanmonk.zenmode.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.font.FontFamily
import com.urbanmonk.zenmode.ui.CinemaPanel
import com.urbanmonk.zenmode.ui.GoldAction
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.ui.wallpaper.ZenBackground
import com.urbanmonk.zenmode.ui.wallpaper.ZenWallpaper

/**
 * Shared page frame: wallpaper, title row with a dismiss action, scrolling body.
 *
 * The settings hub and both of its sub-screens are the same shape, and the
 * scrim value in particular is easy to get subtly wrong per-screen if each one
 * builds its own background.
 */
@Composable
fun ZenScaffold(
    title: String,
    subtitle: String? = null,
    wallpaper: ZenWallpaper,
    actionLabel: String? = null,
    onAction: () -> Unit,
    hero: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        ZenBackground(wallpaper, scrim = 1.2f)

        Column(
            modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 580.dp)
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        color = Glass.textPrimary,
                        fontFamily = FontFamily.Serif,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            color = Glass.textSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                GoldAction(
                    text = actionLabel ?: stringResource(R.string.action_done),
                    compact = true,
                    onClick = onAction
                )
            }

            Spacer(Modifier.height(26.dp))
            hero?.let {
                Spacer(Modifier.weight(1f))
                it()
                Spacer(Modifier.height(24.dp))
            }
            CinemaPanel(padding = 12.dp, content = content)
            Spacer(Modifier.height(32.dp))
        }

    }
}
