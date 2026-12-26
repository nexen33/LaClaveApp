package com.jc.laclave

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.security.BiometricAuthHelper
import com.jc.laclave.core.security.SecureClipboardManager
import com.jc.laclave.core.totp.TotpExchangeService
import com.jc.laclave.core.totp.TotpImportSource
import com.jc.laclave.data.backup.OpenVaultExportFormat
import com.jc.laclave.ui.LaClaveRootScreen
import com.jc.laclave.ui.i18n.AppStringsRegistry
import com.jc.laclave.ui.state.AlertSeverity
import com.jc.laclave.ui.state.CryptoDialogMode
import com.jc.laclave.ui.state.LaClaveUiState
import com.jc.laclave.ui.state.LaClaveViewModel
import com.jc.laclave.ui.state.PinModalMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import java.io.ByteArrayOutputStream

/**
 * 纯原生 Compose 入口 Activity（继承 FragmentActivity 以支持 BiometricPrompt）
 */
class MainActivity : FragmentActivity() {

    private val viewModel: LaClaveViewModel by viewModels()
    private var pendingTotpExportEncrypted: Boolean = true
    private var pendingTotpImportSource: TotpImportSource = TotpImportSource.AUTO
    private var pendingThirdPartySource: com.jc.laclave.data.parser.ThirdPartyVaultSource =
        com.jc.laclave.data.parser.ThirdPartyVaultSource.AUTO
    private var isBiometricPromptActive by mutableStateOf(false)
    private var activeSensitiveSources by mutableStateOf<Set<String>>(emptySet())

