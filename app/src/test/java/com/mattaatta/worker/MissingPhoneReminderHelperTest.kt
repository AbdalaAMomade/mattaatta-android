package com.mattaatta.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MissingPhoneReminderHelperTest {
    @Test
    fun clampDaysRestrictsToRange() {
        assertEquals(1, MissingPhoneReminderHelper.clampDays(0))
        assertEquals(1, MissingPhoneReminderHelper.clampDays(-5))
        assertEquals(7, MissingPhoneReminderHelper.clampDays(7))
        assertEquals(30, MissingPhoneReminderHelper.clampDays(99))
    }

    @Test
    fun buildNotificationContentHandlesZeroOneTwoAndMany() {
        assertNull(MissingPhoneReminderHelper.buildNotificationContent(emptyList()))
        assertNull(MissingPhoneReminderHelper.buildNotificationContent(listOf("   ")))

        val one = MissingPhoneReminderHelper.buildNotificationContent(listOf("Ana"))
        assertEquals("Números de telefone pendentes", one?.first)
        assertEquals("1 cliente ativo está sem telefone: Ana.", one?.second)

        val two = MissingPhoneReminderHelper.buildNotificationContent(listOf("Ana", "Bruno"))
        assertEquals("2 clientes ativos estão sem telefone: Ana, Bruno.", two?.second)

        val many = MissingPhoneReminderHelper.buildNotificationContent(listOf("Ana", "Bruno", "Carlos", "Diana"))
        assertEquals("4 clientes ativos estão sem telefone (ex.: Ana, Bruno +2).", many?.second)
    }
}
