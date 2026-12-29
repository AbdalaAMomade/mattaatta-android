package com.mattaatta

import com.mattaatta.model.BackupCodec
import com.mattaatta.model.BackupPayload
import com.mattaatta.model.Client
import com.mattaatta.model.Message
import com.mattaatta.model.PaymentInstallment
import com.mattaatta.model.Phone
import com.mattaatta.model.Route
import com.mattaatta.model.RouteSelectionState
import com.mattaatta.model.computeAcademicYearLabel
import com.mattaatta.model.formatCurrency
import com.mattaatta.model.maskOperatorLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ModelsAndBackupTest {

    @Test
    fun clientOutstandingAndIsPaidReflectInstallments() {
        val client = Client(
            id = 1,
            name = "Ana Silva",
            phones = listOf(Phone("+258841234567", encrypted = true)),
            institutions = listOf("UEM"),
            disciplines = listOf("Matemática I"),
            year = "1º Ano",
            examDate = LocalDate.of(2026, 12, 20),
            amountDue = 5000.0,
            amountPaid = 0.0,
            results = "Pendente",
            phoneReachable = true,
            earphoneConnected = false,
            payments = listOf(
                PaymentInstallment("p1", 2000.0, 1000L),
                PaymentInstallment("p2", 3000.0, 2000L)
            )
        )

        assertEquals(5000.0, client.totalPaid, 0.001)
        assertEquals(0.0, client.outstanding(), 0.001)
        assertTrue(client.isPaid())
        assertTrue(client.anyEncrypted())
    }

    @Test
    fun formatCurrencyRespectsMasking() {
        assertEquals("*** MT", formatCurrency(1500.0, masked = true))
        val unmasked = formatCurrency(1500.0, masked = false)
        assertTrue(unmasked.endsWith("MT"))
        assertFalse(unmasked.contains("*"))
    }

    @Test
    fun backupCodecRoundTripsClientsWithLocalDateAndMessages() {
        val originalClient = Client(
            id = 42,
            name = "Carlos Mondlane",
            phones = listOf(Phone("+258821112222", encrypted = false)),
            institutions = listOf("ISCTE"),
            disciplines = listOf("Gestão"),
            year = "2º Ano",
            examDate = LocalDate.of(2026, 12, 25),
            amountDue = 4000.0,
            amountPaid = 1500.0,
            results = "Pendente",
            phoneReachable = true,
            earphoneConnected = false
        )
        val originalMsg = Message(
            id = "m-1",
            clientId = 42,
            text = "Olá Carlos",
            sentByOperator = true,
            timestamp = 1700000000000L,
            route = Route.TWILIO,
            delivered = true
        )
        val payload = BackupPayload(
            version = 2,
            timestamp = 1700000001000L,
            clients = listOf(originalClient),
            messages = listOf(originalMsg),
            schedules = mapOf("ISCTE::Gestão" to "25-12-2026 10:00"),
            institutions = listOf("ISCTE"),
            disciplines = listOf("Gestão"),
            institutionCourses = mapOf("ISCTE" to listOf("Economia")),
            institutionCourseDisciplines = mapOf("ISCTE::Economia" to listOf("Gestão"))
        )

        val json = BackupCodec.encode(payload)
        val decoded = BackupCodec.decode(json)

        assertNotNull(decoded)
        assertEquals(1, decoded!!.clients.size)
        assertEquals(LocalDate.of(2026, 12, 25), decoded.clients.first().examDate)
        assertEquals("m-1", decoded.messages.first().id)
        assertEquals(Route.TWILIO, decoded.messages.first().route)
        assertEquals("25-12-2026 10:00", decoded.schedules["ISCTE::Gestão"])
        assertEquals(listOf("ISCTE"), decoded.institutions)
        assertEquals(listOf("Economia"), decoded.institutionCourses["ISCTE"])
    }

    @Test
    fun computeAcademicYearLabelAdvancesAfterFullYearFromExamDate() {
        val today = LocalDate.of(2026, 12, 29)
        assertEquals("1º Ano", computeAcademicYearLabel(null, today))
        assertEquals("1º Ano", computeAcademicYearLabel(LocalDate.of(2027, 6, 1), today))
        assertEquals("1º Ano", computeAcademicYearLabel(LocalDate.of(2026, 12, 29), today))
        assertEquals("1º Ano", computeAcademicYearLabel(LocalDate.of(2025, 12, 30), today))
        assertEquals("2º Ano", computeAcademicYearLabel(LocalDate.of(2025, 12, 29), today))
        assertEquals("3º Ano", computeAcademicYearLabel(LocalDate.of(2024, 10, 1), today))
    }

    @Test
    fun routeSelectionStateCyclesCorrectly() {
        assertEquals(RouteSelectionState.PLAIN, RouteSelectionState.NONE.next())
        assertEquals(RouteSelectionState.ENCRYPTED, RouteSelectionState.PLAIN.next())
        assertEquals(RouteSelectionState.NONE, RouteSelectionState.ENCRYPTED.next())
    }

    @Test
    fun backupCodecRejectsInvalidOrEmptyJson() {
        assertNull(BackupCodec.decode("not json"))
        assertNull(BackupCodec.decode("{}"))
    }

    @Test
    fun maskOperatorLabelMasksEmailAndName() {
        assertEquals("", maskOperatorLabel(""))
        assertEquals("", maskOperatorLabel("   "))
        assertEquals("jo*******a@g****.com", maskOperatorLabel("joao.silva@gmail.com"))
        assertEquals("a*@e*.com", maskOperatorLabel("ab@ex.com"))
        assertEquals("o*s@m********.pt", maskOperatorLabel("ops@mattaatta.pt"))
        assertEquals("J**o Si**a", maskOperatorLabel("João Silva"))
        assertEquals("Op*****r", maskOperatorLabel("Operador"))
    }

    @Test
    fun clientScopesCoursesAndDisciplinesPerInstitution() {
        val instCourses = mapOf(
            "UEM" to listOf("Informática"),
            "ISCTE" to listOf("Gestão")
        )
        val courseDiscs = mapOf(
            "UEM::Informática" to listOf("Matemática I", "Física Geral"),
            "ISCTE::Gestão" to listOf("Contabilidade")
        )
        val client = Client(
            id = 7,
            name = "Ana",
            phones = listOf(Phone("+258841234567", encrypted = false)),
            institutions = listOf("UEM", "ISCTE"),
            courses = listOf("Informática"),
            courseKeys = listOf("UEM::Informática"),
            disciplines = listOf("Matemática I", "Física Geral"),
            year = "1º Ano",
            examDate = LocalDate.of(2026, 12, 30),
            amountDue = 5000.0,
            amountPaid = 0.0,
            results = "Pendente",
            phoneReachable = true,
            earphoneConnected = false
        )

        assertEquals(listOf("Informática"), client.coursesForInstitution("UEM", instCourses))
        assertEquals(emptyList<String>(), client.coursesForInstitution("ISCTE", instCourses))
        assertTrue(client.hasInstitutionWithoutCourse(instCourses))
        assertEquals(listOf("Matemática I", "Física Geral"), client.disciplinesForCourse("UEM", "Informática", courseDiscs))
        assertEquals(emptyList<String>(), client.disciplinesForCourse("ISCTE", Client.NO_COURSE_LABEL, courseDiscs))
    }

    @Test
    fun ttsTextFormatterRepeatsEachWordCleanly() {
        assertEquals("", com.mattaatta.tts.TtsTextFormatter.format("   ", 2))
        assertEquals("Olá mundo", com.mattaatta.tts.TtsTextFormatter.format("  Olá mundo  ", 1))
        assertEquals("Olá, Olá, mundo, mundo", com.mattaatta.tts.TtsTextFormatter.format("Olá   mundo", 2))
        assertEquals("A, A, A, B, B, B", com.mattaatta.tts.TtsTextFormatter.format("A B", 3))
        assertEquals(
            "1 bê de bebé 2 dê de dedo 3A",
            com.mattaatta.tts.TtsTextFormatter.format("1B 2D 3A", 1, pronounceBAsBebe = true, pronounceDAsDedo = true)
        )
        assertEquals(
            "22B, 22B",
            com.mattaatta.tts.TtsTextFormatter.format("22B", 2)
        )
        assertEquals(
            "22 B, 22 B",
            com.mattaatta.tts.TtsTextFormatter.format("22 B", 2)
        )
        assertEquals(
            "22 bê de bebé, 22 bê de bebé",
            com.mattaatta.tts.TtsTextFormatter.format("22B", 2, pronounceBAsBebe = true)
        )
        assertEquals(
            "22 dê de dedo, 22 dê de dedo",
            com.mattaatta.tts.TtsTextFormatter.format("22 D", 2, pronounceDAsDedo = true)
        )
    }

    @Test
    fun voiceTokenParserHandlesPairsAndRejectsUnknownWords() {
        val sample = "1B 2D 10B 40D"
        val pairs = com.mattaatta.tts.VoiceTokenParser.parsePairs(sample)
        assertNotNull(pairs)
        assertEquals(4, pairs!!.size)
        assertEquals(
            listOf(com.mattaatta.tts.VoiceToken.Number(1), com.mattaatta.tts.VoiceToken.Letter('B')),
            pairs[0]
        )
        assertEquals(
            listOf(com.mattaatta.tts.VoiceToken.Number(40), com.mattaatta.tts.VoiceToken.Letter('D')),
            pairs[3]
        )

        val dashPairs = com.mattaatta.tts.VoiceTokenParser.parsePairs("1-a, 100 E")
        assertNotNull(dashPairs)
        assertEquals(2, dashPairs!!.size)

        // Fora do intervalo 1..100 ou letra > E ou texto normal -> null (fallback para TTS)
        assertNull(com.mattaatta.tts.VoiceTokenParser.parsePairs("101A"))
        assertNull(com.mattaatta.tts.VoiceTokenParser.parsePairs("1F"))
        assertNull(com.mattaatta.tts.VoiceTokenParser.parsePairs("Olá mundo"))
    }

    @Test
    fun autoDeleteHelperClampsMinutesAndDetectsExpiry() {
        val now = 1_000_000L
        assertEquals(now + 5 * 60_000L, com.mattaatta.tts.AutoDeleteHelper.computeExpiryMs(now, 0))
        assertEquals(now + 5 * 60_000L, com.mattaatta.tts.AutoDeleteHelper.computeExpiryMs(now, 2))
        assertEquals(now + 120 * 60_000L, com.mattaatta.tts.AutoDeleteHelper.computeExpiryMs(now, 500))
        assertEquals(now + 15 * 60_000L, com.mattaatta.tts.AutoDeleteHelper.computeExpiryMs(now, 15))
        assertFalse(com.mattaatta.tts.AutoDeleteHelper.isExpired(0L, now))
        assertFalse(com.mattaatta.tts.AutoDeleteHelper.isExpired(now + 1000L, now))
        assertTrue(com.mattaatta.tts.AutoDeleteHelper.isExpired(now, now))
    }

    @Test
    fun pendingReadStateTracksRemainingRepetitionsAfterInterruption() {
        val state = com.mattaatta.tts.PendingReadState(
            messageId = "m1",
            text = "1B 2D",
            totalRepetitions = 3,
            completedRepetitions = 1
        )
        assertEquals(2, state.remainingRepetitions)
        assertFalse(state.isComplete)

        val done = state.copy(completedRepetitions = 3)
        assertEquals(0, done.remainingRepetitions)
        assertTrue(done.isComplete)
    }

    @Test
    fun backupScheduleHelperComputesNextRunAtTargetTime() {
        val zone = java.time.ZoneId.of("UTC")
        // 2026-12-25 10:00 UTC -> alvo 22:00 hoje (12h depois)
        val morning = java.time.ZonedDateTime.of(2026, 12, 25, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        val delaySameDay = com.mattaatta.worker.BackupScheduleHelper.computeInitialDelayMs(
            nowMs = morning,
            intervalDays = 3,
            hour = 22,
            minute = 0,
            zoneId = zone
        )
        assertEquals(12 * 60 * 60 * 1000L, delaySameDay)

        // 2026-12-25 23:00 UTC -> alvo 22:00 já passou, agenda para +3 dias às 22:00 (71h depois)
        val lateNight = java.time.ZonedDateTime.of(2026, 12, 25, 23, 0, 0, 0, zone).toInstant().toEpochMilli()
        val delayNextCycle = com.mattaatta.worker.BackupScheduleHelper.computeInitialDelayMs(
            nowMs = lateNight,
            intervalDays = 3,
            hour = 22,
            minute = 0,
            zoneId = zone
        )
        assertEquals(71 * 60 * 60 * 1000L, delayNextCycle)
    }

    @Test
    fun clientSmsInboxStoreExpiresOnlyReadMessagesWhenEnabled() {
        val readAt = 1_000_000L
        val unread = com.mattaatta.tts.ClientSmsMessage(
            id = "s1",
            sender = "+258840000000",
            displayText = "1B 2D",
            encrypted = false,
            timestamp = readAt,
            readCompletedAtMs = 0L
        )
        val read = unread.copy(id = "s2", readCompletedAtMs = readAt)

        // Mensagem não lida nunca expira
        assertFalse(com.mattaatta.tts.ClientSmsInboxStore.isSmsExpired(unread, true, 5, readAt + 60 * 60_000L))
        // Com interruptor desligado nunca expira
        assertFalse(com.mattaatta.tts.ClientSmsInboxStore.isSmsExpired(read, false, 5, readAt + 60 * 60_000L))
        // Antes de completar 5 min não expira
        assertFalse(com.mattaatta.tts.ClientSmsInboxStore.isSmsExpired(read, true, 5, readAt + 4 * 60_000L))
        // Após 5 min expira
        assertTrue(com.mattaatta.tts.ClientSmsInboxStore.isSmsExpired(read, true, 5, readAt + 5 * 60_000L))
    }

    @Test
    fun ttsTimingHelperScalesDelaysAndClampsPairPause() {
        assertEquals(0L, com.mattaatta.tts.TtsTimingHelper.scaleDelayMs(0L, 1.0f))
        assertEquals(720L, com.mattaatta.tts.TtsTimingHelper.scaleDelayMs(360L, 0.5f))
        assertEquals(360L, com.mattaatta.tts.TtsTimingHelper.scaleDelayMs(360L, 1.0f))
        assertEquals(240L, com.mattaatta.tts.TtsTimingHelper.scaleDelayMs(360L, 1.5f))

        assertEquals(0, com.mattaatta.tts.TtsTimingHelper.clampPairPauseSeconds(-5))
        assertEquals(15, com.mattaatta.tts.TtsTimingHelper.clampPairPauseSeconds(15))
        assertEquals(30, com.mattaatta.tts.TtsTimingHelper.clampPairPauseSeconds(99))

        assertEquals(
            240L,
            com.mattaatta.tts.TtsTimingHelper.resolvePairDelayMs(
                pairPauseEnabled = false,
                pairPauseSeconds = 10,
                defaultBaseMs = 360L,
                rate = 1.5f
            )
        )
        assertEquals(
            30_000L,
            com.mattaatta.tts.TtsTimingHelper.resolvePairDelayMs(
                pairPauseEnabled = true,
                pairPauseSeconds = 45,
                defaultBaseMs = 360L,
                rate = 1.5f
            )
        )
        assertEquals(
            5_000L,
            com.mattaatta.tts.TtsTimingHelper.resolvePairDelayMs(
                pairPauseEnabled = true,
                pairPauseSeconds = 5,
                defaultBaseMs = 360L,
                rate = 0.5f
            )
        )
    }

    @Test
    fun smsTtsParserTagsParsesAndSortsByPriorityAndArrival() {
        assertEquals("[MTT] 1B 2D", com.mattaatta.tts.SmsTtsParser.tagOutgoingSms("1B 2D"))
        assertEquals("[MTT] 1B 2D", com.mattaatta.tts.SmsTtsParser.tagOutgoingSms("[MTT] 1B 2D"))
        assertEquals("e2e.v1.abc123", com.mattaatta.tts.SmsTtsParser.tagOutgoingSms("e2e.v1.abc123"))

        assertEquals(
            com.mattaatta.tts.SmsParseResult.Ignore,
            com.mattaatta.tts.SmsTtsParser.parseIncoming("Olá, tudo bem?")
        )
        assertEquals(
            com.mattaatta.tts.SmsParseResult.TaggedPlain("1B 2D"),
            com.mattaatta.tts.SmsTtsParser.parseIncoming("[MTT] 1B 2D")
        )
        assertEquals(
            com.mattaatta.tts.SmsParseResult.Encrypted("e2e.v1.xyz"),
            com.mattaatta.tts.SmsTtsParser.parseIncoming("  e2e.v1.xyz  ")
        )

        val sms = com.mattaatta.tts.PendingReadState("s1", "a", 1, 0, priority = com.mattaatta.tts.ReadPriority.SMS.rank, enqueuedAtMs = 100L)
        val appPlain = com.mattaatta.tts.PendingReadState("a1", "b", 1, 0, priority = com.mattaatta.tts.ReadPriority.APP.rank, enqueuedAtMs = 300L)
        val smsEnc = com.mattaatta.tts.PendingReadState("se1", "c", 1, 0, priority = com.mattaatta.tts.ReadPriority.SMS_ENCRYPTED.rank, enqueuedAtMs = 200L)
        val appEncEarly = com.mattaatta.tts.PendingReadState("ae1", "d", 1, 0, priority = com.mattaatta.tts.ReadPriority.APP_ENCRYPTED.rank, enqueuedAtMs = 400L)
        val appEncLate = com.mattaatta.tts.PendingReadState("ae2", "e", 1, 0, priority = com.mattaatta.tts.ReadPriority.APP_ENCRYPTED.rank, enqueuedAtMs = 500L)

        val sorted = com.mattaatta.tts.SmsTtsParser.sortQueue(listOf(sms, appPlain, appEncLate, smsEnc, appEncEarly))
        assertEquals(listOf("ae1", "ae2", "a1", "se1", "s1"), sorted.map { it.messageId })
    }

    @Test
    fun clientRefundReducesTotalPaidAndClampsAtZero() {
        val client = Client(
            id = 99,
            name = "Teste Devolução",
            phones = listOf(Phone("+258840000000", encrypted = false)),
            institutions = listOf("UEM"),
            disciplines = listOf("Matemática"),
            year = "1º Ano",
            examDate = LocalDate.of(2026, 12, 30),
            amountDue = 5000.0,
            amountPaid = 0.0,
            results = "Pendente",
            phoneReachable = true,
            earphoneConnected = false,
            payments = listOf(
                PaymentInstallment("p1", 3000.0, 1000L),
                PaymentInstallment("r1", -1200.0, 2000L)
            ),
            active = false
        )
        assertEquals(1800.0, client.totalPaid, 0.001)
        assertFalse(client.active)

        val fullyRefunded = client.copy(
            payments = client.payments + PaymentInstallment("r2", -5000.0, 3000L)
        )
        assertEquals(0.0, fullyRefunded.totalPaid, 0.001)
    }

    @Test
    fun financialYearHelperPicksClosestEpochAndFormatsTags() {
        val today = LocalDate.of(2026, 12, 26)
        fun mk(id: Int, date: LocalDate) = Client(
            id = id,
            name = "C$id",
            phones = emptyList(),
            institutions = emptyList(),
            disciplines = emptyList(),
            year = "",
            examDate = date,
            amountDue = 1000.0,
            amountPaid = 0.0,
            results = "",
            phoneReachable = true,
            earphoneConnected = false
        )

        val clients = listOf(
            mk(1, LocalDate.of(2025, 6, 1)),
            mk(2, LocalDate.of(2026, 12, 30)),
            mk(3, LocalDate.of(2027, 3, 15))
        )
        assertEquals(2026, com.mattaatta.model.FinancialYearHelper.closestEpochYear(clients, today))
        assertEquals(2025, com.mattaatta.model.FinancialYearHelper.closestEpochYear(listOf(mk(1, LocalDate.of(2025, 6, 1))), today))

        val available = setOf(2025, 2026, 2027)
        assertEquals(setOf(2026), com.mattaatta.model.FinancialYearHelper.effectiveSelectedYears(emptySet(), available, 2026))
        assertEquals(setOf(2025, 2027), com.mattaatta.model.FinancialYearHelper.effectiveSelectedYears(setOf(2025, 2027), available, 2026))
        assertEquals(" (2025, 2027)", com.mattaatta.model.FinancialYearHelper.formatYearTag(setOf(2027, 2025), available))
        assertEquals(" (Total Geral)", com.mattaatta.model.FinancialYearHelper.formatYearTag(available, available))
    }

    @Test
    fun messageSearchHelperMatchesAccentsAndAllFields() {
        val client = Client(
            id = 1,
            name = "João Conceição",
            phones = listOf(Phone("+258841234567", encrypted = false)),
            institutions = listOf("Universidade Eduardo Mondlane"),
            disciplines = listOf("Matemática I"),
            year = "1º Ano",
            examDate = LocalDate.of(2026, 12, 30),
            amountDue = 5000.0,
            amountPaid = 0.0,
            results = "",
            phoneReachable = true,
            earphoneConnected = false
        )
        val msg = Message(
            id = "m1",
            clientId = 1,
            text = "1B 2D 3A",
            sentByOperator = true,
            timestamp = 1700000000000L,
            route = Route.TWILIO,
            delivered = true
        )
        val date = "29-12-2026 11:30"

        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesMessage("joao", msg, client, date))
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesMessage("matematica", msg, client, date))
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesMessage("mondlane", msg, client, date))
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesMessage("gateway", msg, client, date))
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesMessage("29-12-2026", msg, client, date))
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesMessage("1b 2d", msg, client, date))
        assertFalse(com.mattaatta.model.MessageSearchHelper.matchesMessage("quimica", msg, client, date))

        val draft = com.mattaatta.model.MessageDraft(
            id = "d1",
            institutions = mapOf("ISCTE" to true),
            disciplines = mapOf("Física" to true),
            clientSelection = emptyMap(),
            messageText = "Atenção ao horário",
            messageTextSecond = "",
            dateTime = "30-12-2026 08:00",
            timestamp = 1L
        )
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesDraft("fisica", draft))
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesDraft("horario", draft))
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesDraft("iscte", draft))
        assertFalse(com.mattaatta.model.MessageSearchHelper.matchesDraft("biologia", draft))

        val sched = com.mattaatta.model.ScheduledMessage(
            id = "s1",
            clientIds = listOf(1),
            text = "Revisão final",
            scheduledTimestamp = 1L,
            institutions = listOf("UEM"),
            discipline = "Álgebra",
            routes = listOf(Route.SIM)
        )
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesScheduled("algebra", sched, mapOf(1 to client), "31-12-2026 09:00"))
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesScheduled("conceicao", sched, mapOf(1 to client), "31-12-2026 09:00"))
        assertTrue(com.mattaatta.model.MessageSearchHelper.matchesScheduled("sim", sched, mapOf(1 to client), "31-12-2026 09:00"))
        assertFalse(com.mattaatta.model.MessageSearchHelper.matchesScheduled("historia", sched, mapOf(1 to client), "31-12-2026 09:00"))
    }
}
