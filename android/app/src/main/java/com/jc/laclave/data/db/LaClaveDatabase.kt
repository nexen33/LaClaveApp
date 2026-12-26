package com.jc.laclave.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.jc.laclave.data.db.dao.ImportedTotpDao
import com.jc.laclave.data.db.dao.PasskeyCredentialDao
import com.jc.laclave.data.db.dao.VaultDao
import com.jc.laclave.data.db.dao.VaultEntryUriDao
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.db.entities.ImportedTotpEntity
import com.jc.laclave.data.db.entities.PasskeyCredentialEntity
import com.jc.laclave.data.db.entities.VaultEntryEntity
import com.jc.laclave.data.db.entities.VaultEntryUriEntity

@Database(
    entities = [
        CategoryEntity::class,
        VaultEntryEntity::class,
        VaultEntryUriEntity::class,
        PasskeyCredentialEntity::class,
        ImportedTotpEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class LaClaveDatabase : RoomDatabase() {

    abstract fun vaultDao(): VaultDao
    abstract fun vaultEntryUriDao(): VaultEntryUriDao
    abstract fun passkeyCredentialDao(): PasskeyCredentialDao
    abstract fun importedTotpDao(): ImportedTotpDao

    companion object {
        private const val DB_NAME = "laclave_vault.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vault_entries ADD COLUMN totpEnc TEXT DEFAULT NULL")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `imported_totps` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`totpUriEnc` TEXT NOT NULL, " +
                        "`importedAt` INTEGER NOT NULL" +
                        ")"
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE passkey_credentials ADD COLUMN rpIdHash TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE passkey_credentials ADD COLUMN originEnc TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE passkey_credentials ADD COLUMN lastUsedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE passkey_credentials ADD COLUMN algorithm INTEGER NOT NULL DEFAULT -7")
                db.execSQL("DROP INDEX IF EXISTS `index_passkey_credentials_rpId`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_passkey_credentials_rpIdHash` ON `passkey_credentials` (`rpIdHash`)")
            }
        }

        @Volatile
        private var instance: LaClaveDatabase? = null

        fun getInstance(context: Context): LaClaveDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LaClaveDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

