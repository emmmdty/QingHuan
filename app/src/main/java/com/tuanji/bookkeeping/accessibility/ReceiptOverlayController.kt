package com.tuanji.bookkeeping.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import java.util.UUID
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import com.tuanji.bookkeeping.MainActivity
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.SavedAccessibilityPayment
import com.tuanji.bookkeeping.widget.SystemTouchpointTheme

/**
 * 自动入账后的顶部小票浮层：使用无障碍窗口 TYPE_ACCESSIBILITY_OVERLAY，
 * 不需要额外悬浮窗权限；约 4.5 秒自动收起，点击小票直达该笔账单的编辑面板。
 */
class ReceiptOverlayController(private val service: AccessibilityService) {
    internal companion object {
        // MainActivity 是公开入口。只接受本进程当前小票签发的一次性编辑请求。
        private const val EXTRA_REQUEST = "receipt_edit_request"
        private var pendingEdit: Pair<String, Long>? = null
        @Volatile
        private var cachedMascotBitmap: Bitmap? = null

        @Synchronized
        private fun obtainMascotBitmap(resources: Resources): Bitmap? {
            cachedMascotBitmap?.takeIf { !it.isRecycled }?.let { return it }
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val decoded = runCatching {
                BitmapFactory.decodeResource(resources, R.drawable.qinghuan_mascot, opts)
            }.getOrNull()
            if (decoded != null) cachedMascotBitmap = decoded
            return decoded
        }

        @Synchronized
        internal fun requestEdit(intent: Intent, transactionId: Long) {
            val request = UUID.randomUUID().toString()
            pendingEdit = request to transactionId
            intent.action = AccessibilityBookkeepingService.ACTION_OPEN_EDITOR
            intent.putExtra(EXTRA_REQUEST, request)
        }

        @Synchronized
        internal fun consumeEdit(intent: Intent?): Long? {
            if (intent?.action != AccessibilityBookkeepingService.ACTION_OPEN_EDITOR) return null
            val request = pendingEdit ?: return null
            if (intent.getStringExtra(EXTRA_REQUEST) != request.first) return null
            pendingEdit = null
            return request.second
        }

        fun bindReceiptActions(
            view: View,
            transactionId: Long,
            edit: (Long) -> Unit,
            undo: (Long) -> Unit,
            dismissIfCurrent: () -> Boolean
        ) {
            // Capture the receipt instance so a stale tap cannot dismiss a newer payment.
            var handled = false
            fun consume(action: (Long) -> Unit) {
                if (handled || !dismissIfCurrent()) return
                handled = true
                action(transactionId)
            }
            view.setOnClickListener { consume(edit) }
            view.findViewById<View>(R.id.accessibility_receipt_btn_edit).setOnClickListener { consume(edit) }
            view.findViewById<View>(R.id.accessibility_receipt_btn_undo).setOnClickListener { consume(undo) }
        }

        /** 与 App 内 financialAmount 一致：缩小 ¥ 符号与小数位，保留原文字符不变。 */
        internal fun formatReceiptAmount(text: String): CharSequence {
            val symbol = text.indexOf('¥')
            if (symbol < 0) return text
            return SpannableString(text).apply {
                setSpan(RelativeSizeSpan(0.72f), symbol, symbol + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val fraction = text.indexOf('.', symbol)
                if (fraction >= 0) {
                    setSpan(RelativeSizeSpan(0.76f), fraction, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }

        internal fun applyReceiptTheme(
            view: View,
            themeId: AppThemeId,
            density: Float,
            rootType: RootType,
            redacted: Boolean
        ) {
            val style = SystemTouchpointTheme.receiptFor(themeId)
            val card = view.findViewById<LinearLayout>(R.id.accessibility_receipt_card)
            val title = view.findViewById<TextView>(R.id.accessibility_receipt_title)
            val detail = view.findViewById<TextView>(R.id.accessibility_receipt_detail)
            val amount = view.findViewById<TextView>(R.id.accessibility_receipt_amount)
            val hint = view.findViewById<TextView>(R.id.accessibility_receipt_hint)
            val divider = view.findViewById<View>(R.id.accessibility_receipt_divider)
            val editBtn = view.findViewById<TextView>(R.id.accessibility_receipt_btn_edit)
            val undoBtn = view.findViewById<TextView>(R.id.accessibility_receipt_btn_undo)
            val icon = view.findViewById<ImageView>(R.id.accessibility_receipt_icon)

            card.background = ReceiptBackgroundDrawable(density, themeId)
            val borderPx = (1.2f * density).toInt().coerceAtLeast(1)
            icon.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(style.avatarBgColor)
                setStroke(borderPx, style.avatarBorderColor)
            }
            icon.setPadding(borderPx, borderPx, borderPx, borderPx)
            icon.clipToOutline = true
            val circularMascot = runCatching {
                obtainMascotBitmap(view.resources)?.let {
                    RoundedBitmapDrawableFactory.create(view.resources, it).apply {
                        isCircular = true
                        setAntiAlias(true)
                    }
                }
            }.getOrNull()
            if (circularMascot != null) {
                icon.setImageDrawable(circularMascot)
            } else {
                icon.setImageResource(R.drawable.qinghuan_mascot)
            }

            title.setTextColor(style.titleColor)
            detail.setTextColor(style.detailColor)
            hint.setTextColor(style.hintColor)
            divider?.setBackgroundColor(style.dividerColor)
            editBtn.setTextColor(style.editBtnColor)
            undoBtn.setTextColor(style.undoBtnColor)
            amount.fontFeatureSettings = "tnum"
            amount.setTextColor(
                if (redacted) {
                    style.excludedColor
                } else {
                    when (rootType) {
                        RootType.EXPENSE -> style.expenseColor
                        RootType.INCOME -> style.incomeColor
                        RootType.EXCLUDED -> style.excludedColor
                    }
                }
            )
        }
    }

    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val handler = Handler(Looper.getMainLooper())
    internal var attachedCount = 0
        private set
    internal var failureCount = 0
        private set
    private var attachedView: View? = null
    private var dismissRunnable: Runnable? = null

    fun show(
        payment: SavedAccessibilityPayment,
        blockScreenshots: Boolean,
        keyguardLocked: Boolean = false,
        appLockEnabled: Boolean = false,
        themeId: AppThemeId = AppThemeId.YUNXIU_JADE,
        onUndo: (Long) -> Unit = {}
    ) {
        val wm = windowManager ?: return
        val presentation = ReceiptOverlayPrivacyPolicy.resolve(
            payment = payment,
            blockScreenshots = blockScreenshots,
            keyguardLocked = keyguardLocked,
            appLockEnabled = appLockEnabled
        )
        hideImmediately()
        if (presentation.mode == ReceiptDisplayMode.HIDDEN) return
        val density = service.resources.displayMetrics.density
        val inflaterParent = FrameLayout(service)
        val view = LayoutInflater.from(service)
            .inflate(R.layout.view_accessibility_receipt, inflaterParent, false)
        val title = view.findViewById<TextView>(R.id.accessibility_receipt_title)
        val detail = view.findViewById<TextView>(R.id.accessibility_receipt_detail)
        val amount = view.findViewById<TextView>(R.id.accessibility_receipt_amount)
        val hint = view.findViewById<TextView>(R.id.accessibility_receipt_hint)
        val editBtn = view.findViewById<TextView>(R.id.accessibility_receipt_btn_edit)
        val undoBtn = view.findViewById<TextView>(R.id.accessibility_receipt_btn_undo)

        applyReceiptTheme(
            view = view,
            themeId = themeId,
            density = density,
            rootType = payment.rootType,
            redacted = false
        )

        title.text = presentation.title
        detail.text = presentation.detail
        amount.text = formatReceiptAmount(presentation.amountText)
        hint.text = presentation.hintText
        editBtn.text = presentation.editButtonText
        undoBtn.visibility = if (presentation.showUndoButton) View.VISIBLE else View.GONE

        val params = WindowManager.LayoutParams(
            (service.resources.displayMetrics.widthPixels - (24f * density).toInt()).coerceAtLeast(0),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                (if (presentation.secureWindow) WindowManager.LayoutParams.FLAG_SECURE else 0),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = topInset() + (6f * density).toInt()
        }

        view.alpha = 0f
        view.translationY = -28f * density
        bindReceiptActions(view, payment.transactionId, ::openEditor, onUndo) {
            if (attachedView !== view) false else {
                hideImmediately()
                true
            }
        }
        runCatching {
            wm.addView(view, params)
        }.onSuccess {
            attachedCount++
            attachedView = view
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220L)
                .start()
            val runnable = Runnable {
                if (attachedView === view) hideAnimated(view)
            }
            dismissRunnable = runnable
            handler.postDelayed(runnable, 4_500L)
        }.onFailure {
            failureCount++
            attachedView = null
        }
    }

    private fun openEditor(transactionId: Long) {
        val intent = Intent(service, MainActivity::class.java).apply {
            requestEdit(this, transactionId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        runCatching { service.startActivity(intent) }
    }

    private fun hideAnimated(view: View) {
        cancelDismiss()
        val density = service.resources.displayMetrics.density
        view.animate()
            .alpha(0f)
            .translationY(-22f * density)
            .setDuration(180L)
            .withEndAction { removeView(view) }
            .start()
    }

    fun hideImmediately() {
        cancelDismiss()
        attachedView?.let { removeView(it) }
    }

    private fun removeView(view: View) {
        if (attachedView === view) attachedView = null
        runCatching { windowManager?.removeView(view) }
        runCatching { view.animate().cancel() }
    }

    private fun cancelDismiss() {
        dismissRunnable?.let { handler.removeCallbacks(it) }
        dismissRunnable = null
    }

    private fun topInset(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = service.getSystemService(WindowManager::class.java)
            val insets = wm?.currentWindowMetrics?.windowInsets?.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
            )
            if (insets != null) return insets.top
        }
        return (24f * service.resources.displayMetrics.density).toInt()
    }
}
