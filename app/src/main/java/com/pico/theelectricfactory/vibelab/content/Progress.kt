package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import kotlin.math.max

/*
 * The player's progress across sessions, in three parts. Missions: three at a time, to play in a
 * certain way. Ranks: completing a rank's three missions brings the next; the last has none. Badges: won by playing,
 * whatever the rank or the missions. This file is the rules and the saving; nothing here is drawn.
 *
 * The game reports what happens ([Progress.squashed], [Progress.dodged]…), and everything follows from
 * that. All Compose state, written on the main thread, like the tally in `Scoreboard.kt`.
 */

/** The ranks, lowest first. Saved by position: keep the order. */
internal enum class Rank {
    ROOKIE_SWATTER,
    GENTLE_HANDS,
    GADGET_PRO,
    COMBO_CLAPPER,
    SWARM_BREAKER,
    WASP_HUNTER,
    STING_DODGER,
    UNTOUCHABLE,
    EXTERMINATOR,
    BUG_LEGEND;

    /** 1 to 10, as the player sees it. */
    val number: Int
        get() = ordinal + 1

    /** The rank after this one; null for the last. */
    val next: Rank?
        get() = entries.getOrNull(ordinal + 1)
}

/** How what a mission asks for adds up. */
internal enum class Tally {
    /** One more each time. */
    COUNT,
    /** The best so far. */
    PEAK,
    /** As it stands now: it can drop back. */
    NOW,
    /** How many different ones, kept as a bit for each. */
    KINDS,
}

/**
 * The things missions ask for. Times are seconds since the tutorial, if the round had one.
 *
 * @property powerUp the one it cannot be done without, if any: see [Progress.powerUpsNeeded].
 */
internal enum class Feat(val tally: Tally, val powerUp: PowerUpType? = null) {
    FLIES(Tally.COUNT),
    MOSQUITOES(Tally.COUNT),
    WASPS(Tally.COUNT),
    /** Wasps squashed while attacking, from the way to the face to the lunge. */
    WASPS_ATTACKING(Tally.COUNT),
    /** Wasps in one clap. */
    WASPS_IN_A_CLAP(Tally.PEAK),
    /** Bad bugs of any kind. */
    BAD_BUGS(Tally.COUNT),
    /** Bad bugs squashed while the citronella slows them. */
    SLOWED(Tally.COUNT, powerUp = PowerUpType.CITRONELLA),
    /** Bad bugs squashed around one same honey jar. */
    HONEYED(Tally.PEAK, powerUp = PowerUpType.HONEY),
    /** Bad bugs squashed since the last good one. */
    BAD_IN_A_ROW(Tally.NOW),
    POWER_UPS(Tally.COUNT),
    POWER_UP_KINDS(Tally.KINDS),
    DODGES(Tally.COUNT),
    /** The combo chain, of bugs the honey did not draw: with it they all but chain by themselves. */
    COMBO(Tally.PEAK),
    /** Combos that got to x3, the honey's too. */
    COMBOS_X3(Tally.COUNT),
    COMBO_POINTS(Tally.COUNT),
    /** Bad bugs in one clap, and claps that got two or more of any kind, the good ones too. */
    CLAP(Tally.PEAK),
    CLAPS_OF_TWO(Tally.COUNT),
    SURVIVED(Tally.NOW),
    /** Seconds since the last sting; since the last good bug squashed; and since either. */
    STING_FREE(Tally.NOW),
    GENTLE(Tally.NOW),
    FLAWLESS(Tally.NOW),
    SCORE(Tally.PEAK),
}

/**
 * The missions, three for each rank but the last, to complete all in one same round: they start over with each,
 * completed or not. They always ask for the same, however many rounds it takes.
 *
 * They get harder in three stretches: learning the game (ranks 1 to 3), getting good at it (4 to 6) and
 * the hard ones (7 to 9).
 */
