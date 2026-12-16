package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.resource.AudioResource
import kotlin.math.exp

private const val TAG = "InsectBuzz"

/** The buzz a mosquito makes while it attacks: one of these, at random, each attack. */
private val MOSQUITO_BUZZ = listOf("asset://audio/mosquito.wav", "asset://audio/mosquito2.wav")

/** A wasp's. */
private val WASP_BUZZ = listOf("asset://audio/wasp1.wav", "asset://audio/wasp2.wav")

/** The intro fly's, from the moment it flies in until it is squashed. */
private const val FLY_BUZZ = "asset://audio/fly.wav"

/**
 * The insects' own buzzing, heard from where they are through the SDK's object audio — full 3D
 * position and distance falloff — and looped for as long as it lasts: a mosquito's or a wasp's while
 * it attacks, and the intro fly's.
 *
 * Only one insect attacks at a time ([StrikeToken]), so one emitter per sound serves: [InsectBuzzSystem]
 * moves it onto the insect every frame. Each loads its own copy of its sound, since every resource
 * backs exactly one player. Every sound must be mono. Built on the main thread under the insects'
 * parent; call [release] when the Stage goes away.
 */
internal class InsectBuzz(parent: Entity) {
    /** A looping sound on an emitter of its own, and how loud it is now, 0–1, as it fades. */
    class Voice(val name: String, val emitter: Entity, val player: AudioPlayerController) {
        var volume = 0f
        var playing = false
    }

    private val resources = mutableListOf<AudioResource>()
    val mosquito: List<Voice>
    val wasp: List<Voice>
    val fly: Voice?

    init {
        fun voice(sound: String): Voice? =
            runCatching {
                    val resource = AudioResource.load("buzz_$sound", sound, LoadType.FROM_ASSETS).also { resources += it }
                    val emitter = Entity()
                    emitter.components[ObjectAudioComponent::class.java] = ObjectAudioComponent()
                    parent.addChild(emitter)
                    val player = emitter.prepareAudio(resource)
                    if (!player.valid) return@runCatching null
                    player.setLoop(true)
                    Voice(sound.substringAfterLast('/'), emitter, player)
                }
                .onFailure { Log.w(TAG, "Buzz $sound unavailable", it) }
                .getOrNull()
        mosquito = MOSQUITO_BUZZ.mapNotNull(::voice)
        wasp = WASP_BUZZ.mapNotNull(::voice)
        fly = voice(FLY_BUZZ)
    }

    /** The app went to the background: everything falls silent, and starts afresh on return. */
    fun silence() {
        (mosquito + wasp + listOfNotNull(fly)).forEach { voice ->
            voice.player.silence()
            voice.playing = false
            voice.volume = 0f
        }
    }

    fun release() {
        (mosquito + wasp + listOfNotNull(fly)).forEach { voice ->
            voice.player.close()
            voice.emitter.destroy()
        }
        resources.forEach { it.close() }
    }
}

/** The buzz in play, for [InsectBuzzSystem]; set by the Stage while it runs. */
internal object InsectBuzzInput {
    @Volatile var buzz: InsectBuzz? = null
}

/**
 * Plays each insect's buzz from where it is. The attacker — the striker [StrikeToken] sent, from the
 * moment it heads for the user to the end of its lunge — gets its type's buzz, one of two at random
 * per attack, fading out as it recovers, or at once when it is squashed or called off. The intro fly
 * buzzes from the moment it flies in until it is squashed, and the intro's mosquito and wasp from the
 * moment they fly in to circle the title until they have flown off past the user — on the first of
 * their type's attack voices, free then: nothing attacks during the intro.
 */
internal class InsectBuzzSystem : System() {
    /** The insect each voice is on now, so a new attacker starts its own buzz from the top. */
    private var attacker: Entity? = null
    private var attackVoice: InsectBuzz.Voice? = null

    override fun update(context: SceneUpdateContext) {
        val buzz = InsectBuzzInput.buzz ?: return
        val dt = context.deltaTime
        // Sounds off, or the round paused under the settings: every buzz stops outright — volume 0
        // alone does not silence object audio — and none starts until they are back on.
        if (GameAudio.effectsGain() == 0f) {
            (buzz.mosquito + buzz.wasp + listOfNotNull(buzz.fly)).forEach(::stop)
            return
        }
        updateAttack(context, buzz, dt)
        updateFly(context, buzz, dt)
        updateIntro(context, buzz, dt)
    }

    private fun updateIntro(context: SceneUpdateContext, buzz: InsectBuzz, dt: Float) {
        val circling = context.scene.queryEntity(EntityQueryCondition.hasComponent(TitleOrbitComponent::class.java))
        for ((type, voices) in listOf(InsectType.MOSQUITO to buzz.mosquito, InsectType.WASP to buzz.wasp)) {
            val voice = voices.firstOrNull() ?: continue
            val insect =
                circling.firstOrNull { insect ->
                    insect.components[InsectComponent::class.java]?.type == type &&
                        insect.components[TitleOrbitComponent::class.java]?.stage != OrbitStage.WAITING
                }
            if (insect != null) {
                follow(voice, insect, target = 1f, fade = BUZZ_FADE_IN, dt)
            } else if (voice !== attackVoice) {
                // Gone — flown off and shrunk away — or not in yet. An attack's voice is its own.
                stop(voice)
            }
        }
    }

