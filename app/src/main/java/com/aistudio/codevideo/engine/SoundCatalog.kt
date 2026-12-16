package com.aistudio.codevideo.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*
import kotlin.random.Random

data class SoundEffectDef(
    val name: String,
    val category: String,
    val categoryLabel: String,
    val durationSec: Float,
    val synthesizer: (FloatArray, Int) -> Unit
)

object SoundCatalog {
    const val SAMPLE_RATE = 44100

    private val NOTES = listOf("c", "cs", "d", "ds", "e", "f", "fs", "g", "gs", "a", "as", "b")
    private val WAVES = listOf("sine", "square", "sawtooth", "triangle")

    private fun pad2(n: Int): String = n.toString().padStart(2, '0')
    private fun fq(semi: Int): Double = 261.63 * 2.0.pow(semi / 12.0)

    private fun addTone(
        buf: FloatArray,
        sr: Int,
        wave: String,
        f0: Double,
        f1: Double,
        durSec: Double,
        gain: Double,
        offsetSec: Double = 0.0
    ) {
        val start = (offsetSec * sr).toInt().coerceAtLeast(0)
        val len = (durSec * sr).toInt().coerceAtLeast(1)
        val end = (start + len).coerceAtMost(buf.size)
        var phase = 0.0
        for (i in start until end) {
            val idx = i - start
            val p = idx.toDouble() / len
            val freq = if (f0 == f1 || f0 <= 0.0 || f1 <= 0.0) f0 else f0 * (f1 / f0).pow(p)
            phase += 2.0 * PI * freq / sr
            val env = when {
                idx < sr * 0.004 -> idx / (sr * 0.004)
                else -> (1.0 - p).pow(1.8)
            }
            val s = when (wave) {
                "square" -> if (sin(phase) >= 0.0) 1.0 else -1.0
                "sawtooth" -> 2.0 * ((phase / (2.0 * PI)) - floor(phase / (2.0 * PI) + 0.5))
                "triangle" -> (2.0 / PI) * asin(sin(phase))
                else -> sin(phase)
            }
            buf[i] += (s * env * gain).toFloat()
        }
    }

    private fun addNoise(
        buf: FloatArray,
        sr: Int,
        durSec: Double,
        gain: Double,
        lpAlpha: Double = 0.25,
        highpass: Boolean = false,
        offsetSec: Double = 0.0,
        seed: Int = 42
    ) {
        val rng = Random(seed)
        val start = (offsetSec * sr).toInt().coerceAtLeast(0)
        val len = (durSec * sr).toInt().coerceAtLeast(1)
        val end = (start + len).coerceAtMost(buf.size)
        var prev = 0.0
        for (i in start until end) {
            val p = (i - start).toDouble() / len
            val raw = rng.nextDouble(-1.0, 1.0)
            prev += lpAlpha * (raw - prev)
            val filtered = if (highpass) raw - prev else prev
            val env = if (p < 0.05) p / 0.05 else (1.0 - p).pow(1.5)
            buf[i] += (filtered * env * gain).toFloat()
        }
    }

    private fun addFmTone(
        buf: FloatArray,
        sr: Int,
        carrier: Double,
        modRatio: Double,
        depth: Double,
        durSec: Double,
        gain: Double
    ) {
        val len = (durSec * sr).toInt().coerceAtMost(buf.size)
        var cPhase = 0.0
        var mPhase = 0.0
        for (i in 0 until len) {
            val p = i.toDouble() / len
            val env = (1.0 - p).pow(2.0)
            val mod = sin(mPhase) * depth * (1.0 - p)
            val freq = (carrier + mod).coerceAtLeast(20.0)
            cPhase += 2.0 * PI * freq / sr
            mPhase += 2.0 * PI * (carrier * modRatio) / sr
            buf[i] += (sin(cPhase) * env * gain).toFloat()
        }
    }

