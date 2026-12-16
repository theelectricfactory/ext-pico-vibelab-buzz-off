package com.pico.theelectricfactory.vibelab.content

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.SliderDefaults
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.haptic.controllerHapticFeedback
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.layout.offset
import com.pico.spatial.ui.foundation.layout.zOffset
import com.pico.theelectricfactory.vibelab.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The single place the panels' look is defined: the tokens and building blocks every panel reads.
 * Change a value or a modifier chain in this file and every panel in the app follows — that is the
 * point. Panel files hold content and nothing else.
 */

// ---------------------------------------------------------------------------------------------
// Tokens
// ---------------------------------------------------------------------------------------------

internal val FLOATING_CARD_Z_OFFSET = 16.dp

/**
 * The floating points badges: each species scores in its own colour
 * — the top of the badge's gradient is white, the bottom this colour, and it glows in it too. The
 * traps (butterfly, ladybug) cost points and share a soft red, calmer than the threat red.
 */
internal fun pointsColor(type: InsectType): Color =
    when (type) {
        InsectType.FLY -> Color(0xFF5FC4FF)
        InsectType.MOSQUITO -> Color(0xFFFF5C9E)
        InsectType.WASP -> Color(0xFFFFB21A)
        InsectType.BUTTERFLY,
        InsectType.LADYBUG -> POINTS_LOSS_COLOR
    }

internal val POINTS_LOSS_COLOR = Color(0xFFE14F4F)

/** The badge's chunky outline, and the colour of its drop shadow. */
internal val POINTS_OUTLINE_COLOR = Color(0xFF1E1638)

/** The display face — points badges, titles, numbers: Lilita One. */
internal val DISPLAY_FONT = FontFamily(Font(R.font.lilita_one))

/**
 * The display face for words — titles, callouts, the bubbles' calls — in [language]: Lilita One, or
 * for Chinese ZCOOL KuaiLe, as round and playful. Numbers stay in [DISPLAY_FONT] whatever the
 * language. Both Chinese fonts are cut down to the characters the strings use.
 */
internal fun wordsFont(language: AppLanguage = Settings.language): FontFamily =
    if (language == AppLanguage.CHINESE) CJK_DISPLAY_FONT else DISPLAY_FONT

private val CJK_DISPLAY_FONT = FontFamily(Font(R.font.zcool_kuaile_subset))

/**
 * Size of the badge's number, the same for every insect. Set as a font size, not by scaling the
 * panel, so the text is drawn sharp at that size instead of a small bitmap stretched up.
 */
internal val POINTS_TEXT_SIZE = 60.sp

/** The outline's stroke width, as a fraction of the font size; half of it falls outside the glyphs. */
private const val POINTS_OUTLINE_WIDTH = 0.2f
/** The hard drop shadow under the outline: its offset down, as a fraction of the font size. */
private const val POINTS_DROP_OFFSET = 6f / 96f
private const val POINTS_DROP_ALPHA = 0.35f
/** The soft glow in the species colour: its blur, as a fraction of the font size. */
private const val POINTS_GLOW_BLUR = 32f / 96f
private const val POINTS_GLOW_ALPHA = 0.6f

// ---------------------------------------------------------------------------------------------
// Word callouts
// ---------------------------------------------------------------------------------------------

/**
 * The word callouts' looks: a gradient
 * fill, top to bottom, inside a chunky outline that also casts a hard drop below. The happy words
 * share an indigo outline, the painful ones a deep red.
 */
internal enum class CalloutLook(val top: Color, val bottom: Color, val outline: Color) {
    /** SPLAT!, NICE! */
    GOLD(Color(0xFFFFE15C), Color(0xFFFFB84A), Color(0xFF2A1580)),
    /** SMACK! */
    PINK(Color(0xFFFFAAD8), Color(0xFFFF80C0), Color(0xFF2A1580)),
    /** POW! */
    CYAN(Color(0xFF9BF4F4), Color(0xFF8CD2F8), Color(0xFF2A1580)),
    /** OUCH!, ITCHY! */
    HURT(Color(0xFFFFA0A8), Color(0xFFFF6E7A), Color(0xFF5A0014)),
    /** BZZT! */
    ERROR(Color(0xFFFFE38A), Color(0xFFFFBA55), Color(0xFF5A0014)),
}

/**
 * A word callout: [word] big in [look], and under it, if given, a smaller [tag] in the same look —
 * a combo's "x3". Set as font sizes, like the points badges, so it is drawn sharp.
 */
@Composable
internal fun WordCallout(word: String, look: CalloutLook, tag: String? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CalloutText(word, look, CALLOUT_TEXT_SIZE, wordsFont())
        if (tag != null) CalloutText(tag, look, CALLOUT_TAG_SIZE, DISPLAY_FONT)
    }
}

@Composable
private fun CalloutText(text: String, look: CalloutLook, size: TextUnit, font: FontFamily) {
    val density = LocalDensity.current
    val sizePx = with(density) { size.toPx() }
    val fill = TextStyle(fontFamily = font, fontSize = size)
    val outline =
        fill.copy(color = look.outline, drawStyle = Stroke(width = sizePx * CALLOUT_OUTLINE_WIDTH, join = StrokeJoin.Round))
    // The outline and the drop reach past the text's own bounds; leave them room so the panel does not clip them.
    val margin = with(density) { (sizePx * (CALLOUT_OUTLINE_WIDTH / 2f + CALLOUT_DROP_OFFSET)).toDp() }
    Box(modifier = Modifier.padding(margin)) {
        // The drop: the outlined word again, a little lower, solid.
        BasicText(
            text = text,
            style = outline.copy(shadow = Shadow(look.outline, Offset(0f, sizePx * CALLOUT_DROP_OFFSET), 0f)),
        )
        BasicText(text = text, style = fill.copy(brush = Brush.verticalGradient(listOf(look.top, look.bottom))))
    }
}

/**
 * The word's size, and the combo tag's under it: well over the points badges', since a callout must
 * read at a glance from a squash a meter or two away.
 */
private val CALLOUT_TEXT_SIZE = 90.sp
private val CALLOUT_TAG_SIZE = 60.sp
/** The outline's width and the drop's offset down, as fractions of the font size. */
private const val CALLOUT_OUTLINE_WIDTH = 0.16f
private const val CALLOUT_DROP_OFFSET = 0.09f

// ---------------------------------------------------------------------------------------------
// Building blocks
// ---------------------------------------------------------------------------------------------

/**
 * A floating points badge ("+10", "−50") for an insect of [type], with no surface behind it: three
 * copies of the text stacked — the outline glowing in [pointsColor], the outline again with a hard
 * drop shadow, and the fill, a white-to-[pointsColor] gradient. `PointsPopup.kt` gives it its number
 * and its motion.
 *
 * Drawn with `BasicText`: SpatialUI's `Text` lays a colour over the style, which would replace the
 * gradient brush.
 */
@Composable
internal fun PointsBadge(text: String, type: InsectType) {
    val color = pointsColor(type)
    val size = POINTS_TEXT_SIZE
    val density = LocalDensity.current
    val sizePx = with(density) { size.toPx() }
    val fill = TextStyle(fontFamily = DISPLAY_FONT, fontSize = size)
    val outline =
        fill.copy(
            color = POINTS_OUTLINE_COLOR,
            drawStyle = Stroke(width = sizePx * POINTS_OUTLINE_WIDTH, join = StrokeJoin.Round),
        )
    // The outline and glow reach past the text's own bounds; leave them room so the panel does not clip them.
    val margin = with(density) { (sizePx * (POINTS_OUTLINE_WIDTH / 2f + POINTS_GLOW_BLUR)).toDp() }
    Box(modifier = Modifier.padding(margin)) {
        BasicText(
            text = text,
            style =
                outline.copy(
                    shadow = Shadow(color.copy(alpha = POINTS_GLOW_ALPHA), Offset.Zero, sizePx * POINTS_GLOW_BLUR)
                ),
        )
        BasicText(
            text = text,
            style =
                outline.copy(
                    shadow =
                        Shadow(
                            POINTS_OUTLINE_COLOR.copy(alpha = POINTS_DROP_ALPHA),
                            Offset(0f, sizePx * POINTS_DROP_OFFSET),
                            0f,
                        )
                ),
        )
        BasicText(text = text, style = fill.copy(brush = Brush.verticalGradient(listOf(Color.White, color))))
    }
}

// ---------------------------------------------------------------------------------------------
// Start prompt (intro)
// ---------------------------------------------------------------------------------------------

/*
 * The intro's speech bubble: the summary's grape surface as a pill, the clap glyph on a gold
 * badge, "Clap it!" in the score gradient over a one-line hint, and a tail pointing down at the fly
 * it hovers over. Like the other panels, its content floats
 * [SUMMARY_LAYER_Z] in front of the surface.
 *
 * Every size is the design's, in px, through [ppx] / [psp].
 */

/**
 * Design px to dp for the start prompt. It hovers over the intro fly, about as far away as the HUD,
 * so it shares the HUD's scale. Change this one number to grow or shrink the bubble.
 */
private const val PROMPT_SCALE = 0.3f

private fun ppx(px: Float): Dp = (px * PROMPT_SCALE).dp
private fun psp(px: Float): TextUnit = (px * PROMPT_SCALE).sp

/**
 * The prompt bubble — the intro's "Clap it!", a power-up's "Power Up!": [title] big in the score
 * gradient, [hint] under it, and [icon] on the gold badge beside them. [size] scales the whole bubble,
 * for one that hovers further away than the intro fly.
 */
@Composable
internal fun StartPrompt(title: String, hint: String, @DrawableRes icon: Int = R.drawable.ic_clap, size: Float = 1f) {
    fun px(v: Float): Dp = ppx(v * size)
    val shape = RoundedCornerShape(px(56f))
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier =
                Modifier.clip(shape)
                    .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                    .border(px(3f), LILAC.copy(alpha = 0.45f), shape)
                    .padding(start = px(48f), end = px(72f), top = px(44f), bottom = px(44f)),
            horizontalArrangement = Arrangement.spacedBy(px(28f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PromptBadge(icon, size)
            Column(
                modifier = Modifier.offset(z = SUMMARY_LAYER_Z),
                verticalArrangement = Arrangement.spacedBy(px(2f)),
            ) {
                ScoreNumber(title, fontSize = psp(76f * size), drop = px(4f), glow = px(24f), font = wordsFont())
                Text(text = hint, style = textStyle(psp(25f * size), FontWeight.Medium), color = LILAC_TEXT)
            }
        }
        // The tail, pointing down at the fly or the power-up.
        Image(
            painter = painterResource(R.drawable.bubble_tail),
            contentDescription = null,
            modifier = Modifier.size(px(64f), px(36f)),
        )
    }
}

/**
 * A power-up's bubble: [StartPrompt] with the lightning bolt, drawn [POWER_UP_PROMPT_SIZE] times
 * larger, since a power-up can turn up as far as 2 m away.
 */
@Composable
internal fun PowerUpBubble(title: String, hint: String) {
    StartPrompt(title, hint, icon = R.drawable.ic_bolt, size = POWER_UP_PROMPT_SIZE)
}

private const val POWER_UP_PROMPT_SIZE = 2f

/**
 * The bubble under the HUD's insignia: [title] and [hint] as in the [StartPrompt], with no glyph, and the
 * tail on its top edge, near the start, pointing up at it.
 */
@Composable
internal fun RankBubble(title: String, hint: String) {
    fun px(v: Float): Dp = ppx(v * RANK_BUBBLE_SIZE)
    val shape = RoundedCornerShape(px(48f))
    Column {
        Image(
            painter = painterResource(R.drawable.bubble_tail),
            contentDescription = null,
            colorFilter = ColorFilter.tint(GRAPE_TOP),
            modifier = Modifier.padding(start = px(64f)).size(px(64f), px(36f)).rotate(180f),
        )
        Column(
            modifier =
                Modifier.clip(shape)
                    .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                    .border(px(3f), LILAC.copy(alpha = 0.45f), shape)
                    .padding(horizontal = px(56f), vertical = px(36f)),
            verticalArrangement = Arrangement.spacedBy(px(4f)),
        ) {
            ScoreNumber(title, fontSize = psp(62f * RANK_BUBBLE_SIZE), drop = px(4f), glow = px(24f), font = wordsFont())
            Text(text = hint, style = textStyle(psp(32f * RANK_BUBBLE_SIZE), FontWeight.Medium), color = LILAC_TEXT)
        }
    }
}

