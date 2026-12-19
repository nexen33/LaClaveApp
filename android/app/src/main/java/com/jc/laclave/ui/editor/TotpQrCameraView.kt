package com.jc.laclave.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Outline
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpConfig
import com.jc.laclave.ui.i18n.AppStringsRegistry
import kotlinx.coroutines.android.awaitFrame
import zxingcpp.BarcodeReader
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.math.max

/**
 * 纯离线 CameraX + zxing-cpp 单条 TOTP 二维码取景器：
 * - 委派至 [TotpRawQrCameraView]，保持编辑抽屉零回归
 */
@Composable
fun TotpQrCameraView(
    isActive: Boolean,
    isAuthPassed: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    maskColor: Color = Color.Transparent,
    onTotpScanned: (TotpConfig) -> Unit,
    onScanNotice: (String) -> Unit
) {
    val latestOnScanned by rememberUpdatedState(onTotpScanned)
    val latestOnNotice by rememberUpdatedState(onScanNotice)
    val lastNoticeMs = remember { AtomicLong(0L) }

    TotpRawQrCameraView(
        isActive = isActive,
        isAuthPassed = isAuthPassed,
        modifier = modifier,
        cornerRadius = cornerRadius,
        maskColor = maskColor,
        onQrTextDetected = { rawText ->
            val config = OtpAuthParser.parseOtpAuthUri(rawText)
            if (config != null) {
                latestOnScanned(config)
                true
            } else {
                val now = System.currentTimeMillis()
                val prev = lastNoticeMs.get()
                if (now - prev >= 2000L && lastNoticeMs.compareAndSet(prev, now)) {
                    val msg = if (rawText.startsWith("otpauth-migration://", ignoreCase = true)) {
                        AppStringsRegistry.current.totpQrMigrationHintError
                    } else {
                        AppStringsRegistry.current.totpQrInvalidError
                    }
                    latestOnNotice(msg)
                }
                false
            }
        },
        onCameraError = { latestOnNotice(it) }
    )
}

/**
 * 通用纯离线 CameraX + zxing-cpp 二维码取景器：
 * - 使用 TextureView (COMPATIBLE) 避免圆角容器/抽屉内 SurfaceView 裁切穿透
 * - 硬门禁绑定 isActive && isAuthPassed 与宿主生命周期，锁屏/退后台/命中即刻 unbindAll 释放相机
 * - [onQrTextDetected] 在主线程回调，返回 true 表示消费完毕立即停止扫描，返回 false 表示继续扫描（如多批迁移码）
 */
