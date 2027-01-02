package com.mattaatta.model

import java.security.SecureRandom
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

private val clientIdRandom = SecureRandom()

fun generateUniqueClientId(existingIds: Collection<Int>): Int {
    val existing = existingIds.toSet()
    repeat(100) {
        val candidate = 100_000 + clientIdRandom.nextInt(Int.MAX_VALUE - 100_000)
        if (candidate !in existing) return candidate
    }
    return (existing.maxOrNull() ?: 100_000) + 1
}

fun formatCurrency(amount: Double, masked: Boolean = false): String {
    if (masked) return "*** MT"
    val formatter = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale("pt", "PT")).apply {
        groupingSeparator = ' '
        decimalSeparator = ','
    })
    return "${formatter.format(amount)} MT"
}

fun maskOperatorLabel(label: String): String {
    val trimmed = label.trim()
    if (trimmed.isEmpty()) return ""

    fun maskPart(part: String): String = when {
        part.isEmpty() -> ""
        part.length == 1 -> "*"
        part.length == 2 -> "${part[0]}*"
        part.length <= 4 -> "${part[0]}${"*".repeat(part.length - 2)}${part.last()}"
        else -> "${part.take(2)}${"*".repeat(part.length - 3)}${part.last()}"
    }

    val atIndex = trimmed.indexOf('@')
    if (atIndex > 0 && atIndex < trimmed.lastIndex) {
        val local = trimmed.substring(0, atIndex)
        val domain = trimmed.substring(atIndex + 1)
        val dotIndex = domain.lastIndexOf('.')
        val maskedDomain = if (dotIndex > 0) {
            val domainName = domain.substring(0, dotIndex)
            val tld = domain.substring(dotIndex)
            val maskedName = if (domainName.length == 1) "*" else "${domainName[0]}${"*".repeat(domainName.length - 1)}"
            "$maskedName$tld"
        } else {
            maskPart(domain)
        }
        return "${maskPart(local)}@$maskedDomain"
    }

    return trimmed.split(Regex("\\s+")).joinToString(" ") { word -> maskPart(word) }
}

fun computeAcademicYearLabel(examDate: LocalDate?, today: LocalDate = LocalDate.now()): String {
    if (examDate == null) return "1º Ano"
    val yearsElapsed = ChronoUnit.YEARS.between(examDate, today).coerceAtLeast(0L)
    return "${yearsElapsed + 1}º Ano"
}

fun formatClientExamDateText(effectiveDate: LocalDate?): String {
    val now = LocalDate.now()
    if (effectiveDate == null || effectiveDate.isBefore(now)) {
        return "Exame em: —"
    }
    val formattedDate = effectiveDate.format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy"))
    if (effectiveDate.isEqual(now)) {
        return "Exame em: $formattedDate (HOJE)"
    }
    val daysUntil = ChronoUnit.DAYS.between(now, effectiveDate)
    return "Exame em: $formattedDate (${daysUntil}d)"
}

enum class Provider(val label: String, val cost: Double) {
    TWILIO("Twilio (SMS)", 4.50),
    VONAGE("Vonage (SMS)", 3.80),
    MESSAGE_BIRD("MessageBird (SMS)", 4.10),
    APP_DIRETO("App direto (sem API)", 0.0);

    companion object {
        fun all() = values()
    }
}

data class Phone(
    val number: String,
    val encrypted: Boolean
)

data class ClientLink(
    val channel: String,
    val key: String,
    val clientUid: String,
    val sas: String
)

data class PendingInvite(
    val inviteId: String,
    val channel: String,
    val opSecret: String,
    val opPub: String,
    val expiresMs: Long,
    val code: String
)

data class PaymentInstallment(
    val id: String,
    val amount: Double,
    val timestamp: Long,
    val comment: String = "",
    val courseKey: String? = null
)

data class LogEntry(
    val id: String,
    val timestamp: Long,
    val description: String
)