internal enum class Mission(val rank: Rank, val feat: Feat, val goal: Int) {
    ROOKIE_FLIES(Rank.ROOKIE_SWATTER, Feat.FLIES, 8),
    ROOKIE_MOSQUITOES(Rank.ROOKIE_SWATTER, Feat.MOSQUITOES, 6),
    ROOKIE_SURVIVE(Rank.ROOKIE_SWATTER, Feat.SURVIVED, 60),

    GENTLE_TIME(Rank.GENTLE_HANDS, Feat.GENTLE, 75),
    GENTLE_ROW(Rank.GENTLE_HANDS, Feat.BAD_IN_A_ROW, 20),
    /** Each good bug takes points: the fewer, the sooner. */
    GENTLE_SCORE(Rank.GENTLE_HANDS, Feat.SCORE, 1_500),

    GADGET_USE(Rank.GADGET_PRO, Feat.POWER_UPS, 5),
    GADGET_KINDS(Rank.GADGET_PRO, Feat.POWER_UP_KINDS, 3),
    GADGET_SLOWED(Rank.GADGET_PRO, Feat.SLOWED, 4),

    COMBO_X3(Rank.COMBO_CLAPPER, Feat.COMBOS_X3, 3),
    COMBO_BONUS(Rank.COMBO_CLAPPER, Feat.COMBO_POINTS, 1_000),
    COMBO_PLAIN(Rank.COMBO_CLAPPER, Feat.COMBO, 3),

    SWARM_TWO(Rank.SWARM_BREAKER, Feat.CLAPS_OF_TWO, 5),
    SWARM_CLAP(Rank.SWARM_BREAKER, Feat.CLAP, 5),
    SWARM_HONEY(Rank.SWARM_BREAKER, Feat.HONEYED, 15),

    WASPS_ROUND(Rank.WASP_HUNTER, Feat.WASPS, 20),
    WASPS_ATTACKING(Rank.WASP_HUNTER, Feat.WASPS_ATTACKING, 5),
    WASPS_CLAP(Rank.WASP_HUNTER, Feat.WASPS_IN_A_CLAP, 3),

    DODGER_DODGES(Rank.STING_DODGER, Feat.DODGES, 2),
    DODGER_TIME(Rank.STING_DODGER, Feat.STING_FREE, 105),
    DODGER_ROW(Rank.STING_DODGER, Feat.BAD_IN_A_ROW, 50),

    UNTOUCHABLE_BUGS(Rank.UNTOUCHABLE, Feat.BAD_BUGS, 100),
    UNTOUCHABLE_SCORE(Rank.UNTOUCHABLE, Feat.SCORE, 4_500),
    UNTOUCHABLE_SURVIVE(Rank.UNTOUCHABLE, Feat.SURVIVED, 180),

    EXTERMINATOR_SURVIVE(Rank.EXTERMINATOR, Feat.SURVIVED, 180),
    EXTERMINATOR_FLAWLESS(Rank.EXTERMINATOR, Feat.FLAWLESS, 105),
    EXTERMINATOR_COMBO(Rank.EXTERMINATOR, Feat.COMBO, 4),
}

/**
 * The badges, and how many of what each takes: bronze, silver and gold for those with three goals; the
 * specials are won once, and the hard ones among them are [epic]. Saved by name: keep the names.
 */
internal enum class Badge(vararg val goals: Int, val epic: Boolean = false) {
    /** Flies, mosquitoes and wasps squashed. */
    FLY_SWATTER(75, 300, 750),
    MOSQUITO_HUNTER(100, 500, 1_500),
    WASP_SLAYER(50, 200, 600),
    /** Attacks dodged. */
    CANT_TOUCH_ME(10, 40, 120),
    /** Power-ups used. */
    GADGET_COLLECTOR(25, 100, 300),
    /**
     * Shown as Zen Gardener. Rounds of [GARDEN_SECONDS] or more without squashing a good bug, played until the
     * lives ran out: one the player ends early does not count.
     */
    GARDEN_FRIEND(3, 10, 30),
    /** Times the best score was beaten; a first score beats nothing. */
    RECORD_BREAKER(2, 5, 10),
    /** The rank reached. */
    CLIMBER(4, 7, 10),

