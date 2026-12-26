package com.jc.laclave.autofill

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Icon
import android.os.Build
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.service.autofill.SaveInfo
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.core.content.ContextCompat
import com.jc.laclave.MainActivity
import com.jc.laclave.R
import com.jc.laclave.core.autofill.ParsedAutofillForm
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpGenerator

/**
 * Autofill UI 呈现工厂：
 * - Dropdown 统一采用无图纯文本 RemoteViews，防止 TransactionTooLargeException
 * - API 30+ 支持键盘内联建议（Inline Suggestions），并在 API 33+ 使用 Presentations/Field 新 API
 */
@RequiresApi(Build.VERSION_CODES.O)
object AutofillPresentationFactory {

    private const val INLINE_ICON_SIZE_PX = 64

    @Volatile
    private var cachedCircularIconBitmap: Bitmap? = null

    @Volatile
    private var cachedTotpBadgeBitmap: Bitmap? = null

    /**
     * 将应用图标离屏裁剪为 64×64 纯圆形 Bitmap（进程级缓存），
     * 确保各家输入法在内联建议芯片中均以纯圆形展示，不影响桌面自适应图标。
     */
    internal fun getCircularAppIconBitmap(context: Context): Bitmap? {
        cachedCircularIconBitmap?.let { return it }
        return synchronized(this) {
            cachedCircularIconBitmap?.let { return@synchronized it }
            val appCtx = context.applicationContext
            val drawable = ContextCompat.getDrawable(appCtx, R.mipmap.ic_launcher_round)
                ?: ContextCompat.getDrawable(appCtx, R.mipmap.ic_launcher)
                ?: return@synchronized null
            val bitmap = Bitmap.createBitmap(
                INLINE_ICON_SIZE_PX,
                INLINE_ICON_SIZE_PX,
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            val radius = INLINE_ICON_SIZE_PX / 2f
            val clipPath = Path().apply {
                addCircle(radius, radius, radius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clipPath)
            drawable.setBounds(0, 0, INLINE_ICON_SIZE_PX, INLINE_ICON_SIZE_PX)
            drawable.draw(canvas)
            canvas.restore()
            cachedCircularIconBitmap = bitmap
            bitmap
        }
    }

    /**
     * 绘制 64×64 主题青绿色圆形 TOTP（TO/TP）离线图标缓存，配合 BlendMode.DST 在深浅键盘均可识别
     */
    private fun getCircularTotpBadgeBitmap(): Bitmap {
        cachedTotpBadgeBitmap?.let { return it }
        return synchronized(this) {
            cachedTotpBadgeBitmap?.let { return@synchronized it }
            val bitmap = Bitmap.createBitmap(
                INLINE_ICON_SIZE_PX,
                INLINE_ICON_SIZE_PX,
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            val radius = INLINE_ICON_SIZE_PX / 2f
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#4DB6AC")
                style = Paint.Style.FILL
            }
            canvas.drawCircle(radius, radius, radius, bgPaint)

            val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            // 将 24x24 TO/TP 矢量几何等比缩放到 38x38 居中绘制于圆内
            val scale = 38f / 24f
            val offset = (INLINE_ICON_SIZE_PX - 38f) / 2f
            fun sx(x: Float) = offset + x * scale
            fun sy(y: Float) = offset + y * scale

            val glyphPath = Path().apply {
                fillType = Path.FillType.EVEN_ODD
                // 上左 T
                moveTo(sx(2.0f), sy(2.0f))
                lineTo(sx(10.5f), sy(2.0f))
                lineTo(sx(10.5f), sy(4.35f))
                lineTo(sx(7.45f), sy(4.35f))
                lineTo(sx(7.45f), sy(10.8f))
                lineTo(sx(5.05f), sy(10.8f))
                lineTo(sx(5.05f), sy(4.35f))
                lineTo(sx(2.0f), sy(4.35f))
                close()
                // 上右 O（外环 + 内孔）
                moveTo(sx(17.0f), sy(1.85f))
                cubicTo(sx(19.95f), sy(1.85f), sx(22.0f), sy(3.72f), sx(22.0f), sy(6.4f))
                cubicTo(sx(22.0f), sy(9.08f), sx(19.95f), sy(10.95f), sx(17.0f), sy(10.95f))
                cubicTo(sx(14.05f), sy(10.95f), sx(12.0f), sy(9.08f), sx(12.0f), sy(6.4f))
                cubicTo(sx(12.0f), sy(3.72f), sx(14.05f), sy(1.85f), sx(17.0f), sy(1.85f))
                close()
                moveTo(sx(17.0f), sy(4.05f))
                cubicTo(sx(15.48f), sy(4.05f), sx(14.45f), sy(5.0f), sx(14.45f), sy(6.4f))
                cubicTo(sx(14.45f), sy(7.8f), sx(15.48f), sy(8.75f), sx(17.0f), sy(8.75f))
                cubicTo(sx(18.52f), sy(8.75f), sx(19.55f), sy(7.8f), sx(19.55f), sy(6.4f))
                cubicTo(sx(19.55f), sy(5.0f), sx(18.52f), sy(4.05f), sx(17.0f), sy(4.05f))
                close()
                // 下左 T
                moveTo(sx(2.0f), sy(13.2f))
                lineTo(sx(10.5f), sy(13.2f))
                lineTo(sx(10.5f), sy(15.55f))
                lineTo(sx(7.45f), sy(15.55f))
                lineTo(sx(7.45f), sy(22.0f))
                lineTo(sx(5.05f), sy(22.0f))
                lineTo(sx(5.05f), sy(15.55f))
                lineTo(sx(2.0f), sy(15.55f))
                close()
                // 下右 P（外轮廓 + 内孔）
                moveTo(sx(12.6f), sy(13.2f))
                lineTo(sx(17.75f), sy(13.2f))
                cubicTo(sx(20.15f), sy(13.2f), sx(21.7f), sy(14.42f), sx(21.7f), sy(16.4f))
                cubicTo(sx(21.7f), sy(18.38f), sx(20.15f), sy(19.6f), sx(17.75f), sy(19.6f))
                lineTo(sx(15.05f), sy(19.6f))
                lineTo(sx(15.05f), sy(22.0f))
                lineTo(sx(12.6f), sy(22.0f))
                close()
                moveTo(sx(15.05f), sy(15.32f))
                lineTo(sx(15.05f), sy(17.48f))
                lineTo(sx(17.55f), sy(17.48f))
                cubicTo(sx(18.6f), sy(17.48f), sx(19.22f), sy(17.06f), sx(19.22f), sy(16.4f))
                cubicTo(sx(19.22f), sy(15.74f), sx(18.6f), sy(15.32f), sx(17.55f), sy(15.32f))
                close()
            }
            canvas.drawPath(glyphPath, glyphPaint)
            cachedTotpBadgeBitmap = bitmap
            bitmap
        }
    }

    fun buildDropdownPresentation(
        packageName: String,
        title: String,
        subtitle: String
    ): RemoteViews {
        return RemoteViews(packageName, R.layout.item_autofill_dropdown).apply {
            setTextViewText(R.id.autofill_title, title)
            setTextViewText(R.id.autofill_subtitle, subtitle)
        }
    }

    @SuppressLint("RestrictedApi")
    fun buildInlinePresentation(
        context: Context,
        inlineRequest: InlineSuggestionsRequest?,
        index: Int,
        title: String,
        subtitle: String,
        inlineEnabled: Boolean,
        isTotpOnly: Boolean = false
    ): InlinePresentation? {
        if (!inlineEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.R || inlineRequest == null) {
            return null
        }
        val specs = inlineRequest.inlinePresentationSpecs
        if (inlineRequest.maxSuggestionCount <= 0 || specs.isEmpty()) return null

        val spec = specs[index.coerceAtMost(specs.lastIndex)]
        val supportedVersions = UiVersions.getVersions(spec.style)
        if (!supportedVersions.contains(UiVersions.INLINE_UI_VERSION_1)) return null

        val attributionFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val attributionIntent = PendingIntent.getActivity(
            context,
            AutofillRequestCodeGenerator.nextRequestCode(),
            Intent(context, MainActivity::class.java),
            attributionFlags
        )

        val startIcon = if (isTotpOnly) {
            Icon.createWithBitmap(getCircularTotpBadgeBitmap()).apply {
                setTintBlendMode(BlendMode.DST)
            }
        } else {
            (getCircularAppIconBitmap(context)?.let { Icon.createWithBitmap(it) }
                ?: Icon.createWithResource(context, R.mipmap.ic_launcher_round)).apply {
                setTintBlendMode(BlendMode.DST)
            }
        }
        val contentBuilder = InlineSuggestionUi.newContentBuilder(attributionIntent)
            .setStartIcon(startIcon)
            .setTitle(title)
            .setContentDescription(if (subtitle.isNotBlank()) "$title $subtitle" else title)
        if (subtitle.isNotBlank()) {
            contentBuilder.setSubtitle(subtitle)
        }
        return InlinePresentation(contentBuilder.build().slice, spec, false)
    }

    fun buildSaveInfo(
        form: ParsedAutofillForm,
        savePromptEnabled: Boolean,
        sourceLabel: String? = null,
        compatBrowserInvisibleSave: Boolean = false
    ): SaveInfo? {
        if (form.isOtpOnlyForm || !savePromptEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.P || form.target == null) {
            return null
        }
        val cleanSource = sourceLabel?.trim()?.takeIf { it.isNotEmpty() }
        val description = cleanSource?.let { com.jc.laclave.ui.i18n.AppStringsRegistry.current.afSaveUiDescription(it) }
        val effectivePwdId = form.passwordAutofillId ?: form.newPasswordAutofillId
        if (effectivePwdId != null && form.hasStrongPasswordSignal && !form.isStandaloneShortNumericPin) {
            val saveType = SaveInfo.SAVE_DATA_TYPE_PASSWORD or
                if (form.usernameAutofillId != null) SaveInfo.SAVE_DATA_TYPE_USERNAME else 0
            val builder = SaveInfo.Builder(saveType, arrayOf(effectivePwdId))
            if (compatBrowserInvisibleSave) {
                builder.setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
            }
            form.usernameAutofillId?.let { builder.setOptionalIds(arrayOf(it)) }
            description?.let { builder.setDescription(it) }
            return builder.build()
        }
        if (
            form.canDelaySaveTwoStep &&
            form.usernameAutofillId != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {
            val twoStepFlags = if (compatBrowserInvisibleSave) {
                SaveInfo.FLAG_DELAY_SAVE or SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE
            } else {
                SaveInfo.FLAG_DELAY_SAVE
            }
            val builder = SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_USERNAME, arrayOf(form.usernameAutofillId))
                .setFlags(twoStepFlags)
            description?.let { builder.setDescription(it) }
            return builder.build()
        }
        return null
    }

    fun buildAuthFillResponse(
        context: Context,
        fillableIds: Array<AutofillId>,
        authIntentSender: IntentSender,
        inlineRequest: InlineSuggestionsRequest?,
        inlineEnabled: Boolean,
        saveInfo: SaveInfo? = null,
        inlineTitle: String = com.jc.laclave.ui.i18n.AppStringsRegistry.ensureLoaded(context).afInlineUnlockTitle,
        dropdownTitle: String = com.jc.laclave.ui.i18n.AppStringsRegistry.current.afDropdownUnlockTitle,
        dropdownSubtitle: String = com.jc.laclave.ui.i18n.AppStringsRegistry.current.afDropdownUnlockSubtitle,
        isTotpOnly: Boolean = false
    ): FillResponse {
        val dropdown = buildDropdownPresentation(context.packageName, dropdownTitle, dropdownSubtitle)
        val inline = buildInlinePresentation(
            context = context,
            inlineRequest = inlineRequest,
            index = 0,
            title = inlineTitle,
            subtitle = "",
            inlineEnabled = inlineEnabled,
            isTotpOnly = isTotpOnly
        )

        val builder = FillResponse.Builder()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val presentations = Presentations.Builder()
                .setMenuPresentation(dropdown)
                .apply { if (inline != null) setInlinePresentation(inline) }
                .build()
            val datasetBuilder = Dataset.Builder(presentations)
            val emptyField = Field.Builder()
                .setPresentations(presentations)
                .build()
            for (id in fillableIds) {
                datasetBuilder.setField(id, emptyField)
            }
            datasetBuilder.setAuthentication(authIntentSender)
            builder.addDataset(datasetBuilder.build())
        } else {
            @Suppress("DEPRECATION")
            val datasetBuilder = Dataset.Builder(dropdown)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inline != null) {
                for (id in fillableIds) {
                    @Suppress("DEPRECATION")
                    datasetBuilder.setValue(id, null, dropdown, inline)
                }
            } else {
                for (id in fillableIds) {
                    @Suppress("DEPRECATION")
                    datasetBuilder.setValue(id, null, dropdown)
                }
            }
            datasetBuilder.setAuthentication(authIntentSender)
            builder.addDataset(datasetBuilder.build())
        }
        saveInfo?.let { builder.setSaveInfo(it) }
        return builder.build()
    }

