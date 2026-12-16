package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val TAG = "Sounds"

/** "Good" when a squash scores, "Wrong" when it costs. Plain stereo, not placed in the room. */
private val GOOD_SOUNDS = listOf("audio/Good.wav", "audio/Good2.wav", "audio/Good3.wav")
private const val WRONG_SOUND = "audio/Wrong.wav"

/**
 * The round is over: [BUG_MASTER_SOUND] when the rank went up or it beat the best score, [GAME_OVER_SOUND]
 * when not. Plain stereo.
 */
private const val BUG_MASTER_SOUND = "audio/BugMaster.wav"
private const val GAME_OVER_SOUND = "audio/GameOver.wav"

/** A power-up tapped: the moment it is set off. Plain stereo: the tap is the user's own, like a click. */
private const val POWER_UP_ACTIVATION_SOUND = "audio/PowerUpActivation.wav"

/**
 * A mission completed, and a badge won: rising mallet notes, in the music's own key and tempo. Plain stereo.
 */
private const val MISSION_DONE_SOUND = "audio/MissionDone.wav"
private const val BADGE_WON_SOUND = "audio/BadgeWon.wav"

/** A tap on any panel button: a soft, toy-like squeeze. Not placed in the room: the click is the user's own. */
private const val CLICK_SOUND = "audio/tap.wav"

/** A small panel coming in by itself: a soft pop. */
private const val POP_SOUND = "audio/Pop.wav"

/** A sting landing. Plain stereo too: it happens on the user's own face, so it comes from nowhere. */
private const val STING_SOUND = "audio/Sting.wav"

/**
 * The background music once the game starts, 170 BPM in C, made with ElevenLabs: a 22-second build-up
 * played once, then 48 bars (about 68 seconds) looped. The loop is marked in the file's `smpl` chunk.
 */
private const val GAME_MUSIC = "audio/bugsSong.wav"

/**
 * The intro's music, until the game starts, and again from the end of each round to the next: lighter than the game's, in its key and at its tempo,
 * made with ElevenLabs. Its first 8 bars play once, then 24 bars (about 34 seconds) loop, marked in
 * its `smpl` chunk like the game's.
 */
private const val INTRO_MUSIC = "audio/introSong.wav"

/**
 * The squash itself, heard from where the insect was hit: one of five, at random, so a run of
 * squashes does not sound like the same one over and over. Each must be mono: object audio is mono only.
 */
private val SQUASH_SOUNDS = (1..5).map { "asset://audio/squash$it.wav" }

/**
 * A power-up turning up, heard from where it appears — it may be behind the user. Must be mono:
 * object audio plays mono only.
 */
private const val POWER_UP_APPEAR_SOUND = "asset://audio/PowerUpAppear.wav"

/**
 * The sounds a squash makes. [InsectSquashSystem] calls [squash]; the Stage hands over the two
 * players for as long as it is running, since systems are created by the SDK with no arguments.
 */
internal object GameAudio {
    @Volatile var feedback: FeedbackSounds? = null
    @Volatile var squashes: PlacedSounds? = null
    @Volatile var powerUpArrivals: PlacedSounds? = null
    @Volatile var music: BackgroundMusic? = null

    /**
     * The level for sounds that keep playing — the buzzing, a power-up's sound while it works: the
     * sounds' slider ([Settings.soundsGain]), or 0 when the round is paused under the settings or the
     * confirm panel.
     */
    fun effectsGain(): Float = if (Game.paused) 0f else Settings.soundsGain()

    /**
     * The player turned the sounds off: every sound effect sounding right now stops at once — not only
     * the ones to come. The buzzing and the power-ups' sounds follow [effectsGain] on the next frame.
     * The music is not an effect and plays on.
     */
    fun silenceEffects() {
        feedback?.stopAll()
        squashes?.stopAll()
        powerUpArrivals?.stopAll()
    }

    /** The intro is over: from here on, the game's music. */
    fun gameStarted() {
        music?.start()
    }

