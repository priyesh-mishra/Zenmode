package com.urbanmonk.zenmode.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.snapshotFlow
import android.os.Build
import android.view.WindowManager
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.session.Element
import com.urbanmonk.zenmode.session.Rank
import com.urbanmonk.zenmode.session.Ranks
import com.urbanmonk.zenmode.ui.components.Glass
import com.urbanmonk.zenmode.ui.components.GlassBox
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Bodhi meditating on his floating island, in 3D, floating over a lightly
 * dimmed and blurred home screen. Drag to circle around him, pinch to come
 * closer. Every rank uses the novice island until Earth and Fire have real art.
 *
 * Models live in assets/bodhi3d and are made with tools/bodhi3d (recolor_island.py,
 * place_bodhi.py). The older placeholder generator, make_scenes.py, can rebuild
 * island_/rock_/flame files for elements not yet in ART_SCENES.
 */
class MeditateActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val rank = Ranks.ladder.firstOrNull { it.key == intent.getStringExtra(EXTRA_RANK) } ?: Ranks.ladder.first()
        setContent { BodhiIsland(rank, onClose = { finish(); overridePendingTransition(0, 0) }, blurWindowBehind = true) }
    }

    companion object {
        private const val EXTRA_RANK = "rank"

        /** The 3D island needs OpenGL ES 3.0; the few phones without it just keep the flat badge. */
        fun supported(context: Context): Boolean =
            (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
                .deviceConfigurationInfo.reqGlEsVersion >= 0x30000

        fun intent(context: Context, rank: Rank?): Intent =
            Intent(context, MeditateActivity::class.java).putExtra(EXTRA_RANK, (rank ?: Ranks.ladder.first()).key)
    }
}

/** Seat on top of each placeholder island, as printed by tools/bodhi3d/make_scenes.py. */
private val SEAT_X = 0f
private val SEAT_Z = 0.25f
private fun seatY(scene: String) = if (scene == "novice") 0f else 0.08f

/**
 * Scenes with real art: island_<scene>.glb and bodhi_<scene>.glb share one
 * space about 1 unit wide, with Bodhi already seated (tools/bodhi3d/place_bodhi.py),
 * so both sit under one node scaled up to the size of the placeholder scenes.
 */
private val ART_SCENES = setOf("novice")
private const val BLUR_RADIUS = 8
private const val ART_SCALE = 2.4f
private val ART_OFFSET = Float3(0.2f, -0.25f, -0.2f)

private fun sceneFor(rank: Rank): String {
    val scene = when (rank.element) {
        Element.FIRE -> "fire"
        Element.EARTH -> "earth"
        else -> "novice"
    }
    // Until an element has real art, every rank meets Bodhi on the novice island.
    return if (scene in ART_SCENES) scene else "novice"
}

/** 0, 1, 2: how far up its element's ranks this one is. */
private fun tier(rank: Rank): Int =
    Ranks.ladder.filter { it.element == rank.element }.indexOf(rank).coerceAtLeast(0)

private class Held(var group: Node? = null, var bodhi: Node? = null, var gone: Boolean = false)

private class Floater(val node: Node, val radius: Float, val height: Float, val speed: Float, val phase: Float, val bob: Float)

/**
 * The island overlay itself, drawn see-through over whatever is behind it.
 * The home screen shows it in [MeditateActivity]; the focus screen draws it in
 * place, because opening another screen there would count as leaving focus.
 *
 * @param blurWindowBehind blur the windows behind this one (its own activity only).
 * @param onProgress 0 while hidden to 1 when fully in, for a caller that dims or
 *   blurs its own content behind the island.
 */
