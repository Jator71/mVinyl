package com.msuite.mvinyl.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.msuite.mvinyl.AppViewModel
import com.msuite.mvinyl.Page
import com.msuite.mvinyl.core.Song

/** The whole screen for the song that is playing: its cover, or its lyrics or the queue in the cover's place. */
@Composable
fun NowPlaying(vm: AppViewModel, sideBySide: Boolean) {
    val song = vm.playback.song ?: return
    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Palette.Raised, Palette.Navy)))
            // Nothing below may get the touches.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.showPlayer = false }) { Icon(Icons.Down, "Close") }
            Spacer(Modifier.weight(1f))
            Toggle(Icons.Lyrics, "Lyrics", vm.showLyrics && !vm.showQueue) {
                if (vm.showQueue) { vm.showQueue = false; if (!vm.showLyrics) vm.toggleLyrics() } else vm.toggleLyrics()
            }
            Toggle(Icons.Queue, "Queue", vm.showQueue) { vm.showQueue = !vm.showQueue }
        }
        if (sideBySide) Row(Modifier.weight(1f).padding(horizontal = 24.dp), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Middle(vm, song) }
            Column(Modifier.weight(1f).widthIn(max = 520.dp)) { Controls(vm, song) }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) { Middle(vm, song) }
            Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 520.dp).padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) { Controls(vm, song) }
        }
    }
}

@Composable
private fun Middle(vm: AppViewModel, song: Song) = when {
    vm.showQueue -> QueueList(vm)
    vm.showLyrics -> LyricsView(vm, song)
    else -> Record(song.imageUrl, vm.playback.playing && !vm.playback.loading)
}

/** The cover as a sleeve, with the record looking out. It turns while the song plays. */
@Composable
private fun Record(imageUrl: String?, turning: Boolean) = BoxWithConstraints(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
    val sleeve = min(maxWidth / 1.16f, maxHeight)
    val angle = remember { Animatable(0f) }
    LaunchedEffect(turning) {
        if (turning) angle.animateTo(angle.value + 360, infiniteRepeatable(tween(4000, easing = LinearEasing)))
        else angle.snapTo(angle.value % 360)
    }
    Box(Modifier.size(sleeve * 1.16f, sleeve)) {
        Canvas(Modifier.size(sleeve * 0.94f).offset(sleeve * 0.22f, sleeve * 0.03f).rotate(angle.value)) {
            drawCircle(Color(0xFF05080F))
            for (groove in 9..19) drawCircle(Color(0x18FFFFFF), size.minDimension / 2 * groove / 20f, style = Stroke(1f))
            // Light on the grooves, so that one can see it turn.
            drawCircle(Brush.sweepGradient(listOf(Color.Transparent, Color(0x30FFFFFF), Color.Transparent, Color.Transparent, Color(0x30FFFFFF), Color.Transparent, Color.Transparent)))
            drawCircle(Palette.Gold, size.minDimension * 0.17f)
            drawCircle(Palette.Navy, size.minDimension * 0.02f)
        }
        Cover(imageUrl, Modifier.size(sleeve).shadow(16.dp, RoundedCornerShape(8.dp)), 1000)
    }
}

