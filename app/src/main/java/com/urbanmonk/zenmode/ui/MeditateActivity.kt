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
import io.github.sceneview.rememberOnGestureListener
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Bodhi meditating on his floating island, in 3D, floating over a lightly
 * dimmed and blurred home screen. Drag to circle around him, pinch to come
 * closer. Tap the tree and it shakes loose a few blossoms. Bodhi kneels in
 * prayer; tap him and he shrugs, touches his heart or nods, then prays again.
 * Every rank uses the novice island for now.
 *
 * Models live in assets/bodhi3d, made in Meshy and prepared with
 * tools/bodhi3d (shrink_glb.py, split_tree.py, make_meshy_scene.py).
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

/*
 * The scene, in "group" units: the island is about 1 unit wide, centred on the
 * origin, and the whole group is then scaled by GROUP_SCALE. Positions on the
 * island come from tools/bodhi3d (split_tree.py prints the tree pivot; the stone
 * seat was measured from the island's texture).
 */
private const val BLUR_RADIUS = 8
private const val GROUP_SCALE = 2.4f
private val GROUP_OFFSET = Float3(0.2f, -0.25f, -0.2f)
/** Camera units moved per pixel of pinch / 10 (Filament's default is 0.01). */
private const val PINCH_ZOOM_SPEED = 0.06f
/** Closest and farthest a pinch takes the camera from the island's centre. */
private const val ZOOM_MIN = 1.5f
private const val ZOOM_MAX = 9f
/** island_novice.glb is about 1.9 units wide as Meshy made it. */
private const val ISLAND_SCALE = 0.5f
/** Middle of the flat stone circle at the front of the island. */
private val SEAT = Float3(0.029f, 0.111f, 0.2245f)
/** Bodhi kneeling in prayer: how tall he stands on the stone, in group units. */
private const val KNEELING_HEIGHT = 0.29f
/** bodhi_praying.glb's kneeling height in its own units (Mixamo works in centimetres / 100). */
private const val PRAYING_MODEL_HEIGHT = 0.0089f
/** Turn Bodhi a little towards where the camera starts. */
private const val BODHI_YAW = 20f
/** Middle of the blossom canopy, for telling a tap on the tree from one on Bodhi. */
private val CANOPY = Float3(-0.19f, 0.33f, -0.15f)
private const val CANOPY_RADIUS = 0.16f
/** Foot of the trunk (split_tree.py's pivot, at island scale). */
private val TREE_BASE = Float3(-0.186f, 0.143f, -0.153f)
/** Grass height under the tree, where petals come to rest. */
private const val GROUND_Y = 0.152f


private const val PETALS = 40
private const val PETAL_SIZE = 0.042f
private const val PETAL_REST_S = 1.4f
private const val PETAL_FADE_S = 2.6f
private const val SHAKE_S = 1.3f
/** Size of things waiting off stage: never zero, which Filament can't draw back from. */
private const val HIDDEN = 1e-4f

private class Petal(val node: ModelNode) {
    var active = false
    var born = 0f
    var landed = -1f
    var start = Float3(0f)
    var ground = GROUND_Y
    var fall = 0.06f
    var sway = 0.03f
    var phase = 0f
    var spin = 0f
    var wind = Float3(0f)
    var restYaw = 0f
}

/** Everything the frame loop moves, filled once and read every frame. */
private class Held(
    var group: Node? = null,
    var bodhi: ModelNode? = null,
    var treePivot: Node? = null,
    var gone: Boolean = false,
    var now: Float = 0f,
    var shakeAt: Float = -100f,
    var shakeDir: Float = 1f,
    /** The reaction animation playing (1 and up in bodhi_praying.glb), or -1 while he prays. */
    var reacting: Int = -1,
    var reactEnd: Float = 0f,
    var lastReaction: Int = -1,
    val petals: MutableList<Petal> = mutableListOf()
)

/**
 * SceneView's orbit camera, with pinch zoom stopped at ZOOM_MIN and ZOOM_MAX
 * from [centre]. A pinch reaches Filament as scroll(delta), which moves the eye
 * delta * PINCH_ZOOM_SPEED away from what it looks at (negative comes closer).
 */
private class ClampedZoom(
    private val orbit: com.google.android.filament.utils.Manipulator,
    private val centre: Float3,
    private val inner: io.github.sceneview.gesture.CameraGestureDetector.DefaultCameraManipulator =
        io.github.sceneview.gesture.CameraGestureDetector.DefaultCameraManipulator(orbit)
) : io.github.sceneview.gesture.CameraGestureDetector.CameraManipulator by inner {
    private val eye = FloatArray(3)
    private val at = FloatArray(3)
    private val up = FloatArray(3)

    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
        orbit.getLookAt(eye, at, up)
        val dist = kotlin.math.sqrt(
            (eye[0] - centre.x).let { it * it } + (eye[1] - centre.y).let { it * it } + (eye[2] - centre.z).let { it * it }
        )
        // The same 0.1 per pixel SceneView's own manipulator uses.
        var delta = (prevSeparation - currSeparation) * 0.1f
        val next = (dist + delta * PINCH_ZOOM_SPEED).coerceIn(ZOOM_MIN, ZOOM_MAX)
        delta = (next - dist) / PINCH_ZOOM_SPEED
        if (delta != 0f) orbit.scroll(x, y, delta)
    }
}

