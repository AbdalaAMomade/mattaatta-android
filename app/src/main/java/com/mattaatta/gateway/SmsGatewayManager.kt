package com.mattaatta.gateway

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class SmsGatewayProvider(val label: String) {
    TWILIO("Twilio"),
    VONAGE("Vonage"),
    MESSAGE_BIRD("MessageBird");

    companion object {
        fun fromName(name: String?): SmsGatewayProvider =
            entries.firstOrNull { it.name == name } ?: TWILIO
    }
}

data class SmsGatewayConfig(
    val activeProvider: SmsGatewayProvider = SmsGatewayProvider.TWILIO,
    val twilioAccountSid: String = "",
    val twilioAuthToken: String = "",
    val twilioFrom: String = "",
    val vonageApiKey: String = "",
    val vonageApiSecret: String = "",
    val vonageFrom: String = "",
    val messageBirdApiKey: String = "",
    val messageBirdOriginator: String = ""
) {
    fun isProviderConfigured(provider: SmsGatewayProvider): Boolean = when (provider) {
        SmsGatewayProvider.TWILIO ->
            twilioAccountSid.isNotBlank() && twilioAuthToken.isNotBlank() && twilioFrom.isNotBlank()
        SmsGatewayProvider.VONAGE ->
            vonageApiKey.isNotBlank() && vonageApiSecret.isNotBlank() && vonageFrom.isNotBlank()
        SmsGatewayProvider.MESSAGE_BIRD ->
            messageBirdApiKey.isNotBlank() && messageBirdOriginator.isNotBlank()
    }

    fun isActiveConfigured(): Boolean = isProviderConfigured(activeProvider)
}

data class SmsGatewayResult(
    val ok: Boolean,
    val detail: String
)

object SmsGatewayManager {
    private const val TAG = "SmsGatewayManager"
    private const val PREFS_NAME = "mattaatta_sms_gateways_secure"

    private const val KEY_ACTIVE = "active_provider"
    private const val KEY_TWILIO_SID = "twilio_account_sid"
    private const val KEY_TWILIO_TOKEN = "twilio_auth_token"
    private const val KEY_TWILIO_FROM = "twilio_from"
    private const val KEY_VONAGE_KEY = "vonage_api_key"
    private const val KEY_VONAGE_SECRET = "vonage_api_secret"
    private const val KEY_VONAGE_FROM = "vonage_from"
    private const val KEY_MB_KEY = "messagebird_api_key"
    private const val KEY_MB_ORIGINATOR = "messagebird_originator"

    private fun getSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context.applicationContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context.applicationContext,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences unavailable, falling back to private prefs", e)
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun load(context: Context): SmsGatewayConfig {
        val prefs = getSecurePrefs(context)
        return SmsGatewayConfig(
            activeProvider = SmsGatewayProvider.fromName(prefs.getString(KEY_ACTIVE, null)),
            twilioAccountSid = prefs.getString(KEY_TWILIO_SID, "") ?: "",
            twilioAuthToken = prefs.getString(KEY_TWILIO_TOKEN, "") ?: "",
            twilioFrom = prefs.getString(KEY_TWILIO_FROM, "") ?: "",
            vonageApiKey = prefs.getString(KEY_VONAGE_KEY, "") ?: "",
            vonageApiSecret = prefs.getString(KEY_VONAGE_SECRET, "") ?: "",
            vonageFrom = prefs.getString(KEY_VONAGE_FROM, "") ?: "",
            messageBirdApiKey = prefs.getString(KEY_MB_KEY, "") ?: "",
            messageBirdOriginator = prefs.getString(KEY_MB_ORIGINATOR, "") ?: ""
        )
    }

    fun save(context: Context, config: SmsGatewayConfig) {
        getSecurePrefs(context).edit()
            .putString(KEY_ACTIVE, config.activeProvider.name)
            .putString(KEY_TWILIO_SID, config.twilioAccountSid.trim())
            .putString(KEY_TWILIO_TOKEN, config.twilioAuthToken.trim())
            .putString(KEY_TWILIO_FROM, config.twilioFrom.trim())
            .putString(KEY_VONAGE_KEY, config.vonageApiKey.trim())
            .putString(KEY_VONAGE_SECRET, config.vonageApiSecret.trim())
            .putString(KEY_VONAGE_FROM, config.vonageFrom.trim())
            .putString(KEY_MB_KEY, config.messageBirdApiKey.trim())
            .putString(KEY_MB_ORIGINATOR, config.messageBirdOriginator.trim())
            .apply()
    }

    fun normalizePhoneNumber(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[\\s\\-()]"), "")
        return when {
            cleaned.startsWith("+") -> cleaned
            cleaned.startsWith("00") -> "+${cleaned.removePrefix("00")}"
            cleaned.matches(Regex("^8[2-7]\\d{7}$")) -> "+258$cleaned"
            else -> cleaned
        }
    }

