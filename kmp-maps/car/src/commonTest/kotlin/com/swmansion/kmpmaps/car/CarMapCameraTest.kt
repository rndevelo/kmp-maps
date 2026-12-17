package com.swmansion.kmpmaps.car

import com.swmansion.kmpmaps.core.CameraPosition
import com.swmansion.kmpmaps.core.Coordinates
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CarMapCameraTest {
    private val madrid = Coordinates(latitude = 40.4168, longitude = -3.7038)
    private val camera = CameraPosition(coordinates = madrid, zoom = 15f)
    private val density = 2f
    private val anchorX = 600f
    private val anchorY = 300f

    @Test
    fun should_comeBackToTheSameCenter_when_aScrollIsUndone() {
        val there = CarMapCamera.scrollBy(camera, 120f, -80f, density)
        val back = CarMapCamera.scrollBy(there, -120f, 80f, density)
        assertClose(madrid, back.coordinates!!)
    }

    @Test
    fun should_moveEastAndSouth_when_scrolledByPositiveDistances() {
        val moved = CarMapCamera.scrollBy(camera, 100f, 100f, density).coordinates!!
        assertTrue(moved.longitude > madrid.longitude)
        assertTrue(moved.latitude < madrid.latitude)
    }

    @Test
    fun should_keepThePointUnderTheFingers_when_pinchedAroundAFocus() {
        val focusX = 900f
        val focusY = 120f
        val under = CarMapCamera.coordinatesAt(camera, focusX, focusY, anchorX, anchorY, density)!!
        val zoomed = CarMapCamera.zoomBy(camera, 2f, focusX, focusY, anchorX, anchorY, density)
        val stillUnder = CarMapCamera.coordinatesAt(zoomed, focusX, focusY, anchorX, anchorY, density)!!
        assertEquals(16f, zoomed.zoom)
        assertClose(under, stillUnder)
    }

    @Test
    fun should_zoomAroundTheTarget_when_theHostGivesNoFocus() {
        val zoomed = CarMapCamera.zoomBy(camera, 0.5f, -1f, -1f, anchorX, anchorY, density)
        assertEquals(14f, zoomed.zoom)
        assertClose(madrid, zoomed.coordinates!!)
    }

    @Test
    fun should_stayWithinTheZoomRange_when_pinchedFarPastIt() {
        assertEquals(21f, CarMapCamera.zoomBy(camera, 1_000f, -1f, -1f, 0f, 0f, density).zoom)
        assertEquals(2f, CarMapCamera.zoomBy(camera, 0.0001f, -1f, -1f, 0f, 0f, density).zoom)
    }

    @Test
    fun should_ignoreTheScale_when_itIsNotAPositiveNumber() {
        assertEquals(camera, CarMapCamera.zoomBy(camera, Float.NaN, 0f, 0f, 0f, 0f, density))
        assertEquals(camera, CarMapCamera.zoomBy(camera, 0f, 0f, 0f, 0f, 0f, density))
    }

    @Test
    fun should_readTheCameraTarget_when_askedForTheAnchorPixel() {
        val atAnchor = CarMapCamera.coordinatesAt(camera, anchorX, anchorY, anchorX, anchorY, density)!!
        assertClose(madrid, atAnchor)
    }

    private fun assertClose(expected: Coordinates, actual: Coordinates) {
        assertTrue(abs(expected.latitude - actual.latitude) < TOLERANCE, "lat $actual vs $expected")
        assertTrue(abs(expected.longitude - actual.longitude) < TOLERANCE, "lon $actual vs $expected")
    }

    private companion object {
        const val TOLERANCE = 1e-9
    }
}
