package com.jc.laclave.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.adaptAccentColor

private data class AutofillGuideSection(
    val title: String,
    val segments: List<Pair<String, Int?>>
)

private val AUTOFILL_GUIDE_SECTIONS = listOf(
    AutofillGuideSection(
        title = "新用户刚装好，还没存任何账号？",
        segments = listOf(
            "只需打开 " to null,
            "第" to 1,
            " 开关，其他保持默认状态即可。可以在本 App 内手动填写保存并配置填充关联，也可以在别处登录过程中，跟随提示弹窗进行保存导入，确认后就帮你存好并关联上。" to null
        )
    ),
    AutofillGuideSection(
        title = "老用户账号已存入，希望平时顺手配置关联？",
        segments = listOf(
            "打开 " to null,
            "第" to 1,
            " 后，其他保持默认状态即可。登录时遇到还没关联的 App 或网站，解锁后手选一次就会记住关联，下次直接一键填充。" to null
        )
    ),
    AutofillGuideSection(
        title = "老用户账号已存入，只想在已关联处显示填充？",
        segments = listOf(
            "打开 " to null,
            "第" to 1,
            " 后，在默认状态下额外打开 " to null,
            "第" to 3,
            "。这样只对你配置关联过的账号弹填充提示；如果不希望在别处登录时老弹保存询问，也可以额外关掉 " to null,
            "第" to 5,
            "。" to null
        )
    ),
    AutofillGuideSection(
        title = "键盘上栏一直没出现填充提示按钮？",
        segments = listOf(
            "键盘栏提示需要 Android 11+ 且当前输入法支持。如果遇到输入法不显示提示、输入框也没弹出卡片，可以额外关闭 " to null,
            "第" to 2,
            "，让它改在输入框下方弹出填充提示。" to null
        )
    ),
    AutofillGuideSection(
        title = "平时主要用 Chrome 以外的浏览器？",
        segments = listOf(
            "如果常用 Edge、Opera、夸克或手机自带浏览器等，请额外打开 " to null,
            "第" to 6,
            "，否则网页里很可能弹不出保存提示；如果平时只用 Chrome，保持 " to null,
            "第" to 6,
            " 关闭就好。" to null
        )
    ),
    AutofillGuideSection(
        title = "较多账号已存入，但单一网页或 App 有多个账号？",
        segments = listOf(
            "拥有多账号的情况不建议进行单一绑定，可额外关闭 " to null,
            "第" to 4,
            "，解锁后会为您智能匹配、推荐多账号结果，选择其中一个登录即可，不会绑定单一账号。" to null
        )
    )
)

@Composable
fun AutofillGuideDialog(
    isOpen: Boolean,
    isDark: Boolean,
    onDismiss: () -> Unit
) {
    LaClaveModalContainer(
        isDark = isDark,
        visible = isOpen,
        onDismiss = onDismiss,
        widthFraction = 0.85f,
        maxWidth = 340.dp,
        cornerRadius = 24.dp,
        contentPadding = 20.dp,
        verticalPadding = 20.dp
    ) {
        val accentBlue = adaptAccentColor(Color(0xFF007AFF), isDark)
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val subtitleGray = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF6E6E73)
        val dividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val closeBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)

        // 弹窗字号固定为大字号再提档，不随全局字号设置波动
        val titleSize = 23.sp
        val subtitleSize = 15.sp
        val sectionTitleSize = 16.5.sp
        val bodySize = 16.sp
        val sectionTitleStyle = remember(accentBlue) {
            TextStyle(
                fontSize = sectionTitleSize,
                lineHeight = sectionTitleSize * 1.4f,
                fontWeight = FontWeight.ExtraBold,
                color = accentBlue,
                lineBreak = LineBreak.Paragraph
            )
        }
        val textMeasurer = rememberTextMeasurer()
        val density = LocalDensity.current

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(580.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "自动填充",
                    fontSize = titleSize,
                    fontWeight = FontWeight.Black,
                    color = accentBlue,
                    modifier = Modifier.weight(1f).padding(end = 10.dp)
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(closeBg)
                        .jellyClickable(enabled = isOpen, onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = accentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = bindNoLeadingPunctuation(
                    "在其他 App 或浏览器登录、注册时，验证后直接填入已保存且关联的账号密码，或跟随提示保存关联导入。"
                ),
                style = TextStyle(
                    fontSize = subtitleSize,
                    lineHeight = subtitleSize * 1.48f,
                    color = subtitleGray,
                    textAlign = TextAlign.Start,
                    lineBreak = LineBreak.Paragraph
                )
            )

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = dividerColor)
            Spacer(Modifier.height(14.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val maxWidthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(17.dp)
                ) {
                    AUTOFILL_GUIDE_SECTIONS.forEach { section ->
                        val formattedTitle = remember(section.title, maxWidthPx, sectionTitleStyle) {
                            val measured = textMeasurer.measure(
                                text = AnnotatedString(section.title),
                                style = sectionTitleStyle,
                                constraints = Constraints(maxWidth = maxWidthPx)
                            )
                            val broken = if (measured.lineCount > 1 && section.title.contains('，')) {
                                val commaIdx = section.title.indexOf('，')
                                section.title.substring(0, commaIdx + 1) + "\n" + section.title.substring(commaIdx + 1)
                            } else {
                                section.title
                            }
                            bindNoLeadingPunctuation(broken)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(
                                text = formattedTitle,
                                style = sectionTitleStyle
                            )
                            Text(
                                text = buildGuideBodyText(section.segments, accentBlue),
                                style = TextStyle(
                                    fontSize = bodySize,
                                    lineHeight = bodySize * 1.52f,
                                    color = primaryText,
                                    textAlign = TextAlign.Start,
                                    lineBreak = LineBreak.Paragraph
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 在中文标点前插入零宽连字符 (\u2060)，防止标点在自动换行后落到行首
 */
private fun bindNoLeadingPunctuation(text: String): String {
    if (text.isEmpty()) return text
    val sb = StringBuilder(text.length + 8)
    for (ch in text) {
        if (ch == '，' || ch == '。' || ch == '、' || ch == '？' || ch == '！' || ch == '；') {
            sb.append('\u2060')
        }
        sb.append(ch)
    }
    return sb.toString()
}

private fun buildGuideBodyText(
    segments: List<Pair<String, Int?>>,
    accentBlue: Color
): AnnotatedString = buildAnnotatedString {
    val blueBoldStyle = SpanStyle(fontWeight = LaClaveBoldWeight, color = accentBlue)
    for ((text, itemIndex) in segments) {
        if (itemIndex == null) {
            append(bindNoLeadingPunctuation(text))
        } else {
            withStyle(blueBoldStyle) { append("第 $itemIndex 项") }
        }
    }
}
