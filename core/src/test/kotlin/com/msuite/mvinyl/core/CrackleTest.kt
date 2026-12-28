package com.msuite.mvinyl.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.random.Random

class CrackleTest {
    @Test
    fun staysUnderTheMusic() {
        for (rate in listOf(8000, 44100, 96000)) {
            val crackle = Crackle(rate, Random(1))
            var peak = 0f
            var sum = 0.0
            val count = rate * 30
            repeat(count) {
                crackle.next()
                peak = maxOf(peak, abs(crackle.left), abs(crackle.right))
                sum += crackle.left * crackle.left
            }
            val average = 20 * log10(sqrt(sum / count))
            // Music is mostly around -14 on average, and reaches 0.
            assertTrue("$rate: average $average", average in -62.0..-45.0)
            assertTrue("$rate: peak $peak", peak in 0.04f..0.2f)
        }
    }
}
