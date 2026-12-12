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
    /** 콜카드 누름·그 뒤 화면 사진('흐름_')은 따로 최근 이만큼 (놓친 순간 사진을 밀어내지 않게). */
    private const val KEEP_FLOW = 10
    const val FLOW = "흐름_"
    /** 단독배정 창이 바뀔 때마다 찍는 사진('단독_'): 따로 최근 [KEEP_SOLO]장 (스크롤 중 여러 장). */
    const val SOLO = "단독_"
    private const val KEEP_SOLO = 40
    /** 안드로이드가 짧은 간격(약 0.33초) 요청은 거절한다. */
    private const val GAP_MS = 350L
    private var lastAt = 0L
    private val worker = Executors.newSingleThreadExecutor()

    fun dir(service: android.content.Context): File = File(service.filesDir, "shots")

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** 지금 하던 일(누르기·판정)을 다 끝낸 뒤에 찍는다: 요청 자체도 누르기보다 먼저 가지 않게. */
    fun take(service: AccessibilityService, tag: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        main.post { request(service, tag) }
    }

    private fun request(service: AccessibilityService, tag: String) {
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
                    }.onFailure { fail(service, tag, "저장 오류 ${it.javaClass.simpleName}") }
                }

                override fun onFailure(errorCode: Int) {
                    // 너무 자주 찍은 것(1초 안에 또)은 다음 장면에서 찍히니 기록 안 함.
                    if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) return
                    val hint = if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS) " (캡처 권한 없음: 접근성에서 바로콜을 껐다 켜 주세요)" else ""
                    fail(service, tag, "오류 코드 $errorCode$hint")
                }
            })
        }.onFailure { fail(service, tag, "요청 오류 ${it.javaClass.simpleName}") }
    }

    /**
     * 캡처가 안 되면 기록에 남긴다 (5분에 한 번). 12-13 01:06 기록은 사진 없이 글자만 왔는데 왜 못 찍었는지 알 길이 없었다.
     */
    private var failAt = 0L
    private fun fail(ctx: android.content.Context, tag: String, why: String) {
        val now = SystemClock.uptimeMillis()
        if (failAt != 0L && now - failAt < 5 * 60_000L) return
        failAt = now
        runCatching { CallLog.add(ctx, "사진⚠", "화면 캡처 실패 ($tag): $why", "") }
    }

    private fun save(ctx: android.content.Context, bmp: Bitmap, at: Long, tag: String) {
        val d = dir(ctx).apply { mkdirs() }
        val name = SimpleDateFormat("MMdd_HHmmss", Locale.KOREA).format(Date(at)) + "_" + tag.filter { it.isLetterOrDigit() || it == '_' } + ".jpg"
        File(d, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 60, it) }
        val files = d.listFiles().orEmpty().sortedByDescending { it.lastModified() }
        val (solo, rest) = files.partition { it.name.contains(SOLO) }
        val (flow, miss) = rest.partition { it.name.contains(FLOW) }
        solo.drop(KEEP_SOLO).forEach { it.delete() }
        flow.drop(KEEP_FLOW).forEach { it.delete() }
        miss.drop(KEEP).forEach { it.delete() }
    }

    /** '기록 보내기'에 같이 넣을 사진들 (오래된 것부터). */
    fun all(ctx: android.content.Context): List<File> =
        dir(ctx).listFiles()?.filter { it.name.endsWith(".jpg") }?.sortedBy { it.lastModified() }.orEmpty()
}
