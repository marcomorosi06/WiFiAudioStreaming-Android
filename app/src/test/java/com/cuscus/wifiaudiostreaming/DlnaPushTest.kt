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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/**
 * What a DLNA receiver is sent (desktop issue #18): the format, the address
 * and the silence while nothing plays. The code is the same in the desktop app.
 */
class DlnaPushTest {

    private val all = DlnaCodec.entries.toSet()
    private val lpcm = "http-get:*:audio/L16;rate=44100;channels=2:DLNA.ORG_PN=LPCM"
    private val wav = "http-get:*:audio/wav:DLNA.ORG_PN=LPCM"
    private val mp3 = "http-get:*:audio/mpeg:DLNA.ORG_PN=MP3"

    private fun candidates(
        sink: String,
        maker: String = "Denon",
        preference: DlnaFormatPreference = DlnaFormatPreference.AUTO,
        available: Set<DlnaCodec> = all
    ): List<DlnaNegotiation> {
        val service = DlnaService("t", "http://192.168.1.20/c")
        val renderer = DlnaRenderer(
            udn = "u", friendlyName = "r", manufacturer = maker, modelName = "m",
            location = "http://192.168.1.20/d", address = "192.168.1.20",
            avTransport = service, connectionManager = null, renderingControl = null,
            sinkProtocolInfo = DlnaProtocolInfo.parseList(sink),
            quirks = DlnaQuirkTable.forDevice(maker, "m", "r")
        )
        return DlnaNegotiator.candidates(renderer, available, preference, 48000, 2)
    }

    private fun codecs(list: List<DlnaNegotiation>) = list.map { it.codec }

    @Test
    fun wavComesBeforeRawLpcm() {
        val list = candidates("$lpcm,$wav,$mp3")
        assertEquals(DlnaCodec.WAV, list.first().codec)
        assertEquals("audio/wav", list.first().mime)
        assertTrue(list.first().negotiated)
        assertEquals(all, codecs(list).toSet())
    }

    @Test
    fun rawLpcmIsNotTakenForWav() {
        val list = candidates(lpcm)
        assertEquals(DlnaCodec.LPCM, list.first().codec)
        assertEquals("audio/wav", list.first { it.codec == DlnaCodec.WAV }.mime)
    }

    @Test
    fun makersKeepTheirOwnOrder() {
        assertEquals(DlnaCodec.MP3, candidates("$lpcm,$wav,$mp3", maker = "Sonos").first().codec)
        // No MP3 encoder on Android.
        assertEquals(DlnaCodec.WAV, candidates("$lpcm,$wav,$mp3", maker = "Sonos", available = all - DlnaCodec.MP3).first().codec)
    }

    @Test
    fun aFormatChosenByHandIsTheOnlyOne() {
        assertEquals(listOf(DlnaCodec.LPCM), codecs(candidates(wav, preference = DlnaFormatPreference.LPCM)))
        assertTrue(candidates(mp3, preference = DlnaFormatPreference.MP3, available = all - DlnaCodec.MP3).isEmpty())
    }

    @Test
    fun aRefusedFormatGivesWayAndOneThatPlayedStays() {
        val list = candidates("$wav,$lpcm")
        val fallback = DlnaFormatFallback()
        assertEquals(DlnaCodec.WAV, fallback.choose(list)?.codec)
        fallback.onRefused(DlnaCodec.WAV)
        assertEquals(DlnaCodec.LPCM, fallback.choose(list)?.codec)
        fallback.onPlaying(DlnaCodec.LPCM)
        fallback.onStopped(DlnaCodec.LPCM)
        assertEquals(DlnaCodec.LPCM, fallback.choose(list)?.codec)
    }

    @Test
    fun whenAllFailItStartsAgain() {
        val list = candidates("$wav,$lpcm")
        val fallback = DlnaFormatFallback()
        list.forEach { fallback.onStopped(it.codec) }
        assertEquals(DlnaCodec.WAV, fallback.choose(list)?.codec)
    }

    private fun local(host: String, prefix: Int) = DlnaRoutes.Local(InetAddress.getByName(host), prefix)

    @Test
    fun theAddressIsOnTheNetworkOfTheReceiver() {
        val receiver = InetAddress.getByName("192.168.1.20")
        val vpn = local("10.8.0.2", 24)
        val wifi = local("192.168.1.5", 24)
        val cable = local("192.168.1.6", 24)
        assertEquals("192.168.1.5", DlnaRoutes.pick(receiver, listOf(vpn, wifi), "10.8.0.2", "10.8.0.2"))
        assertEquals("192.168.1.6", DlnaRoutes.pick(receiver, listOf(wifi, cable), "192.168.1.6", "10.8.0.2"))
        assertEquals("192.168.1.5", DlnaRoutes.pick(receiver, listOf(cable, wifi), "192.168.1.6", "192.168.1.5"))
        assertEquals("10.8.0.2", DlnaRoutes.pick(receiver, listOf(vpn), "10.8.0.2", "172.16.0.9"))
        assertEquals("172.16.0.9", DlnaRoutes.pick(receiver, emptyList(), null, "172.16.0.9"))
    }

    @Test
    fun musicWithADriftingClockGetsNoSilence() {
        val clock = DlnaSilenceClock(48000)
        var now = 5_000_000_000L
        clock.restart(now)
        // Three hours of 20 ms chunks from a clock 100 ppm slow.
        repeat(540_000) {
            now += 20_002_000L
            assertEquals(0, clock.due(now - 1))
            clock.onAudio(now, 960)
        }
    }

    @Test
    fun silenceFillsAPauseAndNothingMore() {
        val clock = DlnaSilenceClock(48000)
        var now = 5_000_000_000L
        clock.restart(now)
        val start = now
        var sent = 0L
        repeat(200) {
            repeat(50) { now += 20_000_000L; clock.onAudio(now, 960); sent += 960 }
            repeat(60) { now += 20_000_000L; sent += clock.due(now) }
        }
        val lead = sent / 48000.0 - (now - start) / 1e9
        assertTrue("lead $lead s", kotlin.math.abs(lead) < 0.05)
    }

    @Test
    fun aLongStallIsNotMadeUpFor() {
        val clock = DlnaSilenceClock(48000)
        clock.restart(1_000_000_000L)
        assertEquals(0, clock.due(1_500_000_000L))
        assertTrue(clock.due(3_600_000_000_000L) <= 48000)
    }
}