@Composable
fun TotpRawQrCameraView(
    isActive: Boolean,
    isAuthPassed: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    maskColor: Color = Color.Transparent,
    onQrTextDetected: (String) -> Boolean,
    onCameraError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cornerRadiusPx = with(LocalDensity.current) { cornerRadius.toPx() }
    val latestOnDetected by rememberUpdatedState(onQrTextDetected)
    val latestOnError by rememberUpdatedState(onCameraError)
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    var mountAfterFrame by remember { mutableStateOf(false) }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var rebindNonce by remember { mutableStateOf(0) }

    LaunchedEffect(isActive, isAuthPassed) {
        if (isActive && isAuthPassed) {
            awaitFrame()
            mountAfterFrame = true
        } else {
            mountAfterFrame = false
            boundProvider?.unbindAll()
        }
    }

    DisposableEffect(lifecycleOwner) {
        var wasPaused = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    wasPaused = true
                    boundProvider?.unbindAll()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPaused) {
                        wasPaused = false
                        rebindNonce++
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            boundProvider?.unbindAll()
            boundProvider = null
        }
    }

    if (!mountAfterFrame || !isActive || !isAuthPassed) return

    val previewView = remember(context, cornerRadiusPx) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                }
            }
            clipToOutline = true
        }
    }

    LaunchedEffect(lifecycleOwner, previewView, isActive, isAuthPassed, rebindNonce) {
        val cameraExecutor = Executors.newSingleThreadExecutor()
        var imageAnalysisUseCase: ImageAnalysis? = null
        var cameraProvider: ProcessCameraProvider? = null
        try {
            val consumed = AtomicBoolean(false)
            val lastText = AtomicReference<String?>(null)
            val lastTextMs = AtomicLong(0L)
            val reader = BarcodeReader(
                BarcodeReader.Options(
                    formats = setOf(BarcodeReader.Format.QR_CODE),
                    tryHarder = true,
                    tryRotate = true,
                    tryInvert = true
                )
            )

            cameraProvider = runCatching { context.awaitCameraProvider() }.getOrElse {
                mainExecutor.execute {
                    latestOnError(AppStringsRegistry.current.totpCameraStartError)
                }
                return@LaunchedEffect
            }
            boundProvider = cameraProvider

            val previewUseCase = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            imageAnalysisUseCase = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { analysis ->
                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                        imageProxy.use { proxy ->
                            if (consumed.get()) return@use
                            val rawText = runCatching {
                                reader.read(proxy).firstOrNull()?.text?.trim()
                            }.getOrNull()
                            if (rawText.isNullOrEmpty()) return@use

                            val now = System.currentTimeMillis()
                            if (rawText == lastText.get() && now - lastTextMs.get() < 1500L) {
                                return@use
                            }
                            lastText.set(rawText)
                            lastTextMs.set(now)

                            mainExecutor.execute {
                                if (consumed.get()) return@execute
                                val shouldStop = latestOnDetected(rawText)
                                if (shouldStop && consumed.compareAndSet(false, true)) {
                                    cameraProvider?.unbindAll()
                                }
                            }
                        }
                    }
                }

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    previewUseCase,
                    imageAnalysisUseCase
                )
                kotlinx.coroutines.awaitCancellation()
            } catch (err: kotlinx.coroutines.CancellationException) {
                throw err
            } catch (_: Exception) {
                mainExecutor.execute {
                    latestOnError(AppStringsRegistry.current.totpCameraBindError)
                }
            }
        } finally {
            imageAnalysisUseCase?.clearAnalyzer()
            cameraProvider?.unbindAll()
            if (boundProvider === cameraProvider) {
                boundProvider = null
            }
            cameraExecutor.shutdown()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            boundProvider?.unbindAll()
        }
    }

    val maskPath = remember { Path() }
    Box(modifier = modifier) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )
        if (maskColor != Color.Transparent && cornerRadiusPx > 0f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                maskPath.reset()
                maskPath.fillType = PathFillType.EvenOdd
                maskPath.addRect(Rect(-1f, -1f, size.width + 1f, size.height + 1f))
                appendG2SquircleRectPath(
                    path = maskPath,
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    radius = cornerRadiusPx
                )
                drawPath(path = maskPath, color = maskColor)
            }
        }
    }
}

/**
 * 精确 G2 连续超椭圆（Apple Continuous Corner / Squircle）闭合路径：
 * 每角由两段对称三次贝塞尔曲线在 45° 顶点 (0.27R, 0.27R) 平滑衔接，
 * 起止控制点严格共线于直线边，使切点曲率 κ ≡ 0，彻底消除标准圆弧在纯黑取景框上的 G1 折肩感。
 */
fun appendG2SquircleRectPath(
    path: Path,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    radius: Float
) {
    val w = (right - left).coerceAtLeast(0f)
    val h = (bottom - top).coerceAtLeast(0f)
    if (w <= 0f || h <= 0f) return
    val maxExtent = minOf(w, h) / 2f
    val r = radius.coerceAtLeast(0f).coerceAtMost(maxExtent / 1.40f)
    val d = 1.40f * r
    val c1 = 0.84f * r
    val c2 = 0.54f * r
    val m = 0.27f * r

    path.moveTo(left + d, top)
    // 顶边 -> 右上角
    path.lineTo(right - d, top)
    path.cubicTo(right - c1, top, right - c2, top, right - m, top + m)
    path.cubicTo(right, top + c2, right, top + c1, right, top + d)
    // 右边 -> 右下角
    path.lineTo(right, bottom - d)
    path.cubicTo(right, bottom - c1, right, bottom - c2, right - m, bottom - m)
    path.cubicTo(right - c2, bottom, right - c1, bottom, right - d, bottom)
    // 底边 -> 左下角
    path.lineTo(left + d, bottom)
    path.cubicTo(left + c1, bottom, left + c2, bottom, left + m, bottom - m)
    path.cubicTo(left, bottom - c2, left, bottom - c1, left, bottom - d)
    // 左边 -> 左上角
    path.lineTo(left, top + d)
    path.cubicTo(left, top + c1, left, top + c2, left + m, top + m)
    path.cubicTo(left + c2, top, left + c1, top, left + d, top)
    path.close()
}

