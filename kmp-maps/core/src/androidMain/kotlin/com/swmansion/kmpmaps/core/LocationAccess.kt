package com.swmansion.kmpmaps.core

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState

/**
 * Whether the app holds fine location, asking for it only where a dialog can be shown.
 *
 * Accompanist's permission state looks for an [Activity] in the context and throws without one
 * ("Permissions should be called in the context of an Activity"). A map does not always live in an
 * Activity: on an Android Auto screen it is composed in a `Presentation` on a `VirtualDisplay`,
 * where no permission dialog can ever be shown. There the grant is read, never requested — asking
 * for it is the phone UI's job.
 */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
internal fun rememberLocationGranted(requestIfMissing: Boolean): Boolean {
    val context = LocalContext.current
    val canAsk = remember(context) { context.findActivity() != null }
    if (!canAsk) {
        return remember(context) {
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }
    val permissionState = rememberPermissionState(Manifest.permission.ACCESS_FINE_LOCATION)
    LaunchedEffect(requestIfMissing) {
        if (requestIfMissing && !permissionState.status.isGranted) {
            permissionState.launchPermissionRequest()
        }
    }
    return permissionState.status.isGranted
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