private const val RANK_BUBBLE_SIZE = 2f

/** The prompt's glyph on a round gold badge standing on a darker lip, like [SummaryButton]. */
@Composable
private fun PromptBadge(@DrawableRes icon: Int, size: Float) {
    fun px(v: Float): Dp = ppx(v * size)
    val lip = px(6f)
    Box(modifier = Modifier.offset(z = SUMMARY_LAYER_Z)) {
        Box(modifier = Modifier.matchParentSize().padding(top = lip).clip(CircleShape).background(BUTTON_LIP))
        Box(
            modifier =
                Modifier.padding(bottom = lip)
                    .size(px(120f))
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(SCORE_SUN, SCORE_FLAME))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(px(76f)),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// HUD
// ---------------------------------------------------------------------------------------------

/*
 * The HUD: a grape pill, the summary's surface, holding three cells side by side — the play time,
 * the score and the lives — split by faint vertical hairlines. The score cell stands out: brighter,
 * with a gold-to-rose edge, and its number in gold over rose on a violet drop. The time and the
 * lives sit straight on the pill, with no card of their own. On the last life the pill's edge turns
 * red. Like the summary, the cells float [SUMMARY_LAYER_Z] in front of the surface and their
 * content a further [SUMMARY_INNER_Z] off the cell.
 *
 * Every size is in design px, through [hpx] / [hsp].
 */

/**
 * Design px to dp for the HUD. It stays 1 m from the head, so it is drawn small. Change this one
 * number to grow or shrink the whole HUD.
 */
private const val HUD_SCALE = 0.46f

private fun hpx(px: Float): Dp = (px * HUD_SCALE).dp
private fun hsp(px: Float): TextUnit = (px * HUD_SCALE).sp

private val LIFE_ROSE = Color(0xFFFF4F6D)
private val DANGER_RED = Color(0xFFFF3D4F)
private const val HEART_LOST_ALPHA = 0.18f

/** The HUD score's colours: its edge runs gold to rose, its number gold to coral on a violet drop. */
private val HUD_SCORE_ROSE = Color(0xFFFF6FA0)
private val HUD_SCORE_TOP = Color(0xFFFFCC4D)
private val HUD_SCORE_BOTTOM = Color(0xFFF79C8C)
private val HUD_SCORE_DROP = Color(0xFF6A45D8)

/** Every HUD cell is this tall, so the three line up — bar the score, which stacks two lines. */
private val HUD_CELL_HEIGHT = hpx(136f)
private val HUD_SCORE_CELL_HEIGHT = hpx(176f)

/**
 * The HUD: play [time] with a timer glyph, the [score], [maxLives] hearts filled to [lives] — by
 * halves, since a mosquito stings for half a life — and round settings, restart and leave buttons at
 * the end. The player's [rank] hangs off the start, bigger than the pill; tapping it opens their card, and it
 * beats while [rankBeats]. Each is named by its label for accessibility.
 * `Hud.kt` gives it its numbers, its actions and its motion.
 */
@Composable
internal fun HudBar(
    lives: Float,
    maxLives: Int,
    score: String,
    time: String,
    scoreLabel: String,
    rank: Rank,
    rankLabel: String,
    rankBeats: Boolean,
    settingsLabel: String,
    restartLabel: String,
    leaveLabel: String,
    onRank: () -> Unit,
    onSettings: () -> Unit,
    onRestart: () -> Unit,
    onLeave: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val lastLife = lives in 0.01f..1f
    Box(modifier = Modifier.padding(HUD_SHIELD * SIGN_ROOM)) {
        Row(
            modifier =
                // The pill comes out from behind the shield's middle, which hides its end.
                Modifier.padding(start = HUD_SHIELD * (INSIGNIA_WIDTH / 2f), top = HUD_SHIELD * INSIGNIA_MIDDLE - HUD_HEIGHT / 2)
                    .height(HUD_HEIGHT)
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                    .border(
                        width = if (lastLife) hpx(5f) else hpx(4f),
                        color = if (lastLife) DANGER_RED.copy(alpha = 0.9f) else LILAC.copy(alpha = 0.55f),
                        shape = shape,
                    )
                    .padding(start = wingReach(rank, HUD_SHIELD), end = hpx(20f)),
            horizontalArrangement = Arrangement.spacedBy(hpx(24f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HudCell(contentPadding = hpx(28f), endPadding = hpx(40f), fill = null) {
                Icon(
                    painter = painterResource(R.drawable.ic_timer),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(hpx(52f)),
                )
                SteadyNumber(time, fontSize = hsp(64f), color = Color.White)
            }
            HudDivider()
            HudCell(
                contentPadding = hpx(44f),
                fill = 0.04f,
                edge = Brush.linearGradient(listOf(SCORE_SUN, HUD_SCORE_ROSE)),
                edgeWidth = hpx(5f),
                height = HUD_SCORE_CELL_HEIGHT,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = scoreLabel, style = textStyle(hsp(26f), FontWeight.SemiBold, hsp(3.12f)), color = LILAC_TEXT)
                    HudScoreNumber(score)
                }
            }
            HudDivider()
            HudCell(contentPadding = hpx(36f), fill = null, spacing = hpx(16f)) {
                for (i in 0 until maxLives) Heart(fill = (lives - i).coerceIn(0f, 1f))
            }
            HudDivider()
            HudCell(contentPadding = hpx(24f), endPadding = hpx(36f), fill = null, spacing = HUD_BUTTON_SPACING) {
                HudIconButton(R.drawable.ic_settings, contentDescription = settingsLabel, onClick = onSettings)
                HudIconButton(R.drawable.ic_replay, contentDescription = restartLabel, onClick = onRestart)
                HudIconButton(R.drawable.ic_leave, contentDescription = leaveLabel, onClick = onLeave)
            }
        }
        RankSign(rank, HUD_SHIELD, contentDescription = rankLabel, beats = rankBeats, onClick = onRank)
    }
}

/**
 * A round HUD button: a faint disc with a lilac glyph. Tapping it follows the [PanelCard] recipe —
 * hover highlight, press glow and controller rumble — on its own small surface.
 */
@Composable
private fun HudIconButton(@DrawableRes icon: Int, contentDescription: String, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier =
            Modifier.size(HUD_BUTTON_SIZE)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(hpx(3f), LILAC.copy(alpha = 0.4f), CircleShape)
                .spatialHoverEffect()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = { GameAudio.uiClick(); onClick() },
                )
                .controllerHapticFeedback(interactionSource = interactionSource),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = LILAC,
            modifier = Modifier.offset(z = SUMMARY_INNER_Z).size(HUD_BUTTON_ICON),
        )
    }
}

/** The pill's height, and the shield's at its start: taller, so it covers the pill from over its top to under its bottom. */
private val HUD_HEIGHT = hpx(216f)
private val HUD_SHIELD = hpx(310f)

/** The HUD buttons' size, their glyph's, and the gap between them: big enough to aim at with a ray or a glance. */
private val HUD_BUTTON_SIZE = hpx(124f)
private val HUD_BUTTON_ICON = hpx(60f)
private val HUD_BUTTON_SPACING = hpx(24f)

/**
 * One HUD cell: a rounded card of [fill] white — or no card at all when [fill] is null — with an
 * [edge] when it has one, floating off the pill, its [content] in a row floating off the card.
 */
