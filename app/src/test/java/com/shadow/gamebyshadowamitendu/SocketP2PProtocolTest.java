package com.shadow.gamebyshadowamitendu;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class SocketP2PProtocolTest {

    @Test
    public void qrPayloadRoundTripPreservesSpecialCharactersAndMode() {
        String rawName = "Alice | Pro:1 & Co";
        String payload1v1 = SocketP2PManager.encodeQrPayload("192.168.43.1", 8888, rawName, false);
        SocketP2PManager.QrEndpoint ep1 = SocketP2PManager.parseQrPayload(payload1v1);

        assertNotNull(ep1);
        assertEquals("192.168.43.1", ep1.ip);
        assertEquals(8888, ep1.port);
        assertEquals(rawName, ep1.hostName);
        assertFalse(ep1.isTournament);

        String payloadTourn = SocketP2PManager.encodeQrPayload("10.0.0.15", 9001, "Shadow Host", true);
        SocketP2PManager.QrEndpoint epT = SocketP2PManager.parseQrPayload(payloadTourn);

        assertNotNull(epT);
        assertEquals("10.0.0.15", epT.ip);
        assertEquals(9001, epT.port);
        assertEquals("Shadow Host", epT.hostName);
        assertTrue(epT.isTournament);
    }

    @Test
    public void qrPayloadParsesLegacyFormatAndRejectsInvalidPayloads() {
        SocketP2PManager.QrEndpoint legacy = SocketP2PManager.parseQrPayload("192.168.1.50:8888|Bob");
        assertNotNull(legacy);
        assertEquals("192.168.1.50", legacy.ip);
        assertEquals(8888, legacy.port);
        assertEquals("Bob", legacy.hostName);
        assertFalse(legacy.isTournament);

        assertNull(SocketP2PManager.parseQrPayload(null));
        assertNull(SocketP2PManager.parseQrPayload(""));
        assertNull(SocketP2PManager.parseQrPayload("https://example.com"));
        assertNull(SocketP2PManager.parseQrPayload("192.168.1.1:70000|BadPort"));
        assertNull(SocketP2PManager.parseQrPayload("999.168.1.1:8888|BadIp"));
        assertNull(SocketP2PManager.parseQrPayload("P2P|1|UNKNOWN|192.168.1.1|8888|Bob"));
    }

    @Test
    public void selectBestIpAddressSkipsCellularVpnLoopbackAndPrefersHotspotOrWifi() {
        List<SocketP2PManager.InterfaceCandidate> candidates = Arrays.asList(
                new SocketP2PManager.InterfaceCandidate("lo", "127.0.0.1", true, true, false, false),
                new SocketP2PManager.InterfaceCandidate("rmnet_data0", "10.123.45.67", true, false, false, true),
                new SocketP2PManager.InterfaceCandidate("tun0", "10.8.0.2", true, false, false, true),
                new SocketP2PManager.InterfaceCandidate("dummy0", "192.0.0.1", true, false, false, false),
                new SocketP2PManager.InterfaceCandidate("wlan0", "192.168.1.24", false, false, false, true), // down!
                new SocketP2PManager.InterfaceCandidate("swlan0", "192.168.43.1", true, false, false, true)
        );
        assertEquals("192.168.43.1", SocketP2PManager.selectBestIpAddress(candidates));

        // Only cellular/VPN/loopback -> must return null instead of 127.0.0.1 or carrier IP
        List<SocketP2PManager.InterfaceCandidate> onlyCellular = Arrays.asList(
                new SocketP2PManager.InterfaceCandidate("lo", "127.0.0.1", true, true, false, false),
                new SocketP2PManager.InterfaceCandidate("rmnet0", "100.64.12.3", true, false, false, false),
                new SocketP2PManager.InterfaceCandidate("tun0", "10.8.0.2", true, false, false, true)
        );
        assertNull(SocketP2PManager.selectBestIpAddress(onlyCellular));
        assertNull(SocketP2PManager.selectBestIpAddress(Collections.emptyList()));
    }
}