    /** A fresh round — restart or play again: the game's music from its top. */
    fun roundRestarted() {
        music?.restart()
    }

    /** The round is over: the intro's music, until the next one. */
    fun betweenRounds() {
        music?.playIntro()
    }

    /** The squash itself, from [position] in the insects' parent space: the moment of the hit. */
    fun squashAt(position: Vector3) {
        squashes?.playAt(position)
    }

    /** A power-up turning up at [position], in the insects' parent space. */
    fun powerUpAppeared(position: Vector3) {
        powerUpArrivals?.playAt(position)
    }

    /**
     * Good or Wrong for [points]: played with the points badge, at the hit. The round's [firstGood] bug
     * squashed gets Game Over instead, so the first mistake really lands.
     */
    fun scored(points: Int, chain: Int = 1, firstGood: Boolean = false) {
        if (firstGood) feedback?.playRoundEnd(record = false) else feedback?.play(good = points >= 0, chain = chain)
    }

    /**
     * The round is over, as the game-over panel shows it: Bug Master when it beat the best score
     * ([record]), Game Over when not.
     */
    fun roundEnded(record: Boolean) {
        feedback?.playRoundEnd(record)
    }

    /** A power-up was tapped and set off; its own sound for as long as it works follows from [PowerUpSounds]. */
    fun powerUpActivated() {
        feedback?.playActivation()
    }

    /** A mission was completed, in the middle of a round. */
    fun missionDone() {
        feedback?.playMissionDone()
    }

    /** A badge just won is being shown. */
    fun badgeWon() {
        feedback?.playBadgeWon()
    }

    /** The rank goes up, the new insignia in: Bug Master. The game-over panel then comes in without a sound. */
    fun rankUp() {
        feedback?.playRoundEnd(record = true)
    }

    /** Something small came in by itself: the missions, the tutorial's bubble. */
    fun poppedIn() {
        feedback?.playPop()
    }

    /** A panel button was tapped. */
    fun uiClick() {
        feedback?.playClick()
    }

    /** A sting landing that costs [lives]: deeper for a wasp's whole life, higher for a mosquito's half. */
    fun stung(lives: Float) {
        feedback?.playSting(rate = if (lives >= 1f) WASP_STING_RATE else MOSQUITO_STING_RATE)
    }
}

/**
 * Good and Wrong, through Android's `SoundPool`: the SDK recommends it for short sounds that need no
 * position. Both are decoded up front so they play at once; a play before loading finishes is
 * silently skipped. Call [release] when the Stage goes away.
 */
internal class FeedbackSounds(context: Context) {
    private val pool =
        SoundPool.Builder()
            .setMaxStreams(MAX_FEEDBACK_STREAMS)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()

    /** The three takes on Good, one at random each time, never the same twice running. */
    private val good = GOOD_SOUNDS.map { load(context, it) }.filter { it != 0 }
    private var lastGood = -1
    private val wrong = load(context, WRONG_SOUND)
    private val sting = load(context, STING_SOUND)
    private val click = load(context, CLICK_SOUND)
    private val pop = load(context, POP_SOUND)
    private val activation = load(context, POWER_UP_ACTIVATION_SOUND)
    private val missionDone = load(context, MISSION_DONE_SOUND)
    private val badgeWon = load(context, BADGE_WON_SOUND)
    private val bugMaster = load(context, BUG_MASTER_SOUND)
    private val gameOver = load(context, GAME_OVER_SOUND)
    /** The streams started, so [stopAll] can cut them short; a few at most, as the pool's own limit. */
    private val streams = ArrayDeque<Int>()

    /** Plays [id] and remembers its stream. */
    private fun start(id: Int, volume: Float, rate: Float) {
        val level = volume * Settings.soundsGain()
        val stream = pool.play(id, level, level, 1, 0, rate)
        if (stream == 0) return
        streams.addLast(stream)
        while (streams.size > MAX_FEEDBACK_STREAMS) streams.removeFirst()
    }

