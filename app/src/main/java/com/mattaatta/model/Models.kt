package com.mattaatta.model

import java.security.SecureRandom
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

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
    val comment: String = ""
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
    val playerHasCamera: Boolean,
    val phoneReachable: Boolean,
    val earphoneConnected: Boolean,
    val galleryConsent: Boolean,
    val courses: List<String> = emptyList(),
    val courseKeys: List<String> = emptyList(),
    val payments: List<PaymentInstallment> = emptyList(),
    val link: ClientLink? = null,
    val pendingInvite: PendingInvite? = null,
    val blocked: Boolean = false,
    val pairingSmsCode: String = "",
    val active: Boolean = true,
    val email: String = ""
) {
    val totalPaid: Double get() = maxOf(0.0, if (payments.isNotEmpty()) payments.sumOf { it.amount } else amountPaid)
    fun anyEncrypted(): Boolean = phones.any { it.encrypted }
    fun outstanding(): Double = maxOf(0.0, amountDue - totalPaid)
    fun isPaid(): Boolean = outstanding() <= 0.001
    fun daysUntilExam(): Long = ChronoUnit.DAYS.between(LocalDate.now(), examDate)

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

data class Message(
    val id: String,
    val clientId: Int,
    val text: String,
    val sentByOperator: Boolean,
    val timestamp: Long,
    val route: Route,
    val delivered: Boolean,
    val retryOfMessageId: String? = null
)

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
    val isSuperOperator: Boolean = false,
    val authorized: Boolean = false,
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

data class ResendMessageRequest(
    val originalMessageId: String,
    val clientId: Int,
    val text: String,
    val routes: List<Route>,
    val targetPhones: List<String> = emptyList(),
    val sendToAllPhones: Boolean = true,
    val encrypt: Boolean = false
)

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

data class ProfileAdditionPayload(
    val email: String? = null,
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
        cleanPhones.isNotEmpty() ||
        cleanInsts.isNotEmpty() ||
        cleanCourses.isNotEmpty() ||
        cleanCourseKeys.isNotEmpty() ||
        cleanDiscs.isNotEmpty()

    if (!hasAny && !raw.allowUpdateExisting) return null

    return ProfileAdditionPayload(
        email = cleanEmail,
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

    val existingPhoneKeys = client.phones.map { it.number.replace(Regex("\\s+"), "") }.toSet()
    val newPhones = clean.phones.filter { it.number.replace(Regex("\\s+"), "") !in existingPhoneKeys }

    return client.copy(
        email = mergedEmail,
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

    if (clean.allowAddNew) {
        val mergedPhones = clean.phones.map { p ->
            existingPhoneMap[p.number.replace(Regex("\\s+"), "")] ?: p
        }
        return client.copy(
            email = updatedEmail,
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
            phones = filteredPhones,
            institutions = clean.institutions.filter { it in client.institutions },
            courses = clean.courses.filter { it in client.courses },
            courseKeys = clean.courseKeys.filter { it in client.courseKeys },
            disciplines = clean.disciplines.filter { it in client.disciplines }
        )
    }
}
