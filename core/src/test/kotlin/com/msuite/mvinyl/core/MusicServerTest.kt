package com.msuite.mvinyl.core

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicServerTest {
    private val web = MockWebServer()
    private val me = ClientInfo("device-1", "Jörg’s \"phone\"", "0.1")
    private val http = OkHttpClient()

    @After
    fun stop() = web.shutdown()

    private fun answer(with: (RecordedRequest) -> MockResponse) {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = with(request)
        }
    }

    private fun json(text: String) = MockResponse().setBody(text)
    private fun server(kind: ServerKind) = MusicServer(http, me, Session(kind, "Test", web.url("").toString().trimEnd('/'), "u1", "me", "secret"))

    @Test
    fun addressesToTry() {
        assertEquals(listOf("https://music.example.com", "http://music.example.com"), SignIn.addresses(" music.example.com/ "))
        assertEquals(listOf("http://10.0.0.5:8096"), SignIn.addresses("http://10.0.0.5:8096/web/index.html#/home"))
        assertEquals(listOf("https://example.com/jellyfin"), SignIn.addresses("https://example.com/jellyfin/web/"))
        assertEquals(emptyList<String>(), SignIn.addresses("my server"))
        assertEquals(emptyList<String>(), SignIn.addresses(""))
    }

    @Test
    fun whereAPasswordMayGo() {
        fun safe(url: String) = FoundServer(ServerKind.Jellyfin, "", url).isSafe()
        for (url in listOf("https://example.com", "http://192.168.1.10:8096", "http://10.1.2.3", "http://172.20.0.1", "http://100.100.1.1", "http://music:8096", "http://nas.local", "http://[fd00::1]")) assertTrue(url, safe(url))
        for (url in listOf("http://example.com", "http://172.40.0.1", "http://8.8.8.8", "http://100.1.1.1", "http://[2001:db8::1]", "http://10.example.com")) assertTrue(url, !safe(url))
    }

    @Test
    fun tellsServersApart() = runBlocking {
        for ((product, kind) in listOf("mHub (Jellyfin-compatible)" to ServerKind.MHub, "Jellyfin Server" to ServerKind.Jellyfin, null to ServerKind.Emby)) {
            answer { request ->
                val emby = request.path!!.startsWith("/emby/")
                if (emby != (product == null)) MockResponse().setResponseCode(404)
                else json("""{"ServerName":"Home","Id":"1"${product?.let { ""","ProductName":"$it"""" }.orEmpty()}}""")
            }
            assertEquals(kind, SignIn(http, me).find(web.url("").toString()).kind)
        }
        answer { json("<html>a router</html>") }
        val problem = runCatching { SignIn(http, me).find(web.url("").toString()) }.exceptionOrNull()
        assertTrue(problem is ServerException)
    }

    @Test
    fun followsToTheAddressTheServerSendsTo() = runBlocking {
        val real = MockWebServer()
        real.enqueue(json("""{"ServerName":"Home","Id":"1","ProductName":"Jellyfin Server"}"""))
        answer { MockResponse().setResponseCode(301).setHeader("Location", real.url("/sub" + it.path)) }
        assertEquals(real.url("/sub").toString(), SignIn(http, me).find(web.url("").toString()).url)
        real.shutdown()
    }

    @Test
    fun theTokenOnlyGoesToTheServer() {
        // Printing headers would hide what is in them.
        fun sent(to: MockWebServer) = to.takeRequest().headers.map { it.second }
        val other = MockWebServer()
        for (kind in listOf(ServerKind.Jellyfin, ServerKind.Emby)) {
            other.enqueue(MockResponse())
            answer { MockResponse().setResponseCode(302).setHeader("Location", other.url("/elsewhere")) }
            server(kind).http.newCall(Request.Builder().url(server(kind).streamUrl("5")).build()).execute().close()
            assertTrue(sent(web).any { "secret" in it })
            assertTrue(sent(other).none { "secret" in it })
        }
        other.shutdown()
    }

    @Test
    fun readsLongListsInParts() = runBlocking {
        answer { request ->
            val start = request.requestUrl!!.queryParameter("startIndex")!!.toInt()
            // Emby says 0 here.
            json((start until minOf(start + 500, 1100)).joinToString(",", """{"TotalRecordCount":0,"Items":[""", "]}") { """{"Id":"$it","Name":"$it"}""" })
        }
        assertEquals(1100, server(ServerKind.Emby).artists().size)
        // One that always sends the same doesn't keep the app busy for ever.
        answer { json((0 until 500).joinToString(",", """{"Items":[""", "]}") { """{"Id":"$it"}""" }) }
        assertEquals(500, server(ServerKind.Jellyfin).artists().size)
    }

    @Test
    fun keepsASongThatIsInAPlaylistTwice() = runBlocking {
        answer { json("""{"Items":[{"Id":"1","Type":"Audio"},{"Id":"2","Type":"Audio"},{"Id":"1","Type":"Audio"},{"Id":"9","Type":"Movie"}]}""") }
        assertEquals(listOf("1", "2", "1"), server(ServerKind.MHub).songsOfPlaylist("p").map { it.id })
    }

    @Test
    fun ordersDiscsAndTracks() = runBlocking {
        answer { json("""{"Items":[{"Id":"d","ParentIndexNumber":2,"IndexNumber":1},{"Id":"c"},{"Id":"b","IndexNumber":2},{"Id":"a","ParentIndexNumber":1,"IndexNumber":1,"RunTimeTicks":1234560000}]}""") }
        val songs = server(ServerKind.Jellyfin).songsOfAlbum("x")
        assertEquals(listOf("a", "b", "c", "d"), songs.map { it.id })
        assertEquals(123456L, songs[0].durationMs)
    }

    @Test
    fun lyrics() = runBlocking {
        answer { json("""{"Lyrics":[{"Text":"One","Start":10000000},{"Text":"Two","Start":25000000}]}""") }
        val timed = server(ServerKind.Jellyfin).lyrics("1")!!
        assertEquals(listOf(-1, 0, 0, 1), listOf(0L, 1000L, 2499L, 99_000L).map(timed::lineAt))
        answer { json("""{"Lyrics":[{"Text":"One"},{"Text":""}]}""") }
        assertTrue(!server(ServerKind.Jellyfin).lyrics("1")!!.timed)
        answer { json("""{"Lyrics":[]}""") }
        assertNull(server(ServerKind.Jellyfin).lyrics("1"))
        answer { MockResponse().setResponseCode(404) }
        assertNull(server(ServerKind.MHub).lyrics("1"))
        answer { MockResponse().setResponseCode(500) }
        assertEquals(500, (runCatching { server(ServerKind.MHub).lyrics("1") }.exceptionOrNull() as ServerException).code)
    }
}