@Composable
private fun HudCell(
    contentPadding: Dp,
    endPadding: Dp = contentPadding,
    fill: Float? = 0.06f,
    edge: Brush? = null,
    edgeWidth: Dp = hpx(3f),
    height: Dp = HUD_CELL_HEIGHT,
    spacing: Dp = hpx(20f),
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(hpx(36f))
    Row(
        modifier =
            Modifier.offset(z = SUMMARY_LAYER_Z)
                .height(height)
                // Shaped, not clipped: a lost heart breaking away must not be cut off at the edge.
                .then(if (fill != null) Modifier.background(Color.White.copy(alpha = fill), shape) else Modifier)
                .then(if (edge != null) Modifier.border(edgeWidth, edge, shape) else Modifier)
                .padding(start = contentPadding, end = endPadding),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.offset(z = SUMMARY_INNER_Z),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * The HUD's score: gold fading to coral, standing on a hard violet drop — two copies stacked, the
 * drop one nudged down. Always as wide as [HUD_SCORE_WIDEST], drawn invisibly underneath, so the
 * HUD keeps its size as the score grows, shrinks or goes negative.
 */
@Composable
private fun HudScoreNumber(value: String) {
    val style = TextStyle(fontFamily = DISPLAY_FONT, fontSize = hsp(88f), lineHeight = hsp(96f))
    Box(contentAlignment = Alignment.Center) {
        BasicText(text = HUD_SCORE_WIDEST, style = style, modifier = Modifier.alpha(0f).padding(top = hpx(8f)))
        BasicText(text = value, style = style.copy(color = HUD_SCORE_DROP), modifier = Modifier.padding(top = hpx(8f)))
        BasicText(text = value, style = style.copy(brush = Brush.verticalGradient(listOf(HUD_SCORE_TOP, HUD_SCORE_BOTTOM))))
    }
}

/**
 * A number that changes as the player looks at it — a clock, a count — with every digit as wide as the
 * widest one, so what is around it stays still: in [DISPLAY_FONT] a 1 is much narrower than an 8.
 */
@Composable
private fun SteadyNumber(value: String, fontSize: TextUnit, color: Color) {
    val style = TextStyle(fontFamily = DISPLAY_FONT, fontSize = fontSize)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val digit = remember(measurer, density, fontSize) {
        with(density) { ('0'..'9').maxOf { measurer.measure(it.toString(), style, density = density).size.width }.toDp() }
    }
    Row(modifier = Modifier.clearAndSetSemantics { contentDescription = value }) {
        for (char in value) {
            Box(modifier = if (char.isDigit()) Modifier.width(digit) else Modifier, contentAlignment = Alignment.Center) {
                Text(text = char.toString(), style = style, color = color, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** The widest score the HUD makes room for: four digits, negative. */
private const val HUD_SCORE_WIDEST = "-8,888"

/** The faint vertical hairline between two HUD cells. */
@Composable
private fun HudDivider() {
    Box(modifier = Modifier.width(hpx(3f)).height(hpx(72f)).background(Color.White.copy(alpha = 0.15f)))
}

/**
 * One life: an empty heart — the same glyph, faint — with the full one drawn over it, clipped to
 * [fill] of its width from the left, so half a life shows as half a heart. The full heart carries
 * a little white shine.
 *
 * When [fill] drops, the piece that was lost breaks away: see [LostHeartPiece].
 */
@Composable
private fun Heart(fill: Float) {
    val size = hpx(56f)
    var shown by remember { mutableFloatStateOf(fill) }
    var nextId by remember { mutableIntStateOf(0) }
    val lost = remember { mutableStateListOf<LostPiece>() }
    LaunchedEffect(fill) {
        if (fill < shown) lost += LostPiece(nextId++, from = fill, to = shown)
        shown = fill
    }
    Box(modifier = Modifier.size(size)) {
        Icon(
            painter = painterResource(R.drawable.ic_heart),
            contentDescription = null,
            tint = Color.White.copy(alpha = HEART_LOST_ALPHA),
            modifier = Modifier.matchParentSize(),
        )
        Box(
            modifier =
                Modifier.matchParentSize().drawWithContent {
                    clipRect(right = this.size.width * fill) { this@drawWithContent.drawContent() }
                }
        ) {
            FullHeart()
        }
        for (piece in lost) {
            key(piece.id) { LostHeartPiece(piece, onGone = { lost.remove(piece) }) }
        }
    }
}

/** The red heart and its shine, filling its parent. */
@Composable
private fun BoxScope.FullHeart() {
    Icon(
        painter = painterResource(R.drawable.ic_heart),
        contentDescription = null,
        tint = LIFE_ROSE,
        modifier = Modifier.matchParentSize(),
    )
    Box(
        modifier =
            Modifier.padding(start = hpx(14.5f), top = hpx(8.4f))
                .size(hpx(12f), hpx(9f))
                .rotate(-30f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.7f))
    )
}

/** The part of a heart a sting took: from [from] to [to] of its width, left to right. */
private class LostPiece(val id: Int, val from: Float, val to: Float)

/**
 * The lost [piece] of a heart breaking away, over [HEART_LOSS_MS]: it pops — swells to
 * [HEART_LOSS_POP] — then comes off the panel toward the user, [HEART_LOSS_LIFT] in depth while
 * rising [HEART_LOSS_RISE], shrinking and fading to nothing. The faint empty heart stays behind.
 * [onGone] runs when it has vanished.
 */
@Composable
private fun BoxScope.LostHeartPiece(piece: LostPiece, onGone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(HEART_LOSS_MS, easing = LinearEasing))
        onGone()
    }
    val density = LocalDensity.current
    val lift = with(density) { HEART_LOSS_LIFT.toPx() }
    val rise = with(density) { HEART_LOSS_RISE.toPx() }
    Box(
        modifier =
            Modifier.matchParentSize()
                .zOffset { lift * easeOut(breakAway(progress.value)) }
                .graphicsLayer {
                    val p = progress.value
                    val away = breakAway(p)
                    val scale =
                        if (p < HEART_POP_SHARE) 1f + (HEART_LOSS_POP - 1f) * easeOut(p / HEART_POP_SHARE)
                        else HEART_LOSS_POP - (HEART_LOSS_POP - HEART_LOSS_END_SCALE) * away
                    scaleX = scale
                    scaleY = scale
                    translationY = -rise * easeOut(away)
                    alpha = 1f - away * away
                }
                .drawWithContent {
                    clipRect(left = size.width * piece.from, right = size.width * piece.to) {
                        this@drawWithContent.drawContent()
                    }
                }
    ) {
        FullHeart()
    }
}

/** How far into breaking away the piece is, 0 to 1, after its pop: [p] is its whole life, 0 to 1. */
private fun breakAway(p: Float): Float = ((p - HEART_POP_SHARE) / (1f - HEART_POP_SHARE)).coerceIn(0f, 1f)

private fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t)

/** A lost heart's whole break-away, in milliseconds, and the share of it spent popping. */
private const val HEART_LOSS_MS = 650
private const val HEART_POP_SHARE = 0.25f
/** How big it pops (the design's 1.3), and the size it fades out at. */
private const val HEART_LOSS_POP = 1.3f
private const val HEART_LOSS_END_SCALE = 0.8f
/** How far it comes off the panel toward the user, and how far it rises. */
private val HEART_LOSS_LIFT = 48.dp
private val HEART_LOSS_RISE = hpx(60f)

// ---------------------------------------------------------------------------------------------
// Missions over the HUD
// ---------------------------------------------------------------------------------------------

/*
 * The round's missions, standing on the HUD and drawn in its px: a [MissionList] to read, then a row of
 * [MissionChips]. Both inside a [MissionBoardRoom] that never changes size, so a chip can grow without
 * the panel being laid out anew at every step, with the HUD's pill right under it.
 */

/** A mission's picture: its [art], with a small [tag] on it — or, with no art, the tag alone and big: "x3". */
internal class MissionIcon(@DrawableRes val art: Int?, val tag: String? = null)

/**
 * The room the missions are drawn in: they stand on its lower edge, centred on the HUD's pill — not on the
 * whole HUD, whose start is the rank's shield.
 */
@Composable
internal fun MissionBoardRoom(content: @Composable () -> Unit) {
    val shift = HUD_SHIELD * (INSIGNIA_WIDTH / 2f)
    Box(modifier = Modifier.size(hpx(1560f) + shift, hpx(500f)).padding(start = shift), contentAlignment = Alignment.BottomCenter) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(hpx(26f))) { content() }
    }
}

/** The missions written out, one under the other, under a small caps [title]. Only to be read: not tappable. */
@Composable
internal fun MissionList(title: String, rows: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(hpx(48f))
    Column(
        modifier =
            Modifier.width(hpx(1080f))
                .clip(shape)
                .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                .border(hpx(4f), LILAC.copy(alpha = 0.55f), shape)
                .padding(start = hpx(44f), end = hpx(44f), top = hpx(30f), bottom = hpx(34f)),
        verticalArrangement = Arrangement.spacedBy(hpx(20f)),
    ) {
        Text(text = title, style = textStyle(hsp(30f), FontWeight.SemiBold, hsp(3.12f)), color = LILAC)
        rows()
    }
}

/** A mission in the [MissionList]: its [icon], its [text], and at the end its [count] — and a tick once [done], which pops it. */
@Composable
internal fun MissionRow(icon: MissionIcon, text: String, count: String, progress: Float, done: Boolean) {
    val pop = remember { Animatable(1f) }
    var was by remember { mutableStateOf(done) }
    LaunchedEffect(done) {
        val before = was
        was = done
        if (done && !before) {
            pop.animateTo(ROW_POP_SCALE, tween(ROW_POP_MS))
            pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 300f))
        }
    }
    Row(
        modifier =
            Modifier.graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            },
        horizontalArrangement = Arrangement.spacedBy(hpx(26f)), verticalAlignment = Alignment.CenterVertically) {
        MissionPicture(icon, hpx(84f))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(hpx(12f))) {
            Row(horizontalArrangement = Arrangement.spacedBy(hpx(20f)), verticalAlignment = Alignment.CenterVertically) {
                Text(text = text, style = textStyle(hsp(40f), FontWeight.SemiBold), color = Color.White, modifier = Modifier.weight(1f))
                MissionCount(count, done)
            }
            Box(modifier = Modifier.fillMaxWidth().height(hpx(10f)).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                Box(
                    modifier =
                        Modifier.fillMaxWidth(progress.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(if (done) SolidColor(GO_LIME) else Brush.horizontalGradient(listOf(SCORE_SUN, SCORE_FLAME)))
                )
            }
        }
    }
}

/** How much a mission's row grows as it is ticked, and how fast. */
private const val ROW_POP_SCALE = 1.06f
private const val ROW_POP_MS = 120

/** Makes a mission's chip tappable: the hover and press glow follow its rounded corners. */
@Composable
private fun Modifier.missionTap(onTap: () -> Unit): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return spatialHoverEffect()
        .clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            role = Role.Button,
            onClick = { GameAudio.uiClick(); onTap() },
        )
        .controllerHapticFeedback(interactionSource = interactionSource)
}

/**
 * A pill over the [MissionChips], in the score gradient, with something to do about them: [text]. It springs
 * in, and follows the [SummaryButton]'s recipe in the HUD's px.
 */
@Composable
internal fun MissionsEndButton(text: String, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val size = remember { Animatable(0f) }
    LaunchedEffect(Unit) { size.animateTo(1f, spring(CHIP_BOUNCE, CHIP_STIFFNESS)) }
    Box(
        modifier =
            Modifier.graphicsLayer {
                    scaleX = size.value
                    scaleY = size.value
                }
                .height(hpx(112f))
                .clip(RoundedCornerShape(50))
                .background(Brush.verticalGradient(listOf(SCORE_SUN, SCORE_FLAME)))
                .spatialHoverEffect()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = { GameAudio.uiClick(); onClick() },
                )
                .controllerHapticFeedback(interactionSource = interactionSource)
                .padding(horizontal = hpx(52f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = textStyle(hsp(44f), FontWeight.Bold), color = BUTTON_INK, maxLines = 1, softWrap = false)
    }
}

/** The [MissionChip]s, side by side. */
@Composable
internal fun MissionChips(content: @Composable RowScope.() -> Unit) {
    Row(
        // Room under them for their hop and their growing.
        modifier = Modifier.padding(bottom = hpx(14f)),
        horizontalArrangement = Arrangement.spacedBy(hpx(24f)),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * A mission as a small pill: its [icon] and its [count], filled from the start as [amount] nears [goal];
 * once [done], lime with a tick in the count's place. While [open] it grows and says its [text]. It
 * [hops] with every step forward, and shakes when it loses what it had. Tapped, [onTap].
 */
@Composable
internal fun MissionChip(
    icon: MissionIcon,
    text: String,
    count: String,
    amount: Int,
    goal: Int,
    done: Boolean,
    open: Boolean,
    hops: Boolean,
    onTap: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val opening by animateFloatAsState(if (open) 1f else 0f, spring(CHIP_BOUNCE, CHIP_STIFFNESS), label = "chip")
    val filled by animateFloatAsState((amount / goal.toFloat()).coerceIn(0f, 1f), tween(CHIP_FILL_MS), label = "fill")
    val hop = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    var last by remember { mutableIntStateOf(amount) }
    LaunchedEffect(amount) {
        val before = last
        last = amount
        if (amount > before && hops) {
            hop.snapTo(0f)
            hop.animateTo(1f, tween(CHIP_HOP_MS, easing = LinearEasing))
            hop.snapTo(0f)
        } else if (amount < before) {
            shake.snapTo(1f)
            shake.animateTo(0f, tween(CHIP_SHAKE_MS, easing = LinearEasing))
        }
    }
    val edge = if (done) GO_LIME else LILAC.copy(alpha = 0.55f)
    Row(
        modifier =
            // As it grows, its neighbours move out of the way.
            Modifier.padding(horizontal = CHIP_ELBOW * opening.coerceIn(0f, 1f))
                .graphicsLayer {
                    val up = sin(hop.value * PI.toFloat())
                    val grown = 1f + CHIP_GROWTH * opening + CHIP_HOP_GROWTH * up
                    scaleX = grown
                    scaleY = grown
                    translationY = -CHIP_HOP.toPx() * up
                    translationX = CHIP_SHAKE.toPx() * shake.value * sin(shake.value * CHIP_SHAKES * 2f * PI.toFloat())
                }
                .height(hpx(104f))
                .clip(shape)
                .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                .drawBehind {
                    drawRect(
                        if (done) GO_LIME.copy(alpha = 0.22f) else SCORE_FLAME.copy(alpha = 0.38f),
                        size = Size(size.width * filled, size.height),
                    )
                }
                .border(hpx(4f), edge, shape)
                .missionTap(onTap)
                .padding(start = hpx(22f), end = hpx(36f)),
        horizontalArrangement = Arrangement.spacedBy(hpx(16f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MissionPicture(icon, hpx(76f))
        Text(
            text = text,
            style = textStyle(hsp(36f), FontWeight.SemiBold),
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.unfold { opening },
        )
        if (done) {
            Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = GO_LIME, modifier = Modifier.size(hpx(50f)))
        } else {
            MissionCount(count, done = false)
        }
    }
}

/** As wide as [share] of what it holds, from nothing at 0, and clipped to it. */
private fun Modifier.unfold(share: () -> Float): Modifier =
    clipToBounds().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        layout((placeable.width * share().coerceIn(0f, 1f)).roundToInt(), placeable.height) { placeable.place(0, 0) }
    }

@Composable
private fun MissionCount(count: String, done: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(hpx(12f)), verticalAlignment = Alignment.CenterVertically) {
        SteadyNumber(count, fontSize = hsp(40f), color = if (done) GO_LIME else Color.White)
        if (done) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = GO_LIME, modifier = Modifier.size(hpx(40f)))
    }
}

/** A mission's [icon], [size] across. */
@Composable
private fun MissionPicture(icon: MissionIcon, size: Dp) {
    val unit = with(LocalDensity.current) { size.toSp() }
    Box(modifier = Modifier.height(size).widthIn(min = size), contentAlignment = Alignment.Center) {
        if (icon.art == null) {
            Text(
                text = icon.tag.orEmpty(),
                style = TextStyle(fontFamily = DISPLAY_FONT, fontSize = unit * 0.66f),
                color = SCORE_SUN,
                maxLines = 1,
                softWrap = false,
            )
            return@Box
        }
        Image(painterResource(icon.art), contentDescription = null, modifier = Modifier.size(size))
        if (icon.tag != null) {
            Box(
                modifier = Modifier.align(Alignment.BottomEnd).size(size * 0.46f).clip(CircleShape).background(SCORE_SUN),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = icon.tag,
                    style = TextStyle(fontFamily = DISPLAY_FONT, fontSize = unit * 0.34f, lineHeight = unit * 0.4f),
                    color = BUTTON_INK,
                )
            }
        }
    }
}

