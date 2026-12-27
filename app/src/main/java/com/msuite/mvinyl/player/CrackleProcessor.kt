package com.msuite.mvinyl.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.msuite.mvinyl.core.Crackle
import java.nio.ByteBuffer

/** Mixes the crackle of a record into the music while [on] says so. It is always in the chain, so switching is instant. */
@OptIn(UnstableApi::class)
class CrackleProcessor(private val on: () -> Boolean) : BaseAudioProcessor() {
    private var crackle: Crackle? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        crackle = Crackle(inputAudioFormat.sampleRate)
        return inputAudioFormat
    }

    override fun queueInput(input: ByteBuffer) {
        // The player also hands over its shared empty buffer, which can't be copied into itself.
        if (!input.hasRemaining()) return
        val output = replaceOutputBuffer(input.remaining())
        val crackle = crackle
        val channels = inputAudioFormat.channelCount
        if (crackle == null || !on()) output.put(input)
        else while (input.remaining() >= channels * 2) {
            crackle.next()
            for (channel in 0 until channels) {
                val added = if (channels == 1) (crackle.left + crackle.right) / 2 else if (channel % 2 == 0) crackle.left else crackle.right
                output.putShort((input.short + (added * Short.MAX_VALUE).toInt()).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            }
        }
        output.flip()
    }
}
