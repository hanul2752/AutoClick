package com.hanul.autocall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator

/** 작동 중 표시: 동그라미 테두리 선 일부가 빙빙 돈다. */
class Spinner(context: Context, private val stroke: Float, color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        this.color = color
    }
    private val box = RectF()
    private val anim = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 1100
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { rotation = it.animatedValue as Float }
    }

    init { visibility = GONE }

    fun spin(on: Boolean) {
        if (on) {
            visibility = VISIBLE
            if (!anim.isStarted) anim.start()
        } else {
            anim.cancel()
            visibility = GONE
        }
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val h = stroke / 2
        box.set(h, h, width - h, height - h)
        canvas.drawArc(box, 0f, 270f, false, paint)
    }
}
