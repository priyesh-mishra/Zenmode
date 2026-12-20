package com.urbanmonk.zenmode.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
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
    /** Pinned to the page rather than the scrolling body, e.g. a corner action. */
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Heavier than the lock screen: these pages carry small secondary labels
        // that a photo background otherwise swallows.
        ZenBackground(wallpaper, scrim = 1.8f)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        color = Glass.textPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            color = Glass.textFaint,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                GlassCard(corner = 18.dp, contentPadding = 12.dp, onClick = onAction) {
                    Text(actionLabel ?: stringResource(R.string.action_done), color = Glass.textSecondary, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(26.dp))
            content()
            Spacer(Modifier.height(32.dp))
        }

        overlay()
    }
}
