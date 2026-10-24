package com.unis.assistant

import java.io.IOException
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AssistantStreamingResponseReaderTest {
    @Test
    fun combinesChunkEventsIntoOneResponse() {
        val response = AssistantStreamingResponseReader.read(
            StringReader(
                "event: chunk\n" +
                    "data: {\"text\":\"Hello \"}\n\n" +
                    "event: chunk\n" +
                    "data: {\"type\":\"chunk\",\"text\":\"there.\"}\n\n" +
                    "event: done\n" +
                    "data: {\"type\":\"done\"}\n\n"
            ),
            ::decodePayload
        )

        assertEquals("Hello there.", response)
    }

    @Test
    fun surfacesErrorEventsAndEmptyStreams() {
        val error = assertThrows(IOException::class.java) {
            AssistantStreamingResponseReader.read(
                StringReader("event: error\ndata: {\"error\":\"Provider unavailable\"}\n\n"),
                ::decodePayload
            )
        }
        assertEquals("Provider unavailable", error.message)
        assertThrows(IOException::class.java) {
            AssistantStreamingResponseReader.read(
                StringReader("event: done\ndata: {}\n\n"),
                ::decodePayload
            )
        }
    }

    private fun decodePayload(json: String): AssistantStreamingResponseReader.StreamPayload {
        fun value(name: String): String =
            Regex("\"$name\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1).orEmpty()

        return AssistantStreamingResponseReader.StreamPayload(
            type = value("type"),
            text = value("text"),
            error = value("error"),
            message = value("message")
        )
    }
}
