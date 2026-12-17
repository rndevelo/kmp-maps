package com.swmansion.kmpmaps.sample.car

import android.content.Intent
import android.content.res.Configuration
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.validation.HostValidator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.IconCompat
import com.swmansion.kmpmaps.car.CarMapDefaults
import com.swmansion.kmpmaps.car.CarMapState
import com.swmansion.kmpmaps.car.CarMapSurface
import com.swmansion.kmpmaps.core.CameraPosition
import com.swmansion.kmpmaps.core.Coordinates
import com.swmansion.kmpmaps.core.Map
import com.swmansion.kmpmaps.core.MapProperties
import com.swmansion.kmpmaps.core.Marker
import com.swmansion.kmpmaps.sample.R
import com.swmansion.kmpmaps.sample.cracowMainStationPin
import com.swmansion.kmpmaps.sample.jewishQuarterPin
import com.swmansion.kmpmaps.sample.softwareMansionPin

/**
 * Spike: the kmp-maps `Map` drawn on an Android Auto head unit through `:kmp-maps:car`.
 * Sample only — it accepts every host, which a published app must never do.
 */
class SampleCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(sessionInfo: SessionInfo): Session = SampleCarSession()
}

private class SampleCarSession : Session() {
    private var map: CarMapSurface? = null

    override fun onCreateScreen(intent: Intent): Screen {
        val surface =
            CarMapSurface(
                carContext = carContext,
                sessionLifecycle = lifecycle,
                initialCamera = CameraPosition(coordinates = cracowMainStationPin, zoom = 13f),
            ) { state ->
                SampleCarMap(state)
            }
        map = surface
        return PlacesScreen(carContext, surface.state)
    }

    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        map?.onCarConfigurationChanged()
    }
}

private data class Place(val name: String, val note: String, val coordinates: Coordinates)

private val places =
    listOf(
        Place("Software Mansion", "Office", softwareMansionPin),
        Place("Kraków Główny", "Main station", cracowMainStationPin),
        Place("Kazimierz", "Jewish Quarter", jewishQuarterPin),
    )

@Composable
private fun SampleCarMap(state: CarMapState) {
    Map(
        modifier = Modifier.fillMaxSize(),
        cameraPosition = state.cameraPosition,
        properties =
            MapProperties(
                mapTheme = state.mapTheme,
                contentPadding = state.contentPadding,
                isTrafficEnabled = false,
            ),
        uiSettings = CarMapDefaults.uiSettings,
        markers =
            places.map { place ->
                Marker(
                    coordinates = place.coordinates,
                    title = place.name,
                    contentId = PIN,
                    id = place.name,
                )
            },
        customMarkerContent = mapOf(PIN to { _ -> Pin() }),
    )
}

/** A composable marker: proves custom marker content renders on the car, not only default pins. */
@Composable
private fun Pin() {
    Box(
        modifier =
            Modifier.size(22.dp)
                .background(Color(0xFF25F48C), CircleShape)
                .border(3.dp, Color(0xFF0B1F14), CircleShape)
    )
}

private class PlacesScreen(carContext: CarContext, private val map: CarMapState) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val list =
            ItemList.Builder()
                .apply {
                    places.forEach { place ->
                        addItem(
                            Row.Builder()
                                .setTitle(place.name)
                                .addText(place.note)
                                .setOnClickListener { map.moveTo(place.coordinates, zoom = 16f) }
                                .build()
                        )
                    }
                }
                .build()

        val content =
            ListTemplate.Builder()
                .setSingleList(list)
                .setHeader(
                    Header.Builder().setTitle("kmp-maps on the car").setStartHeaderAction(Action.APP_ICON).build()
                )
                .build()

        val mapActions =
            ActionStrip.Builder()
                .addAction(Action.PAN)
                .addAction(iconAction(R.drawable.ic_car_zoom_in) { map.zoomBy(1f) })
                .addAction(iconAction(R.drawable.ic_car_zoom_out) { map.zoomBy(-1f) })
                .build()

        return MapWithContentTemplate.Builder()
            .setContentTemplate(content)
            .setMapController(MapController.Builder().setMapActionStrip(mapActions).build())
            .build()
    }

    private fun iconAction(icon: Int, onClick: () -> Unit): Action =
        Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, icon)).build())
            .setOnClickListener(onClick)
            .build()
}

private const val PIN = "pin"