data class Client(
    val id: Int,
    val name: String,
    val phones: List<Phone>,
    val institutions: List<String>,
    val disciplines: List<String>,
    val year: String,
    val examDate: LocalDate,
    val amountDue: Double,
    val amountPaid: Double,
    val results: String,
    val phoneReachable: Boolean,
    val earphoneConnected: Boolean,
    val courses: List<String> = emptyList(),
    val courseKeys: List<String> = emptyList(),
    val payments: List<PaymentInstallment> = emptyList(),
    val link: ClientLink? = null,
    val pendingInvite: PendingInvite? = null,
    val blocked: Boolean = false,
    val pairingSmsCode: String = "",
    val active: Boolean = true,
    val email: String = "",
    val courseAmounts: Map<String, Double> = emptyMap(),
    val playerId: String? = null,
    val gender: String = ""
) {
    val totalPaid: Double get() = maxOf(0.0, if (payments.isNotEmpty()) payments.sumOf { it.amount } else amountPaid)
    fun anyEncrypted(): Boolean = phones.any { it.encrypted }
    fun outstanding(): Double = maxOf(0.0, amountDue - totalPaid)
    fun isPaid(): Boolean = outstanding() <= 0.001
    fun daysUntilExam(): Long = ChronoUnit.DAYS.between(LocalDate.now(), examDate)

    fun amountDueForCourse(institution: String, course: String): Double {
        val key = "$institution::$course"
        courseAmounts[key]?.let { return it }
        if (courseKeys.isNotEmpty()) return amountDue / courseKeys.size
        return amountDue
    }

    fun paidForCourse(institution: String, course: String): Double {
        val key = "$institution::$course"
        if (payments.isEmpty()) {
            return if (courseKeys.isNotEmpty()) amountPaid / courseKeys.size else amountPaid
        }
        val directPaid = payments.filter { it.courseKey == key }.sumOf { it.amount }
        val sharedTotal = payments.filter { it.courseKey.isNullOrBlank() || it.courseKey !in courseKeys }.sumOf { it.amount }
        val divisor = courseKeys.size.coerceAtLeast(1)
        return maxOf(0.0, directPaid + (sharedTotal / divisor))
    }

    fun outstandingForCourse(institution: String, course: String): Double =
        maxOf(0.0, amountDueForCourse(institution, course) - paidForCourse(institution, course))

    /**
     * Devolve apenas os cursos associados a [institution].
     * Usa [courseKeys] ("Instituição::Curso") quando disponível; para clientes antigos sem
     * [courseKeys], cruza [courses] com [institutionCourses].
     */
    fun coursesForInstitution(
        institution: String,
        institutionCourses: Map<String, List<String>>
    ): List<String> {
        if (courseKeys.isNotEmpty()) {
            val prefix = "$institution::"
            return courseKeys
                .filter { it.startsWith(prefix) }
                .map { it.removePrefix(prefix) }
                .distinct()
        }
        val validForInst = institutionCourses[institution] ?: emptyList()
        return courses.filter { validForInst.contains(it) }.distinct()
    }

    /**
     * Verdadeiro se alguma das universidades associadas não tiver nenhum curso associado.
     */
    fun hasInstitutionWithoutCourse(institutionCourses: Map<String, List<String>>): Boolean {
        if (institutions.isEmpty()) return true
        return institutions.any { inst -> coursesForInstitution(inst, institutionCourses).isEmpty() }
    }

    /**
     * Devolve apenas as disciplinas deste cliente que pertencem ao par ([institution], [course]).
     */
    fun disciplinesForCourse(
        institution: String,
        course: String,
        institutionCourseDisciplines: Map<String, List<String>>
    ): List<String> {
        if (course.isBlank() || course == NO_COURSE_LABEL) return emptyList()
        val courseDiscs = institutionCourseDisciplines["$institution::$course"] ?: emptyList()
        return disciplines.filter { d -> courseDiscs.any { it.equals(d, ignoreCase = true) } }.distinct()
    }

    companion object {
        const val NO_COURSE_LABEL = "Sem curso"
        const val MAX_ENCRYPTED_PHONES = 2
    }
}

enum class Route {
    TWILIO, VONAGE, MESSAGE_BIRD, APP_DIRETO, DIRECT_ENCRYPTED, SIM
}

object PhoneTargetResolver {
    data class SmsTarget(val number: String, val encrypt: Boolean)

