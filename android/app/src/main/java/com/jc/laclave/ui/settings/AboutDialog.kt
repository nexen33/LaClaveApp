package com.jc.laclave.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.MaterialTheme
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
import com.jc.laclave.ui.i18n.AppLanguage
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.PacificoFontFamily
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showChangelog by remember(isOpen) { mutableStateOf(false) }
    var isJumpingRelease by remember(isOpen) { mutableStateOf(false) }

    LaClaveModalContainer(
        isDark = isDark,
        visible = isOpen,
        onDismiss = onDismiss,
        widthFraction = 0.85f,
        maxWidth = 340.dp,
        cornerRadius = 24.dp,
        contentPadding = 25.dp,
        verticalPadding = 30.dp
    ) {
        val dimens = LocalLaClaveDimens.current
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val mutedText = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
        val outlineHairline = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val toggleColor = if (isDark) adaptAccentColor(Color(0xFF4DB6AC), isDark = true) else Color(0xFF1F7E75)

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
                            onShowAlert(com.jc.laclave.ui.i18n.AppStringsRegistry.current.settingsFooterJumpReleaseToast)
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
                    painter = painterResource(id = R.drawable.laclave_logo_q95),
                    contentDescription = "La Clave Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .shadow(4.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .then(
                            if (isDark) Modifier.border(1.dp, outlineHairline, RoundedCornerShape(16.dp))
                            else Modifier
                        )
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "La Clave",
                fontFamily = PacificoFontFamily,
                fontSize = dimens.text3xl,
                fontWeight = FontWeight.Normal,
                color = primaryText
            )
            Spacer(Modifier.height(5.dp))
        }

        Spacer(Modifier.height(10.dp))

        AnimatedContent(
            targetState = showChangelog,
            transitionSpec = {
                (fadeIn(tween(durationMillis = 220, delayMillis = 60)) togetherWith
                    fadeOut(tween(durationMillis = 140))).using(
                    SizeTransform(clip = true) { _, _ ->
                        tween(durationMillis = 320, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
                    }
                )
            },
            label = "about_changelog_switch"
        ) { isChangelog ->
        if (!isChangelog) {
            val labelHighlight = SpanStyle(
                fontWeight = LaClaveBoldWeight,
                color = if (isDark) primaryText.copy(alpha = 0.85f) else Color(0xFF666666)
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
                    color = mutedText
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
                    color = mutedText
                )
                Text(
                    text = "Salted. Hashed. Locked.",
                    fontSize = dimens.textSm,
                    fontStyle = FontStyle.Italic,
                    color = mutedText,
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
                    .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7))
                    .border(1.dp, outlineHairline, RoundedCornerShape(16.dp))
                    .padding(15.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                val logVerSize = (dimens.textBase.value - 1f).sp
                val logBodySize = (dimens.textSm.value - 1f).sp
                val verStyle = SpanStyle(
                    color = toggleColor,
                    fontWeight = LaClaveBoldWeight,
                    fontSize = logVerSize
                )
                val s = LocalAppStrings.current
                Text(
                    text = buildAnnotatedString {
                        withStyle(verStyle) { append("${s.aboutCurrentTag}\n") }
                        s.aboutV135Items.forEachIndexed { idx, line ->
                            append(line)
                            append(if (idx == s.aboutV135Items.lastIndex) "\n\n" else "\n")
                        }
                        withStyle(verStyle) { append("v1.3.0\n") }
                        s.aboutV130Items.forEachIndexed { idx, line ->
                            append(line)
                            append(if (idx == s.aboutV130Items.lastIndex) "\n\n" else "\n")
                        }
                        if (s.language == AppLanguage.ZH) {
                            withStyle(verStyle) { append("v1.2.5\n") }
                            append("- 新增：系统自动填充，多种方式配置与填充\n")
                            append("- 新增：默认初始密码 1234 风险提醒\n")
                            append("- 新增：设置页自动填充使用说明\n")
                            append("- 优化：自动填充登录保存、推荐匹配等机制\n")
                            append("- 优化：全局弹窗、双抽屉联动与瀑布流动效\n")
                            append("- 优化：深色模式冷灰层级与主题色柔和适配\n")
                            append("- 优化：生物识别安全策略，屏蔽弱人脸解锁\n")
                            append("- 优化：用户名复制恢复明文预览\n")
                            append("- 修复：长文本光标拖动、输入框跳变\n")
                            append("- 修复：后台计时锁屏、模糊残留与并发竞态\n\n")
                            withStyle(verStyle) { append("v1.2.0\n") }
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
                            append("- 优化：访问安全卡片和对应弹窗\n\n")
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
                        } else if (s.language == AppLanguage.EN) {
                            withStyle(verStyle) { append("v1.2.5\n") }
                            append("- New: System Autofill & multiple fill modes\n")
                            append("- New: Default PIN 1234 security reminder\n")
                            append("- New: Built-in Autofill guide in Settings\n")
                            append("- Improved: Login save prompt & smart match\n")
                            append("- Improved: Dialogs, dual drawers & motion\n")
                            append("- Improved: Dark surfaces & muted accents\n")
                            append("- Improved: Strong biometrics, no 2D face\n")
                            append("- Improved: Plain preview for copied account\n")
                            append("- Fix: Long text cursor drag & input jumps\n")
                            append("- Fix: Auto-lock timer, blur & race bugs\n\n")
                            withStyle(verStyle) { append("v1.2.0\n") }
                            append("- Rebuilt: Pure native Kotlin + Compose\n")
                            append("- Rebuilt: Room DB & hardware crypto\n")
                            append("- New: Smart tokenized search & ranking\n")
                            append("- New: Adaptive result cap for small screens\n")
                            append("- New: Double-tap About logo for releases\n")
                            append("- Improved: Faster launch & smoother UI\n")
                            append("- Improved: Biometric checks & PIN feedback\n")
                            append("- Improved: .laclave format with .txt support\n\n")
                            withStyle(verStyle) { append("v1.1.5\n") }
                            append("- Rebuilt: AES-256-GCM hardware encryption\n")
                            append("- Improved: PBKDF2-SHA256 key hardening\n")
                            append("- Improved: 3-level dynamic font scaling\n")
                            append("- Improved: Adaptive scaling for all screens\n")
                            append("- Improved: Modular design for better speed\n\n")
                            withStyle(verStyle) { append("v1.1.1\n") }
                            append("- New: Custom PIN keypad with shuffle mode\n")
                            append("- New: Screenshot toggle for visible text\n")
                            append("- Fix: Crash from parallel background tasks\n")
                            append("- Fix: Biometric toggle failed to turn off\n")
                            append("- Improved: Security settings & dialogs\n\n")
                            withStyle(verStyle) { append("v1.1.0\n") }
                            append("- New: Smart clipboard paragraph import\n")
                            append("- New: Password copy toggle & quick button\n")
                            append("- New: About dialog & version changelog\n")
                            append("- Improved: Unified color for uncategorized\n")
                            append("- Fix: Background lifecycle & biometric state\n\n")
                            withStyle(verStyle) { append("v1.0.0\n") }
                            append("- Rebuilt: Evolved from My Omnis vault\n")
                            append("- New: Brand-new splash & unlock screens\n")
                            append("- New: Redesigned Settings & theme controls\n")
                            append("- Improved: Optional global larger font")
                        } else {
                            withStyle(verStyle) { append("v1.2.5\n") }
                            append("- Neu: System-Autofill & flexible Modi\n")
                            append("- Neu: Warnhinweis für Standard-PIN 1234\n")
                            append("- Neu: Autofill-Anleitung in Einstellungen\n")
                            append("- Optimiert: Speicherhinweis & Smart-Match\n")
                            append("- Optimiert: Dialoge, Dual-Drawer & Motion\n")
                            append("- Optimiert: Dunkelmodus & dezente Akzente\n")
                            append("- Optimiert: Starke Biometrie, kein 2D-Face\n")
                            append("- Optimiert: Klartext-Vorschau beim Konto\n")
                            append("- Fix: Cursor-Drag & Eingabefeld-Sprünge\n")
                            append("- Fix: Auto-Lock, Blur-Reste & Race-Bugs\n\n")
                            withStyle(verStyle) { append("v1.2.0\n") }
                            append("- Neuaufbau: Natives Kotlin + Compose\n")
                            append("- Neuaufbau: Room-DB & Hardware-Crypto\n")
                            append("- Neu: Token-Suche & bessere Sortierung\n")
                            append("- Neu: Ergebnislimit für kompakte Displays\n")
                            append("- Neu: Doppeltipp auf Logo für Releases\n")
                            append("- Optimiert: Schnellerer Start & flüssige UI\n")
                            append("- Optimiert: Biometrie-Prüfung & PIN-Feedback\n")
                            append("- Optimiert: .laclave inkl. .txt-Support\n\n")
                            withStyle(verStyle) { append("v1.1.5\n") }
                            append("- Neuaufbau: AES-256-GCM Hardware-Crypto\n")
                            append("- Optimiert: PBKDF2-SHA256 Schlüsselschutz\n")
                            append("- Optimiert: 3-stufige Schriftgröße\n")
                            append("- Optimiert: Skalierung für alle Displays\n")
                            append("- Optimiert: Modulare Struktur für Tempo\n\n")
                            withStyle(verStyle) { append("v1.1.1\n") }
                            append("- Neu: Eigene PIN-Tastatur mit Zufallslayout\n")
                            append("- Neu: Screenshot-Schalter bei Klartext\n")
                            append("- Fix: Absturz bei Hintergrund-Aufgaben\n")
                            append("- Fix: Biometrie ließ sich nicht abschalten\n")
                            append("- Optimiert: Sicherheitskarten & Dialoge\n\n")
                            withStyle(verStyle) { append("v1.1.0\n") }
                            append("- Neu: Smart-Import aus Zwischenablage\n")
                            append("- Neu: Kopierschutz-Schalter & Schnellbutton\n")
                            append("- Neu: Über-Dialog & Versionsverlauf\n")
                            append("- Optimiert: Einheitliche Farbe Ohne Kat.\n")
                            append("- Fix: Hintergrund-Status & Fingerabdruck\n\n")
                            withStyle(verStyle) { append("v1.0.0\n") }
                            append("- Neuaufbau: Entwickelt aus My Omnis\n")
                            append("- Neu: Neues Start- und Entsperr-Design\n")
                            append("- Neu: Neue Einstellungen & eigene Optik\n")
                            append("- Optimiert: Optionale größere Schriftart")
                        }
                    },
                    fontSize = logBodySize,
                    lineHeight = logBodySize * 1.6f,
                    color = primaryText
                )
            }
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
                    .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA))
                    .jellyClickable(enabled = isOpen, onClick = onDismiss)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                val s = LocalAppStrings.current
                Text(
                    text = s.close,
                    fontSize = dimens.textSm,
                    fontWeight = LaClaveBoldWeight,
                    color = primaryText
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .shadow(6.dp, RoundedCornerShape(14.dp), ambientColor = toggleColor, spotColor = toggleColor)
                    .clip(RoundedCornerShape(14.dp))
                    .background(toggleColor)
                    .jellyClickable(enabled = isOpen) { showChangelog = !showChangelog }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                val s = LocalAppStrings.current
                AnimatedContent(
                    targetState = showChangelog,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                    label = "about_toggle_btn_label"
                ) { isChangelog ->
                    Text(
                        text = if (isChangelog) s.aboutBackToIntro else s.aboutChangelog,
                        fontSize = dimens.textSm,
                        fontWeight = LaClaveBoldWeight,
                        color = onAccentColor(isDark)
                    )
                }
            }
        }
    }
}
