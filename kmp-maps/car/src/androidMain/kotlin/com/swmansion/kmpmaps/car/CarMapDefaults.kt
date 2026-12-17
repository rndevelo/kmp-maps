package com.swmansion.kmpmaps.car

import com.swmansion.kmpmaps.core.AndroidUISettings
import com.swmansion.kmpmaps.core.MapUISettings

/** Settings a car map needs whatever it shows. */
public object CarMapDefaults {
    /**
     * Every on-map control and gesture off. A head unit never delivers a touch to the map: the
     * host forwards gestures to the `SurfaceCallback` (and only when the map action strip carries
     * `Action.PAN`), and the controls belong in that strip, drawn by the host.
     */
    public val uiSettings: MapUISettings =
        MapUISettings(
            compassEnabled = false,
            myLocationButtonEnabled = false,
            scaleBarEnabled = false,
            togglePitchEnabled = false,
            scrollEnabled = false,
            zoomEnabled = false,
            rotateEnabled = false,
            androidUISettings =
                AndroidUISettings(
                    indoorLevelPickerEnabled = false,
                    mapToolbarEnabled = false,
                    tiltGesturesEnabled = false,
                    zoomControlsEnabled = false,
                ),
        )
}