    /** Everything this pool is sounding stops now. */
    fun stopAll() {
        streams.forEach(pool::stop)
        streams.clear()
    }

    /** Good or Wrong; a combo's [chain] plays Good higher with each bad bug in a row, the classic rising combo. */
    fun play(good: Boolean, chain: Int = 1) {
        if (!Settings.soundsOn) return
        val id = if (good) nextGood() else wrong
        val rate = if (good) (1f + COMBO_PITCH_STEP * (chain - 1).coerceAtLeast(0)).coerceAtMost(COMBO_PITCH_MAX) else 1f
        if (id != 0) start(id, SCORE_VOLUME, rate)
    }

    private fun nextGood(): Int {
        if (good.isEmpty()) return 0
        val pick = good.indices.filter { it != lastGood || good.size == 1 }.random()
        lastGood = pick
        return good[pick]
    }

    fun playRoundEnd(record: Boolean) {
        if (!Settings.soundsOn) return
        val id = if (record) bugMaster else gameOver
        if (id != 0) start(id, 1f, 1f)
    }

    fun playActivation() {
        if (!Settings.soundsOn) return
        if (activation != 0) start(activation, 1f, 1f)
    }

    fun playMissionDone() {
        if (!Settings.soundsOn) return
        if (missionDone != 0) start(missionDone, 1f, 1f)
    }

    fun playBadgeWon() {
        if (!Settings.soundsOn) return
        if (badgeWon != 0) start(badgeWon, 1f, 1f)
    }

    fun playPop() {
        if (!Settings.soundsOn) return
        if (pop != 0) start(pop, 1f, 1f)
    }

    fun playClick() {
        if (!Settings.soundsOn) return
        if (click != 0) start(click, 1f, 1f)
    }

    /** The sting sound at playback [rate]: below 1 is slower and deeper, above 1 faster and higher. */
    fun playSting(rate: Float) {
        if (!Settings.soundsOn) return
        if (sting != 0) start(sting, 1f, rate)
    }

    fun release() = pool.release()

    private fun load(context: Context, path: String): Int =
        runCatching { context.assets.openFd(path).use { pool.load(it, 1) } }
            .onFailure { Log.w(TAG, "Sound $path unavailable", it) }
            .getOrDefault(0)
}

/**
 * The background music: [INTRO_MUSIC] on a loop through the intro and between rounds, [GAME_MUSIC] on a
 * loop during them. Silent until [playIntro] or [start]. Going from one to the other, the last fades
 * out over [MUSIC_FADE_MS] as the next begins. Both plain stereo and not placed
 * in the room, at [MUSIC_VOLUME] so the game's own sounds carry over them — and lower still,
 * [MUSIC_DUCKED], while the confirm panel is up ([setDucked]). [pause] and [resume]
 * follow the app going to the background and back. Main thread only; call [release] when the Stage
 * goes away.
 */
internal class BackgroundMusic(private val context: Context) {
    /**
     * The player's music slider, as a share of [MUSIC_VOLUME] ([Settings.musicGain]). At 0 the music
     * keeps its place, silent, so it comes back where it would be.
     */
    private var playerLevel = Settings.musicGain()
    /** Turned down under the confirm panel. */
    private var ducked = false
    /** The level the music is at right now, 0–1, as it steps towards [level] after [setDucked]. */
    private var current = MUSIC_VOLUME * playerLevel
    /** Each stays loaded once it has played, for the next time it is its turn. */
    private var intro: MusicLoop? = null
    private var game: MusicLoop? = null
    /** The one sounding, and the other on its way out. */
    private var active: MusicLoop? = null
    private var fade: Fade? = null
    /** Whether the app is in the background, so music started now waits for [resume]. */
    private var paused = false
    private val main = Handler(Looper.getMainLooper())

