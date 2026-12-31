package com.swmansion.kmpmaps.core

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.Foundation.NSSelectorFromString
import platform.MapKit.MKAnnotationProtocol
import platform.MapKit.MKCircle
import platform.MapKit.MKOverlayProtocol
import platform.MapKit.MKPointAnnotation
import platform.MapKit.MKPointOfInterestFilter
import platform.MapKit.MKPolygon
import platform.MapKit.MKPolyline
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UILongPressGestureRecognizer
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UIView
import platform.UIKit.UIViewAnimationOptionBeginFromCurrentState
import platform.UIKit.UIViewAnimationOptionCurveLinear

/** iOS implementation of the Map composable using Apple Maps. */
@OptIn(ExperimentalForeignApi::class)
@Composable
public actual fun Map(
    modifier: Modifier,
    cameraPosition: CameraPosition?,
    properties: MapProperties,
    uiSettings: MapUISettings,
    clusterSettings: ClusterSettings,
    markers: List<Marker>,
    liveMarkers: List<LiveMarker>,
    circles: List<Circle>,
    polygons: List<Polygon>,
    polylines: List<Polyline>,
    onCameraMove: ((CameraPosition) -> Unit)?,
    onMarkerClick: ((Marker) -> Unit)?,
    onMarkerDragEnd: ((Marker) -> Unit)?,
    onCircleClick: ((Circle) -> Unit)?,
    onPolygonClick: ((Polygon) -> Unit)?,
    onPolylineClick: ((Polyline) -> Unit)?,
    onMapClick: ((Coordinates) -> Unit)?,
    onMapLongClick: ((Coordinates) -> Unit)?,
    onPOIClick: ((Coordinates) -> Unit)?,
    onMapLoaded: (() -> Unit)?,
    geoJsonLayers: List<GeoJsonLayer>,
    customMarkerContent: Map<String, @Composable (Marker) -> Unit>,
    webCustomMarkerContent: Map<String, (Marker) -> String>,
    onMapTouch: ((Boolean) -> Unit)?,
) {
    var mapView by remember { mutableStateOf<KmpMKMapView?>(null) }
    var mapDelegate by remember { mutableStateOf<MapDelegate?>(null) }

    val locationPermissionHandler = remember { LocationPermissionHandler() }
    var hasLocationPermission by remember {
        mutableStateOf(locationPermissionHandler.checkPermission())
    }
    var renderedGeoJsonLayers by remember {
        mutableStateOf<Map<Int, MKGeoJsonRenderedLayer>>(emptyMap())
    }
    var geoJsonExtractedMarkers by remember { mutableStateOf<List<Marker>>(emptyList()) }
    val allMarkers =
        remember(markers, geoJsonExtractedMarkers) { markers + geoJsonExtractedMarkers }

    val circleStyles = remember { mutableMapOf<MKCircle, Circle>() }
    val polygonStyles = remember { mutableMapOf<MKPolygon, Polygon>() }
    val polylineStyles = remember { mutableMapOf<MKPolyline, Polyline>() }
    val markerMapping = remember { mutableMapOf<MKAnnotationProtocol, Marker>() }

    val geoJsonPolygonStyles = remember {
        mutableMapOf<MKOverlayProtocol, AppleMapsGeoJsonPolygonStyle>()
    }
    val geoJsonPolylineStyles = remember {
        mutableMapOf<MKOverlayProtocol, AppleMapsGeoJsonLineStyle>()
    }
    val geoJsonPointStyles = remember {
        mutableMapOf<MKPointAnnotation, AppleMapsGeoJsonPointStyle>()
    }

    // Live markers are drawn like any other: same content lookup, same snapshot, their own picture.
    val liveAnnotationMap = remember { mutableMapOf<String, MKPointAnnotation>() }
    val liveMapping = remember { mutableMapOf<MKAnnotationProtocol, Marker>() }
    val liveRotations = remember { mutableMapOf<MKAnnotationProtocol, Float>() }
    val liveDrawings = remember(liveMarkers) { liveMarkers.map { it.toMarker() } }

    val lastCameraPosition = remember { mutableStateOf(cameraPosition) }

    // A finger on the map owns the camera. Read on the main thread by the camera effect below.
    val userTouching = remember { mutableStateOf(false) }
    val currentOnMapTouch by rememberUpdatedState(onMapTouch)
    val touchObserver = remember {
        MapTouchObserver { down ->
            userTouching.value = down
            currentOnMapTouch?.invoke(down)
            // The caller ignores the camera while the finger owns it; tell it where that left us.
            if (!down) mapDelegate?.reportCamera()
        }
    }

    val isDarkModeEnabled =
        if (properties.mapTheme == MapTheme.SYSTEM) {
            isSystemInDarkTheme()
        } else {
            properties.mapTheme == MapTheme.DARK
        }

    LaunchedEffect(Unit) {
        locationPermissionHandler.setOnPermissionChanged {
            hasLocationPermission = locationPermissionHandler.checkPermission()
        }
    }

    LaunchedEffect(properties.isMyLocationEnabled) {
        if (properties.isMyLocationEnabled && !hasLocationPermission) {
            locationPermissionHandler.requestPermission()
        }
    }

    LaunchedEffect(uiSettings, properties, hasLocationPermission, isDarkModeEnabled) {
        val view = mapView ?: return@LaunchedEffect
        view.mapType = properties.mapType.toAppleMapsMapType()
        view.switchTheme(isDarkModeEnabled)
        view.showsUserLocation = properties.isMyLocationEnabled && hasLocationPermission
        view.showsTraffic = properties.isTrafficEnabled
        view.showsBuildings = properties.isBuildingEnabled
        view.showsPointsOfInterest = properties.iosMapProperties.showPOI

        properties.iosMapProperties.pointsOfInterest?.let { poiCategories ->
            val poiFilter = poiCategories.toMKPointOfInterestFilter()
            view.pointOfInterestFilter = poiFilter
        }

        view.showsCompass = uiSettings.compassEnabled
        view.zoomEnabled = uiSettings.zoomEnabled
        view.scrollEnabled = uiSettings.scrollEnabled
        view.rotateEnabled = uiSettings.rotateEnabled
        view.pitchEnabled = uiSettings.togglePitchEnabled

        properties.contentPadding?.run {
            view.setLayoutMargins(
                UIEdgeInsetsMake(
                    top.toDouble(),
                    start.toDouble(),
                    bottom.toDouble(),
                    end.toDouble(),
                )
            )
        }
    }

    LaunchedEffect(cameraPosition) {
        val view = mapView ?: return@LaunchedEffect
        val newPos = cameraPosition ?: return@LaunchedEffect

        if (newPos != lastCameraPosition.value) {
            lastCameraPosition.value = newPos
            // Consumed even when skipped: while a finger is down the native gesture owns the
            // camera, and replaying this position on release would snap the map back to it.
            if (!userTouching.value) view.applyCamera(newPos)
        }
    }

    LaunchedEffect(mapView, geoJsonLayers, clusterSettings.enabled) {
        val view = mapView ?: return@LaunchedEffect
        val result =
            view.updateRenderedGeoJsonLayers(
                geoJsonLayers = geoJsonLayers,
                currentRendered = renderedGeoJsonLayers,
                geoJsonPolygonStyles = geoJsonPolygonStyles,
                geoJsonPolylineStyles = geoJsonPolylineStyles,
                geoJsonPointStyles = geoJsonPointStyles,
                polylineStyles = polylineStyles,
                clusterSettings = clusterSettings,
            )
        renderedGeoJsonLayers = result.first
        geoJsonExtractedMarkers = result.second
    }

    LaunchedEffect(liveMarkers, mapView) {
        val view = mapView ?: return@LaunchedEffect

        liveMarkers.forEachIndexed { index, live ->
            val drawing = liveDrawings[index]
            // Another picture is another annotation: MapKit asks for the view only when it is added.
            liveAnnotationMap[live.id]
                ?.takeIf { liveMapping[it]?.imageKey() != drawing.imageKey() }
                ?.let { stale ->
                    liveAnnotationMap.remove(live.id)
                    liveMapping.remove(stale)
                    liveRotations.remove(stale)
                    view.removeAnnotation(stale)
                }
            val annotation = liveAnnotationMap.getOrPut(live.id) {
                MKPointAnnotation().also { ann ->
                    liveMapping[ann] = drawing
                    liveRotations[ann] = live.rotation.value
                    ann.setCoordinate(
                        CLLocationCoordinate2DMake(
                            live.position.value.latitude,
                            live.position.value.longitude,
                        )
                    )
                    view.addAnnotation(ann)
                }
            }

            launch {
                snapshotFlow { live.position.value }.collect { coords ->
                    UIView.animateWithDuration(
                        duration = LIVE_MARKER_GLIDE_SECONDS,
                        delay = 0.0,
                        options =
                            UIViewAnimationOptionCurveLinear or
                                UIViewAnimationOptionBeginFromCurrentState,
                        animations = {
                            annotation.setCoordinate(
                                CLLocationCoordinate2DMake(coords.latitude, coords.longitude)
                            )
                        },
                        completion = null,
                    )
                }
            }
            launch {
                snapshotFlow { live.rotation.value }.collect { degrees ->
                    liveRotations[annotation] = degrees
                    (view.viewForAnnotation(annotation) as? CustomMarkers)
                        ?.setRotationDegrees(degrees)
                }
            }
        }

        val activeLiveIds = liveMarkers.map { it.id }.toSet()
        val toRemove = liveAnnotationMap.keys.filter { it !in activeLiveIds }
        toRemove.forEach { id ->
            liveAnnotationMap.remove(id)?.let {
                liveMapping.remove(it)
                liveRotations.remove(it)
                view.removeAnnotation(it)
            }
        }
    }

    LaunchedEffect(allMarkers, liveDrawings, circles, polygons, polylines, mapDelegate) {
        val view = mapView ?: return@LaunchedEffect

        val activeIds = (allMarkers + liveDrawings).map { it.imageKey() }.toSet()
        mapDelegate?.pruneCache(activeIds)

        view.updateAppleMapsMarkers(allMarkers, markerMapping)
        view.updateAppleMapsCircles(circles, circleStyles)
        view.updateAppleMapsPolygons(polygons, polygonStyles)
        view.updateAppleMapsPolylines(polylines, polylineStyles)
    }

    UIKitView(
        factory = {
            val mkMapView = KmpMKMapView()

            cameraPosition?.let { pos -> mkMapView.applyCamera(pos) }

            val delegate =
                MapDelegate(
                    mapView = mkMapView,
                    properties = properties,
                    circleStyles = circleStyles,
                    polygonStyles = polygonStyles,
                    polylineStyles = polylineStyles,
                    markerMapping = markerMapping,
                    liveMapping = liveMapping,
                    liveRotation = { liveRotations[it] },
                    onMarkerClick = onMarkerClick,
                    onCircleClick = onCircleClick,
                    onPolygonClick = onPolygonClick,
                    onPolylineClick = onPolylineClick,
                    onMapClick = onMapClick,
                    onMapLongClick = onMapLongClick,
                    onPOIClick = onPOIClick,
                    onCameraMove = onCameraMove,
                    geoJsonPolygonStyles = geoJsonPolygonStyles,
                    geoJsonPolylineStyles = geoJsonPolylineStyles,
                    geoJsonPointStyles = geoJsonPointStyles,
                    customMarkerContent = customMarkerContent,
                    clusterSettings = clusterSettings,
                )
            mkMapView.delegate = delegate
            mapDelegate = delegate

            val tapGestureRecognizer = UITapGestureRecognizer()
            tapGestureRecognizer.addTarget(
                target = delegate,
                action = NSSelectorFromString("handleMapTap:"),
            )
            mkMapView.addGestureRecognizer(tapGestureRecognizer)

            val longPressGestureRecognizer = UILongPressGestureRecognizer()
            longPressGestureRecognizer.addTarget(
                target = delegate,
                action = NSSelectorFromString("handleMapLongPress:"),
            )
            mkMapView.addGestureRecognizer(longPressGestureRecognizer)

            touchObserver.install(mkMapView)

            mapView = mkMapView
            mkMapView
        },
        modifier = modifier.fillMaxSize(),
        update = { _ -> },
        // Non-cooperative: touches go straight to MapKit. The cooperative default holds every touch
        // for 150 ms while Compose decides whether to take it, which made each pan start late and
        // could hand a pinch to a Compose ancestor instead of the map. A full-screen map is never
        // inside a Compose scroller, so there is nothing for Compose to decide.
        properties =
            UIKitInteropProperties(
                interactionMode = UIKitInteropInteractionMode.NonCooperative,
                isNativeAccessibilityEnabled = true,
            ),
    )
    Box(modifier = Modifier.alpha(0f)) {
        (allMarkers + liveDrawings).forEach { marker ->
            val content = customMarkerContent[marker.contentId]
            if (content != null && mapDelegate?.getCachedImage(marker.imageKey()) == null) {
                key(marker.getId(), marker.contentId) {
                    MarkerSnapshotter(
                        content = { content(marker) },
                        onSnapshotReady = { bitmap ->
                            val uiImage = bitmap.toUIImage()
                            if (uiImage != null) mapDelegate?.onBitmapReady(marker.imageKey(), uiImage)
                        },
                    )
                }
            }
        }
        mapDelegate?.clustersToRender?.forEach { (clusterId, cluster) ->
            if (mapDelegate?.getCachedImage(clusterId) == null) {
                key(clusterId) {
                    MarkerSnapshotter(
                        content = { clusterSettings.clusterContent?.invoke(cluster) },
                        onSnapshotReady = { bitmap ->
                            val uiImage = bitmap.toUIImage()
                            if (uiImage != null) mapDelegate?.onBitmapReady(clusterId, uiImage)
                        },
                    )
                }
            }
        }
    }

    LaunchedEffect(mapView) { mapView?.let { mkMapView -> onMapLoaded?.invoke() } }
}

/** A live marker as the drawing pipeline sees it; where it is comes from its own [LiveMarker.position]. */
private fun LiveMarker.toMarker(): Marker =
    Marker(
        coordinates = Coordinates(0.0, 0.0),
        title = null,
        androidMarkerOptions = androidMarkerOptions,
        contentId = contentId,
        id = id,
    )

/** How long a live marker takes to reach each new position. Same as `MARKER_GLIDE_MS` on Android. */
private const val LIVE_MARKER_GLIDE_SECONDS = 1.0