    /** The first insect squashed. */
    FIRST_CLAP(1),
    /** A squashed insect picked up, and let go. */
    TAKE_OUT_THE_TRASH(1),
    /** All five insects squashed in one round, the tutorial's aside. */
    FULL_SET(1),
    /** A bad bug and a good one in one clap. */
    COLLATERAL_DAMAGE(1),
    /** [PEACE_SECONDS] without squashing anything. */
    PEACE_AND_LOVE(1),
    /** A butterfly squashed by the flower pot's flowers, and nothing else in that clap. */
    FLOWER_CRASHER(1),
    /** All five power-ups used in one round, the tutorial's too. */
    FULL_TOOLBOX(1),
    /** The five insects of [RAINBOW], squashed in that order with nothing in between. */
    RAINBOW(1),

    /** An attack dodged while the citronella slows the insects. */
    BULLET_TIME(1, epic = true),
    /** [THREAD_SECONDS] on the last half life. */
    HANGING_BY_A_THREAD(1, epic = true),
    /** A round ended with exactly 0 points — and not for having squashed nothing. */
    PERFECT_ZERO(1, epic = true),
    /**
     * The first [PURIST_SECONDS] of a round without using a power-up. The tutorial's counts as one, and it
     * has to be touched: so never in the round that has the tutorial.
     */
    PURIST(1, epic = true),
    /** [SLIPPERY_DODGES] attacks dodged with no sting in between; squashing an attacker changes nothing. */
    SLIPPERY(1, epic = true),
    /** A round of [MARATHON_SECONDS]. */
    MARATHON(1, epic = true),
    /** [COMEBACK_POINTS] more points than when the last half life began. */
    COMEBACK(1, epic = true),
    /** A fly, a mosquito and a wasp in one clap, none of them gathered by the honey. */
    FULL_HOUSE(1, epic = true);

    /** Won once, with no levels. */
    val special: Boolean
        get() = goals.size == 1

    /** The level [count] earns: 0 for none yet, then 1 to 3 — or just 1 for a special. */
    fun levelAt(count: Int): Int = goals.count { count >= it }
}

/** A badge won, or won again at a higher [level]. */
internal data class BadgeWin(val badge: Badge, val level: Int)

/** One of the three missions under way. */
internal class ActiveMission(val mission: Mission) {
    val goal: Int
        get() = mission.goal
    /** This round's progress, as kept: for [Tally.KINDS], a bit for each kind. */
    var raw by mutableIntStateOf(0)
    /** Completed in this round. */
    var done by mutableStateOf(false)

    /** The progress as shown, never past [goal]. */
    val progress: Int
        get() = if (done) goal else amount.coerceAtMost(goal)

    private val amount: Int
        get() = if (mission.feat.tally == Tally.KINDS) raw.countOneBits() else raw

    /** Adds [value] in, the way its feat adds up; true if that completes it. */
    fun report(value: Int): Boolean {
        if (done) return false
        raw =
            when (mission.feat.tally) {
                Tally.COUNT -> raw + value
                Tally.PEAK -> max(raw, value)
                Tally.NOW -> value
                Tally.KINDS -> raw or (1 shl value)
            }
        done = amount >= goal
        return done
    }
}

/** What a finished round brought, for the screens that follow it. */
internal class RoundProgress(
    /** The three missions as the round left them: before the next rank's took their place. */
    val missions: List<ActiveMission>,
    /** Every badge won since the last finished round. */
    val badges: List<BadgeWin>,
    /** The rank just reached, or null. */
    val rankUp: Rank?,
    /** Those of the [missions] completed in this round. */
    val completed: List<ActiveMission>,
)