    /** The player moved the music's slider: [level] of the usual volume, at once. */
    fun setPlayerLevel(level: Float) {
        playerLevel = level
        main.removeCallbacks(rampStep)
        setLevel(level())
    }

    /** Down to [MUSIC_DUCKED] while a panel holds the game, back up once it goes: over [MUSIC_DUCK_MS]. */
    fun setDucked(ducked: Boolean) {
        if (this.ducked == ducked) return
        this.ducked = ducked
        main.removeCallbacks(rampStep)
        main.post(rampStep)
    }

    private fun level(): Float = MUSIC_VOLUME * playerLevel * if (ducked) MUSIC_DUCKED else 1f

    /** One step of the ramp towards [level]; posts the next until it is there. */
    private val rampStep =
        object : Runnable {
            override fun run() {
                val target = level()
                val step = MUSIC_VOLUME * MUSIC_FADE_STEP_MS / MUSIC_DUCK_MS
                val next = if (current < target) minOf(target, current + step) else maxOf(target, current - step)
                setLevel(next)
                if (next != target) main.postDelayed(this, MUSIC_FADE_STEP_MS.toLong())
            }
        }

    private fun setLevel(volume: Float) {
        current = volume
        active?.setVolume(volume)
    }

    /** The game's loop, from its top, with the intro's fading out; already sounding, carries on. */
    fun start() {
        if (game == null || active !== game) restart()
    }

    /** The game's loop from its top, for a fresh round. */
    fun restart() {
        switchTo(game ?: MusicLoop(context, GAME_MUSIC, paused = true).also { game = it })
    }

    /** The intro's loop from its top, with the game's, if it was sounding, fading out. */
    fun playIntro() {
        switchTo(intro ?: MusicLoop(context, INTRO_MUSIC, paused = true).also { intro = it })
    }

    private fun switchTo(next: MusicLoop) {
        // It may be on its way out still, from a moment ago.
        if (fade?.loop === next) fade?.cancel()
        val last = active
        active = next
        if (last != null && last !== next) fade = Fade(last).also { it.begin() }
        next.setVolume(current)
        next.rewind(paused)
    }

    fun pause() {
        paused = true
        fade?.finish()
        active?.pause()
    }

    fun resume() {
        paused = false
        active?.resume()
    }

    fun release() {
        main.removeCallbacksAndMessages(null)
        fade = null
        active = null
        intro?.release()
        intro = null
        game?.release()
        game = null
    }

    /** Turns [loop] down to silence in steps over [MUSIC_FADE_MS], then holds it. */
    private inner class Fade(val loop: MusicLoop) : Runnable {
        private val steps = MUSIC_FADE_MS / MUSIC_FADE_STEP_MS
        private var step = 0

        fun begin() {
            main.postDelayed(this, MUSIC_FADE_STEP_MS.toLong())
        }

        override fun run() {
            if (++step >= steps) return finish()
            val left = 1f - step.toFloat() / steps
            loop.setVolume(current * left * left)
            begin()
        }

        fun finish() {
            cancel()
            loop.pause()
        }

        fun cancel() {
            main.removeCallbacks(this)
            if (fade === this) fade = null
        }
    }
}

/**
 * One music track, [path], looping from the moment it is made, unless [paused].
 *
 * A 16-bit PCM WAV — both tracks are — plays through an `AudioTrack` holding the whole track, with
 * loop points from the file's `smpl` chunk (or its first and last frames, without one): it plays from
 * the top once, then loops that stretch sample-exact. `MediaPlayer` leaves a gap of a few tenths of a
 * second each time round, which breaks a track made to loop seamlessly. Any other file falls back to
 * `MediaPlayer`, gap and all, looping the whole file.
 */
private class MusicLoop(private val context: Context, path: String, paused: Boolean) {
    private var track: AudioTrack? = null
    private var player: MediaPlayer? = null

