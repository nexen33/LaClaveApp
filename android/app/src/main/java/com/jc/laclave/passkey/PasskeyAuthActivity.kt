package com.jc.laclave.passkey

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.domerrors.InvalidStateError
import androidx.credentials.exceptions.domerrors.NotSupportedError
import androidx.credentials.exceptions.domerrors.SecurityError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import androidx.credentials.provider.PendingIntentHandler
import androidx.lifecycle.lifecycleScope
import com.jc.laclave.autofill.AutofillBottomPinSheet
import com.jc.laclave.autofill.TransparentVaultAuthActivity
import com.jc.laclave.core.autofill.TrustedBrowserWhitelist
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.passkey.OriginVerificationResult
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.core.passkey.PasskeyCryptoEngine
import com.jc.laclave.core.passkey.PasskeyNotSupportedAlgorithmException
import com.jc.laclave.core.passkey.PasskeyOriginVerifier
import com.jc.laclave.core.passkey.ResolvedPasskeyOrigin
import com.jc.laclave.core.passkey.WebAuthnCodec
import com.jc.laclave.core.passkey.WebAuthnCreationOptions
import com.jc.laclave.core.passkey.WebAuthnRequestOptions
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.db.entities.PasskeyCredentialEntity
import com.jc.laclave.ui.components.FloatingAlertBanner
import com.jc.laclave.ui.i18n.AppLanguage
import com.jc.laclave.ui.i18n.AppStringsRegistry
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.state.AlertSeverity
import com.jc.laclave.ui.theme.LaClaveTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

