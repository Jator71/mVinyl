package com.msuite.mvinyl.core

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Asks real servers everything the app asks. Skipped unless MVINYL_TEST_SERVERS names some (see build.gradle.kts). */
class RealServerTest {
    @Test
    fun everythingTheAppAsks() = runBlocking {
        val servers = System.getenv("MVINYL_TEST_SERVERS").orEmpty().split(";").filter { it.isNotBlank() }
        assumeTrue(servers.isNotEmpty())
        for (line in servers) {
            val (address, name, password) = line.split("|")
            check(address, name, password)
        }
    }

    private suspend fun check(address: String, name: String, password: String) {
        val me = ClientInfo("mvinyl-test", "Test – “ø”", "0")
        val http = OkHttpClient()
        val signIn = SignIn(http, me)
        val found = signIn.find(address)
        val refused = runCatching { signIn.signIn(found, name, "$password-wrong") }.exceptionOrNull()
        assertEquals("The name or password is wrong.", refused?.message)
        val server = MusicServer(http, me, signIn.signIn(found, name, password))

        val artists = server.artists()
        val albums = server.albums()
        println("${found.kind} ${found.name}: ${artists.size} artists, ${albums.size} albums, ${server.playlists().size} playlists")
        assertTrue(artists.isNotEmpty() && albums.isNotEmpty())
        assertTrue(albums.all { it.artist.isNotEmpty() })
        assertTrue(albums.any { it.year != null && it.songCount != null })
        assertTrue(server.recentAlbums(3).size in 1..3)

        val most = artists.maxBy { artist -> albums.count { it.artist == artist.name } }
        val own = server.albumsOf(most.id)
        assertEquals(albums.count { it.artist == most.name }, own.size)
        assertEquals(own.mapNotNull { it.year }.sorted(), own.mapNotNull { it.year })
        val songs = server.songsOfArtist(most.id)
        assertEquals(own.map { it.id }, songs.mapNotNull { it.albumId }.distinct())
        assertEquals(server.songsOfAlbum(own.first().id).map { it.id }, songs.takeWhile { it.albumId == own.first().id }.map { it.id })
        assertTrue(songs.all { it.durationMs > 0 && it.artist.isNotEmpty() })

        val random = server.randomSongs()
        assertTrue(random.map { it.id } != server.randomSongs().map { it.id })
        assertTrue(server.search(most.name.take(5)).artists.any { it.id == most.id })
        assertTrue(server.search("no such thing at all").isEmpty)
        for (list in server.playlists()) assertEquals(list.songCount, server.songsOfPlaylist(list.id).size)

        // A song, and a part of it, as when someone moves on to the middle.
        for (container in random.take(12)) {
            val url = server.streamUrl(container.id)
            assertTrue(server.session.token !in url)
            server.http.newCall(Request.Builder().url(url).header("Range", "bytes=1000-1999").build()).execute().use {
                assertEquals(206, it.code)
                assertEquals(1000, it.body!!.bytes().size)
            }
        }
        random.firstNotNullOfOrNull { it.imageUrl }?.let { url ->
            http.newCall(Request.Builder().url(MusicServer.sized(url, 200)!!).build()).execute().use { assertEquals(200, it.code) }
        } ?: println("  no covers")

        val lyrics = random.mapNotNull { server.lyrics(it.id) }
        println("  lyrics for ${lyrics.size} of ${random.size} songs, ${lyrics.count { it.timed }} with times")
        assertTrue(lyrics.any { it.timed })

        val song = random.first()
        if (server.canFavorite) {
            server.setFavorite(song.id, true)
            assertTrue(server.favorites().any { it.id == song.id && it.favorite })
            server.setFavorite(song.id, false)
            assertTrue(server.favorites().none { it.id == song.id })
        }
        server.report(MusicServer.Report.Started, song.id, "test", 0, false)
        server.report(MusicServer.Report.Progress, song.id, "test", 5000, true)
        server.report(MusicServer.Report.Stopped, song.id, "test", 6000, false)
        server.signOut()
        assertEquals(401, (runCatching { server.albums() }.exceptionOrNull() as? ServerException)?.code)
    }
}
