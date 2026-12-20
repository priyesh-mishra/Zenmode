package com.urbanmonk.zenmode.debug

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.session.Rank
import com.urbanmonk.zenmode.session.Ranks
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.ui.JourneyDialog
import com.urbanmonk.zenmode.ui.RankBadge
import com.urbanmonk.zenmode.ui.RankCard
import com.urbanmonk.zenmode.ui.RankUpDialog
import kotlinx.coroutines.delay

/**
 * Debug-only: plays the streak forward day by day so the rank card, progress
 * bar, badge glow and rank-up pop-up can be seen moving. Not in release builds.
 *
 *   adb shell am start -n com.urbanmonk.zenmode/.debug.RankDemoActivity
 * Add --ei earnedDay 7 to preview an unlock and replay it from the collection.
 */
class RankDemoActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val preview = Ranks.earned(intent.getIntExtra("earnedDay", -1))?.takeIf { it.days > 0 }
        setContent {
            if (preview != null) {
                var unlocking by remember { mutableStateOf(true) }
                if (unlocking) {
                    RankUpDialog(preview) { unlocking = false }
                } else {
                    JourneyDialog(preview.days, onBuy = {}, onDismiss = { finish() })
                }
                return@setContent
            }
            var day by remember { mutableIntStateOf(0) }
            var rankUp by remember { mutableStateOf<Rank?>(null) }
            var celebrated by remember { mutableIntStateOf(0) }

            LaunchedEffect(Unit) {
                delay(1500)
                while (day < 30) {
                    // Linger on early days, speed through the long stretches.
                    val step = when { day < 30 -> 1; day < 90 -> 3; else -> 15 }
                    val nextDay = minOf(30, day + step)
                    val earned = Ranks.ladder.lastOrNull { it.days in (day + 1)..nextDay }
                    day = nextDay
                    if (earned != null) {
                        delay(900) // let the bar finish filling first
                        rankUp = earned
                        // Ranks with an upgrade clip need its ~5 s on top.
                        delay(if (earned.key in setOf("earth_initiate", "earth_guardian", "earth_ascendant", "inner_flame", "blazing_spirit", "soul_of_agni")) 9800L else 4200L)
                        rankUp = null
                        celebrated = earned.days
                        delay(700)
                    } else {
                        delay(if (day < 30) 450L else 300L)
                    }
                }
            }

            Column(
                Modifier.fillMaxSize().background(Color(0xFF0D1015)).systemBarsPadding().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Streak demo", color = Color(0x99FFFFFF), fontSize = 13.sp)
                Text("Day $day", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(20.dp))
                val shown = Ranks.revealedBest(day, celebrated)
                RankCard(bestStreak = shown, currentStreak = day, onClick = {})
                Spacer(Modifier.height(40.dp))
                val rank = Ranks.earned(shown) ?: Ranks.ladder.first()
                RankBadge(rank, size = 260.dp)
            }
            rankUp?.let { RankUpDialog(it, onDismiss = { rankUp = null }) }
        }
    }
}
