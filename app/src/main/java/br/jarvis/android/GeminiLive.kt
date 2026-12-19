package br.jarvis.android

import android.util.Base64
import okhttp3.*
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject

class GeminiLive(
    private val apiKey: String,
    private val voice: String,
    private val systemPrompt: String,
    private val tools: JSONArray,
    private val onAudio: (ByteArray) -> Unit,
    private val onInterrupted: () -> Unit,
    private val onToolCall: (String, JSONObject) -> JSONObject,
    private val onStatus: (String) -> Unit,
) {
    private val client = OkHttpClient()
    private var ws: WebSocket? = null
    @Volatile private var ready = false

    fun connect() {
        val url = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService." +
            "BidiGenerateContent?key=$apiKey"
        ws = client.newWebSocket(Request.Builder().url(url).build(), listener)
    }

    fun close() {
        ready = false
        ws?.close(1000, "bye")
        ws = null
    }

    fun sendAudio(pcm: ByteArray) {
        if (!ready) return
        val audio = JSONObject()
            .put("data", Base64.encodeToString(pcm, Base64.NO_WRAP))
            .put("mimeType", "audio/pcm;rate=16000")
        ws?.send(JSONObject().put("realtimeInput", JSONObject().put("audio", audio)).toString())
    }

    private fun setupMessage(): String {
        val speech = JSONObject().put(
            "voiceConfig", JSONObject().put(
                "prebuiltVoiceConfig", JSONObject().put("voiceName", voice)
            )
        )
        val gen = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put("speechConfig", speech)
        val sys = JSONObject().put(
            "parts", JSONArray().put(JSONObject().put("text", systemPrompt))
        )
        val setup = JSONObject()
            .put("model", "models/gemini-3.1-flash-live-preview")
            .put("generationConfig", gen)
            .put("systemInstruction", sys)
            .put("tools", tools)
        return JSONObject().put("setup", setup).toString()
    }

    private fun handle(text: String) {
        val msg = JSONObject(text)
        if (msg.has("setupComplete")) {
            ready = true
            onStatus("Ouvindo")
        }
        msg.optJSONObject("serverContent")?.let { sc ->
            if (sc.optBoolean("interrupted")) onInterrupted()
            val parts = sc.optJSONObject("modelTurn")?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val data = parts.getJSONObject(i).optJSONObject("inlineData")?.optString("data")
                    if (!data.isNullOrEmpty()) onAudio(Base64.decode(data, Base64.DEFAULT))
                }
            }
        }
        msg.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { calls ->
            val responses = JSONArray()
            for (i in 0 until calls.length()) {
                val c = calls.getJSONObject(i)
                val name = c.getString("name")
                val result = try {
                    onToolCall(name, c.optJSONObject("args") ?: JSONObject())
                } catch (e: Exception) {
                    JSONObject().put("ok", false).put("erro", e.message ?: "falhou")
                }
                responses.put(
                    JSONObject().put("id", c.getString("id")).put("name", name)
                        .put("response", result)
                )
            }
            val out = JSONObject().put(
                "toolResponse", JSONObject().put("functionResponses", responses)
            )
            ws?.send(out.toString())
        }
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            onStatus("Conectando")
            webSocket.send(setupMessage())
        }
        override fun onMessage(webSocket: WebSocket, text: String) {
            try { handle(text) } catch (_: Exception) {}
        }
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            try { handle(bytes.utf8()) } catch (_: Exception) {}
        }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            ready = false
            onStatus("Sem conexão: ${t.message}")
        }
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            ready = false
            onStatus("Desligado")
        }
    }
}
