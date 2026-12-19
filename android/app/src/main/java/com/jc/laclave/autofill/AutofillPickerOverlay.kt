package com.jc.laclave.autofill

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.jc.laclave.core.autofill.AutofillMatchResult
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.LaClaveSwitch
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.delay

@Composable
internal fun AutofillPickerOverlay(
    isDark: Boolean,
    target: ParsedAutofillTarget,
    callingAppLabel: String?,
    trustedMatches: List<AutofillMatchResult>,
    unverifiedSuggestions: List<PassNoteDto>,
    allNotes: List<PassNoteDto>,
    searchQuery: String,
    requiresHttpWarning: Boolean,
    canAutoLearnAny: Boolean,
    rememberBinding: Boolean,
    isSubmitting: Boolean,
    visible: Boolean = true,
    isTotpOnlyMode: Boolean = false,
    onQueryChange: (String) -> Unit,
    onToggleRemember: (Boolean) -> Unit,
    onSelectNote: (PassNoteDto) -> Unit,
    onDismiss: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val sheetBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val errorAccent = adaptAccentColor(Color(0xFFFF3B30), isDark)

    val targetDisplay = when (target) {
        is ParsedAutofillTarget.App -> callingAppLabel ?: target.packageName
        is ParsedAutofillTarget.Web -> target.normalized.host
    }
    val targetIcon = if (target is ParsedAutofillTarget.App) Icons.Rounded.Smartphone else Icons.Rounded.Public

    var debouncedQuery by remember { mutableStateOf(searchQuery) }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            debouncedQuery = ""
        } else {
            delay(260L)
            debouncedQuery = searchQuery
        }
    }

    val searchResults = remember(allNotes, debouncedQuery) {
        if (debouncedQuery.isBlank()) emptyList()
        else VaultMatcher.searchNotes(allNotes, debouncedQuery)
    }

    val matchedIds = remember(trustedMatches) { trustedMatches.map { it.note.id }.toSet() }
    val suggestedIds = remember(unverifiedSuggestions) { unverifiedSuggestions.map { it.id }.toSet() }
    val remainingNotes = remember(allNotes, matchedIds, suggestedIds) {
        allNotes.filterNot { it.id in matchedIds || it.id in suggestedIds }
    }

    AutofillAnimatedBottomSheet(
        visible = visible,
        scrimAlpha = 0.55f,
        onDismiss = onDismiss
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 12.dp)
                .imePadding(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = sheetBg,
            shadowElevation = 20.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = targetIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(dimens.iconBase)
                        )
                        Spacer(Modifier.width(10.dp))
                        val s = com.jc.laclave.ui.i18n.LocalAppStrings.current
                        Column {
                            Text(
                                text = if (isTotpOnlyMode) s.afPickerTitleTotp else s.afPickerTitleFill,
                                fontSize = dimens.textLg,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = targetDisplay,
                                fontSize = dimens.textXs,
                                color = mutedColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7))
                            .jellyClickable(enabled = !isSubmitting, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = com.jc.laclave.ui.i18n.LocalAppStrings.current.close,
                            tint = mutedColor,
                            modifier = Modifier.size(dimens.iconSm)
                        )
                    }
                }

                if (requiresHttpWarning) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(errorAccent.copy(alpha = if (isDark) 0.16f else 0.12f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = errorAccent,
                            modifier = Modifier.size(dimens.iconSm)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = com.jc.laclave.ui.i18n.LocalAppStrings.current.afPickerHttpWarning,
                            fontSize = dimens.textXs,
                            fontWeight = LaClaveBoldWeight,
                            color = errorAccent
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                val s = com.jc.laclave.ui.i18n.LocalAppStrings.current
                LaClaveInputBox(
                    value = searchQuery,
                    onValueChange = onQueryChange,
                    placeholder = s.afPickerSearchPlaceholder,
                    isDark = isDark,
                    minHeight = 44.dp,
                    cornerRadius = 14.dp,
                    trailingReservedPadding = if (searchQuery.isNotEmpty()) 38.dp else 0.dp,
                    trailingContent = if (searchQuery.isNotEmpty()) {
                        {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 10.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA))
                                    .jellyClickable { onQueryChange("") },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = s.cdClearSearch,
                                    tint = mutedColor,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    } else null
                )

                Spacer(Modifier.height(12.dp))

                val listState = rememberLazyListState()
                LaunchedEffect(debouncedQuery.isBlank()) {
                    listState.scrollToItem(0)
                }

                val hasTrusted = trustedMatches.isNotEmpty()
                val fallbackList = if (unverifiedSuggestions.isNotEmpty()) unverifiedSuggestions else remainingNotes
                val fallbackLabel = if (unverifiedSuggestions.isNotEmpty()) s.autofillRecommended else s.afPickerAllAccounts
                val hasFallback = fallbackList.isNotEmpty()
                val activeHeaderTitle by remember(hasTrusted, hasFallback, trustedMatches.size, fallbackLabel, s) {
                    derivedStateOf {
                        when {
                            hasTrusted && hasFallback ->
                                if (listState.firstVisibleItemIndex < trustedMatches.size) s.afPickerBoundMatches else fallbackLabel
                            hasTrusted -> s.afPickerBoundMatches
                            hasFallback -> fallbackLabel
                            else -> null
                        }
                    }
                }

                if (debouncedQuery.isBlank() && activeHeaderTitle != null) {
                    AnimatedContent(
                        targetState = activeHeaderTitle!!,
                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },
                        label = "picker_section_header"
                    ) { headerTitle ->
                        PickerSectionLabel(headerTitle, mutedColor, dimens.textXs)
                    }
                    Spacer(Modifier.height(6.dp))
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 320.dp)
                        .animateContentSize(
                            animationSpec = tween(
                                durationMillis = 260,
                                easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                            )
                        )
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        if (debouncedQuery.isNotBlank()) {
                            if (searchResults.isEmpty()) {
                                item("empty_search") {
                                    PickerEmptyMessage(s.afPickerNoSearchMatch, mutedColor, dimens.textSm)
                                }
                            } else {
                                items(searchResults, key = { "search_${it.id}" }) { note ->
                                    PickerCredentialItem(
                                        note = note,
                                        isDark = isDark,
                                        borderColor = borderColor,
                                        badgeLabel = if (note.id in matchedIds) s.totpBoundBadge else null,
                                        enabled = !isSubmitting,
                                        onClick = { onSelectNote(note) }
                                    )
                                }
                            }
                        } else {
                            if (hasTrusted) {
                                items(trustedMatches, key = { "trusted_${it.note.id}" }) { match ->
                                    PickerCredentialItem(
                                        note = match.note,
                                        isDark = isDark,
                                        borderColor = borderColor,
                                        badgeLabel = if (match.requiresHttpWarning) s.afPickerHttpDowngradeBadge else s.totpBoundBadge,
                                        isWarningBadge = match.requiresHttpWarning,
                                        enabled = !isSubmitting,
                                        onClick = { onSelectNote(match.note) }
                                    )
                                }
                            }

                            if (hasFallback) {
                                items(fallbackList, key = { "other_${it.id}" }) { note ->
                                    PickerCredentialItem(
                                        note = note,
                                        isDark = isDark,
                                        borderColor = borderColor,
                                        badgeLabel = null,
                                        enabled = !isSubmitting,
                                        onClick = { onSelectNote(note) }
                                    )
                                }
                            } else if (!hasTrusted) {
                                item("empty_vault") {
                                    PickerEmptyMessage(
                                        text = if (isTotpOnlyMode) s.afPickerEmptyTotp else s.afPickerEmptyAccounts,
                                        color = mutedColor,
                                        fontSize = dimens.textSm
                                    )
                                }
                            }
                        }
                    }
                }

                if (canAutoLearnAny) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(dimens.iconSm)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = s.afPickerAutoLearnLabel,
                                fontSize = dimens.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        LaClaveSwitch(
                            checked = rememberBinding,
                            onCheckedChange = onToggleRemember,
                            activeColor = MaterialTheme.colorScheme.primary,
                            isDark = isDark
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerSectionLabel(text: String, color: Color, fontSize: TextUnit) {
    Text(
        text = text,
        fontSize = fontSize,
        fontWeight = LaClaveBoldWeight,
        color = color,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
    )
}

@Composable
private fun PickerEmptyMessage(text: String, color: Color, fontSize: TextUnit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, fontSize = fontSize, color = color)
    }
}

@Composable
private fun PickerCredentialItem(
    note: PassNoteDto,
    isDark: Boolean,
    borderColor: Color,
    badgeLabel: String?,
    isWarningBadge: Boolean = false,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val catColor = parseHexColor(note.color, isDark = isDark)
    val itemBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
    val mutedText = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(itemBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .jellyClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = note.title,
                fontSize = dimens.textBase,
                fontWeight = LaClaveBoldWeight,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (note.account.isNotBlank()) {
                Text(
                    text = note.account,
                    fontSize = dimens.textXs,
                    color = mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (badgeLabel != null) {
                val badgeBg = if (isWarningBadge) adaptAccentColor(Color(0xFFFF3B30), isDark) else MaterialTheme.colorScheme.primary
                Surface(color = badgeBg.copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text = badgeLabel,
                        fontSize = dimens.textXs,
                        fontWeight = LaClaveBoldWeight,
                        color = badgeBg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Surface(color = catColor, shape = RoundedCornerShape(10.dp)) {
                Text(
                    text = note.category,
                    fontSize = dimens.textXs,
                    fontWeight = LaClaveBoldWeight,
                    color = onAccentColor(isDark),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
    }
}

