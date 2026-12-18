package com.pokeidle.deck.headless

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.Closeable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

/**
 * Stores PokeIdle session material encrypted with an Android Keystore-backed master key.
 * No plaintext fallback is provided: if encrypted storage cannot be opened, fail closed.
 */
class HeadlessCredentialStore(context: Context) {
    private val appContext = context.applicationContext

    private val preferences: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    @Synchronized
    fun save(accountId: Long, credentials: HeadlessCredentials) {
        require(accountId > 0L)
        check(preferences.edit()
            .putString(key(accountId, "nick"), credentials.nick)
            .putString(key(accountId, "token"), credentials.token)
            .putString(key(accountId, "device"), credentials.dispositivo)
            .commit()) { "Could not persist encrypted PokeIdle credentials" }
    }

    @Synchronized
    fun load(accountId: Long): HeadlessCredentials? {
        require(accountId > 0L)
        val nick = preferences.getString(key(accountId, "nick"), null) ?: return null
        val token = preferences.getString(key(accountId, "token"), null) ?: return null
        if (nick.isBlank() || token.isBlank()) return null
        return HeadlessCredentials(nick, token, preferences.getString(key(accountId, "device"), null))
    }

    @Synchronized
    fun remove(accountId: Long) {
        require(accountId > 0L)
        preferences.edit()
            .remove(key(accountId, "nick"))
            .remove(key(accountId, "token"))
            .remove(key(accountId, "device"))
            .commit()
    }

    private fun key(accountId: Long, field: String) = "account.$accountId.$field"

    private companion object {
        const val PREFS_FILE = "headless_account_credentials"
    }
}

/**
 * Lazy runtime facade used by the Lab UI. It never starts accounts automatically:
 * the user must explicitly save/import credentials and start each account.
 */
class HeadlessRuntime(context: Context) : Closeable {
    val credentialStore = HeadlessCredentialStore(context)

    private val _states = MutableStateFlow<Map<Long, HeadlessAccountSnapshot>>(emptyMap())
    val states: StateFlow<Map<Long, HeadlessAccountSnapshot>> = _states.asStateFlow()

    private val engine = HeadlessAccountEngine(listener = object : HeadlessAccountEngine.Listener {
        override fun onStateChanged(snapshot: HeadlessAccountSnapshot) {
            _states.update { it + (snapshot.accountId to snapshot) }
        }

        override fun onCredentialsRenewed(accountId: Long, credentials: HeadlessCredentials) {
            // Persist a renewed server token immediately using encrypted preferences.
            credentialStore.save(accountId, credentials)
        }

        override fun onTerminalSessionConflict(accountId: Long, closeCode: Int) {
            _states.update { current ->
                val previous = current[accountId] ?: return@update current
                current + (accountId to previous.copy(
                    status = HeadlessConnectionStatus.ERROR,
                    lastError = "Session conflict ($closeCode)"
                ))
            }
        }
    })

    fun saveCredentials(accountId: Long, credentials: HeadlessCredentials) =
        credentialStore.save(accountId, credentials)

    fun start(accountId: Long): Boolean {
        val credentials = credentialStore.load(accountId) ?: return false
        return engine.connect(accountId, credentials)
    }

    fun stop(accountId: Long): Boolean = engine.disconnect(accountId)

    fun sendFrame(accountId: Long, frame: JSONObject): Boolean = engine.sendFrame(accountId, frame)

    override fun close() = engine.close()
}