/** A squash, as [Progress] needs to know it. */
internal class SquashReport(
    val type: InsectType,
    /** In the middle of an attack. */
    val attacking: Boolean = false,
    /** Slowed by the citronella. */
    val slowed: Boolean = false,
    /** Drawn to a honey jar or a flower pot. */
    val lured: Boolean = false,
    /** Gathered by the honey: drawn to a jar, or not yet scattered after one. */
    val gathered: Boolean = lured,
    /** By the flower pot's flowers, drawn to them. */
    val atFlowers: Boolean = false,
    /**
     * Brought in by the tutorial, which asks for its good bug to be squashed: that one is not held against the
     * player, and none of its insects count towards [Badge.FULL_SET] or [Badge.RAINBOW].
     */
    val tutorial: Boolean = false,
)

/**
 * Keeps the missions, the rank and the badges, and saves them on the device. Call [load] before the
 * first round.
 *
 * A badge won is saved there and then, and stays even if the round is restarted or left. The missions are
 * each round's: the rank goes up when one ends with the three completed ([roundOver]). The last rank has
 * none.
 */
internal object Progress {
    private var prefs: SharedPreferences? = null

    var rank by mutableStateOf(Rank.ROOKIE_SWATTER)
        private set

    /** Whether the tutorial has been played, or skipped: it only comes the first time. */
    var tutorialSeen = false
        private set

    /** The tutorial is over with, for good. */
    fun sawTutorial() {
        if (tutorialSeen) return
        tutorialSeen = true
        prefs?.edit()?.putBoolean(KEY_TUTORIAL, true)?.apply()
    }

    private val active = mutableStateListOf<ActiveMission>()
    /** The three missions under way; none at the last rank. Between rounds, as the last one left them. */
    val missions: List<ActiveMission>
        get() = active

    /** The power-ups the missions not completed yet cannot be done without: the spawner sees that they come. */
    val powerUpsNeeded: List<PowerUpType>
        get() = active.filter { !it.done }.mapNotNull { it.mission.feat.powerUp }

    private val counts = mutableStateMapOf<Badge, Int>()
    /** The badges won since the last finished round, in order. */
    private val wins = mutableStateListOf<BadgeWin>()
    val badgesWon: List<BadgeWin>
        get() = wins

    /** How many of [wins] the player has been shown already, in the middle of the round. */
    private var winsShown = 0

    /** Whether there is a badge won and not shown yet. */
    val hasBadgeToShow: Boolean
        get() = winsShown < wins.size

    /** The next badge to show, which then counts as shown; null with none left. */
    fun takeBadgeToShow(): BadgeWin? = wins.getOrNull(winsShown)?.also { winsShown++ }

    private fun clearWins() {
        wins.clear()
        winsShown = 0
    }

    /** What the last finished round brought; null while one is in play. */
    var lastRound by mutableStateOf<RoundProgress?>(null)
        private set

    /** Whether a round is on: nothing counts outside one. */
    private var playing = false
    private var unsaved = false
    private var savedAt = 0

    // This round's, all back to nothing when one starts. Times are in seconds, as [now].
    private var now = 0
    private var lastSting = 0
    private var lastGood = 0
    private var lastSquash = 0
    private var onLastHalfSince: Int? = null
    private var pointsOnLastHalf = 0
    private var goodSquashed = false
    private var badInARow = 0
    private var aroundHoney = 0
    private var insectKinds = 0
    private var powerUpKinds = 0
    private var inRainbow = 0
    private var dodgesInARow = 0

    // This clap's; see [clapOver].
    private var clapBad = 0
    private var clapWasps = 0
    private var clapGood = 0
    private var clapPlainKinds = 0
    private var clapFlowerButterfly = false

    /** How many the player has of what [badge] counts, and the level that gives. */
    fun count(badge: Badge): Int = counts[badge] ?: 0

    fun level(badge: Badge): Int = badge.levelAt(count(badge))

    /** Whether there is anything to show for it yet: false until the first insect is squashed. */
    val begun: Boolean
        get() = counts.isNotEmpty() || rank != Rank.ROOKIE_SWATTER