    val effects: List<SoundEffectDef> by lazy {
        val list = ArrayList<SoundEffectDef>(540)

        fun add(cat: String, catLabel: String, name: String, dur: Float, synth: (FloatArray, Int) -> Unit) {
            list += SoundEffectDef(name, cat, catLabel, dur, synth)
        }

        // Classic (8)
        add("klasik", "Klasik", "whoosh", 1.2f) { b, sr -> addNoise(b, sr, 1.1, 0.85, 0.22) }
        add("klasik", "Klasik", "pop", 0.25f) { b, sr -> addTone(b, sr, "sine", 600.0, 120.0, 0.2, 0.85) }
        add("klasik", "Klasik", "beep", 0.3f) { b, sr -> addTone(b, sr, "square", 1000.0, 1000.0, 0.25, 0.28) }
        add("klasik", "Klasik", "ding", 1.5f) { b, sr ->
            addTone(b, sr, "sine", 880.0, 880.0, 1.4, 0.5)
            addTone(b, sr, "sine", 1760.0, 1760.0, 1.0, 0.18)
        }
        add("klasik", "Klasik", "laser", 0.6f) { b, sr -> addTone(b, sr, "sawtooth", 1600.0, 200.0, 0.5, 0.35) }
        add("klasik", "Klasik", "klik", 0.1f) { b, sr -> addNoise(b, sr, 0.06, 0.8, 0.4, highpass = true) }
        add("klasik", "Klasik", "kick", 0.6f) { b, sr -> addTone(b, sr, "sine", 150.0, 40.0, 0.5, 0.95) }
        add("klasik", "Klasik", "ledakan", 2.0f) { b, sr -> addNoise(b, sr, 1.9, 0.95, 0.08, seed = 9) }

        // Tones / Nada (96)
        for (w in WAVES) {
            for (oct in listOf(4, 5)) {
                NOTES.forEachIndexed { i, nn ->
                    val f = fq(i + (oct - 4) * 12)
                    val g = if (w == "sine") 0.5 else 0.22
                    add("nada", "Nada", "nada-$w-$nn$oct", 0.4f) { b, sr ->
                        addTone(b, sr, w, f, f, 0.35, g)
                    }
                }
            }
        }

        // Bells / Ding (36)
        val bellSpecs = listOf(
            Triple("ding", listOf(1.0, 2.0), listOf(0.5, 0.15) to 1.4f),
            Triple("lonceng", listOf(1.0, 2.76, 5.4), listOf(0.45, 0.25, 0.1) to 1.8f),
            Triple("kristal", listOf(1.0, 3.0, 6.0), listOf(0.4, 0.2, 0.1) to 0.9f)
        )
        for ((v, mult, pair) in bellSpecs) {
            val (gains, len) = pair
            NOTES.forEachIndexed { i, nn ->
                val f = fq(i + 12)
                add("ding", "Lonceng", "ding-$v-${nn}5", len + 0.1f) { b, sr ->
                    mult.forEachIndexed { k, m ->
                        addTone(b, sr, "sine", f * m, f * m, len * (1.0 - k * 0.15), gains[k])
                    }
                }
            }
        }

        // Sweeps / Sapu (48)
        val ranges = listOf(200 to 800, 300 to 1200, 400 to 2000, 100 to 3000, 800 to 4000, 50 to 500)
        for (dir in listOf("naik", "turun")) {
            for (w in WAVES) {
                ranges.forEachIndexed { k, (a, bb) ->
                    val f0 = (if (dir == "naik") a else bb).toDouble()
                    val f1 = (if (dir == "naik") bb else a).toDouble()
                    val g = if (w == "sine") 0.45 else 0.22
                    add("sapu", "Sapuan nada", "sapu-$dir-$w-${k + 1}", 0.55f) { b, sr ->
                        addTone(b, sr, w, f0, f1, 0.5, g)
                    }
                }
            }
        }

        // Numbered families
        for (i in 0 until 20) {
            val f0 = 400.0 + i * 60.0
            val f1 = 80.0 + i * 8.0
            val len = 0.12 + (i % 5) * 0.03
            add("pop", "Pop", "pop-${pad2(i + 1)}", (len + 0.05).toFloat()) { b, sr ->
                addTone(b, sr, "sine", f0, f1, len, 0.85)
            }
        }
        for (i in 0 until 20) {
            val len = 0.03 + (i % 4) * 0.02
            add("klik", "Klik", "klik-${pad2(i + 1)}", (len + 0.03).toFloat()) { b, sr ->
                addNoise(b, sr, len, 0.8, 0.35 + (i % 5) * 0.1, highpass = true, seed = i)
            }
        }
        var wi = 0
        for (dir in listOf("naik", "turun")) {
            for (len in listOf(0.6f, 1.0f, 1.6f)) {
                for (q in listOf(0.8, 2.0, 4.0, 8.0)) {
                    wi++
                    val alpha = (0.08 + q * 0.03).coerceAtMost(0.6)
                    add("whoosh", "Whoosh", "whoosh-${pad2(wi)}", len + 0.1f) { b, sr ->
                        addNoise(b, sr, len.toDouble(), 0.85, alpha, seed = wi)
                    }
                }
            }
        }
        for (i in 0 until 15) {
            val f0 = 100.0 + i * 12.0
            val f1 = 35.0 + (i % 5) * 5.0
            val len = 0.35 + (i % 3) * 0.1
            add("kick", "Kick", "kick-${pad2(i + 1)}", (len + 0.1).toFloat()) { b, sr ->
                addTone(b, sr, "sine", f0, f1, len, 0.95)
                addNoise(b, sr, 0.02, 0.35, 0.5, highpass = true, seed = i + 100)
            }
        }
        for (i in 0 until 15) {
            val f = 180.0 + i * 8.0
            add("snare", "Snare", "snare-${pad2(i + 1)}", 0.3f) { b, sr ->
                addNoise(b, sr, 0.2, 0.75, 0.35, seed = i + 200)
                addTone(b, sr, "triangle", f, f * 0.6, 0.12, 0.5)
            }
        }
        for (i in 0 until 15) {
            val len = 0.05 + (i % 3) * 0.07
            add("hat", "Hi-hat", "hat-${pad2(i + 1)}", (len + 0.03).toFloat()) { b, sr ->
                addNoise(b, sr, len, 0.5, 0.65, highpass = true, seed = i + 300)
            }
        }
        for (i in 0 until 12) {
            val f = 120.0 + i * 25.0
            add("tom", "Tom", "tom-${pad2(i + 1)}", 0.5f) { b, sr ->
                addTone(b, sr, "sine", f, f * 0.6, 0.4, 0.8)
            }
        }
        for (i in 0 until 15) {
            val len = 1.2 + i * 0.1
            add("ledakan", "Ledakan", "ledakan-${pad2(i + 1)}", (len + 0.1).toFloat()) { b, sr ->
                addNoise(b, sr, len, 0.9, 0.06 + i * 0.008, seed = i + 400)
            }
        }
        for (i in 0 until 20) {
            val w = listOf("sawtooth", "square", "triangle")[i % 3]
            val f0 = 1000.0 + i * 150.0
            val f1 = 100.0 + i * 10.0
            val len = 0.3 + (i % 5) * 0.1
            add("laser", "Laser", "laser-${pad2(i + 1)}", (len + 0.05).toFloat()) { b, sr ->
                addTone(b, sr, w, f0, f1, len, 0.32)
            }
        }

        // Arpeggios (48)
        val arpSpecs = listOf(
            "mayor" to listOf(0, 4, 7, 12),
            "minor" to listOf(0, 3, 7, 12),
            "skala" to listOf(0, 2, 4, 5, 7),
            "turun" to listOf(12, 7, 4, 0)
        )
        for ((nm, pat) in arpSpecs) {
            NOTES.forEachIndexed { i, nn ->
                add("arpeggio", "Arpeggio", "arpeggio-$nm-$nn", pat.size * 0.08f + 0.35f) { b, sr ->
                    pat.forEachIndexed { k, s ->
                        addTone(b, sr, "triangle", fq(i + s), fq(i + s), 0.3, 0.32, k * 0.08)
                    }
                }
            }
        }

        for (i in 0 until 10) {
            val fa = 600.0 + i * 40.0
            val fb = 800.0 + i * 40.0
            add("alarm", "Alarm", "alarm-${pad2(i + 1)}", 0.85f) { b, sr ->
                for (k in 0 until 6) {
                    val f = if (k % 2 == 1) fa else fb
                    addTone(b, sr, "square", f, f, 0.1, 0.2, k * 0.12)
                }
            }
        }
        for (i in 0 until 10) {
            val lo = 400.0 + i * 20.0
            val hi = 900.0 + i * 40.0
            add("sirene", "Sirene", "sirene-${pad2(i + 1)}", 1.6f) { b, sr ->
                for (k in 0 until 3) {
                    addTone(b, sr, "sine", lo, hi, 0.25, 0.32, k * 0.5)
                    addTone(b, sr, "sine", hi, lo, 0.25, 0.32, k * 0.5 + 0.25)
                }
            }
        }
        for (i in 0 until 10) {
            val count = 5 + (i % 4)
            add("ketik", "Ketik", "ketik-${pad2(i + 1)}", count * 0.12f + 0.1f) { b, sr ->
                var t = 0.0
                for (k in 0 until count) {
                    addNoise(b, sr, 0.04, 0.65, 0.45, highpass = true, offsetSec = t, seed = i * 31 + k)
                    t += 0.07 + (i % 3) * 0.02 + ((k * 13 + i) % 3) * 0.01
                }
            }
        }
        for (i in 0 until 12) {
            val f0 = 1400.0 + i * 100.0
            add("tetes", "Tetes", "tetes-${pad2(i + 1)}", 0.25f) { b, sr ->
                addTone(b, sr, "sine", f0, 600.0, 0.18, 0.6)
            }
        }
        for (i in 0 until 12) {
            val f0 = 300.0 + i * 40.0
            val f1 = 700.0 + i * 70.0
            add("bubble", "Gelembung", "bubble-${pad2(i + 1)}", 0.2f) { b, sr ->
                addTone(b, sr, "sine", f0, f1, 0.14, 0.6)
            }
        }
        for (i in 0 until 20) {
            val f = 200.0 + i * 60.0
            val mr = 1.0 + (i % 4)
            val depth = 300.0 + i * 40.0
            val len = 0.35 + (i % 4) * 0.05
            add("zap", "Zap FM", "zap-${pad2(i + 1)}", (len + 0.05).toFloat()) { b, sr ->
                addFmTone(b, sr, f, mr, depth, len, 0.42)
            }
        }
        for (i in 0 until 20) {
            val f = 300.0 + i * 40.0
            val ratio = 1.4 + (i % 5) * 0.3
            add("fmbel", "Bel FM", "fmbel-${pad2(i + 1)}", 1.3f) { b, sr ->
                addFmTone(b, sr, f, ratio, f * 3.0, 1.2, 0.45)
            }
        }
        for (i in 0 until 12) {
            val len = 1.5 + i * 0.15
            add("riser", "Riser", "riser-${pad2(i + 1)}", (len + 0.1).toFloat()) { b, sr ->
                addNoise(b, sr, len, 0.7, 0.15 + (i % 4) * 0.08, seed = i + 500)
            }
        }
        for (i in 0 until 12) {
            val len = 1.0 + i * 0.05
            add("impact", "Impact", "impact-${pad2(i + 1)}", (len + 0.1).toFloat()) { b, sr ->
                addNoise(b, sr, len, 0.9, 0.12, seed = i + 600)
                addTone(b, sr, "sine", 70.0, 30.0, 0.6, 0.9)
            }
        }
        for (i in 0 until 12) {
            add("glitch", "Glitch", "glitch-${pad2(i + 1)}", 0.5f) { b, sr ->
                for (k in 0 until 8) {
                    val s = sin((i + 1) * 12.9898 + k * 78.233) * 43758.5453
                    val frac = s - floor(s)
                    val f = 200.0 + frac * 2000.0
                    addTone(b, sr, if (k % 2 == 1) "square" else "sawtooth", f, f, 0.04, 0.22, k * 0.045)
                }
            }
        }
        listOf(0, 2, 4, 5, 7).forEachIndexed { i, root ->
            add("jingle", "Jingle", "jingle-sukses-${i + 1}", 0.9f) { b, sr ->
                listOf(0, 4, 7).forEachIndexed { k, s ->
                    addTone(b, sr, "triangle", fq(root + s + 12), fq(root + s + 12), if (k == 2) 0.5 else 0.18, 0.35, k * 0.12)
                }
            }
            add("jingle", "Jingle", "jingle-error-${i + 1}", 0.5f) { b, sr ->
                listOf(5, 0).forEachIndexed { k, s ->
                    addTone(b, sr, "square", fq(root + s), fq(root + s), 0.18, 0.22, k * 0.15)
                }
            }
        }
        list
    }

    val byName: Map<String, SoundEffectDef> by lazy { effects.associateBy { it.name } }
    val allNames: Set<String> by lazy { byName.keys }
    val totalCount: Int get() = effects.size

    suspend fun playPreview(name: String) = withContext(Dispatchers.Default) {
        val def = byName[name] ?: return@withContext
        val numSamples = (def.durationSec * SAMPLE_RATE).toInt().coerceAtLeast(1024)
        val floats = FloatArray(numSamples)
        def.synthesizer(floats, SAMPLE_RATE)

        val pcm = ShortArray(numSamples)
        for (i in floats.indices) {
            val clamped = floats[i].coerceIn(-1f, 1f)
            pcm[i] = (clamped * 32767f).toInt().toShort()
        }

        val byteCount = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(byteCount)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(pcm, 0, pcm.size)
        track.play()
        val waitMs = ((def.durationSec * 1000).toLong() + 120L).coerceAtMost(2500L)
        kotlinx.coroutines.delay(waitMs)
        runCatching {
            track.stop()
            track.release()
        }
    }
}