    init {
        val bytes = runCatching { context.assets.open(path).use { it.readBytes() } }
            .onFailure { Log.w(TAG, "Music $path unavailable", it) }
            .getOrNull()
        if (bytes != null) {
            track = WavPcm.parse(bytes)?.let { pcm -> runCatching { loopingTrack(pcm, paused) }.onFailure { Log.w(TAG, "Music $path: no AudioTrack", it) }.getOrNull() }
            if (track == null) player = mediaPlayer(path, paused)
        }
    }

    fun pause() {
        track?.let { if (it.playState == AudioTrack.PLAYSTATE_PLAYING) it.pause() }
        player?.let { if (it.isPlaying) it.pause() }
    }

    fun resume() {
        track?.let { if (it.playState != AudioTrack.PLAYSTATE_PLAYING) it.play() }
        player?.let { if (!it.isPlaying) it.start() }
    }

    fun setVolume(volume: Float) {
        track?.setVolume(volume)
        player?.setVolume(volume, volume)
    }

    /**
     * Back to the top, playing on from there unless [paused]. The track stays loaded — the game's is
     * ~16 MB, too much to read again on the main thread — and keeps its loop points.
     */
    fun rewind(paused: Boolean) {
        track?.let { t ->
            t.pause()
            t.playbackHeadPosition = 0
            if (!paused) t.play()
        }
        player?.let { p ->
            p.seekTo(0)
            if (!paused && !p.isPlaying) p.start()
        }
    }

    fun release() {
        track?.release()
        track = null
        player?.release()
        player = null
    }

    /** The whole track in a static buffer: from the top, then its loop, for ever. */
    private fun loopingTrack(pcm: WavPcm, paused: Boolean): AudioTrack {
        val format =
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(pcm.sampleRate)
                .setChannelMask(if (pcm.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO)
                .build()
        val audioTrack =
            AudioTrack.Builder()
                .setAudioAttributes(MUSIC_ATTRIBUTES)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size)
                .build()
        audioTrack.write(pcm.bytes, pcm.offset, pcm.size)
        audioTrack.setLoopPoints(pcm.loopStart, pcm.loopEnd, -1)
        audioTrack.setVolume(MUSIC_VOLUME)
        if (!paused) audioTrack.play()
        return audioTrack
    }

    private fun mediaPlayer(path: String, paused: Boolean): MediaPlayer? =
        runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(MUSIC_ATTRIBUTES)
                    context.assets.openFd(path).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                    isLooping = true
                    setVolume(MUSIC_VOLUME, MUSIC_VOLUME)
                    prepare()
                    if (!paused) start()
                }
            }
            .onFailure { Log.w(TAG, "Music $path unavailable", it) }
            .getOrNull()
}

/**
 * The samples of a 16-bit PCM WAV file: where its `data` chunk sits in [bytes], its format, and the
 * stretch to loop — from the first loop of a `smpl` chunk, or the whole file without one. Walks the
 * RIFF chunks rather than assuming a 44-byte header, since exporters add their own (`JUNK`, `iXML`,
 * …) before and after the samples.
 */
