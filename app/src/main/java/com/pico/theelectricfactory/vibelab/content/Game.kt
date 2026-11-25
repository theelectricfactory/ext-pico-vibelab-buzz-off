package com.pico.theelectricfactory.vibelab.content

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2

/** Whether the app opens on the intro (the title, then one fly and "Clap it!") or straight into the game. */
internal const val INTRO_ENABLED = true

/** Where the app is: the intro, a round in play, or the game-over screen after one. */
internal enum class GamePhase { INTRO, PLAYING, OVER }

/** What the confirm panel is asking the user to confirm. */
internal enum class ConfirmAction { LEAVE, RESTART }

/** How a round ended, as the game-over panel shows it. */
internal class RoundResult(
    val seconds: Long,
    val points: Int,
    /** The records after this round has been counted in: this round's own, when it broke them. */
    val bestSeconds: Long,
    val bestPoints: Int,
    val newBestTime: Boolean,
    val newBestPoints: Boolean,
)

/**
 * The game's flow: intro → playing → over → playing again. [phase] and [result] are Compose state,
 * so the Stage starts and stops the insects, and the panels redraw, the moment they change.
 */
internal object Game {
    var phase by mutableStateOf(GamePhase.INTRO)
        private set

    /** The round that just ended, for the game-over panel; null while one is in play. */
    var result by mutableStateOf<RoundResult?>(null)
        private set

    /** What the confirm panel asks about while it is up; null when it is not. */
    var confirming by mutableStateOf<ConfirmAction?>(null)
        private set

    /** Whether the settings panel is up. */
    var settingsOpen by mutableStateOf(false)
        private set

    /**
     * Whether the confirm panel is up. Unlike [confirming], which stays set until the panel has
     * finished popping out, so its text holds, this turns false the moment the user answers.
     */
    private var confirmOpen = false

    /**
     * A round frozen under the settings or the confirm panel: the insects hold still, nothing stings,
     * the clock and the spawners wait. Read by the gameplay systems every frame.
     */
    val paused: Boolean
        get() = (settingsOpen || confirmOpen) && phase == GamePhase.PLAYING

    /** No squashing and no touching power-ups: the settings or the confirm panel is up, in any phase. */
    val inputBlocked: Boolean
        get() = settingsOpen || confirmOpen

    /** Closes the Stage, and with it the app; set by the Stage while it is open. */
    var closeStage: (() -> Unit)? = null

    /** Parent of the insects and panels. */
    private var root: Entity? = null
    /** The "Clap it!" panel, hidden once the game starts. */
    private var prompt: Entity? = null
    /** Whether the "Clap it!" panel has popped in over the intro fly, so it comes back after the settings. */
    private var promptShown = false
    /** The title, sent off once the intro fly is squashed. */
    private var introTitle: Entity? = null
    /** The mosquito and the wasp, circling the title until they fly off past the user. */
    private var introFlyers: List<Entity> = emptyList()
    /** Whether the intro fly has been squashed and the intro is on its way out. */
    private var introEnding = false
    /** Bumped on every reset, so a step of a previous Stage's intro ending does nothing. */
    private var session = 0
    /** The HUD, shown while a round is in play. */
    private var hud: Entity? = null
    /** The game-over panel, shown between rounds. */
    private var gameOver: Entity? = null
    /** The panel that asks before leaving or restarting mid-round. */
    private var confirmPanel: Entity? = null
    /** The settings panel: language, music and sounds. */
    private var settingsPanel: Entity? = null
    /** The gear by the intro's title that opens the settings, until the intro ends. */
    private var introSettings: Entity? = null

    private val main = Handler(Looper.getMainLooper())

    /**
     * Back to the start, as every time the Stage opens: the intro, or a round straight away if the
     * intro is off. Clears the tally.
     */
    fun reset() {
        Tutorial.stop()
        phase = if (INTRO_ENABLED) GamePhase.INTRO else GamePhase.PLAYING
        result = null
        root = null
        prompt = null
        promptShown = false
        introTitle = null
        introFlyers = emptyList()
        introEnding = false
        session++
        hud = null
        gameOver = null
        confirmPanel = null
        confirming = null
        confirmOpen = false
        settingsPanel = null
        introSettings = null
        settingsOpen = false
        panelsChanged()
        StrikeToken.reset()
        PowerUpEffects.reset()
        clearTally()
        if (phase == GamePhase.PLAYING) PlayClock.start()
    }

