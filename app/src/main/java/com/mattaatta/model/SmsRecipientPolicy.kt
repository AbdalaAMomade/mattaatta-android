package com.mattaatta.model

data class ResolvedSmsTarget(
    val phoneNumber: String,
    val encrypt: Boolean
)

/**
 * Regras de segurança e roteamento para envio de SMS / Gateway:
 * - Um número sem cadeado fechado (encrypted == false) NUNCA recebe mensagens encriptadas.
 * - Com cadeado fechado:
 *   - Se o cliente tiver número(s) com cadeado fechado, envia cifrado apenas para esse(s).
 *   - Se o cliente não tiver nenhum número com cadeado fechado, envia em texto simples.
 * - Sem cadeado fechado:
 *   - Envia em texto simples para todos os números do cliente.
 */
object SmsRecipientPolicy {
    fun resolveTargets(
        phones: List<Phone>,
        requestedEncrypt: Boolean,
        explicitTargetPhone: String? = null
    ): List<ResolvedSmsTarget> {
        val validPhones = phones.filter { it.number.isNotBlank() }
        val explicit = explicitTargetPhone?.trim()?.takeIf { it.isNotBlank() }
        if (explicit != null) {
            val matchingPhone = validPhones.firstOrNull { it.number == explicit }
            val allowEncrypt = requestedEncrypt && (matchingPhone?.encrypted == true)
            return listOf(ResolvedSmsTarget(explicit, allowEncrypt))
        }
        if (validPhones.isEmpty()) return emptyList()

        return if (requestedEncrypt) {
            val lockedPhones = validPhones.filter { it.encrypted }
            if (lockedPhones.isNotEmpty()) {
                lockedPhones.distinctBy { it.number }.map {
                    ResolvedSmsTarget(it.number, encrypt = true)
                }
            } else {
                validPhones.distinctBy { it.number }.map {
                    ResolvedSmsTarget(it.number, encrypt = false)
                }
            }
        } else {
            validPhones.distinctBy { it.number }.map {
                ResolvedSmsTarget(it.number, encrypt = false)
            }
        }
    }
}
