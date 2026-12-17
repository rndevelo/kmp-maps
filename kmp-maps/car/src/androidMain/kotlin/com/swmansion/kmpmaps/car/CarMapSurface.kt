package com.swmansion.kmpmaps.car

import android.app.Presentation
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.util.DisplayMetrics
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.maps.MapsInitializer
import com.swmansion.kmpmaps.core.CameraPosition
import com.swmansion.kmpmaps.core.Coordinates
import com.swmansion.kmpmaps.core.MapContentPadding

/**
 * Draws a kmp-maps `Map` on the surface an Android Auto head unit lends to a
 * `MapWithContentTemplate`.
 *
 * The host gives a `Surface`, not a window: it is wrapped in a `VirtualDisplay`, a `Presentation`
 * shows a `ComposeView` on it, and [content] composes there — the same `Map` composable the phone
 * uses, so markers, clusters and custom marker content need no second implementation. This is the
 * pattern Android documents for the Maps SDK on cars (training/cars/apps/library/draw-maps).
 *
 * Gestures arrive as calls on this callback, never as touches, and move [state]'s camera. The host
 * forwards them only if the template's map action strip carries `Action.PAN`.
 *
 * Create it in `Session.onCreateScreen`, and call [onCarConfigurationChanged] from
 * `Session.onCarConfigurationChanged` so the map follows the car's light/dark switch.
 */
public class CarMapSurface(
    private val carContext: CarContext,
    private val sessionLifecycle: Lifecycle,
    initialCamera: CameraPosition,
    private val onMapClick: ((Coordinates) -> Unit)? = null,
    private val content: @Composable (CarMapState) -> Unit,
) : SurfaceCallback {

    public val state: CarMapState = CarMapState(initialCamera, carContext.isDarkMode)

    private var host: Host? = null
    private var density: Float = carContext.resources.displayMetrics.density
    private var anchorX = 0f
    private var anchorY = 0f

    private val sessionObserver =
        object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                MapsInitializer.initialize(carContext, MapsInitializer.Renderer.LATEST, null)
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(this@CarMapSurface)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                tearDown()
                sessionLifecycle.removeObserver(this)
                sessionLifecycle.removeObserver(stateForwarder)
            }
        }

    private val stateForwarder = LifecycleEventObserver { _, event ->
        host?.owner?.follow(event.targetState)
    }

    init {
        sessionLifecycle.addObserver(sessionObserver)
        sessionLifecycle.addObserver(stateForwarder)
    }

    /** Call from `Session.onCarConfigurationChanged`. */
    public fun onCarConfigurationChanged() {
        state.isDarkMode = carContext.isDarkMode
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        tearDown()
        val surface = surfaceContainer.surface ?: return
        if (surfaceContainer.width <= 0 || surfaceContainer.height <= 0) return

        val display =
            carContext
                .getSystemService(DisplayManager::class.java)
                .createVirtualDisplay(
                    VIRTUAL_DISPLAY_NAME,
                    surfaceContainer.width,
                    surfaceContainer.height,
                    surfaceContainer.dpi,
                    surface,
                    0,
                ) ?: return

        density = surfaceContainer.dpi / DisplayMetrics.DENSITY_DEFAULT.toFloat()
        anchorX = surfaceContainer.width / 2f
        anchorY = surfaceContainer.height / 2f
        state.isDarkMode = carContext.isDarkMode

        val owner = SurfaceOwner().apply { follow(sessionLifecycle.currentState) }
        val presentation = Presentation(carContext, display.display)
        presentation.window?.decorView?.let(owner::install)
        val composeView =
            ComposeView(presentation.context).apply {
                owner.install(this)
                setContent { content(state) }
            }
        presentation.setContentView(composeView)
        presentation.show()

        host = Host(display, presentation, composeView, owner, surfaceContainer.width, surfaceContainer.height)
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        val current = host ?: return
        if (visibleArea.isEmpty) return
        anchorX = visibleArea.exactCenterX()
        anchorY = visibleArea.exactCenterY()
        state.contentPadding =
            MapContentPadding(
                top = visibleArea.top.toFloat(),
                bottom = (current.height - visibleArea.bottom).toFloat(),
                start = visibleArea.left.toFloat(),
                end = (current.width - visibleArea.right).toFloat(),
            )
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        // The visible area is what the camera centres on; the stable one adds nothing to a map
        // without overlays of its own.
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        state.cameraPosition = CarMapCamera.scrollBy(state.cameraPosition, distanceX, distanceY, density)
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        // One jump, not an inertial slide: animated content is not allowed while driving (SA-1).
        onScroll(-velocityX * FLING_TRAVEL_SECONDS, -velocityY * FLING_TRAVEL_SECONDS)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        state.cameraPosition =
            CarMapCamera.zoomBy(state.cameraPosition, scaleFactor, focusX, focusY, anchorX, anchorY, density)
    }

    override fun onClick(x: Float, y: Float) {
        val callback = onMapClick ?: return
        CarMapCamera.coordinatesAt(state.cameraPosition, x, y, anchorX, anchorY, density)?.let(callback)
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        tearDown()
    }

    private fun tearDown() {
        val current = host ?: return
        host = null
        // Composition first, so maps-compose releases its MapView while everything is still alive.
        current.composeView.disposeComposition()
        current.owner.destroy()
        current.presentation.dismiss()
        current.display.release()
    }

    private class Host(
        val display: VirtualDisplay,
        val presentation: Presentation,
        val composeView: ComposeView,
        val owner: SurfaceOwner,
        val width: Int,
        val height: Int,
    )

    private companion object {
        const val VIRTUAL_DISPLAY_NAME = "kmp-maps-car"
        const val FLING_TRAVEL_SECONDS = 0.2f
    }
}
