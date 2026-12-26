package com.jc.laclave.passkey

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import com.jc.laclave.LaClaveApp
import com.jc.laclave.R
import com.jc.laclave.autofill.AutofillPresentationFactory
import com.jc.laclave.autofill.AutofillProbeRateLimiter
import com.jc.laclave.autofill.AutofillRequestCodeGenerator
import com.jc.laclave.core.autofill.TrustedBrowserWhitelist
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.KeystoreEnvelopeManager
import com.jc.laclave.core.passkey.OriginVerificationResult
import com.jc.laclave.core.passkey.PasskeyCryptoEngine
import com.jc.laclave.core.passkey.PasskeyOriginVerifier
import com.jc.laclave.core.passkey.WebAuthnCodec
import com.jc.laclave.core.security.LockoutStateMachine
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.ui.i18n.AppStringsRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android 14+ 原生离线 Passkey CredentialProviderService：
 * - 仅响应 TYPE_PUBLIC_KEY_CREDENTIAL，密码填充仍由 LaClaveAutofillService 独立承担
 * - 锁定态采用四重防线盲索引探测 + 单跳通用占位 PublicKeyCredentialEntry，零明文泄露且点击直达最终签名请求
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class LaClaveCredentialProviderService : CredentialProviderService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        const val ACTION_PASSKEY_CREATE = "com.jc.laclave.action.PASSKEY_CREATE"
        const val ACTION_PASSKEY_GET = "com.jc.laclave.action.PASSKEY_GET"
        private val probeRateLimiter = AutofillProbeRateLimiter(windowMs = 10_000L, maxProbes = 30)

        @Volatile
        private var cachedPrivilegedAllowlist: String? = null

        internal fun loadPrivilegedAllowlistJson(context: android.content.Context): String {
            cachedPrivilegedAllowlist?.let { return it }
            return synchronized(this) {
                cachedPrivilegedAllowlist?.let { return@synchronized it }
                val text = context.applicationContext.resources
                    .openRawResource(R.raw.passkey_privileged_apps)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                cachedPrivilegedAllowlist = text
                text
            }
        }
    }

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>
    ) {
        if (cancellationSignal.isCanceled) return
        if (request !is BeginCreatePublicKeyCredentialRequest) {
            callback.onResult(BeginCreateCredentialResponse())
            return
        }
        val completed = AtomicBoolean(false)
        val job = serviceScope.launch {
            try {
                val app = LaClaveApp.from(this@LaClaveCredentialProviderService)
                if (app.prefsRepo.getKeyWrap() == null) {
                    if (completed.compareAndSet(false, true)) {
                        callback.onResult(BeginCreateCredentialResponse())
                    }
                    return@launch
                }
                val parsed = runCatching { WebAuthnCodec.parseCreationOptions(request.requestJson) }.getOrNull()
                if (parsed == null ||
                    !PasskeyCryptoEngine.supportsAnyAlgorithm(parsed.pubKeyCredAlgParams) ||
                    parsed.authenticatorAttachment == "cross-platform"
                ) {
                    if (completed.compareAndSet(false, true)) {
                        callback.onResult(BeginCreateCredentialResponse())
                    }
                    return@launch
                }

                val callingAppInfo = request.callingAppInfo
                if (callingAppInfo != null) {
                    val allowlistJson = loadPrivilegedAllowlistJson(this@LaClaveCredentialProviderService)
                    val isOemSys = TrustedBrowserWhitelist.isInstalledOemSystemBrowser(
                        this@LaClaveCredentialProviderService,
                        callingAppInfo.packageName
                    )
                    val verification = PasskeyOriginVerifier.verifyCallingOrigin(
                        callingAppInfo = callingAppInfo,
                        requestedRpId = parsed.rp.id,
                        clientDataHash = request.clientDataHash,
                        privilegedAllowlistJson = allowlistJson,
                        isVerifiedOemSystemBrowser = isOemSys
                    )
                    if (verification is OriginVerificationResult.Rejected) {
                        if (completed.compareAndSet(false, true)) {
                            callback.onResult(BeginCreateCredentialResponse())
                        }
                        return@launch
                    }
                }

                val pendingIntent = createAuthPendingIntent(ACTION_PASSKEY_CREATE)
                val icon = buildCircularProviderIcon()
                val entry = CreateEntry.Builder(
                    accountName = getString(R.string.app_name),
                    pendingIntent = pendingIntent
                ).setIcon(icon).build()

                val response = BeginCreateCredentialResponse.Builder()
                    .setCreateEntries(listOf(entry))
                    .build()
                if (completed.compareAndSet(false, true)) {
                    callback.onResult(response)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (completed.compareAndSet(false, true)) {
                    callback.onResult(BeginCreateCredentialResponse())
                }
            }
        }
        cancellationSignal.setOnCancelListener {
            completed.set(true)
            job.cancel()
        }
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>
    ) {
        if (cancellationSignal.isCanceled) return
        val publicKeyOptions = request.beginGetCredentialOptions
            .filterIsInstance<BeginGetPublicKeyCredentialOption>()
        if (publicKeyOptions.isEmpty()) {
            callback.onResult(BeginGetCredentialResponse())
            return
        }

        val completed = AtomicBoolean(false)
        val job = serviceScope.launch {
            try {
                val app = LaClaveApp.from(this@LaClaveCredentialProviderService)
                val s = AppStringsRegistry.ensureLoaded(this@LaClaveCredentialProviderService)
                val callingAppInfo = request.callingAppInfo
                val allowlistJson = loadPrivilegedAllowlistJson(this@LaClaveCredentialProviderService)
                val matchedEntries = mutableListOf<PublicKeyCredentialEntry>()

                for (option in publicKeyOptions) {
                    ensureActive()
                    val parsed = runCatching { WebAuthnCodec.parseRequestOptions(option.requestJson) }.getOrNull()
                        ?: continue
                    if (parsed.hasAllowCredentials && parsed.allowCredentialIds.isEmpty()) {
                        continue
                    }
                    val resolvedRpId = resolveProbeRpId(
                        requestedRpId = parsed.rpId,
                        callingAppInfo = callingAppInfo,
                        clientDataHash = option.clientDataHash,
                        allowlistJson = allowlistJson
                    ) ?: continue
                    val hasMatch = probeMatchingPasskeyExists(
                        app = app,
                        rpId = resolvedRpId,
                        allowCredentialIds = parsed.allowCredentialIds,
                        hasAllowCredentials = parsed.hasAllowCredentials
                    )
                    if (hasMatch) {
                        val pendingIntent = createAuthPendingIntent(ACTION_PASSKEY_GET)
                        val icon = buildCircularProviderIcon()
                        val entry = PublicKeyCredentialEntry.Builder(
                            context = this@LaClaveCredentialProviderService,
                            username = getString(R.string.app_name),
                            pendingIntent = pendingIntent,
                            beginGetPublicKeyCredentialOption = option
                        )
                            .setDisplayName(s.passkeyUnlockToSignIn)
                            .setIcon(icon)
                            .setAutoSelectAllowed(false)
                            .build()
                        matchedEntries.add(entry)
                        // 单跳通用占位项只暴露一条解锁入口，零明文泄露具体账号数与用户名
                        break
                    }
                }

                val response = if (matchedEntries.isEmpty()) {
                    BeginGetCredentialResponse()
                } else {
                    BeginGetCredentialResponse.Builder()
                        .setCredentialEntries(matchedEntries)
                        .build()
                }
                if (completed.compareAndSet(false, true)) {
                    callback.onResult(response)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (completed.compareAndSet(false, true)) {
                    callback.onResult(BeginGetCredentialResponse())
                }
            }
        }
        cancellationSignal.setOnCancelListener {
            completed.set(true)
            job.cancel()
        }
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>
    ) {
        callback.onResult(null)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun resolveProbeRpId(
        requestedRpId: String?,
        callingAppInfo: androidx.credentials.provider.CallingAppInfo?,
        clientDataHash: ByteArray?,
        allowlistJson: String
    ): String? {
        if (callingAppInfo != null) {
            val isOemSys = TrustedBrowserWhitelist.isInstalledOemSystemBrowser(this, callingAppInfo.packageName)
            val verified = PasskeyOriginVerifier.verifyCallingOrigin(
                callingAppInfo = callingAppInfo,
                requestedRpId = requestedRpId,
                clientDataHash = clientDataHash,
                privilegedAllowlistJson = allowlistJson,
                isVerifiedOemSystemBrowser = isOemSys
            )
            return (verified as? OriginVerificationResult.Verified)?.resolved?.rpId
        }
        if (!requestedRpId.isNullOrBlank()) {
            val normalized = PasskeyCryptoEngine.normalizeRpId(requestedRpId)
            return normalized.takeIf { PasskeyOriginVerifier.isValidRpIdSyntax(it) }
        }
        return null
    }

    /**
     * 四重防线盲索引存在性探测（锁定态零明文泄露）：
     * 1. 安全锁定短路；2. 10s/30次抗预言机节流；3. 局部解包 DEK 派生 rpIdHash 查索引；4. finally 物理清零 DEK
     */
    private suspend fun probeMatchingPasskeyExists(
        app: LaClaveApp,
        rpId: String,
        allowCredentialIds: Set<String>,
        hasAllowCredentials: Boolean
    ): Boolean {
        if (hasAllowCredentials && allowCredentialIds.isEmpty()) return false
        val bootCount = runCatching {
            Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)
        val lockStatus = LockoutStateMachine.checkIsLocked(
            state = app.prefsRepo.getLockoutState(),
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            bootCount = bootCount
        )
        if (lockStatus.isLocked) return false
        if (!probeRateLimiter.tryAcquire()) return false

        val wrap = app.prefsRepo.getKeyWrap() ?: return false
        val passkeyDao = app.database.passkeyCredentialDao()
        var ephemeralDek: ByteArray? = null
        return try {
            ephemeralDek = KeystoreEnvelopeManager.unwrapDek(wrap.wrappedDek, wrap.wrapIv)
            val dek = checkNotNull(ephemeralDek)
            val rpIdHash = VaultCryptoMapper.computePasskeyRpIdHash(dek, rpId)
            if (!hasAllowCredentials) {
                passkeyDao.existsByRpIdHash(rpIdHash)
            } else {
                passkeyDao.findByRpIdHash(rpIdHash).any { it.credentialId in allowCredentialIds }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        } finally {
            AesGcmCipher.wipe(ephemeralDek)
        }
    }

    private fun createAuthPendingIntent(action: String): PendingIntent {
        val intent = Intent(this, PasskeyAuthActivity::class.java).apply {
            this.action = action
        }
        return PendingIntent.getActivity(
            this,
            AutofillRequestCodeGenerator.nextRequestCode(),
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun buildCircularProviderIcon(): Icon {
        return AutofillPresentationFactory.getCircularAppIconBitmap(this)?.let {
            Icon.createWithBitmap(it)
        } ?: Icon.createWithResource(this, R.mipmap.ic_launcher_round)
    }
}