/** How a chip opens: how springy, and how much bigger it is while open. */
private const val CHIP_BOUNCE = 0.55f
private const val CHIP_STIFFNESS = 260f
private const val CHIP_GROWTH = 0.12f
private val CHIP_ELBOW = hpx(36f)
private const val CHIP_FILL_MS = 300
/** Its hop with each step forward, and its shake when it goes back. */
private const val CHIP_HOP_MS = 320
private val CHIP_HOP = hpx(22f)
private const val CHIP_HOP_GROWTH = 0.1f
private const val CHIP_SHAKE_MS = 420
private val CHIP_SHAKE = hpx(16f)
private const val CHIP_SHAKES = 4f

// ---------------------------------------------------------------------------------------------
// Summary panel (game over)
// ---------------------------------------------------------------------------------------------

/*
 * The run's summary. Unlike the glass panels it is an
 * opaque grape gradient, and it is built in layers: the surface stays at the panel's depth, and
 * everything on it — the bugs, the heading, the stat cards, the button — floats [SUMMARY_LAYER_Z]
 * in front of it, with the text on a card floating a further [SUMMARY_INNER_Z] off the card.
 *
 * Every size below is the design's, in px, through [fpx] / [fsp].
 */

/**
 * Design px to dp. The design's panel is 960 px wide for 1.2 m away; this one stands 0.8 m away, so it is
 * drawn smaller to look the same size. Change this one number to grow or shrink the whole panel.
 */
private const val SUMMARY_SCALE = 0.6f

/**
 * The game-over, confirm and settings panels' size, as a share of the size they are drawn at: a
 * quarter smaller. The HUD, the bubbles and the intro's settings gear keep their own size.
 */
internal const val PANEL_SIZE = 0.75f

/**
 * How much smaller than its sizes say the player card is drawn. A panel that wraps its content gets
 * 1280 × 720 dp at most, and past that what is left over is squeezed — the button first. The card needs
 * 1397 × 858 dp, so it is drawn smaller and [CARD_SIZE] makes up for it.
 */
private const val CARD_DRAWN = 0.8f

/** The player card's: smaller, since it is nearly twice as wide and must fit in view. */
internal const val CARD_SIZE = 0.66f / CARD_DRAWN

private fun fpx(px: Float): Dp = (px * SUMMARY_SCALE).dp
private fun fsp(px: Float): TextUnit = (px * SUMMARY_SCALE).sp

/** How far everything on the panel floats in front of its surface. */
internal val SUMMARY_LAYER_Z = FLOATING_CARD_Z_OFFSET
/** How far a card's content floats in front of the card. */
internal val SUMMARY_INNER_Z = 8.dp

private val GRAPE_TOP = Color(0xFF3B2D74).copy(alpha = 0.94f)
private val GRAPE_BOTTOM = Color(0xFF22193F).copy(alpha = 0.94f)
private val LILAC = Color(0xFFB9A6FF)
private val LILAC_TEXT = Color(0xFFD9CFFF)
private val SCORE_SUN = Color(0xFFFFE45C)
private val SCORE_FLAME = Color(0xFFFF9F1C)
private val GO_LIME = Color(0xFF7CE38B)
private val GO_LIME_INK = Color(0xFF12351A)
private val BUTTON_INK = Color(0xFF3A1A00)
private val BUTTON_LIP = Color(0xFFB4560A)
private val BUTTON_LIP_HEIGHT = fpx(8f)
/** The secondary button: a faint lilac face on a deep grape lip. */
private val SECONDARY_FACE_TOP = Color(0xFF6A58B8)
private val SECONDARY_FACE_BOTTOM = Color(0xFF4E3F96)
private val SECONDARY_LIP = Color(0xFF1A1233)

/** The text face: Fredoka, a variable font, at the weights it uses. */
@OptIn(ExperimentalTextApi::class)
private fun fredoka(weight: FontWeight): Font =
    Font(
        resId = R.font.fredoka,
        weight = weight,
        variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
    )

private val LATIN_TEXT_FONT =
    FontFamily(fredoka(FontWeight.Medium), fredoka(FontWeight.SemiBold), fredoka(FontWeight.Bold))

/** Chinese text: Noto Sans SC, variable too, at the same weights as Fredoka. */
@OptIn(ExperimentalTextApi::class)
private fun notoSansSc(weight: FontWeight): Font =
    Font(
        resId = R.font.noto_sans_sc_subset,
        weight = weight,
        variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
    )

private val CJK_TEXT_FONT =
    FontFamily(notoSansSc(FontWeight.Medium), notoSansSc(FontWeight.SemiBold), notoSansSc(FontWeight.Bold))

/** The text face — labels, hints, buttons — in [language]: Fredoka, or Noto Sans SC for Chinese. */
internal fun textFont(language: AppLanguage = Settings.language): FontFamily =
    if (language == AppLanguage.CHINESE) CJK_TEXT_FONT else LATIN_TEXT_FONT

/**
 * The summary's surface: the grape gradient with a lilac edge, its content in a centred column, and
 * — when given — a [corner] control in its top end corner, out of the column's way: the game-over
 * panel's settings gear, which in the button row squeezed the buttons' labels onto two lines. A [crest], when given, stands across
 * the middle of its top edge, with the [SummaryBugs] at its sides.
 */
@Composable
internal fun SummaryPanel(
    corner: (@Composable () -> Unit)? = null,
    crest: (@Composable () -> Unit)? = null,
    drawn: Float = 1f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * drawn, density.fontScale)) {
        SummarySurface(corner, crest, content)
    }
}

/** The game-over panel would not fit the 720 dp a panel can be tall: it is drawn smaller, and [GAME_OVER_SIZE] makes up for it. */
internal const val GAME_OVER_DRAWN = 0.8f
internal const val GAME_OVER_SIZE = PANEL_SIZE / GAME_OVER_DRAWN

@Composable
private fun SummarySurface(
    corner: (@Composable () -> Unit)?,
    crest: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(contentAlignment = Alignment.TopCenter) {
        PanelSurface(
            width = fpx(960f),
            modifier = if (crest != null) Modifier.padding(top = CREST_SHIELD * INSIGNIA_MIDDLE - CREST_DOWN) else Modifier,
        ) {
            Column(
                modifier =
                    Modifier.fillMaxWidth().padding(start = fpx(64f), end = fpx(64f), top = fpx(56f), bottom = fpx(64f)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(fpx(40f)),
                content = content,
            )
            if (corner != null) Box(modifier = Modifier.align(Alignment.TopEnd).padding(fpx(32f))) { corner() }
        }
        crest?.invoke()
    }
}

/** A [SummaryPanel]'s crest: its shield's height, and how far below the panel's top edge its middle is. */
internal val CREST_SHIELD = fpx(250f)
private val CREST_DOWN = fpx(76f)

/** The grape gradient with a lilac edge every big panel is drawn on, [width] wide. */
@Composable
private fun PanelSurface(width: Dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(fpx(64f))
    Box(
        modifier =
            modifier
                .width(width)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                .border(fpx(3f), LILAC.copy(alpha = 0.45f), shape),
        content = content,
    )
}

/** A mosquito and a wasp, tilted outward, at the sides of the panel's crest: as close as the [rank]'s insignia lets them. */
@Composable
internal fun SummaryBugs(rank: Rank) {
    Row(
        modifier = Modifier.offset(z = SUMMARY_LAYER_Z),
        horizontalArrangement = Arrangement.spacedBy(CREST_SHIELD * rank.plate.girth),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BugArt(R.drawable.art_bug_mosquito, fpx(146f), tilt = -10f)
        BugArt(R.drawable.art_bug_wasp, fpx(130f), tilt = 10f)
    }
}

@Composable
private fun BugArt(art: Int, size: Dp, tilt: Float) {
    Image(
        painter = painterResource(art),
        contentDescription = null,
        modifier = Modifier.size(size).rotate(tilt),
    )
}

/**
 * The summary's title and, when there is one, the line under it, and, over both, a lime [badge]
 * ("NEW BEST!") when there is one.
 */
@Composable
internal fun SummaryHeading(title: String, subtitle: String?, badge: String? = null) {
    Column(
        modifier = Modifier.offset(z = SUMMARY_LAYER_Z),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(fpx(8f)),
    ) {
        if (badge != null) {
            Row(
                modifier =
                    Modifier.clip(RoundedCornerShape(50))
                        .background(GO_LIME)
                        .padding(start = fpx(20f), end = fpx(28f), top = fpx(10f), bottom = fpx(10f)),
                horizontalArrangement = Arrangement.spacedBy(fpx(10f)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_trophy),
                    contentDescription = null,
                    tint = GO_LIME_INK,
                    modifier = Modifier.size(fpx(36f)),
                )
                Text(
                    text = badge,
                    style = summaryLabel(28f, FontWeight.Bold, tracking = 1.68f),
                    color = GO_LIME_INK,
                )
            }
        }
        Text(
            text = title,
            style = TextStyle(fontFamily = wordsFont(), fontSize = fsp(112f), textAlign = TextAlign.Center),
            color = Color.White,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = summaryLabel(32f, FontWeight.Medium).copy(textAlign = TextAlign.Center),
                color = LILAC_TEXT,
            )
        }
    }
}

/** A row of [SummaryStat] cards sharing the panel's width. */
@Composable
internal fun SummaryStats(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(fpx(20f)),
        verticalAlignment = Alignment.Bottom,
        content = content,
    )
}

/** The three missions' progress in a line, each a [SummaryMission]. */
@Composable
internal fun SummaryMissions(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().offset(z = SUMMARY_LAYER_Z),
        horizontalArrangement = Arrangement.spacedBy(fpx(20f)),
        content = content,
    )
}

/** A mission in little: its [icon] and its [count], and a tick once [done]. */
@Composable
internal fun RowScope.SummaryMission(icon: MissionIcon, count: String, done: Boolean) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier =
            Modifier.weight(1f)
                .height(fpx(84f))
                .background(Color.White.copy(alpha = 0.06f), shape)
                .border(fpx(3f), if (done) GO_LIME.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.1f), shape),
        horizontalArrangement = Arrangement.spacedBy(fpx(14f), Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MissionPicture(icon, fpx(60f))
        MissionCount(count, done)
    }
}

/** What a [SummaryStat] stands out as. */
internal enum class StatEmphasis {
    /** A plain card. */
    NONE,
    /** The run's score: a brighter card with a gold edge, and the number in the score gradient. */
    SCORE,
    /** A record just broken: a lime edge. */
    RECORD,
}

/**
 * One stat card: a small caps [label] — after a trophy when [trophy] — over a big [value]. The card
 * floats off the panel, and its text off the card.
 */
