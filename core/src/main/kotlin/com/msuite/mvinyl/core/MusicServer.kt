package com.msuite.mvinyl.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** `code` is the HTTP answer, or 0 when there was none. The message is for people. */
class ServerException(message: String, val code: Int = 0, cause: Throwable? = null) : IOException(message, cause)

/** How the app names itself to the server, which shows it in its list of devices. */
data class ClientInfo(val deviceId: String, val deviceName: String, val version: String) {
    internal fun header(token: String?): String {
        // Headers can only hold plain characters.
        fun clean(value: String) = value.map { if (it in ' '..'~' && it != '"' && it != '\\') it else '_' }.joinToString("")
        val parts = listOfNotNull("Client" to "mVinyl", "Device" to deviceName, "DeviceId" to deviceId, "Version" to version, token?.let { "Token" to it })
        return "MediaBrowser " + parts.joinToString(", ") { (name, value) -> "$name=\"${clean(value)}\"" }
    }
}

private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

/** Emby starts some answers with a byte order mark, which isn't JSON. */
private fun <T> read(type: DeserializationStrategy<T>, text: String): T = try {
    json.decodeFromString(type, text.removePrefix("\uFEFF"))
} catch (e: SerializationException) {
    throw ServerException("The server's answer couldn't be read.", cause = e)
}

private suspend fun OkHttpClient.send(request: Request): String = suspendCancellableCoroutine { waiting ->
    val call = newCall(request)
    waiting.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(ServerException("The server can't be reached.", cause = e))

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching {
                response.use {
                    if (!it.isSuccessful) throw ServerException(explain(it.code), it.code)
                    it.body!!.string()
                }
            }
            result.fold({ waiting.resume(it) }, { waiting.resumeWithException(if (it is ServerException) it else ServerException("The connection broke off.", cause = it)) })
        }
    })
}

private fun explain(code: Int) = when (code) {
    401 -> "The server wants you to sign in again."
    403 -> "This user isn't allowed to do that."
    404 -> "The server doesn't have that."
    else -> "The server answered with an error ($code)."
}

private val JSON_TYPE = "application/json".toMediaType()
private fun body(value: JsonObject): RequestBody = value.toString().toRequestBody(JSON_TYPE)
private fun apiOf(kind: ServerKind, url: String) = if (kind == ServerKind.Emby) "$url/emby" else url
private fun authName(kind: ServerKind) = if (kind == ServerKind.Emby) "X-Emby-Authorization" else "Authorization"

/** Finding a server and signing in. */
class SignIn(private val http: OkHttpClient, private val client: ClientInfo) {
    /**
     * What answers at an address someone typed. Without http:// or https:// both are tried, the encrypted one first.
     * Nothing but the question who it is gets sent, so no password goes to the wrong place.
     */
    suspend fun find(typed: String): FoundServer {
        val addresses = addresses(typed)
        if (addresses.isEmpty()) throw ServerException("That isn't a valid address. An example is 192.168.1.10:8096.")
        var problem: ServerException? = null
        for (address in addresses) {
            try {
                return ask(address)
            } catch (e: ServerException) {
                if (problem == null || e.code != 0) problem = e
            }
        }
        throw ServerException(
            if (problem!!.code != 0) "Something answers there, but it isn't mHub, Jellyfin or Emby." else "No server answers there. Check the address, the port and your connection.",
            problem.code, problem,
        )
    }

    private suspend fun ask(address: String): FoundServer {
        val quick = http.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
        suspend fun info(prefix: String): Pair<PublicInfo, String> {
            // Servers behind a proxy often send http on to https. The address they end at is the one to use, because a
            // sign-in doesn't survive being sent on.
            var last: HttpUrl? = null
            val watching = quick.newBuilder().addNetworkInterceptor { chain -> chain.proceed(chain.request().also { last = it.url }) }.build()
            val path = "$prefix/System/Info/Public"
            val answer = read(PublicInfo.serializer(), watching.send(Request.Builder().url(address + path).build()))
            if (answer.Id == null && answer.ServerName == null) throw ServerException("The server's answer couldn't be read.", 200)
            val end = last?.newBuilder()?.query(null)?.build()?.toString()
            return answer to (if (end != null && end.endsWith(path, ignoreCase = true)) end.dropLast(path.length) else address)
        }

        val root = runCatching { info("") }.onFailure { if (it is CancellationException) throw it }
        root.getOrNull()?.let { (answer, url) ->
            val product = answer.ProductName.orEmpty()
            val kind = if (product.startsWith("mHub")) ServerKind.MHub else if ("Jellyfin" in product) ServerKind.Jellyfin else null
            if (kind != null) return FoundServer(kind, answer.ServerName ?: kind.label, url)
        }
        if ((root.exceptionOrNull() as? ServerException)?.code == 0) throw root.exceptionOrNull()!! // nobody there, so not under /emby either
        val (answer, url) = info("/emby")
        return FoundServer(ServerKind.Emby, answer.ServerName ?: ServerKind.Emby.label, url)
    }

