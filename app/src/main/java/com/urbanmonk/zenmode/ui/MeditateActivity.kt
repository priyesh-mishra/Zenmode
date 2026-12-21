package com.urbanmonk.zenmode.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import com.urbanmonk.zenmode.billing.RankProtection
import com.urbanmonk.zenmode.billing.RankProtectionBilling
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.session.Element
import com.urbanmonk.zenmode.session.Rank
import com.urbanmonk.zenmode.session.Ranks
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.settings.IslandChoice
import com.urbanmonk.zenmode.settings.ZenPrefs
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Bodhi meditating on his floating island, in 3D, floating over a lightly
 * dimmed and blurred home screen. Drag to circle around him, pinch to come
 * closer. Tap the tree and it shakes loose a few blossoms. Bodhi kneels in
 * prayer; tap him and he shrugs, touches his heart or nods, then prays again.
 * There are two islands, the blossom island and the Earth stone sanctuary;
 * a switch at the top swaps between them, and the last choice is remembered.
 * For Premium owners, Earth ranks default to the sanctuary.
 *
 * Models live in assets/bodhi3d, made in Meshy and prepared with
 * tools/bodhi3d (shrink_glb.py, split_tree.py, make_meshy_scene.py).
 */
class MeditateActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val rank = Ranks.ladder.firstOrNull { it.key == intent.getStringExtra(EXTRA_RANK) } ?: Ranks.ladder.first()
        setContent {
            var showPremium by remember { mutableStateOf(false) }
            BodhiIsland(rank, onClose = { finish(); overridePendingTransition(0, 0) },
                blurWindowBehind = true, onPremium = { showPremium = true })
            if (showPremium) {
                val billing = remember { RankProtectionBilling(this) }
                DisposableEffect(billing) {
                    billing.connect()
                    onDispose { billing.close() }
                }
                DetailDialog(DetailPage.PREMIUM, remember { ZenPrefs(this).wallpaper },
                    onDismiss = { showPremium = false }, onBuy = {
                        if (!billing.buy(this)) {
                            Toast.makeText(this, R.string.protection_unavailable, Toast.LENGTH_LONG).show()
                        }
                    })
            }
        }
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
private val GROUP_OFFSET = Float3(0.116f, -0.25f, -0.172f)
/** Camera units moved per pixel of pinch / 10 (Filament's default is 0.01). */
private const val PINCH_ZOOM_SPEED = 0.06f
/** Closest and farthest a pinch takes the camera from the island's centre. */
private const val ZOOM_MIN = 1.5f
private const val ZOOM_MAX = 9f
/** island_novice.glb is about 1.9 units wide as Meshy made it. */
private const val ISLAND_SCALE = 0.5f
/** Middle of the flat stone circle at the front of the island. */
private val SEAT = Float3(0.029f, 0.111f, 0.2245f)
/** Meshy Earth platform: measured medallion surface y=0.222 in model units. */
private const val EARTH_GROUND = 0.111f
private val EARTH_SEAT = Float3(0f, EARTH_GROUND + 0.002f, 0.080f)
private const val EARTH_PLATFORM_RADIUS = 0.29f
/** Bounding radii in unscaled model units, measured from the detached stones. */
private val ROCK_RADII = floatArrayOf(
    0.2319f, 0.2280f, 0.2235f, 0.1520f, 0.1076f, 0.1126f, 0.0530f,
    0.0440f, 0.0456f, 0.0411f, 0.0335f, 0.0460f, 0.0306f, 0.0293f
)
/** Meshy Fire island: the flat basalt top is at y=0.32 in model units. */
private const val FIRE_GROUND = 0.16f
/** Middle of the stone circle at the front, where Bodhi sits. */
private val FIRE_SEAT = Float3(0f, FIRE_GROUND + 0.002f, 0.225f)
/** The lava pool in the crater, and the foot of the volcano below it. */
private val CRATER = Float3(0.0375f, 0.352f, -0.255f)
private val VOLCANO_BASE = Float3(0.0375f, FIRE_GROUND, -0.24f)
/** Bounding radii of rock_01.. in unscaled model units (prepare script). */
private val FIRE_ROCK_RADII = floatArrayOf(
    0.1019f, 0.0896f, 0.0723f, 0.0510f, 0.0257f, 0.0266f, 0.0222f, 0.0202f
)
/** Points on the glowing cracks of the top, x y z in group units; none near the seat. */
private val FIRE_CRACKS = floatArrayOf(
    -0.2056f, 0.1654f, -0.0246f, 0.4072f, 0.1683f, 0.0293f, 0.1512f, 0.1468f, 0.3711f,
    -0.1159f, 0.166f, -0.4011f, -0.2272f, 0.1753f, 0.3156f, 0.1028f, 0.1611f, 0.0251f,
    -0.3376f, 0.1638f, -0.2786f, -0.39f, 0.1584f, 0.1236f, 0.2412f, 0.165f, -0.1388f,
    0.3035f, 0.1618f, 0.2058f, -0.3925f, 0.1635f, -0.065f, -0.1032f, 0.1846f, -0.1654f,
    -0.2201f, 0.1608f, 0.1517f, -0.0757f, 0.1613f, 0.039f, -0.264f, 0.1646f, -0.1531f,
    0.1857f, 0.1602f, 0.1356f, 0.2226f, 0.1626f, -0.0144f, 0.2908f, 0.1641f, 0.0882f,
    -0.2939f, 0.1647f, 0.0695f, -0.1432f, 0.1468f, 0.3663f, 0.0228f, 0.1626f, -0.0306f,
    0.3023f, 0.1641f, 0.3031f, -0.3f, 0.1591f, -0.0464f, -0.3881f, 0.1687f, 0.0297f,
    0.3754f, 0.1557f, 0.1259f, -0.2508f, 0.1673f, -0.2552f, 0.2436f, 0.16f, 0.3702f,
    0.1559f, 0.1665f, -0.1136f, -0.1305f, 0.1639f, -0.0717f, -0.2503f, 0.1605f, 0.2328f,
    0.2292f, 0.157f, 0.2138f, 0.3117f, 0.1664f, 0.0168f, -0.173f, 0.1679f, -0.1447f,
    0.1903f, 0.1622f, 0.0488f, -0.169f, 0.1624f, 0.0325f, 0.2536f, 0.1555f, 0.1439f,
    -0.3116f, 0.1638f, 0.1329f, 0.2233f, 0.1664f, -0.0775f, -0.2532f, 0.1641f, 0.0163f,
    -0.2566f, 0.164f, -0.089f
)
/** Where lava from the crater may land, x y z in group units: away from Bodhi, and no path over him. */
private val FIRE_LANDINGS = floatArrayOf(
    -0.18f, 0.1633f, -0.06f, 0.3f, 0.1635f, 0.3f, 0.32f, 0.1631f, -0.28f,
    -0.3f, 0.1611f, 0.3f, 0.14f, 0.1606f, 0.02f, -0.28f, 0.1593f, -0.34f,
    -0.4f, 0.1678f, 0.06f, 0.38f, 0.1654f, -0.04f, 0.0f, 0.1634f, -0.1f,
    -0.36f, 0.1636f, -0.12f, -0.22f, 0.16f, 0.12f, 0.28f, 0.1616f, 0.12f,
    0.22f, 0.1619f, -0.12f, -0.22f, 0.1642f, -0.2f, -0.34f, 0.1626f, 0.18f,
    0.26f, 0.1628f, -0.0f, -0.34f, 0.165f, -0.24f, -0.08f, 0.1613f, -0.0f,
    -0.28f, 0.164f, 0.02f, 0.34f, 0.1635f, -0.14f, 0.38f, 0.1673f, 0.08f,
    0.04f, 0.1606f, -0.0f, 0.12f, 0.1765f, -0.1f, 0.36f, 0.1639f, 0.18f,
    0.26f, 0.1596f, 0.22f, -0.28f, 0.1641f, -0.08f, -0.26f, 0.1589f, 0.22f,
    -0.14f, 0.1653f, -0.14f, -0.16f, 0.1608f, 0.04f, -0.4f, 0.166f, -0.04f,
    0.26f, 0.1562f, -0.34f, 0.2f, 0.1603f, 0.08f
)
private const val SMOKE_PUFFS = 10
private const val BUBBLES = 5
/** How far the crater pool swells when the volcano is tapped, in model units (its rim is about 0.06 higher). */
private const val POOL_RISE = 0.03f
/** The crater pool's surface at rest, in group units (model y 0.652). */
private const val POOL_Y = 0.326f
private const val LAVA_BLOBS = 14
private const val FLAMES = 16
/**
 * fx_flame.glb is a real fire simulation baked in Blender: 48 frames of one
 * burst igniting, burning and dying out, in an 8 x 6 sheet. The first
 * FLAME_FRAMES hold the fire; each flame plays them once.
 */
