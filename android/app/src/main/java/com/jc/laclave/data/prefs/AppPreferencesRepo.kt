package com.jc.laclave.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.KeyWrapInfoDto
import com.jc.laclave.core.crypto.LegacyPrefsSnapshot
import com.jc.laclave.core.crypto.LockoutStateDto
import com.jc.laclave.core.crypto.PinAuthRecordDto
import com.jc.laclave.core.security.AutoLockCoordinator
import com.jc.laclave.ui.i18n.AppLanguage
import com.jc.laclave.ui.i18n.AppStringsRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString

private val Context.laClaveDataStore: DataStore<Preferences> by preferencesDataStore(name = "laclave_prefs")

data class AppSettings(
    val themeMode: String = "light",
    val fontSizeMode: String = "standard",
    val bioEnabled: Boolean = true,
    val pinLength: Int = 4,
    val fastCatEditEnabled: Boolean = true,
    val allowPasswordCopy: Boolean = false,
    val shuffleKeypadEnabled: Boolean = true,
    val allowScreenshot: Boolean = false,
    val autofillSavePromptEnabled: Boolean = true,
    val autofillAutoLearnEnabled: Boolean = true,
    val autofillInlineEnabled: Boolean = true,
    val autofillOnlyBoundEnabled: Boolean = false,
    val autofillCompatBrowserSaveEnabled: Boolean = false,
    val hapticEnabled: Boolean = true,
    val totpSearchQuickExpandEnabled: Boolean = false,
    val autofillAutoCopyTotpEnabled: Boolean = false,
    val vaultSortMode: String = "created_asc",
    val totpQuickOrder: List<String> = emptyList(),
    val settingsPaletteMode: String = "classic",
    val passwordGenConfigRaw: String = "16:1111",
    val appLanguage: String = AppLanguage.ZH.code,
    val unlinkedPasskeyHistory: Map<String, Long> = emptyMap(),
    val foregroundAutoLockSeconds: Int = AutoLockCoordinator.DEFAULT_FOREGROUND_SECONDS,
    val backgroundAutoLockSeconds: Int = AutoLockCoordinator.DEFAULT_BACKGROUND_SECONDS
)

/**
 * Jetpack Preferences DataStore 仓库：持久化应用偏好、Keystore 信封元数据、PIN 哈希与防爆破状态
 */
