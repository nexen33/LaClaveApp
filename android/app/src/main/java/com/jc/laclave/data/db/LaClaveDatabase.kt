package com.jc.laclave.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.jc.laclave.data.db.dao.PasskeyCredentialDao
import com.jc.laclave.data.db.dao.VaultDao
import com.jc.laclave.data.db.dao.VaultEntryUriDao
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.db.entities.PasskeyCredentialEntity
import com.jc.laclave.data.db.entities.VaultEntryEntity
import com.jc.laclave.data.db.entities.VaultEntryUriEntity

@Database(
    entities = [
        CategoryEntity::class,
        VaultEntryEntity::class,
        VaultEntryUriEntity::class,
        PasskeyCredentialEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class LaClaveDatabase : RoomDatabase() {

    abstract fun vaultDao(): VaultDao
    abstract fun vaultEntryUriDao(): VaultEntryUriDao
    abstract fun passkeyCredentialDao(): PasskeyCredentialDao

    companion object {
        private const val DB_NAME = "laclave_vault.db"

        @Volatile
        private var instance: LaClaveDatabase? = null

        fun getInstance(context: Context): LaClaveDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LaClaveDatabase::class.java,
                    DB_NAME
                ).build().also { instance = it }
            }
        }
    }
}