private const val FLAME_COLS = 8
private const val FLAME_ROWS = 6
private const val FLAME_FRAMES = 44
/** How fast the lava pattern slides down the streams, in texture repeats per second. */
private const val LAVA_FLOW_SPEED = 0.12f
private const val GROUND_REACTION_S = 5f
private const val GROUND_SECTORS = 8
/** Bodhi seated in prayer: how tall he sits on the stone, in group units. */
private const val KNEELING_HEIGHT = 0.29f
/** bodhi_praying.glb's seated height in its own units (feet at 0, crown at 1.9). */
private const val PRAYING_MODEL_HEIGHT = 1.9f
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

/** One disconnected boulder. Idle movement is about its own centred pivot. */
private class FloatingRock(val node: Node, val radius: Float, val index: Int) {
    val rest = node.position
    val phase = index * 2.39996f
    val angle = kotlin.math.atan2(rest.z, rest.x)
    var displacement = 0f
    var velocity = 0f

    fun nudge() {
        velocity = (velocity.coerceAtLeast(0f) + if (radius > 0.1f) 1.15f else 0.65f).coerceAtMost(1.8f)
    }

    fun update(t: Float, dt: Float) {
        // Damped spring: repeated taps stack small impulses; no teleporting and
        // no permanent drift. Substeps keep it stable after slower frames.
        val count = (dt / 0.016f).toInt().coerceAtLeast(1) + 1
        val h = dt / count
        repeat(count) {
            velocity += (-24f * displacement - 5.5f * velocity) * h
            displacement += velocity * h
            val limit = if (radius > 0.1f) 0.28f else 0.15f
            if (displacement > limit) { displacement = limit; velocity = velocity.coerceAtMost(0f) }
            if (displacement < -0.035f) { displacement = -0.035f; velocity = velocity.coerceAtLeast(0f) }
        }
        val idle = if (radius > 0.1f) 0.028f else 0.018f
        node.position = Float3(
            rest.x + idle * 0.45f * cos(t * 0.74f + phase) + cos(angle) * displacement,
            rest.y + idle * sin(t * (0.95f + index * 0.025f) + phase) + 0.45f * displacement,
            rest.z + idle * 0.45f * sin(t * 0.63f + phase) + sin(angle) * displacement
        )
        node.rotation = Float3(
            4.5f * sin(t * 0.72f + phase) + 42f * displacement,
            8f * cos(t * 0.37f + phase) + 85f * displacement,
            4f * cos(t * 0.65f + phase) - 36f * displacement
        )
    }
}

