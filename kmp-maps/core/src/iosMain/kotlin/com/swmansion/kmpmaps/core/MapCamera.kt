package com.swmansion.kmpmaps.core

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.MapKit.MKCoordinateForMapPoint
import platform.MapKit.MKMapPointForCoordinate
import platform.MapKit.MKMapRectMake
import platform.MapKit.MKMapView
import platform.UIKit.UIGestureRecognizer
import platform.UIKit.UIGestureRecognizerDelegateProtocol
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGestureRecognizerStateCancelled
import platform.UIKit.UIGestureRecognizerStateEnded
import platform.UIKit.UIGestureRecognizerStateFailed
import platform.UIKit.UILongPressGestureRecognizer
import platform.darwin.NSObject

/**
 * The camera, in the same units as Android: a Web Mercator zoom where the world is
 * `256 × 2^zoom` points wide.
 *
 * MapKit has no zoom level, and the conversion this adapter used before went through the region
 * span: `region → zoom` took `min(latZoom, lngZoom)` from the raw degree spans, and
 * `zoom → region` divided the longitude span by `cos(latitude)`. The two do not invert each other,
 * so every camera the caller sent back (the one it had just received) landed wider than it was:
 * MapKit fits the whole region, and the map zoomed OUT. A caller that echoes the camera when a
 * finger lands, or once per frame while following, took back part of every pinch.
 *
 * Here zoom is read from and written to the visible map rect in map points against the view's
 * size in screen points. That is the definition of a Web Mercator zoom level, so the round trip
 * is exact.
 */
@OptIn(ExperimentalForeignApi::class)
internal class KmpMKMapView : MKMapView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {

    /**
     * A camera that arrived before the view had a size. A zoom level is a scale of map points to
     * screen points, so it cannot be applied to a view with no points; it waits here and is
     * applied on the first layout that has them.
     */
    private var pendingCamera: CameraPosition? = null

    override fun layoutSubviews() {
        super.layoutSubviews()
        val pending = pendingCamera ?: return
        if (hasSize()) {
            pendingCamera = null
            applyCamera(pending)
        }
    }

    fun hasSize(): Boolean =
        bounds.useContents { size.width > 0.0 && size.height > 0.0 }

    /** The current camera, with an exact Web Mercator zoom and the visible geographic bounds. */
    fun currentCamera(): CameraPosition {
        val fromRegion = region.toCameraPosition()
        val zoom = exactZoom() ?: return fromRegion
        return fromRegion.copy(zoom = zoom)
    }

    /** Moves to [position] without animation. Bounds, when given, win over centre + zoom. */
    fun applyCamera(position: CameraPosition) {
        if (position.bounds != null) {
            setRegion(position.toMKCoordinateRegion(), animated = false)
            return
        }
        val coordinates = position.coordinates ?: return
        val zoom = position.zoom ?: return
        if (!hasSize()) {
            // Something to look at until the first layout, which then applies the exact camera.
            setRegion(position.toMKCoordinateRegion(), animated = false)
            pendingCamera = position
            return
        }
        pendingCamera = null
        if (isAt(coordinates, zoom)) return

        val mapPointsPerScreenPoint = WORLD_MAP_POINTS / (WORLD_TILE_POINTS * 2.0.pow(zoom.toDouble()))
        val (viewWidth, viewHeight) = bounds.useContents { size.width to size.height }
        val width = viewWidth * mapPointsPerScreenPoint
        val height = viewHeight * mapPointsPerScreenPoint
        val center =
            MKMapPointForCoordinate(
                CLLocationCoordinate2DMake(coordinates.latitude, coordinates.longitude)
            )
        val (centerX, centerY) = center.useContents { x to y }
        setVisibleMapRect(
            MKMapRectMake(centerX - width / 2.0, centerY - height / 2.0, width, height),
            animated = false,
        )
    }

