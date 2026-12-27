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

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** Several browsers on the HTTP stream: each one hears all of it. */
class PcmFanOutTest {

    private fun block(n: Int) = byteArrayOf(n.toByte())

    @Test
    fun everyListenerGetsEveryBlock() {
        val fan = PcmFanOut(100)
        val a = fan.open()
        val b = fan.open()
        for (i in 0 until 50) fan.offer(block(i))
        for (q in listOf(a, b)) for (i in 0 until 50) assertArrayEquals(block(i), q.poll())
    }

    @Test
    fun aSlowListenerLosesOnlyItsOwnOldestAudio() {
        val fan = PcmFanOut(4)
        val slow = fan.open()
        val quick = fan.open()
        for (i in 0 until 10) { fan.offer(block(i)); assertArrayEquals(block(i), quick.poll()) }
        assertEquals(4, slow.size)
        assertArrayEquals(block(6), slow.poll())
    }

    @Test
    fun nothingIsKeptForNobody() {
        val fan = PcmFanOut(4)
        fan.offer(block(1))
        val late = fan.open()
        assertEquals(0, late.size)
        fan.close(late)
        fan.offer(block(2))
        assertEquals(0, late.size)
        val other = fan.open()
        fan.offer(block(3))
        fan.closeAll()
        fan.offer(block(4))
        assertEquals(0, other.size)
    }
}
