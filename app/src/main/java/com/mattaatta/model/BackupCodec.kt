package com.mattaatta.model

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializer
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializer
import java.time.LocalDate

data class BackupPayload(
    val version: Int = 2,
    val timestamp: Long = System.currentTimeMillis(),
    val clients: List<Client> = emptyList(),
    val messages: List<Message> = emptyList(),
    val schedules: Map<String, String> = emptyMap(),
    val institutions: List<String> = emptyList(),
    val disciplines: List<String> = emptyList(),
    val institutionCourses: Map<String, List<String>> = emptyMap(),
    val institutionCourseDisciplines: Map<String, List<String>> = emptyMap()
)

object BackupCodec {
    fun createGson(pretty: Boolean = false): Gson {
        val builder = GsonBuilder()
            .registerTypeAdapter(
                LocalDate::class.java,
                JsonSerializer<LocalDate> { src, _, _ -> JsonPrimitive(src?.toString() ?: "") }
            )
            .registerTypeAdapter(
                LocalDate::class.java,
                JsonDeserializer { json, _, _ ->
                    val raw = json?.asString
                    if (raw.isNullOrBlank()) LocalDate.now() else LocalDate.parse(raw)
                }
            )
        if (pretty) builder.setPrettyPrinting()
        return builder.create()
    }

    fun encode(payload: BackupPayload): String =
        createGson(pretty = true).toJson(payload)

    fun decode(json: String): BackupPayload? {
        return try {
            val parsed = createGson(pretty = false).fromJson(json, BackupPayload::class.java)
            if (parsed == null || (
                    parsed.clients.isEmpty() &&
                        parsed.messages.isEmpty() &&
                        parsed.schedules.isEmpty() &&
                        parsed.institutions.isEmpty() &&
                        parsed.institutionCourses.isEmpty()
                    )
            ) {
                null
            } else {
                parsed
            }
        } catch (_: Exception) {
            null
        }
    }
}
