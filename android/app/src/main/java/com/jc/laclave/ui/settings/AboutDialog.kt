package com.jc.laclave.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jc.laclave.R
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.PacificoFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val OFFICIAL_RELEASES_URL = "https://github.com/nexen33/LaClaveApp/releases"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AboutDialog(
    isOpen: Boolean,
    isDark: Boolean,
    appVersion: String,
    onShowAlert: (String) -> Unit,
    onBeforeExternalJump: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!isOpen) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showChangelog by remember(isOpen) { mutableStateOf(false) }
    var isJumpingRelease by remember(isOpen) { mutableStateOf(false) }
    val invertFilter = remember(isDark) {
        if (isDark) {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        } else null
    }

    LaClaveModalContainer(
        isDark = isDark,
        onDismiss = onDismiss,
        widthFraction = 0.85f,
        maxWidth = 340.dp,
        cornerRadius = 24.dp,
        slideDownEnter = true,
        contentPadding = 25.dp,
        verticalPadding = 30.dp
    ) {
        val dimens = LocalLaClaveDimens.current
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onDoubleClick = {
                            if (isJumpingRelease) return@combinedClickable
                            isJumpingRelease = true
                            onShowAlert("即将跳转官方仓库下载页...")
                            scope.launch {
                                delay(650L)
                                onBeforeExternalJump()
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_RELEASES_URL))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                                isJumpingRelease = false
                            }
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.laclave_logo),
                    contentDescription = "La Clave Logo",
                    contentScale = ContentScale.Crop,
                    colorFilter = invertFilter,
                    modifier = Modifier
                        .size(64.dp)
                        .shadow(4.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "La Clave",
                fontFamily = PacificoFontFamily,
                fontSize = dimens.text3xl,
                fontWeight = FontWeight.Normal,
                color = if (isDark) Color.White else Color.Black
            )
            Spacer(Modifier.height(5.dp))
        }

        Spacer(Modifier.height(10.dp))

        if (!showChangelog) {
            val labelHighlight = SpanStyle(
                fontWeight = LaClaveBoldWeight,
                color = if (isDark) Color(0xFFCCCCCC) else Color(0xFF666666)
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 25.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Version: $appVersion",
                    fontSize = dimens.textSm,
                    fontWeight = LaClaveBoldWeight,
                    color = Color(0xFF8E8E93)
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(labelHighlight) { append("Native:") }
                        append(" Kotlin, Jetpack Compose\n")
                        withStyle(labelHighlight) { append("Security:") }
                        append(" Keystore AES-256-GCM, PBKDF2\n")
                        withStyle(labelHighlight) { append("Storage:") }
                        append(" Room SQLite")
                    },
                    fontSize = dimens.textXs,
                    lineHeight = dimens.textXs * 1.6f,
                    textAlign = TextAlign.Center,
                    color = Color(0xFF8E8E93)
                )
                Text(
                    text = "Salted. Hashed. Locked.",
                    fontSize = dimens.textSm,
                    fontStyle = FontStyle.Italic,
                    color = Color(0xFF8E8E93),
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .padding(bottom = 25.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) Color.Black else Color(0xFFF5F5F7))
                    .border(1.dp, if (isDark) Color(0xFF333333) else Color(0xFFE5E5EA), RoundedCornerShape(16.dp))
                    .padding(15.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                val logVerSize = (dimens.textBase.value - 1f).sp
                val logBodySize = (dimens.textSm.value - 1f).sp
                val verStyle = SpanStyle(
                    color = Color(0xFF007AFF),
                    fontWeight = LaClaveBoldWeight,
                    fontSize = logVerSize
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(verStyle) { append("v1.2.0 (当前)\n") }
                        append("- 重构：Kotlin + Compose 纯原生重写\n")
                        append("- 重构：Room 数据库与硬件信封加密\n")
                        append("- 新增：智能分词搜索与结果排序优化\n")
                        append("- 新增：短屏搜索上限自适应裁决\n")
                        append("- 新增：关于弹窗 Logo 双击直达下载页\n")
                        append("- 优化：开屏速度与使用流畅度提升\n")
                        append("- 优化：生物识别硬件判断和 PIN 验证反馈\n")
                        append("- 优化：.laclave 专属格式并兼容旧版 .txt\n\n")
                        withStyle(verStyle) { append("v1.1.5\n") }
                        append("- 重构：WebCrypto AES-256-GCM 硬件加密\n")
                        append("- 优化：PBKDF2-SHA256 口令加固\n")
                        append("- 优化：字号调整三段式动态调节\n")
                        append("- 优化：自适应缩放机制，适配不同屏幕尺寸\n")
                        append("- 优化：架构分布式解耦，提升性能和流畅度\n\n")
                        withStyle(verStyle) { append("v1.1.1\n") }
                        append("- 新增：专属PIN码键盘，支持乱序\n")
                        append("- 新增：新增密码截屏权限开关\n")
                        append("- 修复：后台并行生命周期致闪退\n")
                        append("- 修复：生物识别关闭失效\n")
                        append("- 修改：访问安全卡片和对应弹窗\n\n")
                        withStyle(verStyle) { append("v1.1.0\n") }
                        append("- 新增：从剪贴板智能导入 (正则转换)\n")
                        append("- 新增：密码独立复制权限及快捷按钮\n")
                        append("- 新增：关于弹窗&更新日志\n")
                        append("- 优化：导入未分类颜色统一生成机制\n")
                        append("- 修复：退后台生命周期与指纹状态残留\n\n")
                        withStyle(verStyle) { append("v1.0.0\n") }
                        append("- 重构：脱胎于My Omnis的密码本功能\n")
                        append("- 新增：全新样式开屏和验证界面\n")
                        append("- 新增：全新的设置页面，独立外观调节\n")
                        append("- 优化：全局字号放大可选")
                    },
                    fontSize = logBodySize,
                    lineHeight = logBodySize * 1.6f,
                    color = if (isDark) Color.White else Color.Black
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isDark) Color(0xFF333333) else Color(0xFFE5E5EA))
                    .jellyClickable(onClick = onDismiss)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "关闭",
                    fontSize = dimens.textSm,
                    fontWeight = LaClaveBoldWeight,
                    color = if (isDark) Color.White else Color.Black
                )
            }
            val toggleColor = Color(0xFF007AFF)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .shadow(6.dp, RoundedCornerShape(14.dp), ambientColor = toggleColor, spotColor = toggleColor)
                    .clip(RoundedCornerShape(14.dp))
                    .background(toggleColor)
                    .jellyClickable { showChangelog = !showChangelog }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (showChangelog) "回到简介" else "更新日志",
                    fontSize = dimens.textSm,
                    fontWeight = LaClaveBoldWeight,
                    color = Color.White
                )
            }
        }
    }
}
