package io.aznorix.connect

import android.os.Handler
import android.os.Looper
import okhttp3.*
import org.json.JSONObject
import javax.net.ssl.SSLException

// All mutable session and input state lives on the Android main thread.
object Link {
    private val main = Handler(Looper.getMainLooper())
    private var client: OkHttpClient? = null
    private var profile: Pairing? = null
    private var socket: WebSocket? = null
    private var retryMs = 1000L
    private var ready = false
    var epoch = 0L
        private set
    var gamepad = false
        private set
    val online get() = ready
    val running get() = profile != null
    var keyboard = ""
        private set
    var status = "Stopped"
        private set
    val observers = mutableSetOf<() -> Unit>()
    var terminal: (() -> Unit)? = null

    private fun status(value: String) {
        status = value
        observers.toList().forEach { it() }
    }

    fun start(pair: Pairing, descriptor: String) {
        stop()
        client = pair.client()
        profile = pair
        keyboard = descriptor
        retryMs = 1000
        connect()
    }

    private fun connect() {
        val pair = profile ?: return
        status("Connecting to " + pair.host)
        socket = client!!.newWebSocket(Request.Builder().url(pair.url).build(), object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                main.post {
                    if (socket === ws) ws.send(JSONObject().put("type", "hello").put("token", pair.token).toString())
                }
            }

            override fun onMessage(ws: WebSocket, text: String) {
                main.post {
                    if (socket !== ws) return@post
                    val data = runCatching { JSONObject(text) }.getOrNull()
                    if (!ready && data?.optString("type") == "ready" && data.optInt("protocol") == 1) {
                        gamepad = data.optBoolean("gamepad", false)
                        ready = true
                        retryMs = 1000
                        status("Connected to " + pair.host)
                    } else if (!ready || data?.optString("type") == "error") {
                        fail("PC rejected the session or input. Check the receiver.")
                    }
                }
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(code, null)
                ended(ws, code == 1008, false)
            }
            override fun onClosed(ws: WebSocket, code: Int, reason: String) = ended(ws, code == 1008, false)
            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) = ended(ws, false, t is SSLException)
        })
        val attempt = socket
        main.postDelayed({ if (socket === attempt && !ready) attempt?.cancel() }, 12000)
    }

    private fun ended(ws: WebSocket, denied: Boolean, tls: Boolean) {
        main.post {
            if (ws !== socket) return@post
            if (denied || tls) {
                fail("Pairing failed. Import the current file from your PC.")
            } else {
                socket = null
                ready = false
                epoch++
                status("PC offline or busy · retrying")
                main.postDelayed({ if (running) connect() }, retryMs)
                retryMs = (retryMs * 2).coerceAtMost(10000)
            }
        }
    }

    private fun fail(message: String) {
        stop(message)
        terminal?.invoke()
    }

    fun send(event: JSONObject): Boolean {
        val ws = socket ?: return false
        if (!ready) return false
        if (ws.queueSize() > 65536 || !ws.send(event.toString())) {
            ws.cancel()
            return false
        }
        return true
    }

    fun stop(message: String = "Stopped") {
        gamepad = false
        main.removeCallbacksAndMessages(null)
        ready = false
        epoch++
        val ws = socket
        socket = null
        ws?.cancel()
        client?.dispatcher?.executorService?.shutdown()
        client?.connectionPool?.evictAll()
        client = null
        profile = null
        keyboard = ""
        status(message)
    }
}