@Composable
internal fun RowScope.SummaryStat(
    label: String,
    value: String,
    trophy: Boolean = false,
    emphasis: StatEmphasis = StatEmphasis.NONE,
) {
    val shape = RoundedCornerShape(fpx(32f))
    val edge =
        when (emphasis) {
            StatEmphasis.NONE -> null
            StatEmphasis.SCORE -> SCORE_SUN.copy(alpha = 0.5f)
            StatEmphasis.RECORD -> GO_LIME.copy(alpha = 0.9f)
        }
    Column(
        modifier =
            Modifier.weight(1f)
                .offset(z = SUMMARY_LAYER_Z)
                .clip(shape)
                .background(Color.White.copy(alpha = if (emphasis == StatEmphasis.SCORE) 0.12f else 0.06f))
                .then(if (edge != null) Modifier.border(fpx(3f), edge, shape) else Modifier)
                .padding(vertical = fpx(28f)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(fpx(4f)),
    ) {
        Row(
            modifier = Modifier.offset(z = SUMMARY_INNER_Z),
            horizontalArrangement = Arrangement.spacedBy(fpx(8f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (trophy) {
                Icon(
                    painter = painterResource(R.drawable.ic_trophy),
                    contentDescription = null,
                    tint = LILAC,
                    modifier = Modifier.size(fpx(28f)),
                )
            }
            Text(text = label, style = summaryLabel(26f, FontWeight.SemiBold, tracking = 3.12f), color = LILAC)
        }
        Box(modifier = Modifier.offset(z = SUMMARY_INNER_Z)) {
            if (emphasis == StatEmphasis.SCORE) {
                ScoreNumber(value, fontSize = fsp(84f), drop = fpx(4f), glow = fpx(24f))
            } else {
                Text(
                    text = value,
                    style = TextStyle(fontFamily = DISPLAY_FONT, fontSize = fsp(72f)),
                    color = Color.White,
                )
            }
        }
    }
}

/**
 * A score — or a bubble's call, in [font] — in the score gradient, with a hard brown drop
 * shadow and an orange glow: two copies stacked, as in [PointsBadge], since a style holds one shadow.
 */
@Composable
private fun ScoreNumber(value: String, fontSize: TextUnit, drop: Dp, glow: Dp, font: FontFamily = DISPLAY_FONT) {
    val density = LocalDensity.current
    val style = TextStyle(fontFamily = font, fontSize = fontSize)
    val dropPx = with(density) { drop.toPx() }
    val glowPx = with(density) { glow.toPx() }
    Box {
        BasicText(
            text = value,
            style =
                style.copy(
                    color = Color(0xFF7A2E00).copy(alpha = 0.55f),
                    shadow = Shadow(SCORE_FLAME.copy(alpha = 0.45f), Offset(0f, -dropPx), glowPx),
                ),
            modifier = Modifier.padding(top = drop),
        )
        BasicText(
            text = value,
            style = style.copy(brush = Brush.verticalGradient(listOf(Color(0xFFFFF3A6), SCORE_FLAME))),
        )
    }
}

/** A row of [SummaryButton]s side by side, centred: the secondary one first, the main one last. */
@Composable
internal fun SummaryButtons(content: @Composable RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(fpx(24f)),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * A summary action: a full pill standing on a darker lip, with an [icon] glyph — the replay one
 * unless told otherwise, none when null. The main action is in the score gradient; a [secondary]
 * one is a faint lilac pill on a grape lip, so it does not compete. Tapping it follows the same
 * recipe as [PanelCard] — depth, hover highlight, press glow and controller rumble — only the
 * surface differs.
 */
@Composable
internal fun SummaryButton(
    text: String,
    onClick: () -> Unit,
    @DrawableRes icon: Int? = R.drawable.ic_replay,
    secondary: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    val face =
        if (secondary) Brush.verticalGradient(listOf(SECONDARY_FACE_TOP, SECONDARY_FACE_BOTTOM))
        else Brush.verticalGradient(listOf(SCORE_SUN, SCORE_FLAME))
    val ink = if (secondary) Color.White else BUTTON_INK
    Box(modifier = Modifier.offset(z = SUMMARY_LAYER_Z)) {
        // The lip: the same pill, darker, set lower by the room the face leaves under itself.
        Box(
            modifier =
                Modifier.matchParentSize()
                    .padding(top = BUTTON_LIP_HEIGHT)
                    .clip(shape)
                    .background(if (secondary) SECONDARY_LIP else BUTTON_LIP)
        )
        Row(
            modifier =
                Modifier.padding(bottom = BUTTON_LIP_HEIGHT)
                    .height(fpx(104f))
                    .clip(shape)
                    .background(face)
                    .then(if (secondary) Modifier.border(fpx(3f), LILAC.copy(alpha = 0.6f), shape) else Modifier)
                    .spatialHoverEffect()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClick = { GameAudio.uiClick(); onClick() },
                    )
                    .controllerHapticFeedback(interactionSource = interactionSource)
                    .padding(start = if (icon != null) fpx(56f) else fpx(64f), end = fpx(64f)),
            horizontalArrangement = Arrangement.spacedBy(fpx(16f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(fpx(44f)),
                )
            }
            // One line always: a label wrapped inside a pill reads as broken.
            Text(text = text, style = summaryLabel(40f, FontWeight.Bold), color = ink, maxLines = 1, softWrap = false)
        }
    }
}

/** Fredoka at [px] design px and [weight], with [tracking] px of letter spacing, at the summary's scale. */
private fun summaryLabel(px: Float, weight: FontWeight, tracking: Float = 0f): TextStyle =
    textStyle(fsp(px), weight, fsp(tracking))

/**
 * The text face for [language] at [size] and [weight], with [tracking] of letter spacing. Reads the
 * player's language, so text drawn with it changes face when the language does.
 */
private fun textStyle(
    size: TextUnit,
    weight: FontWeight,
    tracking: TextUnit = 0.sp,
    language: AppLanguage = Settings.language,
): TextStyle =
    TextStyle(
        fontFamily = textFont(language),
        fontWeight = weight,
        fontSize = size,
        // The tracking opens up Latin small caps; Chinese is set solid, or it reads as separate characters.
        letterSpacing = if (language == AppLanguage.CHINESE) 0.sp else tracking,
    )

// ---------------------------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------------------------

/*
 * The settings panel is a [SummaryPanel] like the others; these are the pieces only it uses — its
 * rows and their controls — and the gears that open it. Every tappable one follows the [SummaryButton]
 * recipe: clip, surface, hover highlight, click with the press glow, controller rumble.
 */

/**
 * A round button for a summary panel's corner (see [SummaryPanel]): [SummaryButton]'s secondary look —
 * a lilac face on a grape lip — as a disc holding just [icon], named [contentDescription].
 */
@Composable
internal fun SummaryIconButton(@DrawableRes icon: Int, contentDescription: String, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(modifier = Modifier.offset(z = SUMMARY_LAYER_Z)) {
        Box(
            modifier =
                Modifier.matchParentSize().padding(top = BUTTON_LIP_HEIGHT).clip(CircleShape).background(SECONDARY_LIP)
        )
        Box(
            modifier =
                Modifier.padding(bottom = BUTTON_LIP_HEIGHT)
                    .size(fpx(104f))
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(SECONDARY_FACE_TOP, SECONDARY_FACE_BOTTOM)))
                    .border(fpx(3f), LILAC.copy(alpha = 0.6f), CircleShape)
                    .spatialHoverEffect()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClick = { GameAudio.uiClick(); onClick() },
                    )
                    .controllerHapticFeedback(interactionSource = interactionSource),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.offset(z = SUMMARY_INNER_Z).size(fpx(48f)),
            )
        }
    }
}

/**
 * A button floating on its own in the room — the gear by the intro's title: the summary's grape
 * surface as a disc with a lilac edge and a lilac [icon]. Drawn [FLOATING_BUTTON_SCALE] times the
 * summary's scale: a small, discreet gear beside the title, though it hangs about twice as far away.
 */
@Composable
internal fun FloatingIconButton(@DrawableRes icon: Int, contentDescription: String, onClick: () -> Unit) {
    fun px(v: Float): Dp = fpx(v * FLOATING_BUTTON_SCALE)
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier =
            Modifier.size(px(120f))
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                .border(px(3f), LILAC.copy(alpha = 0.55f), CircleShape)
                .spatialHoverEffect()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = { GameAudio.uiClick(); onClick() },
                )
                .controllerHapticFeedback(interactionSource = interactionSource),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = LILAC,
            modifier = Modifier.offset(z = SUMMARY_INNER_Z).size(px(64f)),
        )
    }
}

/** The floating gear's size, as a share of the summary's scale: small, so it stays discreet by the title. */
private const val FLOATING_BUTTON_SCALE = 1.0f

/** The settings' rows, stacked across the panel's width. */
@Composable
internal fun SettingsRows(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(fpx(16f)),
        content = content,
    )
}

/**
 * One setting: a card, like a [SummaryStat]'s, with its small caps [label] at the start and its
 * [control] at the end.
 */
@Composable
internal fun SettingsRow(label: String, control: @Composable () -> Unit) {
    val shape = RoundedCornerShape(fpx(32f))
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .offset(z = SUMMARY_LAYER_Z)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.06f))
                .padding(start = fpx(40f), end = fpx(20f), top = fpx(20f), bottom = fpx(20f)),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = summaryLabel(30f, FontWeight.SemiBold, tracking = 3.12f),
            color = LILAC,
            modifier = Modifier.offset(z = SUMMARY_INNER_Z),
        )
        Box(modifier = Modifier.offset(z = SUMMARY_INNER_Z)) { control() }
    }
}

/**
 * A setting that is something to do, not to choose: a faint pill with [text], as tall as a [SettingsChoice],
 * its edge a touch brighter for it to read as a button.
 */
@Composable
internal fun SettingsButton(text: String, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Box(
        modifier =
            Modifier.height(fpx(100f))
                .clip(shape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(fpx(3f), LILAC.copy(alpha = 0.6f), shape)
                .spatialHoverEffect()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = { GameAudio.uiClick(); onClick() },
                )
                .controllerHapticFeedback(interactionSource = interactionSource)
                .padding(horizontal = fpx(48f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = summaryLabel(34f, FontWeight.Bold),
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.offset(z = SUMMARY_INNER_Z),
        )
    }
}

/** One of a [SettingsChoice]'s options: its [label], set in [language]'s face, which it also stands for. */
internal class ChoiceOption(val label: String, val language: AppLanguage)

/**
 * A choice of one among [options], side by side in a faint pill: the [selected] one is a gold face,
 * like the main [SummaryButton]; the others plain text. Each label is set in its own language's
 * face — "中文" in the Chinese one even while the app is in English.
 */
@Composable
internal fun SettingsChoice(options: List<ChoiceOption>, selected: AppLanguage, onSelect: (AppLanguage) -> Unit) {
    Row(
        modifier =
            Modifier.clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.08f))
                .border(fpx(3f), LILAC.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(fpx(8f)),
        horizontalArrangement = Arrangement.spacedBy(fpx(8f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (option in options) {
            val on = option.language == selected
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier =
                    Modifier.height(fpx(84f))
                        .clip(RoundedCornerShape(50))
                        .then(
                            if (on) Modifier.background(Brush.verticalGradient(listOf(SCORE_SUN, SCORE_FLAME)))
                            else Modifier
                        )
                        .spatialHoverEffect()
                        .clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current,
                            role = Role.RadioButton,
                            onClick = { GameAudio.uiClick(); onSelect(option.language) },
                        )
                        .controllerHapticFeedback(interactionSource = interactionSource)
                        .padding(horizontal = fpx(40f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    style = textStyle(fsp(34f), FontWeight.Bold, language = option.language),
                    color = if (on) BUTTON_INK else Color.White,
                    modifier = Modifier.offset(z = SUMMARY_INNER_Z),
                )
            }
        }
    }
}

/**
 * An on/off switch: a pill track — lime when [on], faint when off — with a white knob that slides
 * across over [SWITCH_SLIDE_MS]. Named [label] for accessibility.
 */
@Composable
internal fun SettingsSwitch(on: Boolean, label: String, onToggle: (Boolean) -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val width = fpx(132f)
    val height = fpx(76f)
    val inset = fpx(8f)
    val knob = height - inset * 2
    val travel by animateDpAsState(if (on) width - inset * 2 - knob else 0.dp, tween(SWITCH_SLIDE_MS), label = "switch")
    Box(
        modifier =
            Modifier.size(width, height)
                .clip(RoundedCornerShape(50))
                .background(if (on) GO_LIME else Color.White.copy(alpha = 0.14f))
                .border(fpx(3f), if (on) GO_LIME_INK.copy(alpha = 0.25f) else LILAC.copy(alpha = 0.4f), RoundedCornerShape(50))
                .spatialHoverEffect()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Switch,
                    onClick = { GameAudio.uiClick(); onToggle(!on) },
                )
                .controllerHapticFeedback(interactionSource = interactionSource)
                .semantics { contentDescription = label }
                .padding(inset),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Slid across by padding, on the track's own layer: a knob on a depth layer of its own draws
        // as a sliver.
        Box(
            modifier =
                Modifier.padding(start = travel)
                    .size(knob)
                    .clip(CircleShape)
                    .background(if (on) Color.White else LILAC_TEXT)
        )
    }
}

