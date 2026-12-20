package com.urbanmonk.zenmode.ui

import android.content.Context
import android.content.Intent
import android.os.Build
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassCard
import com.urbanmonk.zenmode.ui.components.ZenScaffold
import com.urbanmonk.zenmode.widget.ZenWidgetProvider
import java.util.Locale

/** Picks the app's language, or hands it back to the phone's setting. */
class LanguageActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { LanguageScreen(onPick = ::pick, onDone = { finish() }) }
    }

    private fun pick(tag: String?) {
        if (tag == AppLanguage.selectedTag(this)) return
        AppLanguage.set(this, tag)
        ZenWidgetProvider.updateAll(applicationContext)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            // Android 12 has no per-app language: rebuild the screens so every
            // one of them picks the new language up.
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
        }
        // On 13+ the system recreates open screens in the new language itself.
    }
}

@Composable
private fun LanguageScreen(onPick: (String?) -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val selected = remember { AppLanguage.selectedTag(context) }
    val appLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]

    ZenScaffold(
        title = stringResource(R.string.language_title),
        subtitle = stringResource(R.string.language_subtitle),
        wallpaper = remember { ZenPrefs(context).wallpaper },
        onAction = onDone
    ) {
        LanguageRow(
            name = stringResource(R.string.language_system),
            detail = null,
            selected = selected == null,
            onClick = { onPick(null) }
        )
        AppLanguage.supported.forEach { language ->
            // Each language in its own words, with its name in the current
            // language underneath for anyone who can't read the script.
            val detail = Locale.forLanguageTag(language.tag).getDisplayName(appLocale)
                .replaceFirstChar { it.titlecase(appLocale) }
            LanguageRow(
                name = language.nativeName,
                detail = detail.takeIf { !it.equals(language.nativeName, ignoreCase = true) },
                selected = selected == language.tag,
                onClick = { onPick(language.tag) }
            )
        }
    }
}

@Composable
private fun LanguageRow(name: String, detail: String?, selected: Boolean, onClick: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        corner = 18.dp,
        contentPadding = 14.dp,
        selected = selected,
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    name,
                    color = Glass.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                )
                if (detail != null) {
                    Text(detail, color = Glass.textFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (selected) {
                Text("✓", color = Glass.accent, fontSize = 18.sp)
            }
        }
    }
}