    suspend fun signIn(server: FoundServer, name: String, password: String): Session {
        val said = buildJsonObject { put("Username", name); put("Pw", password) }
        val request = Request.Builder().url("${apiOf(server.kind, server.url)}/Users/AuthenticateByName").header(authName(server.kind), client.header(null)).post(body(said)).build()
        val answer = try {
            read(AuthAnswer.serializer(), http.send(request))
        } catch (e: ServerException) {
            if (e.code == 401 || e.code == 400) throw ServerException("The name or password is wrong.", e.code, e)
            throw e
        }
        return Session(server.kind, server.name, server.url, answer.User.Id, answer.User.Name ?: name, answer.AccessToken)
    }

    companion object {
        /** The addresses to try for what someone typed, in order. */
        fun addresses(typed: String): List<String> {
            val text = typed.trim().trimEnd('/')
            if (text.isEmpty() || text.any { it.isWhitespace() }) return emptyList()
            val all = if ("://" in text) listOf(text) else listOf("https://$text", "http://$text")
            return all.mapNotNull { address ->
                // Copied from a browser, the address of Jellyfin or Emby ends in its web page.
                address.toHttpUrlOrNull()?.newBuilder()?.query(null)?.fragment(null)?.build()?.toString()
                    ?.replace(Regex("/web(/index\\.html)?/?$"), "")?.trimEnd('/')
            }
        }
    }
}

/**
 * The music of one server for one person. Jellyfin and Emby have nearly the same API, and mHub answers in Jellyfin's
 * form, so the few differences are all in here.
 */
class MusicServer(base: OkHttpClient, private val client: ClientInfo, val session: Session) {
    private val api = apiOf(session.kind, session.url)
    private val home = api.toHttpUrl()

    /**
     * Adds the sign-in to everything that goes to this server and to nothing else, also when the server sends a request
     * on to another address. Playing uses this too, so no token has to be in an address, where logs would show it.
     */
    val http: OkHttpClient = base.newBuilder().addNetworkInterceptor { chain ->
        val request = chain.request()
        val ours = request.url.host == home.host && request.url.port == home.port && request.url.scheme == home.scheme
        chain.proceed(
            if (ours) request.newBuilder().header(authName(session.kind), client.header(session.token)).build()
            else request.newBuilder().removeHeader(authName(session.kind)).build(),
        )
    }.build()

    /** mHub may look lyrics up online, which takes longer. */
    private val patient = http.newBuilder().readTimeout(30, TimeUnit.SECONDS).build()

    val canFavorite: Boolean get() = session.kind != ServerKind.MHub

    // ------------------------------------------------------------------------------------------------------- lists

    suspend fun artists(): List<Artist> = all("/Artists/AlbumArtists", "sortBy" to "SortName").map(::artist)

    suspend fun albums(): List<Album> = items("MusicAlbum", "sortBy" to "SortName").map(::album)

    suspend fun recentAlbums(limit: Int = 30): List<Album> =
        page("/Items", limit = limit, params = kind("MusicAlbum") + listOf("sortBy" to "DateCreated", "sortOrder" to "Descending")).map(::album)

    suspend fun playlists(): List<Playlist> =
        items("Playlist", "sortBy" to "SortName").filter { it.MediaType == null || it.MediaType == "Audio" }.map { Playlist(it.Id, it.Name.orEmpty(), it.ChildCount, image(it)) }

    /** Oldest first. */
    suspend fun albumsOf(artistId: String): List<Album> =
        items("MusicAlbum", "albumArtistIds" to artistId, "sortBy" to "ProductionYear,SortName").map(::album).sortedBy { it.year ?: Int.MAX_VALUE }

    suspend fun songsOfAlbum(albumId: String): List<Song> =
        items("Audio", "parentId" to albumId, "sortBy" to "ParentIndexNumber,IndexNumber,SortName").map(::song).sortedWith(byTrack)

    /** Album by album, oldest first, and then the songs that are on none of them. */
    suspend fun songsOfArtist(artistId: String): List<Song> = coroutineScope {
        val albums = async { albumsOf(artistId) }
        val songs = items("Audio", "albumArtistIds" to artistId, "sortBy" to "SortName").map(::song).groupBy { it.albumId }
        val order = albums.await().map { it.id }
        order.flatMap { songs[it].orEmpty().sortedWith(byTrack) } + songs.filterKeys { it !in order }.values.flatten()
    }