private const val SWITCH_SLIDE_MS = 160

/**
 * A 0–1 slider — SpatialUI's, in the switch's colours: lime up to the white thumb, faint beyond it.
 * [onChange] follows the drag; [onDone], if given, runs once it is let go. Named [label] for
 * accessibility.
 */
@Composable
internal fun SettingsSlider(value: Float, label: String, onChange: (Float) -> Unit, onDone: (() -> Unit)? = null) {
    Slider(
        value = value,
        onValueChange = onChange,
        onValueChangeFinished = onDone,
        modifier = Modifier.width(fpx(540f)).semantics { contentDescription = label },
        sliderSpec =
            SliderDefaults.sliderSpec(
                thumbAreaSize = fpx(76f),
                thumbSize = fpx(52f),
                thumbPressedSize = fpx(56f),
                thumbHoverSize = fpx(56f),
                trackHeight = fpx(76f),
            ),
        colors =
            SliderDefaults.sliderColors(
                thumbColor = Color.White,
                trackColor = Color.White.copy(alpha = 0.14f),
                progressColor = GO_LIME,
                segmentDotColor = Color.Transparent,
            ),
    )
}

// ---------------------------------------------------------------------------------------------
// Player progress: the rank's insignia, the badges and the player card
// ---------------------------------------------------------------------------------------------

/*
 * The insignia and the medals are put together from vectors in `res/drawable` — a plate and its
 * chevrons, a frame and its picture — so that each can be redrawn on its own, under the same name.
 * Their placing is in the vectors' own units, scaled to the size asked for.
 */

/**
 * An insignia's drawing: its [plate], its [girth] at the shield's lower half — under the upper wings —
 * in heights of the shield, where the shield on it starts and ends, how far its wings
 * [reach] from the middle — both in the drawing's own units — and, but for the last one, the [chevron]
 * stacked on it, one to three, all about [middle]: each [chevronWidth] wide and [gap] below the last.
 */
private enum class RankPlate(
    @DrawableRes val plate: Int,
    val shieldTop: Float,
    val shieldBottom: Float,
    val reach: Float,
    val girth: Float,
    @DrawableRes val chevron: Int? = null,
    val chevronWidth: Float = 0f,
    val gap: Float = 0f,
    val middle: Float = 0f,
) {
    BRONZE(R.drawable.rank_plate_bronze, 58f, 153f, 68f, 1.1f, R.drawable.rank_chevron_bronze, 38f, 15f, 103f),
    SILVER(R.drawable.rank_plate_silver, 46f, 165f, 90f, 1.25f, R.drawable.rank_chevron_silver, 52f, 19f, 104f),
    GOLD(R.drawable.rank_plate_gold, 44f, 179f, 110f, 1.6f, R.drawable.rank_chevron_gold, 60f, 21f, 110f),
    CRYSTAL(R.drawable.rank_plate_crystal, 44f, 171f, 118f, 1.55f);

    val shieldHeight: Float
        get() = shieldBottom - shieldTop
}

private val Rank.plate: RankPlate
    get() = RankPlate.entries[ordinal / RANKS_PER_METAL]

private const val RANKS_PER_METAL = 3
/** Three chevrons are drawn a little smaller, to fit the plate. */
private const val THREE_CHEVRONS_SCALE = 0.86f
private const val PLATE_WIDTH = 240f
private const val PLATE_HEIGHT = 186f
/** A chevron's height, as a share of its width. */
private const val CHEVRON_SHAPE = 26f / 48f

/**
 * The room an insignia takes, in heights of its shield — the same for every rank, with the widest
 * wings and the longest antennae in mind — and where in it the shield's middle is, down from the top.
 */
private const val INSIGNIA_WIDTH = 1.9f
private const val INSIGNIA_HEIGHT = 1.42f
private const val INSIGNIA_MIDDLE = 0.79f

/** How far the [rank]'s wings reach from the middle of a [shield] that tall. */
private fun wingReach(rank: Rank, shield: Dp): Dp = shield * (rank.plate.reach / rank.plate.shieldHeight)

/**
 * The [rank]'s insignia, its [shield] that tall: bronze, silver and gold for three ranks each, with one
 * to three chevrons, and the crystal one for the last. Sized by the shield because the drawings fill
 * their plates differently: so every rank's shield covers the same, and sits at the same spot — across
 * the middle, and [INSIGNIA_MIDDLE] down. Decorative: whatever holds it names the rank.
 */
@Composable
internal fun RankInsignia(rank: Rank, shield: Dp, modifier: Modifier = Modifier) {
    val plate = rank.plate
    val unit = shield / plate.shieldHeight
    val shieldMiddle = (plate.shieldTop + plate.shieldBottom) / 2f
    Box(modifier = modifier.size(shield * INSIGNIA_WIDTH, shield * INSIGNIA_HEIGHT)) {
        Box(
            modifier =
                Modifier.absoluteOffset(
                        x = shield * (INSIGNIA_WIDTH / 2f) - unit * (PLATE_WIDTH / 2f),
                        y = shield * INSIGNIA_MIDDLE - unit * shieldMiddle,
                    )
                    // The drawing's empty margins may stick out of the room: they must not shrink it.
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .size(unit * PLATE_WIDTH, unit * PLATE_HEIGHT)
        ) {
            Image(painterResource(plate.plate), null, Modifier.matchParentSize())
            val chevron = plate.chevron ?: return@Box
            val count = rank.ordinal % RANKS_PER_METAL + 1
            val scale = if (count == RANKS_PER_METAL) THREE_CHEVRONS_SCALE else 1f
            val chevronWidth = plate.chevronWidth * scale
            val gap = plate.gap * scale
            val height = chevronWidth * CHEVRON_SHAPE
            val top = plate.middle - height / 2f - gap * (count - 1) / 2f
            for (i in 0 until count) {
                Image(
                    painterResource(chevron),
                    null,
                    Modifier.padding(start = unit * ((PLATE_WIDTH - chevronWidth) / 2f), top = unit * (top + gap * i))
                        .size(unit * chevronWidth, unit * height),
                )
            }
        }
    }
}

/** A medal's frame, and how far its inside reaches from its middle. */
private enum class MedalFrame(@DrawableRes val frame: Int, val inside: Float) {
    BRONZE(R.drawable.badge_frame_bronze, 47f),
    SILVER(R.drawable.badge_frame_silver, 54f),
    GOLD(R.drawable.badge_frame_gold, 56f),
    SPECIAL(R.drawable.badge_frame_special, 58f),
    EPIC(R.drawable.badge_frame_epic, 52f),
}

/** A badge's picture, and its size as a share of the inside of its medal. */
private class MedalArt(@DrawableRes val art: Int, val scale: Float = 1.72f)

private val Badge.medalArt: MedalArt
    get() =
        when (this) {
            Badge.FLY_SWATTER -> MedalArt(R.drawable.art_bug_fly, 1.75f)
            Badge.MOSQUITO_HUNTER -> MedalArt(R.drawable.art_bug_mosquito, 1.93f)
            Badge.WASP_SLAYER -> MedalArt(R.drawable.art_bug_wasp, 1.75f)
            Badge.CANT_TOUCH_ME -> MedalArt(R.drawable.art_badge_dodge)
            Badge.GADGET_COLLECTOR -> MedalArt(R.drawable.art_badge_spray)
            Badge.GARDEN_FRIEND -> MedalArt(R.drawable.art_badge_butterfly)
            Badge.RECORD_BREAKER -> MedalArt(R.drawable.art_badge_trophy)
            Badge.CLIMBER -> MedalArt(R.drawable.art_badge_climber)
            Badge.FIRST_CLAP -> MedalArt(R.drawable.art_badge_clap)
            Badge.TAKE_OUT_THE_TRASH -> MedalArt(R.drawable.art_badge_trash)
            Badge.FULL_SET -> MedalArt(R.drawable.art_badge_full_set)
            Badge.FLOWER_CRASHER -> MedalArt(R.drawable.art_badge_flower)
            Badge.FULL_TOOLBOX -> MedalArt(R.drawable.art_badge_toolbox)
            Badge.RAINBOW -> MedalArt(R.drawable.art_badge_rainbow)
            Badge.BULLET_TIME -> MedalArt(R.drawable.art_badge_bullet)
            Badge.PURIST -> MedalArt(R.drawable.art_badge_no_spray)
            Badge.SLIPPERY -> MedalArt(R.drawable.art_badge_slippery)
            Badge.MARATHON -> MedalArt(R.drawable.art_badge_marathon)
            Badge.COMEBACK -> MedalArt(R.drawable.art_badge_comeback)
            Badge.FULL_HOUSE -> MedalArt(R.drawable.art_badge_full_house)
            Badge.HANGING_BY_A_THREAD -> MedalArt(R.drawable.art_badge_thread)
            Badge.COLLATERAL_DAMAGE -> MedalArt(R.drawable.art_badge_collateral)
            Badge.PEACE_AND_LOVE -> MedalArt(R.drawable.art_badge_peace)
            Badge.PERFECT_ZERO -> MedalArt(R.drawable.art_badge_scales)
        }

private const val MEDAL_WIDTH = 200f
private const val MEDAL_HEIGHT = 212f
private const val MEDAL_MIDDLE_X = 100f
private const val MEDAL_MIDDLE_Y = 105f

/** A medal not won yet: everything in shades of the panel's grape, the detail still there. */
private val MEDAL_LOCKED =
    ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.10f, 0.20f, 0.04f, 0f, 0.24f * 255f,
                0.10f, 0.20f, 0.04f, 0f, 0.18f * 255f,
                0.11f, 0.22f, 0.05f, 0f, 0.45f * 255f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
    )

/**
 * A [badge]'s medal at [level], [width] wide: its picture in a bronze, silver or gold frame, or the
 * specials' own, pink, or crystal for the epic ones. At level 0 it is greyed out.
 */
@Composable
internal fun BadgeMedal(badge: Badge, level: Int, width: Dp, modifier: Modifier = Modifier) {
    val unit = width / MEDAL_WIDTH
    val frame =
        when {
            badge.epic -> MedalFrame.EPIC
            badge.special -> MedalFrame.SPECIAL
            else -> MedalFrame.entries[(level - 1).coerceAtLeast(0)]
        }
    val filter = if (level == 0) MEDAL_LOCKED else null
    Box(modifier = modifier.size(width, unit * MEDAL_HEIGHT)) {
        Image(painterResource(frame.frame), null, Modifier.matchParentSize(), colorFilter = filter)
        val art = badge.medalArt
        val size = frame.inside * art.scale
        Image(
            painterResource(art.art),
            null,
            Modifier.padding(start = unit * (MEDAL_MIDDLE_X - size / 2f), top = unit * (MEDAL_MIDDLE_Y - size / 2f))
                .size(unit * size),
            colorFilter = filter,
        )
    }
}

/**
 * The player's [rank] on the edge of a panel — the HUD's start, the top of the game-over one — its
 * [shield] that tall. It opens their card, but it is a medal, not a button: no surface of its own, it just grows a
 * little when pointed at, and gives when pressed. While it [beats], it swells and settles over and over, to
 * be noticed.
 */
@Composable
internal fun RankSign(rank: Rank, shield: Dp, contentDescription: String, beats: Boolean = false, onClick: () -> Unit) {
    val beat = remember { Animatable(1f) }
    LaunchedEffect(beats) {
        while (beats) {
            beat.animateTo(SIGN_BEAT_SCALE, tween(SIGN_BEAT_MS))
            beat.animateTo(1f, tween(SIGN_BEAT_MS))
        }
        beat.animateTo(1f)
    }
    RankInsignia(
        rank,
        shield,
        modifier =
            Modifier.spill(shield * SIGN_ROOM)
                .offset(z = SIGN_Z)
                .padding(shield * SIGN_ROOM)
                .graphicsLayer {
                    scaleX = beat.value
                    scaleY = beat.value
                }
                .signTap(contentDescription, onClick = onClick),
    )
}

/**
 * Lets what follows be [room] bigger all around than the place it takes. What is raised off a panel is cut
 * off at its own edge, so it needs the room inside — and the panel, outside.
 */