    private val createTotpExportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val payload = viewModel.consumePendingTotpExportPayload()
            val isEncrypted = pendingTotpExportEncrypted
            if (uri == null || payload == null) {
                viewModel.finishTotpExportResult(success = false, isEncrypted = isEncrypted)
                return@registerForActivityResult
            }
            try {
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(payload)
                } ?: error("无法打开输出流")
                viewModel.finishTotpExportResult(success = true, isEncrypted = isEncrypted)
            } catch (e: Exception) {
                viewModel.finishTotpExportResult(
                    success = false,
                    isEncrypted = isEncrypted,
                    errorMsg = AppStringsRegistry.current.toastTotpExportFailed(e.message ?: "I/O")
                )
            }
        }

    private val openTotpImportLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val isImageMime = contentResolver.getType(uri)?.startsWith("image/", ignoreCase = true) == true
                val allowImageSize = isImageMime || pendingTotpImportSource == TotpImportSource.GOOGLE_AUTH
                val maxAllowed = if (allowImageSize) 20 * 1024 * 1024 else TotpExchangeService.MAX_IMPORT_BYTES
                val bytes = contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val remaining = (maxAllowed + 1) - total
                        val read = input.read(buf, 0, minOf(buf.size, remaining))
                        if (read <= 0) break
                        total += read
                        if (total > maxAllowed) {
                            val limitLabel = if (allowImageSize) "20MB" else "5MB"
                            throw IllegalArgumentException(AppStringsRegistry.current.toastFileTooLarge(limitLabel))
                        }
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                } ?: error("无法读取导入文件")
                if (isImageMime || com.jc.laclave.ui.editor.isSupportedQrImageBytes(bytes)) {
                    viewModel.handleTotpQrImageBytes(bytes, pendingTotpImportSource)
                } else {
                    viewModel.handleTotpImportBytes(bytes, pendingTotpImportSource)
                }
            } catch (e: Exception) {
                viewModel.showAlert(
                    e.message ?: AppStringsRegistry.current.toastReadFileFailed,
                    isBottom = true,
                    severity = AlertSeverity.ERROR
                )
            }
        }

    private val createBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val payload = viewModel.consumePendingExportPayload()
            if (uri == null || payload == null) {
                viewModel.finishExportResult(success = false)
                return@registerForActivityResult
            }
            try {
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(payload)
                } ?: error("无法打开输出流")
                viewModel.finishExportResult(success = true)
            } catch (e: Exception) {
                viewModel.finishExportResult(
                    success = false,
                    errorMsg = AppStringsRegistry.current.toastExportFailed(e.message ?: "I/O")
                )
            }
        }

    private val openThirdPartyImportLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            viewModel.autoLock.isSystemIntentActive = false
            if (uri == null) return@registerForActivityResult
            viewModel.handleThirdPartyImportUri(this, uri, pendingThirdPartySource)
        }

    private class LocalCreateDocumentContract(mimeType: String) :
        ActivityResultContracts.CreateDocument(mimeType) {
        override fun createIntent(context: Context, input: String): Intent {
            return super.createIntent(context, input).apply {
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            }
        }
    }

    private val createOpenExportJsonLauncher =
        registerForActivityResult(LocalCreateDocumentContract(OpenVaultExportFormat.JSON.mimeType)) { uri ->
            viewModel.autoLock.isSystemIntentActive = false
            viewModel.executeOpenFormatExportToUri(this, uri, OpenVaultExportFormat.JSON)
        }

    private val createOpenExportCsvLauncher =
        registerForActivityResult(LocalCreateDocumentContract(OpenVaultExportFormat.CSV.mimeType)) { uri ->
            viewModel.autoLock.isSystemIntentActive = false
            viewModel.executeOpenFormatExportToUri(this, uri, OpenVaultExportFormat.CSV)
        }

    private fun requestBiometricAuth(
        subtitleOverride: String? = null,
        onSuccess: () -> Unit,
        onFallbackToPin: () -> Unit,
        onCancel: (() -> Unit)? = null
    ) {
        // 严禁在后台或息屏态拉起 BiometricPrompt，防止系统丢弃回调导致原子锁永久卡死
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
        isBiometricPromptActive = true
        applyScreenshotAndSystemBarPolicy(viewModel.uiState.value)
        BiometricAuthHelper.authenticate(
            activity = this,
            subtitleOverride = subtitleOverride,
            onSuccess = {
                isBiometricPromptActive = false
                onSuccess()
            },
            onFallbackToPin = {
                isBiometricPromptActive = false
                onFallbackToPin()
            },
            onCancel = if (onCancel != null) {
                {
                    isBiometricPromptActive = false
                    onCancel()
                }
            } else null
        )
    }

    private val openBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val maxAllowed = com.jc.laclave.data.backup.BackupCryptoService.MAX_BACKUP_IMPORT_BYTES
                val bytes = contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val remaining = (maxAllowed + 1) - total
                        val read = input.read(buf, 0, minOf(buf.size, remaining))
                        if (read <= 0) break
                        total += read
                        if (total > maxAllowed) {
                            throw IllegalArgumentException(AppStringsRegistry.current.toastFileTooLarge("10MB"))
                        }
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                } ?: ByteArray(0)
                val raw = bytes.toString(Charsets.UTF_8)
                val trimmed = raw.trim()
                if (trimmed.startsWith("[") || (trimmed.startsWith("{") && !trimmed.contains("\"laclave_vault_backup\""))) {
                    val parsed = runCatching { CryptoJson.compact.decodeFromString<JsonElement>(trimmed) }.getOrNull()
                    if (parsed is JsonArray) {
                        viewModel.showAlert(
                            AppStringsRegistry.current.toastImportUnencryptedRejected,
                            isBottom = true,
                            severity = AlertSeverity.ERROR
                        )
                        return@registerForActivityResult
                    }
                }
                viewModel.openCryptoDialog(CryptoDialogMode.IMPORT, raw)
            } catch (e: Exception) {
                viewModel.showAlert(
                    "${AppStringsRegistry.current.toastReadFileFailed}: ${e.message ?: "I/O"}",
                    isBottom = true,
                    severity = AlertSeverity.ERROR
                )
            }
        }

    private val activityLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            val st = viewModel.uiState.value
            viewModel.autoLock.onAppForeground(
                isAuthenticated = st.isAuthPassed,
                isNewEntryDrawerOpen = st.isEditorOpen && st.editingNoteId == null
            )
        }
        override fun onStop(owner: LifecycleOwner) = viewModel.autoLock.onAppBackground()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition { !viewModel.uiState.value.isMigrationReady }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { window.setHideOverlayWindows(true) }
        }
        window.decorView.filterTouchesWhenObscured = true

        viewModel.onRequestAppExit = { finishAndRemoveTask() }
        viewModel.onRequestCreateOpenExportFile = { format, suggestedName ->
            viewModel.autoLock.isSystemIntentActive = true
            try {
                when (format) {
                    OpenVaultExportFormat.JSON -> createOpenExportJsonLauncher.launch(suggestedName)
                    OpenVaultExportFormat.CSV -> createOpenExportCsvLauncher.launch(suggestedName)
                }
            } catch (_: ActivityNotFoundException) {
                viewModel.autoLock.isSystemIntentActive = false
                viewModel.cancelPendingOpenFormatExport()
                viewModel.showAlert(
                    AppStringsRegistry.current.toastNoFileManager,
                    isBottom = true,
                    severity = AlertSeverity.ERROR
                )
            }
        }
        // 仅绑定 MainActivity 自身生命周期，避免 Autofill 透明认证窗触发前台误锁
        lifecycle.addObserver(activityLifecycleObserver)

        val appVersion = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.3.5"
        }.getOrDefault("1.3.5")

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(
                uiState.isAuthPassed,
                uiState.pinDialog.isOpen,
                uiState.visiblePasswordIds,
                uiState.settings.allowScreenshot,
                uiState.settings.themeMode,
                isBiometricPromptActive,
                activeSensitiveSources
            ) {
                applyScreenshotAndSystemBarPolicy(uiState)
            }

            LaClaveRootScreen(
                state = uiState,
                viewModel = viewModel,
                appVersion = appVersion,
                onRequestBiometric = {
                    requestBiometricAuth(
                        onSuccess = { viewModel.onBiometricAuthenticated() },
                        onFallbackToPin = { viewModel.openPinDialog(PinModalMode.VERIFY_LAUNCH) }
                    )
                },
                onRequestOpenExportBiometric = {
                    requestBiometricAuth(
                        subtitleOverride = AppStringsRegistry.current.bioSubOpenExport,
                        onSuccess = { viewModel.onOpenExportBiometricSucceeded() },
                        onFallbackToPin = { viewModel.openPinDialog(PinModalMode.VERIFY_OPEN_EXPORT) },
                        onCancel = { viewModel.cancelPendingOpenFormatExport() }
                    )
                },
                onSensitiveVisibilityChanged = { source, visible ->
                    activeSensitiveSources = if (visible) {
                        activeSensitiveSources + source
                    } else {
                        activeSensitiveSources - source
                    }
                },
                onRequestCreateExportFile = { suggestedName ->
                    launchSafSafely { createBackupLauncher.launch(suggestedName) }
                },
                onRequestOpenImportFile = {
                    viewModel.autoLock.isSystemIntentActive = true
                    launchSafSafely { openBackupLauncher.launch(arrayOf("*/*")) }
                },
                onRequestCreateTotpExportFile = { suggestedName, isEncrypted ->
                    pendingTotpExportEncrypted = isEncrypted
                    launchSafSafely { createTotpExportLauncher.launch(suggestedName) }
                },
                onRequestOpenTotpImportFile = { source ->
                    pendingTotpImportSource = source
                    viewModel.autoLock.isSystemIntentActive = true
                    val mimeTypes = if (source == TotpImportSource.GOOGLE_AUTH) arrayOf("image/*") else arrayOf("*/*")
                    launchSafSafely { openTotpImportLauncher.launch(mimeTypes) }
                },
                onRequestOpenThirdPartyImportFile = { source ->
                    pendingThirdPartySource = source
                    viewModel.autoLock.isSystemIntentActive = true
                    launchSafSafely { openThirdPartyImportLauncher.launch(arrayOf("*/*")) }
                },
                onExitApp = { finishAndRemoveTask() }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        BiometricAuthHelper.resetPromptState()
        isBiometricPromptActive = false
        applyScreenshotAndSystemBarPolicy(viewModel.uiState.value, isStopping = false)
    }

    override fun onResume() {
        super.onResume()
        // 半屏系统设置/权限弹窗返回仅走 onResume 不走 onStop，回到前台即安全复位豁免标志防后续后台漏锁
        viewModel.autoLock.isSystemIntentActive = false
        SecureClipboardManager.checkAndClearExpiredClipboard(
            context = this,
            isFromBackgroundReceiver = false,
            hasWindowFocus = hasWindowFocus()
        )
        viewModel.refreshLockoutOnResume()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            if (isBiometricPromptActive) {
                BiometricAuthHelper.resetPromptState()
                isBiometricPromptActive = false
                applyScreenshotAndSystemBarPolicy(viewModel.uiState.value)
            }
            SecureClipboardManager.checkAndClearExpiredClipboard(
                context = this,
                isFromBackgroundReceiver = false,
                hasWindowFocus = true
            )
        }
    }

    override fun onStop() {
        applyScreenshotAndSystemBarPolicy(viewModel.uiState.value, isStopping = true)
        super.onStop()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev == null || (ev.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED) == 0) {
            viewModel.onUserActivity()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun applyScreenshotAndSystemBarPolicy(state: LaClaveUiState, isStopping: Boolean = false) {
        // 前台：PIN 码板与生物识别弹窗无条件防截屏；其余场景严格按「小眼睛/明文输入实际可见」+ 允许密码截屏开关裁决
        val shouldBlockForeground = state.pinDialog.isOpen ||
            isBiometricPromptActive ||
            (!state.settings.allowScreenshot &&
                (state.visiblePasswordIds.isNotEmpty() || activeSensitiveSources.isNotEmpty()))
        // 多任务后台缩略图：锁定态或关闭允许截屏时始终防泄露，不受前台锁屏页放宽影响
        val shouldBlockRecents = !state.isAuthPassed || !state.settings.allowScreenshot
        val shouldApplyFlagSecure = shouldBlockForeground ||
            (isStopping && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && shouldBlockRecents)
        if (shouldApplyFlagSecure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!shouldBlockRecents)
        }
        val lightIcons = !state.isAuthPassed || state.settings.themeMode == "dark"
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = !lightIcons
        insetsController.isAppearanceLightNavigationBars = !lightIcons
    }

    private fun launchSafSafely(block: () -> Unit) {
        try {
            block()
        } catch (_: ActivityNotFoundException) {
            viewModel.autoLock.isSystemIntentActive = false
            viewModel.showAlert(
                AppStringsRegistry.current.toastNoFileManager,
                isBottom = true,
                severity = AlertSeverity.ERROR
            )
        }
    }

    override fun onDestroy() {
        lifecycle.removeObserver(activityLifecycleObserver)
        viewModel.onRequestAppExit = null
        viewModel.onRequestCreateOpenExportFile = null
        super.onDestroy()
    }
}
