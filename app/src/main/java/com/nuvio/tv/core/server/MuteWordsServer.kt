package com.nuvio.tv.core.server

import android.content.Context
import com.google.gson.Gson
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

/**
 * Small local web page, opened from a QR code on the TV, for typing your own mute-filter
 * words on a phone instead of with the remote.
 */
class MuteWordsServer(
    private val context: Context,
    private val currentWords: () -> List<String>,
    private val onWordsSaved: (List<String>) -> Unit,
    private val logoProvider: () -> ByteArray?,
    port: Int
) : NanoHTTPD(port) {

    private val gson = Gson()

    override fun serve(session: IHTTPSession): Response = when {
        session.method == Method.GET && session.uri == "/" -> newFixedLengthResponse(
            Response.Status.OK,
            "text/html; charset=utf-8",
            MuteWordsWebPage.html(context)
        )
        session.method == Method.GET && session.uri == "/logo.png" -> serveLogo()
        session.method == Method.GET && session.uri == "/api/words" ->
            jsonResponse(Response.Status.OK, gson.toJson(mapOf("words" to currentWords())))
        session.method == Method.POST && session.uri == "/api/words" -> handleSave(session)
        else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
    }

    private fun serveLogo(): Response {
        val bytes = logoProvider() ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        return newFixedLengthResponse(Response.Status.OK, "image/png", ByteArrayInputStream(bytes), bytes.size.toLong())
    }

    private fun handleSave(session: IHTTPSession): Response {
        val length = session.headers["content-length"]?.toIntOrNull()
        if (length == null || length < 0 || length > MAX_BODY_BYTES) {
            return jsonResponse(Response.Status.BAD_REQUEST, """{"error":"invalid"}""")
        }
        val bytes = ByteArray(length)
        var offset = 0
        while (offset < bytes.size) {
            val read = session.inputStream.read(bytes, offset, bytes.size - offset)
            if (read <= 0) break
            offset += read
        }
        if (offset != bytes.size) {
            return jsonResponse(Response.Status.BAD_REQUEST, """{"error":"invalid"}""")
        }
        val words = String(bytes, StandardCharsets.UTF_8)
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        onWordsSaved(words)
        return jsonResponse(Response.Status.OK, """{"status":"saved"}""")
    }

    private fun jsonResponse(status: Response.Status, body: String): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body)

    companion object {
        private const val MAX_BODY_BYTES = 64 * 1024

        fun startOnAvailablePort(
            context: Context,
            currentWords: () -> List<String>,
            onWordsSaved: (List<String>) -> Unit,
            logoProvider: () -> ByteArray?,
            startPort: Int = 8104,
            maxAttempts: Int = 10
        ): MuteWordsServer? {
            for (port in startPort until startPort + maxAttempts) {
                val server = MuteWordsServer(context, currentWords, onWordsSaved, logoProvider, port)
                if (runCatching { server.start(SOCKET_READ_TIMEOUT, false) }.isSuccess) return server
            }
            return null
        }
    }
}
