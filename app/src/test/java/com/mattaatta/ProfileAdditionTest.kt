package com.mattaatta

import com.google.gson.Gson
import com.mattaatta.crypto.E2eeCrypto
import com.mattaatta.model.Client
import com.mattaatta.model.PaymentInstallment
import com.mattaatta.model.Phone
import com.mattaatta.model.ProfileAdditionPayload
import com.mattaatta.model.applyProfileAdditions
import com.mattaatta.model.applyProfileChange
import com.mattaatta.model.isValidOptionalEmail
import com.mattaatta.model.validateProfileAdditionPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProfileAdditionTest {

    private fun baseClient() = Client(
        id = 1001,
        name = "Maria João",
        phones = listOf(Phone("+258841112222", encrypted = true)),
        institutions = listOf("UEM"),
        courses = listOf("Informática"),
        courseKeys = listOf("UEM::Informática"),
        disciplines = listOf("Matemática I"),
        year = "1º Ano",
        examDate = LocalDate.of(2026, 12, 30),
        amountDue = 5000.0,
        amountPaid = 2000.0,
        results = "Pendente",
        playerHasCamera = true,
        phoneReachable = true,
        earphoneConnected = false,
        galleryConsent = true,
        payments = listOf(PaymentInstallment("p1", 2000.0, 1000L)),
        blocked = false,
        email = ""
    )

    @Test
    fun emailValidationAllowsEmptyAndValidAndRejectsInvalid() {
        assertTrue(isValidOptionalEmail(""))
        assertTrue(isValidOptionalEmail(null))
        assertTrue(isValidOptionalEmail("cliente@exemplo.co.mz"))
        assertFalse(isValidOptionalEmail("nao-e-email"))
        assertFalse(isValidOptionalEmail("a@b"))
    }

    @Test
    fun validateRejectsInvalidEmailAndEmptyPayload() {
        assertNull(validateProfileAdditionPayload(ProfileAdditionPayload()))
        assertNull(validateProfileAdditionPayload(ProfileAdditionPayload(email = "invalido")))
        assertNull(validateProfileAdditionPayload(ProfileAdditionPayload(phones = listOf(Phone("12", false)))))
    }

    @Test
    fun applyProfileAdditionsIsStrictlyAddOnlyAndPreservesFinancialFields() {
        val original = baseClient()
        val addition = ProfileAdditionPayload(
            email = "maria@uem.mz",
            phones = listOf(
                Phone("+258841112222", encrypted = false), // duplicate of existing
                Phone("+258823334444", encrypted = false)
            ),
            institutions = listOf("UEM", "ISCTE"),
            courses = listOf("Informática", "Gestão"),
            courseKeys = listOf("ISCTE::Gestão"),
            disciplines = listOf("Matemática I", "Contabilidade")
        )

        val updated = applyProfileAdditions(original, addition)

        // New fields added
        assertEquals("maria@uem.mz", updated.email)
        assertEquals(2, updated.phones.size)
        assertEquals("+258841112222", updated.phones[0].number)
        assertTrue(updated.phones[0].encrypted) // existing flag preserved
        assertEquals("+258823334444", updated.phones[1].number)
        assertEquals(listOf("UEM", "ISCTE"), updated.institutions)
        assertEquals(listOf("Informática", "Gestão"), updated.courses)
        assertEquals(listOf("UEM::Informática", "ISCTE::Gestão"), updated.courseKeys)
        assertEquals(listOf("Matemática I", "Contabilidade"), updated.disciplines)

        // Financial and administrative fields untouched
        assertEquals(original.id, updated.id)
        assertEquals(original.name, updated.name)
        assertEquals(original.amountDue, updated.amountDue, 0.001)
        assertEquals(original.amountPaid, updated.amountPaid, 0.001)
        assertEquals(original.payments, updated.payments)
        assertEquals(original.results, updated.results)
        assertEquals(original.blocked, updated.blocked)
        assertEquals(original.year, updated.year)
        assertEquals(original.examDate, updated.examDate)
    }

    @Test
    fun intakeUriAndE2eeRoundTripSucceed() {
        val opKp = E2eeCrypto.generateKeyPair()
        val clientKp = E2eeCrypto.generateKeyPair()
        val intakeId = "p" + E2eeCrypto.randomHex(16)

        val uri = E2eeCrypto.buildIntakeUri(intakeId, opKp.publicB64)
        val parsed = E2eeCrypto.parseIntakeUri(uri)
        assertNotNull(parsed)
        assertEquals(intakeId, parsed!!.intakeId)
        assertEquals(opKp.publicB64, parsed.opPubB64)

        val clientAgreed = E2eeCrypto.deriveChannelKeyAndSas(
            clientKp.privateB64, parsed.opPubB64, intakeId, opKp.publicB64, clientKp.publicB64
        )!!
        val opAgreed = E2eeCrypto.deriveChannelKeyAndSas(
            opKp.privateB64, clientKp.publicB64, intakeId, opKp.publicB64, clientKp.publicB64
        )!!
        assertEquals(clientAgreed.sharedKeyB64, opAgreed.sharedKeyB64)

        val gson = Gson()
        val payload = ProfileAdditionPayload(
            email = "novo@cliente.mz",
            phones = listOf(Phone("+258869998888", false)),
            courses = listOf("Direito")
        )
        val cipher = E2eeCrypto.encrypt(gson.toJson(payload), clientAgreed.sharedKeyB64)
        assertNotNull(cipher)
        assertTrue(cipher!!.startsWith("e2e.v1."))

        val decrypted = E2eeCrypto.decrypt(cipher, opAgreed.sharedKeyB64)
        assertNotNull(decrypted)
        val decoded = gson.fromJson(decrypted, ProfileAdditionPayload::class.java)
        assertEquals("novo@cliente.mz", decoded.email)
        assertEquals(1, decoded.phones.size)
        assertEquals(listOf("Direito"), decoded.courses)
    }

    @Test
    fun applyProfileChangeRespectsUpdateAndAddFlags() {
        val original = baseClient()

        // Only update/remove existing: cannot add ISCTE or new phone
        val updateOnlyPayload = ProfileAdditionPayload(
            email = "alterado@uem.mz",
            phones = listOf(Phone("+258899999999", false)),
            institutions = listOf("ISCTE"),
            courses = emptyList(),
            courseKeys = emptyList(),
            disciplines = listOf("Matemática I"),
            allowUpdateExisting = true,
            allowAddNew = false
        )
        val afterUpdateOnly = applyProfileChange(original, updateOnlyPayload)
        assertTrue(afterUpdateOnly.phones.isEmpty()) // existing phone removed, new phone blocked
        assertTrue(afterUpdateOnly.institutions.isEmpty()) // existing removed, ISCTE blocked
        assertEquals(listOf("Matemática I"), afterUpdateOnly.disciplines)
        assertEquals(original.amountDue, afterUpdateOnly.amountDue, 0.001)

        // Both flags: edit, remove, and add allowed
        val bothPayload = ProfileAdditionPayload(
            email = "novo@iscte.pt",
            phones = listOf(Phone("+258899999999", false)),
            institutions = listOf("ISCTE"),
            courses = listOf("Gestão"),
            courseKeys = listOf("ISCTE::Gestão"),
            disciplines = listOf("Contabilidade"),
            allowUpdateExisting = true,
            allowAddNew = true
        )
        val afterBoth = applyProfileChange(original, bothPayload)
        assertEquals("novo@iscte.pt", afterBoth.email)
        assertEquals(listOf("+258899999999"), afterBoth.phones.map { it.number })
        assertEquals(listOf("ISCTE"), afterBoth.institutions)
        assertEquals(listOf("Gestão"), afterBoth.courses)
        assertEquals(listOf("ISCTE::Gestão"), afterBoth.courseKeys)
        assertEquals(listOf("Contabilidade"), afterBoth.disciplines)
        assertEquals(original.amountPaid, afterBoth.amountPaid, 0.001)
    }
}
