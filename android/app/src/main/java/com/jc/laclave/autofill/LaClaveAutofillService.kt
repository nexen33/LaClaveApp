package com.jc.laclave.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.Settings
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import androidx.annotation.RequiresApi
import com.jc.laclave.LaClaveApp
import com.jc.laclave.core.autofill.AssistStructureParser
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.KeystoreEnvelopeManager
import com.jc.laclave.core.security.LockoutStateMachine
import com.jc.laclave.data.db.VaultCryptoMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * La Clave 原生离线自动填充服务（Two-Stage Auth：认证前不泄露任何条目名称或明文）
 */
@RequiresApi(Build.VERSION_CODES.O)
class LaClaveAutofillService : AutofillService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private val probeRateLimiter = AutofillProbeRateLimiter(windowMs = 10_000L, maxProbes = 30)
    }

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }

        val completed = AtomicBoolean(false)
        val job = serviceScope.launch {
            try {
                val parsed = AssistStructureParser.parse(structure, this@LaClaveAutofillService)
                val target = parsed.target
                if (target == null || !parsed.hasFillableFields) {
                    if (completed.compareAndSet(false, true)) callback.onSuccess(null)
                    return@launch
                }

                val fillableIds = listOfNotNull(
                    parsed.usernameAutofillId,
                    parsed.passwordAutofillId,
                    parsed.newPasswordAutofillId
                ).distinct().toTypedArray()

                if (fillableIds.isEmpty()) {
                    if (completed.compareAndSet(false, true)) callback.onSuccess(null)
                    return@launch
                }

                val app = LaClaveApp.from(this@LaClaveAutofillService)
                val settings = app.prefsRepo.getSettingsSnapshot()
                val sourceLabel = when (target) {
                    is ParsedAutofillTarget.Web -> target.normalized.host
                    is ParsedAutofillTarget.App -> runCatching {
                        val pm = this@LaClaveAutofillService.packageManager
                        pm.getApplicationLabel(pm.getApplicationInfo(target.packageName, 0))
                            ?.toString()
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                    }.getOrNull() ?: target.packageName
                }
                val saveInfo = AutofillPresentationFactory.buildSaveInfo(
                    form = parsed,
                    savePromptEnabled = settings.autofillSavePromptEnabled,
                    sourceLabel = sourceLabel,
                    compatBrowserInvisibleSave = AutofillResolutionPolicy.shouldUseCompatBrowserInvisibleSave(
                        callingPackageName = structure.activityComponent?.packageName.orEmpty(),
                        isTrustedBrowser = parsed.isTrustedBrowser,
                        compatBrowserSaveEnabled = settings.autofillCompatBrowserSaveEnabled
                    )
                )

                val hasConfiguredMatch = probeHasConfiguredMatch(app, target)
                val promptStrategy = AutofillResolutionPolicy.resolveAuthPrompt(
                    hasConfiguredMatch = hasConfiguredMatch,
                    onlyBoundEnabled = settings.autofillOnlyBoundEnabled
                )

                val response = when (promptStrategy) {
                    AutofillAuthPromptStrategy.Silent -> {
                        AutofillPresentationFactory.buildSilentSaveOnlyResponse(saveInfo)
                    }
                    is AutofillAuthPromptStrategy.ShowAuth -> {
                        val authIntent = Intent(this@LaClaveAutofillService, AutofillAuthActivity::class.java)
                        val mutabilityFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            PendingIntent.FLAG_MUTABLE
                        } else 0
                        val authPendingIntent = PendingIntent.getActivity(
                            this@LaClaveAutofillService,
                            AutofillRequestCodeGenerator.nextRequestCode(),
                            authIntent,
                            PendingIntent.FLAG_CANCEL_CURRENT or mutabilityFlag
                        )
                        val inlineRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            request.inlineSuggestionsRequest
                        } else null
                        AutofillPresentationFactory.buildAuthFillResponse(
                            context = this@LaClaveAutofillService,
                            fillableIds = fillableIds,
                            authIntentSender = authPendingIntent.intentSender,
                            inlineRequest = inlineRequest,
                            inlineEnabled = settings.autofillInlineEnabled,
                            saveInfo = saveInfo,
                            inlineTitle = promptStrategy.inlineTitle,
                            dropdownTitle = promptStrategy.dropdownTitle,
                            dropdownSubtitle = promptStrategy.dropdownSubtitle
                        )
                    }
                }

                if (completed.compareAndSet(false, true)) {
                    callback.onSuccess(response)
                }
            } catch (_: Exception) {
                if (completed.compareAndSet(false, true)) {
                    callback.onSuccess(null)
                }
            }
        }

        cancellationSignal.setOnCancelListener {
            completed.set(true)
            job.cancel()
        }
    }

    /**
     * 锁定态四重防线存在性探测：
     * 1. 安全锁定短路；2. 10s/30次抗预言机节流；
     * 3. 盲索引优先查询且零接触主表密文列；4. 局部 DEK 用后即焚（finally 物理清零），对外仅收敛为单个布尔值。
     */
    private suspend fun probeHasConfiguredMatch(app: LaClaveApp, target: ParsedAutofillTarget): Boolean {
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
        val uriDao = app.database.vaultEntryUriDao()
        var ephemeralDek: ByteArray? = null
        return try {
            ephemeralDek = KeystoreEnvelopeManager.unwrapDek(wrap.wrappedDek, wrap.wrapIv)
            val dek = checkNotNull(ephemeralDek)
            when (target) {
                is ParsedAutofillTarget.App -> {
                    val hash = VaultCryptoMapper.computeUriHash(dek, target.canonicalUri)
                    uriDao.existsActiveByUriHashes(listOf(hash))
                }
                is ParsedAutofillTarget.Web -> {
                    val baseDomain = target.normalized.baseDomain
                    val candidates = buildList {
                        add("https://${target.normalized.host}")
                        if (baseDomain != null && baseDomain != target.normalized.host) {
                            add("https://$baseDomain")
                        }
                    }
                    val hashes = candidates.map { VaultCryptoMapper.computeUriHash(dek, it) }
                    if (uriDao.existsActiveByUriHashes(hashes)) {
                        true
                    } else if (baseDomain != null) {
                        val activeWebValues = uriDao.getActiveWebUriValues()
                        var matchedSibling = false
                        for (cipherUri in activeWebValues) {
                            val plainUri = runCatching { VaultCryptoMapper.decryptField(dek, cipherUri) }.getOrNull()
                                ?: continue
                            val boundBase = UriNormalizer.normalizeWebUri(plainUri)?.baseDomain
                            if (boundBase == baseDomain) {
                                matchedSibling = true
                                break
                            }
                        }
                        matchedSibling
                    } else {
                        false
                    }
                }
            }
        } catch (_: Exception) {
            false
        } finally {
            AesGcmCipher.wipe(ephemeralDek)
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            callback.onSuccess()
            return
        }
        val contexts = request.fillContexts
        if (contexts.isEmpty()) {
            callback.onSuccess()
            return
        }

        serviceScope.launch {
            try {
                val settings = LaClaveApp.from(this@LaClaveAutofillService).prefsRepo.getSettingsSnapshot()
                if (!settings.autofillSavePromptEnabled) {
                    callback.onSuccess()
                    return@launch
                }

                var aggregatedAccount = ""
                var aggregatedPassword = ""
                var aggregatedTarget: ParsedAutofillTarget? = null
                var latestPackageName: String? = null

                for (ctx in contexts) {
                    val structure = ctx.structure ?: continue
                    val parsed = AssistStructureParser.parse(structure, this@LaClaveAutofillService)
                    if (parsed.usernameText.isNotBlank()) aggregatedAccount = parsed.usernameText
                    if (parsed.passwordText.isNotBlank()) {
                        val incomingIsMasked = AutofillSaveResolutionPolicy.isSuspectedMaskedPassword(parsed.passwordText)
                        val existingIsMasked = AutofillSaveResolutionPolicy.isSuspectedMaskedPassword(aggregatedPassword)
                        if (aggregatedPassword.isBlank() || !incomingIsMasked || existingIsMasked) {
                            aggregatedPassword = parsed.passwordText
                        }
                    }
                    if (parsed.target != null) aggregatedTarget = parsed.target
                    structure.activityComponent?.packageName?.let { latestPackageName = it }
                }

                val target = aggregatedTarget
                if (target == null || aggregatedPassword.isBlank()) {
                    callback.onSuccess()
                    return@launch
                }

                val isMaskedPassword = AutofillSaveResolutionPolicy.isSuspectedMaskedPassword(aggregatedPassword)
                if (isMaskedPassword &&
                    RecentAutofillFillTracker.consumeIfMatchesMaskedUnchanged(
                        targetCanonicalUri = target.canonicalUri,
                        account = aggregatedAccount,
                        observedPasswordLength = aggregatedPassword.length,
                        elapsedRealtimeMs = SystemClock.elapsedRealtime()
                    )
                ) {
                    val tipIntent = Intent(this@LaClaveAutofillService, AutofillAuthActivity::class.java)
                        .putExtra(AutofillAuthActivity.EXTRA_MASKED_SKIP_TIP, true)
                    val tipPendingIntent = PendingIntent.getActivity(
                        this@LaClaveAutofillService,
                        AutofillRequestCodeGenerator.nextRequestCode(),
                        tipIntent,
                        PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    callback.onSuccess(tipPendingIntent.intentSender)
                    return@launch
                }

                val appLabel = latestPackageName?.let { pkg ->
                    runCatching {
                        val info = packageManager.getApplicationInfo(pkg, 0)
                        packageManager.getApplicationLabel(info)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    }.getOrNull()
                }
                val token = PendingAutofillSaveStore.stage(
                    target = target,
                    account = aggregatedAccount,
                    password = aggregatedPassword,
                    callingAppLabel = appLabel,
                    isSuspectedMaskedPassword = isMaskedPassword
                )

                val saveIntent = Intent(this@LaClaveAutofillService, AutofillAuthActivity::class.java)
                    .putExtra(AutofillAuthActivity.EXTRA_SAVE_TOKEN, token)
                val savePendingIntent = PendingIntent.getActivity(
                    this@LaClaveAutofillService,
                    AutofillRequestCodeGenerator.nextRequestCode(),
                    saveIntent,
                    PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                callback.onSuccess(savePendingIntent.intentSender)
            } catch (_: Exception) {
                callback.onSuccess()
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}