    /**
     * Resolve quais números do cliente devem receber uma mensagem SMS/SIM e se cada
     * envio deve ir encriptado ou em texto simples:
     * - [requestEncrypt] == true: os números com cadeado fechado (`encrypted == true`)
     *   recebem encriptada; os números com cadeado aberto (`encrypted == false`) recebem
     *   em texto simples no mesmo envio.
     * - [requestEncrypt] == false: os números sem cadeado (`encrypted == false`) recebem
     *   em texto simples; se todos tiverem cadeado, envia em texto simples para o primeiro número.
     */
    fun resolveSmsDispatchTargets(phones: List<Phone>, requestEncrypt: Boolean): List<SmsTarget> {
        val nonBlank = phones.filter { it.number.isNotBlank() }
        if (nonBlank.isEmpty()) return emptyList()
        return if (requestEncrypt) {
            val result = linkedMapOf<String, Boolean>()
            for (p in nonBlank) {
                val prev = result[p.number]
                result[p.number] = (prev == true) || p.encrypted
            }
            result.entries.map { SmsTarget(it.key, it.value) }
        } else {
            val plain = nonBlank.filter { !it.encrypted }.map { it.number }.distinct()
            val chosen = plain.ifEmpty { listOf(nonBlank.first().number) }
            chosen.map { SmsTarget(it, encrypt = false) }
        }
    }

    /**
     * Mantido por compatibilidade: devolve apenas os números alvo.
     */
    fun resolveSmsTargets(phones: List<Phone>, encrypt: Boolean): List<String> =
        resolveSmsDispatchTargets(phones, encrypt).map { it.number }
}

enum class RouteSelectionState {
    NONE,
    PLAIN,
    ENCRYPTED;

    fun next(): RouteSelectionState = when (this) {
        NONE -> PLAIN
        PLAIN -> ENCRYPTED
        ENCRYPTED -> NONE
    }
}

enum class DeliveryStatus(val label: String) {
    PENDING("Pendente"),
    SENT("Enviado"),
    DELIVERED("Entregue"),
    FAILED("Falhou");

    companion object {
        fun fromName(name: String?): DeliveryStatus? =
            entries.firstOrNull { it.name == name }
    }
}

data class Message(
    val id: String,
    val clientId: Int,
    val text: String,
    val sentByOperator: Boolean,
    val timestamp: Long,
    val route: Route,
    val delivered: Boolean,
    val retryOfMessageId: String? = null,
    val batchId: String? = null,
    val disciplines: List<String> = emptyList(),
    val institutions: List<String> = emptyList(),
    val deliveryStatus: DeliveryStatus? = null
) {
    fun resolvedDeliveryStatus(): DeliveryStatus =
        deliveryStatus ?: if (delivered) DeliveryStatus.DELIVERED else DeliveryStatus.PENDING
}

data class SentMessageBatch(
    val id: String,
    val messages: List<Message>,
    val timestamp: Long,
    val institutions: List<String>,
    val disciplines: List<String>,
    val routes: List<Route>,
    val deliveredCount: Int,
    val totalCount: Int,
    val deliveryPercent: Int
)

object SentMessageBatchHelper {
    fun groupMessages(
        messages: List<Message>,
        clientsById: Map<Int, Client>
    ): List<SentMessageBatch> {
        if (messages.isEmpty()) return emptyList()
        val grouped = messages.groupBy { msg ->
            val instKey = msg.institutions
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
                .joinToString("|")
            val discKey = msg.disciplines
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
                .joinToString("|")
            val batchId = msg.batchId?.takeIf { it.isNotBlank() }
            if (batchId != null) {
                "$batchId::$instKey::$discKey"
            } else {
                val minuteBucket = msg.timestamp / 60_000L
                "single_${msg.id}::$instKey::$discKey::$minuteBucket"
            }
        }
        return grouped.map { (groupKey, items) ->
            val sortedItems = items.sortedByDescending { it.timestamp }
            val insts = sortedItems.flatMap { msg ->
                msg.institutions
            }.map { it.trim() }.filter { it.isNotBlank() }.distinct()

            val discs = sortedItems.flatMap { msg ->
                msg.disciplines
            }.map { it.trim() }.filter { it.isNotBlank() }.distinct()

            val routes = sortedItems.map { it.route }.distinct()
            val total = sortedItems.size
            val delivered = sortedItems.count { it.delivered }
            val percent = if (total == 0) 0 else ((delivered * 100.0) / total).toInt()

            SentMessageBatch(
                id = groupKey,
                messages = sortedItems,
                timestamp = sortedItems.maxOf { it.timestamp },
                institutions = insts,
                disciplines = discs,
                routes = routes,
                deliveredCount = delivered,
                totalCount = total,
                deliveryPercent = percent
            )
        }.sortedByDescending { it.timestamp }
    }
}

