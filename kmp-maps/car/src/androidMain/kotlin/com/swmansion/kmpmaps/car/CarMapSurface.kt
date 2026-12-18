package com.swmansion.kmpmaps.car

import android.app.Presentation
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.util.DisplayMetrics
import kotlin.math.roundToInt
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

    /**
     * The density the virtual display is created with: the PHONE's, not the car's.
     *
     * Google Maps takes its drawing scale from the system's density whatever display it is on —
     * measured on Android Auto (17-12-2026, Poco 3.25 → car 1.0): with the display at the car's
     * density the tiles and labels came out at 3.25 while the view, the camera maths and the marker
     * bitmaps lived at 1.0, so the map zoomed past what the camera said, a pan did not follow the
     * finger and every marker slid off its street when zooming. Giving the display the system's
     * density makes the map consistent with itself.
     *
     * And the map is laid out that many times LARGER than the car's surface ([scaleUp]) and shrunk
     * onto it with a view transform, so the map's labels, logo and our markers come out at the
     * car's own size instead of the phone's.
     */
    private val mapDpi: Int
        get() = android.content.res.Resources.getSystem().displayMetrics.densityDpi

    /** How many display pixels make one car pixel. */
    private fun scaleUp(surfaceContainer: SurfaceContainer): Float =
        (mapDpi.toFloat() / surfaceContainer.dpi.coerceAtLeast(1)).coerceAtLeast(1f)

    /** [scaleUp] of the live surface: the map padding is given in display pixels. */
    private var scale: Float = 1f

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
                    mapDpi,
                    surface,
                    0,
                ) ?: return

        // Gestures, padding and the camera maths stay in CAR pixels at the car's density: the display
        // is the same picture, drawn [scaleUp] times larger and shrunk back onto the car's surface.
        density = surfaceContainer.dpi / DisplayMetrics.DENSITY_DEFAULT.toFloat()
        scale = scaleUp(surfaceContainer)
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
        // The map is laid out [scale] times larger than the surface and shrunk back onto it by a view
        // transform — the host does not scale the display, it crops it.
        composeView.pivotX = 0f
        composeView.pivotY = 0f
        composeView.scaleX = 1f / scale
        composeView.scaleY = 1f / scale
        val frame = android.widget.FrameLayout(presentation.context).apply {
            addView(
                composeView,
                android.widget.FrameLayout.LayoutParams(
                    (surfaceContainer.width * scale).roundToInt(),
                    (surfaceContainer.height * scale).roundToInt(),
                ),
            )
        }
        presentation.setContentView(frame)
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
                top = visibleArea.top * scale,
                bottom = (current.height - visibleArea.bottom) * scale,
                start = visibleArea.left * scale,
                end = (current.width - visibleArea.right) * scale,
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
        // Ignored: the scrolls already took the map where the finger went, and a jump on release is
        // what made a pan overshoot it (an inertial slide is not allowed while driving, SA-1).
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        state.cameraPosition =
            CarMapCamera.zoomBy(state.cameraPosition, scaleFactor, focusX, focusY, anchorX, anchorY, density)
    }

    override fun onClick(x: Float, y: Float) {
        // The tap goes INTO the map, so Google Maps hit-tests its own markers where it drew them —
        // `Map(onMarkerClick = …)` fires exactly as on a phone. Working out which marker is under the
        // finger from the camera is a second projection that drifts from the drawn one (measured
        // ~90 m off on the DHU). The frame maps car pixels through the view's down-scale itself.
        host?.let { tapInto(it.composeView.parent as? android.view.View ?: it.composeView, x, y) }
        val callback = onMapClick ?: return
        CarMapCamera.coordinatesAt(state.cameraPosition, x, y, anchorX, anchorY, density)?.let(callback)
    }

    private fun tapInto(view: android.view.View, x: Float, y: Float) {
        val at = android.os.SystemClock.uptimeMillis()
        listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP).forEach { action ->
            val event = android.view.MotionEvent.obtain(at, at, action, x, y, 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(event)
            event.recycle()
        }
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
    }
}
