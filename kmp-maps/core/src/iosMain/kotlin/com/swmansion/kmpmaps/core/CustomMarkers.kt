package com.swmansion.kmpmaps.core

import androidx.compose.ui.ExperimentalComposeUiApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlin.math.PI
import platform.CoreGraphics.CGAffineTransformMakeRotation
import platform.CoreGraphics.CGPointMake
import platform.MapKit.MKAnnotationProtocol
import platform.MapKit.MKAnnotationView
import platform.UIKit.UIImage

@OptIn(ExperimentalForeignApi::class)
internal class CustomMarkers(annotation: MKAnnotationProtocol, reuseIdentifier: String?) :
    MKAnnotationView(annotation = annotation, reuseIdentifier = reuseIdentifier) {

    @OptIn(ExperimentalComposeUiApi::class)
    fun setMarkerImage(uiImage: UIImage?, anchor: GoogleMapsAnchor? = null) {
        this.image = uiImage
        if (uiImage != null) {
            val (w, h) = uiImage.size.useContents { width to height }
            val (x, y) = anchor ?: DEFAULT_ANCHOR
            this.centerOffset = CGPointMake((0.5 - x) * w, (0.5 - y) * h)
        }
    }

    /** Turns the drawing clockwise from north, as Google Maps does with a flat marker. */
    fun setRotationDegrees(degrees: Float) {
        setTransform(CGAffineTransformMakeRotation(degrees * PI / HALF_TURN_DEGREES))
    }
}

/** Bottom-centre: the tip of a pin. The same default Google Maps uses. */
private val DEFAULT_ANCHOR = GoogleMapsAnchor(0.5f, 1f)
private const val HALF_TURN_DEGREES = 180.0