    /**
     * Places the HUD and game-over `AttachmentPanel`s under [parent], the insects' parent. The HUD is
     * shown now if a round is already on; the game-over panel waits for one to end.
     */
    fun attach(parent: Entity, hudPanel: Entity?, gameOverPanel: Entity?, confirm: Entity?, settings: Entity?) {
        root = parent
        hud =
            hudPanel?.also { panel ->
                parent.addChild(panel)
                panel.components[HudComponent::class.java] = HudComponent()
                panel.enabled = false
                if (phase == GamePhase.PLAYING) panel.popIn()
            }
        gameOver =
            gameOverPanel?.also { panel ->
                parent.addChild(panel)
                panel.enabled = false
            }
        confirmPanel =
            confirm?.also { panel ->
                parent.addChild(panel)
                panel.enabled = false
            }
        settingsPanel =
            settings?.also { panel ->
                parent.addChild(panel)
                panel.enabled = false
            }
    }

    /**
     * The intro fly was squashed, and the intro plays out in turn: at once the "Clap it!" bubble pops
     * out and the mosquito and the wasp fly off past either side of the user; as they go the title
     * shrinks away; and once it has, the first round begins — the HUD, the game's music, the
     * spawner and the clock.
     */
    fun start() {
        if (phase != GamePhase.INTRO || introEnding) return
        introEnding = true
        prompt?.popOut()
        introSettings?.popOut()
        introFlyers.forEachIndexed { i, insect -> insect.flyPast(right = i % 2 == 1) }
        introFlyers = emptyList()
        val ending = session
        main.postDelayed(
            {
                if (session != ending) return@postDelayed
                introTitle?.leaveIntro()
                introTitle = null
                main.postDelayed(
                    {
                        if (session != ending) return@postDelayed
                        GameAudio.gameStarted()
                        // The round the intro leads into opens with the tutorial; later ones do not.
                        Tutorial.queue()
                        beginRound()
                    },
                    (TITLE_LEAVE_SECONDS * 1000).toLong(),
                )
            },
            (TITLE_LEAVES_AFTER * 1000).toLong(),
        )
    }

    /**
     * Out of lives. The phase turns at once, so nothing more stings and the spawner stops; the rest
     * — records, clearing the insects, swapping the panels — runs right after the current frame,
     * since this is reached from inside a system's update and clearing destroys entities that update
     * may still be walking.
     */
    fun over() {
        if (phase != GamePhase.PLAYING) return
        phase = GamePhase.OVER
        PlayClock.stop()
        main.post { finishRound() }
    }

    /**
     * The HUD's leave and restart buttons: opens the confirm panel in front of the user, asking
     * about [action]. The round pauses ([paused]) behind it until it is answered. Only while a round
     * is in play.
     */
    fun askToConfirm(action: ConfirmAction) {
        if (phase != GamePhase.PLAYING) return
        val panel = confirmPanel ?: return
        confirming = action
        confirmOpen = true
        panelsChanged()
        placeInFront(panel, CONFIRM_DISTANCE, CONFIRM_DROP)
        panel.popIn()
    }

    /**
     * A gear button — by the intro's title, on the HUD, on the game-over panel: opens the settings
     * panel in front of the user, in place of the panel the gear was on. Over a round, the round
     * pauses ([paused]) until it closes; whatever the confirm panel was asking is dropped.
     */
    fun openSettings() {
        if (settingsOpen) return
        val panel = settingsPanel ?: return
        if (confirming != null) closeConfirm()
        settingsOpen = true
        panelsChanged()
        when (phase) {
            GamePhase.INTRO -> {
                introSettings?.popOut()
                // Nearer the user than the settings panel, it would cover it.
                prompt?.popOut()
            }
            GamePhase.OVER -> gameOver?.popOut()
            GamePhase.PLAYING -> Unit
        }
        placeInFront(panel, SETTINGS_DISTANCE, SETTINGS_DROP)
        panel.popIn()
    }

