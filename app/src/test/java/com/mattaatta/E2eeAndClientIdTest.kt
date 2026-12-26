package com.mattaatta

import com.mattaatta.crypto.E2eeCrypto
import com.mattaatta.crypto.QrCodeGenerator
import com.mattaatta.model.generateUniqueClientId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class E2eeAndClientIdTest {

    @Test
    fun e2eeKeyAgreementProducesSameKeyAndSasOnBothSides() {
        val opKeys = E2eeCrypto.generateKeyPair()
        val clientKeys = E2eeCrypto.generateKeyPair()
        val channelId = "c" + "a".repeat(32)

        val opAgreed = E2eeCrypto.deriveChannelKeyAndSas(
            myPrivateB64 = opKeys.privateB64,
            peerPublicB64 = clientKeys.publicB64,
            channelId = channelId,
            opPubB64 = opKeys.publicB64,
            clientPubB64 = clientKeys.publicB64
        )
        val clientAgreed = E2eeCrypto.deriveChannelKeyAndSas(
            myPrivateB64 = clientKeys.privateB64,
            peerPublicB64 = opKeys.publicB64,
            channelId = channelId,
            opPubB64 = opKeys.publicB64,
            clientPubB64 = clientKeys.publicB64
        )

        assertNotNull(opAgreed)
        assertNotNull(clientAgreed)
        assertEquals(opAgreed!!.sharedKeyB64, clientAgreed!!.sharedKeyB64)
        assertEquals(opAgreed.sasCode, clientAgreed.sasCode)
        assertTrue(opAgreed.sasCode.matches(Regex("^\\d{3} \\d{3}$")))

        val cipher = E2eeCrypto.encrypt("Olá! Exame amanhã às 10:00.", opAgreed.sharedKeyB64)
        assertNotNull(cipher)
        assertTrue(cipher!!.startsWith("e2e.v1."))

        val plain = E2eeCrypto.decrypt(cipher, clientAgreed.sharedKeyB64)
        assertEquals("Olá! Exame amanhã às 10:00.", plain)

        // Tampered ciphertext or wrong key must fail closed (null)
        val wrongKeys = E2eeCrypto.generateKeyPair()
        val wrongAgreed = E2eeCrypto.deriveChannelKeyAndSas(
            wrongKeys.privateB64, clientKeys.publicB64, channelId, wrongKeys.publicB64, clientKeys.publicB64
        )!!
        assertNull(E2eeCrypto.decrypt(cipher, wrongAgreed.sharedKeyB64))
        assertNull(E2eeCrypto.decrypt(cipher + "X", clientAgreed.sharedKeyB64))
    }

    @Test
    fun pairingUriRoundTripsAndRejectsMalformedInput() {
        val inv = "i" + "1".repeat(32)
        val ch = "c" + "2".repeat(32)
        val opKeys = E2eeCrypto.generateKeyPair()

        val uri = E2eeCrypto.buildPairingUri(inv, ch, opKeys.publicB64)
        val parsed = E2eeCrypto.parsePairingUri(uri)
        assertNotNull(parsed)
        assertEquals(inv, parsed!!.inviteId)
        assertEquals(ch, parsed.channelId)
        assertEquals(opKeys.publicB64, parsed.opPubB64)

        assertNull(E2eeCrypto.parsePairingUri("https://example.com"))
        assertNull(E2eeCrypto.parsePairingUri("mattaatta://pair?v=1&i=$inv&ch=$ch&pub=abc"))
        assertNull(E2eeCrypto.parsePairingUri("mattaatta://pair?v=3&i=bad&ch=$ch&pub=abc"))
    }

    @Test
    fun generateUniqueClientIdAvoidsCollisions() {
        val existing = mutableSetOf(1, 2, 3, 100_000)
        val generated = mutableSetOf<Int>()
        repeat(50) {
            val id = generateUniqueClientId(existing)
            assertTrue(id >= 100_000)
            assertFalse(existing.contains(id))
            existing.add(id)
            generated.add(id)
        }
        assertEquals(50, generated.size)
    }

    @Test
    fun qrCodeGeneratorEncodesPairingUriWithFinderPatterns() {
        val inv = "i" + "a".repeat(32)
        val ch = "c" + "b".repeat(32)
        val opKeys = E2eeCrypto.generateKeyPair()
        val uri = E2eeCrypto.buildPairingUri(inv, ch, opKeys.publicB64)

        val qr = QrCodeGenerator.encode(uri)
        assertNotNull(qr)
        assertTrue(qr!!.size >= 21)
        // Top-left finder pattern center (3, 3) and corners (0, 0) must be black
        assertTrue(qr.get(0, 0))
        assertTrue(qr.get(3, 3))
        assertFalse(qr.get(1, 1))
    }
}
