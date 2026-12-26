package com.jc.laclave.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.AppLanguage
import com.jc.laclave.ui.i18n.AppStrings
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.adaptAccentColor

@Composable
fun AutofillGuideDialog(
    isOpen: Boolean,
    isDark: Boolean,
    groupAccent: Color? = null,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val supportsPasskey = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    var selectedTab by remember { mutableIntStateOf(0) }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            selectedTab = 0
        }
    }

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
        val accentBlue = groupAccent ?: adaptAccentColor(Color(0xFF007AFF), isDark)
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val subtitleGray = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF6E6E73)
        val dividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val closeBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)

        // 弹窗字号固定为大字号再提档，不随全局字号设置波动
        val titleSize = when {
            !supportsPasskey -> 23.sp
            s.language == AppLanguage.ZH -> 22.sp
            else -> 20.5.sp
        }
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
                if (!supportsPasskey) {
                    Text(
                        text = s.settingsGroupAutofill,
                        fontSize = titleSize,
                        fontWeight = FontWeight.Black,
                        color = accentBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 10.dp)
                    )
                } else {
                    val autofillTabColor by animateColorAsState(
                        targetValue = if (selectedTab == 0) accentBlue else subtitleGray,
                        animationSpec = tween(200),
                        label = "guide_tab_autofill_color"
                    )
                    val passkeyTabColor by animateColorAsState(
                        targetValue = if (selectedTab == 1) accentBlue else subtitleGray,
                        animationSpec = tween(200),
                        label = "guide_tab_passkey_color"
                    )
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = s.settingsGroupAutofill,
                            fontSize = titleSize,
                            fontWeight = FontWeight.Black,
                            color = autofillTabColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .jellyClickable(enabled = isOpen) { selectedTab = 0 }
                                .padding(vertical = 2.dp)
                        )
                        Text(
                            text = "/",
                            fontSize = titleSize,
                            fontWeight = FontWeight.Bold,
                            color = subtitleGray.copy(alpha = 0.5f),
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = s.passkeyGuideTabTitle,
                            fontSize = titleSize,
                            fontWeight = FontWeight.Black,
                            color = passkeyTabColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .jellyClickable(enabled = isOpen) { selectedTab = 1 }
                                .padding(vertical = 2.dp)
                        )
                    }
                }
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
                        contentDescription = s.close,
                        tint = accentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            AnimatedContent(
                targetState = if (supportsPasskey) selectedTab else 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                transitionSpec = {
                    fadeIn(tween(220)) togetherWith fadeOut(tween(150))
                },
                label = "guide_tab_content"
            ) { tab ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = bindNoLeadingPunctuation(if (tab == 0) s.guideIntro else s.passkeyGuideIntro),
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
                            if (tab == 0) {
                                s.guideFaqPairs.forEach { (secTitle, secSegments) ->
                                    val formattedTitle = remember(secTitle, maxWidthPx, sectionTitleStyle) {
                                        formatGuideSectionTitle(secTitle, maxWidthPx, sectionTitleStyle, textMeasurer)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Text(
                                            text = formattedTitle,
                                            style = sectionTitleStyle
                                        )
                                        Text(
                                            text = buildGuideBodyText(secSegments, accentBlue, s),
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
                            } else {
                                s.passkeyGuideFaqPairs.forEach { (secTitle, secBody) ->
                                    val formattedTitle = remember(secTitle, maxWidthPx, sectionTitleStyle) {
                                        formatGuideSectionTitle(secTitle, maxWidthPx, sectionTitleStyle, textMeasurer)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Text(
                                            text = formattedTitle,
                                            style = sectionTitleStyle
                                        )
                                        Text(
                                            text = bindNoLeadingPunctuation(secBody),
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
        }
    }
}

private fun formatGuideSectionTitle(
    secTitle: String,
    maxWidthPx: Int,
    sectionTitleStyle: TextStyle,
    textMeasurer: androidx.compose.ui.text.TextMeasurer
): String {
    val measured = textMeasurer.measure(
        text = AnnotatedString(secTitle),
        style = sectionTitleStyle,
        constraints = Constraints(maxWidth = maxWidthPx)
    )
    val broken = if (measured.lineCount > 1 && secTitle.contains('，')) {
        val commaIdx = secTitle.indexOf('，')
        secTitle.substring(0, commaIdx + 1) + "\n" + secTitle.substring(commaIdx + 1)
    } else {
        secTitle
    }
    return bindNoLeadingPunctuation(broken)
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
    accentBlue: Color,
    s: AppStrings
): AnnotatedString = buildAnnotatedString {
    val blueBoldStyle = SpanStyle(fontWeight = LaClaveBoldWeight, color = accentBlue)
    for ((text, itemIndex) in segments) {
        if (itemIndex == null) {
            append(bindNoLeadingPunctuation(text))
        } else {
            withStyle(blueBoldStyle) { append(s.guideItemRef(itemIndex)) }
        }
    }
}