    /** The settings panel's done button: it goes, the panel it stood in for comes back, and a paused round resumes. */
    fun closeSettings() {
        if (!settingsOpen) return
        settingsOpen = false
        panelsChanged()
        settingsPanel?.popOut()
        when (phase) {
            GamePhase.INTRO ->
                if (!introEnding) {
                    introSettings?.popIn()
                    if (promptShown) prompt?.popIn()
                }
            GamePhase.OVER -> gameOver?.popIn()
            GamePhase.PLAYING -> Unit
        }
    }

    /** The confirm panel's cancel button: it goes, and the round carries on. */
    fun cancelConfirm() = closeConfirm()

    /** The confirm panel's confirm button: does what it asked about. */
    fun confirm() {
        val action = confirming ?: return
        closeConfirm()
        when (action) {
            ConfirmAction.LEAVE -> leave()
            ConfirmAction.RESTART -> restart()
        }
    }

    /** Ends the experience: closes the Stage, the app's only container. The round is not recorded. */
    fun leave() {
        closeStage?.invoke()
    }

    /**
     * A fresh round in place of the one in play, no intro: the insects and power-ups go, and the
     * tally starts over. The round is not recorded.
     */
    private fun restart() {
        if (phase != GamePhase.PLAYING) return
        // Started over, it goes straight to the game, even from the middle of the tutorial.
        Tutorial.stop()
        clearInsects()
        clearTally()
        // The score dropping to 0 is not points lost: the HUD must not shake for it.
        hud?.components[HudComponent::class.java]?.apply {
            lastPoints = null
            lastLives = null
        }
        beginRound(showHud = false)
    }

    /** Pops the confirm panel out; what it asked about is cleared once it has gone. */
    private fun closeConfirm() {
        confirmOpen = false
        panelsChanged()
        val panel = confirmPanel
        if (panel == null) {
            confirming = null
            return
        }
        panel.popOut { confirming = null }
    }

    /**
     * The settings or the confirm panel opened or closed: a round under either holds its clock, and
     * the music turns down while either is up, whatever the phase.
     */
    private fun panelsChanged() {
        if (paused) GameTime.pause() else GameTime.resume()
        GameAudio.music?.setDucked(settingsOpen || confirmOpen)
    }

    /** The game-over panel's button: a fresh round, no intro. */
    fun playAgain() {
        if (phase != GamePhase.OVER) return
        clearTally()
        result = null
        beginRound()
    }

    /**
     * Opens the intro under [parent]: the 3D title in front of the user, and the mosquito, the fly
     * and the wasp arriving in turn to circle it (see `IntroTitle.kt`). [promptPanel] — the
     * "Clap it!" bubble — waits hidden until the fly has come over to the user.
     */
    suspend fun openIntro(parent: Entity, promptPanel: Entity?, settingsButton: Entity?) {
        anchorIntro()
        introTitle = loadIntroTitle(parent)
        val mosquito =
            spawnTitleInsect(parent, InsectType.MOSQUITO, MOSQUITO_ORBIT, MOSQUITO_ENTERS_AT, fromRight = false)
        spawnTitleInsect(parent, InsectType.FLY, FLY_ORBIT, FLY_ENTERS_AT, fromRight = true, leaveAt = FLY_LEAVES_AT)
        val wasp = spawnTitleInsect(parent, InsectType.WASP, WASP_ORBIT, WASP_ENTERS_AT, fromRight = false)
        // The mosquito leaves past the user's left, the wasp past their right.
        introFlyers = listOf(mosquito, wasp)
        prompt =
            promptPanel?.also { panel ->
                parent.addChild(panel)
                panel.enabled = false
            }
        // The settings gear, by the title and turned to the user, from the start of the intro.
        introSettings =
            settingsButton?.also { panel ->
                parent.addChild(panel)
                panel.enabled = false
                panel.components[TransformComponent::class.java]?.let { transform ->
                    transform.position = TITLE_AT + INTRO_SETTINGS_FROM_TITLE
                    faceHead(panel, transform)
                }
                panel.popIn()
            }
    }

