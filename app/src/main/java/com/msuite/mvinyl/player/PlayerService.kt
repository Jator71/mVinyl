package com.msuite.mvinyl.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.msuite.mvinyl.MVinylApp
import com.msuite.mvinyl.MainActivity
import com.msuite.mvinyl.SavedQueue
import com.msuite.mvinyl.core.ServerKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import java.util.concurrent.TimeUnit

/** Plays the music, also while the app isn't open. The screens control it through a MediaController. */
@OptIn(UnstableApi::class)
class PlayerService : MediaSessionService() {
    private lateinit var app: MVinylApp
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private lateinit var reports: Reports
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var saving: Job? = null
    private var newQueue = false
    private var failures = 0

    override fun onCreate() {
        super.onCreate()
        app = application as MVinylApp
        reports = Reports()
        val network = getSystemService(ConnectivityManager::class.java)
        // mHub converts a whole song before it sends the first of it.
        val calls = Call.Factory { request -> (app.server.value?.http ?: app.http).newBuilder().readTimeout(90, TimeUnit.SECONDS).build().newCall(request) }
        val source = ResolvingDataSource.Factory(OkHttpDataSource.Factory(calls)) { spec ->
            // mHub can have a lower limit for mobile data, but only knows about it when it is told.
            val mobile = network.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            if (mobile && app.server.value?.session?.kind == ServerKind.MHub) spec.withUri(spec.uri.buildUpon().appendQueryParameter("connection", "cellular").build()) else spec
        }
        player = ExoPlayer.Builder(this, Sound())
            .setMediaSourceFactory(DefaultMediaSourceFactory(source))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.repeatMode = app.store.repeat
        player.shuffleModeEnabled = app.store.shuffle
        player.addListener(Listener())
        player.addListener(reports)
        restore()?.let { player.setMediaItems(it.mediaItems, it.startIndex, it.startPositionMs) }

        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra(MainActivity.SHOW_PLAYER, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setCallback(Controls()).setSessionActivity(open).build()

        // The songs of one server mean nothing to another.
        scope.launch {
            app.server.drop(1).collect {
                player.stop()
                player.clearMediaItems()
            }
        }
        scope.launch {
            while (isActive) {
                delay(10_000)
                if (player.isPlaying) savePlace()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        savePlace()
        reports.end()
        session.release()
        player.release()
        scope.cancel()
        super.onDestroy()
    }

    /** The usual player, with the crackle of a record in its sound. */
    private inner class Sound : DefaultRenderersFactory(this) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(CrackleProcessor { app.crackle.value }))
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .build()
    }

    // ----------------------------------------------------------------------------------------------- the last queue

    private fun restore(): MediaItemsWithStartPosition? {
        val saved = app.store.loadQueue()?.takeIf { it.sessionId == app.server.value?.session?.id && it.songs.isNotEmpty() } ?: return null
        val (index, position) = app.store.place
        return MediaItemsWithStartPosition(playable(saved.songs.map { it.toItem() }), index.coerceIn(saved.songs.indices), position)
    }

    private fun playable(items: List<MediaItem>): MutableList<MediaItem> {
        val server = app.server.value ?: return mutableListOf()
        return items.mapTo(mutableListOf()) { it.buildUpon().setUri(server.streamUrl(it.mediaId)).build() }
    }

    private fun savePlace() {
        if (player.mediaItemCount > 0) app.store.place = player.currentMediaItemIndex to player.currentPosition
    }

    private fun saveQueue() {
        val id = app.server.value?.session?.id ?: return
        val songs = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).toSong() }
        saving?.cancel()
        saving = scope.launch {
            delay(500) // several changes often come together
            launch(Dispatchers.IO) { runCatching { app.store.saveQueue(SavedQueue(id, songs)) } }
        }
    }

    // --------------------------------------------------------------------------------------------------- random order

    /**
     * Puts the song that is playing first in the random order. The player would leave it at a random place, and the
     * songs before that place would never be heard.
     */
    private fun shuffleFromHere() {
        val count = player.mediaItemCount
        if (count == 0) return
        val here = player.currentMediaItemIndex
        order(listOf(here) + (0 until count).filter { it != here }.shuffled())
    }

    /** With random on, a song chosen as the next one would end up anywhere. */
    private fun placeNext() {
        val here = player.currentMediaItemIndex
        val chosen = here + 1
        if (chosen >= player.mediaItemCount || !player.getMediaItemAt(chosen).playNext) return
        val order = player.currentTimeline.order(shuffled = true)
        if (order.getOrNull(order.indexOf(here) + 1) == chosen) return
        order(order.toMutableList().apply { remove(chosen); add(indexOf(here) + 1, chosen) })
    }

    private fun order(indices: List<Int>) = player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(indices.toIntArray(), System.nanoTime()))

    private inner class Listener : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            if (newQueue && !timeline.isEmpty) {
                newQueue = false
                if (player.shuffleModeEnabled) shuffleFromHere()
            } else if (player.shuffleModeEnabled) placeNext()
            saveQueue()
            savePlace()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            app.store.shuffle = shuffleModeEnabled
            if (shuffleModeEnabled) shuffleFromHere()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            app.store.repeat = repeatMode
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = savePlace()

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) failures = 0
            savePlace()
        }

        /** One broken song shouldn't end the music, but when the server is gone the next song wouldn't play either. */
        override fun onPlayerError(error: PlaybackException) {
            val song = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> false
                else -> true
            }
            if (song && ++failures <= 3 && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    private inner class Controls : MediaSession.Callback {
        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(playable(mediaItems))

        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            newQueue = true
            return Futures.immediateFuture(MediaItemsWithStartPosition(playable(mediaItems), startIndex, startPositionMs))
        }

        override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaItemsWithStartPosition> =
            restore()?.let { Futures.immediateFuture(it) } ?: Futures.immediateFailedFuture(UnsupportedOperationException("Nothing was playing."))
    }

    // ------------------------------------------------------------------------------------------- telling the server

    /** Tells the server which song is playing, for its dashboard and play counts. Music never waits for it. */
    private inner class Reports : Player.Listener {
        private val sender = PlayReports(app, scope)
        private var clock: Job? = null

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            clock?.cancel()
            if (isPlaying) {
                val id = player.currentMediaItem?.mediaId ?: return
                sender.playing(id, player.currentPosition)
                clock = scope.launch {
                    while (isActive) {
                        delay(10_000)
                        sender.progress(player.currentPosition, paused = false)
                    }
                }
            } else if (player.playbackState == Player.STATE_READY) sender.progress(player.currentPosition, paused = true)
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            val moved = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION || old.mediaItem?.mediaId != new.mediaItem?.mediaId
            if (!moved) return
            sender.stopped(old.positionMs)
            new.mediaItem?.let { if (player.isPlaying) sender.playing(it.mediaId, new.positionMs) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) sender.stopped(player.currentPosition)
        }

        fun end() = sender.stopped(player.currentPosition)
    }
}

/** The songs of a queue in the order they are played. */
fun Timeline.order(shuffled: Boolean): List<Int> {
    if (isEmpty) return emptyList()
    return generateSequence(getFirstWindowIndex(shuffled)) { index -> getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffled).takeIf { it != C.INDEX_UNSET } }.toList()
}