/**
 * Android 14+ Passkey 透明认证与 WebAuthn L3 创建/签名 Activity：
 * - 继承 TransparentVaultAuthActivity 复用 Class 3 生物识别、PIN 串行防爆破与局部临时 DEK 自动擦除
 * - 严格按特权浏览器白名单 / 原生 App 证书指纹校验 Origin，单跳闭环返回标准 WebAuthn L3 JSON
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class PasskeyAuthActivity : TransparentVaultAuthActivity() {

    private enum class RequestFlow { CREATE, GET }

    private var flow: RequestFlow = RequestFlow.GET
    private var resolvedOrigin by mutableStateOf<ResolvedPasskeyOrigin?>(null)
    private var callingAppLabel by mutableStateOf<String?>(null)
    private var clientDataHash: ByteArray? = null

    private var creationOptions: WebAuthnCreationOptions? = null
    private var requestOptions: WebAuthnRequestOptions? = null

    private var candidateNotes by mutableStateOf<List<PassNoteDto>>(emptyList())
    private var selectedNoteId by mutableStateOf<Long?>(null)
    private var matchedPasskeys by mutableStateOf<List<PasskeyCredentialDto>>(emptyList())
    private var matchedEntitiesById: Map<String, PasskeyCredentialEntity> = emptyMap()
    private var noteTitleById by mutableStateOf<Map<Long, String>>(emptyMap())
    private var originMismatchWarning by mutableStateOf(false)
    private var isSubmitting by mutableStateOf(false)

    override fun biometricSubtitle(): String = when (flow) {
        RequestFlow.CREATE -> AppStringsRegistry.current.passkeyBioSubCreate
        RequestFlow.GET -> AppStringsRegistry.current.passkeyBioSubGet
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val allowlistJson = runCatching {
            LaClaveCredentialProviderService.loadPrivilegedAllowlistJson(this)
        }.getOrDefault("""{"apps":[]}""")
        val createReq = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
        val getReq = if (createReq == null) {
            PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        } else null

        if (createReq != null) {
            flow = RequestFlow.CREATE
            val pkReq = createReq.callingRequest as? CreatePublicKeyCredentialRequest
            if (pkReq == null) {
                finishWithCreateError(CreateCredentialUnknownException("Unsupported credential type"))
                return
            }
            val parsed = runCatching { WebAuthnCodec.parseCreationOptions(pkReq.requestJson) }.getOrNull()
            if (parsed == null) {
                finishWithCreateError(CreateCredentialUnknownException("Invalid creation options"))
                return
            }
            if (!PasskeyCryptoEngine.supportsAnyAlgorithm(parsed.pubKeyCredAlgParams) ||
                parsed.authenticatorAttachment == "cross-platform"
            ) {
                finishWithCreateError(
                    CreatePublicKeyCredentialDomException(NotSupportedError(), "Unsupported passkey parameters")
                )
                return
            }
            val verification = PasskeyOriginVerifier.verifyCallingOrigin(
                callingAppInfo = createReq.callingAppInfo,
                requestedRpId = parsed.rp.id,
                clientDataHash = pkReq.clientDataHash,
                privilegedAllowlistJson = allowlistJson,
                isVerifiedOemSystemBrowser = TrustedBrowserWhitelist.isInstalledOemSystemBrowser(
                    this,
                    createReq.callingAppInfo.packageName
                )
            )
            when (verification) {
                is OriginVerificationResult.Rejected -> {
                    finishWithCreateError(
                        CreatePublicKeyCredentialDomException(SecurityError(), verification.reason)
                    )
                    return
                }
                is OriginVerificationResult.Verified -> {
                    resolvedOrigin = verification.resolved
                    clientDataHash = pkReq.clientDataHash
                    creationOptions = parsed
                }
            }
        } else if (getReq != null) {
            flow = RequestFlow.GET
            val pkOpt = getReq.credentialOptions.filterIsInstance<GetPublicKeyCredentialOption>().firstOrNull()
            if (pkOpt == null) {
                finishWithGetError(NoCredentialException("No public key option"))
                return
            }
            val parsed = runCatching { WebAuthnCodec.parseRequestOptions(pkOpt.requestJson) }.getOrNull()
            if (parsed == null) {
                finishWithGetError(GetCredentialUnknownException("Invalid request options"))
                return
            }
            val verification = PasskeyOriginVerifier.verifyCallingOrigin(
                callingAppInfo = getReq.callingAppInfo,
                requestedRpId = parsed.rpId,
                clientDataHash = pkOpt.clientDataHash,
                privilegedAllowlistJson = allowlistJson,
                isVerifiedOemSystemBrowser = TrustedBrowserWhitelist.isInstalledOemSystemBrowser(
                    this,
                    getReq.callingAppInfo.packageName
                )
            )
            when (verification) {
                is OriginVerificationResult.Rejected -> {
                    finishWithGetError(
                        GetPublicKeyCredentialDomException(SecurityError(), verification.reason)
                    )
                    return
                }
                is OriginVerificationResult.Verified -> {
                    resolvedOrigin = verification.resolved
                    clientDataHash = pkOpt.clientDataHash
                    requestOptions = parsed
                }
            }
        } else {
            finishCanceled()
            return
        }

        lifecycleScope.launch {
            try {
                val origin = resolvedOrigin
                if (origin is ResolvedPasskeyOrigin.NativeApp) {
                    callingAppLabel = withContext(Dispatchers.IO) { resolveAppLabel(origin.packageName) }
                }
                loadAuthStateAndPrompt()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                when (flow) {
                    RequestFlow.CREATE -> finishWithCreateError(CreateCredentialUnknownException("Initialization failed"))
                    RequestFlow.GET -> finishWithGetError(GetCredentialUnknownException("Initialization failed"))
                }
            }
        }

        setContent {
            val isDark = settings.themeMode == "dark"
            val strings = AppLanguage.fromCode(settings.appLanguage).strings
            LaunchedEffect(showPinSheet, isBiometricPromptActive, isAuthPassed, settings.allowScreenshot, isDark) {
                applyScreenshotPolicy()
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                insetsController.isAppearanceLightStatusBars = false
                insetsController.isAppearanceLightNavigationBars = !isDark
            }
            CompositionLocalProvider(LocalAppStrings provides strings) {
                LaClaveTheme(isDark = isDark, fontSizeMode = settings.fontSizeMode) {
                    BackHandler(enabled = !isClosingSheet && !isSubmitting && !isAuthenticatingVault && !pinDialogState.isVerifying) {
                        cancelAndReturnException()
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (showPinSheet && !isAuthPassed) {
                            AutofillBottomPinSheet(
                                state = pinDialogState,
                                isDark = isDark,
                                pinLength = settings.pinLength,
                                shuffleEnabled = settings.shuffleKeypadEnabled,
                                isLockedOut = isLockedOut,
                                remainingSeconds = lockoutRemainingSeconds,
                                cancelLabel = if (flow == RequestFlow.CREATE) strings.passkeyCancelCreate else strings.passkeyCancelSignIn,
                                showDefaultPinHint = showDefaultPinHint,
                                visible = !isClosingSheet,
                                onDismiss = { cancelAndReturnException() },
                                onPinComplete = ::submitPinInput
                            )
                        }

                        val activeOrigin = resolvedOrigin
                        if (isAuthPassed && activeOrigin != null) {
                            when (flow) {
                                RequestFlow.CREATE -> {
                                    val opts = creationOptions
                                    if (opts != null) {
                                        PasskeyCreateConfirmOverlay(
                                            isDark = isDark,
                                            resolvedOrigin = activeOrigin,
                                            callingAppLabel = callingAppLabel,
                                            userName = opts.user.name,
                                            userDisplayName = opts.user.displayName,
                                            candidateNotes = candidateNotes,
                                            selectedNoteId = selectedNoteId,
                                            isSubmitting = isSubmitting,
                                            visible = !isClosingSheet,
                                            onSelectNoteId = { selectedNoteId = it },
                                            onConfirm = ::confirmCreatePasskey,
                                            onDismiss = { cancelAndReturnException() }
                                        )
                                    }
                                }
                                RequestFlow.GET -> {
                                    if (matchedPasskeys.isNotEmpty()) {
                                        PasskeyPickerOverlay(
                                            isDark = isDark,
                                            resolvedOrigin = activeOrigin,
                                            callingAppLabel = callingAppLabel,
                                            candidates = matchedPasskeys,
                                            noteTitleById = noteTitleById,
                                            originMismatchWarning = originMismatchWarning,
                                            isSubmitting = isSubmitting,
                                            visible = !isClosingSheet,
                                            onSelectCredential = ::confirmSignInWithCredential,
                                            onDismiss = { cancelAndReturnException() }
                                        )
                                    }
                                }
                            }
                        }

                        FloatingAlertBanner(alert = alertBanner)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        candidateNotes = emptyList()
        matchedPasskeys = emptyList()
        matchedEntitiesById = emptyMap()
        noteTitleById = emptyMap()
        AesGcmCipher.wipe(clientDataHash)
        clientDataHash = null
        super.onDestroy()
    }

    override suspend fun onVaultAuthenticated() {
        val origin = resolvedOrigin ?: run {
            finishCanceled()
            return
        }
        if (app.prefsRepo.getKeyWrap() == null) {
            showAlert(AppStringsRegistry.current.toastKeyMissingRestore, AlertSeverity.ERROR)
            delay(1100L)
            finishCanceled()
            return
        }

        when (flow) {
            RequestFlow.CREATE -> handleAuthenticatedCreate(origin)
            RequestFlow.GET -> handleAuthenticatedGet(origin)
        }
    }

    private suspend fun handleAuthenticatedCreate(origin: ResolvedPasskeyOrigin) {
        val opts = creationOptions ?: run {
            finishCanceled()
            return
        }
        try {
            val (hasExcluded, matchingNotes) = withEphemeralDek { dek ->
                val rpIdHash = VaultCryptoMapper.computePasskeyRpIdHash(dek, origin.rpId)
                val existingForRp = app.database.passkeyCredentialDao().findByRpIdHash(rpIdHash)
                val excludedHit = opts.excludeCredentialIds.isNotEmpty() &&
                    existingForRp.any { it.credentialId in opts.excludeCredentialIds }
                if (excludedHit) {
                    return@withEphemeralDek true to emptyList<PassNoteDto>()
                }

                val entities = app.database.vaultDao().getActiveEntries()
                val urisByEntryId = app.database.vaultEntryUriDao().getAllUris().groupBy { it.entryId }
                // 仅按需解密标题、账号与绑定 URI，绝不解密全库密码、备注与 TOTP 密钥
                val decryptedNotes = entities.mapNotNull { entity ->
                    runCatching {
                        val uris = urisByEntryId[entity.id].orEmpty().mapNotNull { row ->
                            runCatching { VaultCryptoMapper.decryptUriValue(row, dek) }.getOrNull()
                        }.distinct()
                        PassNoteDto(
                            id = entity.id,
                            title = VaultCryptoMapper.decryptField(dek, entity.titleEnc),
                            category = entity.categoryName,
                            color = entity.colorHex,
                            account = VaultCryptoMapper.decryptField(dek, entity.accountEnc),
                            password = null,
                            extra = null,
                            updatedAt = entity.updatedAt,
                            uris = uris,
                            totpUri = null
                        )
                    }.getOrNull()
                }
                val matched = findMatchingNotesForRp(decryptedNotes, origin)
                false to matched
            }

            if (isClosingSheet || isFinishing) return
            if (hasExcluded) {
                showAlert(AppStringsRegistry.current.passkeyDuplicateExistsToast, AlertSeverity.INFO)
                delay(900L)
                finishWithCreateError(
                    CreatePublicKeyCredentialDomException(InvalidStateError(), "Credential already excluded")
                )
                return
            }

            candidateNotes = matchingNotes
            selectedNoteId = matchingNotes.firstOrNull()?.id
            showPinSheet = false
            isAuthPassed = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            showAlert(AppStringsRegistry.current.toastDecryptVaultFailed, AlertSeverity.ERROR)
            delay(1100L)
            finishWithCreateError(CreateCredentialUnknownException("Vault access failed"))
        }
    }

    private fun confirmCreatePasskey() {
        if (isSubmitting || isClosingSheet || isFinishing) return
        val origin = resolvedOrigin ?: return
        val opts = creationOptions ?: return
        isSubmitting = true

        lifecycleScope.launch {
            val privateKeyRef = AtomicReference<ByteArray?>(null)
            try {
                val created = withContext(Dispatchers.Default) {
                    val mat = PasskeyCryptoEngine.createPasskey(
                        options = opts,
                        resolvedRpId = origin.rpId,
                        origin = origin.origin,
                        androidPackageName = (origin as? ResolvedPasskeyOrigin.NativeApp)?.packageName,
                        clientDataHash = clientDataHash
                    )
                    privateKeyRef.set(mat.privateKeyPkcs8)
                    mat
                }

                val (saved, replacedIds) = withEphemeralDek { dek ->
                    val rpIdHash = VaultCryptoMapper.computePasskeyRpIdHash(dek, origin.rpId)
                    val entity = VaultCryptoMapper.toPasskeyEntity(
                        credentialIdBase64Url = created.credentialIdBase64Url,
                        entryId = selectedNoteId,
                        rpId = origin.rpId,
                        rpName = opts.rp.name.ifBlank { origin.rpId },
                        userHandleBase64Url = opts.user.idBase64Url,
                        userName = opts.user.name,
                        userDisplayName = opts.user.displayName,
                        privateKeyPkcs8 = created.privateKeyPkcs8,
                        origin = (origin as? ResolvedPasskeyOrigin.NativeApp)?.origin,
                        dekBytes = dek,
                        algorithm = created.algorithm,
                        signCount = 0L,
                        createdAt = System.currentTimeMillis(),
                        lastUsedAt = 0L
                    )
                    val replaced = app.vaultRepo.saveCreatedPasskeyAtomically(
                        dekBytes = dek,
                        entity = entity,
                        rpIdHash = rpIdHash,
                        userHandleBase64Url = opts.user.idBase64Url
                    )
                    created.registrationResponseJson to replaced
                }

                if (replacedIds.isNotEmpty()) {
                    runCatching {
                        app.prefsRepo.updateSettings { settings ->
                            val nextHistory = settings.unlinkedPasskeyHistory - replacedIds.toSet()
                            if (nextHistory != settings.unlinkedPasskeyHistory) {
                                settings.copy(unlinkedPasskeyHistory = nextHistory)
                            } else settings
                        }
                    }
                }
                runCatching { app.prefsRepo.markFirstSetupCompleted() }
                runCatching { app.vaultRepo.refreshAllFromDiskIfUnlocked() }

                val reply = Intent()
                PendingIntentHandler.setCreateCredentialResponse(
                    reply,
                    CreatePublicKeyCredentialResponse(saved)
                )
                finishWithoutTransition(Activity.RESULT_OK, reply)
            } catch (e: PasskeyNotSupportedAlgorithmException) {
                finishWithCreateError(
                    CreatePublicKeyCredentialDomException(NotSupportedError(), e.message)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                isSubmitting = false
                showAlert(AppStringsRegistry.current.passkeyCreateFailedToast, AlertSeverity.ERROR)
            } finally {
                AesGcmCipher.wipe(privateKeyRef.getAndSet(null))
            }
        }
    }

    private suspend fun handleAuthenticatedGet(origin: ResolvedPasskeyOrigin) {
        val opts = requestOptions ?: run {
            finishCanceled()
            return
        }
        if (opts.hasAllowCredentials && opts.allowCredentialIds.isEmpty()) {
            showAlert(AppStringsRegistry.current.passkeyNoMatchingToast, AlertSeverity.INFO)
            delay(900L)
            finishWithGetError(NoCredentialException("No matching passkey"))
            return
        }
        try {
            val (dtos, entityMap, titles) = withEphemeralDek { dek ->
                val rpIdHash = VaultCryptoMapper.computePasskeyRpIdHash(dek, origin.rpId)
                val allForRp = app.database.passkeyCredentialDao().findByRpIdHash(rpIdHash)
                val filtered = if (!opts.hasAllowCredentials) {
                    allForRp
                } else {
                    allForRp.filter { it.credentialId in opts.allowCredentialIds }
                }
                val decryptedDtos = filtered.mapNotNull { VaultCryptoMapper.toPasskeyDto(it, dek) }
                val linkedIds = decryptedDtos.mapNotNull { it.entryId }.toSet()
                val titleMap = if (linkedIds.isEmpty()) {
                    emptyMap()
                } else {
                    app.database.vaultDao().getActiveEntries()
                        .filter { it.id in linkedIds }
                        .associate { entry ->
                            entry.id to runCatching { VaultCryptoMapper.decryptField(dek, entry.titleEnc) }
                                .getOrDefault("")
                        }
                        .filterValues { it.isNotBlank() }
                }
                Triple(decryptedDtos, filtered.associateBy { it.credentialId }, titleMap)
            }

            if (isClosingSheet || isFinishing) return
            if (dtos.isEmpty()) {
                showAlert(AppStringsRegistry.current.passkeyNoMatchingToast, AlertSeverity.INFO)
                delay(900L)
                finishWithGetError(NoCredentialException("No matching passkey"))
                return
            }

            matchedEntitiesById = entityMap
            noteTitleById = titles

            val nativeOrigin = origin as? ResolvedPasskeyOrigin.NativeApp
            val needsOriginConfirm = nativeOrigin != null && dtos.any { pk ->
                pk.origin.isNullOrBlank() || pk.origin != nativeOrigin.origin
            }

            if (dtos.size == 1 && !needsOriginConfirm) {
                isSubmitting = true
                signAndReturnAssertion(
                    credential = dtos.first(),
                    origin = origin,
                    opts = opts,
                    bindNativeOriginOnSuccess = false,
                    finishOnError = true
                )
                return
            }

            matchedPasskeys = dtos
            originMismatchWarning = needsOriginConfirm
            showPinSheet = false
            isAuthPassed = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            showAlert(AppStringsRegistry.current.toastDecryptVaultFailed, AlertSeverity.ERROR)
            delay(1100L)
            finishWithGetError(GetCredentialUnknownException("Vault access failed"))
        }
    }

    private fun confirmSignInWithCredential(credential: PasskeyCredentialDto) {
        if (isSubmitting || isClosingSheet || isFinishing) return
        val origin = resolvedOrigin ?: return
        val opts = requestOptions ?: return
        isSubmitting = true
        lifecycleScope.launch {
            val shouldBindOrigin = origin is ResolvedPasskeyOrigin.NativeApp && credential.origin.isNullOrBlank()
            signAndReturnAssertion(
                credential = credential,
                origin = origin,
                opts = opts,
                bindNativeOriginOnSuccess = shouldBindOrigin,
                finishOnError = false
            )
        }
    }

    private suspend fun signAndReturnAssertion(
        credential: PasskeyCredentialDto,
        origin: ResolvedPasskeyOrigin,
        opts: WebAuthnRequestOptions,
        bindNativeOriginOnSuccess: Boolean,
        finishOnError: Boolean
    ) {
        val entity = matchedEntitiesById[credential.credentialId] ?: run {
            finishWithGetError(NoCredentialException("Credential disappeared"))
            return
        }
        try {
            val assertionJson = withEphemeralDek { dek ->
                val pkcs8 = VaultCryptoMapper.decryptPasskeyPrivateKeyPkcs8(entity, dek)
                try {
                    val json = PasskeyCryptoEngine.signAssertion(
                        credentialIdBase64Url = credential.credentialId,
                        userHandleBase64Url = credential.userHandle,
                        privateKeyPkcs8 = pkcs8,
                        challengeBase64Url = opts.challengeBase64Url,
                        resolvedRpId = origin.rpId,
                        origin = origin.origin,
                        androidPackageName = (origin as? ResolvedPasskeyOrigin.NativeApp)?.packageName,
                        clientDataHash = clientDataHash,
                        algorithm = credential.algorithm
                    )
                    val originEnc = if (bindNativeOriginOnSuccess && origin is ResolvedPasskeyOrigin.NativeApp) {
                        VaultCryptoMapper.encryptField(dek, origin.origin)
                    } else null
                    val nextSignCount = if (credential.signCount < Long.MAX_VALUE) {
                        (credential.signCount + 1L).coerceAtLeast(1L)
                    } else Long.MAX_VALUE
                    runCatching {
                        app.vaultRepo.recordPasskeyUsageAtomically(
                            credentialId = credential.credentialId,
                            signCount = nextSignCount,
                            lastUsedAt = System.currentTimeMillis(),
                            originEnc = originEnc
                        )
                    }
                    json
                } finally {
                    AesGcmCipher.wipe(pkcs8)
                }
            }

            runCatching { app.vaultRepo.refreshAllFromDiskIfUnlocked() }

            val reply = Intent()
            PendingIntentHandler.setGetCredentialResponse(
                reply,
                GetCredentialResponse(PublicKeyCredential(assertionJson))
            )
            finishWithoutTransition(Activity.RESULT_OK, reply)
        } catch (e: PasskeyNotSupportedAlgorithmException) {
            isSubmitting = false
            finishWithGetError(
                GetPublicKeyCredentialDomException(NotSupportedError(), e.message)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            isSubmitting = false
            showAlert(AppStringsRegistry.current.passkeySignInFailedToast, AlertSeverity.ERROR)
            if (finishOnError || !isAuthPassed) {
                delay(900L)
                finishWithGetError(GetCredentialUnknownException("Passkey signing failed"))
            }
        }
    }

    private fun findMatchingNotesForRp(
        notes: List<PassNoteDto>,
        origin: ResolvedPasskeyOrigin
    ): List<PassNoteDto> {
        val targetRpId = origin.rpId
        val targetPkg = (origin as? ResolvedPasskeyOrigin.NativeApp)?.packageName
        val rpBrand = UriNormalizer.extractSafeBaseDomain(targetRpId)?.substringBefore('.')
            ?: targetRpId.substringBefore('.')
        val scored = mutableListOf<Pair<Int, PassNoteDto>>()
        for (note in notes) {
            val uriHit = note.uris.any { raw ->
                val webHost = UriNormalizer.normalizeWebUri(raw)?.host
                val appPkg = UriNormalizer.extractPackageName(raw)
                (webHost != null && (webHost == targetRpId || webHost.endsWith(".$targetRpId") || targetRpId.endsWith(".$webHost"))) ||
                    (targetPkg != null && appPkg != null && appPkg.equals(targetPkg, ignoreCase = true))
            }
            val titleHit = rpBrand.length >= 3 && note.title.contains(rpBrand, ignoreCase = true)
            val score = when {
                uriHit && titleHit -> 100
                uriHit -> 80
                titleHit -> 40
                else -> 0
            }
            if (score > 0) {
                scored.add(score to note)
            }
        }
        return scored.sortedByDescending { it.first }.take(6).map { it.second }
    }

    private fun cancelAndReturnException() {
        if (isSubmitting || isAuthenticatingVault || pinDialogState.isVerifying || isFinishing) return
        cancelWithSheetAnimation {
            finishCanceled()
        }
    }

    private fun finishCanceled() {
        when (flow) {
            RequestFlow.CREATE -> finishWithCreateError(CreateCredentialCancellationException("User cancelled"))
            RequestFlow.GET -> finishWithGetError(GetCredentialCancellationException("User cancelled"))
        }
    }

    private fun finishWithCreateError(exception: CreateCredentialException) {
        val reply = Intent()
        PendingIntentHandler.setCreateCredentialException(reply, exception)
        finishWithoutTransition(Activity.RESULT_OK, reply)
    }

    private fun finishWithGetError(exception: GetCredentialException) {
        val reply = Intent()
        PendingIntentHandler.setGetCredentialException(reply, exception)
        finishWithoutTransition(Activity.RESULT_OK, reply)
    }
}