@Composable
private fun Controls(vm: AppViewModel, song: Song) {
    val playback = vm.playback
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(song.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val by = song.albumArtist
            Text(song.artist, if (by == null) Modifier else Modifier.clickable { vm.open(Page.OneArtist(by.id, by.name)) }.padding(vertical = 2.dp), Palette.Cyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val album = song.albumPage()
            if (album != null) Text(song.album, Modifier.clickable { vm.open(album) }.padding(vertical = 2.dp), Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
        if (vm.canFavorite) {
            val favorite = vm.isFavorite(song)
            IconButton({ vm.toggleFavorite(song) }) { Icon(if (favorite) Icons.Heart else Icons.HeartEmpty, if (favorite) "Remove from favorites" else "Add to favorites", tint = if (favorite) Palette.Gold else Palette.Muted) }
        }
    }

    val at = position(playback)
    val duration = playback.durationMs.coerceAtLeast(1)
    var dragged by remember(song.id) { mutableStateOf<Float?>(null) }
    val shown = dragged ?: (at.toFloat() / duration).coerceIn(0f, 1f)
    Slider(shown, { dragged = it }, Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentDescription = "Position in the song" }, onValueChangeFinished = {
        dragged?.let { playback.seekTo((it * duration).toLong()) }
        dragged = null
    })
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(clock((shown * duration).toLong()), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        Text(clock(playback.durationMs), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
    }

    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Toggle(Icons.Random, if (playback.shuffle) "Random is on" else "Random is off", playback.shuffle, playback::toggleShuffle)
        IconButton(playback::previous, Modifier.size(56.dp)) { Icon(Icons.Previous, "Previous song", Modifier.size(36.dp)) }
        FilledIconButton(playback::toggle, Modifier.size(72.dp)) {
            if (playback.loading) CircularProgressIndicator(Modifier.size(32.dp), color = Palette.Navy, strokeWidth = 3.dp)
            else Icon(if (playback.playing) Icons.Pause else Icons.Play, if (playback.playing) "Pause" else "Play", Modifier.size(40.dp))
        }
        IconButton(playback::next, Modifier.size(56.dp)) { Icon(Icons.Next, "Next song", Modifier.size(36.dp)) }
        val repeat = playback.repeat
        Toggle(
            if (repeat == Player.REPEAT_MODE_ONE) Icons.RepeatOne else Icons.Repeat,
            when (repeat) { Player.REPEAT_MODE_ONE -> "Repeats this song"; Player.REPEAT_MODE_ALL -> "Repeats everything"; else -> "Repeat is off" },
            repeat != Player.REPEAT_MODE_OFF, playback::nextRepeat,
        )
    }
}

@Composable
private fun LyricsView(vm: AppViewModel, song: Song) {
    LaunchedEffect(song.id) { vm.loadLyrics(song) }
    val load = vm.lyrics?.takeIf { it.first == song.id }?.second
    val lyrics = load?.value
    when {
        load == null || load.loading -> Waiting()
        load.error != null -> Problem(load.error) { vm.loadLyrics(song, again = true) }
        lyrics == null -> Problem("There are no lyrics for this song.")
        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val list = rememberLazyListState()
            // A little ahead, because a line is read before it is sung.
            val line = if (lyrics.timed) lyrics.lineAt(position(vm.playback) + 200) else -1
            val third = with(LocalDensity.current) { (maxHeight / 3).roundToPx() }
            LaunchedEffect(line) { if (line >= 0 && !list.isScrollInProgress) list.animateScrollToItem(line, -third) }
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp)) {
                itemsIndexed(lyrics.lines) { i, it ->
                    val start = it.startMs
                    Text(
                        it.text,
                        Modifier.fillMaxWidth().then(if (start == null) Modifier else Modifier.clickable { vm.playback.seekTo(start) }).padding(vertical = 8.dp),
                        color = if (!lyrics.timed || i == line) Palette.White else Palette.Muted,
                        fontSize = 20.sp, lineHeight = 28.sp, fontWeight = if (i == line) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueList(vm: AppViewModel) {
    val playback = vm.playback
    val here = playback.queue.indexOfFirst { it.index == playback.index }
    val list = rememberLazyListState(here.coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxSize(), list) {
        itemsIndexed(playback.queue) { place, entry ->
            Row(
                Modifier.fillMaxWidth().clickable { playback.jumpTo(entry) }.background(if (place == here) Palette.Raised else Color.Transparent).padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(entry.song.imageUrl, Modifier.size(44.dp), 200, RoundedCornerShape(4.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(entry.song.name, color = if (place == here) Palette.Gold else if (place < here) Palette.Muted else Palette.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(entry.song.artist, color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                IconButton({ playback.remove(entry) }) { Icon(Icons.Close, "Remove ${entry.song.name} from the queue", tint = Palette.Muted) }
            }
        }
    }
}