private class GroundRock(val node: Node, val index: Int)

/** One puff of smoke, lava blob or flame. Kept and reused, hidden while idle. */
private class Fx(val node: ModelNode) {
    var active = false
    var born = 0f
    var life = 1f
    var start = Float3(0f)
    var end = Float3(0f)
    var size = 0f
    var drift = Float3(0f)
    var seed = 0f
    var arc = 0f
    /** Texture window for a flipbook: which cell of the sheet shows. */
    val uv = FloatArray(9)

    /** Show cell [frame] of a [cols] x [rows] sheet (row 0 at the top). */
    fun frame(frame: Int, cols: Int, rows: Int) {
        val sx = 1f / cols
        val sy = 1f / rows
        val ox = (frame % cols) * sx
        val oy = (frame / cols) * sy
        // Filled so that it reads the same whichever side the shader multiplies.
        uv[0] = sx; uv[1] = 0f; uv[2] = ox
        uv[3] = 0f; uv[4] = sy; uv[5] = oy
        uv[6] = ox; uv[7] = oy; uv[8] = 1f
        node.materialInstances.firstOrNull()?.firstOrNull()?.apply {
            setParameter("baseColorUvMatrix", com.google.android.filament.MaterialInstance.FloatElement.MAT3, uv, 0, 1)
            setParameter("emissiveUvMatrix", com.google.android.filament.MaterialInstance.FloatElement.MAT3, uv, 0, 1)
        }
    }

    fun hide() {
        active = false
        node.scale = Float3(HIDDEN)
    }

    /** Fade and glow; [rgb] is the base colour the material had in Blender. */
    fun tint(rgb: Float3, alpha: Float, glow: Float3) {
        node.materialInstances.firstOrNull()?.firstOrNull()?.apply {
            setParameter("baseColorFactor", rgb.x, rgb.y, rgb.z, alpha)
            setParameter("emissiveFactor", glow.x, glow.y, glow.z)
        }
    }
}

/** A wave travels from the actual touch to each section of the medallion. */
private fun groundAngle(index: Int) = 2f * PI.toFloat() * index / GROUND_SECTORS + 0.15f
private fun groundRadius(index: Int) = 0.49f + 0.025f * sin(index * 2.3f)
private fun groundWaveAge(age: Float, index: Int, tap: Float3): Float {
    val angle = groundAngle(index)
    val radius = groundRadius(index)
    return age - kotlin.math.hypot(cos(angle) * radius - tap.x, sin(angle) * radius - tap.z) * 0.65f
}

private fun groundWaveLift(age: Float): Float =
    smooth(age / 0.8f) * (1f - smooth((age - 2.45f) / 1.65f))

/** Everything the frame loop moves, filled once and read every frame. */
private class Held(
    var group: Node? = null,
    var bodhi: ModelNode? = null,
    var treePivot: Node? = null,
    var gone: Boolean = false,
    var now: Float = 0f,
    var startNanos: Long = 0L,
    var lastNanos: Long = 0L,
    var shakeAt: Float = -100f,
    var shakeDir: Float = 1f,
    /** The reaction animation playing (1 and up in bodhi_praying.glb), or -1 while he prays. */
    var reacting: Int = -1,
    var reactEnd: Float = 0f,
    var lastReaction: Int = -1,
    val petals: MutableList<Petal> = mutableListOf(),
    val rocks: MutableList<FloatingRock> = mutableListOf(),
    val groundRocks: MutableList<GroundRock> = mutableListOf(),
    var floorMorphInstance: Int = 0,
    val floorMorphWeights: FloatArray = FloatArray(GROUND_SECTORS),
    var groundWasActive: Boolean = false,
    var groundAt: Float = -100f,
    var groundTap: Float3 = Float3(0f),
    /** Fire island: the lava layer's material, whose glow pattern slides downhill. */
    var lava: com.google.android.filament.MaterialInstance? = null,
    val lavaMatrix: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f),
    val smoke: MutableList<Fx> = mutableListOf(),
    val blobs: MutableList<Fx> = mutableListOf(),
    val flames: MutableList<Fx> = mutableListOf(),
    var nextSmoke: Float = 0f,
    /** The molten pool in the crater: it drifts and glows, and swells on a tap. */
    var pool: Node? = null,
    var poolRest: Float3 = Float3(0f),
    var poolMaterial: com.google.android.filament.MaterialInstance? = null,
    val poolMatrix: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f),
    var poolLift: Float = 0f,
    val bubbles: MutableList<Fx> = mutableListOf(),
    var nextBubble: Float = 0f,
    var burstAt: Float = -100f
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
    onPremium: (() -> Unit)? = null,
    onProgress: (Float) -> Unit = {},
    // A caller that adds and removes the island while its own screen stays open
    // must own these: SceneView frees the engine before the models when they go
    // with the island, and the model library then crashes.
    engine: com.google.android.filament.Engine = rememberEngine(),
    modelLoader: io.github.sceneview.loaders.ModelLoader = rememberModelLoader(engine)
) {
    val context = LocalContext.current
    val prefs = remember { ZenPrefs(context) }
    var selected by remember { mutableStateOf(prefs.island) }
    // Derive the effective scene on every ownership change, including refunds.
    val island = chooseIsland(RankProtection.active, selected, rank.element)
    var switched by remember { mutableStateOf(false) }
    val sounds = remember { IslandSounds.get(context) }
    // A new island is a new scene. The engine and model loader live out here,
    // so they outlast the models of the island being replaced.
    key(island) {
        IslandView(
            rank = rank,
            island = island,
            switched = switched,
            onSwitch = { to ->
                if (to != IslandChoice.BLOSSOM && !RankProtection.active) {
                    // Never launch Play or leave an enforced focus session.
                    if (onPremium != null) onPremium()
                    else Toast.makeText(context, R.string.premium_island_locked, Toast.LENGTH_SHORT).show()
                } else if (to != island) {
                    switched = true
                    selected = to
                    prefs.island = to
                }
            },
            onClose = onClose,
            sounds = sounds,
            blurWindowBehind = blurWindowBehind,
            onProgress = onProgress,
            engine = engine,
            modelLoader = modelLoader
        )
    }
}

