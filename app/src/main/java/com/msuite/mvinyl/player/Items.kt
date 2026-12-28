package com.msuite.mvinyl.player

import android.net.Uri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.msuite.mvinyl.core.MusicServer
import com.msuite.mvinyl.core.Song
import kotlinx.serialization.json.Json

private const val SONG = "song"
private const val NEXT = "next"
private val json = Json { ignoreUnknownKeys = true }

/** A song for the player. The address isn't in it: the service adds that, because the system drops it on the way. */
fun Song.toItem(playNext: Boolean = false): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(name)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setTrackNumber(track)
            .setDiscNumber(disc)
            .setArtworkUri(MusicServer.sized(imageUrl, 800)?.let(Uri::parse))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setExtras(bundleOf(SONG to json.encodeToString(Song.serializer(), this), NEXT to playNext))
            .build(),
    )
    .build()

fun MediaItem.toSong(): Song? = mediaMetadata.extras?.getString(SONG)?.let { runCatching { json.decodeFromString(Song.serializer(), it) }.getOrNull() }

/** Whether someone chose this song to come right after the one that was playing. */
val MediaItem.playNext: Boolean get() = mediaMetadata.extras?.getBoolean(NEXT) == true
