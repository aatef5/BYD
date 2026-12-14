package com.bydassistantng.offline

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class CommandAudioTest {
    @Test fun highFrequencyMicrophoneNoiseDoesNotAliasIntoSpeech() {
        val raw = ByteArray(48000 * 2)
        for (i in 0 until 48000) {
            val value = (sin(2 * PI * 12000 * i / 48000) * 10000).toInt()
            raw[i * 2] = value.toByte(); raw[i * 2 + 1] = (value shr 8).toByte()
        }
        assertTrue(CommandSpeech.rms(CommandSpeech.to16k(raw, 48000)) < CommandSpeech.rms(raw) * 0.05)
    }
    @Test fun vendor48kMicrophoneRetainsSpeechBandEnergyWhenConverted() {
        val raw = ByteArray(48000 * 2)
        for (i in 0 until 48000) {
            val value = (sin(2 * PI * 1000 * i / 48000) * 10000).toInt()
            raw[i * 2] = value.toByte(); raw[i * 2 + 1] = (value shr 8).toByte()
        }
        val converted = CommandSpeech.to16k(raw, 48000)
        assertEquals(32000, converted.size)
        assertEquals(CommandSpeech.rms(raw), CommandSpeech.rms(converted), 100.0)
        assertEquals(0.0, CommandSpeech.rms(ByteArray(3200)), 0.0)
    }
}