    suspend fun songsOfPlaylist(playlistId: String): List<Song> = all("/Playlists/$playlistId/Items").filter { it.Type == null || it.Type == "Audio" }.map(::song)

    suspend fun favorites(): List<Song> = if (!canFavorite) emptyList() else items("Audio", "filters" to "IsFavorite", "sortBy" to "SortName").map(::song)

    /** Songs from the whole library at random. The default lasts for more than a day. */
    suspend fun randomSongs(limit: Int = 500): List<Song> = page("/Items", limit = limit, params = kind("Audio") + ("sortBy" to "Random")).map(::song).distinctBy { it.id }

    suspend fun search(text: String): SearchResult = coroutineScope {
        val term = "searchTerm" to text
        val artists = async { page("/Artists/AlbumArtists", limit = 20, params = listOf(term)).map(::artist) }
        val albums = async { page("/Items", limit = 30, params = kind("MusicAlbum") + term).map(::album) }
        val songs = async { page("/Items", limit = 60, params = kind("Audio") + term).map(::song) }
        val playlists = async { page("/Items", limit = 20, params = kind("Playlist") + term).map { Playlist(it.Id, it.Name.orEmpty(), it.ChildCount, image(it)) } }
        SearchResult(artists.await(), albums.await(), songs.await(), playlists.await())
    }

    // ----------------------------------------------------------------------------------------------------- one song

    /** Where a song is played from. The server sends the file as it is when Android can play it, and otherwise an MP3. */
    fun streamUrl(songId: String): String = "$api/Audio/$songId/universal".toHttpUrl().newBuilder()
        .addQueryParameter("userId", session.userId)
        .addQueryParameter("deviceId", client.deviceId)
        .addQueryParameter("container", "mp3,flac,m4a,m4b,aac,ogg,oga,opus,wav")
        .addQueryParameter("transcodingContainer", "mp3")
        .addQueryParameter("transcodingProtocol", "http")
        .addQueryParameter("audioCodec", "mp3")
        .addQueryParameter("maxStreamingBitrate", "140000000")
        .build().toString()

    /** Null when the server has none. */
    suspend fun lyrics(songId: String): Lyrics? {
        val lines = try {
            if (session.kind == ServerKind.Emby) embyLyrics(songId)
            else read(LyricsAnswer.serializer(), get("/Audio/$songId/Lyrics", emptyList(), patient)).Lyrics.map { LyricLine(it.Text.orEmpty().trim(), it.Start?.div(TICKS)) }
        } catch (e: ServerException) {
            if (e.code == 404) return null
            if (e.code == 502) throw ServerException("The lyrics can't be looked up right now.", e.code, e)
            throw e
        }
        return if (lines.any { it.text.isNotEmpty() }) Lyrics(lines) else null
    }

    /** Emby keeps lyrics as the subtitles of a song. */
    private suspend fun embyLyrics(songId: String): List<LyricLine> {
        val source = read(ItemDto.serializer(), get("/Users/${session.userId}/Items/$songId")).MediaSources.firstOrNull() ?: return emptyList()
        val found = source.MediaStreams.filter { it.Type == "Subtitle" }
        val best = found.firstOrNull { it.Codec == "lrc" } ?: found.firstOrNull() ?: return emptyList()
        return read(EmbyTrack.serializer(), get("/Items/$songId/${source.Id}/Subtitles/${best.Index}/Stream.js")).TrackEvents
            .map { LyricLine(it.Text.orEmpty().trim(), it.StartPositionTicks?.div(TICKS)) }
    }

    suspend fun setFavorite(songId: String, favorite: Boolean) {
        val request = Request.Builder().url("$api/Users/${session.userId}/FavoriteItems/$songId")
        http.send((if (favorite) request.post(ByteArray(0).toRequestBody()) else request.delete()).build())
    }

    enum class Report(internal val path: String) { Started("/Sessions/Playing"), Progress("/Sessions/Playing/Progress"), Stopped("/Sessions/Playing/Stopped") }

    /** Tells the server what is playing, so that its dashboard shows it and it can count what was played. */
    suspend fun report(what: Report, songId: String, playSession: String, positionMs: Long, paused: Boolean) {
        val said = buildJsonObject {
            put("ItemId", songId)
            put("PlaySessionId", playSession)
            put("PositionTicks", positionMs * TICKS)
            put("IsPaused", paused)
            put("CanSeek", true)
            put("PlayMethod", "DirectPlay")
            if (what == Report.Progress) put("EventName", if (paused) "Pause" else "TimeUpdate")
        }
        http.send(Request.Builder().url(api + what.path).post(body(said)).build())
    }

    suspend fun signOut() {
        http.send(Request.Builder().url("$api/Sessions/Logout").post(ByteArray(0).toRequestBody()).build())
    }

