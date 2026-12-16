package com.pico.theelectricfactory.vibelab.content

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.R

/*
 * What the player's progress is called: the ranks' names, the missions' texts and the badges'. The
 * rules are in `Progress.kt`.
 */

internal val Rank.title: Int
    @StringRes
    get() =
        when (this) {
            Rank.ROOKIE_SWATTER -> R.string.rank_rookie_swatter
            Rank.GENTLE_HANDS -> R.string.rank_gentle_hands
            Rank.GADGET_PRO -> R.string.rank_gadget_pro
            Rank.STING_DODGER -> R.string.rank_sting_dodger
            Rank.COMBO_CLAPPER -> R.string.rank_combo_clapper
            Rank.SWARM_BREAKER -> R.string.rank_swarm_breaker
            Rank.WASP_HUNTER -> R.string.rank_wasp_hunter
            Rank.UNTOUCHABLE -> R.string.rank_untouchable
            Rank.EXTERMINATOR -> R.string.rank_exterminator
            Rank.BUG_LEGEND -> R.string.rank_bug_legend
        }

/** What the mission asks for, with room for its goal. */
private val Mission.text: Int
    @StringRes
    get() =
        when (feat) {
            Feat.FLIES -> R.string.goal_flies
            Feat.MOSQUITOES -> R.string.goal_mosquitoes
            Feat.WASPS -> R.string.goal_wasps
            Feat.WASPS_ATTACKING -> R.string.goal_wasps_attacking
            Feat.WASPS_IN_A_CLAP -> R.string.goal_wasps_clap
            Feat.BAD_BUGS -> R.string.goal_bad_bugs
            Feat.SLOWED -> R.string.goal_slowed
            Feat.HONEYED -> R.string.goal_honey
            Feat.BAD_IN_A_ROW -> R.string.goal_gentle_row
            Feat.POWER_UPS -> R.string.goal_power_ups
            Feat.POWER_UP_KINDS -> R.string.goal_power_up_kinds
            Feat.DODGES -> R.string.goal_dodges
            Feat.COMBO -> R.string.goal_combo
            Feat.COMBOS_X3 -> R.string.goal_combos_x3
            Feat.COMBO_POINTS -> R.string.goal_combo_points
            Feat.CLAP -> R.string.goal_clap
            Feat.CLAPS_OF_TWO -> R.string.goal_claps_two
            Feat.SURVIVED -> R.string.goal_survive
            Feat.STING_FREE -> R.string.goal_sting_free
            Feat.GENTLE -> R.string.goal_gentle_time
            Feat.FLAWLESS -> R.string.goal_flawless
            Feat.SCORE -> R.string.goal_score
        }

/** [amount] of what the feat counts, as it reads: "1:30" for times, "2,000" for the rest. */
private fun Feat.written(amount: Int): String =
    when (this) {
        Feat.SURVIVED,
        Feat.STING_FREE,
        Feat.GENTLE,
        Feat.FLAWLESS -> formatMinutes(amount)
        else -> formatScore(amount)
    }

/** "Squash 15 flies": the mission's text, with the goal it has now. */
@Composable
internal fun missionText(mission: ActiveMission): String {
    val feat = mission.mission.feat
    return tr(mission.mission.text, feat.written(mission.goal))
}

/** "7 / 15". A score below zero is no progress. */
@Composable
internal fun missionCount(mission: ActiveMission): String {
    val feat = mission.mission.feat
    return tr(R.string.card_of, feat.written(mission.progress.coerceAtLeast(0)), feat.written(mission.goal))
}