data class ScheduledMessage(
    val id: String,
    val clientIds: List<Int>,
    val text: String,
    val scheduledTimestamp: Long,
    val institutions: List<String>,
    val discipline: String,
    val status: String = "PENDING",
    val routes: List<Route> = listOf(Route.SIM),
    val encrypted: Boolean = false
)

data class PendingReg(
    val id: Int,
    val name: String,
    val phone: String,
    val discipline: String,
    val received: String
)

data class MessageDraft(
    val id: String,
    val institutions: Map<String, Boolean>,
    val disciplines: Map<String, Boolean>,
    val clientSelection: Map<Int, Boolean>,
    val messageText: String,
    val messageTextSecond: String,
    val dateTime: String,
    val timestamp: Long
) {
    fun isIdenticalTo(other: MessageDraft): Boolean {
        return this.institutions == other.institutions &&
               this.disciplines == other.disciplines &&
               this.messageText == other.messageText &&
               this.messageTextSecond == other.messageTextSecond &&
               this.dateTime == other.dateTime &&
               this.clientSelection == other.clientSelection
    }
}

data class SimInfo(
    val subscriptionId: Int,
    val displayName: String,
    val carrierName: String,
    val slotIndex: Int
)

data class OperatorUser(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val isSuperOperator: Boolean = false,
    val authorized: Boolean = false,
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

object OperatorPhoneValidator {
    private val mozLocalRegex = Regex("^8[2-7]\\d{7}$")

    fun normalizeMozambique(raw: String): String? {
        val cleaned = raw.trim()
            .replace(" ", "")
            .replace("-", "")
            .replace("(", "")
            .replace(")", "")
        if (cleaned.isEmpty()) return null
        val local = when {
            cleaned.startsWith("+258") -> cleaned.removePrefix("+258")
            cleaned.startsWith("00258") -> cleaned.removePrefix("00258")
            cleaned.startsWith("258") && cleaned.length == 12 -> cleaned.removePrefix("258")
            else -> cleaned
        }
        return if (mozLocalRegex.matches(local)) "+258$local" else null
    }

    fun isValidMozambique(raw: String): Boolean = normalizeMozambique(raw) != null
}

object OperatorEmailValidator {
    private val emailRegex = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")

    fun normalize(raw: String): String? {
        val cleaned = raw.trim()
        return if (cleaned.isNotEmpty() && emailRegex.matches(cleaned)) cleaned else null
    }

    fun isValid(raw: String): Boolean = normalize(raw) != null
}

data class ResendMessageRequest(
    val originalMessageId: String,
    val clientId: Int,
    val text: String,
    val routes: List<Route>,
    val targetPhones: List<String> = emptyList(),
    val sendToAllPhones: Boolean = true,
    val encrypt: Boolean = false
)

object GenderValues {
    const val UNSET = ""
    const val FEMALE = "FEMALE"
    const val MALE = "MALE"

    fun isValid(value: String?): Boolean = value == FEMALE || value == MALE

    fun label(value: String?): String = when (value) {
        FEMALE -> "Feminino"
        MALE -> "Masculino"
        else -> "Não definido"
    }
}

data class Player(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phone: String = "",
    val gender: String = "",
    val phone2: String = ""
) {
    fun allPhones(): List<String> = listOf(phone, phone2)
        .map { it.trim() }
        .filter { it.isNotBlank() }

    fun formattedPhones(): String = allPhones().joinToString(" • ")
}

object PlayerAssignmentHelper {
    const val MIN_GAP_MINUTES_EXCLUSIVE = 180L

    private val scheduleFormatters = listOf(
        java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"),
        java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"),
        java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    )

    fun isGenderCompatible(clientGender: String?, playerGender: String?): Boolean =
        GenderValues.isValid(clientGender) && clientGender == playerGender

    private fun normalizeSchedule(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    internal fun parseScheduleDateTime(raw: String): java.time.LocalDateTime? {
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        for (fmt in scheduleFormatters) {
            try {
                return java.time.LocalDateTime.parse(cleaned, fmt)
            } catch (_: Exception) {
            }
        }
        return null
    }

    internal fun schedulesConflict(scheduleA: String, scheduleB: String): Boolean {
        val dtA = parseScheduleDateTime(scheduleA)
        val dtB = parseScheduleDateTime(scheduleB)
        if (dtA != null && dtB != null) {
            if (dtA.toLocalDate() != dtB.toLocalDate()) return false
            val diffMinutes = kotlin.math.abs(java.time.Duration.between(dtA, dtB).toMinutes())
            return diffMinutes <= MIN_GAP_MINUTES_EXCLUSIVE
        }
        return normalizeSchedule(scheduleA) == normalizeSchedule(scheduleB)
    }

    fun collectClientSchedules(
        client: Client,
        institutionCourses: Map<String, List<String>>,
        disciplineSchedules: Map<String, String>
    ): Set<String> {
        val result = mutableSetOf<String>()
        for (inst in client.institutions) {
            val courses = client.coursesForInstitution(inst, institutionCourses)
            if (courses.isEmpty()) {
                for (disc in client.disciplines) {
                    val raw = disciplineSchedules["$inst::$disc"] ?: disciplineSchedules[disc] ?: ""
                    val norm = normalizeSchedule(raw)
                    if (norm.isNotEmpty()) result.add(norm)
                }
            } else {
                for (course in courses) {
                    for (disc in client.disciplines) {
                        val raw = disciplineSchedules["$inst::$course::$disc"]
                            ?: disciplineSchedules["$inst::$disc"]
                            ?: disciplineSchedules[disc]
                            ?: ""
                        val norm = normalizeSchedule(raw)
                        if (norm.isNotEmpty()) result.add(norm)
                    }
                }
            }
        }
        return result
    }

    /**
     * Devolve o primeiro cliente ativo que já tenha [playerId] atribuído e um horário
     * de exame no mesmo dia com diferença ≤ 3 horas (180 min) em relação a [targetClient],
     * ou `null` se não houver conflito.
     */
    fun findScheduleConflict(
        targetClient: Client,
        playerId: String,
        allClients: List<Client>,
        institutionCourses: Map<String, List<String>>,
        disciplineSchedules: Map<String, String>
    ): Pair<Client, String>? {
        val targetSchedules = collectClientSchedules(targetClient, institutionCourses, disciplineSchedules)
        if (targetSchedules.isEmpty()) return null
        for (other in allClients) {
            if (other.id == targetClient.id || !other.active || other.playerId != playerId) continue
            val otherSchedules = collectClientSchedules(other, institutionCourses, disciplineSchedules)
            for (t in targetSchedules) {
                for (o in otherSchedules) {
                    if (schedulesConflict(t, o)) {
                        return other to o
                    }
                }
            }
        }
        return null
    }
}

object FinancialYearHelper {
    fun closestEpochYear(clients: List<Client>, today: LocalDate = LocalDate.now()): Int? {
        if (clients.isEmpty()) return null
        val nextUpcoming = clients
            .map { it.examDate }
            .filter { !it.isBefore(today) }
            .minOrNull()
        return nextUpcoming?.year ?: clients.maxOfOrNull { it.examDate.year }
    }

    fun effectiveSelectedYears(
        savedYears: Set<Int>,
        availableYears: Set<Int>,
        defaultYear: Int?
    ): Set<Int> {
        if (availableYears.isEmpty()) return emptySet()
        val valid = savedYears.intersect(availableYears)
        if (valid.isNotEmpty()) return valid
        return if (defaultYear != null && defaultYear in availableYears) {
            setOf(defaultYear)
        } else {
            setOf(availableYears.max())
        }
    }

    fun formatYearTag(selectedYears: Set<Int>, availableYears: Set<Int>): String {
        if (availableYears.isEmpty() || selectedYears.isEmpty()) return ""
        return if (availableYears.size > 1 && selectedYears.size == availableYears.size) {
            " (Total Geral)"
        } else {
            " (${selectedYears.sorted().joinToString(", ")})"
        }
    }
}

object MessageSearchHelper {
    private val combiningMarksRegex = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun normalize(input: String): String {
        if (input.isEmpty()) return ""
        val decomposed = java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFD)
        return combiningMarksRegex.replace(decomposed, "").lowercase(Locale.getDefault())
    }

    private fun routeLabel(route: Route): String = when (route) {
        Route.SIM -> "SIM"
        Route.APP_DIRETO -> "App"
        Route.DIRECT_ENCRYPTED -> "App Encriptada"
        Route.TWILIO -> "Gateway Twilio"
        else -> route.name
    }

    fun matchesMessage(
        query: String,
        msg: Message,
        client: Client?,
        formattedDate: String
    ): Boolean {
        val q = normalize(query.trim())
        if (q.isEmpty()) return true
        if (normalize(msg.text).contains(q)) return true
        if (client != null && normalize(client.name).contains(q)) return true
        if (msg.disciplines.any { normalize(it).contains(q) }) return true
        if (client != null && client.disciplines.any { normalize(it).contains(q) }) return true
        if (msg.institutions.any { normalize(it).contains(q) }) return true
        if (client != null && client.institutions.any { normalize(it).contains(q) }) return true
        if (normalize(formattedDate).contains(q)) return true
        if (normalize(routeLabel(msg.route)).contains(q) || normalize(msg.route.name).contains(q)) return true
        return false
    }

    fun matchesDraft(query: String, draft: MessageDraft): Boolean {
        val q = normalize(query.trim())
        if (q.isEmpty()) return true
        if (normalize(draft.messageText).contains(q)) return true
        if (normalize(draft.messageTextSecond).contains(q)) return true
        if (draft.institutions.filterValues { it }.keys.any { normalize(it).contains(q) }) return true
        if (draft.disciplines.filterValues { it }.keys.any { normalize(it).contains(q) }) return true
        if (normalize(draft.dateTime).contains(q)) return true
        return false
    }

    fun matchesScheduled(
        query: String,
        sched: ScheduledMessage,
        clientsById: Map<Int, Client>,
        formattedDate: String
    ): Boolean {
        val q = normalize(query.trim())
        if (q.isEmpty()) return true
        if (normalize(sched.text).contains(q)) return true
        if (normalize(sched.discipline).contains(q)) return true
        if (sched.institutions.any { normalize(it).contains(q) }) return true
        if (normalize(formattedDate).contains(q)) return true
        if (sched.routes.any { normalize(routeLabel(it)).contains(q) || normalize(it.name).contains(q) }) return true
        if (sched.clientIds.any { cid -> clientsById[cid]?.name?.let { normalize(it).contains(q) } == true }) return true
        return false
    }
}

data class ProfileAdditionPayload(
    val email: String? = null,
    val gender: String? = null,
    val phones: List<Phone> = emptyList(),
    val institutions: List<String> = emptyList(),
    val courses: List<String> = emptyList(),
    val courseKeys: List<String> = emptyList(),
    val disciplines: List<String> = emptyList(),
    val allowUpdateExisting: Boolean = false,
    val allowAddNew: Boolean = true
)

data class ProfileUpdateRequest(
    val id: String,
    val source: String, // "CHANNEL" | "INTAKE"
    val channelId: String? = null,
    val intakeId: String? = null,
    val clientId: Int? = null,
    val status: String = "PENDING", // "PENDING" | "APPROVED" | "REJECTED"
    val createdAtMs: Long = 0L,
    val reviewedAtMs: Long? = null,
    val reviewNote: String? = null,
    val payload: ProfileAdditionPayload? = null
)

data class PendingIntakeInvite(
    val intakeId: String,
    val targetClientId: Int?,
    val opSecret: String,
    val opPub: String,
    val expiresMs: Long,
    val code: String
)

private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")

fun isValidOptionalEmail(email: String?): Boolean {
    val clean = email?.trim().orEmpty()
    return clean.isEmpty() || (clean.length <= 160 && EMAIL_REGEX.matches(clean))
}

/**
 * Validates and sanitizes a client-submitted profile addition payload (allowlist only).
 * Returns null if the email is invalid or if there are no valid additions at all.
 */
fun validateProfileAdditionPayload(raw: ProfileAdditionPayload): ProfileAdditionPayload? {
    val cleanEmail = raw.email?.trim()?.takeIf { it.isNotEmpty() }
    if (cleanEmail != null && !isValidOptionalEmail(cleanEmail)) return null
    val cleanGender = raw.gender?.trim()?.takeIf { GenderValues.isValid(it) }

    val cleanPhones = raw.phones
        .map { Phone(number = it.number.trim(), encrypted = false) }
        .filter { it.number.replace(Regex("[^0-9+]"), "").length >= 6 && it.number.length <= 30 }
        .distinctBy { it.number.replace(Regex("\\s+"), "") }
        .take(5)

    val cleanInsts = raw.institutions
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.length <= 120 }
        .distinct()
        .take(10)

    val cleanCourses = raw.courses
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.length <= 120 }
        .distinct()
        .take(10)

    val cleanCourseKeys = raw.courseKeys
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.contains("::") && it.length <= 240 }
        .distinct()
        .take(10)

    val cleanDiscs = raw.disciplines
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.length <= 120 }
        .distinct()
        .take(30)

    val hasAny = cleanEmail != null ||
        cleanGender != null ||
        cleanPhones.isNotEmpty() ||
        cleanInsts.isNotEmpty() ||
        cleanCourses.isNotEmpty() ||
        cleanCourseKeys.isNotEmpty() ||
        cleanDiscs.isNotEmpty()

    if (!hasAny && !raw.allowUpdateExisting) return null

    return ProfileAdditionPayload(
        email = cleanEmail,
        gender = cleanGender,
        phones = cleanPhones,
        institutions = cleanInsts,
        courses = cleanCourses,
        courseKeys = cleanCourseKeys,
        disciplines = cleanDiscs,
        allowUpdateExisting = raw.allowUpdateExisting,
        allowAddNew = raw.allowAddNew
    )
}