/**
 * 与 [appendG2SquircleRectPath] 完全同源的 G2 连续四角定位框路径，确保角标与取景框在任意角度严格等距平行
 */
fun buildG2CornerBracketsPath(
    path: Path,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    radius: Float,
    armLen: Float
) {
    path.reset()
    val w = (right - left).coerceAtLeast(0f)
    val h = (bottom - top).coerceAtLeast(0f)
    if (w <= 0f || h <= 0f) return
    val maxExtent = minOf(w, h) / 2f
    val r = radius.coerceAtLeast(0f).coerceAtMost(maxExtent / 1.40f)
    val d = 1.40f * r
    val c1 = 0.84f * r
    val c2 = 0.54f * r
    val m = 0.27f * r
    val arm = armLen.coerceAtMost((maxExtent - d).coerceAtLeast(0f))

    // 左上角
    path.moveTo(left, top + d + arm)
    path.lineTo(left, top + d)
    path.cubicTo(left, top + c1, left, top + c2, left + m, top + m)
    path.cubicTo(left + c2, top, left + c1, top, left + d, top)
    path.lineTo(left + d + arm, top)

    // 右上角
    path.moveTo(right - d - arm, top)
    path.lineTo(right - d, top)
    path.cubicTo(right - c1, top, right - c2, top, right - m, top + m)
    path.cubicTo(right, top + c2, right, top + c1, right, top + d)
    path.lineTo(right, top + d + arm)

    // 右下角
    path.moveTo(right, bottom - d - arm)
    path.lineTo(right, bottom - d)
    path.cubicTo(right, bottom - c1, right, bottom - c2, right - m, bottom - m)
    path.cubicTo(right - c2, bottom, right - c1, bottom, right - d, bottom)
    path.lineTo(right - d - arm, bottom)

    // 左下角
    path.moveTo(left + d + arm, bottom)
    path.lineTo(left + d, bottom)
    path.cubicTo(left + c1, bottom, left + c2, bottom, left + m, bottom - m)
    path.cubicTo(left, bottom - c2, left, bottom - c1, left, bottom - d)
    path.lineTo(left, bottom - d - arm)
}

/**
 * 魔数探测是否为 PNG / JPEG / WebP / BMP 图片字节流
 */
fun isSupportedQrImageBytes(bytes: ByteArray): Boolean {
    if (bytes.size < 12) return false
    val isPng = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
    val isJpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
    val isWebp = bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() &&
        bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() &&
        bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() &&
        bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte()
    val isBmp = bytes[0] == 0x42.toByte() && bytes[1] == 0x4D.toByte()
    return isPng || isJpeg || isWebp || isBmp
}

/**
 * 纯离线从图片字节流解码二维码文本（零网络/零 GMS，两阶段降采样防 OOM，finally 即时 recycle）
 */
fun decodeQrTextFromImageBytes(bytes: ByteArray): String? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    val maxDim = max(bounds.outWidth, bounds.outHeight)
    while (maxDim / sampleSize > 2048) {
        sampleSize *= 2
    }

    val decodeOptions = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions) ?: return null
    return try {
        val reader = BarcodeReader(
            BarcodeReader.Options(
                formats = setOf(BarcodeReader.Format.QR_CODE),
                tryHarder = true,
                tryRotate = true,
                tryInvert = true,
                tryDownscale = true
            )
        )
        reader.read(bitmap).firstOrNull()?.text?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    } finally {
        bitmap.recycle()
    }
}

private suspend fun Context.awaitCameraProvider(): ProcessCameraProvider =
    suspendCoroutine { continuation ->
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { continuation.resume(it) }
                    .onFailure { err ->
                        continuation.resumeWith(Result.failure(err))
                    }
            },
            ContextCompat.getMainExecutor(this)
        )
    }
