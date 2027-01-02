package com.mattaatta

import com.mattaatta.model.Phone
import com.mattaatta.model.ResolvedSmsTarget
import com.mattaatta.model.SmsRecipientPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class SmsRecipientPolicyTest {

    @Test
    fun encryptedSend_targetsOnlyLockedPhoneWhenMixed() {
        val phones = listOf(
            Phone(number = "+258841111111", encrypted = false),
            Phone(number = "+258842222222", encrypted = true)
        )
        val targets = SmsRecipientPolicy.resolveTargets(phones, requestedEncrypt = true)
        assertEquals(
            listOf(ResolvedSmsTarget("+258842222222", encrypt = true)),
            targets
        )
    }

    @Test
    fun encryptedSend_fallsBackToPlainTextWhenNoLockedPhoneExists() {
        val phones = listOf(
            Phone(number = "+258841111111", encrypted = false),
            Phone(number = "+258843333333", encrypted = false)
        )
        val targets = SmsRecipientPolicy.resolveTargets(phones, requestedEncrypt = true)
        assertEquals(
            listOf(
                ResolvedSmsTarget("+258841111111", encrypt = false),
                ResolvedSmsTarget("+258843333333", encrypt = false)
            ),
            targets
        )
    }

    @Test
    fun plainSend_targetsAllPhonesWithoutEncryption() {
        val phones = listOf(
            Phone(number = "+258841111111", encrypted = false),
            Phone(number = "+258842222222", encrypted = true)
        )
        val targets = SmsRecipientPolicy.resolveTargets(phones, requestedEncrypt = false)
        assertEquals(
            listOf(
                ResolvedSmsTarget("+258841111111", encrypt = false),
                ResolvedSmsTarget("+258842222222", encrypt = false)
            ),
            targets
        )
    }

    @Test
    fun explicitUnlockedPhone_neverReceivesEncryptedPayload() {
        val phones = listOf(
            Phone(number = "+258841111111", encrypted = false),
            Phone(number = "+258842222222", encrypted = true)
        )
        val targets = SmsRecipientPolicy.resolveTargets(
            phones = phones,
            requestedEncrypt = true,
            explicitTargetPhone = "+258841111111"
        )
        assertEquals(
            listOf(ResolvedSmsTarget("+258841111111", encrypt = false)),
            targets
        )
    }
}
