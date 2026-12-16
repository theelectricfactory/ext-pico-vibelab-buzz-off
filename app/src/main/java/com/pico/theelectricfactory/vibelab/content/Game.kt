package com.pico.theelectricfactory.vibelab.content

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
internal enum class ConfirmAction { LEAVE, RESTART, END, RESET }

/** How a round ended, as the game-over panel shows it. */
internal class RoundResult(
    val seconds: Long,
    val points: Int,
    /** The records after this round has been counted in: this round's own, when it broke them. */
    val bestSeconds: Long,
    val bestPoints: Int,
    val newBestTime: Boolean,
    val newBestPoints: Boolean,
    /** The player ended it, with its missions done, rather than run out of lives. */
    val ended: Boolean,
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

    /** Bumped to go back to the title with the Stage open, after erasing the progress: the Stage runs [reopenIntro]. */
    var introAgain by mutableIntStateOf(0)
        private set

    /** Whether the player card is up. */
    private var cardOpen = false

    /**
     * Whether the player card has anything drawn: from the moment it opens until it has finished popping
     * out. Hidden, it draws nothing, so the counts it shows do not redraw it all through a round.
     */
    var cardDrawn by mutableStateOf(false)
        private set

    /** The badge just won that is being shown; kept until its panel has finished popping out, so it holds. */
    var badgeShown by mutableStateOf<BadgeWin?>(null)
        private set

    /** Whether the badges just won are being shown. */
    private var badgeOpen = false

    /** The tutorial's card that is being shown; kept until its panel has finished popping out, so it holds. */
    var tipShown by mutableStateOf<Tip?>(null)
        private set

    /** Whether one of the tutorial's cards is up: see [showTip]. */
    @Volatile var tipOpen = false
        private set
    /** When it can be put away from: until then, a clap may still be one at the bugs. */
    private var tipListensAt = 0L

    /**
     * Whether the confirm panel is up. Unlike [confirming], which stays set until the panel has
     * finished popping out, so its text holds, this turns false the moment the user answers.
     */
    private var confirmOpen = false

    /** The power-up the round is frozen for until it is touched, if any: see [holdFor]. */
    private var awaited: Entity? = null

    /**
     * A round frozen under the settings, the player card, a badge just won, one of the tutorial's cards or the confirm panel, or for a
     * power-up that must be touched ([holdFor]): the insects hold still, nothing stings,
     * the clock and the spawners wait. Read by the gameplay systems every frame.
     */
    val paused: Boolean
        get() = squashBlocked && phase == GamePhase.PLAYING

    /** No squashing: one of those panels is up, in any phase, or the round is frozen for a power-up. */
    val squashBlocked: Boolean
        get() = inputBlocked || awaited != null

    /** No squashing and no touching power-ups: one of those panels is up, in any phase. */
    val inputBlocked: Boolean
        get() = settingsOpen || cardOpen || badgeOpen || tipOpen || confirmOpen

    /** Closes the Stage, and with it the app; set by the Stage while it is open. */
    var closeStage: (() -> Unit)? = null

    /** Parent of the insects and panels. */
    private var root: Entity? = null
    /** The "Clap it!" panel, hidden once the game starts. */
    private var prompt: Entity? = null
    /** Whether the "Clap it!" panel has popped in over the intro fly, so it comes back after the settings. */
    private var promptShown = false
    /** The intro fly, once it has come over to the user. */
    private var introFly: Entity? = null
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
    /** The player card: rank, missions and badges. */
    private var cardPanel: Entity? = null
    /** The badge just won, over the paused round. */
    private var badgePanel: Entity? = null
    /** The tutorial's cards, over the paused round. */
    private var tipPanel: Entity? = null
    /** The insects that would stand in front of either, shrunk out of sight, and the size each goes back to. */
    private val tucked = mutableMapOf<Entity, Vector3>()
    /** The player's rank by the intro's title, which opens the card; only shown once they have played. */
    private var introRank: Entity? = null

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
        introFly = null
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
        cardPanel = null
        introRank = null
        cardOpen = false
        cardDrawn = false
        badgePanel = null
        tipPanel = null
        tipOpen = false
        tipShown = null
        badgeOpen = false
        badgeShown = null
        tucked.clear()
        awaited = null
        panelsChanged()
        StrikeToken.reset()
        PowerUpEffects.reset()
        clearTally()
        Progress.roundAbandoned()
        if (phase == GamePhase.PLAYING) {
            PlayClock.start()
            Progress.roundStarted()
        }
    }

    /**
     * Places the HUD and game-over `AttachmentPanel`s under [parent], the insects' parent. The HUD is
     * shown now if a round is already on; the game-over panel waits for one to end.
     */
    fun attach(
        parent: Entity,
        hudPanel: Entity?,
        gameOverPanel: Entity?,
        confirm: Entity?,
        settings: Entity?,
        card: Entity?,
        badge: Entity?,
        tip: Entity?,
    ) {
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
                panel.setPanelSize(GAME_OVER_SIZE)
                panel.enabled = false
            }
        confirmPanel =
            confirm?.also { panel ->
                parent.addChild(panel)
                panel.setPanelSize(PANEL_SIZE)
                panel.enabled = false
            }
        settingsPanel =
            settings?.also { panel ->
                parent.addChild(panel)
                panel.setPanelSize(PANEL_SIZE)
                panel.enabled = false
            }
        cardPanel =
            card?.also { panel ->
                parent.addChild(panel)
                panel.setPanelSize(CARD_SIZE)
                panel.enabled = false
            }
        badgePanel =
            badge?.also { panel ->
                parent.addChild(panel)
                panel.setPanelSize(PANEL_SIZE)
                panel.enabled = false
            }
        tipPanel =
            tip?.also { panel ->
                parent.addChild(panel)
                panel.setPanelSize(PANEL_SIZE)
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
        introRank?.popOut()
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
                        // The first round ever opens with the tutorial; later ones do not.
                        if (!Progress.tutorialSeen) Tutorial.queue()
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
     * may still be walking. Or the player [ended] it, with its missions done: it counts just the same.
     */
    fun over(ended: Boolean = false) {
        if (phase != GamePhase.PLAYING) return
        phase = GamePhase.OVER
        PlayClock.stop()
        main.post { finishRound(ended) }
    }

    /**
     * The HUD's leave and restart buttons, and the one over the missions once all are done, to end the round:
     * opens the confirm panel in front of the user, asking about [action]. The round pauses ([paused]) behind it until it is answered. Only while a round
     * is in play.
     */
    fun askToConfirm(action: ConfirmAction) {
        if (phase != GamePhase.PLAYING) return
        val panel = confirmPanel ?: return
        // It would stand right where these are.
        closeCard()
        closeBadge()
        closeTip()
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
        if (settingsOpen || RoundEnd.running) return
        val panel = settingsPanel ?: return
        if (confirming != null) closeConfirm()
        closeCard()
        closeBadge()
        closeTip()
        settingsOpen = true
        panelsChanged()
        standAside()
        placeInFront(panel, SETTINGS_DISTANCE, SETTINGS_DROP)
        panel.popIn()
    }

    /**
     * The settings' button to erase the player's progress: the confirm panel takes the settings' place, whatever
     * the phase. Cancelled, it goes back to them; see [cancelConfirm].
     */
    fun askToReset() {
        if (!settingsOpen) return
        val panel = confirmPanel ?: return
        settingsOpen = false
        confirming = ConfirmAction.RESET
        // From now, not from when it comes in: a round stays paused in between.
        confirmOpen = true
        panelsChanged()
        settingsPanel?.popOut {
            if (!confirmOpen || confirming != ConfirmAction.RESET) return@popOut
            placeInFront(panel, CONFIRM_DISTANCE, CONFIRM_DROP)
            panel.popIn()
        }
    }

    /** The settings panel's done button: it goes, the panel it stood in for comes back, and a paused round resumes. */
    fun closeSettings() {
        if (!settingsOpen) return
        settingsOpen = false
        panelsChanged()
        settingsPanel?.popOut()
        standBack()
    }

    /**
     * The player's rank — by the intro's title, on the HUD, on the game-over panel: opens their card,
     * just as a gear opens the settings. A round pauses ([paused]) until it closes.
     */
    fun openCard() {
        if (cardOpen || RoundEnd.running) return
        val panel = cardPanel ?: return
        if (confirming != null) closeConfirm()
        closeSettings()
        closeBadge()
        closeTip()
        cardOpen = true
        cardDrawn = true
        panelsChanged()
        standAside()
        placeInFront(panel, CARD_DISTANCE, CARD_DROP)
        panel.popIn()
    }

    /** The player card's done button: as [closeSettings]. */
    fun closeCard() {
        if (!cardOpen) return
        cardOpen = false
        panelsChanged()
        // Opened again before it had gone, it stays drawn.
        cardPanel?.popOut { if (!cardOpen) cardDrawn = false }
        standBack()
    }

    /**
     * Stops the round ([paused]) to show the badge just won, in front of the user. [BadgeWonSystem]
     * picks the moment.
     */
    fun showBadge() {
        if (phase != GamePhase.PLAYING || inputBlocked) return
        val panel = badgePanel ?: return
        badgeShown = Progress.takeBadgeToShow() ?: return
        badgeOpen = true
        panelsChanged()
        placeInFront(panel, BADGE_DISTANCE, BADGE_DROP)
        tuckInsects()
        panel.popIn()
        GameAudio.badgeWon()
    }

    /** The badge shown was tapped: the next one won takes its place, or the round carries on. */
    fun nextBadge() {
        if (!badgeOpen) return
        val next = Progress.takeBadgeToShow() ?: return closeBadge()
        val panel = badgePanel ?: return
        panel.popOut {
            // Something else was opened meanwhile.
            if (!badgeOpen) return@popOut
            badgeShown = next
            panel.popIn()
            GameAudio.badgeWon()
        }
    }

    /**
     * Freezes the round ([paused]) until [powerUp] is touched, however long it takes: the tutorial's, so
     * nobody gets past it without having used one. It alone carries on, floating, for [PowerUpSystem] to
     * see the touch. The HUD's buttons still work; starting the round over or leaving lets go of it.
     */
    fun holdFor(powerUp: Entity) {
        if (phase != GamePhase.PLAYING) return
        awaited = powerUp
        panelsChanged()
    }

    /** Whether the round is frozen for [powerUp]. */
    fun holdsFor(powerUp: Entity): Boolean = awaited == powerUp

    /** The power-up it was frozen for was touched, or went with the round: it carries on. */
    fun letGo() {
        if (awaited == null) return
        awaited = null
        panelsChanged()
    }

    private fun closeBadge() {
        if (!badgeOpen) return
        badgeOpen = false
        // Time to look back at the room before the next attack.
        StrikeToken.breathe()
        untuckInsects()
        panelsChanged()
        badgePanel?.popOut { if (!badgeOpen) badgeShown = null }
    }

    /**
     * Stops the round ([paused]) to tell [tip], in front of the user ([TutorialTipPanel]). A clap or a tap
     * puts it away ([dismissTip]); the tutorial, which shows it, does after a while.
     */
    fun showTip(tip: Tip) {
        if (phase != GamePhase.PLAYING || inputBlocked) return
        val panel = tipPanel ?: return
        tipShown = tip
        tipOpen = true
        tipListensAt = SystemClock.elapsedRealtime() + TIP_DEAF_MS
        panelsChanged()
        placeInFront(panel, BADGE_DISTANCE, BADGE_DROP)
        tuckInsects()
        panel.popIn()
        GameAudio.poppedIn()
    }

    /** A clap, or a tap on the tip: it has been read. Let go in its first [TIP_DEAF_MS]. */
    fun dismissTip() {
        if (SystemClock.elapsedRealtime() >= tipListensAt) closeTip()
    }

    /** The tip goes, and the round carries on. */
    fun closeTip() {
        if (!tipOpen) return
        tipOpen = false
        untuckInsects()
        panelsChanged()
        tipPanel?.popOut { if (!tipOpen) tipShown = null }
    }

    /**
     * Held still between the user and the badge, or the tip, an insect would cover it: those go, until it closes. By
     * their size, not by disabling them, which would stop their wings.
     */
    private fun tuckInsects() {
        val head = userHeadPosition()
        val forward = userHeadForward()
        root?.getChildren()
            ?.filter { it.components.has(InsectComponent::class.java) && it !in tucked }
            ?.forEach { insect ->
                val transform = insect.components[TransformComponent::class.java] ?: return@forEach
                val ahead = Vector3.dot(transform.position - head, forward)
                if (ahead <= 0f || ahead > BADGE_DISTANCE + BADGE_CLEARANCE) return@forEach
                tucked[insect] = transform.scaleVector
                transform.scaleVector = Vector3(SPAWN_START_SCALE * transform.scaleVector.x)
            }
    }

    private fun untuckInsects() {
        tucked.forEach { (insect, scale) -> insect.components[TransformComponent::class.java]?.scaleVector = scale }
        tucked.clear()
    }

    /** The settings or the player card are opening: the panels they stand in for go, until [standBack]. */
    private fun standAside() {
        when (phase) {
            GamePhase.INTRO -> {
                introSettings?.popOut()
                introRank?.popOut()
                // Nearer the user than the panel opening, they would cover it.
                prompt?.popOut()
                introFly?.enabled = false
            }
            GamePhase.OVER -> gameOver?.popOut()
            GamePhase.PLAYING -> Unit
        }
    }

    private fun standBack() {
        when (phase) {
            GamePhase.INTRO ->
                if (!introEnding) {
                    introSettings?.popIn()
                    if (Progress.begun) introRank?.popIn()
                    introFly?.enabled = true
                    if (promptShown) prompt?.popIn()
                }
            GamePhase.OVER -> gameOver?.popIn()
            GamePhase.PLAYING -> Unit
        }
    }

    /** The confirm panel's cancel button: it goes, and the round carries on — or the settings come back, if it was asked from them. */
    fun cancelConfirm() {
        if (!confirmOpen) return
        if (confirming != ConfirmAction.RESET) return closeConfirm()
        confirmPanel?.popOut {
            if (!confirmOpen || confirming != ConfirmAction.RESET) return@popOut
            confirming = null
            confirmOpen = false
            openSettings()
        }
    }

    /** The confirm panel's confirm button: does what it asked about. */
    fun confirm() {
        val action = confirming ?: return
        // Answered already, and on its way out.
        if (!confirmOpen) return
        // The round's end puts the panel away.
        if (action == ConfirmAction.END) return over(ended = true)
        closeConfirm()
        when (action) {
            ConfirmAction.LEAVE -> leave()
            ConfirmAction.RESTART -> restart()
            ConfirmAction.RESET -> eraseProgress()
            ConfirmAction.END -> Unit
        }
    }

    /**
     * Everything the player has done is erased — rank, badges, best score and time, the tutorial having been
     * seen — and the game is as it was the first time: at the title, with the tutorial in the next round. A
     * round in play goes with it. The language and the volumes stay: they are how they like it, not progress.
     */
    private fun eraseProgress() {
        Tutorial.stop()
        Progress.reset()
        Records.reset()
        // At the title already: what stood aside for the settings comes back, but for the rank, which is gone.
        if (phase == GamePhase.INTRO) return standBack()
        phase = GamePhase.INTRO
        clearInsects()
        clearTally()
        hud?.popOut()
        gameOver?.popOut()
        result = null
        prompt?.components?.remove(IntroPromptComponent::class.java)
        promptShown = false
        introFly = null
        introEnding = false
        session++
        GameAudio.betweenRounds()
        introAgain++
    }

    /** The intro once more, with the panels it had, where the user is looking now. */
    suspend fun reopenIntro() {
        val parent = root ?: return
        openIntro(parent, prompt, introSettings, introRank, ahead = userHeadForward())
    }

    /** Ends the experience: closes the Stage, the app's only container. The round is not recorded. */
    fun leave() {
        Progress.roundAbandoned()
        closeStage?.invoke()
    }

    /**
     * A fresh round in place of the one in play, no intro: the insects and power-ups go, and the
     * tally starts over. The round is not recorded.
     */
    private fun restart() {
        if (phase != GamePhase.PLAYING) return
        // Started over, it goes straight to the game, even from the middle of the tutorial: that skips it.
        Tutorial.stop()
        Progress.sawTutorial()
        Progress.roundAbandoned()
        clearInsects()
        clearTally()
        // The score dropping to 0 is not points lost: the HUD must not shake for it.
        hud?.components[HudComponent::class.java]?.apply {
            lastPoints = null
            lastLives = null
        }
        GameAudio.roundRestarted()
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
     * One of the panels that hold a round opened or closed, or a power-up froze it or let it go: while any does, it holds its clock. The
     * music turns down only under the confirm panel (leave, restart), whatever the phase: under the
     * settings it plays on as it is, so the music's slider is heard at its real level.
     */
    private fun panelsChanged() {
        if (paused) GameTime.pause() else GameTime.resume()
        GameAudio.music?.setDucked(confirmOpen)
    }

    /** The game-over panel's button: a fresh round, no intro. */
    fun playAgain() {
        if (phase != GamePhase.OVER) return
        clearTally()
        result = null
        GameAudio.roundRestarted()
        beginRound()
    }

    /**
     * Opens the intro under [parent]: the 3D title in front of the user, and the mosquito, the fly
     * and the wasp arriving in turn to circle it (see `IntroTitle.kt`). [promptPanel] — the
     * "Clap it!" bubble — waits hidden until the fly has come over to the user. It all stands [ahead] of
     * them: the way they faced as the Stage opened, unless told otherwise.
     */
    suspend fun openIntro(
        parent: Entity,
        promptPanel: Entity?,
        settingsButton: Entity?,
        rankButton: Entity?,
        ahead: Vector3 = Vector3(0f, 0f, -1f),
    ) {
        anchorIntro(ahead)
        introTitle = loadIntroTitle(parent)
        val mosquito =
            spawnTitleInsect(parent, InsectType.MOSQUITO, MOSQUITO_ORBIT, MOSQUITO_ENTERS_AT, fromRight = false)
        spawnTitleInsect(parent, InsectType.FLY, FLY_ORBIT, FLY_ENTERS_AT, fromRight = true, leaveAt = FLY_LEAVES_AT)
        val wasp = spawnTitleInsect(parent, InsectType.WASP, WASP_ORBIT, WASP_ENTERS_AT, fromRight = false)
        // The mosquito leaves past the user's left, the wasp past their right.
        introFlyers = listOf(mosquito, wasp)
        prompt =
            promptPanel?.also { panel ->
                if (panel.getParent() != parent) parent.addChild(panel)
                panel.enabled = false
            }
        // The settings gear and the player's rank, by the title and turned to the user, from the start
        // of the intro. The first time, there is no rank to show yet.
        introSettings = settingsButton?.also { placeByTitle(it, parent, INTRO_SETTINGS_FROM_TITLE) }
        introSettings?.popIn()
        introRank = rankButton?.also { placeByTitle(it, parent, INTRO_RANK_FROM_TITLE) }
        if (Progress.begun) introRank?.popIn()
    }

    /** Puts [panel] under [parent], hidden, at [offset] from the title's centre and turned to the user. */
    private fun placeByTitle(panel: Entity, parent: Entity, offset: Vector3) {
        if (panel.getParent() != parent) parent.addChild(panel)
        panel.enabled = false
        panel.components[TransformComponent::class.java]?.let { transform ->
            transform.position = fromTitle(offset)
            faceHead(panel, transform)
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
        introFly = fly
        // While the settings or the card are up they wait hidden; closing those brings them in.
        if (inputBlocked) fly.enabled = false else panel.popIn()
    }

    private fun beginRound(showHud: Boolean = true) {
        gameOver?.popOut()
        if (showHud) hud?.popIn()
        PlayClock.start()
        Progress.roundStarted()
        phase = GamePhase.PLAYING
    }

    private fun finishRound(ended: Boolean) {
        // Over in the middle of the tutorial: it has been seen all the same.
        if (Tutorial.running) Progress.sawTutorial()
        val hadBest = Records.hasBest
        result = Records.submit(seconds = PlayClock.elapsedSeconds(), points = Score.points, ended = ended)
        Progress.roundOver(
            seconds = Tutorial.progressSeconds().toInt(),
            points = Score.points,
            // A first score is a record, but it beats nothing.
            beatRecord = hadBest && result?.newBestPoints == true,
            ended = ended,
        )
        clearInsects()
        // Whatever the confirm panel was asking about is moot now.
        closeConfirm()
        hud?.popOut()
        GameAudio.betweenRounds()
        // What the round brought comes first, if anything; it ends in the game-over panel.
        if (!RoundEnd.start()) showGameOver()
    }

    /** The game-over panel comes in, where the user is looking now; [quiet] when the rank going up had its sound already. */
    fun showGameOver(quiet: Boolean = false) {
        if (phase != GamePhase.OVER) return
        // Its sound goes with the panel's heading: Bug Master for a new best score, or for a round ended with
        // its missions done; Game Over otherwise.
        if (!quiet) GameAudio.roundEnded(record = result?.newBestPoints == true || result?.ended == true)
        gameOver?.let { panel ->
            placeAfterRound(panel)
            panel.popIn()
        }
    }

    /** Puts [panel] where the panels after a round go: the game-over one, and what comes before it. */
    fun placeAfterRound(panel: Entity) = placeInFront(panel, GAME_OVER_DISTANCE, GAME_OVER_DROP)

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
        letGo()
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

/** Where the player card appears: where the settings do, nearer than the intro fly, which would cover it. */
private const val CARD_DISTANCE = SETTINGS_DISTANCE
private const val CARD_DROP = SETTINGS_DROP

/** Where a badge just won appears: where the settings do. */
private const val BADGE_DISTANCE = SETTINGS_DISTANCE
private const val BADGE_DROP = 0.08f
/** For how long the tip lets claps and taps go: the player may still be clapping at the bugs. */
private const val TIP_DEAF_MS = 1_000L
/** How far behind it an insect can still poke through it, in meters. */
private const val BADGE_CLEARANCE = 0.1f

/**
 * Where the intro's settings gear sits from the title's centre, in meters: off its lower right
 * corner. Not straight below it, where the intro fly and its "Clap it!" bubble — nearer the user, a
 * little lower — would cover it.
 */
private val INTRO_SETTINGS_FROM_TITLE = Vector3(0.34f, -0.2f, 0f)

/**
 * The player's rank: off the opposite corner, the title's upper left, to balance the gear, and a little
 * further out, as it is wider. Not the lower left, where the "Clap it!" bubble would cover it.
 */
private val INTRO_RANK_FROM_TITLE = Vector3(-0.43f, 0.24f, 0f)
