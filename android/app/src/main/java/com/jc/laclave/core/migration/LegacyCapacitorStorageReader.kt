package com.jc.laclave.core.migration

import android.content.Context
import android.content.SharedPreferences
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.LegacyPrefsSnapshot
import com.jc.laclave.core.crypto.LockoutStateDto
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.crypto.PinAuthRecordDto
import com.jc.laclave.core.crypto.VaultV2DataDto

sealed interface LegacyVaultSource {
    data class V2Encrypted(
        val vaultData: VaultV2DataDto,
        val pinAuth: PinAuthRecordDto?,
        val lockout: LockoutStateDto?
    ) : LegacyVaultSource

    data class V1Plaintext(
        val notes: List<PassNoteDto>,
        val legacyPin: String,
        val lockout: LockoutStateDto?
    ) : LegacyVaultSource

    data object None : LegacyVaultSource
}

/**
 * 纯原生零 WebView 的历史存储直读器
 * 直接对接 @capacitor/preferences 底层 SharedPreferences ("CapacitorStorage")，
 * 覆盖 v1.1.1 / v1.1.1.2 明文期与 v1.1.5 V2 密文期全量对外版本。
 */
object LegacyCapacitorStorageReader {

    private const val PREFS_NAME = "CapacitorStorage"

    private const val KEY_VAULT_V2 = "laclave_vault_v2"
    private const val KEY_PIN_AUTH = "laclave_pin_auth"
    private const val KEY_LOCKOUT = "laclave_auth_lockout"
    private const val KEY_MIGRATION_DONE = "laclave_migration_done"
    private const val KEY_LEGACY_NOTES = "laclave_safe_notes"
    private const val KEY_LEGACY_PWD = "laclave_safe_pwd"

    private const val PREF_THEME = "laclave_theme"
    private const val PREF_FONT_SIZE = "laclave_font_size"
    private const val PREF_BIO_ENABLED = "laclave_bio_enabled"
    private const val PREF_PIN_LENGTH = "laclave_pin_length"
    private const val PREF_FAST_CAT = "laclave_fast_cat_edit"
    private const val PREF_ALLOW_PWD_COPY = "laclave_allow_pwd_copy"
    private const val PREF_SHUFFLE_KEYPAD = "laclave_shuffle_keypad"
    private const val PREF_ALLOW_SCREENSHOT = "laclave_allow_screenshot"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readVaultSource(context: Context): LegacyVaultSource {
        val sp = prefs(context)
        val lockout = sp.getString(KEY_LOCKOUT, null)?.let { raw ->
            runCatching { CryptoJson.compact.decodeFromString<LockoutStateDto>(raw) }.getOrNull()
        }

        val v2Raw = sp.getString(KEY_VAULT_V2, null)
        if (!v2Raw.isNullOrBlank()) {
            val vaultData = CryptoJson.compact.decodeFromString<VaultV2DataDto>(v2Raw)
            val pinAuth = sp.getString(KEY_PIN_AUTH, null)?.let { raw ->
                runCatching { CryptoJson.compact.decodeFromString<PinAuthRecordDto>(raw) }.getOrNull()
            }
            return LegacyVaultSource.V2Encrypted(vaultData, pinAuth, lockout)
        }

        val legacyNotesRaw = sp.getString(KEY_LEGACY_NOTES, null)
        val legacyPwdRaw = sp.getString(KEY_LEGACY_PWD, null)
        if (!legacyNotesRaw.isNullOrBlank() || !legacyPwdRaw.isNullOrBlank()) {
            val notes = if (!legacyNotesRaw.isNullOrBlank()) {
                runCatching {
                    CryptoJson.compact.decodeFromString<List<PassNoteDto>>(legacyNotesRaw)
                }.getOrElse { emptyList() }
            } else {
                emptyList()
            }
            val pin = if (legacyPwdRaw.isNullOrBlank() || legacyPwdRaw == "[]") "1234" else legacyPwdRaw
            return LegacyVaultSource.V1Plaintext(notes, pin, lockout)
        }

        return LegacyVaultSource.None
    }

    fun readLegacyPrefs(context: Context): LegacyPrefsSnapshot {
        val sp = prefs(context)
        val rawFont = sp.getString(PREF_FONT_SIZE, null)
        val normalizedFont = when (rawFont) {
            "large" -> "large"
            "small", "default" -> "small"
            else -> "standard"
        }
        return LegacyPrefsSnapshot(
            themeMode = sp.getString(PREF_THEME, null) ?: "light",
            fontSizeMode = normalizedFont,
            bioEnabled = sp.getString(PREF_BIO_ENABLED, null)?.let { it == "true" } ?: true,
            pinLength = sp.getString(PREF_PIN_LENGTH, null)?.toIntOrNull() ?: 4,
            fastCatEditEnabled = sp.getString(PREF_FAST_CAT, null)?.let { it == "true" } ?: true,
            allowPasswordCopy = sp.getString(PREF_ALLOW_PWD_COPY, null)?.let { it == "true" } ?: false,
            shuffleKeypadEnabled = sp.getString(PREF_SHUFFLE_KEYPAD, null)?.let { it == "true" } ?: true,
            allowScreenshot = sp.getString(PREF_ALLOW_SCREENSHOT, null)?.let { it == "true" } ?: false
        )
    }

    /**
     * 仅在 M8.3 Room 写入并完成端到端 SHA-256 校验 100% 吻合后调用，安全擦除旧数据键
     */
    fun clearMigratedLegacyKeys(context: Context) {
        prefs(context).edit()
            .remove(KEY_VAULT_V2)
            .remove(KEY_PIN_AUTH)
            .remove(KEY_LOCKOUT)
            .remove(KEY_LEGACY_NOTES)
            .remove(KEY_LEGACY_PWD)
            .remove(KEY_MIGRATION_DONE)
            .apply()
    }
}