@Composable
fun BodhiIsland(
    rank: Rank,
    onClose: () -> Unit,
    blurWindowBehind: Boolean = false,
    onProgress: (Float) -> Unit = {},
    // A caller that adds and removes the island while its own screen stays open
    // must own these: SceneView frees the engine before the models when they go
    // with the island, and the model library then crashes.
    engine: com.google.android.filament.Engine = rememberEngine(),
    modelLoader: io.github.sceneview.loaders.ModelLoader = rememberModelLoader(engine)
) {
    val scene = sceneFor(rank)
    val tier = tier(rank)
    val seat = Float3(SEAT_X, seatY(scene), SEAT_Z)

    val art = scene in ART_SCENES
    // Real-art scenes: start in front of Bodhi, who faces a little to the right.
    val home = if (art) Float3(1.7f, 1.55f, 5.3f) else Float3(0f, 1.0f, 4.6f)
    val target = if (art) Float3(0.1f, 0.1f, 0f) else Float3(0f, 0.25f, 0f)
    val cameraNode = rememberCameraNode(engine) {
        position = home
        far = 60f
        // The manipulator only takes over on the first drag; until then aim here.
        lookAt(target)
    }
    val manipulator = rememberCameraManipulator(orbitHomePosition = home, targetPosition = target)

    fun model(name: String, scale: Float = 1f): ModelNode =
        ModelNode(modelInstance = modelLoader.createModelInstance("bodhi3d/$name.glb"), scaleToUnits = null).apply {
            this.scale = Float3(scale)
        }

    val floaters = remember { mutableListOf<Floater>() }
    // Filled once by rememberNodes and read every frame, so they must survive recomposition.
    val held = remember { Held() }
    // Where Bodhi rests before breathing moves him, in his parent's space.
    val rest = if (art) Float3(0f) else seat
    val breath = if (art) 0.025f / ART_SCALE else 0.025f

    val nodes = rememberNodes {
        // No sky: the home screen shows through behind the island. Everything
        // that rises in and floats sits under one group.
        val group = Node(engine).also { held.group = it }
        if (art) {
            group.addChildNode(model("island_$scene"))
            held.bodhi = model("bodhi_$scene").also { group.addChildNode(it) }
        } else {
            group.addChildNode(model("island_$scene"))
            held.bodhi = model("bodhi").apply { position = seat }.also { group.addChildNode(it) }
        }
        add(group)

        // What circles the island grows with the rank. Real-art scenes get
        // floaters once their own rocks are made.
        val rocks = if (art) 0 else 3 + tier * 2
        repeat(rocks) { i ->
            val node = model("rock_$scene", scale = 0.7f + 0.25f * ((i * 37) % 5) / 4f)
            floaters += Floater(node, radius = 1.9f + 0.35f * (i % 3), height = -0.6f + 0.45f * (i % 4),
                speed = 0.05f + 0.015f * (i % 3), phase = i * (2 * PI.toFloat() / rocks), bob = 0.08f)
            add(node)
        }
        if (scene == "fire") {
            val flames = 3 + tier * 2
            repeat(flames) { i ->
                val node = model("flame", scale = 0.9f + 0.15f * tier)
                floaters += Floater(node, radius = 0.55f + 0.08f * (i % 2), height = seat.y + 0.55f + 0.12f * (i % 3),
                    speed = 0.22f, phase = i * (2 * PI.toFloat() / flames), bob = 0.05f)
                add(node)
            }
        }
    }

    // Declared after the nodes, so it is disposed before them: from then on no
    // frame may touch a node that is about to be freed.
    DisposableEffect(Unit) { onDispose { held.gone = true } }

    // 0 = sunk out of sight, 1 = floating in place. Rises on open, sinks on close.
    val appear = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(750, easing = FastOutSlowInEasing)) }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                appear.animateTo(0f, tween(380, easing = FastOutLinearInEasing))
                onClose()
            }
        }
    }
    BackHandler(onBack = close)
    // Soft blur of the home screen behind, where the phone supports it (Android 12+).
    val activity = LocalContext.current as? android.app.Activity
    LaunchedEffect(activity) {
        snapshotFlow { appear.value }.collect(onProgress)
    }
    LaunchedEffect(activity) {
        if (!blurWindowBehind) return@LaunchedEffect
        val window = activity?.window ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@LaunchedEffect
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        snapshotFlow { appear.value }.collect { a ->
            window.attributes = window.attributes.apply { blurBehindRadius = (BLUR_RADIUS * a).toInt() }
        }
    }
    val groupScale = if (art) ART_SCALE else 1f
    val groupBase = if (art) ART_OFFSET else Float3(0f)

    var showHint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(3500); showHint = false }
    val hintAlpha by animateFloatAsState(if (showHint) 1f else 0f, tween(800), label = "hint")

    // The rest of the app darkens behind the island.
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f * appear.value))) {
        Scene(
            modifier = Modifier.fillMaxSize(),
            isOpaque = false,
            engine = engine,
            modelLoader = modelLoader,
            cameraNode = cameraNode,
            cameraManipulator = manipulator,
            childNodes = nodes,
            onFrame = { frameNanos ->
                if (held.gone) return@Scene
                val t = frameNanos / 1_000_000_000f
                // Breathing: a slow rise and fall, about six breaths a minute.
                held.bodhi?.position = Float3(rest.x, rest.y + breath * sin(t * 2f * PI.toFloat() / 10f), rest.z)
                // Rise in from below while growing, then drift gently up and down.
                val a = appear.value
                held.group?.apply {
                    scale = Float3(groupScale * (0.72f + 0.28f * a))
                    position = Float3(
                        groupBase.x,
                        groupBase.y - 1.4f * (1f - a) + 0.05f * sin(t * 2f * PI.toFloat() / 6f),
                        groupBase.z
                    )
                }
                floaters.forEach { f ->
                    val a = f.phase + t * f.speed
                    val centerZ = if (f.radius < 1f) seat.z else 0f
                    f.node.position = Float3(
                        f.radius * cos(a),
                        f.height + f.bob * sin(t * 1.3f + f.phase * 3f),
                        centerZ + f.radius * sin(a)
                    )
                    f.node.rotation = Float3(0f, -a * 57.3f, 0f)
                }
            }
        )

        // Same frosted glass as the rest of the app, so it sits in the tint.
        GlassBox(
            corner = 20.dp,
            selected = true,
            onClick = close,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .alpha(appear.value)
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                "Close", color = Glass.textPrimary, fontSize = 15.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .alpha(appear.value)
                .systemBarsPadding()
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Drag to look around · pinch to come closer",
                color = Glass.textPrimary, fontSize = 13.sp,
                modifier = Modifier
                    .alpha(hintAlpha)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Glass.fill)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
            Spacer(Modifier.height(18.dp))
            Text(rank.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            Text(rank.motto, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
        }
    }
}
