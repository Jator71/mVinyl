package com.msuite.mvinyl.player

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.msuite.mvinyl.core.Song

/** One place in the queue. `index` is where the player has it, which with random on isn't where it is played. */
data class QueueEntry(val index: Int, val song: Song)

/** What the player is doing, for the screens. */
class Playback(context: Context, private val onError: (String) -> Unit) {
    var song by mutableStateOf<Song?>(null); private set
    var playing by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableStateOf(Player.REPEAT_MODE_OFF); private set
    var queue by mutableStateOf<List<QueueEntry>>(emptyList()); private set
    var index by mutableStateOf(0); private set

    private var controller: MediaController? = null
    private val waiting = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlayerService::class.java))).buildAsync()
    /** What was asked before the player was there. */
    private val asked = mutableListOf<(MediaController) -> Unit>()

    init {
        waiting.addListener({
            val ready = runCatching { waiting.get() }.getOrNull() ?: return@addListener
            controller = ready
            ready.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = read(ready, events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED))
                override fun onPlayerError(error: PlaybackException) = onError(explain(error))
            })
            read(ready, true)
            asked.forEach { it(ready) }
            asked.clear()
        }, ContextCompat.getMainExecutor(context))
    }

    private fun read(player: Player, queueToo: Boolean) {
        index = player.currentMediaItemIndex
        song = player.currentMediaItem?.toSong()
        playing = player.playWhenReady && player.playbackState != Player.STATE_IDLE && player.playbackState != Player.STATE_ENDED
        loading = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        shuffle = player.shuffleModeEnabled
        repeat = player.repeatMode
        if (queueToo) queue = player.currentTimeline.order(player.shuffleModeEnabled).mapNotNull { i -> player.getMediaItemAt(i).toSong()?.let { QueueEntry(i, it) } }
    }

    private fun act(what: (MediaController) -> Unit) {
        controller?.let(what) ?: asked.add(what)
    }

    val positionMs: Long get() = controller?.currentPosition ?: 0
    /** The player knows it better than the server, but only once it has loaded the song. */
    val durationMs: Long get() = controller?.duration?.takeIf { it != C.TIME_UNSET && it > 0 } ?: song?.durationMs ?: 0

    /** `random` null leaves the mode as it is. */
    fun play(songs: List<Song>, start: Int = 0, random: Boolean? = null) = act {
        if (songs.isEmpty()) return@act
        if (random != null) it.shuffleModeEnabled = random
        it.setMediaItems(songs.map { song -> song.toItem() }, start, 0)
        it.prepare()
        it.play()
    }

    fun playNext(song: Song) = act { add(it, song, it.currentMediaItemIndex + 1, true) }
    fun addToQueue(song: Song) = act { add(it, song, it.mediaItemCount, false) }

    private fun add(player: MediaController, song: Song, at: Int, next: Boolean) {
        val first = player.mediaItemCount == 0
        player.addMediaItem(at.coerceAtMost(player.mediaItemCount), song.toItem(next))
        if (first) player.prepare()
    }

    fun toggle() = act { if (playing) it.pause() else resume(it) }

    private fun resume(player: Player) {
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(player.currentTimeline.order(player.shuffleModeEnabled).firstOrNull() ?: 0)
        player.play()
    }

    fun next() = act { it.seekToNext() }
    /** Goes to the start of the song first, as on every player. */
    fun previous() = act { it.seekToPrevious() }
    fun seekTo(positionMs: Long) = act { it.seekTo(positionMs) }
    fun jumpTo(entry: QueueEntry) = act { it.seekToDefaultPosition(entry.index); resume(it) }
    fun remove(entry: QueueEntry) = act { it.removeMediaItem(entry.index) }
    fun toggleShuffle() = act { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun nextRepeat() = act {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun release() = MediaController.releaseFuture(waiting)

    private fun explain(error: PlaybackException) = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "The server can't be reached."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "The server didn't send ${song?.name ?: "the song"}."
        else -> "${song?.name ?: "The song"} can't be played."
    }
}
