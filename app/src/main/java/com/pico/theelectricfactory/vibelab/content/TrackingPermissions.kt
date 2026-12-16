package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first

/**
 * Whether the user has allowed the app their hands and the room's data. `LaunchActivity` asks for
 * both when the app opens and keeps these up to date. They are Compose state, so the Stage can
 * start the hand tracking afresh, and the room's mesh, the moment the user allows them: a tracker
 * started before that never delivers anything.
 */
internal object TrackingPermissions {
    var handsAllowed by mutableStateOf(false)
    var roomAllowed by mutableStateOf(false)

    /**
     * Whether the system has nothing left to ask: both were allowed already, or the user has answered,
     * whatever they said. The intro waits for it, so the system's dialogs never share the view with
     * the title.
     */
    var answered by mutableStateOf(false)

    suspend fun awaitAnswer() {
        snapshotFlow { answered }.first { it }
    }
}
