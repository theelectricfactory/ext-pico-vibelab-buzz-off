package com.pico.theelectricfactory.vibelab.content

import androidx.annotation.DrawableRes
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.haptic.controllerHapticFeedback
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.layout.offset
import com.pico.spatial.ui.foundation.layout.zOffset
import com.pico.theelectricfactory.vibelab.R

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
 * the end, each named by its label for accessibility.
 * `Hud.kt` gives it its numbers, its actions and its motion.
 */
@Composable
internal fun HudBar(
    lives: Float,
    maxLives: Int,
    score: String,
    time: String,
    scoreLabel: String,
    settingsLabel: String,
    restartLabel: String,
    leaveLabel: String,
    onSettings: () -> Unit,
    onRestart: () -> Unit,
    onLeave: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val lastLife = lives in 0.01f..1f
    Row(
        modifier =
            Modifier.clip(shape)
                .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                .border(
                    width = if (lastLife) hpx(5f) else hpx(4f),
                    color = if (lastLife) DANGER_RED.copy(alpha = 0.9f) else LILAC.copy(alpha = 0.55f),
                    shape = shape,
                )
                .padding(hpx(20f)),
        horizontalArrangement = Arrangement.spacedBy(hpx(24f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // As much room before the timer as after the last heart, so the pill's two ends match.
        HudCell(contentPadding = hpx(64f), endPadding = hpx(40f), fill = null) {
            Icon(
                painter = painterResource(R.drawable.ic_timer),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(hpx(52f)),
            )
            Text(text = time, style = TextStyle(fontFamily = DISPLAY_FONT, fontSize = hsp(64f)), color = Color.White)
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
        // Room after the buttons to roughly match the room before the timer, so the pill's two ends match.
        HudCell(contentPadding = hpx(24f), endPadding = hpx(56f), fill = null, spacing = HUD_BUTTON_SPACING) {
            HudIconButton(R.drawable.ic_settings, contentDescription = settingsLabel, onClick = onSettings)
            HudIconButton(R.drawable.ic_replay, contentDescription = restartLabel, onClick = onRestart)
            HudIconButton(R.drawable.ic_leave, contentDescription = leaveLabel, onClick = onLeave)
        }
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
 * panel's settings gear, which in the button row squeezed the buttons' labels onto two lines.
 */
@Composable
internal fun SummaryPanel(corner: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(fpx(64f))
    Box(
        modifier =
            Modifier.width(fpx(960f))
                .clip(shape)
                .background(Brush.verticalGradient(listOf(GRAPE_TOP, GRAPE_BOTTOM)))
                .border(fpx(3f), LILAC.copy(alpha = 0.45f), shape)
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
}

/** The three species side by side and overlapping, fly and wasp tilted outward. */
@Composable
internal fun SummaryBugs() {
    Row(
        modifier = Modifier.offset(z = SUMMARY_LAYER_Z),
        horizontalArrangement = Arrangement.spacedBy(fpx(-24f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BugArt(R.drawable.art_bug_fly, fpx(110f), tilt = -10f)
        BugArt(R.drawable.art_bug_mosquito, fpx(130f), tilt = 0f)
        BugArt(R.drawable.art_bug_wasp, fpx(110f), tilt = 10f)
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
 * summary's scale, since it hangs about twice as far away.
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

private const val FLOATING_BUTTON_SCALE = 2.2f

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