class AppPreferencesRepo(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.laClaveDataStore

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FONT_SIZE_MODE = stringPreferencesKey("font_size_mode")
        val BIO_ENABLED = booleanPreferencesKey("bio_enabled")
        val PIN_LENGTH = intPreferencesKey("pin_length")
        val FAST_CAT_EDIT = booleanPreferencesKey("fast_cat_edit")
        val ALLOW_PWD_COPY = booleanPreferencesKey("allow_pwd_copy")
        val SHUFFLE_KEYPAD = booleanPreferencesKey("shuffle_keypad")
        val ALLOW_SCREENSHOT = booleanPreferencesKey("allow_screenshot")
        val AUTOFILL_SAVE_PROMPT = booleanPreferencesKey("autofill_save_prompt")
        val AUTOFILL_AUTO_LEARN = booleanPreferencesKey("autofill_auto_learn")
        val AUTOFILL_INLINE = booleanPreferencesKey("autofill_inline")
        val AUTOFILL_ONLY_BOUND = booleanPreferencesKey("autofill_only_bound")
        val AUTOFILL_COMPAT_BROWSER_SAVE = booleanPreferencesKey("autofill_compat_browser_save")
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val TOTP_SEARCH_QUICK_EXPAND = booleanPreferencesKey("totp_search_quick_expand")
        val AUTOFILL_AUTO_COPY_TOTP = booleanPreferencesKey("autofill_auto_copy_totp")
        val VAULT_SORT_MODE = stringPreferencesKey("vault_sort_mode")
        val TOTP_QUICK_ORDER = stringPreferencesKey("totp_quick_order")
        val SETTINGS_PALETTE_MODE = stringPreferencesKey("settings_palette_mode")
        val PASSWORD_GEN_CONFIG = stringPreferencesKey("password_gen_config")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val UNLINKED_PASSKEY_HISTORY = stringPreferencesKey("unlinked_passkey_history")
        val FOREGROUND_AUTO_LOCK_SECONDS = intPreferencesKey("foreground_auto_lock_seconds")
        val BACKGROUND_AUTO_LOCK_SECONDS = intPreferencesKey("background_auto_lock_seconds")

        val KEY_WRAP_JSON = stringPreferencesKey("key_wrap_json")
        val PIN_AUTH_JSON = stringPreferencesKey("pin_auth_json")
        val LOCKOUT_JSON = stringPreferencesKey("lockout_json")
        val NATIVE_MIGRATION_DONE = booleanPreferencesKey("native_migration_v2_done")
        val IS_DEFAULT_PIN = booleanPreferencesKey("is_default_pin")
        val HAS_COMPLETED_FIRST_SETUP = booleanPreferencesKey("has_completed_first_setup")
    }

    val settingsFlow: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME_MODE] ?: "light",
            fontSizeMode = prefs[Keys.FONT_SIZE_MODE] ?: "standard",
            bioEnabled = prefs[Keys.BIO_ENABLED] ?: true,
            pinLength = prefs[Keys.PIN_LENGTH] ?: 4,
            fastCatEditEnabled = prefs[Keys.FAST_CAT_EDIT] ?: true,
            allowPasswordCopy = prefs[Keys.ALLOW_PWD_COPY] ?: false,
            shuffleKeypadEnabled = prefs[Keys.SHUFFLE_KEYPAD] ?: true,
            allowScreenshot = prefs[Keys.ALLOW_SCREENSHOT] ?: false,
            autofillSavePromptEnabled = prefs[Keys.AUTOFILL_SAVE_PROMPT] ?: true,
            autofillAutoLearnEnabled = prefs[Keys.AUTOFILL_AUTO_LEARN] ?: true,
            autofillInlineEnabled = prefs[Keys.AUTOFILL_INLINE] ?: true,
            autofillOnlyBoundEnabled = prefs[Keys.AUTOFILL_ONLY_BOUND] ?: false,
            autofillCompatBrowserSaveEnabled = prefs[Keys.AUTOFILL_COMPAT_BROWSER_SAVE] ?: false,
            hapticEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
            totpSearchQuickExpandEnabled = prefs[Keys.TOTP_SEARCH_QUICK_EXPAND] ?: false,
            autofillAutoCopyTotpEnabled = prefs[Keys.AUTOFILL_AUTO_COPY_TOTP] ?: false,
            vaultSortMode = prefs[Keys.VAULT_SORT_MODE] ?: "created_asc",
            totpQuickOrder = parseOrderList(prefs[Keys.TOTP_QUICK_ORDER]),
            settingsPaletteMode = prefs[Keys.SETTINGS_PALETTE_MODE] ?: "classic",
            passwordGenConfigRaw = prefs[Keys.PASSWORD_GEN_CONFIG] ?: "16:1111",
            appLanguage = AppLanguage.fromCode(prefs[Keys.APP_LANGUAGE]).code,
            unlinkedPasskeyHistory = parseUnlinkedPasskeyHistory(prefs[Keys.UNLINKED_PASSKEY_HISTORY]),
            foregroundAutoLockSeconds = (prefs[Keys.FOREGROUND_AUTO_LOCK_SECONDS]
                ?: AutoLockCoordinator.DEFAULT_FOREGROUND_SECONDS)
                .coerceIn(AutoLockCoordinator.MIN_FOREGROUND_SECONDS, AutoLockCoordinator.MAX_FOREGROUND_SECONDS),
            backgroundAutoLockSeconds = (prefs[Keys.BACKGROUND_AUTO_LOCK_SECONDS]
                ?: AutoLockCoordinator.DEFAULT_BACKGROUND_SECONDS)
                .coerceIn(AutoLockCoordinator.MIN_BACKGROUND_SECONDS, AutoLockCoordinator.MAX_BACKGROUND_SECONDS)
        ).also { loaded ->
            AppStringsRegistry.update(appContext, loaded.appLanguage)
        }
    }

    suspend fun getSettingsSnapshot(): AppSettings = settingsFlow.first()

    suspend fun isNativeMigrationDone(): Boolean =
        dataStore.data.first()[Keys.NATIVE_MIGRATION_DONE] ?: false

    suspend fun markNativeMigrationDone() {
        dataStore.edit { it[Keys.NATIVE_MIGRATION_DONE] = true }
    }

    suspend fun getIsDefaultPinFlag(): Boolean? =
        dataStore.data.first()[Keys.IS_DEFAULT_PIN]

    suspend fun saveIsDefaultPinFlag(isDefault: Boolean) {
        dataStore.edit { it[Keys.IS_DEFAULT_PIN] = isDefault }
    }

    suspend fun hasCompletedFirstSetup(): Boolean =
        dataStore.data.first()[Keys.HAS_COMPLETED_FIRST_SETUP] ?: false

    suspend fun markFirstSetupCompleted() {
        dataStore.edit { it[Keys.HAS_COMPLETED_FIRST_SETUP] = true }
    }

    suspend fun getKeyWrap(): KeyWrapInfoDto? =
        dataStore.data.first()[Keys.KEY_WRAP_JSON]?.let { raw ->
            runCatching { CryptoJson.compact.decodeFromString<KeyWrapInfoDto>(raw) }.getOrNull()
        }

    suspend fun saveKeyWrap(keyWrap: KeyWrapInfoDto) {
        dataStore.edit { it[Keys.KEY_WRAP_JSON] = CryptoJson.compact.encodeToString(keyWrap) }
    }

    suspend fun getPinAuth(): PinAuthRecordDto? =
        dataStore.data.first()[Keys.PIN_AUTH_JSON]?.let { raw ->
            runCatching { CryptoJson.compact.decodeFromString<PinAuthRecordDto>(raw) }.getOrNull()
        }

    suspend fun savePinAuth(record: PinAuthRecordDto) {
        dataStore.edit { it[Keys.PIN_AUTH_JSON] = CryptoJson.compact.encodeToString(record) }
    }

    suspend fun getLockoutState(): LockoutStateDto =
        dataStore.data.first()[Keys.LOCKOUT_JSON]?.let { raw ->
            runCatching { CryptoJson.compact.decodeFromString<LockoutStateDto>(raw) }.getOrNull()
        } ?: LockoutStateDto()

    suspend fun saveLockoutState(state: LockoutStateDto) {
        dataStore.edit { it[Keys.LOCKOUT_JSON] = CryptoJson.compact.encodeToString(state) }
    }

    data class PinVerifySnapshot(
        val lockout: LockoutStateDto,
        val pinAuth: PinAuthRecordDto?,
        val keyWrap: KeyWrapInfoDto?
    )

    suspend fun getPinVerifySnapshot(): PinVerifySnapshot {
        val prefs = dataStore.data.first()
        val lockout = prefs[Keys.LOCKOUT_JSON]?.let { raw ->
            runCatching { CryptoJson.compact.decodeFromString<LockoutStateDto>(raw) }.getOrNull()
        } ?: LockoutStateDto()
        val pinAuth = prefs[Keys.PIN_AUTH_JSON]?.let { raw ->
            runCatching { CryptoJson.compact.decodeFromString<PinAuthRecordDto>(raw) }.getOrNull()
        }
        val keyWrap = prefs[Keys.KEY_WRAP_JSON]?.let { raw ->
            runCatching { CryptoJson.compact.decodeFromString<KeyWrapInfoDto>(raw) }.getOrNull()
        }
        return PinVerifySnapshot(lockout, pinAuth, keyWrap)
    }

    suspend fun importLegacyPrefs(snapshot: LegacyPrefsSnapshot) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = snapshot.themeMode
            prefs[Keys.FONT_SIZE_MODE] = snapshot.fontSizeMode
            prefs[Keys.BIO_ENABLED] = snapshot.bioEnabled
            prefs[Keys.PIN_LENGTH] = snapshot.pinLength
            prefs[Keys.FAST_CAT_EDIT] = snapshot.fastCatEditEnabled
            prefs[Keys.ALLOW_PWD_COPY] = snapshot.allowPasswordCopy
            prefs[Keys.SHUFFLE_KEYPAD] = snapshot.shuffleKeypadEnabled
            prefs[Keys.ALLOW_SCREENSHOT] = snapshot.allowScreenshot
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val current = AppSettings(
                themeMode = prefs[Keys.THEME_MODE] ?: "light",
                fontSizeMode = prefs[Keys.FONT_SIZE_MODE] ?: "standard",
                bioEnabled = prefs[Keys.BIO_ENABLED] ?: true,
                pinLength = prefs[Keys.PIN_LENGTH] ?: 4,
                fastCatEditEnabled = prefs[Keys.FAST_CAT_EDIT] ?: true,
                allowPasswordCopy = prefs[Keys.ALLOW_PWD_COPY] ?: false,
                shuffleKeypadEnabled = prefs[Keys.SHUFFLE_KEYPAD] ?: true,
                allowScreenshot = prefs[Keys.ALLOW_SCREENSHOT] ?: false,
                autofillSavePromptEnabled = prefs[Keys.AUTOFILL_SAVE_PROMPT] ?: true,
                autofillAutoLearnEnabled = prefs[Keys.AUTOFILL_AUTO_LEARN] ?: true,
                autofillInlineEnabled = prefs[Keys.AUTOFILL_INLINE] ?: true,
                autofillOnlyBoundEnabled = prefs[Keys.AUTOFILL_ONLY_BOUND] ?: false,
                autofillCompatBrowserSaveEnabled = prefs[Keys.AUTOFILL_COMPAT_BROWSER_SAVE] ?: false,
                hapticEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
                totpSearchQuickExpandEnabled = prefs[Keys.TOTP_SEARCH_QUICK_EXPAND] ?: false,
                autofillAutoCopyTotpEnabled = prefs[Keys.AUTOFILL_AUTO_COPY_TOTP] ?: false,
                vaultSortMode = prefs[Keys.VAULT_SORT_MODE] ?: "created_asc",
                totpQuickOrder = parseOrderList(prefs[Keys.TOTP_QUICK_ORDER]),
                settingsPaletteMode = prefs[Keys.SETTINGS_PALETTE_MODE] ?: "classic",
                passwordGenConfigRaw = prefs[Keys.PASSWORD_GEN_CONFIG] ?: "16:1111",
                appLanguage = AppLanguage.fromCode(prefs[Keys.APP_LANGUAGE]).code,
                unlinkedPasskeyHistory = parseUnlinkedPasskeyHistory(prefs[Keys.UNLINKED_PASSKEY_HISTORY]),
                foregroundAutoLockSeconds = (prefs[Keys.FOREGROUND_AUTO_LOCK_SECONDS]
                    ?: AutoLockCoordinator.DEFAULT_FOREGROUND_SECONDS)
                    .coerceIn(AutoLockCoordinator.MIN_FOREGROUND_SECONDS, AutoLockCoordinator.MAX_FOREGROUND_SECONDS),
                backgroundAutoLockSeconds = (prefs[Keys.BACKGROUND_AUTO_LOCK_SECONDS]
                    ?: AutoLockCoordinator.DEFAULT_BACKGROUND_SECONDS)
                    .coerceIn(AutoLockCoordinator.MIN_BACKGROUND_SECONDS, AutoLockCoordinator.MAX_BACKGROUND_SECONDS)
            )
            val updated = transform(current)
            val normalizedLang = AppLanguage.fromCode(updated.appLanguage).code
            val normalizedFgSec = updated.foregroundAutoLockSeconds
                .coerceIn(AutoLockCoordinator.MIN_FOREGROUND_SECONDS, AutoLockCoordinator.MAX_FOREGROUND_SECONDS)
            val normalizedBgSec = updated.backgroundAutoLockSeconds
                .coerceIn(AutoLockCoordinator.MIN_BACKGROUND_SECONDS, AutoLockCoordinator.MAX_BACKGROUND_SECONDS)
            prefs[Keys.THEME_MODE] = updated.themeMode
            prefs[Keys.FONT_SIZE_MODE] = updated.fontSizeMode
            prefs[Keys.BIO_ENABLED] = updated.bioEnabled
            prefs[Keys.PIN_LENGTH] = updated.pinLength
            prefs[Keys.FAST_CAT_EDIT] = updated.fastCatEditEnabled
            prefs[Keys.ALLOW_PWD_COPY] = updated.allowPasswordCopy
            prefs[Keys.SHUFFLE_KEYPAD] = updated.shuffleKeypadEnabled
            prefs[Keys.ALLOW_SCREENSHOT] = updated.allowScreenshot
            prefs[Keys.AUTOFILL_SAVE_PROMPT] = updated.autofillSavePromptEnabled
            prefs[Keys.AUTOFILL_AUTO_LEARN] = updated.autofillAutoLearnEnabled
            prefs[Keys.AUTOFILL_INLINE] = updated.autofillInlineEnabled
            prefs[Keys.AUTOFILL_ONLY_BOUND] = updated.autofillOnlyBoundEnabled
            prefs[Keys.AUTOFILL_COMPAT_BROWSER_SAVE] = updated.autofillCompatBrowserSaveEnabled
            prefs[Keys.HAPTIC_ENABLED] = updated.hapticEnabled
            prefs[Keys.TOTP_SEARCH_QUICK_EXPAND] = updated.totpSearchQuickExpandEnabled
            prefs[Keys.AUTOFILL_AUTO_COPY_TOTP] = updated.autofillAutoCopyTotpEnabled
            prefs[Keys.VAULT_SORT_MODE] = updated.vaultSortMode
            prefs[Keys.TOTP_QUICK_ORDER] = updated.totpQuickOrder.filter { it.isNotBlank() }.joinToString(",")
            prefs[Keys.SETTINGS_PALETTE_MODE] = if (updated.settingsPaletteMode == "soft") "soft" else "classic"
            prefs[Keys.PASSWORD_GEN_CONFIG] = updated.passwordGenConfigRaw.ifBlank { "16:1111" }
            prefs[Keys.APP_LANGUAGE] = normalizedLang
            prefs[Keys.UNLINKED_PASSKEY_HISTORY] = encodeUnlinkedPasskeyHistory(updated.unlinkedPasskeyHistory)
            prefs[Keys.FOREGROUND_AUTO_LOCK_SECONDS] = normalizedFgSec
            prefs[Keys.BACKGROUND_AUTO_LOCK_SECONDS] = normalizedBgSec
            AppStringsRegistry.update(appContext, normalizedLang)
        }
    }

    companion object {
        private fun parseOrderList(raw: String?): List<String> =
            raw.orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

        internal fun parseUnlinkedPasskeyHistory(raw: String?): Map<String, Long> {
            if (raw.isNullOrBlank()) return emptyMap()
            val result = LinkedHashMap<String, Long>()
            for (token in raw.split(',')) {
                val sep = token.lastIndexOf(':')
                if (sep <= 0 || sep >= token.lastIndex) continue
                val credId = token.substring(0, sep).trim()
                val entryId = token.substring(sep + 1).trim().toLongOrNull() ?: continue
                if (credId.isNotEmpty()) {
                    result[credId] = entryId
                }
            }
            return result
        }

        internal fun encodeUnlinkedPasskeyHistory(map: Map<String, Long>): String {
            if (map.isEmpty()) return ""
            return map.entries
                .filter { it.key.isNotBlank() && ',' !in it.key && ':' !in it.key }
                .joinToString(",") { "${it.key}:${it.value}" }
        }

        fun shouldShowDefaultPinHint(
            isDefaultPin: Boolean,
            hasCompletedFirstSetup: Boolean,
            hasActiveEntries: Boolean
        ): Boolean = isDefaultPin && (!hasCompletedFirstSetup || !hasActiveEntries)
    }
}