private class WavPcm(
    val bytes: ByteArray,
    val offset: Int,
    val size: Int,
    val channels: Int,
    val sampleRate: Int,
    loop: IntRange?,
) {
    val frames: Int
        get() = size / (channels * 2)

    /** The loop's first frame, and the frame after its last, as `AudioTrack.setLoopPoints` takes them. */
    val loopStart: Int
    val loopEnd: Int

    init {
        val valid = loop != null && loop.first >= 0 && loop.last < frames && loop.first < loop.last
        loopStart = if (valid) loop!!.first else 0
        loopEnd = if (valid) loop!!.last + 1 else frames
    }

    companion object {
        /** The samples of [bytes], or null if it is not a 16-bit PCM WAV. */
        fun parse(bytes: ByteArray): WavPcm? {
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (bytes.size < 12 || String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
            var channels = 0
            var sampleRate = 0
            var bits = 0
            var format = 0
            var dataAt = -1
            var dataLength = 0
            var loop: IntRange? = null
            var at = 12
            while (at + 8 <= bytes.size) {
                val id = String(bytes, at, 4)
                val length = buffer.getInt(at + 4)
                val body = at + 8
                if (length < 0 || body + length > bytes.size) return null
                when (id) {
                    "fmt " -> {
                        format = buffer.getShort(body).toInt()
                        channels = buffer.getShort(body + 2).toInt()
                        sampleRate = buffer.getInt(body + 4)
                        bits = buffer.getShort(body + 14).toInt()
                    }
                    "data" -> {
                        dataAt = body
                        dataLength = length
                    }
                    // The sampler chunk: 36 bytes of header, then 24 per loop — its start and end
                    // frames, both inclusive, at bytes 8 and 12 of it.
                    "smpl" ->
                        if (length >= 36 + 24 && buffer.getInt(body + 28) > 0) {
                            loop = buffer.getInt(body + 36 + 8)..buffer.getInt(body + 36 + 12)
                        }
                }
                // Chunks are padded to an even length.
                at = body + length + (length and 1)
            }
            if (dataAt < 0 || format != 1 || bits != 16 || channels !in 1..2 || sampleRate <= 0) return null
            return WavPcm(bytes, dataAt, dataLength - dataLength % (channels * 2), channels, sampleRate, loop)
        }
    }
}

/** How the music plays: as a game's music, so the system mixes and routes it as such. */
private val MUSIC_ATTRIBUTES: AudioAttributes =
    AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

/**
 * A sound placed in the room through the SDK's object audio: full 3D position and distance falloff,
 * so it comes from where it happens — the squash from the insect, a power-up's arrival from the
 * power-up. Each play is one of [sounds] at random, never the one just played when there is a
 * choice. Every sound must be mono.
 *
 * An app may hold at most 40 object/ambient audio players, so rather than one per play this keeps
 * [countEach] emitter entities per sound under the insects' parent and moves one to each play, in
 * turn. Each emitter loads its own copy of its sound, since every resource backs exactly one player.
 * Must be built and used on the main thread; call [release] when the Stage goes away.
 */
internal class PlacedSounds(parent: Entity, sounds: List<String>, label: String, countEach: Int) {
    private val resources = mutableListOf<AudioResource>()
    /** Per sound, its emitters; a sound none of whose emitters could be made is left out. */
    private val emitters: List<List<Pair<Entity, AudioPlayerController>>>
    /** Per sound, the emitter its next play uses. */
    private val next: IntArray
    private var last = -1

    init {
        emitters =
            sounds.mapIndexed { index, sound ->
                    (0 until countEach).mapNotNull { slot ->
                        runCatching {
                                val resource =
                                    AudioResource.load("${label}_${index}_$slot", sound, LoadType.FROM_ASSETS)
                                        .also { resources += it }
                                val emitter = Entity()
                                emitter.components[ObjectAudioComponent::class.java] = ObjectAudioComponent()
                                parent.addChild(emitter)
                                val player = emitter.prepareAudio(resource)
                                if (player.valid) emitter to player else null
                            }
                            .onFailure { Log.w(TAG, "$label emitter $slot of $sound unavailable", it) }
                            .getOrNull()
                    }
                }
                .filter { it.isNotEmpty() }
        next = IntArray(emitters.size)
    }

    fun playAt(position: Vector3) {
        if (emitters.isEmpty() || !Settings.soundsOn) return
        val sound = emitters.indices.filter { it != last || emitters.size == 1 }.random()
        last = sound
        val pool = emitters[sound]
        val (emitter, player) = pool[next[sound]]
        next[sound] = (next[sound] + 1) % pool.size
        emitter.components[TransformComponent::class.java]?.position = position
        // Restart from the top even if this emitter is still sounding a previous play. Paused, never
        // stopped: a stopped player has to prepare again before it plays, which blocks the main
        // thread for a moment — a hitch on every squash, and a longer one on a combo.
        player.rewind()
        player.setVolume(Settings.soundsGain())
        player.play()
    }

    /** Everything these emitters are sounding stops now. */
    fun stopAll() {
        emitters.flatten().forEach { (_, player) -> player.silence() }
    }

    fun release() {
        emitters.flatten().forEach { (emitter, player) ->
            player.close()
            emitter.destroy()
        }
        resources.forEach { it.close() }
    }
}

/**
 * The sound of a power-up at work, heard from where it works — the jar, the pot, the candle, or the
 * user under the spray — and looped for as long as its effect lasts. Each power-up has its own
 * ([PowerUpType.sound]); [sounds] are all of them, each loaded once per voice. Effects that overlap
 * each get a voice of their own, [POWER_UP_VOICES_EACH] per sound. Every sound must be mono.
 *
 * A voice belongs to whoever started it — any object, such as the power-up's entity — which moves it,
 * and fades it out when its effect ends; [update] runs the fades. Built and used on the main thread
 * under the insects' parent; call [release] when the Stage goes away.
 */
internal class PowerUpSounds(parent: Entity, sounds: List<String>) {
    private class Voice(val sound: String, val emitter: Entity, val player: AudioPlayerController) {
        /** Paused by [applyGain] while sounds are off; resumed when they are back. */
        var held = false
        var owner: Any? = null
        var volume = 0f
        var fading = false
    }

    private val resources = mutableListOf<AudioResource>()
    private val voices: List<Voice>

    init {
        voices =
            sounds.distinct().flatMapIndexed { index, sound ->
                (0 until POWER_UP_VOICES_EACH).mapNotNull { slot ->
                    runCatching {
                            val resource =
                                AudioResource.load("powerup_${index}_$slot", sound, LoadType.FROM_ASSETS)
                                    .also { resources += it }
                            val emitter = Entity()
                            emitter.components[ObjectAudioComponent::class.java] = ObjectAudioComponent()
                            parent.addChild(emitter)
                            val player = emitter.prepareAudio(resource)
                            if (!player.valid) return@runCatching null
                            player.setLoop(true)
                            Voice(sound, emitter, player)
                        }
                        .onFailure { Log.w(TAG, "Power-up sound $sound unavailable", it) }
                        .getOrNull()
                }
            }
    }

    /** [owner]'s effect starts at [position]: a free voice of [sound] begins there, from the top. */
    fun start(owner: Any, position: Vector3, sound: String) {
        stop(owner)
        val voice = voices.firstOrNull { it.owner == null && it.sound == sound } ?: return
        voice.owner = owner
        voice.fading = false
        voice.volume = 1f
        voice.emitter.components[TransformComponent::class.java]?.position = position
        voice.player.rewind()
        voice.player.setVolume(1f)
        voice.held = false
        voice.player.play()
        // Started while sounds are off: held at once, so it is not heard.
        applyGain()
    }

    /** Keeps [owner]'s voice at [position], for one that moves, such as the user's head. */
    fun moveTo(owner: Any, position: Vector3) {
        voices.firstOrNull { it.owner === owner }?.emitter?.components?.get(TransformComponent::class.java)?.position =
            position
    }

    fun isPlaying(owner: Any): Boolean = voices.any { it.owner === owner && !it.fading }

    /** [owner]'s effect is over: its voice fades away, and is free again once silent. */
    fun fadeOut(owner: Any) {
        voices.filter { it.owner === owner }.forEach { it.fading = true }
    }

    /** Runs the fades; once a frame. */
    fun update(dt: Float) {
        for (voice in voices) {
            if (voice.owner == null || !voice.fading) continue
            voice.volume -= dt / POWER_UP_FADE_OUT
            if (voice.volume <= 0f) free(voice)
        }
        applyGain()
    }

    /**
     * Follows [GameAudio.effectsGain], once a frame, paused or not: at 0 — sounds off, or the round
     * paused — every sounding voice is paused outright, since volume 0 alone does not silence object
     * audio; back on, they resume where they were, at their own level.
     */
    fun applyGain() {
        val gain = GameAudio.effectsGain()
        val on = gain > 0f
        for (voice in voices) {
            if (voice.owner == null) continue
            if (!on) {
                if (!voice.held) voice.player.pause()
                voice.held = true
            } else {
                if (voice.held) voice.player.resume()
                voice.held = false
                voice.player.setVolume(voice.volume * gain)
            }
        }
    }

    /** Everything falls silent at once: the round is over, or the app went to the background. */
    fun silence() {
        voices.filter { it.owner != null }.forEach(::free)
    }

    fun release() {
        voices.forEach { voice ->
            voice.player.close()
            voice.emitter.destroy()
        }
        resources.forEach { it.close() }
    }

    private fun stop(owner: Any) {
        voices.filter { it.owner === owner }.forEach(::free)
    }

    private fun free(voice: Voice) {
        voice.player.silence()
        voice.held = false
        voice.owner = null
        voice.fading = false
        voice.volume = 0f
    }
}

/** How many of each power-up sound can play at once: two, as effects of different kinds overlap. */
private const val POWER_UP_VOICES_EACH = 2

/** Seconds a power-up's sound takes to fade away once its effect ends. */
private const val POWER_UP_FADE_OUT = 0.4f

/**
 * The one sting sound, pitched per insect through its playback rate (SoundPool allows 0.5–2): a
 * wasp's deeper, a mosquito's higher and thinner.
 */
private const val WASP_STING_RATE = 0.85f
private const val MOSQUITO_STING_RATE = 1.25f

/** Good and Wrong's volume, 0–1: under the squash itself, which is the sound of the hit. */
private const val SCORE_VOLUME = 0.65f

/** How much higher Good plays per step of a combo — about a whole tone — and the highest it goes. */
private const val COMBO_PITCH_STEP = 0.12f
private const val COMBO_PITCH_MAX = 1.8f

/** The music's volume, 0–1: under the game's sounds rather than over them. */
private const val MUSIC_VOLUME = 0.5f

/** How long the intro's music takes to fade out as the game's starts, and how often its volume steps down, in ms. */
private const val MUSIC_FADE_MS = 800
private const val MUSIC_FADE_STEP_MS = 40

/** How far the music turns down under the confirm panel, as a share of [MUSIC_VOLUME], and how fast, in ms. */
private const val MUSIC_DUCKED = 0.12f
private const val MUSIC_DUCK_MS = 300

/** Good and Wrong can overlap when one clap kills several insects. */
private const val MAX_FEEDBACK_STREAMS = 4

/**
 * How many of each squash sound can play at once; a further one restarts the oldest. Several squashes
 * at once mostly draw different sounds, so two each keep a clap on a swarm audible: ten players in
 * all, well inside the app's 40.
 */
private const val SQUASH_EMITTERS = 2

/** The squash sounds, under the insects' parent [root]. */
internal fun squashSounds(root: Entity) = PlacedSounds(root, SQUASH_SOUNDS, "Squash", SQUASH_EMITTERS)

/** The power-up arrival sound: one at a time is enough, as power-ups come one at a time. */
internal fun powerUpArrivalSounds(root: Entity) = PlacedSounds(root, listOf(POWER_UP_APPEAR_SOUND), "Power-up", 1)

/**
 * Back to the top, ready to [AudioPlayerController.play] again: paused if it is sounding, then
 * sought to 0. Never [AudioPlayerController.stop] a player that will play again — the SDK plays
 * through a `MediaPlayer`, and a stopped one cannot seek and must prepare afresh on the next play,
 * which blocks the main thread for a moment.
 */
internal fun AudioPlayerController.rewind() {
    if (isPlaying()) pause()
    seekTo(0)
}

/** Silent until played again, kept prepared so that next play costs nothing: paused, not stopped. */
internal fun AudioPlayerController.silence() {
    if (isPlaying()) pause()
}
