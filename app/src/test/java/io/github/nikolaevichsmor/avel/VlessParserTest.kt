package io.github.nikolaevichsmor.avel

import io.github.nikolaevichsmor.avel.model.VlessParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class VlessParserTest {

    @Test
    fun parsesRealityXhttpWithExtra() {
        val extra = """{"xPaddingBytes":"100-1000","xmux":{"maxConnections":"1-2","hKeepAlivePeriod":30}}"""
        val extraEnc = URLEncoder.encode(extra, "UTF-8")
        val uri = "vless://11111111-1111-1111-1111-111111111111@archive.example.org:443" +
            "?type=xhttp&security=reality&pbk=abc+def-123_456&fp=firefox&sni=archive.example.org" +
            "&sid=8b23c25e5500f23f&spx=%2F&path=%2Fapi%2Fv1%2Fstream&mode=auto&extra=$extraEnc#Miami%2C%20USA"

        val node = VlessParser.parseUri(uri, sourceSubId = "sub_1")
        assertNotNull(node)
        node!!
        assertEquals("Miami, USA", node.name)
        assertEquals("archive.example.org", node.address)
        assertEquals(443, node.port)
        assertEquals("xhttp", node.network)
        assertEquals("reality", node.security)
        assertEquals("abc+def-123_456", node.publicKey)
        assertEquals("/api/v1/stream", node.path)
        assertEquals("auto", node.mode)
        assertEquals("", node.flow)
        assertTrue(node.extraJson.contains("\"maxConnections\":\"1-2\""))
    }

    @Test
    fun parsesVisionRealityAndMlkemPacketUp() {
        val visionUri = "vless://22222222-2222-2222-2222-222222222222@portal.example.org:443" +
            "?type=tcp&security=reality&pbk=testPbk&fp=firefox&sni=portal.example.org" +
            "&sid=201d0d29&flow=xtls-rprx-vision#Tirana"
        val v = VlessParser.parseUri(visionUri)!!
        assertEquals("xtls-rprx-vision", v.flow)
        assertEquals("tcp", v.network)

        val extra = """{"uplinkHTTPMethod":"GET","uplinkDataPlacement":"header","uplinkDataKey":"X-Gnss-Frame"}"""
        val enc = "mlkem768x25519plus.xorpub.0rtt.120-160-240.0-0-0.0-0-0.TESTKEY"
        val mUri = "vless://33333333-3333-3333-3333-333333333333@178.176.128.203:443" +
            "?encryption=$enc&security=tls&sni=cdn.example.cloud&fp=firefox&alpn=h2%2Chttp%2F1.1" +
            "&type=xhttp&host=cloud.example.org&path=%2Fapi%2Fv2%2Fgnss%2Fsync%2F&mode=packet-up" +
            "&extra=${URLEncoder.encode(extra, "UTF-8")}#Moscow%2C%20Russia"
        val m = VlessParser.parseUri(mUri)!!
        assertEquals(enc, m.encryption)
        assertEquals(listOf("h2", "http/1.1"), m.alpn)
        assertEquals("packet-up", m.mode)
        assertEquals("cloud.example.org", m.host)
        assertTrue(m.extraJson.contains("X-Gnss-Frame"))
    }

    @Test
    fun rejectsMalformedOrNonVless() {
        assertNull(VlessParser.parseUri("vmess://abcd"))
        assertNull(VlessParser.parseUri("vless://missingport@example.com"))
        assertNull(VlessParser.parseUri("vless://@example.com:443"))
        assertNull(VlessParser.parseUri("vless://id@example.com:99999"))
    }

    @Test
    fun normalizesRawRejectsUnsupportedTransportAndDistinguishesHostAndMode() {
        val rawUri = "vless://22222222-2222-2222-2222-222222222222@portal.example.org:443" +
            "?type=raw&security=reality&pbk=testPbk&fp=firefox&sni=portal.example.org" +
            "&sid=201d0d29&flow=xtls-rprx-vision#RawNode"
        val rawNode = VlessParser.parseUri(rawUri)!!
        assertEquals("tcp", rawNode.network)
        assertEquals("xtls-rprx-vision", rawNode.flow)

        val wsUri = "vless://22222222-2222-2222-2222-222222222222@ws.example.org:443" +
            "?type=ws&security=tls&path=%2Fws#WsNode"
        assertNull(VlessParser.parseUri(wsUri))
        assertEquals("ws", VlessParser.unsupportedTransport(wsUri))

        val cdnA = VlessParser.parseUri(
            "vless://33333333-3333-3333-3333-333333333333@1.2.3.4:443" +
                "?type=xhttp&security=tls&sni=edge.example.cloud&host=a.example.org&path=%2Fsync&mode=packet-up#A",
        )!!
        val cdnB = VlessParser.parseUri(
            "vless://33333333-3333-3333-3333-333333333333@1.2.3.4:443" +
                "?type=xhttp&security=tls&sni=edge.example.cloud&host=b.example.org&path=%2Fsync&mode=packet-up#B",
        )!!
        val cdnC = VlessParser.parseUri(
            "vless://33333333-3333-3333-3333-333333333333@1.2.3.4:443" +
                "?type=xhttp&security=tls&sni=edge.example.cloud&host=a.example.org&path=%2Fsync&mode=auto#C",
        )!!
        assertTrue(cdnA.id != cdnB.id)
        assertTrue(cdnA.id != cdnC.id)
    }
}
