package com.hanul.autocall

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View

/**
 * 메인 마크 뒤로 퍼져나가는 후광 (선우 12-19): 3겹이 2.4초 주기, 0.8초씩 어긋나 마크에서 바깥으로 퍼지며 옅어진다.
 * 시계 시간으로 직접 그린다: 폰의 '애니메이션 끄기'·절전 설정과 상관없이, 화면이 보이는 동안 늘 돈다.
 * 마크(지름 [baseDp])의 1.55배까지 커지므로 이 뷰는 그보다 크게 잡는다.
 */
class HaloView(context: Context, private val color: Int, private val baseDp: Int = 126) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        val now = SystemClock.uptimeMillis()
        edge.strokeWidth = 3f * d
        for (i in 0 until 3) {
            val p = ((now + i * 800L) % 2400L) / 2400f
            val q = 1f - (1f - p) * (1f - p) // 처음에 빨리 퍼지고 점점 느려진다
            val a = 0.9f * (1f - q) // 크기와 같은 속도로 옅어진다 (예전 애니메이션과 같은 곡선)
            val r = baseDp / 2f * d * (1f + 0.55f * q)
            fill.color = color and 0xFFFFFF or ((0x1F * a).toInt() shl 24)
            edge.color = color and 0xFFFFFF or ((0x66 * a).toInt() shl 24)
            canvas.drawCircle(cx, cy, r, fill)
            canvas.drawCircle(cx, cy, r, edge)
        }
        postInvalidateOnAnimation()
    }
}
