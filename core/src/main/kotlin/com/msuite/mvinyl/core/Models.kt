package com.msuite.mvinyl.core

import kotlinx.serialization.Serializable

enum class ServerKind(val label: String) { MHub("mHub"), Jellyfin("Jellyfin"), Emby("Emby") }

/** A server found at an address, before signing in. */
data class FoundServer(val kind: ServerKind, val name: String, val url: String)

/** A server someone is signed in to. The password is never part of it, only the token the server gave. */
@Serializable
data class Session(
    val kind: ServerKind,
    val name: String,
    /** Without a slash at the end. */
    val url: String,
    val userId: String,
    val userName: String,
    val token: String,
) {
    /** The same person on the same server. */
    val id: String get() = "$url|$userId"

    // The token must not end up in a log by accident.
    override fun toString() = "Session($kind, $name)"
}

@Serializable
data class ArtistRef(val id: String, val name: String)

data class Artist(val id: String, val name: String, val imageUrl: String?)

data class Album(
    val id: String,
    val name: String,
    val artist: String,
    val artistRef: ArtistRef?,
    val year: Int?,
    val songCount: Int?,
    val imageUrl: String?,
)

data class Playlist(val id: String, val name: String, val songCount: Int?, val imageUrl: String?)

/** Saved with the queue, so new fields need a default. */
@Serializable
data class Song(
    val id: String,
    val name: String,
    /** Everyone who sings or plays on it, for showing. */
    val artist: String,
    val album: String = "",
    val albumId: String? = null,
    val albumArtist: ArtistRef? = null,
    val track: Int? = null,
    val disc: Int? = null,
    val durationMs: Long = 0,
    val imageUrl: String? = null,
    val favorite: Boolean = false,
)

data class SearchResult(
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val songs: List<Song> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
) {
    val isEmpty: Boolean get() = artists.isEmpty() && albums.isEmpty() && songs.isEmpty() && playlists.isEmpty()
}
