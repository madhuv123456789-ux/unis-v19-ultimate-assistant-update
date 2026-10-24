package com.unis.assistant

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class VoipCallAudioSessionTest {
    @Test
    fun downmixesAndResamples48KhzMonoPcmTo16Khz() {
        val input = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(100)
            .putShort(200)
            .putShort(300)
            .putShort(400)
            .putShort(500)
            .putShort(600)
        input.flip()

        val result = downmixResamplePcm16To16k(input, 16, 48_000, 1, 6)
        val output = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals(4, result.size)
        assertEquals(200, output.short.toInt())
        assertEquals(500, output.short.toInt())
    }

    @Test
    fun downmixesStereoBeforeResampling() {
        val input = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        repeat(6) {
            input.putShort(100)
            input.putShort(300)
        }
        input.flip()

        val output = ByteBuffer.wrap(
            downmixResamplePcm16To16k(input, 16, 48_000, 2, 6)
        ).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals(200, output.short.toInt())
        assertEquals(200, output.short.toInt())
    }

    @Test
    fun respectsInputBufferPositionWithoutAdvancingIt() {
        val input = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(999)
            .putShort(100)
            .putShort(200)
            .putShort(300)
        input.flip()
        input.position(2)

        val result = downmixResamplePcm16To16k(input, 16, 16_000, 1, 3)
        val output = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals(2, input.position())
        assertEquals(100, output.short.toInt())
        assertEquals(200, output.short.toInt())
        assertEquals(300, output.short.toInt())
    }

    @Test
    fun upsample8KhzAudioToRecognizerRateInsteadOfRejectingTheCallFrame() {
        val input = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(100)
            .putShort(200)
        input.flip()

        val output = ByteBuffer.wrap(
            downmixResamplePcm16To16k(input, 16, 8_000, 1, 2)
        ).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals(8, output.remaining())
        assertEquals(100, output.short.toInt())
        assertEquals(100, output.short.toInt())
        assertEquals(200, output.short.toInt())
        assertEquals(200, output.short.toInt())
    }

    @Test
    fun rejectsUnsupportedPcmFormats() {
        assertThrows(IllegalArgumentException::class.java) {
            downmixResamplePcm16To16k(ByteBuffer.allocate(4), 8, 48_000, 1, 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            downmixResamplePcm16To16k(ByteBuffer.allocate(4), 16, 7_000, 1, 2)
        }
    }
}
