package com.msuite.mvinyl.player

import com.msuite.mvinyl.MVinylApp
import com.msuite.mvinyl.core.MusicServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** Sends the reports one after the other, so that a stop never arrives before its start. A lost one doesn't matter. */
class PlayReports(private val app: MVinylApp, scope: CoroutineScope) {
    private class Playing(val server: MusicServer, val songId: String, val id: String = UUID.randomUUID().toString().replace("-", ""))

    private val waiting = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private var now: Playing? = null

    init {
        // The last stop is sent while the service is already going away, so this doesn't end with it.
        @OptIn(DelicateCoroutinesApi::class)
        GlobalScope.launch(Dispatchers.IO) {
            for (send in waiting) withTimeoutOrNull(15_000) { runCatching { send() } }
        }
        scope.coroutineContext[kotlinx.coroutines.Job]?.invokeOnCompletion { waiting.close() }
    }

    fun playing(songId: String, positionMs: Long) {
        val server = app.server.value ?: return
        val old = now
        if (old?.songId == songId && old.server === server) return progress(positionMs, paused = false)
        stopped(0)
        now = Playing(server, songId).also { send(MusicServer.Report.Started, it, positionMs, false) }
    }

    fun progress(positionMs: Long, paused: Boolean) {
        now?.let { send(MusicServer.Report.Progress, it, positionMs, paused) }
    }

    fun stopped(positionMs: Long) {
        now?.let { send(MusicServer.Report.Stopped, it, positionMs, false) }
        now = null
    }

    private fun send(what: MusicServer.Report, playing: Playing, positionMs: Long, paused: Boolean) {
        waiting.trySend { playing.server.report(what, playing.songId, playing.id, positionMs, paused) }
    }
}
