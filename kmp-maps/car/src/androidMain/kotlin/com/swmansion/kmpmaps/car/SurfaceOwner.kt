package com.swmansion.kmpmaps.car

import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * The lifecycle of ONE car surface: it follows the car session while the surface exists and ends
 * when the surface goes, so the MapView inside is destroyed with the surface and never outlives it.
 *
 * A fresh owner per surface because a `LifecycleRegistry` cannot come back from DESTROYED, and
 * because a saved-state registry can only be attached while its owner is still INITIALIZED —
 * which a car `Session` no longer is by the time a screen builds a map.
 */
internal class SurfaceOwner : SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
        get() = registry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedState.savedStateRegistry

    override val viewModelStore: ViewModelStore = ViewModelStore()

    init {
        savedState.performAttach()
        savedState.performRestore(null)
    }

    /** Mirrors the session, never past RESUMED and never back to INITIALIZED. */
    fun follow(sessionState: Lifecycle.State) {
        if (registry.currentState == Lifecycle.State.DESTROYED) return
        if (sessionState == Lifecycle.State.INITIALIZED) return
        registry.currentState = sessionState
    }

    fun destroy() {
        if (registry.currentState == Lifecycle.State.INITIALIZED) {
            registry.currentState = Lifecycle.State.CREATED
        }
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }

    fun install(view: View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
    }
}
