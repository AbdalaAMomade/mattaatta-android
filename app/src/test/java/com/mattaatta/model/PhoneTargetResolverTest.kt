package com.mattaatta.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneTargetResolverTest {
    @Test
    fun encryptedSendsEncryptedToLockedAndPlainToUnlocked() {
        val phones = listOf(
            Phone("+258841111111", encrypted = false),
            Phone("+258822222222", encrypted = true),
            Phone("+258873333333", encrypted = true)
        )
        assertEquals(
            listOf(
                PhoneTargetResolver.SmsTarget("+258841111111", encrypt = false),
                PhoneTargetResolver.SmsTarget("+258822222222", encrypt = true),
                PhoneTargetResolver.SmsTarget("+258873333333", encrypt = true)
            ),
            PhoneTargetResolver.resolveSmsDispatchTargets(phones, requestEncrypt = true)
        )
    }

    @Test
    fun encryptedSendsPlainWhenOnlyUnlockedPhonesExist() {
        val phones = listOf(
            Phone("+258841111111", encrypted = false)
        )
        assertEquals(
            listOf(PhoneTargetResolver.SmsTarget("+258841111111", encrypt = false)),
            PhoneTargetResolver.resolveSmsDispatchTargets(phones, requestEncrypt = true)
        )
    }

    @Test
    fun plainSendsToUnlockedPhonesOrFallsBackToFirstIfAllLocked() {
        val mixed = listOf(
            Phone("+258841111111", encrypted = false),
            Phone("+258822222222", encrypted = true)
        )
        assertEquals(
            listOf("+258841111111"),
            PhoneTargetResolver.resolveSmsTargets(mixed, encrypt = false)
        )

        val allLocked = listOf(
            Phone("+258822222222", encrypted = true),
            Phone("+258873333333", encrypted = true)
        )
        assertEquals(
            listOf("+258822222222"),
            PhoneTargetResolver.resolveSmsTargets(allLocked, encrypt = false)
        )
    }
}
