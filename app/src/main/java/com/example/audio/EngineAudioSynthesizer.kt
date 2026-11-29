package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.model.EngineType
import com.example.model.TunedCarSpec
import com.example.physics.CockpitTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class EngineAudioSynthesizer {
    private val sampleRate = 44100
    private var audioTrack: AudioTrack? = null
    private var renderJob: Job? = null

    @Volatile
    private var currentCar: TunedCarSpec? = null

    @Volatile
    private var telemetry: CockpitTelemetry = CockpitTelemetry()

    @Volatile
    private var throttleAmount: Float = 0f

    @Volatile
    private var muted: Boolean = false

    private var lastBovMs: Long = 0L
    private var bovEnvelope: Float = 0f
    private var lastShiftMs: Long = 0L
    private var shiftClunkEnv: Float = 0f
    private var lastGrindMs: Long = 0L
    private var grindCrunchEnv: Float = 0f
    private var blinkTimerSec: Double = 0.0
    private var blinkPhaseOn: Boolean = false
    private var blinkClickEnv: Float = 0f

    fun updateState(car: TunedCarSpec, state: CockpitTelemetry, throttle: Float) {
        currentCar = car
        telemetry = state
        throttleAmount = throttle

        if (state.bovTriggeredAtMs > lastBovMs) {
            lastBovMs = state.bovTriggeredAtMs
            bovEnvelope = 1.0f
        }
        if (state.lastShiftAtMs > lastShiftMs) {
            lastShiftMs = state.lastShiftAtMs
            shiftClunkEnv = 1.0f
        }
        if (state.gearGrindAtMs > lastGrindMs) {
            lastGrindMs = state.gearGrindAtMs
            grindCrunchEnv = 1.0f
        }
    }

    fun setMuted(isMuted: Boolean) {
        muted = isMuted
    }

    fun start(scope: CoroutineScope) {
        if (renderJob?.isActive == true) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack = track
        track.play()

        renderJob = scope.launch(Dispatchers.Default) {
            val chunkSamples = 512
            val pcmBuffer = ShortArray(chunkSamples)
            var phase1 = 0.0
            var phase2 = 0.0
            var turboPhase = 0.0
            var crankPhase = 0.0
            var grindPhase = 0.0
            var smoothedRpm = 800.0
            val twoPi = 2.0 * PI

            while (isActive) {
                val car = currentCar
                val state = telemetry
                val dt = chunkSamples.toDouble() / sampleRate

                // Turn signal relay click-clack (~1.4 Hz)
                val blinkerActive = state.leftIndicatorOn || state.rightIndicatorOn || state.hazardsOn
                if (blinkerActive) {
                    blinkTimerSec += dt
                    if (blinkTimerSec >= 0.36) {
                        blinkTimerSec = 0.0
                        blinkPhaseOn = !blinkPhaseOn
                        blinkClickEnv = 1.0f
                    }
                } else {
                    blinkTimerSec = 0.0
                    blinkPhaseOn = false
                }

                if (car == null || muted) {
                    pcmBuffer.fill(0)
                    track.write(pcmBuffer, 0, pcmBuffer.size)
                    continue
                }

                val targetRpm = state.rpm.toDouble().coerceAtLeast(if (state.engineRunning) 600.0 else 0.0)
                val firingMult = car.base.engineType.firingOrderMultiplier
                val exhaustBoost = 1.0 + car.exhaustStage * 0.18
                val load = throttleAmount.toDouble().coerceIn(0.0, 1.0)
                val isEv = car.isElectric
                val isV8OrDeep = car.base.engineType == EngineType.V8 || car.base.engineType == EngineType.V6
                val isRotary = car.base.engineType == EngineType.ROTARY
                val damageRoughness = ((60f - state.engineHealthPct).coerceAtLeast(0f) / 60f).toDouble()

                for (i in 0 until chunkSamples) {
                    smoothedRpm += (targetRpm - smoothedRpm) * 0.008
                    var sample = 0.0

                    // 1. Starter Crank Sound
                    if (state.isCranking && !isEv) {
                        crankPhase += twoPi * 11.5 / sampleRate
                        val pulse = (sin(crankPhase) * 0.5 + 0.5)
                        sample += sin(crankPhase * 7.0) * pulse * 0.32
                    }

                    // 2. Engine / EV Motor Sound
                    if (state.engineRunning) {
                        if (isEv) {
                            val evFreq = 110.0 + (state.speedKmh * 4.5) + (smoothedRpm * 0.03)
                            phase1 += twoPi * evFreq / sampleRate
                            phase2 += twoPi * (evFreq * 2.02) / sampleRate
                            val evLevel = (0.04 + (state.speedKmh / 250.0) * 0.20 + load * 0.10).coerceAtMost(0.35)
                            sample += (sin(phase1) * 0.65 + sin(phase2) * 0.35) * evLevel
                        } else {
                            val baseFreq = (smoothedRpm / 60.0) * (firingMult / 2.0)
                            phase1 += twoPi * baseFreq / sampleRate
                            phase2 += twoPi * (baseFreq * if (isV8OrDeep) 0.5 else 1.5) / sampleRate
                            if (phase1 > twoPi) phase1 -= twoPi
                            if (phase2 > twoPi) phase2 -= twoPi

                            val fundamental = sin(phase1)
                            val harmonic2 = sin(phase1 * 2.0) * (0.35 + load * 0.35)
                            val harmonic3 = sin(phase1 * 3.0) * (0.15 + load * 0.28 + if (state.isOverRevving) 0.35 else 0.0)
                            val subOrGrowl = sin(phase2) * if (isV8OrDeep) 0.45 else if (isRotary) 0.38 else 0.22

                            val misfireDip = if (damageRoughness > 0.1 && Random.nextDouble() < damageRoughness * 0.06) 0.45 else 1.0
                            val roughness = (Random.nextDouble() * 2.0 - 1.0) * (0.04 + load * 0.06 + damageRoughness * 0.12) * exhaustBoost
                            val rawEngine = (fundamental * 0.48 + harmonic2 + harmonic3 + subOrGrowl + roughness) * misfireDip
                            val shaped = kotlin.math.tanh(rawEngine * (0.9 + load * 0.6))
                            val rpmVol = (0.16 + (smoothedRpm / car.effectiveRedlineRpm) * 0.16 + load * 0.15) * exhaustBoost
                            sample += shaped * rpmVol.coerceAtMost(0.52)

                            // Metallic valve float / rod knock shimmer during money-shift over-rev
                            if (state.isOverRevving) {
                                sample += sin(phase1 * 7.5) * 0.16 + (Random.nextDouble() * 2.0 - 1.0) * 0.10
                            }
                        }
                    }

                    // 3. Turbo Spool Whistle + Blow-off Valve (BOV)
                    if (state.boostPsi > 1.0f && state.engineRunning) {
                        val turboFreq = 1400.0 + state.boostPsi * 135.0
                        turboPhase += twoPi * turboFreq / sampleRate
                        if (turboPhase > twoPi) turboPhase -= twoPi
                        sample += sin(turboPhase) * (state.boostPsi / 30.0) * 0.08
                    }
                    if (bovEnvelope > 0.01f) {
                        val flutter = sin(i * 0.28) * 0.5 + 0.5
                        val noise = (Random.nextDouble() * 2.0 - 1.0)
                        sample += noise * bovEnvelope * flutter * 0.24
                        bovEnvelope *= 0.9965f
                    }

                    // 4. Exhaust Pop / Crackle on lift-off
                    if (state.exhaustPopIntensity > 0.1f && Random.nextFloat() < 0.012f) {
                        sample += (Random.nextDouble() * 2.0 - 1.0) * state.exhaustPopIntensity * 0.42
                    }

                    // 5. Tire Screech (wheelspin or ABS)
                    val tireNoise = if (state.wheelSpinIntensity > 0.08f || state.absActive) {
                        val intensity = maxOf(state.wheelSpinIntensity, if (state.absActive) 0.55f else 0f)
                        (sin(i * 0.72) * 0.4 + (Random.nextDouble() * 2.0 - 1.0) * 0.6) * intensity * 0.18
                    } else 0.0
                    sample += tireNoise

                    // 6. Mechanical Gear Clunk
                    if (shiftClunkEnv > 0.01f) {
                        sample += sin(i * 0.12) * shiftClunkEnv * 0.22
                        shiftClunkEnv *= 0.982f
                    }

                    // 7. Synchro Gear-Grind Crunch (clutchless / forced shift)
                    if (grindCrunchEnv > 0.01f) {
                        grindPhase += twoPi * 195.0 / sampleRate
                        if (grindPhase > twoPi) grindPhase -= twoPi
                        val toothPulse = if (sin(grindPhase * 0.21) > 0.0) 1.0 else 0.35
                        val metallicRasp = (sin(grindPhase) * 0.5 + sin(grindPhase * 2.73) * 0.35 + (Random.nextDouble() * 2.0 - 1.0) * 0.45)
                        sample += metallicRasp * toothPulse * grindCrunchEnv * 0.46
                        grindCrunchEnv = (grindCrunchEnv - (1f / (sampleRate * 0.34f))).coerceAtLeast(0f)
                    }

                    // 8. Turn Signal Relay Click
                    if (blinkClickEnv > 0.01f) {
                        val tone = if (blinkPhaseOn) 0.25 else 0.18
                        sample += sin(i * 0.55) * blinkClickEnv * tone
                        blinkClickEnv *= 0.96f
                    }

                    val clamped = (sample.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
                    pcmBuffer[i] = clamped
                }

                track.write(pcmBuffer, 0, pcmBuffer.size)
            }
        }
    }

    fun stop() {
        renderJob?.cancel()
        renderJob = null
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
            audioTrack?.release()
        } catch (_: Exception) {
        }
        audioTrack = null
    }
}