    fun load(context: Context) = load(context.getSharedPreferences(PROGRESS_FILE, Context.MODE_PRIVATE))

    fun load(store: SharedPreferences) {
        // A Stage that closed in the middle of a round: what it brought is kept.
        roundAbandoned()
        prefs = store
        unsaved = false
        lastRound = null
        clearWins()
        tutorialSeen = store.getBoolean(KEY_TUTORIAL, false)
        rank = Rank.entries[store.getInt(KEY_RANK, 0).coerceIn(Rank.entries.indices)]
        counts.clear()
        for (badge in Badge.entries) store.getInt(KEY_BADGE + badge.name, 0).let { if (it > 0) counts[badge] = it }
        // The rank tells which: there is nothing of theirs to keep from one round to the next.
        active.clear()
        active += missionsFor(rank)
    }

    /** Erases it all, for good: the rank, the badges and the tutorial having been seen. A round in play counts for nothing. */
    fun reset() {
        playing = false
        unsaved = false
        clearClap()
        val store = prefs ?: return
        store.edit().clear().apply()
        load(store)
    }

    // --- The round.

    /** A round starts: what counts within one round is back to nothing. */
    fun roundStarted() {
        if (lastRound != null) clearWins()
        lastRound = null
        playing = true
        savedAt = 0
        now = 0
        lastSting = 0
        lastGood = 0
        lastSquash = 0
        onLastHalfSince = null
        goodSquashed = false
        badInARow = 0
        aroundHoney = 0
        insectKinds = 0
        powerUpKinds = 0
        inRainbow = 0
        dodgesInARow = 0
        clearClap()
        for (mission in active) {
            mission.raw = 0
            mission.done = false
        }
        save()
    }

    /**
     * Once a frame while a round is in play: [seconds] since its tutorial, the [lives] left and the
     * [points] so far. Everything measured in time is checked here, as each second goes by.
     */
    fun tick(seconds: Int, lives: Float, points: Int) {
        if (!playing || seconds == now) return
        now = seconds
        report(Feat.SURVIVED, now)
        report(Feat.STING_FREE, now - lastSting)
        report(Feat.GENTLE, now - lastGood)
        report(Feat.FLAWLESS, now - max(lastSting, lastGood))
        report(Feat.SCORE, points)
        if (lives <= LAST_HALF_LIFE) {
            val since =
                onLastHalfSince
                    ?: now.also {
                        onLastHalfSince = it
                        pointsOnLastHalf = points
                    }
            if (now - since >= THREAD_SECONDS) winOnce(Badge.HANGING_BY_A_THREAD)
            if (points - pointsOnLastHalf >= COMEBACK_POINTS) winOnce(Badge.COMEBACK)
        }
        if (now - lastSquash >= PEACE_SECONDS) winOnce(Badge.PEACE_AND_LOVE)
        if (powerUpKinds == 0 && now >= PURIST_SECONDS) winOnce(Badge.PURIST)
        if (now >= MARATHON_SECONDS) winOnce(Badge.MARATHON)
        // Now and then, in case the app is closed from outside.
        if (now - savedAt >= SAVE_EVERY_SECONDS) save()
    }

    /**
     * A round ended at [seconds] since its tutorial with [points]: out of lives, or [ended] early by the
     * player; [beatRecord] if it beat an earlier best score. Counts what only an ended round tells, and raises the rank if its
     * three missions are done.
     */
    fun roundOver(seconds: Int, points: Int, beatRecord: Boolean, ended: Boolean = false) {
        if (!playing) return
        clapOver()
        tick(seconds, lives = 0f, points)
        report(Feat.SCORE, points)
        playing = false
        if (seconds >= GARDEN_SECONDS && !goodSquashed && !ended) count(Badge.GARDEN_FRIEND, 1)
        if (beatRecord) count(Badge.RECORD_BREAKER, 1)
        if (points == 0 && insectKinds != 0) winOnce(Badge.PERFECT_ZERO)
        unsaved = true

        val played = active.toList()
        var rankUp: Rank? = null
        if (played.isNotEmpty() && played.all { it.done }) {
            rankUp = rank.next
            rankUp?.let { next ->
                rank = next
                active.clear()
                active += missionsFor(next)
                count(Badge.CLIMBER, next.number - count(Badge.CLIMBER))
            }
        }
        lastRound = RoundProgress(played, wins.toList(), rankUp, completed = played.filter { it.done })
        save()
    }

