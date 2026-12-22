package com.nzm.wallet.dbs

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chains")
data class Chain(
    @PrimaryKey val chainId: Long,
    val name: String,
    val rpcUrl: String,
    val symbol: String,
    val decimals: Int = 18,
    val explorerUrl: String? = null,
    val isTestnet: Boolean = false
)

@Entity(tableName = "tokens", primaryKeys = ["chainId", "address"])
data class Token(
    val chainId: Long,
    val address: String, // EIP-55 checksummed
    val symbol: String,
    val name: String,
    val decimals: Int
)

@Dao
interface ChainDao {
    @Query("SELECT * FROM chains ORDER BY isTestnet, chainId")
    fun observeAll(): Flow<List<Chain>>

    @Query("SELECT * FROM chains WHERE chainId = :id")
    suspend fun get(id: Long): Chain?

    @Query("SELECT COUNT(*) FROM chains")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(chain: Chain)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(chains: List<Chain>)

    @Query("DELETE FROM chains WHERE chainId = :id")
    suspend fun delete(id: Long)
}

@Dao
interface TokenDao {
    @Query("SELECT * FROM tokens WHERE chainId = :chainId ORDER BY symbol")
    fun observe(chainId: Long): Flow<List<Token>>

    @Query("SELECT * FROM tokens")
    fun observeAll(): Flow<List<Token>>

    @Query("SELECT * FROM tokens WHERE chainId = :chainId AND address = :address")
    suspend fun get(chainId: Long, address: String): Token?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(token: Token)

    @Query("DELETE FROM tokens WHERE chainId = :chainId AND address = :address")
    suspend fun delete(chainId: Long, address: String)

    @Query("DELETE FROM tokens WHERE chainId = :chainId")
    suspend fun deleteAllFor(chainId: Long)
}

@Database(
    entities = [Chain::class, Token::class, Contact::class, TxRecord::class, WalletRow::class],
    version = 6, exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chainDao(): ChainDao
    abstract fun tokenDao(): TokenDao
    abstract fun contactDao(): ContactDao
    abstract fun activityDao(): ActivityDao
    abstract fun walletDao(): WalletDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tokens` (" +
                            "`chainId` INTEGER NOT NULL, `address` TEXT NOT NULL, " +
                            "`symbol` TEXT NOT NULL, `name` TEXT NOT NULL, `decimals` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`chainId`, `address`))"
                )
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `contacts` (" +
                            "`address` TEXT NOT NULL, `name` TEXT NOT NULL, `ens` TEXT, " +
                            "PRIMARY KEY(`address`))"
                )
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `activity` (" +
                            "`chainId` INTEGER NOT NULL, `hash` TEXT NOT NULL, " +
                            "`sender` TEXT NOT NULL, `recipient` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                            "`amount` TEXT NOT NULL, `symbol` TEXT NOT NULL, `decimals` INTEGER NOT NULL, " +
                            "`tokenAddress` TEXT, `dapp` TEXT, `note` TEXT, " +
                            "`createdAt` INTEGER NOT NULL, `status` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`chainId`, `hash`))"
                )
            }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `wallets` (" +
                            "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `address` TEXT NOT NULL, " +
                            "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `activity` ADD COLUMN `nonce` TEXT")
            }
        }

        @Volatile
        private var instance: AppDatabase? = null
        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "wallet.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build().also { instance = it }
        }
    }
}

@Entity(tableName = "contacts")
data class Contact(
    @PrimaryKey val address: String, // checksummed
    val name: String,
    val ens: String? = null          // only a note, never used for sending
)

/**
 * True when [c] may be saved: no other contact has its name, in any letter case. A contact keeps the
 * name it already has, so an old duplicate can still be saved as it is.
 */
fun List<Contact>.nameFree(c: Contact): Boolean {
    val n = c.name.trim()
    return none { it.name.trim().equals(n, true) && !it.address.equals(c.address, true) } ||
            any { it.address.equals(c.address, true) && it.name == c.name }
}

/** [c], with a number after its name when that name was taken in the meantime. */
fun List<Contact>.withFreeName(c: Contact): Contact =
    if (nameFree(c)) c else generateSequence(2) { it + 1 }.map { c.copy(name = "${c.name} $it") }.first(::nameFree)

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE")
    fun observe(): Flow<List<Contact>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(contact: Contact)

    @Query("SELECT * FROM contacts")
    suspend fun all(): List<Contact>

    /** False, with nothing saved, when another contact has this name. */
    @Transaction
    suspend fun save(contact: Contact): Boolean = all().nameFree(contact).also { if (it) upsert(contact) }

    @Transaction
    suspend fun restore(contact: Contact) = upsert(all().withFreeName(contact))

    @Query("DELETE FROM contacts WHERE address = :address")
    suspend fun delete(address: String)
}