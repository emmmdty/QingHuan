package com.tuanji.bookkeeping.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.tuanji.bookkeeping.MainActivity
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.security.AppLockStore
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class QuickBookkeepingWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        // 数据库读取走 IO，先拿 PendingResult 保活广播进程，读完再 finish。
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                val appContext = context.applicationContext
                val labels = runCatchingCancellable { loadWidgetLabels(appContext) }
                    .getOrDefault(WidgetLabelPolicy.fallback)
                val themeId = runCatchingCancellable { ThemePreferences(appContext).selectedTheme.first() }
                    .getOrDefault(AppThemeId.YUNXIU_JADE)
                appWidgetIds.forEach { appWidgetId ->
                    appWidgetManager.updateAppWidget(
                        appWidgetId,
                        buildViews(context, labels.title, labels.subtitle, themeId)
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_LAUNCH_ACTION = "tuanji_launch_action"
        const val ACTION_QUICK_ADD = "quick_add"
        const val ACTION_QUICK_AI = "quick_ai"

        // 不用 ¥<数字> 写死在布局里：加/解密失败或锁定时只给中性文案，避免展示假数据。
        const val FALLBACK_TITLE = WidgetLabelPolicy.FALLBACK_TITLE
        const val FALLBACK_SUBTITLE = WidgetLabelPolicy.FALLBACK_SUBTITLE

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** 本月笔数与金额均来自 SQL 聚合，不加载全量账单。 */
        private suspend fun loadWidgetLabels(context: Context): WidgetLabels = withContext(Dispatchers.IO) {
            // 应用锁开启时桌面组件默认隐藏金额（T09）。
            if (AppLockStore(context.applicationContext).isLockEnabledSync()) {
                return@withContext WidgetLabelPolicy.locked
            }
            val dao = TuanJiDatabase.getInstance(context.applicationContext).transactionDao()
            val totals = dao.observeTotals().first()
            val (monthStart, monthEnd) = FormatUtils.currentMonthRange()
            val thisMonthCount = dao.countActiveInRange(monthStart, monthEnd)
            WidgetLabelPolicy.resolve(
                lockEnabled = false,
                thisMonthCount = thisMonthCount,
                netExpenseCents = totals.netExpenseCents
            )
        }

        internal fun buildViews(
            context: Context,
            title: String,
            subtitle: String,
            themeId: AppThemeId = AppThemeId.YUNXIU_JADE
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_quick_bookkeeping)
            val style = SystemTouchpointTheme.widgetFor(themeId)

            val addIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_LAUNCH_ACTION, ACTION_QUICK_ADD)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val addPi = PendingIntent.getActivity(
                context,
                1001,
                addIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val aiIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_LAUNCH_ACTION, ACTION_QUICK_AI)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val aiPi = PendingIntent.getActivity(
                context,
                1002,
                aiIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            views.setInt(R.id.widget_root, "setBackgroundResource", style.rootBgRes)
            views.setInt(R.id.widget_mascot, "setBackgroundResource", style.avatarBgRes)
            views.setInt(R.id.widget_btn_add, "setBackgroundResource", style.primaryBtnBgRes)
            views.setInt(R.id.widget_btn_ai, "setBackgroundResource", style.secondaryBtnBgRes)
            views.setTextColor(R.id.widget_title, style.titleColor)
            views.setTextColor(R.id.widget_subtitle, style.subtitleColor)
            views.setTextColor(R.id.widget_btn_add, style.primaryBtnTextColor)
            views.setTextColor(R.id.widget_btn_ai, style.secondaryBtnTextColor)

            views.setOnClickPendingIntent(R.id.widget_btn_add, addPi)
            views.setOnClickPendingIntent(R.id.widget_btn_ai, aiPi)
            views.setOnClickPendingIntent(R.id.widget_root, addPi)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_subtitle, subtitle)
            return views
        }

        /** 保存账单/切换主题/回到前台后由 App 主动调用，刷新所有已添加的本组件实例。 */
        fun requestRefresh(context: Context) {
            val appContext = context.applicationContext
            widgetScope.launch {
                val labels = runCatchingCancellable { loadWidgetLabels(appContext) }
                    .getOrDefault(WidgetLabelPolicy.fallback)
                val themeId = runCatchingCancellable { ThemePreferences(appContext).selectedTheme.first() }
                    .getOrDefault(AppThemeId.YUNXIU_JADE)
                val views = buildViews(appContext, labels.title, labels.subtitle, themeId)
                val manager = AppWidgetManager.getInstance(appContext)
                val ids = manager.getAppWidgetIds(
                    ComponentName(appContext, QuickBookkeepingWidgetProvider::class.java)
                )
                if (ids.isNotEmpty()) manager.updateAppWidget(ids, views)
            }
        }

        fun requestPinWidget(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, QuickBookkeepingWidgetProvider::class.java)
            return manager.requestPinAppWidget(provider, null, null)
        }
    }
}
