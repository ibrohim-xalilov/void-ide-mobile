package uz.alien.voidide.runner

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import org.json.JSONObject
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What nanogame's window does besides drawing, for one run: sounds (ours, made here; files of the
 * project), music, vibration, and the phone's tilt sent to the program. It outlives the window
 * (full screen makes a new one), so a sound or the tilt does not stop when the window changes.
 *
 * [tilt]: the program reads tilt — the motion sensor runs only then. [sendInput] takes the
 * JSON the program gets (see NanogameView). Call [release] when the run's window goes.
 */
class GameHost(
    private val context: Context,
    private val dir: File?,
    private val tilt: Boolean,
    private val sendInput: (String) -> Unit,
) : GameSink {

    private val mixer = Mixer()
    private var pool: SoundPool? = null
    private val poolIds = HashMap<String, Int>()
    private val poolReady = HashSet<Int>()
    private val poolWaiting = HashMap<Int, Float>()
    private var music: MediaPlayer? = null
    private var sensors: Tilt? = null

    fun start() {
        if (tilt) sensors = Tilt().also { it.start() }
    }

    fun release() {
        sensors?.stop()
        sensors = null
        mixer.stop()
        pool?.release()
        pool = null
        music?.release()
        music = null
    }

    override fun onGameEvent(event: JSONObject) {
        val v = event.optDouble("v", 1.0).toFloat()
        when (event.optString("t")) {
            "vibrate" -> vibrate((event.optDouble("s", 0.05) * 1000).toLong())
            "sound" -> {
                val file = event.optString("file")
                if (file.isNotEmpty()) playFile(file, v)
                else Synth.effect(event.optString("name"))?.let { mixer.play(it, v) }
            }
            "tone" -> mixer.play(Synth.tone(event.optDouble("f", 440.0), event.optDouble("s", 0.2)), v)
            "melody" -> {
                val notes = event.optJSONArray("notes") ?: return
                val freqs = (0 until notes.length()).map { if (notes.isNull(it)) null else notes.getDouble(it) }
                mixer.play(Synth.melody(freqs, event.optDouble("beat", 0.5)), v)
            }
            "music" -> startMusic(event.optString("file"), v)
            "music_stop" -> { music?.release(); music = null }
        }
    }

    // ------------------------------------------------------------------ files

    private fun projectFile(name: String): File? = dir?.let { File(it, name) }?.takeIf { it.isFile }

    private fun playFile(name: String, volume: Float) {
        val file = projectFile(name) ?: return
        val p = pool ?: SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .build().also { created ->
                pool = created
                created.setOnLoadCompleteListener { sp, id, status ->
                    if (status != 0) return@setOnLoadCompleteListener
                    poolReady += id
                    poolWaiting.remove(id)?.let { vol -> sp.play(id, vol, vol, 1, 0, 1f) }
                }
            }
        val id = poolIds.getOrPut(name) { p.load(file.path, 1) }
        val vol = volume.coerceIn(0f, 1f)
        if (id in poolReady) p.play(id, vol, vol, 1, 0, 1f) else poolWaiting[id] = vol
    }

    private fun startMusic(name: String, volume: Float) {
        music?.release()
        music = null
        val file = projectFile(name) ?: return
        music = runCatching {
            MediaPlayer().apply {
                setDataSource(file.path)
                isLooping = true
                val vol = volume.coerceIn(0f, 1f)
                setVolume(vol, vol)
                setOnPreparedListener { it.start() }
                prepareAsync()
            }
        }.getOrNull()
    }

    private fun vibrate(ms: Long) {
        val v = context.getSystemService(Vibrator::class.java) ?: return
        if (!v.hasVibrator()) return
        val length = ms.coerceIn(1, 2000)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(length, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(length)
        }
    }

    // ------------------------------------------------------------------ tilt

    /**
     * tilt.x, tilt.y from -1 to 1: how far the phone leans from the way it was held when the
     * game began (that is "level"). x > 0: the right side goes down; y > 0: the top comes up,
     * so things would roll down the screen. Full at about 30°.
     */
    private inner class Tilt : SensorEventListener {
        private val manager = context.getSystemService(SensorManager::class.java)
        private var baseX = Float.NaN
        private var baseY = 0f
        private var x = 0f
        private var y = 0f
        private var sentX = 9f
        private var sentY = 9f
        private var sentAt = 0L

        fun start() {
            val m = manager ?: return
            val sensor = m.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            m.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }

        fun stop() = manager?.unregisterListener(this)

        override fun onSensorChanged(event: SensorEvent) {
            val ax = event.values[0]
            val ay = event.values[1]
            if (baseX.isNaN()) { baseX = ax; baseY = ay }
            val tx = (-(ax - baseX) / FULL).coerceIn(-1f, 1f)
            val ty = ((ay - baseY) / FULL).coerceIn(-1f, 1f)
            x += (tx - x) * SMOOTH
            y += (ty - y) * SMOOTH
            val now = SystemClock.uptimeMillis()
            if (now - sentAt < 16 || (abs(x - sentX) < 0.01f && abs(y - sentY) < 0.01f)) return
            sentAt = now
            sentX = x
            sentY = y
            sendInput(JSONObject().put("t", "tilt").put("x", round3(x)).put("y", round3(y)).toString())
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

        private fun round3(v: Float) = (v * 1000).roundToInt() / 1000.0
    }

    private companion object {
        const val FULL = SensorManager.GRAVITY_EARTH * 0.5f   // sin 30°
        const val SMOOTH = 0.35f
    }
}

/**
 * Plays many sounds at once through one AudioTrack: each [play] adds a voice (a made sound and
 * its volume); a thread mixes the voices and writes them out. Starts with the first sound, so
 * a silent game opens no audio at all.
 */
private class Mixer {
    private class Voice(val data: FloatArray, val gain: Float) { var pos = 0 }

    private val voices = ArrayList<Voice>()
    private val lock = Object()
    @Volatile private var running = false
    private var thread: Thread? = null

    fun play(sound: FloatArray, volume: Float) {
        if (sound.isEmpty()) return
        synchronized(lock) {
            if (voices.size >= MAX_VOICES) voices.removeAt(0)
            voices += Voice(sound, volume.coerceIn(0f, 2f))
            if (!running) start()
        }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
    }

    private fun start() {
        running = true
        thread = Thread({ loop() }, "nanogame-audio").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    private fun loop() {
        val min = AudioTrack.getMinBufferSize(Synth.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(Synth.RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(min, CHUNK * 2 * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        val out = ShortArray(CHUNK)
        val mix = FloatArray(CHUNK)
        try {
            track.play()
            var idle = 0
            while (running) {
                mix.fill(0f)
                synchronized(lock) {
                    val it = voices.iterator()
                    while (it.hasNext()) {
                        val v = it.next()
                        val n = min(CHUNK, v.data.size - v.pos)
                        for (i in 0 until n) mix[i] += v.data[v.pos + i] * v.gain
                        v.pos += n
                        if (v.pos >= v.data.size) it.remove()
                    }
                    idle = if (voices.isEmpty()) idle + 1 else 0
                    // A few seconds of silence: let the audio go; the next sound starts it again
                    if (idle > IDLE_CHUNKS) { running = false }
                }
                for (i in 0 until CHUNK) out[i] = (mix[i] * MASTER).coerceIn(-1f, 1f).times(32767).toInt().toShort()
                track.write(out, 0, CHUNK)
            }
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    private companion object {
        const val CHUNK = 512                 // ~23 ms at 22 050 Hz
        const val MAX_VOICES = 24
        const val MASTER = 0.5f
        const val IDLE_CHUNKS = 200           // ~5 s
    }
}

/**
 * nanogame's own sounds, made from waves and noise: the same recipes as the desktop prototype's
 * page (Web Audio), so a game sounds alike on both.
 */
private object Synth {
    const val RATE = 22050

    private val effects = HashMap<String, FloatArray>()

    fun effect(name: String): FloatArray? = effects[name] ?: make(name)?.also { effects[name] = it }

    fun tone(freq: Double, seconds: Double): FloatArray {
        val dur = max(0.03, seconds)
        val b = Builder(dur + 0.06)
        b.osc(Wave.TRIANGLE, freq, 0.0, dur, 1.0, 0.0)
        return b.data
    }

    fun melody(notes: List<Double?>, beat: Double): FloatArray {
        val b = Builder(notes.size * beat + 0.1)
        notes.forEachIndexed { i, f -> if (f != null) b.osc(Wave.TRIANGLE, f, 0.0, beat * 0.9, 1.0, i * beat) }
        return b.data
    }

    private fun midi(n: Int) = 440.0 * 2.0.pow((n - 69) / 12.0)

    private fun make(name: String): FloatArray? = when (name) {
        "pop" -> Builder(0.15).apply { osc(Wave.SINE, 380.0, 900.0, 0.08, 0.6, 0.0) }.data
        "click" -> Builder(0.08).apply { osc(Wave.SQUARE, 1800.0, 0.0, 0.025, 0.15, 0.0) }.data
        "coin" -> Builder(0.45).apply {
            osc(Wave.SQUARE, midi(83), 0.0, 0.07, 0.25, 0.0)
            osc(Wave.SQUARE, midi(88), 0.0, 0.3, 0.25, 0.07)
        }.data
        "jump" -> Builder(0.25).apply { osc(Wave.SQUARE, 220.0, 700.0, 0.18, 0.25, 0.0) }.data
        "hit" -> Builder(0.25).apply {
            noise(0.12, 0.5, 0.0, 1500.0)
            osc(Wave.SINE, 160.0, 50.0, 0.15, 0.6, 0.0)
        }.data
        "laser" -> Builder(0.27).apply { osc(Wave.SAW, 1500.0, 160.0, 0.2, 0.2, 0.0) }.data
        "explode" -> Builder(0.8).apply {
            noise(0.7, 0.8, 0.0, 700.0)
            osc(Wave.SINE, 90.0, 30.0, 0.5, 0.6, 0.0)
        }.data
        "power" -> Builder(0.5).apply {
            osc(Wave.SQUARE, 300.0, 1200.0, 0.4, 0.18, 0.0)
            osc(Wave.TRIANGLE, 600.0, 2400.0, 0.4, 0.2, 0.0)
        }.data
        "win" -> Builder(0.85).apply {
            listOf(72, 76, 79, 84).forEachIndexed { i, m -> osc(Wave.TRIANGLE, midi(m), 0.0, if (i == 3) 0.4 else 0.12, 0.45, i * 0.11) }
        }.data
        "lose" -> Builder(1.1).apply {
            listOf(67, 64, 60, 48).forEachIndexed { i, m -> osc(Wave.SQUARE, midi(m), 0.0, if (i == 3) 0.5 else 0.17, 0.2, i * 0.18) }
        }.data
        else -> null
    }

    enum class Wave { SINE, SQUARE, TRIANGLE, SAW }

    class Builder(seconds: Double) {
        val data = FloatArray((seconds * RATE).toInt() + 1)

        /** A wave from f0 (sliding to f1 if > 0) for dur seconds at t0: fast attack, fading out. */
        fun osc(wave: Wave, f0: Double, f1: Double, dur: Double, vol: Double, t0: Double) {
            val start = (t0 * RATE).toInt()
            val n = ((dur + 0.05) * RATE).toInt()
            var phase = 0.0
            val attack = 0.006
            for (i in 0 until n) {
                val idx = start + i
                if (idx >= data.size) break
                val t = i.toDouble() / RATE
                val f = if (f1 > 0) f0 * (f1 / f0).pow(min(t / dur, 1.0)) else f0
                phase += f / RATE
                val p = phase - floor(phase)
                val s = when (wave) {
                    Wave.SINE -> sin(2 * PI * p)
                    Wave.SQUARE -> if (p < 0.5) 1.0 else -1.0
                    Wave.TRIANGLE -> 1 - 4 * abs(p - 0.5)
                    Wave.SAW -> 2 * p - 1
                }
                data[idx] += (s * envelope(t, attack, dur, vol)).toFloat()
            }
        }

        /** White noise through a one-pole low-pass, fading out over dur seconds. */
        fun noise(dur: Double, vol: Double, t0: Double, cutoff: Double) {
            val start = (t0 * RATE).toInt()
            val n = (dur * RATE).toInt()
            val a = 1 - exp(-2 * PI * cutoff / RATE)
            var y = 0.0
            val rnd = java.util.Random(n.toLong())
            for (i in 0 until n) {
                val idx = start + i
                if (idx >= data.size) break
                y += a * (rnd.nextDouble() * 2 - 1 - y)
                val t = i.toDouble() / RATE
                data[idx] += (y * vol * exp(ln(0.0001) * t / dur)).toFloat()
            }
        }

        /** Like Web Audio's exponential ramps: up to vol in [attack] s, down to silence at dur. */
        private fun envelope(t: Double, attack: Double, dur: Double, vol: Double): Double = when {
            t < attack -> 0.0001 * (vol / 0.0001).pow(t / attack)
            t < dur -> vol * (0.0001 / vol).pow((t - attack) / max(1e-6, dur - attack))
            else -> 0.0
        }
    }
}
