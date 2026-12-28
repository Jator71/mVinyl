package com.msuite.mvinyl

import android.content.Context
import androidx.core.content.edit
import com.msuite.mvinyl.core.Session
import com.msuite.mvinyl.core.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** What was playing, so that it can go on after the app was closed. */
@Serializable
data class SavedQueue(val sessionId: String, val songs: List<Song>)

/** Everything the app remembers. The tokens stay in the app's private storage and out of backups (see the manifest). */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("mvinyl", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val sessionList = ListSerializer(Session.serializer())
    private val queueFile = File(context.filesDir, "queue.json")

    val deviceId: String = prefs.getString("device", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("device", it) } }

    var sessions: List<Session>
        get() = prefs.getString("sessions", null)?.let { runCatching { json.decodeFromString(sessionList, it) }.getOrNull() }.orEmpty()
        private set(value) = prefs.edit { putString("sessions", json.encodeToString(sessionList, value)) }

    var current: Session?
        get() = prefs.getString("current", null)?.let { id -> sessions.firstOrNull { it.id == id } }
        set(value) = prefs.edit { putString("current", value?.id) }

    /** Signing in again to the same server replaces the old sign-in. */
    fun save(session: Session) {
        val old = sessions
        sessions = if (old.any { it.id == session.id }) old.map { if (it.id == session.id) session else it } else old + session
    }

    fun remove(session: Session) {
        sessions = sessions.filter { it.id != session.id }
    }

    var showLyrics: Boolean
        get() = prefs.getBoolean("lyrics", false)
        set(value) = prefs.edit { putBoolean("lyrics", value) }

    var crackle: Boolean
        get() = prefs.getBoolean("crackle", false)
        set(value) = prefs.edit { putBoolean("crackle", value) }

    var showSingle: Boolean
        get() = prefs.getBoolean("single", false)
        set(value) = prefs.edit { putBoolean("single", value) }

    var shuffle: Boolean
        get() = prefs.getBoolean("shuffle", false)
        set(value) = prefs.edit { putBoolean("shuffle", value) }

    var repeat: Int
        get() = prefs.getInt("repeat", 0)
        set(value) = prefs.edit { putInt("repeat", value) }

    /** Written often, so apart from the songs. */
    var place: Pair<Int, Long>
        get() = prefs.getInt("index", 0) to prefs.getLong("position", 0)
        set(value) = prefs.edit { putInt("index", value.first); putLong("position", value.second) }

    fun saveQueue(queue: SavedQueue) {
        // A phone that turns off halfway would otherwise leave half a file.
        val part = File(queueFile.path + ".part")
        part.writeText(json.encodeToString(SavedQueue.serializer(), queue))
        part.renameTo(queueFile)
    }

    fun loadQueue(): SavedQueue? = runCatching { json.decodeFromString(SavedQueue.serializer(), queueFile.readText()) }.getOrNull()
}
