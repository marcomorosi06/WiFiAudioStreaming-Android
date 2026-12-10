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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How a server delivers WFAS (ServerDelivery). With the browser stream on,
 * the server went to multicast with WFAS v3 too, and a device on Wi-Fi never
 * heard a server on a cable (desktop issue #7).
 */
class ServerDeliveryTest {

    @Test
    fun v3KeepsTheChoiceWhateverTheOtherProtocols() {
        assertFalse(ServerDelivery.multicast(chosen = false, v3 = true, rtp = false, http = true, dlna = false, snapcast = false))
        assertFalse(ServerDelivery.multicast(false, true, true, false, false, false))
        assertFalse(ServerDelivery.multicast(false, true, false, false, true, false))
        assertFalse(ServerDelivery.multicast(false, true, false, false, false, true))
        assertFalse(ServerDelivery.multicast(false, true, true, true, true, true))
        assertTrue(ServerDelivery.multicast(true, true, false, true, false, false))
        assertFalse(ServerDelivery.forced(false, true, true, true, true, true))
    }

    @Test
    fun v2StillNeedsItsGroupPathForTheOtherProtocols() {
        assertTrue(ServerDelivery.multicast(false, false, false, true, false, false))
        assertTrue(ServerDelivery.forced(false, false, false, true, false, false))
        assertFalse(ServerDelivery.multicast(false, false, false, false, false, false))
        assertFalse(ServerDelivery.forced(true, false, true, true, false, false))
    }

    @Test
    fun wholeTable() {
        var rows = 0
        for (mask in 0 until 64) {
            val chosen = mask and 1 != 0
            val v3 = mask and 2 != 0
            val rtp = mask and 4 != 0
            val http = mask and 8 != 0
            val dlna = mask and 16 != 0
            val snap = mask and 32 != 0
            val want = if (v3) chosen else chosen || rtp || http || dlna || snap
            val got = ServerDelivery.multicast(chosen, v3, rtp, http, dlna, snap)
            assertEquals("row $mask", want, got)
            assertEquals("forced, row $mask", got && !chosen, ServerDelivery.forced(chosen, v3, rtp, http, dlna, snap))
            rows++
        }
        assertEquals(64, rows)
    }
}