    /**
     * 静默模式未关联响应：仅挂载 SaveInfo（供登录后提示保存），不返回任何可见填充提示
     */
    fun buildSilentSaveOnlyResponse(saveInfo: SaveInfo?): FillResponse? {
        saveInfo ?: return null
        return FillResponse.Builder()
            .setSaveInfo(saveInfo)
            .build()
    }

    fun buildFillDataset(
        context: Context,
        form: ParsedAutofillForm,
        note: PassNoteDto
    ): Dataset? {
        val presentation = buildDropdownPresentation(
            packageName = context.packageName,
            title = note.title,
            subtitle = note.account.ifBlank { com.jc.laclave.ui.i18n.AppStringsRegistry.current.afCredentialFallbackSub }
        )
        val password = note.password.orEmpty()
        val liveTotpCode = if (form.otpAutofillIds.isNotEmpty()) {
            note.totpUri?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                OtpAuthParser.parseOtpAuthUri(raw)?.let { cfg ->
                    TotpGenerator.generateSnapshot(cfg)?.code
                }
            }
        } else null
        var fieldCount = 0

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val builder = Dataset.Builder()
            val fieldPresentations = Presentations.Builder()
                .setMenuPresentation(presentation)
                .build()

            form.usernameAutofillId?.let { id ->
                if (note.account.isNotBlank()) {
                    builder.setField(
                        id,
                        Field.Builder()
                            .setValue(AutofillValue.forText(note.account))
                            .setPresentations(fieldPresentations)
                            .build()
                    )
                    fieldCount++
                }
            }
            form.passwordAutofillId?.let { id ->
                if (password.isNotEmpty()) {
                    builder.setField(
                        id,
                        Field.Builder()
                            .setValue(AutofillValue.forText(password))
                            .setPresentations(fieldPresentations)
                            .build()
                    )
                    fieldCount++
                }
            }
            form.newPasswordAutofillId?.let { id ->
                if (password.isNotEmpty() && id != form.passwordAutofillId) {
                    builder.setField(
                        id,
                        Field.Builder()
                            .setValue(AutofillValue.forText(password))
                            .setPresentations(fieldPresentations)
                            .build()
                    )
                    fieldCount++
                }
            }
            if (!liveTotpCode.isNullOrEmpty()) {
                fieldCount += fillOtpFieldsApi33(builder, fieldPresentations, form.otpAutofillIds, liveTotpCode)
            }
            return if (fieldCount > 0) builder.build() else null
        }

        @Suppress("DEPRECATION")
        val builder = Dataset.Builder(presentation)
        form.usernameAutofillId?.let { id ->
            if (note.account.isNotBlank()) {
                @Suppress("DEPRECATION")
                builder.setValue(id, AutofillValue.forText(note.account))
                fieldCount++
            }
        }
        form.passwordAutofillId?.let { id ->
            if (password.isNotEmpty()) {
                @Suppress("DEPRECATION")
                builder.setValue(id, AutofillValue.forText(password))
                fieldCount++
            }
        }
        form.newPasswordAutofillId?.let { id ->
            if (password.isNotEmpty() && id != form.passwordAutofillId) {
                @Suppress("DEPRECATION")
                builder.setValue(id, AutofillValue.forText(password))
                fieldCount++
            }
        }
        if (!liveTotpCode.isNullOrEmpty()) {
            fieldCount += fillOtpFieldsLegacy(builder, form.otpAutofillIds, liveTotpCode)
        }
        return if (fieldCount > 0) builder.build() else null
    }

    /**
     * 专用 OTP 页面回填 Dataset：仅填充 OTP 目标节点（支持单框全填与 6 格拆分逐位填入）
     */
    fun buildTotpFillDataset(
        context: Context,
        otpAutofillIds: List<AutofillId>,
        note: PassNoteDto,
        code: String
    ): Dataset? {
        if (otpAutofillIds.isEmpty() || code.isEmpty()) return null
        val otpLabel = if (note.totpUri?.startsWith("otpauth://hotp/", ignoreCase = true) == true) "HOTP" else "TOTP"
        val presentation = buildDropdownPresentation(
            packageName = context.packageName,
            title = "${note.title} · $otpLabel",
            subtitle = note.account.ifBlank { com.jc.laclave.ui.i18n.AppStringsRegistry.current.afTotpFallbackSub }
        )
        var fieldCount = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val builder = Dataset.Builder()
            val fieldPresentations = Presentations.Builder()
                .setMenuPresentation(presentation)
                .build()
            fieldCount = fillOtpFieldsApi33(builder, fieldPresentations, otpAutofillIds, code)
            return if (fieldCount > 0) builder.build() else null
        }

        @Suppress("DEPRECATION")
        val builder = Dataset.Builder(presentation)
        fieldCount = fillOtpFieldsLegacy(builder, otpAutofillIds, code)
        return if (fieldCount > 0) builder.build() else null
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun fillOtpFieldsApi33(
        builder: Dataset.Builder,
        fieldPresentations: Presentations,
        otpAutofillIds: List<AutofillId>,
        code: String
    ): Int {
        if (otpAutofillIds.isEmpty() || code.isEmpty()) return 0
        var count = 0
        if (otpAutofillIds.size == 1) {
            builder.setField(
                otpAutofillIds[0],
                Field.Builder()
                    .setValue(AutofillValue.forText(code))
                    .setPresentations(fieldPresentations)
                    .build()
            )
            count = 1
        } else {
            otpAutofillIds.forEachIndexed { idx, id ->
                val ch = code.getOrNull(idx)?.toString() ?: return@forEachIndexed
                builder.setField(
                    id,
                    Field.Builder()
                        .setValue(AutofillValue.forText(ch))
                        .setPresentations(fieldPresentations)
                        .build()
                )
                count++
            }
        }
        return count
    }

    @Suppress("DEPRECATION")
    private fun fillOtpFieldsLegacy(
        builder: Dataset.Builder,
        otpAutofillIds: List<AutofillId>,
        code: String
    ): Int {
        if (otpAutofillIds.isEmpty() || code.isEmpty()) return 0
        var count = 0
        if (otpAutofillIds.size == 1) {
            builder.setValue(otpAutofillIds[0], AutofillValue.forText(code))
            count = 1
        } else {
            otpAutofillIds.forEachIndexed { idx, id ->
                val ch = code.getOrNull(idx)?.toString() ?: return@forEachIndexed
                builder.setValue(id, AutofillValue.forText(ch))
                count++
            }
        }
        return count
    }
}

