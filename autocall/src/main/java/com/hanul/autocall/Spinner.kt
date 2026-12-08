package com.hanul.autocall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator

/** 작동 중 표시: 동그라미 테두리 선 일부가 빙빙 돈다. */
class Spinner(context: Context, private val stroke: Float, color: Int, private val idleColor: Int? = null) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        this.color = color
    }
    private val box = RectF()
    private var spinning = false
    private val anim = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 1100
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { rotation = it.animatedValue as Float }
    }

    /** [idleColor]가 있으면 멈춰 있을 때 그 색으로 테두리 전체를 그린다. */
    init { visibility = if (idleColor != null) VISIBLE else GONE }

    fun spin(on: Boolean) {
        spinning = on
        if (on) {
            visibility = VISIBLE
            if (!anim.isStarted) anim.start()
        } else {
            anim.cancel()
            rotation = 0f
            visibility = if (idleColor != null) VISIBLE else GONE
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val h = stroke / 2
        box.set(h, h, width - h, height - h)
        if (spinning || idleColor == null) {
            canvas.drawArc(box, 0f, 270f, false, paint)
        } else {
            val c = paint.color
            paint.color = idleColor
            canvas.drawOval(box, paint)
            paint.color = c
        }
    }
}
