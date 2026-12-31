package com.tuanji.bookkeeping.accessibility

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/**
 * 状态栏快捷开关「识屏记账」：
 * - 在支付结果页、微信转账/红包或账单详情页下拉点击，收起下拉栏后不离屏静默识屏入账；
 * - 若尚未开启无障碍服务，则引导前往系统无障碍设置页。
 */
class ScreenCaptureTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        val triggered = AccessibilityBookkeepingService.triggerManualScreenCapture(
            sourceLabel = "快捷开关识屏",
            delayMs = SHADE_DISMISS_DELAY_MS,
            dismissShade = true
        )
        if (!triggered) {
            Toast.makeText(
                applicationContext,
                "请先开启「清欢账本 · 自动记账」无障碍服务",
                Toast.LENGTH_LONG
            ).show()
            openAccessibilitySettings()
        }
        refreshTileState()
    }

    private fun refreshTileState() {
        val tile = qsTile ?: return
        val ready = AccessibilityBookkeepingService.connected
        tile.state = if (ready) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (ready) "点按识屏" else "需开无障碍"
        }
        tile.updateTile()
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                TILE_SETTINGS_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching { startActivityAndCollapse(pendingIntent) }
        } else {
            runCatching { startActivity(intent) }
        }
    }

    companion object {
        private const val SHADE_DISMISS_DELAY_MS = 450L
        private const val TILE_SETTINGS_REQUEST_CODE = 7102
    }
}
