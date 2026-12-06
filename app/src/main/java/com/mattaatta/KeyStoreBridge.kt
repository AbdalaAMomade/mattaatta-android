package com.mattaatta

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Log
import androidx.annotation.Keep
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Keep
object KeyStoreBridge {
    private const val TAG = "KeyStoreBridge"
    private const val ALIAS = "mattaatta_storage_wrap_v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LEN = 12
    private const val TAG_BITS = 128

    @Synchronized
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }

        fun spec(strongBox: Boolean): KeyGenParameterSpec {
            val b = KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
            if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                b.setIsStrongBoxBacked(true)
            }
            return b.build()
        }

        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        return try {
            gen.init(spec(strongBox = true))
            gen.generateKey()
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                e !is StrongBoxUnavailableException
            ) {
                Log.w(TAG, "StrongBox falhou, a usar o Keystore normal", e)
            }
            gen.init(spec(strongBox = false))
            gen.generateKey()
        }
    }

    @JvmStatic
    fun wrap(plain: ByteArray): ByteArray? = try {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, key())
        val iv = c.iv
        require(iv.size == IV_LEN) { "IV inesperado" }
        iv + c.doFinal(plain)
    } catch (e: Exception) {
        Log.e(TAG, "wrap falhou", e)
        null
    }

    @JvmStatic
    fun unwrap(blob: ByteArray): ByteArray? = try {
        require(blob.size > IV_LEN + TAG_BITS / 8) { "blob demasiado curto" }
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, blob, 0, IV_LEN))
        c.doFinal(blob, IV_LEN, blob.size - IV_LEN)
    } catch (e: Exception) {
        Log.e(TAG, "unwrap falhou", e)
        null
    }
}
