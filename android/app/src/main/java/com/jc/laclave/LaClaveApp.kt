package com.jc.laclave

import android.app.Application
import android.content.Context
import androidx.room.withTransaction
import com.jc.laclave.data.db.LaClaveDatabase
import com.jc.laclave.data.prefs.AppPreferencesRepo
import com.jc.laclave.data.vault.VaultRepository
import com.jc.laclave.ui.i18n.AppStringsRegistry
import kotlinx.coroutines.sync.Mutex

/**
 * 离线安全密码管理器 Application 入口（进程级单例宿主，避免多实例 DataStore/Room 冲突）
 */
class LaClaveApp : Application() {

    override fun onCreate() {
        super.onCreate()
        AppStringsRegistry.ensureLoaded(this)
    }

    val database: LaClaveDatabase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LaClaveDatabase.getInstance(this)
    }

    val prefsRepo: AppPreferencesRepo by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AppPreferencesRepo(this)
    }

    val vaultRepo: VaultRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        VaultRepository(
            vaultDao = database.vaultDao(),
            uriDao = database.vaultEntryUriDao(),
            importedTotpDao = database.importedTotpDao(),
            passkeyDao = database.passkeyCredentialDao(),
            runInTransaction = { block -> database.withTransaction(block) }
        )
    }

    val pinVerifyMutex: Mutex by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Mutex()
    }

    companion object {
        fun from(context: Context): LaClaveApp = context.applicationContext as LaClaveApp
    }
}

