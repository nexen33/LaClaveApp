package com.jc.laclave.autofill

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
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

    /**
     * 将应用图标离屏裁剪为 64×64 纯圆形 Bitmap（进程级缓存），
     * 确保各家输入法在内联建议芯片中均以纯圆形展示，不影响桌面自适应图标。
     */
    private fun getCircularAppIconBitmap(context: Context): Bitmap? {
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
        inlineEnabled: Boolean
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

        val startIcon = (getCircularAppIconBitmap(context)?.let { Icon.createWithBitmap(it) }
            ?: Icon.createWithResource(context, R.mipmap.ic_launcher_round)).apply {
            setTintBlendMode(BlendMode.DST)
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
        if (!savePromptEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.P || form.target == null) {
            return null
        }
        val cleanSource = sourceLabel?.trim()?.takeIf { it.isNotEmpty() }
        val description = cleanSource?.let { "来自「$it」的一组账号信息" }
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
        inlineTitle: String = "解锁 La Clave 以填充",
        dropdownTitle: String = "使用 La Clave 填充",
        dropdownSubtitle: String = "轻触验证解锁本地密码本"
    ): FillResponse {
        val dropdown = buildDropdownPresentation(context.packageName, dropdownTitle, dropdownSubtitle)
        val inline = buildInlinePresentation(
            context = context,
            inlineRequest = inlineRequest,
            index = 0,
            title = inlineTitle,
            subtitle = "",
            inlineEnabled = inlineEnabled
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
            subtitle = note.account.ifBlank { "La Clave 凭据" }
        )
        val password = note.password.orEmpty()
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
        return if (fieldCount > 0) builder.build() else null
    }
}

