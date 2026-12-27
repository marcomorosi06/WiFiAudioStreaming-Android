/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 */

package com.cuscus.wifiaudiostreaming

import com.cuscus.wifiaudiostreaming.wfas3.Wfas3Cadence
import com.cuscus.wifiaudiostreaming.wfas3.Wfas3Config
import com.cuscus.wifiaudiostreaming.wfas3.Wfas3Framer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs

/**
 * The sending side of WFAS v3: captured blocks and the silence between them
 * (issue #14). Captured audio is a counter that is never 0, silence is 0.
 */
class Wfas3CadenceTest {

    private class Piece(val startUs: Long, val endUs: Long, val real: Boolean, val first: Int, val frames: Int)

    /** Feeds blocks as a capture thread does, with pace() called every 10 ms by another one. */
    private class Capture(val rate: Int, val block: Int, seed: Long) {
        val pieces = ArrayList<Piece>()
        val packets = ArrayList<Pair<Long, ByteArray>>()
        private val rnd = Random(seed)
        private val framer = Wfas3Framer(Wfas3Config.pcm(0, 48000, 2, 16, 60)) { _, cap, data, len -> packets += cap to data.copyOf(len) }
        private val cadence = Wfas3Cadence(rate) { pcm, off, frames, ch, ts ->
            pieces += Piece(ts, ts + frames * 1_000_000L / rate, pcm[off].toInt() != 0, pcm[off].toInt(), frames)
            framer.feed(pcm, off, frames, ch, ts)
        }
        private var nextPace = 1_000_000L
        private var blockStart = 1_000_000L
        private var counter = 1

        private fun paceUntil(us: Long) { while (nextPace < us) { cadence.pace(nextPace); nextPace += 10_000L + rnd.nextInt(1000) } }

        fun play(blocks: Int, lateUs: Int) {
            repeat(blocks) {
                val end = blockStart + block * 1_000_000L / rate
                val read = end + rnd.nextInt(lateUs + 1)
                paceUntil(read)
                val pcm = ShortArray(block * 2)
                for (i in 0 until block) { pcm[2 * i] = counter.toShort(); pcm[2 * i + 1] = counter.toShort(); counter = if (counter == 30000) 1 else counter + 1 }
                cadence.feed(pcm, 0, block, 2, read - block * 1_000_000L / rate)
                blockStart = end
            }
        }

        fun quiet(us: Long) { blockStart += us; paceUntil(blockStart) }
    }

    @Test
    fun noSilenceBetweenBlocks() {
        for (rate in intArrayOf(44100, 48000, 96000)) for (block in intArrayOf(480, 1024, 1536, 2048, 3072)) {
            val c = Capture(rate, block, 1L)
            c.play(3, 6000)                // the first blocks show how long they are
            c.pieces.clear()
            c.play(400, 6000)
            assertTrue("silence at $rate Hz, $block frames", c.pieces.all { it.real })
            assertEquals("audio lost at $rate Hz, $block frames", 400 * block, c.pieces.sumOf { it.frames })
        }
    }

    @Test
    fun silenceKeepsTheCadenceAndEndsWhereTheAudioBegins() {
        for (block in intArrayOf(480, 1024, 2048)) {
            val c = Capture(48000, block, 2L)
            c.play(20, 3000)
            val before = c.pieces.size
            c.quiet(1_000_000L)
            val quiet = c.pieces.drop(before)
            assertTrue("no silence sent", quiet.isNotEmpty() && quiet.none { it.real })
            c.play(20, 3000)
            val after = c.pieces.drop(before)
            for ((a, b) in after.zipWithNext()) {
                if (!a.real) assertTrue("the seam is off by ${b.startUs - a.endUs} us", abs(b.startUs - a.endUs) <= 50L)
            }
            assertEquals("the first sounds were cut", 20 * block, after.filter { it.real }.sumOf { it.frames })
        }
    }

    @Test
    fun aPacketNeverMixesTwoMoments() {
        val c = Capture(48000, 2048, 3L)
        repeat(20) { c.play(15, 6000); c.quiet(150_000L + 7_000L * it) }
        for ((cap, data) in c.packets.drop(30)) {
            var last = 0
            for (i in data.indices step 4) {
                val v = (data[i].toInt() and 0xFF) or (data[i + 1].toInt() shl 8)
                if (v != 0 && last != 0) assertTrue("packet at $cap jumps from $last to $v", v == last + 1 || (last == 30000 && v == 1))
                last = v
            }
        }
    }

    @Test
    fun theTimeNeverGoesBackOverSilence() {
        val c = Capture(48000, 480, 4L)
        c.play(10, 0)
        c.quiet(200_000L)
        // Longer blocks than any before: what was already sent as silence is not sent again.
        var end = 0L
        for (p in c.pieces) { if (end != 0L) assertTrue(p.startUs >= end - 5_000L); end = p.endUs }
        val seen = c.pieces.size
        val cad = ArrayList<LongArray>()
        val long = Wfas3Cadence(48000) { _, _, frames, _, ts -> cad += longArrayOf(ts, ts + frames * 1_000_000L / 48000) }
        long.pace(1_000_000L)
        long.pace(1_040_000L)
        long.feed(ShortArray(2048 * 2) { 5 }, 0, 2048, 2, 1_045_000L - 42_666L)
        for ((a, b) in cad.zipWithNext()) assertTrue("back by ${a[1] - b[0]} us", b[0] >= a[1] - 50L)
        assertTrue(seen > 10)
    }
}