/**
 * Strictly add-only merge: never removes or overwrites existing phones, institutions,
 * courses, courseKeys, disciplines, or any financial/administrative fields.
 */
fun applyProfileAdditions(client: Client, addition: ProfileAdditionPayload): Client {
    val clean = validateProfileAdditionPayload(addition) ?: return client

    val mergedEmail = if (!clean.email.isNullOrBlank()) clean.email else client.email
    val mergedGender = if (GenderValues.isValid(clean.gender)) clean.gender!! else client.gender

    val existingPhoneKeys = client.phones.map { it.number.replace(Regex("\\s+"), "") }.toSet()
    val newPhones = clean.phones.filter { it.number.replace(Regex("\\s+"), "") !in existingPhoneKeys }

    return client.copy(
        email = mergedEmail,
        gender = mergedGender,
        phones = client.phones + newPhones,
        institutions = (client.institutions + clean.institutions).distinct(),
        courses = (client.courses + clean.courses).distinct(),
        courseKeys = (client.courseKeys + clean.courseKeys).distinct(),
        disciplines = (client.disciplines + clean.disciplines).distinct()
    )
}

/**
 * Applies a client-proposed profile change respecting the chosen mode flags:
 * - allowUpdateExisting=false, allowAddNew=true  -> strictly add-only
 * - allowUpdateExisting=true,  allowAddNew=false -> only edit/remove existing items
 * - allowUpdateExisting=true,  allowAddNew=true  -> edit, remove, and add items
 * Financial and administrative fields are NEVER touched.
 */
