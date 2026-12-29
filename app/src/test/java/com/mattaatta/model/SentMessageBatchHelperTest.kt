package com.mattaatta.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SentMessageBatchHelperTest {
    private fun client(id: Int, name: String, inst: String, disc: String) = Client(
        id = id,
        name = name,
        phones = emptyList(),
        institutions = listOf(inst),
        disciplines = listOf(disc),
        year = "2026",
        examDate = LocalDate.of(2026, 12, 1),
        amountDue = 0.0,
        amountPaid = 0.0,
        results = "",
        phoneReachable = true,
        earphoneConnected = false
    )

    @Test
    fun groupsMessagesByBatchIdInstitutionDisciplineAndMinute() {
        val clients = mapOf(
            1 to client(1, "Ana", "UEM", "Matemática"),
            2 to client(2, "Bruno", "UP", "Física")
        )
        val msgs = listOf(
            Message("m1", 1, "Olá", true, 1000L, Route.SIM, delivered = true, batchId = "b1", disciplines = listOf("Matemática"), institutions = listOf("UEM")),
            Message("m2", 1, "Olá", true, 1001L, Route.APP_DIRETO, delivered = true, batchId = "b1", disciplines = listOf("Matemática"), institutions = listOf("UEM")),
            Message("m3", 2, "Olá", true, 1002L, Route.SIM, delivered = false, batchId = "b1", disciplines = listOf("Física"), institutions = listOf("UP")),
            Message("m4", 2, "Olá", true, 1003L, Route.APP_DIRETO, delivered = true, batchId = "b1", disciplines = listOf("Física"), institutions = listOf("UP")),
            Message("m5", 1, "Olá", true, 65_000L, Route.SIM, delivered = true, batchId = "b1", disciplines = listOf("Matemática"), institutions = listOf("UEM"))
        )

        val batches = SentMessageBatchHelper.groupMessages(msgs, clients)
        assertEquals(3, batches.size)

        val mathEarly = batches.find { it.institutions == listOf("UEM") && it.disciplines == listOf("Matemática") && it.totalCount == 2 }
        assertEquals(2, mathEarly?.deliveredCount)
        assertEquals(100, mathEarly?.deliveryPercent)
        assertEquals(listOf(Route.APP_DIRETO, Route.SIM).toSet(), mathEarly?.routes?.toSet())

        val physics = batches.find { it.institutions == listOf("UP") && it.disciplines == listOf("Física") }
        assertEquals(2, physics?.totalCount)
        assertEquals(1, physics?.deliveredCount)
        assertEquals(50, physics?.deliveryPercent)

        val mathLater = batches.find { it.institutions == listOf("UEM") && it.disciplines == listOf("Matemática") && it.totalCount == 1 }
        assertEquals(100, mathLater?.deliveryPercent)
    }

    @Test
    fun legacyMessagesWithoutBatchIdStaySeparateAndDoNotFallbackToClientData() {
        val clients = mapOf(1 to client(1, "Ana", "UEM", "Química"))
        val msgs = listOf(
            Message("m1", 1, "Msg 1", true, 1000L, Route.SIM, delivered = true),
            Message("m2", 1, "Msg 2", true, 2000L, Route.SIM, delivered = false)
        )

        val batches = SentMessageBatchHelper.groupMessages(msgs, clients)
        assertEquals(2, batches.size)
        assertEquals(0, batches[0].deliveryPercent) // newest first (m2)
        assertEquals(100, batches[1].deliveryPercent)
        assertEquals(emptyList<String>(), batches[0].disciplines)
        assertEquals(emptyList<String>(), batches[0].institutions)
    }
}
