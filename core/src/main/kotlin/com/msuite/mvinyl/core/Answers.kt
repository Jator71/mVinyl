@file:Suppress("PropertyName")

package com.msuite.mvinyl.core

import kotlinx.serialization.Serializable

// The parts of the servers' answers that are used, under the servers' own names.

@Serializable
internal data class PublicInfo(val ServerName: String? = null, val ProductName: String? = null, val Id: String? = null)

@Serializable
internal data class AuthAnswer(val AccessToken: String, val User: UserDto)

@Serializable
internal data class UserDto(val Id: String, val Name: String? = null)

@Serializable
internal data class ItemsAnswer(val Items: List<ItemDto> = emptyList())

@Serializable
internal data class NameDto(val Name: String? = null, val Id: String? = null) {
    fun ref(): ArtistRef? = if (Id != null && Name != null) ArtistRef(Id, Name) else null
}

@Serializable
internal data class UserDataDto(val IsFavorite: Boolean = false)

@Serializable
internal data class ItemDto(
    val Id: String,
    val Name: String? = null,
    val Type: String? = null,
    val MediaType: String? = null,
    val PlaylistItemId: String? = null,
    val Album: String? = null,
    val AlbumId: String? = null,
    val AlbumPrimaryImageTag: String? = null,
    val AlbumArtist: String? = null,
    val AlbumArtists: List<NameDto> = emptyList(),
    val Artists: List<String> = emptyList(),
    val IndexNumber: Int? = null,
    val ParentIndexNumber: Int? = null,
    val ProductionYear: Int? = null,
    val ChildCount: Int? = null,
    val RunTimeTicks: Long? = null,
    val ImageTags: Map<String, String> = emptyMap(),
    val UserData: UserDataDto? = null,
    val MediaSources: List<SourceDto> = emptyList(),
)

@Serializable
internal data class SourceDto(val Id: String? = null, val MediaStreams: List<StreamDto> = emptyList())

@Serializable
internal data class StreamDto(val Type: String? = null, val Codec: String? = null, val Index: Int = 0)

@Serializable
internal data class LyricsAnswer(val Lyrics: List<LyricDto> = emptyList())

@Serializable
internal data class LyricDto(val Text: String? = null, val Start: Long? = null)

@Serializable
internal data class EmbyTrack(val TrackEvents: List<EmbyLine> = emptyList())

@Serializable
internal data class EmbyLine(val Text: String? = null, val StartPositionTicks: Long? = null)
