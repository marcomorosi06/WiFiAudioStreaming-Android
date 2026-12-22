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

import com.cuscus.wifiaudiostreaming.rtp.RtpSdp
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetAddrTest {

    private fun ip(text: String): InetAddress = InetAddress.getByName(text)

    @Test
    fun onlyTheEightClatAddressesAreClat() {
        for (last in 0..7) assertTrue("192.0.0.$last", NetAddr.isClat(ip("192.0.0.$last")))
        for (other in listOf("192.0.0.8", "192.0.1.4", "192.0.2.4", "192.168.0.4", "10.0.0.4", "::1", "64:ff9b::1"))
            assertFalse(other, NetAddr.isClat(ip(other)))
    }

    @Test
    fun realIpv4IsNeitherLoopbackNorClatNorIpv6() {
        assertTrue(NetAddr.isRealV4(ip("192.168.1.20")))
        assertTrue(NetAddr.isRealV4(ip("169.254.3.4")))
        for (other in listOf("127.0.0.1", "192.0.0.4", "fe80::1", "2001:db8::1"))
            assertFalse(other, NetAddr.isRealV4(ip(other)))
    }

    @Test
    fun interfacesWithARoutableAddressCanBeChosen() {
        assertTrue(NetAddr.isSelectable(listOf(ip("192.168.1.20"))))
        assertTrue(NetAddr.isSelectable(listOf(ip("fe80::1"), ip("fd00::1"))))
        assertTrue(NetAddr.isSelectable(listOf(ip("192.0.0.4"), ip("2001:db8::1"))))
        assertFalse(NetAddr.isSelectable(listOf(ip("192.0.0.4"))))
        assertFalse(NetAddr.isSelectable(listOf(ip("fe80::1"))))
        assertFalse(NetAddr.isSelectable(emptyList()))
    }

    @Test
    fun ipVersionKeysSurviveTheSettings() {
        assertEquals(listOf("auto", "ipv4", "ipv6"), NetAddr.Family.KEYS)
        for (family in NetAddr.Family.entries) assertEquals(family, NetAddr.Family.fromKey(family.key))
        assertEquals(NetAddr.Family.AUTO, NetAddr.Family.fromKey(null))
        assertEquals(NetAddr.Family.AUTO, NetAddr.Family.fromKey("ipx"))
    }

    @Test
    fun ipVersionLimitsTheGroups() {
        try {
            NetAddr.configureFamily(NetAddr.Family.V4)
            assertEquals(listOf(ip("239.255.0.1")), MulticastNet.groups())
            assertEquals("239.255.0.1", MulticastNet.audioGroupHost(null))
            NetAddr.configureFamily(NetAddr.Family.V6)
            assertEquals(listOf(ip("ff02::5746")), MulticastNet.groups())
            assertEquals("ff02::5746", MulticastNet.audioGroupHost(null))
            NetAddr.configureFamily(NetAddr.Family.AUTO)
            assertEquals(2, MulticastNet.groups().size)
        } finally {
            NetAddr.configureFamily(NetAddr.Family.AUTO)
        }
    }

    @Test
    fun sdpNamesTheRightFamily() {
        assertEquals("IN IP4 239.255.0.1/4", RtpSdp.netAddress("239.255.0.1", 4))
        assertEquals("IN IP4 192.168.1.20", RtpSdp.netAddress("192.168.1.20"))
        // IPv6 has no TTL there (RFC 8866, 5.7), and a zone means nothing to others.
        assertEquals("IN IP6 ff02::5746", RtpSdp.netAddress("ff02::5746", 4))
        assertEquals("IN IP6 fe80::1", RtpSdp.netAddress("fe80::1%wlan0"))
        assertEquals("IN IP6 fe80::1", RtpSdp.netAddress("[fe80::1]"))
    }

    @Test
    fun ourOwnSdpIsReadBack() {
        for (group in listOf("239.255.0.1", "ff02::5746")) {
            val text = listOf(
                "v=0", "o=- 0 0 IN IP4 127.0.0.1", "s=WiFiAudioStreaming RTP",
                "c=${RtpSdp.netAddress(group, 4)}", "t=0 0", "m=audio 9094 RTP/AVP 96",
                "a=rtpmap:96 L16/48000/2"
            ).joinToString("\r\n", postfix = "\r\n")
            val source = requireNotNull(RtpSdp.parse(text).source)
            assertEquals(group, source.address)
            assertTrue(RtpSdp.synthesize(source).contains("c=IN IP${if (':' in group) 6 else 4} $group"))
        }
    }
}
