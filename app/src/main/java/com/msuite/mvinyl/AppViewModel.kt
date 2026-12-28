package com.msuite.mvinyl

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.msuite.mvinyl.core.Artist
import com.msuite.mvinyl.core.FoundServer
import com.msuite.mvinyl.core.Lyrics
import com.msuite.mvinyl.core.MusicServer
import com.msuite.mvinyl.core.Session
import com.msuite.mvinyl.core.Song
import com.msuite.mvinyl.core.isSafe
import com.msuite.mvinyl.player.Playback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Tab(val label: String) { Artists("Artists"), Albums("Albums"), Playlists("Playlists") }

/** `key` tells pages apart, and is where a page's list and scroll position are kept. */
sealed interface Page {
    val key: String

    data object Home : Page { override val key = "home" }
    data object Search : Page { override val key = "search" }
    data object Settings : Page { override val key = "settings" }
    data object Favorites : Page { override val key = "favorites" }
    data object AddServer : Page { override val key = "add" }
    data class OneArtist(val id: String, val name: String) : Page { override val key = "artist-$id" }
    /** The other details are filled in from the songs when they aren't known yet. */
    data class OneAlbum(val id: String, val name: String, val artist: String, val imageUrl: String?, val year: Int?) : Page { override val key = "album-$id" }
    data class OnePlaylist(val id: String, val name: String, val imageUrl: String?) : Page { override val key = "playlist-$id" }
}

