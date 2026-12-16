package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.pico.theelectricfactory.vibelab.R

/** The `AttachmentPanel` id of the player card. */
internal const val PLAYER_CARD_ID = "player_card"

/** The `AttachmentPanel` id of the player's rank by the intro's title. */
internal const val INTRO_RANK_ID = "intro_rank"

/**
 * The player card, opened by the player's rank — by the intro's title, on the HUD, on the game-over
 * panel: the rank, the three missions toward the next one, if there is one, and every badge — tapping one tells how it is
 * won and how far along it is, won or not.
 *
 * Content only — the look comes from `PanelStyle.kt`. Empty while it is closed: see [Game.cardDrawn].
 */
@Composable
internal fun PlayerCardPanel() {
    var picked by rememberSaveable { mutableStateOf(Badge.FLY_SWATTER) }
    if (!Game.cardDrawn) return
    val rank = Progress.rank
    CardPanel(
        rank = rank,
        heading = {
            CardHeading(label = tr(R.string.card_rank, rank.number.toString()), name = tr(rank.title))
            if (Game.phase == GamePhase.PLAYING) CardNote(tr(R.string.settings_paused))
        },
        sections = {
            val missions = Progress.missions
            val next = rank.next
            if (next == null) {
                CardTop(title = tr(R.string.card_top_rank), how = tr(R.string.card_top_how), width = CARD_MISSIONS_WIDTH)
            } else {
                CardSection(
                    title = tr(R.string.card_missions),
                    count = tr(R.string.card_of, missions.count { it.done }.toString(), missions.size.toString()),
                    width = CARD_MISSIONS_WIDTH,
                ) {
                    for (mission in missions) {
                        CardMission(
                            icon = mission.icon,
                            text = missionText(mission),
                            progress = mission.progress / mission.goal.toFloat(),
                            count = missionCount(mission),
                            done = mission.done,
                        )
                    }
                    CardDivider()
                    CardAim(how = tr(R.string.card_next_how), goal = tr(R.string.card_next_rank, tr(next.title)))
                }
            }
            CardSection(
                title = tr(R.string.card_badges),
                count =
                    tr(R.string.card_of, Badge.entries.count { Progress.level(it) > 0 }.toString(), Badge.entries.size.toString()),
                width = CARD_BADGES_WIDTH,
            ) {
                // Those with levels, the specials and the epic ones.
                for (row in Badge.entries.groupBy { it.special to it.epic }.values) {
                    CardBadges {
                        for (badge in row) {
                            CardBadge(
                                badge = badge,
                                level = Progress.level(badge),
                                label = tr(badge.title),
                                selected = badge == picked,
                                onClick = { picked = badge },
                            )
                        }
                    }
                }
                CardDivider()
                BadgeDetail(picked)
            }
        },
        button = { SummaryButton(text = tr(R.string.settings_done), icon = null, onClick = Game::closeCard) },
    )
}

/** What there is to tell about [badge]: for one with levels, what the next takes — or the last, once it is gold. */
@Composable
private fun BadgeDetail(badge: Badge) {
    val level = Progress.level(badge)
    if (badge.special) {
        CardBadgeDetail(
            badge = badge,
            level = level,
            name = tr(badge.title),
            levelName = if (level > 0) tr(badge.levelTitle(level)) else null,
            how = tr(badge.how),
            progress = null,
        )
        return
    }
    val aim = level.coerceAtMost(badge.goals.lastIndex)
    val goal = badge.goals[aim]
    // A player starts at rank 1, with nothing climbed yet.
    val count = if (badge == Badge.CLIMBER) Progress.rank.number else Progress.count(badge)
    CardBadgeDetail(
        badge = badge,
        level = level,
        name = tr(badge.title),
        levelName = if (level > 0) tr(badge.levelTitle(level)) else null,
        how = tr(R.string.badge_goal, tr(badge.levelTitle(aim + 1)), tr(badge.how, formatScore(goal))),
        progress =
            BadgeProgress(
                progress = count / goal.toFloat(),
                count = tr(R.string.card_of, formatScore(count), formatScore(goal)),
                done = count >= goal,
            ),
    )
}

/** The player's rank floating by the intro's title. Content only — the look is `FloatingRankSign`. */
@Composable
internal fun IntroRankButton() {
    val rank = Progress.rank
    FloatingRankSign(rank, name = tr(rank.title), contentDescription = tr(R.string.card_open), onClick = Game::openCard)
}
