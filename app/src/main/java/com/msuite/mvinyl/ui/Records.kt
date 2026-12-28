package com.msuite.mvinyl.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import coil.compose.AsyncImage
import com.msuite.mvinyl.core.MusicServer
import com.msuite.mvinyl.core.Song

private val Black = Color(0xFF05080F)

/** Turns its content while `turning`, and leaves it where it is when it stops. */
@Composable
private fun Modifier.turning(turning: Boolean, turnMs: Int): Modifier {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(turning) {
        angle.snapTo(angle.value % 360)
        if (turning) angle.animateTo(angle.value + 360, infiniteRepeatable(tween(turnMs, easing = LinearEasing)))
    }
    return graphicsLayer { rotationZ = angle.value }
}

/** `label` is how much of the record the label covers. */
private fun DrawScope.disc(label: Float) {
    val radius = size.minDimension / 2
    drawCircle(Black)
    var groove = label + 0.05f
    while (groove < 0.97f) {
        drawCircle(Color(0x18FFFFFF), radius * groove, style = Stroke(1f))
        groove += 0.04f
    }
    // Light on the grooves, so that one can see it turn.
    val shine = Color(0x30FFFFFF)
    val none = Color.Transparent
    drawCircle(Brush.sweepGradient(listOf(none, shine, none, none, shine, none, none)))
}

/** The cover as a sleeve, with the record looking out. */
@Composable
fun Sleeve(imageUrl: String?, turning: Boolean) = BoxWithConstraints(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
    val sleeve = min(maxWidth / 1.16f, maxHeight)
    Box(Modifier.size(sleeve * 1.16f, sleeve)) {
        Canvas(Modifier.offset(sleeve * 0.22f, sleeve * 0.03f).size(sleeve * 0.94f).turning(turning, 4000)) {
            disc(0.34f)
            drawCircle(Palette.Gold, size.minDimension * 0.17f)
            drawCircle(Palette.Navy, size.minDimension * 0.02f)
        }
        Cover(imageUrl, Modifier.shadow(16.dp, RoundedCornerShape(8.dp)).size(sleeve), 1000)
    }
}

private val labels = listOf(Color(0xFFF5B82E), Color(0xFFE4572E), Color(0xFF22D3EE), Color(0xFFF5F8FC), Color(0xFF7BC47F), Color(0xFFF29CB7))

/**
 * An old single, with its large hole and the album art as its label. An album without art gets a printed label with the
 * song on it, in a color of its own.
 */
@Composable
fun Single(song: Song, turning: Boolean) = BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
    val size = min(maxWidth, maxHeight)
    val art = song.imageUrl
    var noArt by remember(art) { mutableStateOf(art == null) }
    // Slower than a real one, or nobody could make out the label.
    Box(Modifier.size(size).turning(turning, 9000), contentAlignment = Alignment.Center) {
        val paper = labels[Math.floorMod((song.album + song.albumArtist?.name).hashCode(), labels.size)]
        Canvas(Modifier.fillMaxSize()) {
            disc(LABEL)
            val radius = this.size.minDimension / 2
            drawCircle(paper, radius * LABEL)
            if (noArt) drawCircle(Palette.Navy, radius * (LABEL - 0.025f), style = Stroke(radius * 0.006f))
        }
        if (noArt) Print(song, size)
        else AsyncImage(MusicServer.sized(art, 600), null, Modifier.size(size * LABEL).clip(CircleShape), onError = { noArt = true }, contentScale = ContentScale.Crop)
        Canvas(Modifier.size(size * HOLE)) {
            drawCircle(Palette.Navy)
            drawCircle(Color(0x40000000), style = Stroke(this.size.minDimension * 0.07f))
        }
    }
}

/** What a printed label says. `size` is that of the whole record. */
@Composable
private fun Print(song: Song, size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val room = size * ((LABEL - HOLE) / 2)
        val middle = size * ((LABEL + HOLE) / 4)
        // The label gets narrower towards its edge.
        Column(Modifier.offset(y = -middle + size * 0.02f).size(size * 0.4f, room * 0.78f), Arrangement.Bottom, Alignment.CenterHorizontally) {
            LabelText(song.name, size * 0.041f, FontWeight.Bold, 2)
        }
        Column(Modifier.offset(y = middle - size * 0.02f).size(size * 0.4f, room * 0.78f), Arrangement.Top, Alignment.CenterHorizontally) {
            LabelText(song.artist, size * 0.034f, FontWeight.Bold)
            LabelText(song.album, size * 0.03f, FontWeight.Normal, 2)
        }
        val side = size * ((LABEL + HOLE) / 4)
        Box(Modifier.offset(x = -side)) { LabelText("45", size * 0.04f, FontWeight.Bold) }
        Box(Modifier.offset(x = side)) { LabelText("RPM", size * 0.026f, FontWeight.Bold) }
    }
}

/** As large as the record needs, whatever size the phone's text has. The same words stand below in that size. */
@Composable
private fun LabelText(text: String, height: Dp, weight: FontWeight, lines: Int = 1) {
    val size = with(LocalDensity.current) { height.toSp() }
    Text(text, color = Palette.Navy, fontSize = size, lineHeight = size * 1.15f, fontWeight = weight, textAlign = TextAlign.Center, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

private const val LABEL = 0.58f
private const val HOLE = 0.17f
