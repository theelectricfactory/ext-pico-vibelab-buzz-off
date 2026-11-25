package com.pico.theelectricfactory.vibelab

import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.theelectricfactory.vibelab.content.FullSpaceStage
import com.pico.theelectricfactory.vibelab.theme.VibeLabTheme

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        // The default container is a Stage, so the app launches straight into full space. Its id and
        // style come from the pico.spatial.stage.* meta-data in the manifest.
        DefaultStage { VibeLabTheme { FullSpaceStage() } }
    }
