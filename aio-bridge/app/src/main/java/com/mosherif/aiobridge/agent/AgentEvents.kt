package com.mosherif.aiobridge.agent

import org.json.JSONObject

/** One event from even-agent's `GET /v1/events`: a background task finished, failed or needs an OK. */
data class AgentEvent(val id: String, val type: String, val title: String, val text: String) {
    /** The notification's title and text. */
    fun headline(): String =
        when (type) {
            "task_done" -> "✓ $title"
            "task_failed" -> "✗ $title"
            "needs_approval" -> "Needs your OK: $title"
            else -> title
        }

    fun body(): String =
        when {
            type == "needs_approval" -> "${text.ifBlank { "Waiting for you" }}. Say yes to your agent."
            text.isNotBlank() -> text
            type == "task_failed" -> "The task stopped."
            else -> "Done."
        }

    companion object {
        fun parse(data: String): AgentEvent? =
            runCatching {
                val j = JSONObject(data)
                AgentEvent(j.getString("id"), j.getString("type"), j.optString("title"), j.optString("text"))
            }.getOrNull()
    }
}

/** Splits a server-sent event stream into `data:` payloads, across chunk boundaries; `:` pings are skipped. */
class SseParser {
    private val buf = StringBuilder()

    fun feed(chunk: String): List<String> {
        buf.append(chunk.replace("\r\n", "\n"))
        val out = mutableListOf<String>()
        while (true) {
            val end = buf.indexOf("\n\n")
            if (end < 0) break
            val block = buf.substring(0, end)
            buf.delete(0, end + 2)
            val data = block.lines().filter { it.startsWith("data:") }.joinToString("\n") { it.removePrefix("data:").trimStart() }
            if (data.isNotEmpty()) out += data
        }
        return out
    }
}
