package com.urbanmonk.zenmode.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.ui.wallpaper.ZenWallpaper

/** Wallpaper name as shown in lists, marked when it moves: "Aurora (live)". */
@Composable
fun wallpaperName(wallpaper: ZenWallpaper): String {
    val name = stringResource(wallpaper.label)
    return if (wallpaper.isLive) stringResource(R.string.wallpaper_live_suffix, name) else name
}

/** "1 day", "3 days", in the app's language. */
@Composable
fun daysLabel(n: Int): String = pluralStringResource(R.plurals.days, n, n)

/** "7-day streak", in the app's language. */
@Composable
fun streakLabel(n: Int): String = pluralStringResource(R.plurals.streak, n, n)

/** Two short pieces joined by a middle dot: "7-day streak · ranks protected". */
@Composable
fun dotJoin(first: String, second: String): String = stringResource(R.string.dot_join, first, second)

/** An arrow pointing "onward": right, or left in right-to-left languages. */
@Composable
fun forwardArrow(): String = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "←" else "→"
