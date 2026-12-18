package com.hanul.autocall

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** 멈춰 있을 때 보이는 동그라미 테두리. 도는 애니메이션은 없앴다 (선우 12-18). */
class Spinner(context: Context, private val stroke: Float, color: Int, private val idleColor: Int? = null) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        this.color = color
    }
    private val box = RectF()

    /** [idleColor]가 있으면 늘 그 색 테두리 전체를 그린다. 없으면 보이지 않는다. 돌지 않는다. */
    init { visibility = if (idleColor != null) VISIBLE else GONE }

    fun spin(@Suppress("UNUSED_PARAMETER") on: Boolean) {
        visibility = if (idleColor != null) VISIBLE else GONE
    }

    override fun onDraw(canvas: Canvas) {
        val c = idleColor ?: return
        val h = stroke / 2
        box.set(h, h, width - h, height - h)
        paint.color = c
        canvas.drawOval(box, paint)
    }
}
