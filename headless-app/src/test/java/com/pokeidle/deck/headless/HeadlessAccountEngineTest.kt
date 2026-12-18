package com.pokeidle.deck.headless

import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class HeadlessAccountEngineTest {
    private val server = MockWebServer()
    private var engine: HeadlessAccountEngine? = null

    private fun createEngine(listener: HeadlessAccountEngine.Listener): HeadlessAccountEngine {
        val httpUrl = server.url("/")
        return HeadlessAccountEngine(
            client = OkHttpClient(),
            config = HeadlessAccountEngine.Config(
                webSocketUrl = httpUrl.toString().replaceFirst("http://", "ws://"),
                origin = httpUrl.toString().trimEnd('/'),
                allowInsecureForTests = true,
                pingIntervalMillis = 100,
                watchdogIntervalMillis = 100,
                watchdogTimeoutMillis = 5_000,
                random = { 0.0 }
            ),
            listener = listener
        ).also { engine = it }
    }

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        engine?.close()
        runCatching { server.shutdown() }
    }

    @Test
    fun sendsNexoCompatibleHelloReceivesWelcomeAndPings() {
        val hello = CountDownLatch(1)
        val connected = CountDownLatch(1)
        val ping = CountDownLatch(1)
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = JSONObject(text)
                when (frame.optString("t")) {
                    "hello" -> {
                        assertEquals("hello", frame.optString("t"))
                        assertEquals("Ash", frame.optString("nick"))
                        assertEquals("test-token", frame.optString("token"))
                        assertEquals(1, frame.optInt("delta"))
                        hello.countDown()
                        webSocket.send(JSONObject().put("t", "welcome").put("estado", JSONObject()).toString())
                    }
                    "ping" -> ping.countDown()
                }
            }
        }))

        val runtime = createEngine(object : HeadlessAccountEngine.Listener {
            override fun onStateChanged(snapshot: HeadlessAccountSnapshot) {
                if (snapshot.status == HeadlessConnectionStatus.CONNECTED) connected.countDown()
            }
        })

        assertTrue(runtime.connect(1, HeadlessCredentials("Ash", "test-token", "device-1")))
        assertTrue(hello.await(3, TimeUnit.SECONDS))
        assertTrue(connected.await(3, TimeUnit.SECONDS))
        assertTrue(ping.await(3, TimeUnit.SECONDS))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun persistsRenewedTokenThroughListenerWithoutLoggingIt() {
        val renewed = CountDownLatch(1)
        var updated: HeadlessCredentials? = null
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (JSONObject(text).optString("t") == "hello") {
                    webSocket.send(JSONObject().put("t", "sessao.renovada").put("token", "renewed-token").toString())
                }
            }
        }))

        val runtime = createEngine(object : HeadlessAccountEngine.Listener {
            override fun onCredentialsRenewed(accountId: Long, credentials: HeadlessCredentials) {
                assertEquals(2L, accountId)
                updated = credentials
                renewed.countDown()
            }
        })

        assertTrue(runtime.connect(2, HeadlessCredentials("Misty", "old-token")))
        assertTrue(renewed.await(3, TimeUnit.SECONDS))
        assertEquals("renewed-token", updated?.token)
        assertEquals("Misty", updated?.nick)
    }

    @Test
    fun stopsOnSessionConflictInsteadOfReconnectLoop() {
        val helloReceived = CountDownLatch(1)
        val closeSent = CountDownLatch(1)
        val conflict = CountDownLatch(1)
        var reportedCode = 0
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (JSONObject(text).optString("t") == "hello") {
                    helloReceived.countDown()
                    if (webSocket.close(4001, "session already active")) closeSent.countDown()
                }
            }
        }))

        val runtime = createEngine(object : HeadlessAccountEngine.Listener {
            override fun onTerminalSessionConflict(accountId: Long, closeCode: Int) {
                assertEquals(3L, accountId)
                reportedCode = closeCode
                conflict.countDown()
            }
        })

        assertTrue(runtime.connect(3, HeadlessCredentials("Brock", "token")))
        assertTrue(helloReceived.await(3, TimeUnit.SECONDS))
        assertTrue(closeSent.await(3, TimeUnit.SECONDS))
        assertTrue(conflict.await(3, TimeUnit.SECONDS))
        Thread.sleep(350)
        assertEquals(4001, reportedCode)
        assertEquals(1, server.requestCount)
        assertEquals(HeadlessConnectionStatus.ERROR, runtime.snapshots().single().status)
    }

    @Test
    fun isolatesFourAccountsAndRejectsDuplicateOrFifthAccount() {
        repeat(4) {
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {}))
        }
        val runtime = createEngine(object : HeadlessAccountEngine.Listener {})
        for (id in 1L..4L) {
            assertTrue(runtime.connect(id, HeadlessCredentials("Trainer$id", "token-$id")))
        }
        assertFalse(runtime.connect(1, HeadlessCredentials("Trainer1", "different")))
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            runtime.connect(5, HeadlessCredentials("Trainer5", "token-5"))
        }
        assertEquals(listOf(1L, 2L, 3L, 4L), runtime.snapshots().map { it.accountId }.sorted())
    }
}
