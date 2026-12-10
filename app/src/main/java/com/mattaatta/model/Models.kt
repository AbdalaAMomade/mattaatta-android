package com.mattaatta.model

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

fun formatCurrency(amount: Double, masked: Boolean = false): String {
    if (masked) return "*** MT"
    val formatter = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale("pt", "PT")).apply {
        groupingSeparator = ' '
        decimalSeparator = ','
    })
    return "${formatter.format(amount)} MT"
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
    val payments: List<PaymentInstallment> = emptyList(),
    val link: ClientLink? = null,
    val pendingInvite: PendingInvite? = null
) {
    val totalPaid: Double get() = if (payments.isNotEmpty()) payments.sumOf { it.amount } else amountPaid
    fun anyEncrypted(): Boolean = phones.any { it.encrypted }
    fun outstanding(): Double = maxOf(0.0, amountDue - totalPaid)
    fun isPaid(): Boolean = outstanding() <= 0.001
    fun daysUntilExam(): Long = ChronoUnit.DAYS.between(LocalDate.now(), examDate)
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
    val delivered: Boolean
)

data class ScheduledMessage(
    val id: String,
    val clientIds: List<Int>,
    val text: String,
    val scheduledTimestamp: Long,
    val institutions: List<String>,
    val discipline: String,
    val status: String = "PENDING",
    val routes: List<Route> = listOf(Route.SIM)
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
    val email: String = "",
    val isSuperOperator: Boolean = false,
    val authorized: Boolean = false,
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