    private fun updateAttack(context: SceneUpdateContext, buzz: InsectBuzz, dt: Float) {
        val flyers = context.scene.queryEntity(EntityQueryCondition.hasComponent(FlightComponent::class.java))
        val striking =
            flyers.firstOrNull { insect ->
                val flight = insect.components[FlightComponent::class.java]
                flight != null && flight.style is FlightStyle.Strike && flight.strikeStage in BUZZING
            }
                // A tutorial mosquito or wasp in front of the user buzzes as an attacker does — the ones
                // that come alone, not the swarm, and not once it flies off.
                ?: flyers.firstOrNull { insect ->
                    val tutorial = insect.components[TutorialComponent::class.java]
                    val type = insect.components[InsectComponent::class.java]?.type
                    tutorial != null && tutorial.buzzes && tutorial.move != TutorialMove.LEAVING &&
                        (type == InsectType.MOSQUITO || type == InsectType.WASP)
                }
        if (striking !== attacker) {
            // A different attacker, or none: the old buzz stops, and a new one starts from the top.
            attackVoice?.let(::stop)
            attacker = striking
            attackVoice =
                striking?.components?.get(InsectComponent::class.java)?.type?.let { type ->
                    when (type) {
                        InsectType.MOSQUITO -> buzz.mosquito
                        InsectType.WASP -> buzz.wasp
                        else -> emptyList()
                    }.randomOrNull()
                }
        }
        val voice = attackVoice ?: return
        val insect = attacker ?: return
        val recovering = insect.components[FlightComponent::class.java]?.strikeStage == StrikeStage.RECOVER
        follow(voice, insect, target = if (recovering) 0f else 1f, fade = if (recovering) BUZZ_FADE_OUT else BUZZ_FADE_IN, dt)
    }

    private fun updateFly(context: SceneUpdateContext, buzz: InsectBuzz, dt: Float) {
        val voice = buzz.fly ?: return
        val fly =
            context.scene
                .queryEntity(
                    EntityQueryCondition.hasComponent(InsectComponent::class.java)
                        .and(!EntityQueryCondition.hasComponent(SquashingComponent::class.java))
                )
                .firstOrNull { insect ->
                    val intro = insect.components.has(IntroComponent::class.java)
                    // Circling the title, it buzzes once it has flown in, not while it waits unseen.
                    val orbit = insect.components[TitleOrbitComponent::class.java]
                    val tutorial = insect.components[TutorialComponent::class.java]?.let { it.buzzes && it.move != TutorialMove.LEAVING } == true
                    insect.components[InsectComponent::class.java]?.type == InsectType.FLY &&
                        (intro || tutorial || (orbit != null && orbit.stage != OrbitStage.WAITING))
                }
        if (fly == null) {
            stop(voice)
            return
        }
        follow(voice, fly, target = 1f, fade = BUZZ_FADE_IN, dt)
    }

    /** Keeps [voice] on [insect] and eases its volume toward [target], starting it if it is not on. */
    private fun follow(voice: InsectBuzz.Voice, insect: Entity, target: Float, fade: Float, dt: Float) {
        val position = insect.components[TransformComponent::class.java]?.position ?: return
        voice.emitter.components[TransformComponent::class.java]?.position = position
        if (!voice.playing && target > 0f) {
            voice.player.rewind()
            voice.player.setVolume(0f)
            // Set again on every start: a loop set only once, when the voice was made, may not survive
            // the stop at the end of the last attack.
            voice.player.setLoop(true)
            voice.player.play()
            voice.playing = true
        } else if (voice.playing && target > 0f && voice.player.isCompleted()) {
            // It ran out though it should loop: on again from the top, for as long as the insect buzzes.
            Log.w(TAG, "Buzz ${voice.name} ended while looping; restarting it")
            voice.player.setLoop(true)
            voice.player.seekTo(0)
            voice.player.play()
        }
        if (!voice.playing) return
        voice.volume += (target - voice.volume) * (1f - exp(-dt / fade))
        if (target == 0f && voice.volume < BUZZ_SILENT) {
            stop(voice)
            return
        }
        // Silent, still running, while sounds are off or the round is paused under the settings.
        voice.player.setVolume((voice.volume * GameAudio.effectsGain()).coerceIn(0f, 1f))
    }

    private fun stop(voice: InsectBuzz.Voice) {
        if (!voice.playing) return
        // Paused, not stopped: see rewind() in Sounds.kt.
        voice.player.silence()
        voice.playing = false
        voice.volume = 0f
    }
}

/** An attack buzzes from the moment the striker heads for the user until it has recovered from the lunge. */
private val BUZZING =
    setOf(StrikeStage.APPROACH, StrikeStage.TAUNT, StrikeStage.WINDUP, StrikeStage.LUNGE, StrikeStage.RECOVER)

/** How quickly a buzz swells in, and dies away as the attacker recovers, in seconds. */
private const val BUZZ_FADE_IN = 0.15f
private const val BUZZ_FADE_OUT = 0.25f

/** Below this a fading buzz is stopped outright. */
private const val BUZZ_SILENT = 0.02f
