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

import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket

/** A socket whose setup fails is closed, not left open with nobody holding it. */
class ResourceSafetyTest {

    private val loopback = InetAddress.getLoopbackAddress()

    @Test
    fun a_failed_setup_closes_and_reports_the_same_error() {
        val socket = ServerSocket()
        val error = IllegalStateException("setup")
        try {
            socket.applyOrClose { throw error }
            fail("the error must go on")
        } catch (e: IllegalStateException) {
            assertSame(error, e)
        }
        assertTrue(socket.isClosed)
    }

    @Test
    fun a_port_in_use_leaves_nothing_open() {
        ServerSocket(0, 1, loopback).use { busy ->
            val socket = ServerSocket()
            try {
                socket.applyOrClose { bind(InetSocketAddress(loopback, busy.localPort)) }
                fail("the port is in use")
            } catch (_: BindException) {
            }
            assertTrue(socket.isClosed)
        }
    }

    @Test
    fun a_good_setup_leaves_it_open() {
        val socket = ServerSocket()
        assertSame(socket, socket.applyOrClose { bind(InetSocketAddress(loopback, 0)) })
        assertTrue(socket.isBound)
        assertFalse(socket.isClosed)
        socket.close()
    }
}