    /**
     * The fly has left the title and reached the user: it is the intro fly now, and the "Clap it!"
     * bubble pops in over it and follows it (see [IntroPromptSystem]).
     */
    fun introFlyArrived(fly: Entity) {
        if (phase != GamePhase.INTRO) return
        val panel = prompt ?: return
        val flyAt = fly.components[TransformComponent::class.java]?.position ?: INTRO_ZONE.center
        panel.components[TransformComponent::class.java]?.let { transform ->
            transform.position = introPromptSpot(flyAt)
            faceHead(panel, transform)
        }
        panel.components[IntroPromptComponent::class.java] = IntroPromptComponent(fly)
        promptShown = true
        // While the settings are up it waits hidden; closing them brings it in.
        if (!settingsOpen) panel.popIn()
    }

    private fun beginRound(showHud: Boolean = true) {
        gameOver?.popOut()
        if (showHud) hud?.popIn()
        PlayClock.start()
        phase = GamePhase.PLAYING
    }

    private fun finishRound() {
        result = Records.submit(seconds = PlayClock.elapsedSeconds(), points = Score.points)
        // Its sound goes with the panel's heading: "Bug master!" for a new best score, Game Over otherwise.
        GameAudio.roundEnded(record = result?.newBestPoints == true)
        clearInsects()
        // Whatever the confirm panel was asking about is moot now.
        closeConfirm()
        hud?.popOut()
        gameOver?.let { panel ->
            placeInFront(panel, GAME_OVER_DISTANCE, GAME_OVER_DROP)
            panel.popIn()
        }
    }

    /**
     * Puts [panel] [distance] straight ahead of where the user is looking now and [drop] below eye
     * level, upright and turned to face them side to side only — no tilt. Placed once: it stays put
     * after, rather than following them as a billboard would.
     */
    private fun placeInFront(panel: Entity, distance: Float, drop: Float) {
        val forward = userHeadForward()
        panel.components[TransformComponent::class.java]?.apply {
            position = userHeadPosition() + forward * distance + Vector3(0f, -drop, 0f)
            // A panel shows its face along +Z: point that back at the user, level.
            val yaw = Math.toDegrees(atan2(-forward.x, -forward.z).toDouble()).toFloat()
            eulerAngles = EulerAngles(0f, yaw, 0f)
        }
    }

    /**
     * Every insect goes, flying or squashed; their clips are closed. The power-ups go
     * with them, and whatever they were doing stops.
     */
    private fun clearInsects() {
        root?.getChildren()
            ?.filter { it.components.has(InsectComponent::class.java) }
            ?.forEach { insect ->
                insect.components[InsectComponent::class.java]?.closeClips()
                insect.destroy()
            }
        root?.let(::clearPowerUps)
        StrikeToken.reset()
        PowerUpEffects.reset()
    }

    private fun clearTally() {
        Combo.reset()
        Score.reset()
        Lives.reset()
        Stats.reset()
        PlayClock.reset()
    }
}

/** Where the game-over panel appears: in front of the user, in meters, and below eye level. */
private const val GAME_OVER_DISTANCE = 0.8f
private const val GAME_OVER_DROP = 0.1f

/** Where the confirm panel appears: a little nearer than the game-over panel, nearer eye level. */
private const val CONFIRM_DISTANCE = 0.7f
private const val CONFIRM_DROP = 0.05f

/** Where the settings panel appears: where the confirm panel does. */
private const val SETTINGS_DISTANCE = CONFIRM_DISTANCE
private const val SETTINGS_DROP = 0.12f

/**
 * Where the intro's settings gear sits from the title's centre, in meters: off its lower right
 * corner. Not straight below it, where the intro fly and its "Clap it!" bubble — nearer the user, a
 * little lower — would cover it.
 */
private val INTRO_SETTINGS_FROM_TITLE = Vector3(0.42f, -0.2f, 0f)
