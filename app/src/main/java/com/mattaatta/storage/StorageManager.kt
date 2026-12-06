package com.mattaatta.storage

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mattaatta.KeyStoreBridge
import com.mattaatta.model.Client
import com.mattaatta.model.Message
import java.io.File
import java.nio.charset.StandardCharsets

class StorageManager(context: Context) {
    private val clientsFile = File(context.filesDir, "clients.enc")
    private val messagesFile = File(context.filesDir, "messages.enc")
    private val gson = Gson()

    fun saveClients(clients: List<Client>) {
        try {
            val json = gson.toJson(clients)
            val encrypted = KeyStoreBridge.wrap(json.toByteArray(StandardCharsets.UTF_8))
            if (encrypted != null) {
                clientsFile.writeBytes(encrypted)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun loadClients(): List<Client> {
        try {
            if (!clientsFile.exists()) return emptyList()
            val encrypted = clientsFile.readBytes()
            val decrypted = KeyStoreBridge.unwrap(encrypted) ?: return emptyList()
            val json = String(decrypted, StandardCharsets.UTF_8)
            val type = object : TypeToken<List<Client>>() {}.type
            return gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            e.printStackTrace()
            return emptyList()
        }
    }

    fun saveMessages(messages: List<Message>) {
        try {
            val json = gson.toJson(messages)
            val encrypted = KeyStoreBridge.wrap(json.toByteArray(StandardCharsets.UTF_8))
            if (encrypted != null) {
                messagesFile.writeBytes(encrypted)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun loadMessages(): List<Message> {
        try {
            if (!messagesFile.exists()) return emptyList()
            val encrypted = messagesFile.readBytes()
            val decrypted = KeyStoreBridge.unwrap(encrypted) ?: return emptyList()
            val json = String(decrypted, StandardCharsets.UTF_8)
            val type = object : TypeToken<List<Message>>() {}.type
            return gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            e.printStackTrace()
            return emptyList()
        }
    }
}