internal val Badge.title: Int
    @StringRes
    get() =
        when (this) {
            Badge.FLY_SWATTER -> R.string.badge_fly_swatter
            Badge.MOSQUITO_HUNTER -> R.string.badge_mosquito_hunter
            Badge.WASP_SLAYER -> R.string.badge_wasp_slayer
            Badge.CANT_TOUCH_ME -> R.string.badge_cant_touch_me
            Badge.GADGET_COLLECTOR -> R.string.badge_gadget_collector
            Badge.GARDEN_FRIEND -> R.string.badge_zen_gardener
            Badge.RECORD_BREAKER -> R.string.badge_record_breaker
            Badge.CLIMBER -> R.string.badge_climber
            Badge.FIRST_CLAP -> R.string.badge_first_clap
            Badge.TAKE_OUT_THE_TRASH -> R.string.badge_take_out_the_trash
            Badge.FULL_SET -> R.string.badge_full_set
            Badge.FLOWER_CRASHER -> R.string.badge_flower_crasher
            Badge.FULL_TOOLBOX -> R.string.badge_full_toolbox
            Badge.RAINBOW -> R.string.badge_rainbow
            Badge.BULLET_TIME -> R.string.badge_bullet_time
            Badge.PURIST -> R.string.badge_purist
            Badge.SLIPPERY -> R.string.badge_slippery
            Badge.MARATHON -> R.string.badge_marathon
            Badge.COMEBACK -> R.string.badge_comeback
            Badge.FULL_HOUSE -> R.string.badge_full_house
            Badge.HANGING_BY_A_THREAD -> R.string.badge_hanging_by_a_thread
            Badge.COLLATERAL_DAMAGE -> R.string.badge_collateral_damage
            Badge.PEACE_AND_LOVE -> R.string.badge_peace_and_love
            Badge.PERFECT_ZERO -> R.string.badge_perfect_zero
        }

/** How the badge is won; for those with levels, with room for the goal. */
internal val Badge.how: Int
    @StringRes
    get() =
        when (this) {
            Badge.FLY_SWATTER -> R.string.goal_flies
            Badge.MOSQUITO_HUNTER -> R.string.goal_mosquitoes
            Badge.WASP_SLAYER -> R.string.goal_wasps
            Badge.CANT_TOUCH_ME -> R.string.goal_dodges
            Badge.GADGET_COLLECTOR -> R.string.goal_power_ups
            Badge.GARDEN_FRIEND -> R.string.badge_zen_gardener_how
            Badge.RECORD_BREAKER -> R.string.badge_record_breaker_how
            Badge.CLIMBER -> R.string.badge_climber_how
            Badge.FIRST_CLAP -> R.string.badge_first_clap_how
            Badge.TAKE_OUT_THE_TRASH -> R.string.badge_take_out_the_trash_how
            Badge.FULL_SET -> R.string.badge_full_set_how
            Badge.FLOWER_CRASHER -> R.string.badge_flower_crasher_how
            Badge.FULL_TOOLBOX -> R.string.badge_full_toolbox_how
            Badge.RAINBOW -> R.string.badge_rainbow_how
            Badge.BULLET_TIME -> R.string.badge_bullet_time_how
            Badge.PURIST -> R.string.badge_purist_how
            Badge.SLIPPERY -> R.string.badge_slippery_how
            Badge.MARATHON -> R.string.badge_marathon_how
            Badge.COMEBACK -> R.string.badge_comeback_how
            Badge.FULL_HOUSE -> R.string.badge_full_house_how
            Badge.HANGING_BY_A_THREAD -> R.string.badge_hanging_by_a_thread_how
            Badge.COLLATERAL_DAMAGE -> R.string.badge_collateral_damage_how
            Badge.PEACE_AND_LOVE -> R.string.badge_peace_and_love_how
            Badge.PERFECT_ZERO -> R.string.badge_perfect_zero_how
        }

/** What goes by a badge's name once won: "BRONZE", "SILVER" or "GOLD" for its [level], "SPECIAL" or "EPIC". */
@StringRes
internal fun Badge.levelTitle(level: Int): Int =
    when {
        epic -> R.string.badge_epic
        special -> R.string.badge_special
        level == 1 -> R.string.level_bronze
        level == 2 -> R.string.level_silver
        else -> R.string.level_gold
    }
