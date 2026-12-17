package com.swmansion.kmpmaps.car

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.swmansion.kmpmaps.core.CameraPosition
import com.swmansion.kmpmaps.core.Coordinates
import com.swmansion.kmpmaps.core.MapContentPadding
import com.swmansion.kmpmaps.core.MapTheme

/**
 * What the car map shows, owned outside the map: on a head unit nobody touches the map itself, so
 * the camera only moves when the host's gestures, the map action strip or the app's screens say so.
 *
 * Pass [cameraPosition], [contentPadding] and [mapTheme] straight into kmp-maps' `Map`.
 */
@Stable
public class CarMapState internal constructor(initialCamera: CameraPosition, initialDarkMode: Boolean) {

    /** The camera to draw. The screens may move it (e.g. to the row the driver picked). */
    public var cameraPosition: CameraPosition by mutableStateOf(initialCamera)

    /**
     * The part of the surface the template does NOT cover, as map padding in surface pixels — so
     * the camera target sits in the middle of what the driver can actually see.
     */
    public var contentPadding: MapContentPadding? by mutableStateOf(null)
        internal set

    /** The head unit decides light or dark (quality guideline MR-1), not the phone. */
    public var isDarkMode: Boolean by mutableStateOf(initialDarkMode)
        internal set

    public val mapTheme: MapTheme
        get() = if (isDarkMode) MapTheme.DARK else MapTheme.LIGHT

    /** Centres the map on [coordinates], keeping the zoom unless one is given. */
    public fun moveTo(coordinates: Coordinates, zoom: Float? = null) {
        cameraPosition =
            CameraPosition(coordinates = coordinates, zoom = zoom ?: cameraPosition.zoom ?: DEFAULT_ZOOM)
    }

    /** Zooms around the camera target by [levels] (the map action strip's + and −). */
    public fun zoomBy(levels: Float) {
        cameraPosition =
            CarMapCamera.zoomBy(
                camera = cameraPosition,
                scaleFactor = 2f.pow(levels),
                focusX = NO_FOCUS,
                focusY = NO_FOCUS,
                anchorX = 0f,
                anchorY = 0f,
                density = 1f,
            )
    }

    private fun Float.pow(exponent: Float): Float = Math.pow(toDouble(), exponent.toDouble()).toFloat()

    private companion object {
        const val DEFAULT_ZOOM = 15f
        const val NO_FOCUS = -1f
    }
}