    /** The round was restarted or left before its end: the badges it brought are kept, its missions are not. */
    fun roundAbandoned() {
        if (playing) clapOver()
        playing = false
        save()
    }

    // --- What happens in it.

    fun squashed(squash: SquashReport) {
        if (!playing) return
        val type = squash.type
        winOnce(Badge.FIRST_CLAP)
        if (!squash.tutorial) {
            insectKinds = insectKinds or (1 shl type.ordinal)
            if (insectKinds.countOneBits() == InsectType.entries.size) winOnce(Badge.FULL_SET)
            rainbow(type)
        }
        lastSquash = now

        if (type.good) {
            clapGood++
            if (squash.tutorial) return
            if (type == InsectType.BUTTERFLY && squash.atFlowers) clapFlowerButterfly = true
            goodSquashed = true
            lastGood = now
            badInARow = 0
            report(Feat.BAD_IN_A_ROW, 0)
            return
        }

        clapBad++
        if (!squash.gathered) clapPlainKinds = clapPlainKinds or (1 shl type.ordinal)
        report(Feat.BAD_BUGS, 1)
        when (type) {
            InsectType.FLY -> {
                report(Feat.FLIES, 1)
                count(Badge.FLY_SWATTER, 1)
            }
            InsectType.MOSQUITO -> {
                report(Feat.MOSQUITOES, 1)
                count(Badge.MOSQUITO_HUNTER, 1)
            }
            InsectType.WASP -> {
                clapWasps++
                report(Feat.WASPS, 1)
                if (squash.attacking) report(Feat.WASPS_ATTACKING, 1)
                count(Badge.WASP_SLAYER, 1)
            }
            else -> Unit
        }
        if (squash.slowed) report(Feat.SLOWED, 1)
        if (squash.lured) report(Feat.HONEYED, ++aroundHoney)
        report(Feat.BAD_IN_A_ROW, ++badInARow)
    }

    /** [type] was squashed: the next colour of the [RAINBOW], or it starts over. */
    private fun rainbow(type: InsectType) {
        inRainbow =
            when (type) {
                RAINBOW.getOrNull(inRainbow) -> inRainbow + 1
                RAINBOW.first() -> 1
                else -> 0
            }
        if (inRainbow == RAINBOW.size) winOnce(Badge.RAINBOW)
    }

    /**
     * Every insect of a clap has been squashed — a big one takes a few frames — so what depends on the
     * clap as a whole can be told. Does nothing if there was none.
     */
    fun clapOver() {
        if (playing && clapBad + clapGood > 0) {
            report(Feat.CLAP, clapBad)
            report(Feat.WASPS_IN_A_CLAP, clapWasps)
            if (clapBad + clapGood >= 2) report(Feat.CLAPS_OF_TWO, 1)
            if (clapBad > 0 && clapGood > 0) winOnce(Badge.COLLATERAL_DAMAGE)
            if (clapFlowerButterfly && clapBad + clapGood == 1) winOnce(Badge.FLOWER_CRASHER)
            if (clapPlainKinds.countOneBits() == BAD_KINDS) winOnce(Badge.FULL_HOUSE)
        }
        clearClap()
    }

    /** The combo chain got to x[chain], the last [unlured] of it without honey, for [bonus] points. */
    fun combo(chain: Int, unlured: Int, bonus: Int) {
        if (!playing) return
        report(Feat.COMBO, unlured)
        if (chain == 3) report(Feat.COMBOS_X3, 1)
        report(Feat.COMBO_POINTS, bonus)
    }

