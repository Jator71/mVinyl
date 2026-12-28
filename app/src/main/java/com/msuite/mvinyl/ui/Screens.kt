package com.msuite.mvinyl.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.msuite.mvinyl.AppViewModel
import com.msuite.mvinyl.Page
import com.msuite.mvinyl.Tab
import com.msuite.mvinyl.player.Playback
import kotlinx.coroutines.delay

@Composable
fun MVinylScreens(vm: AppViewModel) = BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Navy)) {
    val wide = maxWidth >= 600.dp
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }
    BackHandler(vm.canGoBack) { vm.back() }

    val covered = vm.showPlayer && vm.playback.song != null
    if (vm.server == null) SignInPage(vm)
    // A screen reader shouldn't find what is under the playing screen.
    else Row(Modifier.fillMaxSize().then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)) {
        if (wide) NavigationRail(containerColor = Palette.Card) {
            for (tab in Tab.entries) NavigationRailItem(vm.page == Page.Home && vm.tab == tab, { choose(vm, tab) }, { Icon(iconOf(tab), null) }, label = { Text(tab.label) })
        }
        Scaffold(
            Modifier.weight(1f),
            topBar = { Bar(vm) },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column(Modifier.background(Palette.Card)) {
                    MiniPlayer(vm)
                    if (!wide) NavigationBar(containerColor = Palette.Card) {
                        for (tab in Tab.entries) NavigationBarItem(vm.page == Page.Home && vm.tab == tab, { choose(vm, tab) }, { Icon(iconOf(tab), null) }, label = { Text(tab.label) })
                    } else Box(Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)))
                }
            },
        ) { inner -> Box(Modifier.padding(inner).consumeWindowInsets(inner)) { CurrentPage(vm) } }
    }

    AnimatedVisibility(covered, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        BackHandler { if (vm.showQueue) vm.showQueue = false else vm.showPlayer = false }
        Box(Modifier.fillMaxSize()) {
            NowPlaying(vm, sideBySide = this@BoxWithConstraints.maxWidth > this@BoxWithConstraints.maxHeight)
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
        }
    }
}

private fun choose(vm: AppViewModel, tab: Tab) {
    vm.tab = tab
    while (vm.canGoBack) vm.back()
}

private fun iconOf(tab: Tab) = when (tab) {
    Tab.Artists -> Icons.Person
    Tab.Albums -> Icons.Album
    Tab.Playlists -> Icons.Queue
}

@Composable
private fun CurrentPage(vm: AppViewModel) {
    // Keeps where each list was scrolled to while another page is on top of it.
    val saved = rememberSaveableStateHolder()
    val page = vm.page
    val key = if (page == Page.Home) "home-${vm.tab}" else page.key
    saved.SaveableStateProvider("${vm.server?.session?.id}-$key") {
        when (page) {
            Page.Home -> when (vm.tab) {
                Tab.Artists -> ArtistsPage(vm)
                Tab.Albums -> AlbumsPage(vm)
                Tab.Playlists -> PlaylistsPage(vm)
            }
            Page.Search -> SearchPage(vm)
            Page.Settings -> SettingsPage(vm)
            Page.Favorites -> SongsPage(vm, page.key, "Favorites", null, null) { favorites() }
            Page.AddServer -> SignInPage(vm)
            is Page.OneArtist -> ArtistPage(vm, page)
            is Page.OneAlbum -> SongsPage(vm, page.key, page.name, page, page.imageUrl) { songsOfAlbum(page.id) }
            is Page.OnePlaylist -> SongsPage(vm, page.key, page.name, null, page.imageUrl) { songsOfPlaylist(page.id) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Bar(vm: AppViewModel) = TopAppBar(
    title = {
        when (val page = vm.page) {
            Page.Home -> Text(buildAnnotatedString { append("m"); withStyle(SpanStyle(Palette.Gold)) { append("Vinyl") } }, fontWeight = FontWeight.Bold)
            Page.Settings -> Text("Settings")
            Page.AddServer -> Text("Add a server")
            Page.Search -> SearchField(vm)
            is Page.OneArtist -> Text(page.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else -> {}
        }
    },
    navigationIcon = { if (vm.canGoBack) IconButton(vm::back) { Icon(Icons.Back, "Back") } },
    actions = {
        if (vm.page == Page.Home) {
            IconButton({ vm.open(Page.Search) }) { Icon(Icons.Search, "Search") }
            IconButton({ vm.open(Page.Settings) }) { Icon(Icons.Settings, "Settings") }
        }
    },
)

/** The song's position, read twice a second while someone can see it. */
@Composable
fun position(playback: Playback): Long {
    var position by remember { mutableLongStateOf(playback.positionMs) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(playback.song?.id, playback.playing, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                position = playback.positionMs
                delay(if (playback.playing) 250 else 1000)
            }
        }
    }
    return position
}

@Composable
private fun MiniPlayer(vm: AppViewModel) {
    val playback = vm.playback
    val song = playback.song ?: return
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Show what is playing") { vm.showPlayer = true }) {
        val duration = playback.durationMs.coerceAtLeast(1)
        val at = position(playback)
        LinearProgressIndicator({ (at.toFloat() / duration).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(2.dp), trackColor = Palette.Raised, drawStopIndicator = {})
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(song.imageUrl, Modifier.size(44.dp), 200, RoundedCornerShape(4.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(song.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(playback::toggle) { Icon(if (playback.playing) Icons.Pause else Icons.Play, if (playback.playing) "Pause" else "Play") }
            IconButton(playback::next) { Icon(Icons.Next, "Next song") }
        }
    }
}
