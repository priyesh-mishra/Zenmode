package com.urbanmonk.zenmode.ui

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import io.github.sceneview.SceneView
import io.github.sceneview.createModelLoader
import io.github.sceneview.safeDestroy
import io.github.sceneview.safeDestroyModelLoader
import io.github.sceneview.utils.destroy

/**
 * The 3D engine and model loader behind [BodhiIsland], owned by the activity so
 * that they outlive every island shown on it and are freed in a fixed order.
 *
 * It also stops the frame loop of each island that goes away. SceneView stops
 * its own when destroyed, but Compose removes an island in the middle of a
 * frame, when this frame's callbacks are already running: the old view's then
 * runs once more and books the next one, for good. It keeps calling the model
 * loader, and once that is freed the native library crashes.
 */
class Island3D(private val activity: Activity) {
    private val eglContext = SceneView.createEglContext()
    val engine = SceneView.createEngine(eglContext)
    val modelLoader = engine.createModelLoader(activity)

    private val handler = Handler(Looper.getMainLooper())
    private val views = mutableSetOf<SceneView>()

    fun shown(view: SceneView) {
        views += view
    }

    /** The island is leaving the screen. Posted, because only between frames does stopping work. */
    fun removed(view: SceneView) {
        handler.post { stopFrames(view) }
    }

    private fun stopFrames(view: SceneView) {
        if (!views.remove(view)) return
        // The loop follows the view's lifecycle, so hand it one that pauses.
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        view.lifecycle = owner.lifecycle
        owner.lifecycle.currentState = Lifecycle.State.CREATED
        view.lifecycle = null
    }

    /** Call from onDestroy, after super: by then nothing on screen may use the engine. */
    fun destroy() {
        // The composition ends with the activity's lifecycle; dropping its view makes sure.
        activity.findViewById<ViewGroup>(android.R.id.content)?.removeAllViews()
        handler.removeCallbacksAndMessages(null)
        views.toList().forEach(::stopFrames)
        engine.safeDestroyModelLoader(modelLoader)
        engine.safeDestroy()
        eglContext.destroy()
    }
}