    /** An attack dodged; [slowed] if the citronella was slowing it. */
    fun dodged(slowed: Boolean = false) {
        if (!playing) return
        if (slowed) winOnce(Badge.BULLET_TIME)
        if (++dodgesInARow >= SLIPPERY_DODGES) winOnce(Badge.SLIPPERY)
        report(Feat.DODGES, 1)
        count(Badge.CANT_TOUCH_ME, 1)
    }

    fun stung() {
        if (!playing) return
        lastSting = now
        dodgesInARow = 0
        report(Feat.STING_FREE, 0)
        report(Feat.FLAWLESS, 0)
    }

    fun powerUpUsed(type: PowerUpType) {
        if (!playing) return
        // A new jar, a new swarm.
        if (type == PowerUpType.HONEY) aroundHoney = 0
        report(Feat.POWER_UPS, 1)
        report(Feat.POWER_UP_KINDS, type.ordinal)
        count(Badge.GADGET_COLLECTOR, 1)
        powerUpKinds = powerUpKinds or (1 shl type.ordinal)
        if (powerUpKinds.countOneBits() == PowerUpType.entries.size) winOnce(Badge.FULL_TOOLBOX)
    }

    /** A squashed insect that had been picked up was let go: thrown or just dropped. */
    fun letGo() {
        if (playing) winOnce(Badge.TAKE_OUT_THE_TRASH)
    }

    // --- Adding up.

    private fun report(feat: Feat, value: Int) {
        for (mission in active) {
            if (mission.mission.feat != feat || mission.done) continue
            mission.report(value)
        }
    }

    private fun count(badge: Badge, more: Int) {
        if (more <= 0) return
        val before = level(badge)
        counts[badge] = count(badge) + more
        unsaved = true
        val after = level(badge)
        if (after <= before) return
        wins += BadgeWin(badge, after)
        save()
    }

    private fun winOnce(badge: Badge) {
        if (count(badge) == 0) count(badge, 1)
    }

    private fun clearClap() {
        clapBad = 0
        clapWasps = 0
        clapGood = 0
        clapPlainKinds = 0
        clapFlowerButterfly = false
    }

    private fun missionsFor(rank: Rank): List<ActiveMission> = Mission.entries.filter { it.rank == rank }.map { ActiveMission(it) }

    // --- Saving.

    private fun save() {
        savedAt = now
        if (!unsaved) return
        unsaved = false
        prefs?.edit()?.apply {
            putInt(KEY_RANK, rank.ordinal)
            counts.forEach { (badge, count) -> putInt(KEY_BADGE + badge.name, count) }
            apply()
        }
    }
}

/** Tells [Progress] the time, the lives and the score as a round goes on. */
internal class ProgressSystem : System() {
    override fun update(context: SceneUpdateContext) {
        if (Game.phase != GamePhase.PLAYING || Game.paused) return
        Progress.tick(Tutorial.progressSeconds().toInt(), Lives.lives, Score.points)
    }
}


private const val GARDEN_SECONDS = 90
private const val THREAD_SECONDS = 30
private const val PEACE_SECONDS = 60
private const val PURIST_SECONDS = 150
private const val MARATHON_SECONDS = 300
private const val SLIPPERY_DODGES = 3
private const val COMEBACK_POINTS = 1_000
/** The order [Badge.RAINBOW] asks for. */
private val RAINBOW = listOf(InsectType.FLY, InsectType.MOSQUITO, InsectType.WASP, InsectType.LADYBUG, InsectType.BUTTERFLY)
/** The fly, the mosquito and the wasp. */
private val BAD_KINDS = InsectType.entries.count { !it.good }
private const val LAST_HALF_LIFE = 0.5f

private const val SAVE_EVERY_SECONDS = 10
private const val PROGRESS_FILE = "buzzoff_progress"
private const val KEY_RANK = "rank"
private const val KEY_TUTORIAL = "tutorial_seen"
private const val KEY_BADGE = "badge_"
