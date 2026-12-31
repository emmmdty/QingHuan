package com.tuanji.bookkeeping.data.preferences

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 常见支付/消费应用预设白名单（仅包名，不读取其他应用内容；用户可在设置页增减）。 */
val DEFAULT_ACCESSIBILITY_PACKAGES: Set<String> = setOf(
    "com.eg.android.AlipayGphone", // 支付宝
    "com.tencent.mm", // 微信
    "com.unionpay", // 云闪付
    "cn.gov.pbc.dcep", // 数字人民币
    "com.sankuai.meituan", // 美团
    "com.sankuai.meituan.takeoutnew", // 美团外卖
    "com.dianping.v1", // 大众点评
    "com.jingdong.app.mall", // 京东
    "com.taobao.taobao", // 淘宝
    "com.xunmeng.pinduoduo", // 拼多多
    "com.ss.android.ugc.aweme", // 抖音
    "com.sdu.didi.psnger", // 滴滴出行
    "com.MobileTicket" // 铁路 12306
)

data class CaptureSettings(
    val notificationCaptureEnabled: Boolean = false,
    val notificationAllowedPackages: Set<String> = emptySet(),
    val accessibilityCaptureEnabled: Boolean = false,
    val accessibilityAllowedPackages: Set<String> = DEFAULT_ACCESSIBILITY_PACKAGES,
    /** 自动记账时是否允许把当前页面截图发给已启用的清欢智记服务商辅助判断类型/分类；默认关闭。 */
    val accessibilityAiClassifyEnabled: Boolean = false,
    /** 后台无障碍自动记账是否允许识别单笔账单详情页补录（有单号按单号去重）；默认关闭防翻旧账重复。 */
    val accessibilityAllowDetailPage: Boolean = false,
    /** 悬浮球单击是否执行「不离屏静默识屏记账」（关闭时单击打开手记面板）；默认关闭。 */
    val floatingBallTapScreenCapture: Boolean = false
)

/**
 * 通知捕获与无障碍自动记账开关/白名单持久化，默认关闭。
 * 这里只保存开关、包名与预设选择，不保存通知正文或页面文本。
 */