private fun Modifier.spill(room: Dp): Modifier = layout { measurable, constraints ->
    val extra = room.roundToPx()
    val placeable = measurable.measure(constraints.offset(2 * extra, 2 * extra))
    layout(placeable.width - 2 * extra, placeable.height - 2 * extra) { placeable.place(-extra, -extra) }
}

private const val SIGN_BEAT_SCALE = 1.14f
private const val SIGN_BEAT_MS = 420

/** In front of everything on its panel. */
private val SIGN_Z = SUMMARY_LAYER_Z + SUMMARY_INNER_Z

/**
 * Makes a sign tappable without making it look like a button: it grows, to [hoverScale], under a ray,
 * a hand or the eyes, in place of the highlight that would give it a surface, and shrinks to
 * [SIGN_PRESS_SCALE] while pressed.
 */
@Composable
private fun Modifier.signTap(label: String, hoverScale: Float = SIGN_HOVER_SCALE, onClick: () -> Unit): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val size by animateFloatAsState(if (pressed) SIGN_PRESS_SCALE else 1f, label = "sign")
    return this.scale(size)
        .spatialHoverEffect { hover -> scale(if (hover.isActive) hoverScale else 1f) }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = { GameAudio.uiClick(); onClick() },
        )
        .controllerHapticFeedback(interactionSource = interactionSource)
        .semantics { contentDescription = label }
}

private const val SIGN_HOVER_SCALE = 1.1f
private const val SIGN_PRESS_SCALE = 0.92f
/** The room around a sign at the edge of its panel, in heights of its shield: what it grows by would be cut off. */
private const val SIGN_ROOM = 0.12f

/**
 * The player's [rank] floating by the intro's title: the insignia hanging off the start of a small
 * plate with its [name]. Tapped like a [RankSign]. Named [contentDescription] as well.
 */
@Composable
internal fun FloatingRankSign(rank: Rank, name: String, contentDescription: String, onClick: () -> Unit) {
    fun px(v: Float): Dp = fpx(v * FLOATING_SIGN_SCALE)
    val shape = RoundedCornerShape(50)
    val shield = px(126f)
    val height = px(84f)
    // All on one layer: the hover is drawn by the system, which would grow the plate and leave behind an
    // insignia on a layer of its own.
    Box(modifier = Modifier.roomToGrow(SIGN_HOVER_SCALE).signTap(contentDescription, onClick = onClick)) {
        Box(
            modifier =
                Modifier.padding(start = shield * (INSIGNIA_WIDTH / 2f), top = shield * INSIGNIA_MIDDLE - height / 2)
                    .height(height)
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                    .padding(start = wingReach(rank, shield) + px(10f), end = px(40f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name,
                style = TextStyle(fontFamily = wordsFont(), fontSize = fsp(44f * FLOATING_SIGN_SCALE)),
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
        RankInsignia(rank, shield)
    }
}

/**
 * Leaves room around what follows for it to grow to [scale] without being cut off at the panel's edge: twice
 * what it needs, as a panel is cut off right at its size. In shares of its own size, as a long name grows further.
 */
private fun Modifier.roomToGrow(scale: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val x = (placeable.width * (scale - 1f)).roundToInt()
    val y = (placeable.height * (scale - 1f)).roundToInt()
    layout(placeable.width + 2 * x, placeable.height + 2 * y) { placeable.place(x, y) }
}

/** A little bigger than the gear across the title. */
private const val FLOATING_SIGN_SCALE = 1.2f

/**
 * The player card's layout, on the summary's surface but wider: the [rank]'s insignia hanging off the
 * corner with a [heading] beside it, the [sections] — missions and badges, each on its own
 * [CardSection] — side by side, and the [button] under them.
 */
@Composable
internal fun CardPanel(
    rank: Rank,
    heading: @Composable RowScope.() -> Unit,
    sections: @Composable RowScope.() -> Unit,
    button: @Composable () -> Unit,
) {
    // The shield stands on the panel's corner and hides it. As much room at the other side, so the panel
    // keeps its middle.
    val side = CARD_SHIELD * (INSIGNIA_WIDTH / 2f) - CARD_SHIELD_IN
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * CARD_DRAWN, density.fontScale)) {
        Box {
            PanelSurface(
                width = CARD_PADDING * 2 + CARD_MISSIONS_WIDTH + CARD_GAP + CARD_BADGES_WIDTH,
                modifier = Modifier.padding(start = side, end = side, top = CARD_SHIELD * INSIGNIA_MIDDLE - CARD_SHIELD_IN),
            ) {
                Column(
                    modifier = Modifier.padding(CARD_PADDING).offset(z = SUMMARY_LAYER_Z),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(fpx(36f)),
                ) {
                    Row(
                        // Clear of the wings.
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(fpx(136f))
                                .padding(start = CARD_SHIELD_IN + wingReach(rank, CARD_SHIELD) - CARD_PADDING + fpx(20f)),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        content = heading,
                    )
                    Row(
                        modifier = Modifier.height(CARD_SECTION_HEIGHT),
                        horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
                        content = sections,
                    )
                    button()
                }
            }
            RankInsignia(rank, CARD_SHIELD, modifier = Modifier.offset(z = SIGN_Z))
        }
    }
}

/** The card's insignia: its shield's height, and how far in from the panel's corner its middle is, both ways. */
private val CARD_SHIELD = fpx(330f)
private val CARD_SHIELD_IN = fpx(44f)

private val CARD_PADDING = fpx(56f)
private val CARD_GAP = fpx(36f)
internal val CARD_MISSIONS_WIDTH = fpx(600f)
/** The badges' eight columns. */
internal val CARD_BADGES_WIDTH = fpx(1040f)
/** Room for three rows of badges and the one picked. */
private val CARD_SECTION_HEIGHT = fpx(750f)

/** The card's heading: the rank's [label] ("RANK 2") over its [name]. */
@Composable
internal fun CardHeading(label: String, name: String) {
    Column(verticalArrangement = Arrangement.spacedBy(fpx(2f))) {
        Text(text = label, style = summaryLabel(28f, FontWeight.SemiBold, tracking = 3.12f), color = LILAC)
        Text(
            text = name,
            style = TextStyle(fontFamily = wordsFont(), fontSize = fsp(72f)),
            color = Color.White,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** What the missions lead to, at the foot of theirs: [how] to get there, over the [goal]. */
@Composable
internal fun CardAim(how: String, goal: String) {
    Column(verticalArrangement = Arrangement.spacedBy(fpx(6f))) {
        Text(text = how, style = summaryLabel(26f, FontWeight.Medium), color = LILAC_TEXT)
        Text(text = goal, style = summaryLabel(30f, FontWeight.SemiBold), color = SCORE_SUN)
    }
}

/** A line at the other end of the heading: that the game is paused. */
@Composable
internal fun CardNote(text: String) {
    Text(text = text, style = summaryLabel(28f, FontWeight.Medium), color = LILAC_TEXT)
}

/** In place of the missions, at the top rank: a trophy over a [title], and [how] to go on from there. */
@Composable
internal fun CardTop(title: String, how: String, width: Dp) {
    Column(
        modifier = Modifier.width(width).fillMaxHeight().cardSection(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(fpx(28f), Alignment.CenterVertically),
    ) {
        MissionPicture(MissionIcon(R.drawable.art_badge_trophy), fpx(220f))
        Text(
            text = title,
            style = summaryLabel(40f, FontWeight.SemiBold).copy(textAlign = TextAlign.Center),
            color = SCORE_SUN,
        )
        Text(
            text = how,
            style = summaryLabel(30f, FontWeight.Medium).copy(textAlign = TextAlign.Center),
            color = LILAC_TEXT,
        )
    }
}

/** The surface of one part of the card. */
private fun Modifier.cardSection(): Modifier {
    val shape = RoundedCornerShape(fpx(44f))
    return clip(shape)
        .background(Color.White.copy(alpha = 0.06f))
        .border(fpx(2f), LILAC.copy(alpha = 0.18f), shape)
        .padding(horizontal = fpx(40f), vertical = fpx(36f))
}

/**
 * One part of the card, on a card of its own [width] wide: a small caps [title] with a [count] at the
 * other end, over its [content], spread down the room left.
 */
@Composable
internal fun CardSection(title: String, count: String, width: Dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.width(width).fillMaxHeight().cardSection()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = summaryLabel(28f, FontWeight.SemiBold, tracking = 3.12f), color = LILAC)
            Text(text = count, style = TextStyle(fontFamily = DISPLAY_FONT, fontSize = fsp(32f)), color = LILAC_TEXT)
        }
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(top = fpx(20f)),
            verticalArrangement = Arrangement.SpaceEvenly,
            content = content,
        )
    }
}

/** The hairline between a section's parts. */
@Composable
internal fun CardDivider() {
    Box(modifier = Modifier.fillMaxWidth().height(fpx(2f)).background(Color.White.copy(alpha = 0.12f)))
}

/**
 * A mission: its [icon], the same as over the HUD, then its [text] over a bar filled to [progress] (0–1)
 * and the [count] that stands for. Once [done], the bar is lime and has a tick.
 */
@Composable
internal fun CardMission(icon: MissionIcon, text: String, progress: Float, count: String, done: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(fpx(22f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MissionPicture(icon, fpx(76f))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(fpx(12f))) {
            Text(text = text, style = summaryLabel(30f, FontWeight.SemiBold), color = Color.White)
            CardProgress(progress, count, done)
        }
    }
}

/** A bar filled to [progress] (0–1), with [count] after it — and a tick once it is [done]. */
@Composable
private fun CardProgress(progress: Float, count: String, done: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(fpx(18f)), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier =
                Modifier.weight(1f).height(fpx(16f)).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
        ) {
            Box(
                modifier =
                    Modifier.fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(if (done) SolidColor(GO_LIME) else Brush.horizontalGradient(listOf(SCORE_SUN, SCORE_FLAME)))
            )
        }
        Text(text = count, style = TextStyle(fontFamily = DISPLAY_FONT, fontSize = fsp(30f)), color = if (done) GO_LIME else LILAC_TEXT)
        if (done) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = GO_LIME,
                modifier = Modifier.size(fpx(34f)),
            )
        }
    }
}

/** A row of [CardBadge]s across the badges' side of the card. */
@Composable
internal fun CardBadges(content: @Composable RowScope.() -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(fpx(8f)), content = content)
}

/** A badge to tap, named [label]: its medal, on a lit card while it is the [selected] one. */
@Composable
internal fun RowScope.CardBadge(
    badge: Badge,
    level: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(fpx(28f))
    Box(
        modifier =
            Modifier.weight(1f)
                .clip(shape)
                .background(Color.White.copy(alpha = if (selected) 0.16f else 0f))
                .then(if (selected) Modifier.border(fpx(3f), SCORE_SUN.copy(alpha = 0.8f), shape) else Modifier)
                .spatialHoverEffect()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = { GameAudio.uiClick(); onClick() },
                )
                .controllerHapticFeedback(interactionSource = interactionSource)
                .semantics {
                    contentDescription = label
                    this.selected = selected
                }
                .padding(vertical = fpx(6f)),
        contentAlignment = Alignment.Center,
    ) {
        BadgeMedal(badge, level, width = fpx(108f))
    }
}

/** How far a badge has got: a bar filled to [progress] (0–1), and the [count] it stands for. */
internal class BadgeProgress(val progress: Float, val count: String, val done: Boolean)

/**
 * The badge picked on the card: its medal, big, beside its [name], the [level] it is at, [how] to win
 * it and — for those that add up — its [progress]. Always the same size, whatever the badge.
 */
