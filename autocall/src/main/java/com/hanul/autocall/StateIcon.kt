package com.hanul.autocall

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * 접힌 메뉴 동그라미 안의 상태 모양 (선우 요청): 찾는 중 ▶, 운행 중 ⏸, 정지 ■.
 * 여백 없이 동그라미 안쪽에 꽉 차게 그린다 (테두리 [inset]만 비움).
 */
class StateIcon(context: Context, private val inset: Float) : View(context) {
    enum class Shape { PLAY, PAUSE, STOP }

    var shape: Shape = Shape.STOP
        set(v) { field = v; invalidate() }

    var color: Int
        get() = paint.color
        set(v) { paint.color = v; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        // 안쪽 동그라미 반지름: 테두리를 빼고.
        val r = minOf(width, height) / 2f - inset
        if (r <= 0) return
        path.reset()
        when (shape) {
            Shape.PLAY -> {
                // 안쪽 동그라미에 닿는 정삼각형 (오른쪽을 가리킴). 무게중심이 가운데.
                val h = r * 0.94f
                path.moveTo(cx + h, cy)
                path.lineTo(cx - h / 2f, cy - h * 0.866f)
                path.lineTo(cx - h / 2f, cy + h * 0.866f)
                path.close()
                canvas.drawPath(path, paint)
            }
            Shape.PAUSE -> {
                // 안쪽 동그라미에 닿는 정사각형 안에 굵은 세로 막대 두 개.
                val half = r * 0.68f
                val bar = half * 2f * 0.34f
                val round = bar * 0.18f
                canvas.drawRoundRect(cx - half, cy - half, cx - half + bar, cy + half, round, round, paint)
                canvas.drawRoundRect(cx + half - bar, cy - half, cx + half, cy + half, round, round, paint)
            }
            Shape.STOP -> {
                // 안쪽 동그라미에 닿는 정사각형.
                val half = r * 0.68f
                val round = half * 0.12f
                canvas.drawRoundRect(cx - half, cy - half, cx + half, cy + half, round, round, paint)
            }
        }
    }
}
