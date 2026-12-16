package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.registerSystem
import com.pico.spatial.ui.foundation.dsl.unregisterSystem
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

private const val TAG = "FullSpaceStage"

/**
 * The app's root 3D content, hosted in the default Stage: the app is full space only.
 *
 * A Stage has no boundary, so nothing here is clipped. Its coordinate origin is anchored when the
 * Stage opens: the centre sits at the user's feet, +Y is up, and **−Z is the direction the user was
 * facing**, so these positions are absolute meters in the room rather than offsets inside a container.
 *
 * Its panels are `AttachmentPanel`s built from `PanelStyle.kt`; the per-frame work lives in ECS
 * systems rather than in recomposition.
 */
@Composable
fun FullSpaceStage() {
    // Parent of every insect, set once the SpatialView has built the scene.
    var insects by remember { mutableStateOf<Entity?>(null) }
    val context = LocalContext.current
    // Rank, missions and badges, kept on the device across sessions; before a round can start.
    remember { Progress.load(context) }
    // Every time the Stage opens it starts at the intro, with a clean score. Runs during the first
    // composition, before any effect reads the phase.
    remember { Game.reset() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Best time and score, kept on the device across sessions.
    remember { Records.load(context) }
    // Language, music and sounds, kept on the device across sessions; before any panel is drawn.
    remember { Settings.load(context) }
    // The insect each points badge shows the points of; PointsPopups sets it when a badge pops.
    val popupTypes = remember { mutableStateListOf(*Array(POINTS_POPUP_COUNT) { InsectType.FLY }) }
    // What each word callout shows; Callouts sets it when one pops.
    val callouts = remember { mutableStateListOf(*Array(CALLOUT_COUNT) { Words.NICE }) }
    // Hand tracking only delivers data in full space, which this Stage always is, and once the user
    // has allowed it: a provider made before that never delivers, so a new one is made when they do.
    val handTracking = remember(TrackingPermissions.handsAllowed) { HandTrackingProvider() }
    // Head pose, so the points badges can face the user wherever they move. Full space only, too.
    val headTracking = remember { HMDTrackingProvider() }
    // Leaving the game closes this Stage: it is the app's only container, so the app goes with it.
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()

    DisposableEffect(navigator) {
        Game.closeStage = { scope.launch(Dispatchers.Main.immediate) { navigator.closeStage() } }
        onDispose { Game.closeStage = null }
    }

    DisposableEffect(handTracking) {
        handTracking.start()
        HandInput.provider = handTracking
        onDispose {
            HandInput.provider = null
            handTracking.stop()
        }
    }

    // The room's mesh, started before the user allowed it, starts again once they do.
    LaunchedEffect(TrackingPermissions.roomAllowed) {
        if (TrackingPermissions.roomAllowed) RoomMeshInput.mesh?.restartTracking()
    }

    DisposableEffect(headTracking) {
        headTracking.start()
        HeadInput.provider = headTracking
        val feedback = FeedbackSounds(context).also { GameAudio.feedback = it }
        val music = BackgroundMusic(context).also { GameAudio.music = it }
        // The music stops with the app in the background, and picks up where it left off on return;
        // the insects' buzzing falls silent, and starts afresh.
        val musicLifecycle = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    music.pause()
                    InsectBuzzInput.buzz?.silence()
                    PowerUpInput.sounds?.silence()
                }
                Lifecycle.Event.ON_RESUME -> music.resume()
                else -> Unit
            }
        }
        lifecycle.addObserver(musicLifecycle)
        registerSystem<InsectSpawnSystem>()
        registerSystem<InsectFlightSystem>()
        registerSystem<EscortSystem>()
        registerSystem<TutorialSystem>()
        registerSystem<InsectSquashSystem>()
        registerSystem<PointsPopupSystem>()
        registerSystem<CalloutSystem>()
        registerSystem<FaceHeadSystem>()
        registerSystem<IntroTitleSystem>()
        registerSystem<IntroPromptSystem>()
        registerSystem<HudSystem>()
        registerSystem<HaloSystem>()
        registerSystem<StingFlashSystem>()
        registerSystem<PowerUpSystem>()
        registerSystem<RingWaveSystem>()
        registerSystem<ShieldGlowSystem>()
        registerSystem<InsectBuzzSystem>()
        registerSystem<ParticleSystem>()
        registerSystem<ProgressSystem>()
        registerSystem<BadgeWonSystem>()
        onDispose {
            RoomMeshInput.mesh?.release()
            RoomMeshInput.mesh = null
            unregisterSystem<ShieldGlowSystem>()
            unregisterSystem<InsectBuzzSystem>()
            unregisterSystem<ParticleSystem>()
            unregisterSystem<ProgressSystem>()
            unregisterSystem<BadgeWonSystem>()
            ParticlesInput.release()
            InsectBuzzInput.buzz?.release()
            InsectBuzzInput.buzz = null
            PowerUpInput.sounds?.release()
            PowerUpInput.sounds = null
            ShieldGlowInput.glow?.release()
            ShieldGlowInput.glow = null
            unregisterSystem<RingWaveSystem>()
            unregisterSystem<PowerUpSystem>()
            PowerUpInput.waves?.release()
            PowerUpInput.waves = null
            unregisterSystem<StingFlashSystem>()
            StingFlashInput.flash?.release()
            StingFlashInput.flash = null
            unregisterSystem<HaloSystem>()
            unregisterSystem<HudSystem>()
            HaloInput.halo?.release()
            HaloInput.halo = null
            unregisterSystem<IntroPromptSystem>()
            unregisterSystem<IntroTitleSystem>()
            unregisterSystem<FaceHeadSystem>()
            unregisterSystem<PointsPopupSystem>()
            unregisterSystem<CalloutSystem>()
            Callouts.detach()
            PointsPopups.detach()
            unregisterSystem<InsectSquashSystem>()
            unregisterSystem<TutorialSystem>()
            unregisterSystem<EscortSystem>()
            unregisterSystem<InsectFlightSystem>()
            unregisterSystem<InsectSpawnSystem>()
            HeadInput.provider = null
            HeadInput.space = null
            headTracking.stop()
            GameAudio.feedback = null
            feedback.release()
            lifecycle.removeObserver(musicLifecycle)
            GameAudio.music = null
            music.release()
            GameAudio.squashes?.release()
            GameAudio.squashes = null
            GameAudio.powerUpArrivals?.release()
            GameAudio.powerUpArrivals = null
            // Squashed insects and a departed title closed their own clips; close the survivors'.
            insects?.getChildren()?.forEach {
                it.components[InsectComponent::class.java]?.closeClips()
                it.components[IntroTitleComponent::class.java]?.closeClips()
            }
        }
    }

    // The music comes in with the intro: once the system's permission dialogs, if any, are out of the way.
    LaunchedEffect(Unit) {
        TrackingPermissions.awaitAnswer()
        if (Game.phase == GamePhase.INTRO) GameAudio.music?.playIntro() else GameAudio.music?.start()
    }

    // Back to the title, after erasing the progress.
    LaunchedEffect(Game.introAgain) {
        if (insects != null && Game.introAgain > 0) Game.reopenIntro()
    }

    // The game's insects start once the intro fly is squashed; cancelled with the Stage, which stops the spawning.
    LaunchedEffect(insects, Game.phase) {
        val root = insects ?: return@LaunchedEffect
        if (Game.phase != GamePhase.PLAYING) return@LaunchedEffect
        runInsectSpawner(root)
    }

    // The tutorial, in the first round ever; the spawners hold off while it plays.
    LaunchedEffect(insects, Game.phase) {
        val root = insects ?: return@LaunchedEffect
        if (Game.phase != GamePhase.PLAYING) return@LaunchedEffect
        Tutorial.run(root)
    }

    // The missions over the HUD, from the start of each round — one started over, too.
    LaunchedEffect(insects, Game.phase, PlayClock.startedAt) {
        if (insects == null || Game.phase != GamePhase.PLAYING || PlayClock.startedAt == 0L) return@LaunchedEffect
        MissionBoard.run()
    }

    // What the round brought, when it ends with something to tell; then the game-over panel.
    LaunchedEffect(insects, RoundEnd.round) {
        if (insects != null) RoundEnd.run()
    }

    // The good bugs that come along with an attack, brought in as they are asked for; with each round.
    LaunchedEffect(insects, Game.phase) {
        val root = insects ?: return@LaunchedEffect
        if (Game.phase != GamePhase.PLAYING) return@LaunchedEffect
        Escorts.run(root)
    }

    // A power-up every so often while a round is in play; restarts with each round.
    LaunchedEffect(insects, Game.phase) {
        val root = insects ?: return@LaunchedEffect
        if (Game.phase != GamePhase.PLAYING) return@LaunchedEffect
        runPowerUpSpawner(root)
    }

    SpatialView(
        initial = { content, attachments ->
            loadEditorScene().apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0f, STAGE_SCENE_HEIGHT, STAGE_SCENE_DISTANCE))
                    setScaleVector(Vector3(STAGE_SCENE_SCALE))
                }
                content.addEntity(this)
            }

            val root = Entity().also { content.addEntity(it) }
            // What the squashed insects fall onto: the room's own mesh as it is scanned, and a flat
            // floor under it for whatever has not been scanned yet.
            addPhysicsFloor(root)
            RoomMeshInput.mesh =
                runCatching { RoomMesh(root) }.onFailure { Log.w(TAG, "Room mesh unavailable", it) }.getOrNull()
            // Head tracking arrives in Stage coordinates; everything head-relative is placed in root's.
            HeadInput.space = root

            // The points badges share the insects' parent, so a squashed insect's position is theirs too.
            val badges =
                (0 until POINTS_POPUP_COUNT).mapNotNull { slot ->
                    attachments.entity(id = pointsPopupId(slot))?.also { root.addChild(it) }
                }
            PointsPopups.attach(badges) { slot, type -> popupTypes[slot] = type }
            // The word callouts too: SPLAT!, OUCH! and the rest.
            Callouts.attach(
                (0 until CALLOUT_COUNT).mapNotNull { slot -> attachments.entity(id = calloutId(slot))?.also { root.addChild(it) } }
            ) { slot, callout -> callouts[slot] = callout }
            // Squash sounds play from the insects' parent space too.
            GameAudio.squashes = squashSounds(root)
            // A power-up's arrival, from where it appears.
            GameAudio.powerUpArrivals = powerUpArrivalSounds(root)
            // The stickers that burst out of a squash.
            ParticlesInput.load(context, root)
            // Each power-up's sound while it works.
            PowerUpInput.sounds =
                runCatching { PowerUpSounds(root, PowerUpType.entries.mapNotNull { it.sound }) }.onFailure { Log.w(TAG, "Power-up sounds unavailable", it) }.getOrNull()
            // The attackers' and the intro fly's buzzing, from where they are.
            InsectBuzzInput.buzz =
                runCatching { InsectBuzz(root) }.onFailure { Log.w(TAG, "Buzz unavailable", it) }.getOrNull()
            // The glows' and the rings' images are worked out pixel by pixel: seconds of work, which on the
            // main thread stalls the app into "not responding". So they are
            // drawn off it, and only their textures made on it — which must be — one at a time.
            val glows =
                withContext(Dispatchers.Default) {
                    listOf(Halo.bitmap(), StingFlash.bitmap(), ShieldGlow.bitmap(), RingWaves.bitmap())
                }
            // The red glow on whichever insect is about to attack.
            HaloInput.halo = runCatching { Halo(root, glows[0]) }.onFailure { Log.w(TAG, "Halo unavailable", it) }.getOrNull()
            yield()
            // The red flicker at the edges of the view when a sting lands.
            StingFlashInput.flash =
                runCatching { StingFlash(root, glows[1]) }.onFailure { Log.w(TAG, "Sting flash unavailable", it) }.getOrNull()
            yield()
            // The green glow at the edges of the view while the bug spray protects the user.
            ShieldGlowInput.glow =
                runCatching { ShieldGlow(root, glows[2]) }.onFailure { Log.w(TAG, "Shield glow unavailable", it) }.getOrNull()
            yield()
            // The rings a tapped power-up gives off.
            PowerUpInput.waves =
                runCatching { RingWaves(root, glows[3]) }.onFailure { Log.w(TAG, "Power-up rings unavailable", it) }.getOrNull()
            // The "Power Up!" bubble, hidden until a power-up turns up.
            PowerUpPrompt.attach(attachments.entity(id = POWER_UP_PROMPT_ID)?.also { root.addChild(it) })
            val prompt = attachments.entity(id = INTRO_PROMPT_ID)
            val introSettings = attachments.entity(id = INTRO_SETTINGS_ID)
            val introRank = attachments.entity(id = INTRO_RANK_ID)
            if (INTRO_ENABLED) {
                // The system's permission dialogs first, the title after them. Everything above is
                // ready by then, and the intro is placed around the user as they are once they answer.
                TrackingPermissions.awaitAnswer()
                Game.openIntro(root, prompt, introSettings, introRank)
            } else {
                prompt?.enabled = false
                introSettings?.enabled = false
                introRank?.enabled = false
            }
            Game.attach(
                root,
                hudPanel = attachments.entity(id = HUD_PANEL_ID),
                gameOverPanel = attachments.entity(id = GAME_OVER_PANEL_ID),
                confirm = attachments.entity(id = CONFIRM_PANEL_ID),
                settings = attachments.entity(id = SETTINGS_PANEL_ID),
                card = attachments.entity(id = PLAYER_CARD_ID),
                badge = attachments.entity(id = BADGE_WON_ID),
                tip = attachments.entity(id = TIP_PANEL_ID),
            )
            MissionBoard.attach(root, attachments.entity(id = MISSION_BOARD_ID))
            RankHint.attach(root, attachments.entity(id = RANK_HINT_ID))
            RoundEnd.attach(root, attachments.entity(id = ROUND_END_ID))
            insects = root
        },
        attachments = {
            // Every panel is anchored at its own centre, so it turns and tilts about its middle. The
            // default (UNSPECIFIED) is documented as centred too, but leaves it to the panel's
            // wrap-content size; stating it removes the doubt.
            AttachmentPanel(id = INTRO_PROMPT_ID, alignment = PANEL_ANCHOR) { IntroPrompt() }
            AttachmentPanel(id = POWER_UP_PROMPT_ID, alignment = PANEL_ANCHOR) { PowerUpPromptPanel() }
            AttachmentPanel(id = HUD_PANEL_ID, alignment = PANEL_ANCHOR) { HudPanel() }
            AttachmentPanel(id = GAME_OVER_PANEL_ID, alignment = PANEL_ANCHOR) { GameOverPanel() }
            AttachmentPanel(id = CONFIRM_PANEL_ID, alignment = PANEL_ANCHOR) { ConfirmPanel() }
            AttachmentPanel(id = SETTINGS_PANEL_ID, alignment = PANEL_ANCHOR) { SettingsPanel() }
            AttachmentPanel(id = INTRO_SETTINGS_ID, alignment = PANEL_ANCHOR) { IntroSettingsButton() }
            AttachmentPanel(id = PLAYER_CARD_ID, alignment = PANEL_ANCHOR) { PlayerCardPanel() }
            AttachmentPanel(id = INTRO_RANK_ID, alignment = PANEL_ANCHOR) { IntroRankButton() }
            AttachmentPanel(id = BADGE_WON_ID, alignment = PANEL_ANCHOR) { BadgeWonPanel() }
            AttachmentPanel(id = TIP_PANEL_ID, alignment = PANEL_ANCHOR) { TutorialTipPanel() }
            AttachmentPanel(id = ROUND_END_ID, alignment = PANEL_ANCHOR) { RoundEndPanel() }
            // By its corner: its tail points at the HUD's insignia.
            AttachmentPanel(id = RANK_HINT_ID, alignment = AttachmentPanelComponent.Alignment.TOP_LEFT) {
                RankHintPanel()
            }
            // By its lower edge: it stands on the HUD.
            AttachmentPanel(id = MISSION_BOARD_ID, alignment = AttachmentPanelComponent.Alignment.BOTTOM_CENTER) {
                MissionBoardPanel()
            }
            for (slot in 0 until CALLOUT_COUNT) {
                AttachmentPanel(id = calloutId(slot), alignment = PANEL_ANCHOR) {
                    CalloutPanel(slot, callouts[slot])
                }
            }
            for (slot in 0 until POINTS_POPUP_COUNT) {
                AttachmentPanel(id = pointsPopupId(slot), alignment = PANEL_ANCHOR) {
                    PointsPopup(slot, popupTypes[slot])
                }
            }
        },
    )
}

/** Roughly eye height, so the scene is not sitting on the floor. */
private const val STAGE_SCENE_HEIGHT = 1.4f

/** Negative Z is in front of the user. */
private const val STAGE_SCENE_DISTANCE = -1.6f

private const val STAGE_SCENE_SCALE = 3f

/** Where each panel's entity sits on the panel: its centre. */
private val PANEL_ANCHOR = AttachmentPanelComponent.Alignment.CENTER