class CaptureSettingsStore private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(readFromPrefs())
    val settings: StateFlow<CaptureSettings> = _settings.asStateFlow()

    private fun readFromPrefs(): CaptureSettings {
        val notificationPackages = prefs.getStringSet(KEY_ALLOWED_PACKAGES, emptySet())
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            .orEmpty()
        val accessibilityPackages = if (prefs.contains(KEY_ACCESSIBILITY_ALLOWED_PACKAGES)) {
            prefs.getStringSet(KEY_ACCESSIBILITY_ALLOWED_PACKAGES, emptySet())
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                .orEmpty()
        } else {
            DEFAULT_ACCESSIBILITY_PACKAGES
        }
        return CaptureSettings(
            notificationCaptureEnabled = prefs.getBoolean(KEY_ENABLED, false),
            notificationAllowedPackages = notificationPackages,
            accessibilityCaptureEnabled = prefs.getBoolean(KEY_ACCESSIBILITY_ENABLED, false),
            accessibilityAllowedPackages = accessibilityPackages,
            accessibilityAiClassifyEnabled = prefs.getBoolean(KEY_ACCESSIBILITY_AI_CLASSIFY, false),
            accessibilityAllowDetailPage = prefs.getBoolean(KEY_ACCESSIBILITY_ALLOW_DETAIL_PAGE, false),
            floatingBallTapScreenCapture = prefs.getBoolean(KEY_FLOATING_BALL_TAP_SCREEN_CAPTURE, false)
        )
    }

    fun setNotificationCaptureEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ENABLED, enabled) }
        _settings.value = _settings.value.copy(notificationCaptureEnabled = enabled)
    }

    fun setPackageAllowed(packageName: String, allowed: Boolean) {
        val clean = packageName.trim()
        if (clean.isEmpty()) return
        val next = _settings.value.notificationAllowedPackages.toMutableSet().apply {
            if (allowed) add(clean) else remove(clean)
        }.toSet()
        setAllowedPackages(next)
    }

    fun setAllowedPackages(packages: Set<String>) {
        val clean = packages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        prefs.edit { putStringSet(KEY_ALLOWED_PACKAGES, clean) }
        _settings.value = _settings.value.copy(notificationAllowedPackages = clean)
    }

    fun setAccessibilityCaptureEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ACCESSIBILITY_ENABLED, enabled) }
        _settings.value = _settings.value.copy(accessibilityCaptureEnabled = enabled)
    }

    fun setAccessibilityPackageAllowed(packageName: String, allowed: Boolean) {
        val clean = packageName.trim()
        if (clean.isEmpty() || clean == appContext.packageName) return
        val next = _settings.value.accessibilityAllowedPackages.toMutableSet().apply {
            if (allowed) add(clean) else remove(clean)
        }.toSet()
        setAccessibilityAllowedPackages(next)
    }

    fun setAccessibilityAllowedPackages(packages: Set<String>) {
        val clean = packages.map { it.trim() }
            .filter { it.isNotEmpty() && it != appContext.packageName }
            .toSet()
        prefs.edit { putStringSet(KEY_ACCESSIBILITY_ALLOWED_PACKAGES, clean) }
        _settings.value = _settings.value.copy(accessibilityAllowedPackages = clean)
    }

    fun setAccessibilityAiClassifyEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ACCESSIBILITY_AI_CLASSIFY, enabled) }
        _settings.value = _settings.value.copy(accessibilityAiClassifyEnabled = enabled)
    }

    fun setAccessibilityAllowDetailPage(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ACCESSIBILITY_ALLOW_DETAIL_PAGE, enabled) }
        _settings.value = _settings.value.copy(accessibilityAllowDetailPage = enabled)
    }

    fun setFloatingBallTapScreenCapture(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_FLOATING_BALL_TAP_SCREEN_CAPTURE, enabled) }
        _settings.value = _settings.value.copy(floatingBallTapScreenCapture = enabled)
    }

    fun reloadFromDisk() {
        _settings.value = readFromPrefs()
    }

    companion object {
        /** 安装包未声明截图能力时不要展示可用的外发开关。 */
        fun supportsPaymentScreenshots(context: Context): Boolean {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return false
            val manager = context.getSystemService(AccessibilityManager::class.java) ?: return false
            val expected = context.packageName + ".accessibility.AccessibilityBookkeepingService"
            return manager.installedAccessibilityServiceList.any {
                it.resolveInfo?.serviceInfo?.name == expected &&
                    it.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT != 0
            }
        }

        private const val PREFS_NAME = "tuanji_capture_prefs"
        private const val KEY_ENABLED = "notification_capture_enabled"
        private const val KEY_ALLOWED_PACKAGES = "notification_allowed_packages"
        private const val KEY_ACCESSIBILITY_ENABLED = "accessibility_capture_enabled"
        private const val KEY_ACCESSIBILITY_ALLOWED_PACKAGES = "accessibility_allowed_packages"
        private const val KEY_ACCESSIBILITY_AI_CLASSIFY = "accessibility_ai_classify_enabled"
        private const val KEY_ACCESSIBILITY_ALLOW_DETAIL_PAGE = "accessibility_allow_detail_page"
        private const val KEY_FLOATING_BALL_TAP_SCREEN_CAPTURE = "floating_ball_tap_screen_capture"

        @Volatile
        private var instance: CaptureSettingsStore? = null

        fun getInstance(context: Context): CaptureSettingsStore =
            instance ?: synchronized(this) {
                instance ?: CaptureSettingsStore(context).also { instance = it }
            }

        /** 系统“通知使用权”是否已授予本应用。 */
        fun isNotificationListenerAuthorized(context: Context): Boolean {
            val enabled = NotificationManagerCompat.getEnabledListenerPackages(context.applicationContext)
            return context.applicationContext.packageName in enabled
        }

        /** 系统“无障碍”是否已启用本应用的无障碍自动记账服务。 */
        fun isAccessibilityServiceAuthorized(context: Context): Boolean {
            val appContext = context.applicationContext
            val expectedName = appContext.packageName + ".accessibility.AccessibilityBookkeepingService"
            val manager = appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return false
            return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { info ->
                    val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
                    serviceInfo.packageName == appContext.packageName && serviceInfo.name == expectedName
                }
        }
    }
}
