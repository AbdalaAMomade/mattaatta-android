package com.mattaatta.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OperatorPhoneValidatorTest {
    @Test
    fun acceptsValidMozambiqueNumbers() {
        assertEquals("+258841234567", OperatorPhoneValidator.normalizeMozambique("841234567"))
        assertEquals("+258821234567", OperatorPhoneValidator.normalizeMozambique("+258 82 123 4567"))
        assertEquals("+258861234567", OperatorPhoneValidator.normalizeMozambique("258861234567"))
        assertEquals("+258871234567", OperatorPhoneValidator.normalizeMozambique("00258-87-123-4567"))
        assertTrue(OperatorPhoneValidator.isValidMozambique("831234567"))
        assertTrue(OperatorPhoneValidator.isValidMozambique("851234567"))
    }

    @Test
    fun rejectsInvalidNumbers() {
        assertNull(OperatorPhoneValidator.normalizeMozambique(""))
        assertNull(OperatorPhoneValidator.normalizeMozambique("811234567"))
        assertNull(OperatorPhoneValidator.normalizeMozambique("881234567"))
        assertNull(OperatorPhoneValidator.normalizeMozambique("84123456"))
        assertNull(OperatorPhoneValidator.normalizeMozambique("8412345678"))
        assertNull(OperatorPhoneValidator.normalizeMozambique("+25884123456"))
        assertNull(OperatorPhoneValidator.normalizeMozambique("abc"))
        assertFalse(OperatorPhoneValidator.isValidMozambique("123456789"))
    }

    @Test
    fun validatesOperatorEmails() {
        assertEquals("operador@exemplo.com", OperatorEmailValidator.normalize(" operador@exemplo.com "))
        assertTrue(OperatorEmailValidator.isValid("maria.silva+1@dominio.co.mz"))
        assertNull(OperatorEmailValidator.normalize(""))
        assertNull(OperatorEmailValidator.normalize("apenasnome"))
        assertNull(OperatorEmailValidator.normalize("sem@dominio"))
        assertFalse(OperatorEmailValidator.isValid("com espaco@exemplo.com"))
    }
}
