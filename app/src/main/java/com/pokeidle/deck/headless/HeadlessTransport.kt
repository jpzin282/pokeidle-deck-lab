package com.pokeidle.deck.headless

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared, browser-independent WebSocket transport for a future PokeIdle protocol adapter.
 *
 * This class intentionally knows nothing about PokeIdle authentication or frame formats.
 * Callers must supply a verified request/handshake and interpret messages in a separate
 * protocol layer. Never pass credentials to logs or diagnostics.
 */
class HeadlessTransport(
    private val client: OkHttpClient = sharedClient
) : Closeable {

    interface Listener {
        fun onConnected(accountId: Long)
        fun onText(accountId: Long, text: String)
        fun onBinary(accountId: Long, bytes: ByteString)
        fun onDisconnected(accountId: Long, code: Int, reason: String)
        fun onFailure(accountId: Long, error: Throwable)
    }

    private val sockets = ConcurrentHashMap<Long, WebSocket>()
    private val closed = AtomicBoolean(false)

    /**
     * Opens one socket for one account. A duplicate open is rejected rather than
     * silently replacing a live connection.
     */
    @Synchronized\n    fun connect(accountId: Long, request: Request, listener: Listener): Boolean {
        check(!closed.get()) { "HeadlessTransport is closed" }
        require(accountId > 0L) { "accountId must be positive" }
        require(request.url.isHttps || request.url.isHttp) { "Unsupported WebSocket URL" }
        require(request.url.scheme == "ws" || request.url.scheme == "wss") {
            "Request URL must use ws:// or wss://"
        }
        if (sockets.containsKey(accountId)) return false

        if (sockets.containsKey(accountId)) return false\n\n        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                listener.onConnected(accountId)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                listener.onText(accountId, text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                listener.onBinary(accountId, bytes)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                sockets.remove(accountId, webSocket)
                listener.onDisconnected(accountId, code, reason)
            }

            override fun onFailure(
                webSocket: WebSocket,
                t: Throwable,
                response: okhttp3.Response?
            ) {
                sockets.remove(accountId, webSocket)
                listener.onFailure(accountId, t)
            }
        })

        val previous = sockets.putIfAbsent(accountId, socket)
        if (previous != null) {
            socket.cancel()
            return false
        }
        return true
    }

    fun sendText(accountId: Long, text: String): Boolean =
        sockets[accountId]?.send(text) ?: false

    fun sendBinary(accountId: Long, bytes: ByteString): Boolean =
        sockets[accountId]?.send(bytes) ?: false

    fun disconnect(accountId: Long, code: Int = 1000, reason: String = "Deck account stopped"): Boolean {
        val socket = sockets.remove(accountId) ?: return false
        return socket.close(code, reason)
    }

    fun activeAccountIds(): Set<Long> = sockets.keys.toSet()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        sockets.entries.toList().forEach { (accountId, socket) ->
            sockets.remove(accountId, socket)
            socket.close(1001, "Deck transport shutting down")
        }
    }

    companion object {
        /**
         * One shared OkHttp connection pool/dispatcher for all account transports.
         * No per-account client or browser process is created.
         */
        val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .pingInterval(25, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build()
        }
    }
}