    private fun exactZoom(): Float? {
        val viewWidth = bounds.useContents { size.width }
        val visibleWidth = visibleMapRect.useContents { size.width }
        if (viewWidth <= 0.0 || visibleWidth <= 0.0) return null
        return log2(WORLD_MAP_POINTS * viewWidth / (visibleWidth * WORLD_TILE_POINTS)).toFloat()
    }

    /**
     * Already there, within what a screen can show. Re-applying the camera the map already has
     * is not free on MapKit: it resets the deceleration of a fling and re-runs the region
     * callbacks.
     */
    private fun isAt(coordinates: Coordinates, zoom: Float): Boolean {
        val currentZoom = exactZoom() ?: return false
        if (abs(currentZoom - zoom) > ZOOM_EPSILON) return false
        val center =
            visibleMapRect.useContents {
                MKCoordinateForMapPoint(
                    platform.MapKit.MKMapPointMake(
                        origin.x + size.width / 2.0,
                        origin.y + size.height / 2.0,
                    )
                )
            }
        return center.useContents {
            abs(latitude - coordinates.latitude) < COORDINATE_EPSILON &&
                abs(longitude - coordinates.longitude) < COORDINATE_EPSILON
        }
    }
}

// Kotlin/Native does not allow companion fields on a subclass of an ObjC type.
/** Width of the world at zoom 0, in screen points — Google's tile size. */
private const val WORLD_TILE_POINTS = 256.0
/**
 * `MKMapSizeWorld.width`: the world is 2^28 map points wide in MapKit. Written as a
 * constant because the C global is a struct value Kotlin/Native does not expose as a
 * `CValue`.
 */
private const val WORLD_MAP_POINTS = 268_435_456.0
private const val ZOOM_EPSILON = 0.001f
/** ~1 cm at the equator: below anything a screen can draw. */
private const val COORDINATE_EPSILON = 1e-7

/**
 * Reports when a finger is on the map: `true` on the first one, `false` when the last one lifts.
 *
 * A long press with no minimum duration and unlimited movement begins the instant a finger
 * lands and ends when it lifts, which is exactly a touch-down/touch-up signal. It never takes a
 * touch from anyone: it recognizes simultaneously with every other recognizer (MapKit's pan,
 * pinch and double-tap, our tap and long press) and does not cancel touches in the view, so
 * annotation selection is unaffected.
 *
 * It exists because the map is hosted in non-cooperative interop mode: the native view receives
 * its touches directly, and Compose never sees them.
 */
@OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)
internal class MapTouchObserver(private val onTouch: (Boolean) -> Unit) :
    NSObject(), UIGestureRecognizerDelegateProtocol {

    private var touching = false

    fun install(mapView: MKMapView) {
        val recognizer = UILongPressGestureRecognizer()
        recognizer.minimumPressDuration = 0.0
        recognizer.allowableMovement = Double.MAX_VALUE
        recognizer.cancelsTouchesInView = false
        recognizer.delaysTouchesBegan = false
        recognizer.delaysTouchesEnded = false
        recognizer.delegate = this
        recognizer.addTarget(
            target = this,
            action = platform.Foundation.NSSelectorFromString("handleTouch:"),
        )
        mapView.addGestureRecognizer(recognizer)
    }

    @ObjCSignatureOverride
    override fun gestureRecognizer(
        gestureRecognizer: UIGestureRecognizer,
        shouldRecognizeSimultaneouslyWithGestureRecognizer: UIGestureRecognizer,
    ): Boolean = true

    @ObjCAction
    fun handleTouch(recognizer: UILongPressGestureRecognizer) {
        val down =
            when (recognizer.state) {
                UIGestureRecognizerStateBegan -> true
                UIGestureRecognizerStateEnded,
                UIGestureRecognizerStateCancelled,
                UIGestureRecognizerStateFailed -> false
                else -> return
            }
        if (down == touching) return
        touching = down
        onTouch(down)
    }
}