@Composable
internal fun CardBadgeDetail(
    badge: Badge,
    level: Int,
    name: String,
    levelName: String?,
    how: String,
    progress: BadgeProgress?,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth().height(fpx(200f)),
        horizontalArrangement = Arrangement.spacedBy(fpx(32f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BadgeMedal(badge, level, width = fpx(188f), modifier = Modifier.offset(z = SUMMARY_INNER_Z))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(fpx(8f))) {
            Row(horizontalArrangement = Arrangement.spacedBy(fpx(20f)), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    style = TextStyle(fontFamily = wordsFont(), fontSize = fsp(48f)),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
                if (levelName != null) {
                    Text(text = levelName, style = summaryLabel(26f, FontWeight.Bold, tracking = 3.12f), color = SCORE_SUN)
                }
            }
            Text(text = how, style = summaryLabel(30f, FontWeight.Medium), color = LILAC_TEXT)
            if (progress != null) CardProgress(progress.progress, progress.count, progress.done)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// A badge just won
// ---------------------------------------------------------------------------------------------

/**
 * A badge just won: its medal, big, standing on the top edge of a small panel with a [label], its
 * [name], its [levelName] and [how] it was won. The medal bounces in, with rays turning behind it and
 * stars flying off. The whole of it is one thing to tap, as the [hint] says; taps in the first
 * [BADGE_DEAF_MS] are let go, as they may be a clap still going.
 */
@Composable
internal fun BadgeWonCard(
    badge: Badge,
    level: Int,
    label: String,
    name: String,
    levelName: String,
    how: String,
    hint: String,
    onTap: () -> Unit,
) {
    val medal = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    var listening by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        launch {
            delay(BADGE_DEAF_MS)
            listening = true
        }
        delay(BADGE_MEDAL_AFTER_MS)
        launch { burst.animateTo(1f, tween(BADGE_BURST_MS, easing = LinearEasing)) }
        medal.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 180f))
    }
    Box(
        modifier = Modifier.signTap("$label $name", hoverScale = BADGE_HOVER_SCALE) { if (listening) onTap() },
        contentAlignment = Alignment.TopCenter,
    ) {
        PanelSurface(width = fpx(780f), modifier = Modifier.padding(top = BADGE_RAYS / 2f + fpx(10f))) {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .offset(z = SUMMARY_LAYER_Z)
                        .padding(start = fpx(56f), end = fpx(56f), top = fpx(230f), bottom = fpx(48f)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(fpx(10f)),
            ) {
                Text(text = label, style = summaryLabel(34f, FontWeight.SemiBold, tracking = 3.12f), color = LILAC)
                Text(
                    text = name,
                    style = TextStyle(fontFamily = wordsFont(), fontSize = fsp(76f), textAlign = TextAlign.Center),
                    color = Color.White,
                )
                Text(text = levelName, style = summaryLabel(34f, FontWeight.Bold, tracking = 3.12f), color = SCORE_SUN)
                Text(text = how, style = summaryLabel(34f, FontWeight.Medium).copy(textAlign = TextAlign.Center), color = LILAC_TEXT)
                Text(
                    text = hint,
                    style = summaryLabel(28f, FontWeight.Medium),
                    color = LILAC,
                    modifier = Modifier.padding(top = fpx(26f)),
                )
            }
        }
        // In front of the panel and its texts; the medal, in front of the rays in turn.
        Box(modifier = Modifier.offset(z = BADGE_RAYS_Z).size(BADGE_RAYS), contentAlignment = Alignment.Center) {
            WonRays { medal.value }
            WonStars(BADGE_RAYS) { burst.value }
            BadgeMedal(
                badge = badge,
                level = level,
                width = fpx(330f),
                modifier =
                    // With room for it to bounce past its size.
                    Modifier.spill(BADGE_MEDAL_ROOM).offset(z = BADGE_MEDAL_Z).padding(BADGE_MEDAL_ROOM).graphicsLayer {
                        scaleX = medal.value
                        scaleY = medal.value
                        rotationZ = (1f - medal.value) * -50f
                    },
            )
        }
    }
}

/** Rays turning slowly behind something just won, as big as [shown] says, up to filling their room. */
@Composable
private fun BoxScope.WonRays(shown: () -> Float) {
    val turn by rememberInfiniteTransition(label = "rays").animateFloat(0f, 360f, infiniteRepeatable(tween(BADGE_RAYS_TURN_MS, easing = LinearEasing)), label = "turn")
    Box(
        modifier =
            Modifier.align(Alignment.Center)
                .fillMaxHeight()
                .aspectRatio(1f)
                .graphicsLayer {
                    val size = shown().coerceIn(0f, 1f)
                    rotationZ = turn
                    alpha = size
                    scaleX = size
                    scaleY = size
                }
                .drawBehind { drawRays() }
    )
}

/** Stars flying off the middle of a room [reach] across, as [burst] goes from 0 to 1. */
@Composable
private fun WonStars(reach: Dp, burst: () -> Float) {
    for (i in 0 until BADGE_STARS) {
        Image(
            painterResource(if (i % 2 == 0) R.drawable.particle_star else R.drawable.particle_sparkle),
            contentDescription = null,
            modifier =
                Modifier.size(fpx(if (i % 2 == 0) 64f else 48f)).graphicsLayer {
                    val p = burst()
                    val angle = 2f * PI.toFloat() * (i + 0.5f) / BADGE_STARS
                    val away = reach.toPx() * (0.16f + 0.34f * easeOut(p))
                    translationX = cos(angle) * away
                    translationY = sin(angle) * away
                    rotationZ = 90f * p
                    alpha = if (p == 0f) 0f else 1f - p * p
                },
        )
    }
}

/** Golden rays from the middle, fading out toward the ends. */
private fun DrawScope.drawRays() {
    val reach = size.minDimension / 2f
    val light = Brush.radialGradient(listOf(SCORE_SUN.copy(alpha = 0.75f), SCORE_FLAME.copy(alpha = 0f)), center, reach)
    val half = PI.toFloat() / BADGE_RAY_COUNT / 2f
    for (i in 0 until BADGE_RAY_COUNT) {
        val angle = 2f * PI.toFloat() * i / BADGE_RAY_COUNT
        drawPath(
            Path().apply {
                moveTo(center.x, center.y)
                lineTo(center.x + cos(angle - half) * reach, center.y + sin(angle - half) * reach)
                lineTo(center.x + cos(angle + half) * reach, center.y + sin(angle + half) * reach)
                close()
            },
            light,
        )
    }
}

/** How far across the rays reach, how many there are, and how long they take to go round. */
private val BADGE_RAYS = fpx(620f)
/** How far the rays float off the panel, and the medal off the rays. */
private val BADGE_RAYS_Z = SUMMARY_LAYER_Z + 14.dp
private val BADGE_MEDAL_Z = 22.dp
private val BADGE_MEDAL_ROOM = fpx(90f)
private const val BADGE_RAY_COUNT = 12
private const val BADGE_RAYS_TURN_MS = 24_000
/** The medal comes in once the panel is nearly up; then stars fly off it. */
private const val BADGE_MEDAL_AFTER_MS = 300L
private const val BADGE_STARS = 10
private const val BADGE_BURST_MS = 900
private const val BADGE_DEAF_MS = 800L
/** It is big: pointed at, it only grows a little. */
private const val BADGE_HOVER_SCALE = 1.03f

/**
 * What a finished round did for the missions: a [title] over the [rows], each a [MissionRow]. The whole of
 * it is one thing to tap, as the [hint] says.
 */
@Composable
internal fun MissionsDoneCard(title: String, hint: String, onTap: () -> Unit, rows: @Composable ColumnScope.() -> Unit) {
    Box(modifier = Modifier.signTap(title, hoverScale = 1f, onClick = onTap)) {
        PanelSurface(width = fpx(960f)) {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .offset(z = SUMMARY_LAYER_Z)
                        .padding(start = fpx(72f), end = fpx(72f), top = fpx(56f), bottom = fpx(48f)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(fpx(40f)),
            ) {
                Text(
                    text = title,
                    style = TextStyle(fontFamily = wordsFont(), fontSize = fsp(80f), textAlign = TextAlign.Center),
                    color = Color.White,
                )
                rows()
                Text(text = hint, style = summaryLabel(28f, FontWeight.Medium), color = LILAC)
            }
        }
    }
}

/**
 * Something to know before playing on: its pictures, [art], side by side over a [title] and the [text] that explains it.
 * The whole of it is one thing to tap, as the [hint] says.
 */
@Composable
internal fun TipCard(@DrawableRes art: IntArray, title: String, text: String, hint: String, onTap: () -> Unit) {
    Box(modifier = Modifier.signTap(title, hoverScale = 1f, onClick = onTap)) {
        PanelSurface(width = fpx(860f)) {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .offset(z = SUMMARY_LAYER_Z)
                        .padding(start = fpx(72f), end = fpx(72f), top = fpx(48f), bottom = fpx(48f)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(fpx(20f)),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(fpx(40f))) {
                    for (picture in art) Image(painterResource(picture), contentDescription = null, modifier = Modifier.size(fpx(190f)))
                }
                Text(
                    text = title,
                    style = TextStyle(fontFamily = wordsFont(), fontSize = fsp(80f), textAlign = TextAlign.Center),
                    color = Color.White,
                )
                Text(text = text, style = summaryLabel(38f, FontWeight.Medium).copy(textAlign = TextAlign.Center), color = LILAC_TEXT)
                Text(
                    text = hint,
                    style = summaryLabel(28f, FontWeight.Medium),
                    color = LILAC,
                    modifier = Modifier.padding(top = fpx(20f)),
                )
            }
        }
    }
}

/**
 * The rank going up: once [shown], the insignia of the new [rank] springs out on the top edge of a small
 * panel, with rays and stars. A [label], the rank's [name] and its [number]. The whole of it is one thing to
 * tap, as the [hint] says.
 */
@Composable
internal fun RankUpCard(
    rank: Rank,
    shown: Boolean,
    label: String,
    name: String,
    number: String,
    hint: String,
    onTap: () -> Unit,
) {
    val fresh = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    LaunchedEffect(shown) {
        if (!shown) return@LaunchedEffect
        launch { burst.animateTo(1f, tween(BADGE_BURST_MS, easing = LinearEasing)) }
        fresh.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 180f))
    }
    Box(modifier = Modifier.signTap("$label $name", hoverScale = 1f, onClick = onTap), contentAlignment = Alignment.TopCenter) {
        PanelSurface(width = fpx(780f), modifier = Modifier.padding(top = RANK_RAYS / 2f + fpx(10f))) {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .offset(z = SUMMARY_LAYER_Z)
                        .padding(start = fpx(40f), end = fpx(40f), top = fpx(236f), bottom = fpx(48f)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(fpx(10f)),
            ) {
                Text(text = label, style = summaryLabel(34f, FontWeight.SemiBold, tracking = 3.12f), color = LILAC)
                Text(
                    text = name,
                    style = TextStyle(fontFamily = wordsFont(), fontSize = fsp(80f), textAlign = TextAlign.Center),
                    color = Color.White,
                )
                Text(text = number, style = summaryLabel(34f, FontWeight.Bold, tracking = 3.12f), color = SCORE_SUN)
                Text(
                    text = hint,
                    style = summaryLabel(28f, FontWeight.Medium),
                    color = LILAC,
                    modifier = Modifier.padding(top = fpx(26f)),
                )
            }
        }
        // In front of the panel and its texts; the insignia, in front of the rays in turn.
        Box(modifier = Modifier.offset(z = BADGE_RAYS_Z).size(RANK_STAGE, RANK_RAYS), contentAlignment = Alignment.Center) {
            WonRays { fresh.value }
            WonStars(RANK_RAYS) { burst.value }
            Box(modifier = Modifier.offset(z = BADGE_MEDAL_Z).size(RANK_STAGE, RANK_RAYS), contentAlignment = Alignment.Center) {
                RankInsignia(
                    rank,
                    RANK_SHIELD,
                    modifier =
                        // Its shield's middle, not its room's, on the panel's edge.
                        Modifier.absoluteOffset(y = RANK_SHIELD * (INSIGNIA_HEIGHT / 2f - INSIGNIA_MIDDLE)).graphicsLayer {
                            scaleX = fresh.value
                            scaleY = fresh.value
                            alpha = fresh.value.coerceIn(0f, 1f)
                        },
                )
            }
        }
    }
}

/** The insignia's shield, the rays behind it, and the room its wings spring out into. */
private val RANK_SHIELD = fpx(300f)
private val RANK_RAYS = fpx(760f)
private val RANK_STAGE = fpx(1100f)
