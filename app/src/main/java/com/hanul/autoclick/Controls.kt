package com.hanul.autoclick

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** 알림은 띄우지 않는다. 이전 버전이 남긴 알림이 있으면 지운다. */
object Notifier {
    private const val ID = 1

    fun cancel(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(ID) }
    }
}

/** 알림창 빠른 설정 타일: 컨트롤러 띄우기 → 시작 → 정지. */
class ControlTile : TileService() {

    companion object {
        fun refresh(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, ControlTile::class.java)) }
        }
    }

    private val listener: () -> Unit = { render() }

    override fun onStartListening() {
        super.onStartListening()
        ClickService.addListener(listener)
        render()
    }

    override fun onStopListening() {
        ClickService.removeListener(listener)
        super.onStopListening()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val s = ClickService.instance
        if (s == null) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }
        s.tileAction()
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        val s = ClickService.instance
        tile.icon = Icon.createWithResource(this, R.drawable.ic_hand)
        tile.label = getString(R.string.app_name)
        tile.state = if (s?.running == true) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = when {
            s == null -> "서비스 꺼짐"
            s.running -> "실행 중 · 눌러서 정지"
            s.currentScenario != null -> "눌러서 시작"
            else -> "눌러서 띄우기"
        }
        tile.updateTile()
    }
}
