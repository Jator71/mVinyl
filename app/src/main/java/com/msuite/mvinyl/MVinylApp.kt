package com.msuite.mvinyl

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.msuite.mvinyl.core.ClientInfo
import com.msuite.mvinyl.core.MusicServer
import com.msuite.mvinyl.core.Session
import com.msuite.mvinyl.core.SignIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Holds what the screens and the player share: the saved servers and the one in use. */
class MVinylApp : Application(), ImageLoaderFactory {
    val http: OkHttpClient by lazy {
        // A server that has to convert a song first may take a few seconds to answer.
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }
    val store by lazy { Store(this) }
    private val client by lazy {
        val model = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "${Build.MANUFACTURER} ${Build.MODEL}"
        ClientInfo(store.deviceId, model, BuildConfig.VERSION_NAME)
    }
    val signIn by lazy { SignIn(http, client) }

    private val current by lazy { MutableStateFlow(store.current?.let(::serverFor)) }
    val server: StateFlow<MusicServer?> get() = current

    /** Whether the music sounds as if it came from a record. */
    val crackle: StateFlow<Boolean> get() = crackling
    private val crackling by lazy { MutableStateFlow(store.crackle) }

    fun turnCrackle(on: Boolean) {
        store.crackle = on
        crackling.value = on
    }

    fun serverFor(session: Session) = MusicServer(http, client, session)

    fun use(session: Session?) {
        store.current = session
        current.value = session?.let(::serverFor)
    }

    override fun newImageLoader() = ImageLoader.Builder(this).okHttpClient(http).crossfade(true).build()
}