fun applyProfileChange(client: Client, raw: ProfileAdditionPayload): Client {
    val clean = validateProfileAdditionPayload(raw) ?: return client
    if (!clean.allowUpdateExisting && clean.allowAddNew) {
        return applyProfileAdditions(client, clean)
    }
    if (!clean.allowUpdateExisting && !clean.allowAddNew) {
        return client
    }

    val existingPhoneMap = client.phones.associateBy { it.number.replace(Regex("\\s+"), "") }
    val updatedEmail = clean.email.orEmpty()
    val updatedGender = if (GenderValues.isValid(clean.gender)) clean.gender!! else client.gender

    if (clean.allowAddNew) {
        val mergedPhones = clean.phones.map { p ->
            existingPhoneMap[p.number.replace(Regex("\\s+"), "")] ?: p
        }
        return client.copy(
            email = updatedEmail,
            gender = updatedGender,
            phones = mergedPhones,
            institutions = clean.institutions,
            courses = clean.courses,
            courseKeys = clean.courseKeys,
            disciplines = clean.disciplines
        )
    } else {
        // Edit/remove existing only (cannot add items not already on client)
        val filteredPhones = clean.phones
            .mapNotNull { p -> existingPhoneMap[p.number.replace(Regex("\\s+"), "")] }
        return client.copy(
            email = if (client.email.isNotBlank() || updatedEmail.isEmpty()) updatedEmail else client.email,
            gender = updatedGender,
            phones = filteredPhones,
            institutions = clean.institutions.filter { it in client.institutions },
            courses = clean.courses.filter { it in client.courses },
            courseKeys = clean.courseKeys.filter { it in client.courseKeys },
            disciplines = clean.disciplines.filter { it in client.disciplines }
        )
    }
}