/**
 * One island's scene. [switched] means it replaced another island while open:
 * the island rises in again, but the dimming and blur behind stay put.
 */
@Composable
private fun IslandView(
    rank: Rank,
    island: IslandChoice,
    switched: Boolean,
    onSwitch: (IslandChoice) -> Unit,
    onClose: () -> Unit,
    sounds: IslandSounds,
    blurWindowBehind: Boolean,
    onProgress: (Float) -> Unit,
    engine: com.google.android.filament.Engine,
    modelLoader: io.github.sceneview.loaders.ModelLoader
) {
    val isEarth = island == IslandChoice.STONE
    val isFire = island == IslandChoice.FIRE
    val seat = when (island) {
        IslandChoice.BLOSSOM -> SEAT
        IslandChoice.STONE -> EARTH_SEAT
        IslandChoice.FIRE -> FIRE_SEAT
    }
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
        val islandNode = model(when (island) {
            IslandChoice.BLOSSOM -> "island_novice"
            IslandChoice.STONE -> "island_earth"
            IslandChoice.FIRE -> "island_fire"
        }, ISLAND_SCALE)
        group.addChildNode(islandNode)
        if (isEarth) {
            // Each Meshy loose part is exported in its own local coordinates.
            ROCK_RADII.forEachIndexed { i, radius ->
                val name = "rock_${(i + 1).toString().padStart(2, '0')}"
                islandNode.nodes.firstOrNull { it.name == name }?.let { held.rocks += FloatingRock(it, radius, i) }
            }
            repeat(GROUND_SECTORS) { i ->
                val name = "ground_rock_${(i + 1).toString().padStart(2, '0')}"
                islandNode.nodes.firstOrNull { it.name == name }?.let { held.groundRocks += GroundRock(it, i) }
            }
            // Prepared ground mesh has eight local glTF position morph targets.
            // Keep the rock reaction as a fallback for an older island asset.
            islandNode.nodes.firstOrNull { it.name == "island_ground" }?.let { floor ->
                val manager = engine.renderableManager
                val instance = manager.getInstance(floor.entity)
                if (instance != 0 && manager.getMorphTargetCount(instance) == GROUND_SECTORS) {
                    held.floorMorphInstance = instance
                }
            }
        } else if (isFire) {
            FIRE_ROCK_RADII.forEachIndexed { i, radius ->
                val name = "rock_${(i + 1).toString().padStart(2, '0')}"
                islandNode.nodes.firstOrNull { it.name == name }?.let { held.rocks += FloatingRock(it, radius, i) }
            }
            // The lava layer: its emissive pattern uses a second UV set laid out
            // downhill from the crater, so sliding that UV makes the lava flow.
            islandNode.nodes.firstOrNull { it.name == "lava_flow" }?.let { lava ->
                val manager = engine.renderableManager
                val instance = manager.getInstance(lava.entity)
                if (instance != 0) held.lava = manager.getMaterialInstanceAt(instance, 0)
            }
            islandNode.nodes.firstOrNull { it.name == "crater_lava" }?.let { pool ->
                held.pool = pool
                held.poolRest = pool.position
                val manager = engine.renderableManager
                val instance = manager.getInstance(pool.entity)
                if (instance != 0) held.poolMaterial = manager.getMaterialInstanceAt(instance, 0)
            }
        } else held.treePivot = islandNode.nodes.firstOrNull { it.name == "tree_pivot" }

        // Seated cross-legged in prayer (Meshy, rigged in Blender): animation 0 is the
        // breathing loop, then his tap reactions, a nod and a stare. The stare opens
        // his eyes with a morph target in its own animation, so no code swaps anything.
        held.bodhi = model("bodhi_praying", KNEELING_HEIGHT / PRAYING_MODEL_HEIGHT).apply {
            position = seat
            rotation = Float3(0f, BODHI_YAW, 0f)
            if (animationCount > 0) playAnimation(0, speed = 1f, loop = true)
        }.also { group.addChildNode(it) }

        repeat(if (island == IslandChoice.BLOSSOM) PETALS else 0) {
            val node = model("petal", HIDDEN)
            group.addChildNode(node)
            held.petals += Petal(node)
        }
        if (isFire) {
            fun fx(name: String, count: Int, into: MutableList<Fx>) = repeat(count) {
                val node = model(name, HIDDEN)
                group.addChildNode(node)
                into += Fx(node)
            }
            fx("fx_smoke", SMOKE_PUFFS, held.smoke)
            fx("fx_blob", LAVA_BLOBS, held.blobs)
            fx("fx_flame", FLAMES, held.flames)
            fx("fx_blob", BUBBLES, held.bubbles)
        }
        add(group)
    }

    val random = remember { java.util.Random() }

    // A puff of smoke rises from the crater, drifts with the wind and thins out.
    fun puff(at: Float, strong: Boolean = false) {
        val p = held.smoke.firstOrNull { !it.active } ?: return
        p.active = true
        p.born = at
        p.life = (if (strong) 4.5f else 5.5f) + random.nextFloat() * 2.5f
        p.start = Float3(CRATER.x + (random.nextFloat() - 0.5f) * 0.035f, CRATER.y + 0.01f,
            CRATER.z + (random.nextFloat() - 0.5f) * 0.035f)
        p.drift = Float3(0.012f + (random.nextFloat() - 0.5f) * 0.03f, 0.045f + random.nextFloat() * 0.03f,
            -0.006f + (random.nextFloat() - 0.5f) * 0.025f)
        p.size = (if (strong) 0.1f else 0.075f) + random.nextFloat() * 0.04f
        p.arc = if (strong) 0.85f else 0.55f
        p.seed = if (random.nextBoolean()) 1f else -1f
    }

    fun shakeTree() {
        sounds.play(IslandSounds.Cue.TREE)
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
    // (a nod or a stare, never the same twice running), and the prayer
    // starts again from its first pose, which every reaction begins and ends in.
    fun react() {
        val bodhi = held.bodhi ?: return
        if (held.reacting >= 0 || bodhi.animationCount < 2) return
        val choices = (1 until bodhi.animationCount).filter { it != held.lastReaction }
        val i = choices.random()
        sounds.play(IslandSounds.Cue.BODHI)
        bodhi.stopAnimation(0)
        bodhi.playAnimation(i, speed = 1f, loop = false)
        held.reacting = i
        held.lastReaction = i
        held.reactEnd = held.now + bodhi.animator.getAnimationDuration(i)
    }

    // The volcano erupts: glowing lava blobs arc out of the crater and land
    // around the island (never on or over Bodhi's circle), then cool and vanish.
    fun erupt() {
        val t = held.now
        if (t - held.burstAt < 1.2f) return
        held.burstAt = t
        sounds.play(IslandSounds.Cue.ROCK)
        val spots = (0 until FIRE_LANDINGS.size / 3).shuffled(random)
        held.blobs.filter { !it.active }.forEachIndexed { i, b ->
            val k = spots[i % spots.size] * 3
            b.active = true
            // The pool swells first, then the lava comes out.
            b.born = t + 0.3f + i * 0.05f + random.nextFloat() * 0.18f
            b.start = Float3(CRATER.x + (random.nextFloat() - 0.5f) * 0.03f, CRATER.y,
                CRATER.z + (random.nextFloat() - 0.5f) * 0.03f)
            b.end = Float3(FIRE_LANDINGS[k] + (random.nextFloat() - 0.5f) * 0.02f, FIRE_LANDINGS[k + 1],
                FIRE_LANDINGS[k + 2] + (random.nextFloat() - 0.5f) * 0.02f)
            b.arc = 0.16f + random.nextFloat() * 0.14f
            b.life = 0.85f + random.nextFloat() * 0.45f
            b.size = 0.022f + random.nextFloat() * 0.02f
            b.seed = random.nextFloat() * 6.28f
        }
        // A thicker cough of smoke goes up with it.
        repeat(3) { puff(t + it * 0.15f, strong = true) }
    }

    // Fire bursts out of the glowing cracks nearest the touch: at each crack a
    // big flame and a smaller one beside it, each playing the baked fire once
    // at its own speed and mirrored at random, so no two burn alike.
    // [cracks] are indices into FIRE_CRACKS, nearest first.
    fun ignite(cracks: List<Int>) {
        val t = held.now
        val free = held.flames.filter { !it.active }.toMutableList()
        cracks.take(4 + random.nextInt(2)).shuffled(random).forEachIndexed { i, c ->
            repeat(2) { layer ->
                val f = free.removeFirstOrNull() ?: return
                val side = if (layer == 0) 0f else (if (random.nextBoolean()) 1f else -1f) * 0.03f
                f.active = true
                f.born = t + i * 0.07f + layer * (0.12f + random.nextFloat() * 0.15f) + random.nextFloat() * 0.08f
                f.start = Float3(FIRE_CRACKS[c * 3] + side + (random.nextFloat() - 0.5f) * 0.012f,
                    FIRE_CRACKS[c * 3 + 1] - 0.006f,
                    FIRE_CRACKS[c * 3 + 2] + (random.nextFloat() - 0.5f) * 0.012f)
                f.arc = 20f + random.nextFloat() * 8f          // frames per second
                f.life = FLAME_FRAMES / f.arc
                f.size = (if (layer == 0) 0.2f else 0.13f) + random.nextFloat() * 0.06f
                f.seed = if (random.nextBoolean()) 1f else -1f
            }
        }
    }

    // A tap on Bodhi makes him react. Earth rocks use their moving world-space
    // pivots; the empty part of the stone medallion starts a ground reaction.
    val onTap: (android.view.MotionEvent) -> Unit = tap@{ e ->
        val group = held.group ?: return@tap
        if (held.gone) return@tap
        fun screen(p: Float3): io.github.sceneview.collision.Vector3 {
            val w = group.getWorldPosition(p)
            return cameraNode.worldToScreenPoint(io.github.sceneview.collision.Vector3(w.x, w.y, w.z))
        }
        val feet = screen(seat)
        val head = screen(Float3(seat.x, seat.y + KNEELING_HEIGHT, seat.z))
        val tall = kotlin.math.hypot(head.x - feet.x, head.y - feet.y).coerceAtLeast(40f)
        val mid = (feet.x + head.x) / 2f to (feet.y + head.y) / 2f
        val toBodhi = kotlin.math.hypot(mid.first - e.x, mid.second - e.y)
        // On Fire the volcano rises right behind him: a tap nearer its cone is for the volcano.
        val nearerVolcano = isFire && screen(Float3(CRATER.x, (CRATER.y + VOLCANO_BASE.y) / 2f, CRATER.z))
            .let { kotlin.math.hypot(it.x - e.x, it.y - e.y) } < toBodhi
        if (toBodhi < 0.6f * tall && !nearerVolcano) {
            react()
            return@tap
        }
        if (isEarth || isFire) {
            fun rockScreen(rock: FloatingRock, local: Float3): io.github.sceneview.collision.Vector3 {
                val w = rock.node.getWorldPosition(local)
                return cameraNode.worldToScreenPoint(io.github.sceneview.collision.Vector3(w.x, w.y, w.z))
            }
            // Use the projected position and size of each rock now, not its
            // initial 2D image location. Orbit, zoom and animation remain valid.
            val hit = held.rocks.mapNotNull { rock ->
                val c = rockScreen(rock, Float3(0f))
                val r = rock.radius
                val reach = listOf(Float3(r, 0f, 0f), Float3(0f, r, 0f), Float3(0f, 0f, r))
                    .maxOf { p -> rockScreen(rock, p).let { kotlin.math.hypot(it.x - c.x, it.y - c.y) } }
                    .coerceAtLeast(12f)
                val d = kotlin.math.hypot(c.x - e.x, c.y - e.y)
                if (d <= reach * 1.12f) rock to (d / reach) else null
            }.minByOrNull { it.second }?.first
            if (hit != null) {
                hit.nudge()
                sounds.play(IslandSounds.Cue.ROCK)
                return@tap
            }
            if (isFire) {
                // The volcano: anywhere on its cone, sized by how tall it looks now.
                val top = screen(CRATER)
                val foot = screen(VOLCANO_BASE)
                val tall = kotlin.math.hypot(top.x - foot.x, top.y - foot.y).coerceAtLeast(30f)
                val mid = screen(Float3(CRATER.x, (CRATER.y + VOLCANO_BASE.y) / 2f, CRATER.z))
                if (kotlin.math.hypot(mid.x - e.x, mid.y - e.y) < 0.8f * tall ||
                    kotlin.math.hypot(top.x - e.x, top.y - e.y) < 0.45f * tall) {
                    erupt()
                    return@tap
                }
                // The ground: the cracks nearest the finger on screen, if the finger
                // is on the island at all. Screen distances keep it right at any zoom.
                val here = screen(FIRE_SEAT)
                val unit = screen(Float3(FIRE_SEAT.x + 0.1f, FIRE_SEAT.y, FIRE_SEAT.z))
                    .let { kotlin.math.hypot(it.x - here.x, it.y - here.y) }.coerceAtLeast(8f)
                val ranked = (0 until FIRE_CRACKS.size / 3).map { i ->
                    val c = screen(Float3(FIRE_CRACKS[i * 3], FIRE_CRACKS[i * 3 + 1], FIRE_CRACKS[i * 3 + 2]))
                    i to kotlin.math.hypot(c.x - e.x, c.y - e.y)
                }.sortedBy { it.second }
                if (ranked.first().second < 1.3f * unit) {
                    ignite(ranked.filter { it.second < 2.2f * unit }.map { it.first })
                }
                return@tap
            }

            // Intersect the touch ray with the real top of the medallion. Unlike
            // a projected ellipse, this remains accurate under perspective,
            // rotating, zooming and the island's vertical idle motion.
            val ray = cameraNode.motionEventToRay(e)
            val plane = group.getWorldPosition(Float3(0f, EARTH_GROUND, 0f))
            if (ray.direction.y < -0.0001f) {
                val distance = (plane.y - ray.origin.y) / ray.direction.y
                if (distance >= 0f) {
                    val world = ray.getPoint(distance)
                    val local = group.getLocalPosition(Float3(world.x, world.y, world.z))
                    if (kotlin.math.hypot(local.x, local.z) <= EARTH_PLATFORM_RADIUS &&
                        held.now - held.groundAt >= GROUND_REACTION_S) {
                        held.groundTap = Float3(local.x / ISLAND_SCALE, 0f, local.z / ISLAND_SCALE)
                        held.groundAt = held.now
                        sounds.play(IslandSounds.Cue.FLOOR)
                    }
                }
            }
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
    // Everything around the island: dimming, blur, buttons and labels.
    val chrome: () -> Float = { if (switched && !closing) 1f else appear.value }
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
    val activity = androidx.activity.compose.LocalActivity.current
    LaunchedEffect(activity) {
        snapshotFlow { chrome() }.collect(onProgress)
    }
    LaunchedEffect(activity) {
        if (!blurWindowBehind) return@LaunchedEffect
        val window = activity?.window ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@LaunchedEffect
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        snapshotFlow { chrome() }.collect { a ->
            window.attributes = window.attributes.apply { blurBehindRadius = (BLUR_RADIUS * a).toInt() }
        }
    }
    var showHint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(3500); showHint = false }
    val hintAlpha by animateFloatAsState(if (showHint) 1f else 0f, tween(800), label = "hint")

    // The rest of the app darkens behind the island.
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f * chrome()))) {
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
                if (held.startNanos == 0L) held.startNanos = frameNanos
                val t = (frameNanos - held.startNanos) / 1_000_000_000f
                val dt = if (held.lastNanos == 0L) 0f else
                    ((frameNanos - held.lastNanos) / 1_000_000_000f).coerceIn(0f, 0.08f)
                held.lastNanos = frameNanos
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

                // Earth mastery: independent, gently suspended boulders. A tap
                // gives one rock a spring impulse and the others keep hovering.
                held.rocks.forEach { it.update(t, dt) }

                // The real stone floor bends first; a ripple of separate
                // textured boulders then breaks through it. Both use the same
                // travelling wave and return exactly to their initial state.
                // The central seat remains static, so Bodhi stays grounded.
                val groundAge = t - held.groundAt
                val groundActive = groundAge in 0f..GROUND_REACTION_S
                if (groundActive || held.groundWasActive) {
                    for (i in 0 until GROUND_SECTORS) {
                        held.floorMorphWeights[i] = if (groundActive)
                            groundWaveLift(groundWaveAge(groundAge, i, held.groundTap)) else 0f
                    }
                    if (held.floorMorphInstance != 0) {
                        engine.renderableManager.setMorphWeights(held.floorMorphInstance, held.floorMorphWeights, 0)
                    }
                    held.groundRocks.forEach { rock ->
                        val n = rock.node
                        val angle = groundAngle(rock.index)
                        val r = groundRadius(rock.index)
                        val x = cos(angle) * r
                        val z = sin(angle) * r
                        val age = groundWaveAge(groundAge, rock.index, held.groundTap) - 0.12f
                        val lift = if (groundActive) groundWaveLift(age) else 0f
                        if (lift <= 0.001f) {
                            n.scale = Float3(HIDDEN)
                            n.position = Float3(0f, -0.8f, 0f)
                        } else {
                            val size = 0.35f + 0.09f * sin(rock.index * 1.8f).let { (it + 1f) / 2f }
                            n.scale = Float3(size)
                            n.position = Float3(x, EARTH_GROUND / ISLAND_SCALE - 0.13f +
                                lift * (0.38f + 0.055f * sin(rock.index * 1.5f)) +
                                0.012f * lift * sin(age * 4f + angle), z)
                            n.rotation = Float3(20f * lift * cos(angle), angle * 57.29578f +
                                5f * lift * sin(age * 2f), -20f * lift * sin(angle))
                        }
                    }
                }
                held.groundWasActive = groundActive

                // Fire: the lava pattern slides downhill, smoke drifts up, and any
                // lava burst or ground flames play out.
                held.lava?.let { lava ->
                    // Both slots: the shader may multiply either side of the vector.
                    val off = -((t * LAVA_FLOW_SPEED) % 1f)
                    held.lavaMatrix[5] = off
                    held.lavaMatrix[7] = off
                    lava.setParameter("emissiveUvMatrix",
                        com.google.android.filament.MaterialInstance.FloatElement.MAT3, held.lavaMatrix, 0, 1)
                }
                // The crater pool: its crust drifts slowly and its glow breathes.
                // A volcano tap swells it towards the rim, it sloshes, then settles.
                held.pool?.let { pool ->
                    val s = t - held.burstAt
                    val swell = if (s in 0f..4f) smooth(s / 0.35f) * (1f - smooth((s - 1.5f) / 1.6f)) else 0f
                    val slosh = if (s in 0f..4f) 0.0035f * sin(s * 9f) * kotlin.math.exp(-1.2f * s) else 0f
                    held.poolLift = POOL_RISE * swell + slosh
                    pool.position = Float3(held.poolRest.x, held.poolRest.y + held.poolLift, held.poolRest.z)
                    held.poolMaterial?.let { m ->
                        val ox = (t * 0.011f) % 1f
                        val oy = (t * 0.007f) % 1f
                        held.poolMatrix[2] = ox; held.poolMatrix[5] = oy
                        held.poolMatrix[6] = ox; held.poolMatrix[7] = oy
                        m.setParameter("baseColorUvMatrix",
                            com.google.android.filament.MaterialInstance.FloatElement.MAT3, held.poolMatrix, 0, 1)
                        m.setParameter("emissiveUvMatrix",
                            com.google.android.filament.MaterialInstance.FloatElement.MAT3, held.poolMatrix, 0, 1)
                        val glow = 1.05f + 0.14f * sin(t * 1.7f) + 0.07f * sin(t * 4.3f + 1f) + 0.7f * swell
                        m.setParameter("emissiveFactor", glow, glow * (0.96f + 0.04f * swell), glow)
                    }
                }
                if (isFire) {
                    val cam = held.group?.getLocalPosition(cameraNode.worldPosition)
                    // Bubbles swell on the pool and pop.
                    if (t >= held.nextBubble) {
                        held.bubbles.firstOrNull { !it.active }?.let { b ->
                            val a = random.nextFloat() * 6.283f
                            val r = 0.028f * kotlin.math.sqrt(random.nextFloat())
                            b.active = true
                            b.born = t
                            b.life = 0.7f + random.nextFloat() * 0.5f
                            b.start = Float3(CRATER.x + r * cos(a), POOL_Y, CRATER.z + r * sin(a))
                            b.size = 0.007f + random.nextFloat() * 0.007f
                        }
                        held.nextBubble = t + 0.3f + random.nextFloat() * 0.6f
                    }
                    held.bubbles.forEach { b ->
                        if (!b.active) return@forEach
                        val age = t - b.born
                        if (age >= b.life) { b.hide(); return@forEach }
                        val k = age / b.life
                        // Grows as a dome, then bursts in the last moment.
                        val s = b.size * (if (k < 0.85f) smooth(k / 0.85f) else 1f + 3f * (k - 0.85f))
                        val a = if (k < 0.85f) 1f else 1f - (k - 0.85f) / 0.15f
                        b.node.position = Float3(b.start.x, b.start.y + held.poolLift * ISLAND_SCALE, b.start.z)
                        b.node.scale = Float3(s, s * 0.55f, s)
                        b.tint(Float3(0.9f, 0.35f, 0.05f), a, Float3(1f, 0.55f, 0.12f) * (1.5f * a))
                    }
                    fun face(n: ModelNode) = cam?.let { c ->
                        val yaw = kotlin.math.atan2(c.x - n.position.x, c.z - n.position.z) * 57.29578f
                        n.rotation = Float3(0f, yaw, 0f)
                    }
                    if (t >= held.nextSmoke) {
                        puff(t)
                        held.nextSmoke = t + 0.55f + random.nextFloat() * 0.9f
                    }
                    held.smoke.forEach { p ->
                        if (!p.active) return@forEach
                        val age = t - p.born
                        if (age < 0f) return@forEach
                        if (age >= p.life) { p.hide(); return@forEach }
                        val k = age / p.life
                        val s = p.size * (0.6f + 2.2f * k)
                        p.node.position = Float3(p.start.x + p.drift.x * age + 0.012f * sin(age * 0.9f + p.seed),
                            p.start.y + p.drift.y * age * (1f - 0.25f * k), p.start.z + p.drift.z * age)
                        p.node.scale = Float3(s * p.seed, s, s)
                        face(p.node)
                        val a = p.arc * smooth(age / 0.7f) * (1f - smooth((k - 0.35f) / 0.65f))
                        p.tint(Float3(1f), a, Float3(0.35f * a))
                    }
                    held.blobs.forEach { b ->
                        if (!b.active) return@forEach
                        val age = t - b.born
                        if (age < 0f) return@forEach
                        val orange = Float3(1f, 0.42f, 0.06f)
                        if (age < b.life) {
                            // In flight: a ballistic arc from the crater to its spot.
                            val k = age / b.life
                            b.node.position = Float3(b.start.x + (b.end.x - b.start.x) * k,
                                b.start.y + (b.end.y - b.start.y) * k + b.arc * 4f * k * (1f - k),
                                b.start.z + (b.end.z - b.start.z) * k)
                            b.node.rotation = Float3(age * 260f + b.seed * 50f, age * 180f, 0f)
                            val s = b.size * smooth(age / 0.12f)
                            b.node.scale = Float3(s, s * 1.15f, s).let { if (s <= 0f) Float3(HIDDEN) else it }
                            b.tint(Float3(0.45f, 0.08f, 0.01f), 1f, orange * 1.6f)
                        } else {
                            // Landed: splats flat, cools from orange to dark rock, then goes.
                            val r = age - b.life
                            if (r > 2.6f) { b.hide(); return@forEach }
                            val squash = smooth(r / 0.12f)
                            b.node.position = Float3(b.end.x, b.end.y + b.size * 0.25f * (1f - squash), b.end.z)
                            b.node.rotation = Float3(0f, b.seed * 57f, 0f)
                            b.node.scale = Float3(b.size * (1f + 0.7f * squash), b.size * (1.15f - 0.75f * squash),
                                b.size * (1f + 0.7f * squash))
                            val heat = 1f - smooth(r / 1.9f)
                            val a = 1f - smooth((r - 1.8f) / 0.8f)
                            b.tint(Float3(0.12f + 0.33f * heat, 0.05f + 0.03f * heat, 0.04f), a, orange * (1.6f * heat * a))
                        }
                    }
                    held.flames.forEach { f ->
                        if (!f.active) return@forEach
                        val age = t - f.born
                        if (age < 0f) return@forEach
                        if (age >= f.life) { f.hide(); return@forEach }
                        // The baked fire ignites and dies out by itself; only a
                        // short fade at each end keeps the cards from popping.
                        f.frame((age * f.arc).toInt().coerceIn(0, FLAME_FRAMES - 1), FLAME_COLS, FLAME_ROWS)
                        val a = smooth(age / 0.08f) * (1f - smooth((age - f.life + 0.15f) / 0.15f))
                        f.node.position = f.start
                        f.node.scale = Float3(f.size * f.seed, f.size, f.size)
                        face(f.node)
                        f.tint(Float3(1f), a, Float3(1.25f * a))
                    }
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

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .alpha(chrome())
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            CloseAction(close)
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .alpha(chrome())
                .systemBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(when (island) {
                    IslandChoice.BLOSSOM -> R.string.island_hint_novice
                    IslandChoice.STONE -> R.string.island_hint_earth
                    IslandChoice.FIRE -> R.string.island_hint_fire
                }),
                color = Glass.textPrimary, fontSize = 13.sp,
                modifier = Modifier
                    .alpha(hintAlpha)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Glass.fill)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(stringResource(rank.name), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            Text(stringResource(rank.motto), color = Glass.textSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            GlassBox(corner = 28.dp, modifier = Modifier.widthIn(max = 360.dp)) {
                Row(Modifier.padding(4.dp).fillMaxWidth()) {
                    listOf(
                        IslandChoice.BLOSSOM to R.string.island_name_novice,
                        IslandChoice.STONE to R.string.island_name_earth,
                        IslandChoice.FIRE to R.string.island_name_fire
                    ).forEach { (choice, label) ->
                        val selected = choice == island
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                                .background(if (selected) Glass.textPrimary else Color.Transparent)
                                .selectable(selected, role = Role.Tab) { onSwitch(choice) }
                                .heightIn(min = 48.dp).padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                        ) {
                            if (choice != IslandChoice.BLOSSOM && !RankProtection.active) Crown(20.dp, stringResource(R.string.premium_title))
                            Text(stringResource(label), color = if (selected) Color.Black else Glass.textPrimary,
                                fontSize = 15.sp, modifier = Modifier.padding(horizontal = 5.dp))
                        }
                    }
                }
            }
        }
    }
}
