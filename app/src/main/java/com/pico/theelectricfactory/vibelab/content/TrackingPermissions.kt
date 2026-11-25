package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Whether the user has allowed the app their hands and the room's data. `LaunchActivity` asks for
 * both when the app opens and keeps these up to date. They are Compose state, so the Stage can
 * start the hand tracking afresh, and the room's mesh, the moment the user allows them: a tracker
 * started before that never delivers anything.
 */
internal object TrackingPermissions {
    var handsAllowed by mutableStateOf(false)
    var roomAllowed by mutableStateOf(false)
}
