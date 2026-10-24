package com.unis.assistant

import java.io.BufferedReader
import java.io.IOException
import java.io.Reader

internal object AssistantStreamingResponseReader {
    @JvmStatic
    @Throws(IOException::class)
    fun read(
        reader: Reader,
        decodePayload: (String) -> StreamPayload
    ): String {
        val answer = StringBuilder()
        var event = ""
        BufferedReader(reader).use { bufferedReader ->
            while (true) {
                val line = bufferedReader.readLine() ?: break
                if (line.startsWith("event:")) {
                    event = line.substring(6).trim()
                    continue
                }
                if (!line.startsWith("data:")) {
                    if (line.isEmpty()) event = ""
                    continue
                }

                val data = line.substring(5).trim()
                if (data.isEmpty()) continue
                val payload = decodePayload(data)
                if (event == "error" || payload.type == "error") {
                    val message = payload.error.ifBlank {
                        payload.message.ifBlank { "The assistant request failed." }
                    }
                    throw IOException(message)
                }
                if (event != "chunk" && payload.type != "chunk") continue
                answer.append(payload.text)
                event = ""
            }
        }

        return answer.toString().trim().takeIf(String::isNotEmpty)
            ?: throw IOException("The assistant returned an empty response.")
    }

    data class StreamPayload(
        val type: String = "",
        val text: String = "",
        val error: String = "",
        val message: String = ""
    )
}
