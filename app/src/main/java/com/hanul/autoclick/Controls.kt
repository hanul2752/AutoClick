package com.hanul.autoclick

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** 컨트롤러가 떠 있는 동안 보이는 알림. 시작/정지와 닫기를 할 수 있다. */
object Notifier {
    private const val CHANNEL = "controller"
    private const val ID = 1

    fun show(service: ClickService) {
        val s = service.currentScenario ?: return
        if (Build.VERSION.SDK_INT >= 33 &&
            service.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = service.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "컨트롤러", NotificationManager.IMPORTANCE_LOW))
        val running = service.running
        val open = PendingIntent.getActivity(
            service, 0, Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val toggle = Notification.Action.Builder(
            Icon.createWithResource(service, if (running) R.drawable.ic_stop else R.drawable.ic_play),
            if (running) "정지" else "시작",
            ActionReceiver.pending(service, if (running) ActionReceiver.STOP else ActionReceiver.START),
        ).build()
        val close = Notification.Action.Builder(
            Icon.createWithResource(service, R.drawable.ic_close), "닫기",
            ActionReceiver.pending(service, ActionReceiver.CLOSE),
        ).build()
        val n = Notification.Builder(service, CHANNEL)
            .setSmallIcon(R.drawable.ic_hand)
            .setColor(Palette.ACCENT)
            .setContentTitle(s.name)
            .setContentText(if (running) "실행 중 · " + service.statusText() else "대기 중 · 컨트롤러의 ▶를 누르면 시작")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(toggle)
            .addAction(close)
            .build()
        runCatching { nm.notify(ID, n) }
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID)
    }
}

class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val START = "com.hanul.autoclick.START"
        const val STOP = "com.hanul.autoclick.STOP"
        const val CLOSE = "com.hanul.autoclick.CLOSE"

        fun pending(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context, action.hashCode(),
            Intent(context, ActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        val s = ClickService.instance ?: return
        when (intent.action) {
            START -> s.startRunAfterShade()
            STOP -> s.stopRun()
            CLOSE -> s.closeController()
        }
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
