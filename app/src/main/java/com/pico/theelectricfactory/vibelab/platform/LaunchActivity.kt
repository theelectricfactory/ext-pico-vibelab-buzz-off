package com.pico.theelectricfactory.vibelab.platform

import android.content.pm.PackageManager
import android.os.Bundle
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import com.pico.theelectricfactory.vibelab.content.TrackingPermissions

private const val HAND_TRACKING_PERMISSION = "com.picovr.permission.HAND_TRACKING"
private const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
private val TRACKING_PERMISSIONS = listOf(HAND_TRACKING_PERMISSION, SPATIAL_DATA_PERMISSION)
private const val TRACKING_PERMISSIONS_REQUEST = 1

/**
 * The whole activity. [SpatialLaunchActivity] hosts the default Stage described by the
 * `pico.spatial.stage.*` meta-data in the manifest, and routes PICO OS controller/hand ray hits into
 * the hosted view hierarchy as ordinary Android pointer events.
 */
class LaunchActivity : SpatialLaunchActivity() {

    /**
     * Asks the user for the hands and the room's data, if not granted yet: without them the clap and
     * the power-ups get no hands, and squashed insects land only on the stand-in floor. What they
     * allow goes to [TrackingPermissions], which the Stage starts the trackers afresh from.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateTrackingPermissions()
        val missing = TRACKING_PERMISSIONS.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), TRACKING_PERMISSIONS_REQUEST)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == TRACKING_PERMISSIONS_REQUEST) updateTrackingPermissions()
    }

    private fun updateTrackingPermissions() {
        TrackingPermissions.handsAllowed = checkSelfPermission(HAND_TRACKING_PERMISSION) == PackageManager.PERMISSION_GRANTED
        TrackingPermissions.roomAllowed = checkSelfPermission(SPATIAL_DATA_PERMISSION) == PackageManager.PERMISSION_GRANTED
    }
}
