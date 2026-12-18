package com.pokeidle.deck.headless

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.random.Random

data class HeadlessCredentials(
    val nick: String,
    val token: String,
    val dispositivo: String? = null
) {
    init {
        require(nick.isNotBlank()) { "nick must not be blank" }
        require(token.isNotBlank()) { "token must not be blank" }
    }
}

enum class HeadlessConnectionStatus {
    STOPPED, CONNECTING, AUTHENTICATING, CONNECTED, RECONNECT_WAIT, ERROR
}

data class HeadlessAccountSnapshot(
    val accountId: Long,
    val status: HeadlessConnectionStatus,
    val reconnectAttempt: Int,
    val lastMessageAtMillis: Long?,
    val lastError: String? = null
)

/**
 * Native multi-account PokeIdle WebSocket runtime.
 *
 * One OkHttp client and one scheduler are shared by up to four independent account
 * sockets. The protocol adapter deliberately exposes raw game frames: game actions
 * must be added only after their payloads have been verified against the live protocol.
 *
 * Credentials are supplied by the caller and renewed tokens are returned through
 * Listener.onCredentialsRenewed. This class never persists or logs credentials.
 */
class HeadlessAccountEngine(
    private val client: OkHttpClient = sharedClient,
    private val config: Config = Config(),
    private val listener: Listener
) : Closeable {

    data class Config(
        val webSocketUrl: String = "wss://pokeidle.io",
        val origin: String = "https://pokeidle.io",
        val userAgent: String = "PokeIdleDeck-Android",
        val allowInsecureForTests: Boolean = false,
        val pingIntervalMillis: Long = 25_000,
        val watchdogIntervalMillis: Long = 10_000,
        val watchdogTimeoutMillis: Long = 35_000,
        val maxAccounts: Int = 4,
        val random: () -> Double = { Random.nextDouble() },
        val nowMillis: () -> Long = { System.currentTimeMillis() }
    ) {
        init {
            require(webSocketUrl.startsWith("wss://") || (allowInsecureForTests && webSocketUrl.startsWith("ws://"))) {
                "PokeIdle WebSocket must use wss://"
            }
            require(origin.startsWith("https://") || (allowInsecureForTests && origin.startsWith("http://"))) {
                "PokeIdle origin must use https://"
            }
            require(pingIntervalMillis > 0 && watchdogIntervalMillis > 0 && watchdogTimeoutMillis > 0)
            require(maxAccounts in 1..4)
        }
    }

    interface Listener {
        fun onStateChanged(snapshot: HeadlessAccountSnapshot) {}
        fun onFrame(accountId: Long, frame: JSONObject) {}
        fun onCredentialsRenewed(accountId: Long, credentials: HeadlessCredentials) {}
        fun onTerminalSessionConflict(accountId: Long, closeCode: Int) {}
    }

    private class AccountConnection(
        val accountId: Long,
        credentials: HeadlessCredentials
    ) {
        @Volatile var credentials: HeadlessCredentials = credentials
        @Volatile var socket: WebSocket? = null
        @Volatile var status: HeadlessConnectionStatus = HeadlessConnectionStatus.STOPPED
        @Volatile var reconnectAttempt: Int = 0
        @Volatile var lastMessageAt: Long? = null
        @Volatile var lastError: String? = null
        @Volatile var manuallyStopped: Boolean = false
        @Volatile var pingTask: ScheduledFuture<*>? = null
        @Volatile var watchdogTask: ScheduledFuture<*>? = null
        @Volatile var reconnectTask: ScheduledFuture<*>? = null
    }

    private val accounts = ConcurrentHashMap<Long, AccountConnection>()
    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "PokeIdle-Headless-Scheduler").apply { isDaemon = true }
    }
    @Volatile private var closed = false

    @Synchronized
    fun connect(accountId: Long, credentials: HeadlessCredentials): Boolean {
        check(!closed) { "HeadlessAccountEngine is closed" }
        require(accountId > 0L) { "accountId must be positive" }
        val existing = accounts[accountId]
        if (existing != null) return false
        require(accounts.size < config.maxAccounts) { "Maximum of ${config.maxAccounts} accounts reached" }

        val connection = AccountConnection(accountId, credentials)
        accounts[accountId] = connection
        openSocket(connection)
        return true
    }

    @Synchronized
    fun updateCredentials(accountId: Long, credentials: HeadlessCredentials): Boolean {
        val connection = accounts[accountId] ?: return false
        connection.credentials = credentials
        return true
    }

    fun sendFrame(accountId: Long, frame: JSONObject): Boolean {
        val socket = accounts[accountId]?.socket ?: return false
        return socket.send(frame.toString())
    }

    @Synchronized
    fun disconnect(accountId: Long): Boolean {
        val connection = accounts.remove(accountId) ?: return false
        connection.manuallyStopped = true
        cancelTasks(connection)
        connection.status = HeadlessConnectionStatus.STOPPED
        publish(connection)
        connection.socket?.close(1000, "Account stopped by user")
        connection.socket = null
        return true
    }

    fun snapshots(): List<HeadlessAccountSnapshot> =
        accounts.values.map(::snapshot).sortedBy { it.accountId }

    private fun openSocket(connection: AccountConnection) {
        if (closed || connection.manuallyStopped) return
        connection.status = HeadlessConnectionStatus.CONNECTING
        connection.lastError = null
        publish(connection)

        val request = Request.Builder()
            .url(config.webSocketUrl)
            .header("Origin", config.origin)
            .header("User-Agent", config.userAgent)
            .build()

        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!isCurrent(connection, webSocket)) {
                    webSocket.cancel()
                    return
                }
                connection.reconnectAttempt = 0
                connection.lastMessageAt = config.nowMillis()
                connection.status = HeadlessConnectionStatus.AUTHENTICATING
                publish(connection)

                val hello = JSONObject()
                    .put("t", "hello")
                    .put("nick", connection.credentials.nick)
                    .put("token", connection.credentials.token)
                    .put("delta", 1)
                connection.credentials.dispositivo?.let { hello.put("dispositivo", it) }
                if (!webSocket.send(hello.toString())) {
                    webSocket.close(1011, "Unable to send hello")
                }
                startLivenessChecks(connection, webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (!isCurrent(connection, webSocket)) return
                handleFrame(connection, text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                // Handle the peer's close frame immediately, then complete the close handshake.
                handleSocketEnd(connection, webSocket, code, reason)
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handleSocketEnd(connection, webSocket, code, reason)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                handleSocketFailure(connection, webSocket, t)
            }
        })
        connection.socket = socket
    }

    private fun handleFrame(connection: AccountConnection, raw: String) {
        val frame = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return
        }
        val type = frame.optString("t")
        if (type !in GATEWAY_ONLY_TYPES) connection.lastMessageAt = config.nowMillis()

        when (type) {
            "welcome" -> {
                connection.status = HeadlessConnectionStatus.CONNECTED
                connection.lastError = null
                publish(connection)
            }
            "sessao.renovada" -> {
                val token = frame.optString("token")
                if (token.isNotBlank()) {
                    val renewed = connection.credentials.copy(token = token)
                    connection.credentials = renewed
                    runCatching { listener.onCredentialsRenewed(connection.accountId, renewed) }
                }
            }
        }
        runCatching { listener.onFrame(connection.accountId, frame) }
    }

    private fun startLivenessChecks(connection: AccountConnection, socket: WebSocket) {
        connection.pingTask?.cancel(false)
        connection.watchdogTask?.cancel(false)
        connection.pingTask = scheduler.scheduleAtFixedRate({
            if (isCurrent(connection, socket)) {
                socket.send(JSONObject().put("t", "ping").toString())
            }
        }, config.pingIntervalMillis, config.pingIntervalMillis, TimeUnit.MILLISECONDS)

        connection.watchdogTask = scheduler.scheduleAtFixedRate({
            val last = connection.lastMessageAt ?: config.nowMillis()
            if (isCurrent(connection, socket) && config.nowMillis() - last > config.watchdogTimeoutMillis) {
                socket.close(4000, "watchdog timeout")
            }
        }, config.watchdogIntervalMillis, config.watchdogIntervalMillis, TimeUnit.MILLISECONDS)
    }

    private fun handleSocketEnd(
        connection: AccountConnection,
        socket: WebSocket,
        code: Int,
        reason: String
    ) {
        if (!isCurrent(connection, socket)) return
        connection.socket = null
        cancelLivenessTasks(connection)
        if (connection.manuallyStopped || closed) return

        if (isTerminalSessionCloseCode(code)) {
            connection.status = HeadlessConnectionStatus.ERROR
            connection.lastError = "Session rejected (close code $code)"
            publish(connection)
            if (code == 4001) runCatching {
                listener.onTerminalSessionConflict(connection.accountId, code)
            }
            return
        }
        scheduleReconnect(connection, code, reason)
    }

    private fun handleSocketFailure(
        connection: AccountConnection,
        socket: WebSocket,
        error: Throwable
    ) {
        if (!isCurrent(connection, socket)) return
        connection.socket = null
        cancelLivenessTasks(connection)
        if (connection.manuallyStopped || closed) return
        connection.lastError = error.javaClass.simpleName
        scheduleReconnect(connection, 0, error.message.orEmpty())
    }

    private fun scheduleReconnect(connection: AccountConnection, closeCode: Int, reason: String) {
        connection.reconnectTask?.cancel(false)
        connection.reconnectAttempt += 1
        val delay = reconnectDelay(connection.reconnectAttempt, closeCode)
        connection.status = HeadlessConnectionStatus.RECONNECT_WAIT
        connection.lastError = reason.take(160).takeIf { it.isNotBlank() }
        publish(connection)
        connection.reconnectTask = scheduler.schedule({
            synchronized(this) {
                if (!closed && accounts[connection.accountId] === connection &&
                    !connection.manuallyStopped && connection.socket == null
                ) openSocket(connection)
            }
        }, delay, TimeUnit.MILLISECONDS)
    }

    private fun reconnectDelay(attempt: Int, closeCode: Int): Long {
        val random = config.random().coerceIn(0.0, 1.0)
        if (attempt <= 1) {
            return if (closeCode == 1012) (1_000 + random * 14_000).toLong()
            else (800 + random * 1_700).toLong()
        }
        val cap = min(30_000.0, 2_000.0 * Math.pow(2.0, (attempt - 2).toDouble()))
        return (cap / 2 + random * cap / 2).toLong()
    }

    private fun isCurrent(connection: AccountConnection, socket: WebSocket): Boolean =
        accounts[connection.accountId] === connection && connection.socket === socket

    private fun cancelLivenessTasks(connection: AccountConnection) {
        connection.pingTask?.cancel(false)
        connection.pingTask = null
        connection.watchdogTask?.cancel(false)
        connection.watchdogTask = null
    }

    private fun cancelTasks(connection: AccountConnection) {
        cancelLivenessTasks(connection)
        connection.reconnectTask?.cancel(false)
        connection.reconnectTask = null
    }

    private fun snapshot(connection: AccountConnection) = HeadlessAccountSnapshot(
        accountId = connection.accountId,
        status = connection.status,
        reconnectAttempt = connection.reconnectAttempt,
        lastMessageAtMillis = connection.lastMessageAt,
        lastError = connection.lastError
    )

    private fun publish(connection: AccountConnection) {
        runCatching { listener.onStateChanged(snapshot(connection)) }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        accounts.values.toList().forEach { connection ->
            connection.manuallyStopped = true
            cancelTasks(connection)
            connection.socket?.close(1001, "Deck runtime shutting down")
            connection.socket = null
            connection.status = HeadlessConnectionStatus.STOPPED
            publish(connection)
        }
        accounts.clear()
        scheduler.shutdownNow()
    }

    companion object {
        internal fun isTerminalSessionCloseCode(code: Int): Boolean = code == 4001 || code == 4003

        private val GATEWAY_ONLY_TYPES = setOf(
            "chat", "chat.historico", "chat.del", "chat.fixadas", "chat.fixada",
            "chat.interrompido", "chat.aviso", "shiny.captura", "lendario.captura",
            "drop.raro", "mg", "pong", "sessao.renovada"
        )

        val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build()
        }
    }
}

