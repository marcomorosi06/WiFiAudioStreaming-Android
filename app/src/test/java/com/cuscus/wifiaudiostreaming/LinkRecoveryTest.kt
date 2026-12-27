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

import com.cuscus.wifiaudiostreaming.LinkRecovery.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The wait for a server that is not heard any more (desktop issue #21). */
class LinkRecoveryTest {

    @Test
    fun aServerThatIsHeardIsNeverLost() {
        val link = LinkRecovery(startedAt = 0)
        for (t in 1..60) {
            assertFalse(link.heard(t * 1000L))
            assertEquals(Step.NONE, link.tick(t * 1000L + 500))
        }
        assertFalse(link.lost)
    }

    @Test
    fun silenceIsALossOnceThenAProbeEveryThreeSeconds() {
        val link = LinkRecovery(startedAt = 0)
        val steps = (1..13).map { link.tick(it * 1000L) }
        assertEquals(List(3) { Step.NONE }, steps.take(3))
        assertEquals(Step.LOST, steps[3])
        assertEquals(listOf(7, 10, 13), steps.indices.filter { steps[it] == Step.PROBE }.map { it + 1 })
        assertEquals(1, steps.count { it == Step.LOST })
        assertTrue(link.lost)
    }

    @Test
    fun hearingTheServerEndsTheLoss() {
        val link = LinkRecovery(startedAt = 0)
        link.tick(4_000)
        assertTrue(link.heard(20_000))
        assertFalse(link.lost)
        assertFalse(link.heard(20_500))
        assertEquals(Step.NONE, link.tick(21_000))
        // And it can be lost again, with the whole wait.
        assertEquals(Step.LOST, link.tick(24_000))
        assertEquals(24_000 + LinkRecovery.WINDOW_MS, link.deadline)
    }

    @Test
    fun theWaitEnds() {
        val link = LinkRecovery(startedAt = 0, windowMs = 10_000)
        assertEquals(Step.LOST, link.tick(4_000))
        assertEquals(Step.PROBE, link.tick(13_000))
        assertEquals(Step.GIVE_UP, link.tick(14_000))
    }

    @Test
    fun withoutAWaitItIsOverAtOnce() {
        assertEquals(Step.GIVE_UP, LinkRecovery(startedAt = 0, windowMs = 0).tick(4_000))
    }

    @Test
    fun theWayToAnAddress() {
        assertEquals("127.0.0.1", LinkRecovery.localAddressTowards("127.0.0.1"))
        // In brackets only an IPv6 address is valid: it is refused without asking
        // the DNS, and some DNS servers answer with an address for any name.
        assertNull(LinkRecovery.localAddressTowards("[not an address]"))
    }
}
