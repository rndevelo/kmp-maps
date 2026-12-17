package com.swmansion.kmpmaps.car

import com.swmansion.kmpmaps.core.CameraPosition
import com.swmansion.kmpmaps.core.Coordinates
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin

/**
 * Camera arithmetic for a map that is driven, not touched.
 *
 * On a car screen the map never receives a touch: the head unit turns drags, pinches, rotary nudges
 * and the zoom buttons into `SurfaceCallback` calls in surface pixels, and the map has to move by
 * itself. The camera is therefore owned by the caller and moved here, in Web Mercator — the
 * projection Google Maps draws in, where a zoom level `z` spans `256 dp · 2^z` around the world.
 *
 * Every function is pure and takes the pixel ([anchorX], [anchorY]) where the camera target is
 * drawn: with content padding that is the centre of the VISIBLE area, not of the surface.
 */
internal object CarMapCamera {
    private const val TILE_SIZE_DP = 256.0
    private const val MIN_ZOOM = 2f
    private const val MAX_ZOOM = 21f
    private const val MAX_MERCATOR_Y = 1.0

    /** Moves the camera by a drag of ([distanceX], [distanceY]) px; positive x moves it east. */
    fun scrollBy(
        camera: CameraPosition,
        distanceX: Float,
        distanceY: Float,
        density: Float,
    ): CameraPosition {
        val center = camera.coordinates ?: return camera
        val zoom = camera.zoom ?: return camera
        val world = worldSizePx(zoom, density)
        val moved =
            fromWorld(
                x = toWorldX(center.longitude) + distanceX / world,
                y = toWorldY(center.latitude) + distanceY / world,
            )
        return camera.copy(coordinates = moved)
    }

    /**
     * Zooms by [scaleFactor] keeping the point under ([focusX], [focusY]) still. A negative focus
     * means the host did not give one (a zoom button): the zoom is then around the camera target.
     */
    fun zoomBy(
        camera: CameraPosition,
        scaleFactor: Float,
        focusX: Float,
        focusY: Float,
        anchorX: Float,
        anchorY: Float,
        density: Float,
    ): CameraPosition {
        val center = camera.coordinates ?: return camera
        val zoom = camera.zoom ?: return camera
        if (!scaleFactor.isFinite() || scaleFactor <= 0f) return camera
        val newZoom = (zoom + log2(scaleFactor)).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (focusX < 0f || focusY < 0f) return camera.copy(zoom = newZoom)

        val offsetX = (focusX - anchorX).toDouble()
        val offsetY = (focusY - anchorY).toDouble()
        val before = worldSizePx(zoom, density)
        val after = worldSizePx(newZoom, density)
        val focusWorldX = toWorldX(center.longitude) + offsetX / before
        val focusWorldY = toWorldY(center.latitude) + offsetY / before
        val newCenter = fromWorld(x = focusWorldX - offsetX / after, y = focusWorldY - offsetY / after)
        return camera.copy(coordinates = newCenter, zoom = newZoom)
    }

    /** The coordinates drawn at surface pixel ([x], [y]). */
    fun coordinatesAt(
        camera: CameraPosition,
        x: Float,
        y: Float,
        anchorX: Float,
        anchorY: Float,
        density: Float,
    ): Coordinates? {
        val center = camera.coordinates ?: return null
        val zoom = camera.zoom ?: return null
        val world = worldSizePx(zoom, density)
        return fromWorld(
            x = toWorldX(center.longitude) + (x - anchorX) / world,
            y = toWorldY(center.latitude) + (y - anchorY) / world,
        )
    }

    private fun worldSizePx(zoom: Float, density: Float): Double =
        TILE_SIZE_DP * density * 2.0.pow(zoom.toDouble())

    /** Longitude → [0, 1) across the world, west to east. */
    private fun toWorldX(longitude: Double): Double = (longitude + 180.0) / 360.0

    /** Latitude → [0, 1] down the Mercator world, north to south. */
    private fun toWorldY(latitude: Double): Double {
        val sinLat = sin(latitude * PI / 180.0)
        return 0.5 - ln((1 + sinLat) / (1 - sinLat)) / (4 * PI)
    }

    private fun fromWorld(x: Double, y: Double): Coordinates {
        val wrappedX = x - kotlin.math.floor(x)
        val clampedY = y.coerceIn(0.0, MAX_MERCATOR_Y)
        val latitude = (2 * atan(exp((0.5 - clampedY) * 2 * PI)) - PI / 2) * 180.0 / PI
        return Coordinates(latitude = latitude, longitude = wrappedX * 360.0 - 180.0)
    }
}