    // ----------------------------------------------------------------------------------------------------- requests

    private suspend fun get(path: String, params: List<Pair<String, String>> = emptyList(), with: OkHttpClient = http): String {
        val url = (api + path).toHttpUrl().newBuilder()
        for ((name, value) in params) url.addQueryParameter(name, value)
        return with.send(Request.Builder().url(url.build()).build())
    }

    private fun kind(type: String) = listOf("recursive" to "true", "includeItemTypes" to type)

    private suspend fun items(type: String, vararg params: Pair<String, String>) = all("/Items", *(kind(type) + params).toTypedArray())

    private suspend fun page(path: String, start: Int = 0, limit: Int, params: List<Pair<String, String>>): List<ItemDto> = read(
        ItemsAnswer.serializer(),
        // Emby only sends the year, the number of songs and the date when asked.
        get(path, listOf("userId" to session.userId, "startIndex" to "$start", "limit" to "$limit", "fields" to "ProductionYear,ChildCount") + params),
    ).Items

    /** Everything in a list, in parts. Emby doesn't always say how many there are, so a part that isn't full is the last. */
    private suspend fun all(path: String, vararg params: Pair<String, String>): List<ItemDto> {
        val found = LinkedHashMap<String, ItemDto>()
        var entries = 0
        while (true) {
            val part = page(path, entries, PART, params.toList())
            val before = found.size
            // A playlist can hold a song twice, with an ID for each place.
            for ((i, item) in part.withIndex()) found[item.PlaylistItemId ?: if (path.startsWith("/Playlists")) "$entries-$i" else item.Id] = item
            entries += part.size
            // A server that ignores startIndex would send the same for ever.
            if (part.size < PART || found.size == before) return found.values.toList()
        }
    }

    private fun picture(id: String, tag: String) = "$api/Items/$id/Images/Primary".toHttpUrl().newBuilder().addQueryParameter("tag", tag).build().toString()

    private fun image(item: ItemDto): String? = item.ImageTags["Primary"]?.let { picture(item.Id, it) }

    private fun artist(item: ItemDto) = Artist(item.Id, item.Name.orEmpty(), image(item))

    private fun album(item: ItemDto): Album {
        val by = item.AlbumArtists.firstOrNull()
        return Album(item.Id, item.Name.orEmpty(), item.AlbumArtist ?: by?.Name.orEmpty(), by?.ref(), item.ProductionYear, item.ChildCount, image(item))
    }

    private fun song(item: ItemDto) = Song(
        id = item.Id,
        name = item.Name.orEmpty(),
        artist = item.Artists.joinToString(", ").ifEmpty { item.AlbumArtist.orEmpty() },
        album = item.Album.orEmpty(),
        albumId = item.AlbumId,
        albumArtist = item.AlbumArtists.firstOrNull()?.ref(),
        track = item.IndexNumber,
        disc = item.ParentIndexNumber,
        durationMs = (item.RunTimeTicks ?: 0) / TICKS,
        // The album's cover first, so that a whole album shows one picture that is only loaded once.
        imageUrl = item.AlbumPrimaryImageTag?.let { tag -> item.AlbumId?.let { picture(it, tag) } } ?: image(item),
        favorite = item.UserData?.IsFavorite == true,
    )

    companion object {
        /** Servers count time in ticks of 100 nanoseconds. */
        private const val TICKS = 10_000L
        private const val PART = 500
        private val byTrack = compareBy<Song>({ it.disc ?: 1 }, { it.track ?: Int.MAX_VALUE })

        /** The same picture, made smaller by the server. */
        fun sized(imageUrl: String?, pixels: Int): String? = imageUrl?.toHttpUrlOrNull()?.newBuilder()
            ?.setQueryParameter("maxWidth", "$pixels")?.setQueryParameter("maxHeight", "$pixels")?.setQueryParameter("quality", "90")?.build()?.toString()
    }
}

/**
 * Whether a password can go to this address: it is encrypted, or doesn't leave the home (or a private network such as
 * Tailscale's).
 */
fun FoundServer.isSafe(): Boolean {
    val address = url.toHttpUrlOrNull() ?: return false
    val host = address.host
    if (address.isHttps || "." !in host && ":" !in host || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return true
    if (":" in host) return host == "::1" || Regex("^(f[cd]|fe[89ab])").containsMatchIn(host)
    val parts = host.split(".").map { it.toIntOrNull() ?: return false }
    if (parts.size != 4) return false
    val (a, b) = parts
    return a == 10 || a == 127 || a == 192 && b == 168 || a == 172 && b in 16..31 || a == 169 && b == 254 || a == 100 && b in 64..127
}
