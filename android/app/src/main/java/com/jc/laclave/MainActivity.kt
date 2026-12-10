package com.jc.laclave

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
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.security.BiometricAuthHelper
import com.jc.laclave.core.security.SecureClipboardManager
import com.jc.laclave.ui.LaClaveRootScreen
import com.jc.laclave.ui.state.CryptoDialogMode
import com.jc.laclave.ui.state.LaClaveUiState
import com.jc.laclave.ui.state.LaClaveViewModel
import com.jc.laclave.ui.state.PinModalMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * 纯原生 Compose 入口 Activity（继承 FragmentActivity 以支持 BiometricPrompt）
 */
class MainActivity : FragmentActivity() {

    private val viewModel: LaClaveViewModel by viewModels()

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
                viewModel.finishExportResult(success = false, errorMsg = "导出失败: ${e.message ?: "存储异常"}")
            }
        }

    private val openBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val raw = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                    it.readText()
                } ?: ""
                val trimmed = raw.trim()
                if (trimmed.startsWith("[") || (trimmed.startsWith("{") && !trimmed.contains("\"laclave_vault_backup\""))) {
                    val parsed = runCatching { CryptoJson.compact.decodeFromString<JsonElement>(trimmed) }.getOrNull()
                    if (parsed is JsonArray) {
                        viewModel.showAlert("❌ 拒绝导入：该文件未加密！", isBottom = true)
                        return@registerForActivityResult
                    }
                }
                viewModel.openCryptoDialog(CryptoDialogMode.IMPORT, raw)
            } catch (e: Exception) {
                viewModel.showAlert("读取文件失败: ${e.message ?: "未知错误"}", isBottom = true)
            }
        }

    private val activityLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) = viewModel.autoLock.onAppForeground()
        override fun onStop(owner: LifecycleOwner) = viewModel.autoLock.onAppBackground()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition { !viewModel.uiState.value.isMigrationReady }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        viewModel.onRequestAppExit = { finishAndRemoveTask() }
        // 仅绑定 MainActivity 自身生命周期，避免 Autofill 透明认证窗触发前台误锁
        lifecycle.addObserver(activityLifecycleObserver)

        val appVersion = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.2.5"
        }.getOrDefault("1.2.5")

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(
                uiState.isAuthPassed,
                uiState.visiblePasswordIds,
                uiState.isEditorOpen,
                uiState.settings.allowScreenshot,
                uiState.settings.themeMode
            ) {
                applyScreenshotAndSystemBarPolicy(uiState)
            }

            LaClaveRootScreen(
                state = uiState,
                viewModel = viewModel,
                appVersion = appVersion,
                onRequestBiometric = {
                    BiometricAuthHelper.authenticate(
                        activity = this,
                        onSuccess = viewModel::onBiometricAuthenticated,
                        onFallbackToPin = { viewModel.openPinDialog(PinModalMode.VERIFY_LAUNCH) }
                    )
                },
                onRequestCreateExportFile = { suggestedName ->
                    createBackupLauncher.launch(suggestedName)
                },
                onRequestOpenImportFile = {
                    viewModel.autoLock.isSystemIntentActive = true
                    openBackupLauncher.launch(arrayOf("*/*"))
                },
                onExitApp = { finishAndRemoveTask() }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        SecureClipboardManager.checkAndClearExpiredClipboard(this)
        viewModel.refreshLockoutOnResume()
    }

    override fun onStop() {
        applyScreenshotAndSystemBarPolicy(viewModel.uiState.value)
        super.onStop()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        viewModel.onUserActivity()
        return super.dispatchTouchEvent(ev)
    }

    private fun applyScreenshotAndSystemBarPolicy(state: LaClaveUiState) {
        // 锁定态无条件屏蔽截屏与最近任务缩略图；明文密码展开或打开包含明文的编辑器时遵守截屏开关
        val shouldBlockScreenshot = !state.isAuthPassed ||
            (!state.settings.allowScreenshot && (state.visiblePasswordIds.isNotEmpty() || state.isEditorOpen))
        if (shouldBlockScreenshot) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!shouldBlockScreenshot)
        }
        val lightIcons = !state.isAuthPassed || state.settings.themeMode == "dark"
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = !lightIcons
        insetsController.isAppearanceLightNavigationBars = !lightIcons
    }

    override fun onDestroy() {
        lifecycle.removeObserver(activityLifecycleObserver)
        viewModel.onRequestAppExit = null
        super.onDestroy()
    }
}
