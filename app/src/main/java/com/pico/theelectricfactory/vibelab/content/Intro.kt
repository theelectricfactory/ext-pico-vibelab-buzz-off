package com.pico.theelectricfactory.vibelab.content

import com.pico.theelectricfactory.vibelab.R
import androidx.compose.runtime.Composable
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import kotlin.math.exp

/** Marks the intro fly: squashing it starts the game instead of scoring. */
internal class IntroComponent : Component()

/** The `AttachmentPanel` id of the "Clap it!" prompt. */
internal const val INTRO_PROMPT_ID = "intro_prompt"

/** The intro's bubble. Content only — the look is `StartPrompt`. */
@Composable
internal fun IntroPrompt() {
    StartPrompt(title = tr(R.string.intro_title), hint = tr(R.string.intro_hint))
}

/** Puts the "Clap it!" bubble over [fly], the intro fly, for [IntroPromptSystem] to keep it there. */
internal class IntroPromptComponent(val fly: Entity) : Component()

/**
 * Keeps the "Clap it!" bubble hovering [INTRO_PROMPT_ABOVE] over the intro fly, facing the user's
 * head. It trails the fly — closing [INTRO_PROMPT_FOLLOW] of the gap per second — so it bobs gently
 * along with it instead of copying every jink. Stops once the intro is over, so a bubble popping out
 * stays where it was rather than following the squashed fly down.
 */
internal class IntroPromptSystem : System() {
    override fun update(context: SceneUpdateContext) {
        if (Game.phase != GamePhase.INTRO) return
        val prompts =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(IntroPromptComponent::class.java))
        for (prompt in prompts) {
            val fly = prompt.components[IntroPromptComponent::class.java]?.fly ?: continue
            val flyAt = fly.components[TransformComponent::class.java]?.position ?: continue
            val transform = prompt.components[TransformComponent::class.java] ?: continue
            val target = introPromptSpot(flyAt)
            val blend = 1f - exp(-INTRO_PROMPT_FOLLOW * context.deltaTime)
            transform.position = transform.position + (target - transform.position) * blend
            faceHead(prompt, transform)
        }
    }
}

/** Where the bubble sits for a fly at [flyAt]: straight above it. */
internal fun introPromptSpot(flyAt: Vector3): Vector3 = flyAt + Vector3(0f, INTRO_PROMPT_ABOVE, 0f)

/** How far above the fly the bubble's centre hovers, in meters: a little under the design's 25 cm. */
private const val INTRO_PROMPT_ABOVE = 0.125f

/** How quickly the bubble catches up with the fly, per second; lower lags and bobs more. */
private const val INTRO_PROMPT_FOLLOW = 3f

/** Marks an entity that turns to face the user's head every frame; see [FaceHeadSystem]. */
internal class FaceHeadComponent : Component()

/** Keeps every [FaceHeadComponent] entity facing the user's head, as they move. */
internal class FaceHeadSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val facing =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(FaceHeadComponent::class.java))
        for (entity in facing) {
            val transform = entity.components[TransformComponent::class.java] ?: continue
            faceHead(entity, transform)
        }
    }
}

/**
 * Where the intro fly buzzes: about 50 × 30 × 25 cm, some 60 cm in front of the user, from a little
 * under their eyes down to chest height — always in view and within a comfortable reach for a clap.
 * Placed from where their head is as the intro opens ([anchorIntro]); this is a standing user's.
 */
internal var INTRO_ZONE =
    BoxZone(min = Vector3(-0.25f, 1.25f, -0.725f), max = Vector3(0.25f, 1.55f, -0.475f))

/** The intro fly's flight: the game fly's buzz, but slower and calmer, so the first clap is easy. */
internal val INTRO_FLIGHT = FlightStyle.Buzz(cruiseSpeed = 0.08f, steering = 1.5f, wobbleSpeed = 0.04f)

