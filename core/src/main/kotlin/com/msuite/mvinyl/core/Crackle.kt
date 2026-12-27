package com.msuite.mvinyl.core

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The sound of a record: small ticks, now and then a louder pop, a scratch that comes back with every turn, and a very
 * soft hiss. It is made up while it plays, so it never repeats and there is no recording to license.
 */
class Crackle(private val sampleRate: Int, private val random: Random = Random.Default) {
    private class Tick(val side: Float, val loud: Float, val step: Double, val fade: Float) {
        var phase = 0.0
        var level = 1f
    }

    private val ticks = ArrayList<Tick>()
    private var hissLeft = 0f
    private var hissRight = 0f
    private var turn = random.nextInt(sampleRate * 2)
    private val turnLength = (sampleRate * 60 / 33.333).toInt()

    /** Between -1 and 1. Read after [next]. */
    var left = 0f; private set
    var right = 0f; private set

    /** Works out the next moment. */
    fun next() {
        if (random.nextFloat() * sampleRate < SMALL) add(decibels(-46f, -32f))
        if (random.nextFloat() * sampleRate < LOUD) add(decibels(-29f, -21f))
        if (++turn >= turnLength) {
            turn = 0
            add(decibels(-34f, -28f))
        }
        // Noise with the sharpest part taken off.
        hissLeft += (random.nextFloat() * 2 - 1 - hissLeft) * 0.35f
        hissRight += (random.nextFloat() * 2 - 1 - hissRight) * 0.35f
        left = hissLeft * HISS
        right = hissRight * HISS
        var i = ticks.size
        while (--i >= 0) {
            val tick = ticks[i]
            val sound = sin(tick.phase).toFloat() * tick.level * tick.loud
            left += sound * (1 - tick.side)
            right += sound * tick.side
            tick.phase += tick.step
            tick.level *= tick.fade
            if (tick.level < 0.001f) ticks.removeAt(i)
        }
    }

    private fun add(loud: Float) {
        val pitch = 900 + random.nextDouble() * 3600
        val milliseconds = 0.3 + random.nextDouble() * 1.2
        // Both sides add up to 2, so a tick in the middle is as loud as `loud` says.
        ticks += Tick(0.25f + random.nextFloat() * 0.5f, loud * 2, 2 * PI * pitch / sampleRate, exp(-1000 / (milliseconds * sampleRate)).toFloat())
    }

    private fun decibels(from: Float, to: Float) = 10f.pow((from + random.nextFloat() * (to - from)) / 20)

    private companion object {
        /** How many a second. */
        const val SMALL = 9f
        const val LOUD = 0.5f
        const val HISS = 0.0016f
    }
}
