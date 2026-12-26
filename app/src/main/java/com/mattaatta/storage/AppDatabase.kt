package com.mattaatta.storage

import android.content.Context
import androidx.room.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mattaatta.model.Client
import com.mattaatta.model.ClientLink
import com.mattaatta.model.Message
import com.mattaatta.model.PaymentInstallment
import com.mattaatta.model.PendingInvite
import com.mattaatta.model.Phone
import com.mattaatta.model.Route
import java.time.LocalDate

@Entity(tableName = "clients")
data class ClientEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val phonesJson: String,
    val institutionsJson: String,
    val coursesJson: String,
    val courseKeysJson: String = "[]",
    val disciplinesJson: String,
    val year: String,
    val examDateStr: String,
    val amountDue: Double,
    val amountPaid: Double,
    val results: String,
    val playerHasCamera: Boolean,
    val phoneReachable: Boolean,
    val earphoneConnected: Boolean,
    val galleryConsent: Boolean,
    val linkJson: String?,
    val pendingInviteJson: String?,
    val paymentsJson: String?,
    val active: Boolean = true,
    val email: String = ""
) {
    fun toDomain(): Client {
        val gson = Gson()
        val phonesType = object : TypeToken<List<Phone>>() {}.type
        val listType = object : TypeToken<List<String>>() {}.type
        val paymentsType = object : TypeToken<List<PaymentInstallment>>() {}.type
        val phonesList: List<Phone> = try { gson.fromJson(phonesJson, phonesType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val instList: List<String> = try { gson.fromJson(institutionsJson, listType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val coursesList: List<String> = try { gson.fromJson(coursesJson, listType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val courseKeysList: List<String> = try { gson.fromJson(courseKeysJson, listType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val discList: List<String> = try { gson.fromJson(disciplinesJson, listType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val paymentsList: List<PaymentInstallment> = try { gson.fromJson(paymentsJson, paymentsType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val linkObj = linkJson?.let { try { gson.fromJson(it, ClientLink::class.java) } catch (e: Exception) { null } }
        val inviteObj = pendingInviteJson?.let { try { gson.fromJson(it, PendingInvite::class.java) } catch (e: Exception) { null } }
        val date = try { LocalDate.parse(examDateStr) } catch (e: Exception) { LocalDate.now() }

        return Client(
            id = id,
            name = name,
            phones = phonesList,
            institutions = instList,
            courses = coursesList,
            courseKeys = courseKeysList,
            disciplines = discList,
            year = year,
            examDate = date,
            amountDue = amountDue,
            amountPaid = amountPaid,
            results = results,
            playerHasCamera = playerHasCamera,
            phoneReachable = phoneReachable,
            earphoneConnected = earphoneConnected,
            galleryConsent = galleryConsent,
            payments = paymentsList,
            link = linkObj,
            pendingInvite = inviteObj,
            active = active,
            email = email
        )
    }

    companion object {
        fun fromDomain(client: Client): ClientEntity {
            val gson = Gson()
            return ClientEntity(
                id = client.id,
                name = client.name,
                phonesJson = gson.toJson(client.phones),
                institutionsJson = gson.toJson(client.institutions),
                coursesJson = gson.toJson(client.courses),
                courseKeysJson = gson.toJson(client.courseKeys),
                disciplinesJson = gson.toJson(client.disciplines),
                year = client.year,
                examDateStr = client.examDate.toString(),
                amountDue = client.amountDue,
                amountPaid = client.amountPaid,
                results = client.results,
                playerHasCamera = client.playerHasCamera,
                phoneReachable = client.phoneReachable,
                earphoneConnected = client.earphoneConnected,
                galleryConsent = client.galleryConsent,
                linkJson = client.link?.let { gson.toJson(it) },
                pendingInviteJson = client.pendingInvite?.let { gson.toJson(it) },
                paymentsJson = gson.toJson(client.payments),
                active = client.active,
                email = client.email
            )
        }
    }
}

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val clientId: Int,
    val text: String,
    val sentByOperator: Boolean,
    val timestamp: Long,
    val route: String,
    val delivered: Boolean,
    val retryOfMessageId: String? = null
) {
    fun toDomain(): Message {
        val r = try { Route.valueOf(route) } catch (e: Exception) { Route.APP_DIRETO }
        return Message(
            id = id,
            clientId = clientId,
            text = text,
            sentByOperator = sentByOperator,
            timestamp = timestamp,
            route = r,
            delivered = delivered,
            retryOfMessageId = retryOfMessageId
        )
    }

    companion object {
        fun fromDomain(msg: Message): MessageEntity {
            return MessageEntity(
                id = msg.id,
                clientId = msg.clientId,
                text = msg.text,
                sentByOperator = msg.sentByOperator,
                timestamp = msg.timestamp,
                route = msg.route.name,
                delivered = msg.delivered,
                retryOfMessageId = msg.retryOfMessageId
            )
        }
    }
}

@Dao
interface ClientDao {
    @Query("SELECT * FROM clients")
    suspend fun getAllClients(): List<ClientEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClient(client: ClientEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(clients: List<ClientEntity>)

    @Query("DELETE FROM clients WHERE id = :clientId")
    suspend fun deleteClient(clientId: Int)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages ORDER BY timestamp ASC")
    suspend fun getAllMessages(): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<MessageEntity>)

    @Query("DELETE FROM messages WHERE id = :msgId")
    suspend fun deleteMessage(msgId: String)

    @Query("DELETE FROM messages WHERE id IN (:msgIds)")
    suspend fun deleteMessages(msgIds: List<String>)
}

@Database(entities = [ClientEntity::class, MessageEntity::class], version = 9, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun clientDao(): ClientDao
    abstract fun messageDao(): MessageDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE clients ADD COLUMN courseKeysJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        private val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN retryOfMessageId TEXT DEFAULT NULL")
            }
        }

        private val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE clients ADD COLUMN active INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE clients ADD COLUMN email TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "mattaatta_database"
                )
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
