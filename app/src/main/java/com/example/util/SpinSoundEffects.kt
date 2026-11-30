package com.example.util

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates crisp, lightweight PCM tones in memory for Spin & Win wheel ticks
 * and win celebrations without requiring bundled binary audio files or permissions.
 */
object SpinSoundEffects {
  private const val SAMPLE_RATE = 22050

  private val tickSamples: ShortArray by lazy { generateTickSamples() }
  private val winSamples: ShortArray by lazy { generateWinChimeSamples() }

  fun playTick(isMuted: Boolean) {
    if (isMuted) return
    playPcmAsync(tickSamples)
  }

  fun playWin(isMuted: Boolean) {
    if (isMuted) return
    playPcmAsync(winSamples)
  }

  private fun playPcmAsync(samples: ShortArray) {
    Thread {
      var track: AudioTrack? = null
      try {
        val byteCount = samples.size * 2
        val minBuf = AudioTrack.getMinBufferSize(
          SAMPLE_RATE,
          AudioFormat.CHANNEL_OUT_MONO,
          AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return@Thread

        track = AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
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
          .setBufferSizeInBytes(maxOf(byteCount, minBuf))
          .setTransferMode(AudioTrack.MODE_STATIC)
          .build()

        track.write(samples, 0, samples.size)
        track.play()
        val durationMs = (samples.size * 1000L) / SAMPLE_RATE + 40L
        Thread.sleep(durationMs)
      } catch (_: Throwable) {
        // Ignore gracefully in muted / headless / test environments
      } finally {
        try {
          track?.stop()
        } catch (_: Throwable) {
        }
        try {
          track?.release()
        } catch (_: Throwable) {
        }
      }
    }.start()
  }

  private fun generateTickSamples(): ShortArray {
    // 14 ms wooden peg click around 950 Hz with rapid exponential decay
    val count = (SAMPLE_RATE * 0.014).toInt()
    return ShortArray(count) { i ->
      val t = i.toDouble() / SAMPLE_RATE
      val env = exp(-t * 280.0)
      val wave = sin(2.0 * PI * 950.0 * t) * 0.65 + sin(2.0 * PI * 1900.0 * t) * 0.25
      (wave * env * Short.MAX_VALUE * 0.45).toInt().toShort()
    }
  }

  private fun generateWinChimeSamples(): ShortArray {
    // Crisp 3-note ascending luxury chime: C5 (523Hz) -> E5 (659Hz) -> G5 (784Hz)
    val noteDurationSec = 0.11
    val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
    val noteSamples = (SAMPLE_RATE * noteDurationSec).toInt()
    val total = noteSamples * notes.size
    return ShortArray(total) { i ->
      val noteIndex = (i / noteSamples).coerceAtMost(notes.lastIndex)
      val localIndex = i % noteSamples
      val t = localIndex.toDouble() / SAMPLE_RATE
      val freq = notes[noteIndex]
      val fadeIn = (localIndex.toDouble() / (SAMPLE_RATE * 0.008)).coerceIn(0.0, 1.0)
      val decay = exp(-t * if (noteIndex == notes.lastIndex) 7.5 else 14.0)
      val wave = sin(2.0 * PI * freq * t) * 0.8 + sin(2.0 * PI * freq * 2.0 * t) * 0.2
      (wave * fadeIn * decay * Short.MAX_VALUE * 0.4).toInt().toShort()
    }
  }
}