    fun send(config: SmsGatewayConfig, toRaw: String, body: String): SmsGatewayResult {
        val provider = config.activeProvider
        if (!config.isProviderConfigured(provider)) {
            return SmsGatewayResult(
                ok = false,
                detail = "Gateway ${provider.label} não está configurado. Preencha as credenciais em Definições."
            )
        }
        val to = normalizePhoneNumber(toRaw)
        if (to.isBlank()) {
            return SmsGatewayResult(ok = false, detail = "Número de destino inválido.")
        }
        if (body.isBlank()) {
            return SmsGatewayResult(ok = false, detail = "Texto da mensagem vazio.")
        }
        return try {
            when (provider) {
                SmsGatewayProvider.TWILIO -> sendTwilio(config, to, body)
                SmsGatewayProvider.VONAGE -> sendVonage(config, to, body)
                SmsGatewayProvider.MESSAGE_BIRD -> sendMessageBird(config, to, body)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed sending via ${provider.label}", e)
            SmsGatewayResult(
                ok = false,
                detail = "Erro ao contactar Gateway ${provider.label}: ${e.localizedMessage ?: "falha de rede"}"
            )
        }
    }

    private fun sendTwilio(config: SmsGatewayConfig, to: String, body: String): SmsGatewayResult {
        val sid = config.twilioAccountSid.trim()
        val token = config.twilioAuthToken.trim()
        val from = config.twilioFrom.trim()
        val endpoint = URL("https://api.twilio.com/2010-04-01/Accounts/${encode(sid)}/Messages.json")
        val basicAuth = Base64.encodeToString("$sid:$token".toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)

        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Authorization", "Basic $basicAuth")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        val formBody = "To=${encode(to)}&From=${encode(from)}&Body=${encode(body)}"
        OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { it.write(formBody) }

        val code = conn.responseCode
        val respText = readBody(conn, code in 200..299)
        conn.disconnect()
        return if (code in 200..299) {
            SmsGatewayResult(true, "SMS enviado com sucesso via Gateway (Twilio).")
        } else {
            SmsGatewayResult(false, "Falha no Gateway Twilio (HTTP $code): ${respText.take(140)}")
        }
    }

    private fun sendVonage(config: SmsGatewayConfig, to: String, body: String): SmsGatewayResult {
        val endpoint = URL("https://rest.nexmo.com/sms/json")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        val payload = JSONObject().apply {
            put("api_key", config.vonageApiKey.trim())
            put("api_secret", config.vonageApiSecret.trim())
            put("from", config.vonageFrom.trim())
            put("to", to.removePrefix("+"))
            put("text", body)
        }.toString()
        OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { it.write(payload) }

        val code = conn.responseCode
        val respText = readBody(conn, code in 200..299)
        conn.disconnect()
        if (code !in 200..299) {
            return SmsGatewayResult(false, "Falha no Gateway Vonage (HTTP $code): ${respText.take(140)}")
        }
        return try {
            val firstMsg = JSONObject(respText).optJSONArray("messages")?.optJSONObject(0)
            val status = firstMsg?.optString("status") ?: ""
            if (status == "0") {
                SmsGatewayResult(true, "SMS enviado com sucesso via Gateway (Vonage).")
            } else {
                val err = firstMsg?.optString("error-text").orEmpty()
                SmsGatewayResult(false, "Falha no Gateway Vonage (status $status): ${err.ifBlank { respText.take(120) }}")
            }
        } catch (_: Exception) {
            SmsGatewayResult(false, "Resposta inesperada do Gateway Vonage.")
        }
    }

    private fun sendMessageBird(config: SmsGatewayConfig, to: String, body: String): SmsGatewayResult {
        val endpoint = URL("https://rest.messagebird.com/messages")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Authorization", "AccessKey ${config.messageBirdApiKey.trim()}")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        val payload = JSONObject().apply {
            put("originator", config.messageBirdOriginator.trim())
            put("recipients", JSONArray().put(to.removePrefix("+")))
            put("body", body)
        }.toString()
        OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { it.write(payload) }

        val code = conn.responseCode
        val respText = readBody(conn, code in 200..299)
        conn.disconnect()
        return if (code in 200..299) {
            SmsGatewayResult(true, "SMS enviado com sucesso via Gateway (MessageBird).")
        } else {
            SmsGatewayResult(false, "Falha no Gateway MessageBird (HTTP $code): ${respText.take(140)}")
        }
    }

    private fun readBody(conn: HttpURLConnection, isSuccess: Boolean): String = try {
        val stream = if (isSuccess) conn.inputStream else conn.errorStream
        stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: ""
    } catch (_: Exception) {
        ""
    }

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}
