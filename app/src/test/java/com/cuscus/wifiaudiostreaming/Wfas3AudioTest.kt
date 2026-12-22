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

import com.cuscus.wifiaudiostreaming.wfas3.Wfas3Config
import com.cuscus.wifiaudiostreaming.wfas3.Wfas3Decoder
import com.cuscus.wifiaudiostreaming.wfas3.Wfas3Framer
import com.cuscus.wifiaudiostreaming.wfas3.Wfas3Playout
import com.cuscus.wifiaudiostreaming.wfas3.Wfas3Resampler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin

/**
 * The receiving side of WFAS v3 with PCM: lost and late packets, the slow
 * correction of the playout and the resampler. No native library is needed.
 */
class Wfas3AudioTest {

    private val rate = 48000
    private val config = Wfas3Config.pcm(0, rate, 2, 16, 60)
    private val start = 1_000_000L

    private fun tone(frames: Int, hz: Double) =
        ShortArray(frames * 2) { (12000 * sin(2 * PI * hz * (it / 2) / rate)).toInt().toShort() }

    private fun packets(pcm: ShortArray): List<Pair<Long, ByteArray>> {
        val out = ArrayList<Pair<Long, ByteArray>>()
        Wfas3Framer(config) { pos, _, data, len -> out += pos to data.copyOf(len) }.feed(pcm, 0, pcm.size / 2, 2, 0L)
        return out
    }

    private fun time(pos: Long) = start + pos * 1_000_000L / rate

    /** Decodes [packets] in the order given and plays them; the first channel of what is heard. */
    private fun play(packets: List<Pair<Long, ByteArray>>, frames: Int): ShortArray {
        val decoder = Wfas3Decoder(config)
        val playout = Wfas3Playout(2, rate) { }
        val pcm = ShortArray(2688)
        val block = ShortArray(480)
        val heard = ShortArray(frames)
        var next = 0
        var o = 0
        while (o + 240 <= frames) {
            while (next < packets.size && time(packets[next].first) < time(o.toLong()) + 80_000L) {
                val (pos, data) = packets[next++]
                decoder.conceal(pos) { buf, n, p -> playout.pushAt(time(p), buf, n) }
                val n = decoder.decode(pos, data, 0, data.size, pcm)
                if (n > 0) playout.pushAt(time(pos), pcm, n)
            }
            playout.pull(block, 240, time(o.toLong()))
            for (i in 0 until 240) heard[o + i] = block[2 * i]
            o += 240
        }
        return heard
    }

    private fun steepest(x: ShortArray, from: Int, to: Int) = (from until to).maxOf { abs(x[it] - x[it - 1]) }

    @Test
    fun nothingLostNothingChanged() {
        val pcm = tone(rate, 440.0)
        val heard = play(packets(pcm), rate)
        // After the glide of the start.
        assertArrayEquals(
            ShortArray(rate / 2) { pcm[2 * (4800 + it)] },
            heard.copyOfRange(4800, 4800 + rate / 2)
        )
    }

    @Test
    fun aLostPacketMakesNoStepAndMovesNothing() {
        val pcm = tone(2 * rate, 440.0)
        val heard = play(packets(pcm).filterIndexed { i, _ -> i !in setOf(100, 160, 161, 220, 221, 222) }, 2 * rate)
        assertTrue(steepest(heard, 4800, 80000) < 720)
        for (i in 70000 until 80000) assertEquals(pcm[2 * i], heard[i])
    }

    @Test
    fun aLongHoleFadesAndComesBackOnTime() {
        val pcm = tone(2 * rate, 440.0)
        val heard = play(packets(pcm).filterIndexed { i, _ -> i !in 100..139 }, 2 * rate)
        assertTrue(steepest(heard, 4800, 80000) < 720)
        assertTrue((26000 until 33000).all { heard[it].toInt() == 0 })
        for (i in 40000 until 80000) assertEquals(pcm[2 * i], heard[i])
    }

    @Test
    fun aLatePacketIsNotPlayedOutOfOrder() {
        val pcm = tone(rate, 440.0)
        val order = packets(pcm).toMutableList()
        order[100] = order[101].also { order[101] = order[100] }
        assertTrue(steepest(play(order, rate), 4800, 40000) < 720)
    }

    @Test
    fun aStreamThatStartsAgainIsPlayed() {
        val list = packets(tone(rate, 440.0))
        val decoder = Wfas3Decoder(config)
        val pcm = ShortArray(2688)
        list.take(100).forEach { (pos, data) -> decoder.decode(pos, data, 0, data.size, pcm) }
        assertEquals(240, decoder.decode(0L, list[0].second, 0, list[0].second.size, pcm))
    }

    @Test
    fun concealedAudioDoesNotRaiseTheLatency() {
        val playout = Wfas3Playout(2, rate) { }
        val pcm = ShortArray(480)
        for (k in 0 until 1000L) {
            val captured = start + k * 5000L
            if (k % 20 == 0L) playout.pushArrived(captured - 50_000L, captured + 2000L, 20_000L, 0L, pcm, 240, measured = false)
            playout.pushArrived(captured, captured + 2000L, 20_000L, 0L, pcm, 240)
        }
        assertTrue(playout.stats().contains("jitter=0ms"))
    }

    @Test
    fun theSlowCorrectionIsNotHeard() {
        val hz = 997.0
        val pcm = tone(12 * rate, hz)
        val playout = Wfas3Playout(2, rate) { }
        val block = ShortArray(480)
        val heard = ShortArray(10 * rate)
        for (k in 0 until heard.size / 240) {
            // The audio is due 8 ms later from the first second on.
            val due = time(k * 240L) + if (k > 200) 8000L else 0L
            playout.pushAt(due, pcm.copyOfRange(k * 480, k * 480 + 480), 240)
            if (k >= 10) {
                playout.pull(block, 240, time((k - 10) * 240L))
                for (i in 0 until 240) heard[(k - 10) * 240 + i] = block[2 * i]
            }
        }
        val c = 2 * cos(2 * PI * hz / rate)
        val worst = (4800 until 9 * rate).maxOf { abs(heard[it + 1] + heard[it - 1] - c * heard[it]) }
        assertTrue("step $worst", worst < 60)
    }

    @Test
    fun theResamplerKeepsLevelAndPurity() {
        for ((from, to) in listOf(44100 to 48000, 48000 to 44100, 96000 to 48000)) for (hz in listOf(1000, 10000, 17000)) {
            val r = Wfas3Resampler(from, to, 2, 2)
            val out = ArrayList<Double>()
            var at = 0
            while (out.size < to + 2000) {
                val n = from / 100 + at % 3
                val (pcm, frames) = r.process(ShortArray(2 * n) { Math.round(16000 * sin(2 * PI * hz * (at + it / 2) / from)).toInt().toShort() }, 0, n)
                for (i in 0 until frames) out += pcm[2 * i].toDouble()
                at += n
            }
            assertEquals(at.toDouble() * to / from, out.size.toDouble(), 1.0)
            var a = 0.0
            var b = 0.0
            var e = 0.0
            for (i in 0 until to) {
                val v = out[1000 + i]
                a += v * sin(2 * PI * hz * i / to)
                b += v * cos(2 * PI * hz * i / to)
                e += v * v
            }
            val level = hypot(a, b) * 2 / to
            val tone = level * level * to / 2
            assertEquals(0.0, 20 * log10(level / 16000), 0.05)
            assertTrue("$from $to $hz", 10 * log10((e - tone).coerceAtLeast(1.0) / tone) < -75)
        }
    }
}
