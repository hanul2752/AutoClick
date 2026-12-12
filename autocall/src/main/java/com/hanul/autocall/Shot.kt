package com.hanul.autocall

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.view.Display
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 콜을 놓쳤을 때(콜카드⚠·상세 못 알아봄 등) 화면 사진을 자동으로 남긴다 (선우 12-12, 원인 확인용).
 * 누르기가 먼저이고, 사진은 그 뒤 다른 스레드에서 찍고 저장한다 (콜 잡는 속도에 영향 없음).
 * 안드로이드 11(API 30) 이상에서만. 최근 [KEEP]장만 남긴다.
 */
object Shot {
    private const val KEEP = 20
    /** 너무 자주 찍지 않게 (안드로이드도 짧은 간격 요청은 거절한다). */
    private const val GAP_MS = 2000L
    private var lastAt = 0L
    private val worker = Executors.newSingleThreadExecutor()

    fun dir(service: android.content.Context): File = File(service.filesDir, "shots")

    fun take(service: AccessibilityService, tag: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val now = SystemClock.uptimeMillis()
        if (now - lastAt < GAP_MS) return
        lastAt = now
        val at = System.currentTimeMillis()
        runCatching {
            service.takeScreenshot(Display.DEFAULT_DISPLAY, worker, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    runCatching {
                        val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace) ?: return
                        val bmp = hw.copy(Bitmap.Config.ARGB_8888, false)
                        hw.recycle()
                        result.hardwareBuffer.close()
                        save(service, bmp, at, tag)
                        bmp.recycle()
                    }
                }

                override fun onFailure(errorCode: Int) {}
            })
        }
    }

    private fun save(ctx: android.content.Context, bmp: Bitmap, at: Long, tag: String) {
        val d = dir(ctx).apply { mkdirs() }
        val name = SimpleDateFormat("MMdd_HHmmss", Locale.KOREA).format(Date(at)) + "_" + tag.filter { it.isLetterOrDigit() } + ".jpg"
        File(d, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 60, it) }
        d.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
    }

    /** '기록 보내기'에 같이 넣을 사진들 (오래된 것부터). */
    fun all(ctx: android.content.Context): List<File> =
        dir(ctx).listFiles()?.filter { it.name.endsWith(".jpg") }?.sortedBy { it.lastModified() }.orEmpty()
}
