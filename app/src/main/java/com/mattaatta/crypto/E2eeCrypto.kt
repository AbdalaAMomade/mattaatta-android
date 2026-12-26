package com.mattaatta.crypto

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EcKeyPairB64(
    val privateB64: String,
    val publicB64: String
)

data class AgreedSecrets(
    val sharedKeyB64: String,
    val sasCode: String
)

data class PairingInviteUri(
    val inviteId: String,
    val channelId: String,
    val opPubB64: String
)

data class ProfileIntakeInviteUri(
    val intakeId: String,
    val opPubB64: String
)

object E2eeCrypto {
    private const val CURVE = "secp256r1"
    private const val CIPHER_PREFIX = "e2e.v1."
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val QR_PREFIX = "mattaatta://pair?"
    private const val INTAKE_QR_PREFIX = "mattaatta://intake?"

    private val b64Enc = Base64.getUrlEncoder().withoutPadding()
    private val b64Dec = Base64.getUrlDecoder()
    private val rng = SecureRandom()

    fun randomHex(bytesCount: Int): String {
        val bytes = ByteArray(bytesCount)
        rng.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun generateKeyPair(): EcKeyPairB64 {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec(CURVE), rng)
        val kp = kpg.generateKeyPair()
        return EcKeyPairB64(
            privateB64 = b64Enc.encodeToString(kp.private.encoded),
            publicB64 = b64Enc.encodeToString(kp.public.encoded)
        )
    }

    fun deriveChannelKeyAndSas(
        myPrivateB64: String,
        peerPublicB64: String,
        channelId: String,
        opPubB64: String,
        clientPubB64: String
    ): AgreedSecrets? {
        return try {
            val kf = KeyFactory.getInstance("EC")
            val privKey = kf.generatePrivate(PKCS8EncodedKeySpec(b64Dec.decode(myPrivateB64)))
            val pubKey = kf.generatePublic(X509EncodedKeySpec(b64Dec.decode(peerPublicB64)))

            val ka = KeyAgreement.getInstance("ECDH")
            ka.init(privKey)
            ka.doPhase(pubKey, true)
            val sharedSecret = ka.generateSecret()

            val infoBuilder = mutableListOf<Byte>()
            for (part in listOf(channelId, opPubB64, clientPubB64)) {
                infoBuilder.addAll(part.toByteArray(Charsets.UTF_8).toList())
                infoBuilder.add(0)
            }
            val info = infoBuilder.toByteArray()
            val salt = "mattaatta/pair/v1".toByteArray(Charsets.UTF_8)

            val prk = hkdfExtract(salt, sharedSecret)
            val aesKey = hkdfExpand(prk, "key\u0000".toByteArray(Charsets.UTF_8) + info, 32)
            val sasBytes = hkdfExpand(prk, "sas\u0000".toByteArray(Charsets.UTF_8) + info, 4)

            val rawSas = ((sasBytes[0].toInt() and 0xFF) shl 24) or
                ((sasBytes[1].toInt() and 0xFF) shl 16) or
                ((sasBytes[2].toInt() and 0xFF) shl 8) or
                (sasBytes[3].toInt() and 0xFF)
            val codeNum = (rawSas.toLong() and 0xFFFFFFFFL) % 1_000_000L
            val sasFormatted = "%03d %03d".format(codeNum / 1000, codeNum % 1000)

            AgreedSecrets(
                sharedKeyB64 = b64Enc.encodeToString(aesKey),
                sasCode = sasFormatted
            )
        } catch (_: Exception) {
            null
        }
    }

    fun encrypt(plaintext: String, sharedKeyB64: String): String? {
        return try {
            val keyBytes = b64Dec.decode(sharedKeyB64)
            if (keyBytes.size != 32) return null
            val iv = ByteArray(GCM_IV_LEN)
            rng.nextBytes(iv)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            CIPHER_PREFIX + b64Enc.encodeToString(iv + ct)
        } catch (_: Exception) {
            null
        }
    }

    fun decrypt(wire: String, sharedKeyB64: String): String? {
        return try {
            val trimmed = wire.trim()
            if (!trimmed.startsWith(CIPHER_PREFIX)) return null
            val keyBytes = b64Dec.decode(sharedKeyB64)
            if (keyBytes.size != 32) return null

            val payload = b64Dec.decode(trimmed.removePrefix(CIPHER_PREFIX))
            if (payload.size <= GCM_IV_LEN + (GCM_TAG_BITS / 8)) return null

            val iv = payload.copyOfRange(0, GCM_IV_LEN)
            val ct = payload.copyOfRange(GCM_IV_LEN, payload.size)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun buildPairingUri(inviteId: String, channelId: String, opPubB64: String): String =
        "${QR_PREFIX}v=3&i=$inviteId&ch=$channelId&pub=$opPubB64"

    fun parsePairingUri(raw: String): PairingInviteUri? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(QR_PREFIX)) return null
        val query = trimmed.removePrefix(QR_PREFIX)
        val params = query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null else pair.substring(0, idx) to pair.substring(idx + 1)
        }.toMap()

        if (params["v"] != "3") return null
        val inviteId = params["i"] ?: return null
        val channelId = params["ch"] ?: return null
        val opPub = params["pub"] ?: return null
        if (!inviteId.matches(Regex("^i[0-9a-f]{32}$"))) return null
        if (!channelId.matches(Regex("^c[0-9a-f]{32}$"))) return null
        if (opPub.isBlank()) return null

        return PairingInviteUri(inviteId = inviteId, channelId = channelId, opPubB64 = opPub)
    }

    fun buildIntakeUri(intakeId: String, opPubB64: String): String =
        "${INTAKE_QR_PREFIX}v=1&i=$intakeId&pub=$opPubB64"

    fun parseIntakeUri(raw: String): ProfileIntakeInviteUri? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(INTAKE_QR_PREFIX)) return null
        val query = trimmed.removePrefix(INTAKE_QR_PREFIX)
        val params = query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null else pair.substring(0, idx) to pair.substring(idx + 1)
        }.toMap()

        if (params["v"] != "1") return null
        val intakeId = params["i"] ?: return null
        val opPub = params["pub"] ?: return null
        if (!intakeId.matches(Regex("^p[0-9a-f]{32}$"))) return null
        if (opPub.isBlank()) return null

        return ProfileIntakeInviteUri(intakeId = intakeId, opPubB64 = opPub)
    }

    private fun hkdfExtract(salt: ByteArray, ikm: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        return mac.doFinal(ikm)
    }

    private fun hkdfExpand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val result = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            mac.reset()
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val copyLen = minOf(t.size, length - offset)
            System.arraycopy(t, 0, result, offset, copyLen)
            offset += copyLen
            counter++
        }
        return result
    }
}