/** A list from the server: on its way, there, or not. While it is loaded again the old one stays. */
data class Load<out T>(val value: T? = null, val error: String? = null, val loading: Boolean = false)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MVinylApp
    private val store = app.store

    var server by mutableStateOf(app.server.value); private set
    var sessions by mutableStateOf(store.sessions); private set
    var message by mutableStateOf<String?>(null)
    val playback = Playback(application) { message = it }

    // ------------------------------------------------------------------------------------------------------- pages

    var tab by mutableStateOf(Tab.Artists)
    private val pages = mutableStateListOf<Page>(if (server == null) Page.AddServer else Page.Home)
    val page: Page get() = pages.last()
    val canGoBack: Boolean get() = pages.size > 1
    var showPlayer by mutableStateOf(false)
    var showQueue by mutableStateOf(false)

    fun open(page: Page) {
        showPlayer = false
        if (this.page != page) pages.add(page)
    }

    fun back() {
        if (canGoBack) pages.removeAt(pages.lastIndex)
    }

    // -------------------------------------------------------------------------------------------------------- lists

    private val loads = mutableStateMapOf<String, Load<Any>>()
    private val jobs = mutableMapOf<String, Job>()

    @Suppress("UNCHECKED_CAST") // a key always belongs to the same kind of list
    fun <T : Any> loaded(key: String): Load<T> = (loads[key] ?: Load<Any>(loading = true)) as Load<T>

    fun load(key: String, again: Boolean = false, get: suspend MusicServer.() -> Any) {
        val from = server ?: return
        val old = loads[key]
        if (jobs[key]?.isActive == true || (!again && old?.value != null)) return
        loads[key] = Load(old?.value, loading = true)
        jobs[key] = viewModelScope.launch {
            val result = try {
                Load(from.get())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load(old?.value, e.message ?: "Something went wrong.")
            }
            if (server === from) {
                loads[key] = result
                if (result.error != null && result.value != null) message = result.error
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------ servers

    var signingIn by mutableStateOf(false); private set
    var signInError by mutableStateOf<String?>(null)
    /** Set when a password would go over the internet without encryption, until the person has decided. */
    var unsafe by mutableStateOf<FoundServer?>(null)

    fun signIn(address: String, name: String, password: String, evenUnsafe: Boolean = false) {
        if (signingIn) return
        signingIn = true
        signInError = null
        viewModelScope.launch {
            try {
                val found = if (evenUnsafe) unsafe ?: app.signIn.find(address) else app.signIn.find(address)
                unsafe = null
                if (!found.isSafe() && !evenUnsafe) {
                    unsafe = found
                    return@launch
                }
                val session = app.signIn.signIn(found, name.trim(), password)
                store.save(session)
                use(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                signInError = e.message ?: "Something went wrong."
            } finally {
                signingIn = false
            }
        }
    }

    fun use(session: Session?) {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        loads.clear()
        favorites.clear()
        searchText = ""
        lyrics = null
        showPlayer = false
        app.use(session)
        server = app.server.value
        sessions = store.sessions
        pages.clear()
        pages.add(if (session == null) Page.AddServer else Page.Home)
    }

    fun signOut(session: Session) {
        val old = app.serverFor(session)
        store.remove(session)
        if (server?.session?.id == session.id) use(store.sessions.firstOrNull()) else sessions = store.sessions
        // The token is gone from here either way.
        viewModelScope.launch { runCatching { old.signOut() } }
    }

    // ------------------------------------------------------------------------------------------------------- playing

    /** What is being fetched to play, so that its button can show it. */
    var fetching by mutableStateOf<String?>(null); private set

    private fun fetchAndPlay(what: String, random: Boolean?, get: suspend MusicServer.() -> List<Song>) {
        val from = server ?: return
        if (fetching != null) return
        fetching = what
        viewModelScope.launch {
            try {
                val songs = from.get()
                if (server !== from) return@launch
                if (songs.isEmpty()) message = "There are no songs here." else playback.play(songs, if (random == true) songs.indices.random() else 0, random)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message
            } finally {
                fetching = null
            }
        }
    }

    fun playEverything() = fetchAndPlay("everything", true) { randomSongs() }
    fun playArtist(artist: Artist, random: Boolean) = playArtist(artist.id, random)
    fun playArtist(id: String, random: Boolean) = fetchAndPlay("artist-$id", random) { songsOfArtist(id) }

    val crackle get() = app.crackle
    fun turnCrackle(on: Boolean) = app.turnCrackle(on)

    /** Whether the playing screen shows a 45 with the song on its label in place of the album art. */
    var showSingle by mutableStateOf(store.showSingle); private set

    fun turnSingle(on: Boolean) {
        store.showSingle = on
        showSingle = on
    }

    // ------------------------------------------------------------------------------------------------------ favorites

    /** What was changed here, because the lists still have the old state. */
    private val favorites = mutableStateMapOf<String, Boolean>()
    val canFavorite: Boolean get() = server?.canFavorite == true
    fun isFavorite(song: Song) = favorites[song.id] ?: song.favorite

    fun toggleFavorite(song: Song) {
        val on = server ?: return
        val now = !isFavorite(song)
        favorites[song.id] = now
        viewModelScope.launch {
            try {
                on.setFavorite(song.id, now)
                loads.remove(Page.Favorites.key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                favorites[song.id] = !now
                message = e.message
            }
        }
    }

    // --------------------------------------------------------------------------------------------------------- lyrics

    var showLyrics by mutableStateOf(store.showLyrics); private set
    /** The lyrics of one song, by its ID. */
    var lyrics by mutableStateOf<Pair<String, Load<Lyrics>>?>(null); private set
    private var lyricsJob: Job? = null

    fun toggleLyrics() {
        showLyrics = !showLyrics
        store.showLyrics = showLyrics
    }

    /** Only asked for when they are shown, because mHub may look them up online. */
    fun loadLyrics(song: Song, again: Boolean = false) {
        val from = server ?: return
        if (!again && lyrics?.first == song.id && lyrics?.second?.error == null) return
        lyricsJob?.cancel()
        lyrics = song.id to Load(loading = true)
        lyricsJob = viewModelScope.launch {
            lyrics = song.id to try {
                Load(from.lyrics(song.id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load(error = e.message ?: "Something went wrong.")
            }
        }
    }

    // --------------------------------------------------------------------------------------------------------- search

    var searchText by mutableStateOf(""); private set
    private var searchJob: Job? = null

    fun search(text: String) {
        searchText = text
        searchJob?.cancel()
        val term = text.trim()
        searchJob = viewModelScope.launch {
            jobs.remove(SEARCH)?.cancel()
            if (term.isEmpty()) {
                loads.remove(SEARCH)
                return@launch
            }
            delay(300) // not for every letter
            load(SEARCH, again = true) { search(term) }
        }
    }

    override fun onCleared() = playback.release()

    companion object {
        const val SEARCH = "search"
    }
}
