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
    val phoneReachable: Boolean,
    val earphoneConnected: Boolean,
    val linkJson: String?,
    val pendingInviteJson: String?,
    val paymentsJson: String?,
    val active: Boolean = true,
    val email: String = "",
    val courseAmountsJson: String = "{}",
    val playerId: String? = null,
    val gender: String = ""
) {
    fun toDomain(): Client {
        val gson = Gson()
        val phonesType = object : TypeToken<List<Phone>>() {}.type
        val listType = object : TypeToken<List<String>>() {}.type
        val paymentsType = object : TypeToken<List<PaymentInstallment>>() {}.type
        val amountsMapType = object : TypeToken<Map<String, Double>>() {}.type
        val phonesList: List<Phone> = try { gson.fromJson(phonesJson, phonesType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val instList: List<String> = try { gson.fromJson(institutionsJson, listType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val coursesList: List<String> = try { gson.fromJson(coursesJson, listType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val courseKeysList: List<String> = try { gson.fromJson(courseKeysJson, listType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val discList: List<String> = try { gson.fromJson(disciplinesJson, listType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val paymentsList: List<PaymentInstallment> = try { gson.fromJson(paymentsJson, paymentsType) ?: emptyList() } catch (e: Exception) { emptyList() }
        val courseAmountsMap: Map<String, Double> = try { gson.fromJson(courseAmountsJson, amountsMapType) ?: emptyMap() } catch (e: Exception) { emptyMap() }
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
            phoneReachable = phoneReachable,
            earphoneConnected = earphoneConnected,
            payments = paymentsList,
            link = linkObj,
            pendingInvite = inviteObj,
            active = active,
            email = email,
            courseAmounts = courseAmountsMap,
            playerId = playerId,
            gender = gender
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
                phoneReachable = client.phoneReachable,
                earphoneConnected = client.earphoneConnected,
                linkJson = client.link?.let { gson.toJson(it) },
                pendingInviteJson = client.pendingInvite?.let { gson.toJson(it) },
                paymentsJson = gson.toJson(client.payments),
                active = client.active,
                email = client.email,
                courseAmountsJson = gson.toJson(client.courseAmounts),
                playerId = client.playerId,
                gender = client.gender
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
    val retryOfMessageId: String? = null,
    val batchId: String? = null,
    val disciplinesJson: String = "[]",
    val institutionsJson: String = "[]",
    val deliveryStatus: String? = null
) {
    fun toDomain(): Message {
        val gson = Gson()
        val listType = object : TypeToken<List<String>>() {}.type
        val r = try { Route.valueOf(route) } catch (e: Exception) { Route.APP_DIRETO }
        val discs: List<String> = try { gson.fromJson(disciplinesJson, listType) ?: emptyList() } catch (_: Exception) { emptyList() }
        val insts: List<String> = try { gson.fromJson(institutionsJson, listType) ?: emptyList() } catch (_: Exception) { emptyList() }
        return Message(
            id = id,
            clientId = clientId,
            text = text,
            sentByOperator = sentByOperator,
            timestamp = timestamp,
            route = r,
            delivered = delivered,
            retryOfMessageId = retryOfMessageId,
            batchId = batchId,
            disciplines = discs,
            institutions = insts,
            deliveryStatus = com.mattaatta.model.DeliveryStatus.fromName(deliveryStatus)
        )
    }

    companion object {
        fun fromDomain(msg: Message): MessageEntity {
            val gson = Gson()
            return MessageEntity(
                id = msg.id,
                clientId = msg.clientId,
                text = msg.text,
                sentByOperator = msg.sentByOperator,
                timestamp = msg.timestamp,
                route = msg.route.name,
                delivered = msg.delivered,
                retryOfMessageId = msg.retryOfMessageId,
                batchId = msg.batchId,
                disciplinesJson = gson.toJson(msg.disciplines),
                institutionsJson = gson.toJson(msg.institutions),
                deliveryStatus = msg.resolvedDeliveryStatus().name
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

    @Query("SELECT * FROM messages WHERE id = :msgId LIMIT 1")
    suspend fun getMessageById(msgId: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<MessageEntity>)

    @Query("DELETE FROM messages WHERE id = :msgId")
    suspend fun deleteMessage(msgId: String)

    @Query("DELETE FROM messages WHERE id IN (:msgIds)")
    suspend fun deleteMessages(msgIds: List<String>)
}

@Database(entities = [ClientEntity::class, MessageEntity::class], version = 15, exportSchema = false)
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

        private val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN batchId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN disciplinesJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE messages ADD COLUMN institutionsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        private val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS clients_new (
                        id INTEGER NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        phonesJson TEXT NOT NULL,
                        institutionsJson TEXT NOT NULL,
                        coursesJson TEXT NOT NULL,
                        courseKeysJson TEXT NOT NULL DEFAULT '[]',
                        disciplinesJson TEXT NOT NULL,
                        year TEXT NOT NULL,
                        examDateStr TEXT NOT NULL,
                        amountDue REAL NOT NULL,
                        amountPaid REAL NOT NULL,
                        results TEXT NOT NULL,
                        phoneReachable INTEGER NOT NULL,
                        earphoneConnected INTEGER NOT NULL,
                        linkJson TEXT,
                        pendingInviteJson TEXT,
                        paymentsJson TEXT,
                        active INTEGER NOT NULL DEFAULT 1,
                        email TEXT NOT NULL DEFAULT ''
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO clients_new (
                        id, name, phonesJson, institutionsJson, coursesJson, courseKeysJson,
                        disciplinesJson, year, examDateStr, amountDue, amountPaid, results,
                        phoneReachable, earphoneConnected, linkJson, pendingInviteJson,
                        paymentsJson, active, email
                    )
                    SELECT
                        id, name, phonesJson, institutionsJson, coursesJson, courseKeysJson,
                        disciplinesJson, year, examDateStr, amountDue, amountPaid, results,
                        phoneReachable, earphoneConnected, linkJson, pendingInviteJson,
                        paymentsJson, active, email
                    FROM clients
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE clients")
                db.execSQL("ALTER TABLE clients_new RENAME TO clients")
            }
        }

        private val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE clients ADD COLUMN courseAmountsJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        private val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE clients ADD COLUMN playerId TEXT DEFAULT NULL")
            }
        }

        private val MIGRATION_13_14 = object : androidx.room.migration.Migration(13, 14) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE clients ADD COLUMN gender TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_14_15 = object : androidx.room.migration.Migration(14, 15) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN deliveryStatus TEXT DEFAULT NULL")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "mattaatta_database"
                )
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
