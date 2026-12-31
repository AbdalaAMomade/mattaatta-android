package com.mattaatta.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneTargetResolverTest {
    @Test
    fun encryptedSendsOnlyToPadlockedPhones() {
        val phones = listOf(
            Phone("+258841111111", encrypted = false),
            Phone("+258822222222", encrypted = true),
            Phone("+258873333333", encrypted = true)
        )
        assertEquals(
            listOf("+258822222222", "+258873333333"),
            PhoneTargetResolver.resolveSmsTargets(phones, encrypt = true)
        )
    }

    @Test
    fun encryptedReturnsEmptyWhenNoPhoneHasPadlock() {
        val phones = listOf(
            Phone("+258841111111", encrypted = false)
        )
        assertEquals(
            emptyList<String>(),
            PhoneTargetResolver.resolveSmsTargets(phones, encrypt = true)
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
