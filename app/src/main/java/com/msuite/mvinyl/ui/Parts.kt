package com.msuite.mvinyl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.msuite.mvinyl.AppViewModel
import com.msuite.mvinyl.Page
import com.msuite.mvinyl.core.MusicServer
import com.msuite.mvinyl.core.Song

/** A cover, with a record in its place while there is none. `pixels` is how large the server sends it. */
@Composable
fun Cover(imageUrl: String?, modifier: Modifier, pixels: Int = 400, shape: Shape = RoundedCornerShape(8.dp), empty: ImageVector = Icons.Album) {
    Box(modifier.clip(shape).background(Palette.Raised), contentAlignment = Alignment.Center) {
        Icon(empty, null, Modifier.fillMaxSize(0.5f), tint = Palette.Line)
        if (imageUrl != null) AsyncImage(MusicServer.sized(imageUrl, pixels), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Loads a list and shows it, or why it isn't there. Pulling it down loads it again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T : Any> Loaded(vm: AppViewModel, key: String, get: suspend MusicServer.() -> T, isEmpty: (T) -> Boolean, empty: String, content: @Composable (T) -> Unit) {
    LaunchedEffect(key, vm.server) { vm.load(key) { get() } }
    val load = vm.loaded<T>(key)
    val value = load.value
    val again = { vm.load(key, again = true) { get() } }
    if (value == null) {
        if (load.error == null) Waiting() else Problem(load.error, again)
        return
    }
    PullToRefreshBox(load.loading, again, Modifier.fillMaxSize()) {
        if (isEmpty(value)) Problem(empty, again) else content(value)
    }
}

@Composable
fun Waiting() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

@Composable
fun Problem(text: String, again: (() -> Unit)? = null) = Column(
    Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Text(text, color = Palette.Muted, textAlign = TextAlign.Center)
    if (again != null) OutlinedButton(again) { Text("Try again") }
}

@Composable
fun PlayButtons(playing: () -> Unit, random: () -> Unit, busy: Boolean = false, modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(12.dp)) {
    Button(playing, enabled = !busy) { IconLabel(Icons.Play, "Play") }
    OutlinedButton(random, enabled = !busy) { IconLabel(Icons.Random, "Random") }
}

@Composable
fun IconLabel(icon: ImageVector, label: String) {
    Icon(icon, null, Modifier.size(20.dp))
    Text(label, Modifier.padding(start = 8.dp), maxLines = 1)
}

@Composable
fun SongRow(vm: AppViewModel, song: Song, number: String? = null, cover: Boolean = number == null, detail: String? = song.artist, onClick: () -> Unit) {
    val current = vm.playback.song?.id == song.id
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) Text(number, Modifier.width(32.dp), color = if (current) Palette.Gold else Palette.Muted, style = MaterialTheme.typography.bodyMedium)
        if (cover) Cover(song.imageUrl, Modifier.padding(end = 12.dp).size(44.dp), 200, RoundedCornerShape(4.dp))
        Column(Modifier.weight(1f)) {
            Text(song.name, color = if (current) Palette.Gold else Palette.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrEmpty()) Text(detail, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(clock(song.durationMs), Modifier.padding(start = 8.dp), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        SongMenu(vm, song)
    }
}

@Composable
private fun SongMenu(vm: AppViewModel, song: Song) {
    var open by remember { mutableStateOf(false) }
    @Composable
    fun choice(label: String, act: () -> Unit) = DropdownMenuItem({ Text(label) }, { open = false; act() })
    Box {
        IconButton({ open = true }) { Icon(Icons.More, "More about ${song.name}", tint = Palette.Muted) }
        DropdownMenu(open, { open = false }) {
            choice("Play next") { vm.playback.playNext(song); vm.message = "Plays next: ${song.name}" }
            choice("Add to queue") { vm.playback.addToQueue(song); vm.message = "Added to the queue: ${song.name}" }
            if (vm.canFavorite) choice(if (vm.isFavorite(song)) "Remove from favorites" else "Add to favorites") { vm.toggleFavorite(song) }
            song.albumPage()?.let { page -> if (vm.page.key != page.key) choice("Go to album") { vm.open(page) } }
            song.albumArtist?.let { by -> if (vm.page.key != "artist-${by.id}") choice("Go to artist") { vm.open(Page.OneArtist(by.id, by.name)) } }
        }
    }
}

fun Song.albumPage(): Page.OneAlbum? = albumId?.let { Page.OneAlbum(it, album, albumArtist?.name ?: artist, imageUrl, null) }

@Composable
fun CoverCard(name: String, detail: String, imageUrl: String?, shape: Shape = RoundedCornerShape(8.dp), empty: ImageVector = Icons.Album, onClick: () -> Unit) = Column(
    Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(6.dp),
) {
    Cover(imageUrl, Modifier.fillMaxWidth().aspectRatio(1f), shape = shape, empty = empty)
    Text(name, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
}

@Composable
fun Toggle(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) = IconButton(onClick) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) Palette.Raised else Color.Transparent), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (on) Palette.Gold else Palette.Muted)
    }
}

fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    val rest = (seconds % 60).toString().padStart(2, '0')
    return if (seconds >= 3600) "${seconds / 3600}:${(seconds / 60 % 60).toString().padStart(2, '0')}:$rest" else "${seconds / 60}:$rest"
}

fun songs(count: Int) = if (count == 1) "1 song" else "$count songs"
