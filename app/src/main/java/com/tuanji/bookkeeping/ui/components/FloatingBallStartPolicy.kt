package com.tuanji.bookkeeping.ui.components

/**
 * 纯逻辑：冷启动/恢复时是否应该拉起悬浮球前台服务。
 *
 * - 用户偏好没开：不拉起。
 * - 没有 SYSTEM_ALERT_WINDOW：不拉起（服务内部也会再自检一次）。
 * - Android 13+ 且没有 POST_NOTIFICATIONS：不拉起。前台服务的常驻通知是用户
 *   找到“关闭悬浮球”入口的唯一途径，缺权限时强起只会得到一条系统后台提示，
 *   用户无法关闭，所以这里直接跳过，不抛异常。
 *
 * 调用方在 API < 33 时给 [hasNotificationPermission] 传 true 即可。
 */
fun shouldStartFloatingBall(
    enabled: Boolean,
    canDrawOverlays: Boolean,
    hasNotificationPermission: Boolean
): Boolean = enabled && canDrawOverlays && hasNotificationPermission