private fun smooth(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }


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
    // Start in front of Bodhi, who faces a little to the right.
    val home = Float3(1.7f, 1.55f, 5.3f)
    val target = Float3(0.1f, 0.1f, 0f)
    val cameraNode = rememberCameraNode(engine) {
        position = home
        far = 60f
        // The manipulator only takes over on the first drag; until then aim here.
        lookAt(target)
    }
    // SceneView's default zoom speed suits big scenes: here a whole pinch barely
    // moved the camera. Faster, and held between ZOOM_MIN and ZOOM_MAX from the
    // island, since Filament's orbit lets a hard pinch fly right through it.
    val manipulator = rememberCameraManipulator(orbitHomePosition = home, targetPosition = target) {
        val orbit = com.google.android.filament.utils.Manipulator.Builder()
            .orbitHomePosition(home.x, home.y, home.z)
            .targetPosition(target.x, target.y, target.z)
            .zoomSpeed(PINCH_ZOOM_SPEED)
            .build(com.google.android.filament.utils.Manipulator.Mode.ORBIT)
        ClampedZoom(orbit, target)
    }
    fun model(name: String, scale: Float = 1f, animate: Boolean = false): ModelNode =
        ModelNode(
            modelInstance = modelLoader.createModelInstance("bodhi3d/$name.glb"),
            autoAnimate = animate,
            scaleToUnits = null
        ).apply { this.scale = Float3(scale) }

    // Filled once by rememberNodes and read every frame, so it must survive recomposition.
    val held = remember { Held() }

    val nodes = rememberNodes {
        // No sky: the home screen shows through behind the island. Everything
        // that rises in and floats sits under one group.
        val group = Node(engine).also { held.group = it }
        val island = model("island_novice", ISLAND_SCALE)
        group.addChildNode(island)
        held.treePivot = island.nodes.firstOrNull { it.name == "tree_pivot" }

        // Kneeling in prayer, looping (Mixamo's "Kneeling In Prayer", trimmed to the
        // held prayer by tools/bodhi3d/fix_prayer_arms.py), plus his tap reactions
        // (tools/bodhi3d/add_reactions.py). Its breathing is in the animation.
        held.bodhi = model("bodhi_praying", KNEELING_HEIGHT / PRAYING_MODEL_HEIGHT).apply {
            position = SEAT
            rotation = Float3(0f, BODHI_YAW, 0f)
            if (animationCount > 0) playAnimation(0, speed = 1f, loop = true)
        }.also { group.addChildNode(it) }

        repeat(PETALS) {
            val node = model("petal", HIDDEN)
            group.addChildNode(node)
            held.petals += Petal(node)
        }
        add(group)
    }

    val random = remember { java.util.Random() }

    fun shakeTree() {
        val t = held.now
        held.shakeAt = t
        held.shakeDir = if (random.nextBoolean()) 1f else -1f
        // A handful of blossoms let go, more if the tree is tapped again soon.
        val free = held.petals.filter { !it.active }.shuffled(random).take(16 + random.nextInt(5))
        free.forEachIndexed { i, p ->
            val a = random.nextFloat() * 2f * PI.toFloat()
            val r = CANOPY_RADIUS * kotlin.math.sqrt(random.nextFloat())
            p.active = true
            p.born = t + i * 0.06f + random.nextFloat() * 0.25f
            p.landed = -1f
            // Leave from the front half of the canopy, the side facing the island.
            p.start = Float3(
                CANOPY.x + r * cos(a) * 0.8f + 0.04f,
                CANOPY.y - 0.04f + random.nextFloat() * 0.05f,
                CANOPY.z + r * sin(a) * 0.8f + 0.04f
            )
            p.ground = GROUND_Y + random.nextFloat() * 0.006f
            p.fall = 0.05f + random.nextFloat() * 0.03f
            p.sway = 0.015f + random.nextFloat() * 0.025f
            p.phase = random.nextFloat() * 6.28f
            p.spin = (if (random.nextBoolean()) 1f else -1f) * (90f + random.nextFloat() * 160f)
            // The tree stands at the back corner: drift towards the middle of the
            // island, fanned out a little, so they land on the grass and not off the edge.
            val toward = kotlin.math.atan2(-CANOPY.z, -CANOPY.x) + (random.nextFloat() - 0.5f) * 2.2f
            val drift = 0.012f + random.nextFloat() * 0.03f
            p.wind = Float3(cos(toward) * drift, 0f, sin(toward) * drift)
            p.restYaw = random.nextFloat() * 360f
        }
    }

    // Bodhi reacts on his own skeleton: the prayer loop stops, one reaction plays
    // (shrug, hand on heart or a nod, never the same twice running), and the prayer
    // starts again from its first pose, which every reaction begins and ends in.
    fun react() {
        val bodhi = held.bodhi ?: return
        if (held.reacting >= 0 || bodhi.animationCount < 2) return
        val choices = (1 until bodhi.animationCount).filter { it != held.lastReaction }
        val i = choices.random()
        bodhi.stopAnimation(0)
        bodhi.playAnimation(i, speed = 1f, loop = false)
        held.reacting = i
        held.lastReaction = i
        held.reactEnd = held.now + bodhi.animator.getAnimationDuration(i)
    }

    // A tap on Bodhi makes him react; a tap on or near the tree shakes it.
    val onTap: (android.view.MotionEvent) -> Unit = tap@{ e ->
        val group = held.group ?: return@tap
        if (held.gone) return@tap
        fun screen(p: Float3): io.github.sceneview.collision.Vector3 {
            val w = group.getWorldPosition(p)
            return cameraNode.worldToScreenPoint(io.github.sceneview.collision.Vector3(w.x, w.y, w.z))
        }
        val feet = screen(SEAT)
        val head = screen(Float3(SEAT.x, SEAT.y + KNEELING_HEIGHT, SEAT.z))
        val tall = kotlin.math.hypot(head.x - feet.x, head.y - feet.y).coerceAtLeast(40f)
        val mid = (feet.x + head.x) / 2f to (feet.y + head.y) / 2f
        if (kotlin.math.hypot(mid.first - e.x, mid.second - e.y) < 0.6f * tall) {
            react()
            return@tap
        }
        val c = screen(CANOPY)
        val base = screen(TREE_BASE)
        // The tree's height on screen sets how close counts, whatever the zoom and angle.
        val reach = 1.1f * kotlin.math.hypot(c.x - base.x, c.y - base.y).coerceAtLeast(40f)
        if (kotlin.math.hypot(c.x - e.x, c.y - e.y) < reach) shakeTree()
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
    var showHint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(3500); showHint = false }
    val hintAlpha by animateFloatAsState(if (showHint) 1f else 0f, tween(800), label = "hint")

    // The rest of the app darkens behind the island.
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.27f * appear.value))) {
        Scene(
            modifier = Modifier.fillMaxSize(),
            isOpaque = false,
            engine = engine,
            modelLoader = modelLoader,
            cameraNode = cameraNode,
            cameraManipulator = manipulator,
            childNodes = nodes,
            onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { e, _ -> onTap(e) }),
            onFrame = { frameNanos ->
                if (held.gone) return@Scene
                val t = frameNanos / 1_000_000_000f
                held.now = t
                held.bodhi?.let { bodhi ->
                    if (held.reacting >= 0 && t >= held.reactEnd) {
                        bodhi.stopAnimation(held.reacting)
                        bodhi.playAnimation(0, speed = 1f, loop = true)
                        held.reacting = -1
                    }
                }
                val tau = 2f * PI.toFloat()

                // Rise in from below while growing, then drift gently up and down.
                val a = appear.value
                held.group?.apply {
                    scale = Float3(GROUP_SCALE * (0.72f + 0.28f * a))
                    position = Float3(
                        GROUP_OFFSET.x,
                        GROUP_OFFSET.y - 1.4f * (1f - a) + 0.05f * sin(t * tau / 6f),
                        GROUP_OFFSET.z
                    )
                }

                // The tree: a quick shake that dies away, from the base of the trunk.
                held.treePivot?.let { pivot ->
                    val s = t - held.shakeAt
                    pivot.rotation = if (s in 0f..SHAKE_S) {
                        val k = kotlin.math.exp(-3.2f * s) * sin(s * tau * 3.2f)
                        Float3(2.2f * k, 0f, 3.5f * k * held.shakeDir)
                    } else Float3(0f)
                }

                // Petals: tumble down, rest on the grass, then fade away.
                held.petals.forEach { p ->
                    if (!p.active) return@forEach
                    val age = t - p.born
                    if (age < 0f) return@forEach
                    val node = p.node
                    val drop = p.fall * age
                    val y = p.start.y - drop
                    if (p.landed < 0f && y <= p.ground) p.landed = t
                    val alpha: Float
                    if (p.landed < 0f) {
                        val wob = sin(age * 3.1f + p.phase)
                        node.position = Float3(
                            p.start.x + p.wind.x * age + p.sway * wob,
                            y,
                            p.start.z + p.wind.z * age + p.sway * cos(age * 2.3f + p.phase)
                        )
                        node.rotation = Float3(55f * wob, p.spin * age, 40f * cos(age * 2.7f + p.phase))
                        alpha = 1f
                    } else {
                        val rest = t - p.landed
                        node.rotation = Float3(0f, p.restYaw, 0f)
                        alpha = 1f - smooth((rest - PETAL_REST_S) / PETAL_FADE_S)
                        if (alpha <= 0f) {
                            p.active = false
                            node.scale = Float3(HIDDEN)
                            return@forEach
                        }
                    }
                    // Grow in as it leaves the branch, then fade on the ground.
                    node.scale = Float3((PETAL_SIZE * smooth(age / 0.25f)).coerceAtLeast(HIDDEN))
                    node.materialInstances.firstOrNull()?.firstOrNull()
                        ?.setParameter("baseColorFactor", 1f, 1f, 1f, alpha)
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
                "Tap Bodhi or the tree · drag to look around",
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
