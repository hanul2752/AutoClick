package com.hanul.autocall

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * 동그라미 안의 상태 모양 (선우 요청): 시작 전·정지 바로콜 마크(번개 그대로), 찾는 중 마크(번개 반짝임, 펼친 메뉴도 같음), 운행 중 ⏸.
 * 여백 없이 동그라미 안쪽에 꽉 차게 그린다 (테두리 [inset]만 비움).
 */
class StateIcon(context: Context, private val inset: Float) : View(context) {
    enum class Shape { PLAY, PAUSE, STOP, MARK }

    var shape: Shape = Shape.MARK
        set(v) { field = v; invalidate() }

    /** 마크의 번개를 반짝일지 (찾는 중일 때만, 선우). */
    var blink: Boolean = false
        set(v) { field = v; invalidate() }

    /** 마크 번개 테두리 색 = 동그라미 바탕색 (메인 화면 테스트 모드는 회색). */
    var markBg: Int = Palette.RED
        set(v) { field = v; invalidate() }

    /** 메인 큰 마크용 깊이감: 바탕 원에 위→아래 그라데이션, 윗선 하이라이트, 가는 테두리 (선우 12-18). 작은 마크(떠 있는 메뉴 등)는 평면. */
    var depth: Boolean = false
        set(v) { field = v; invalidate() }

    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private var midColor = Palette.RED
    private var discShader: Shader? = null

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
        return android.graphics.Color.argb(255, ch(android.graphics.Color.red(a), android.graphics.Color.red(b)),
            ch(android.graphics.Color.green(a), android.graphics.Color.green(b)), ch(android.graphics.Color.blue(a), android.graphics.Color.blue(b)))
    }

    /** 깊이감 바탕: 빨강이면 #FF3B30→#E0001A, 다른 색(수동 수락 녹색 등)은 같은 색의 밝은→어두운 톤. */
    private fun drawDisc(canvas: Canvas, cx: Float, cy: Float) {
        val rad = minOf(width, height) / 2f
        val top = if (markBg == Palette.RED) 0xFFFF3B30.toInt() else blend(markBg, 0xFFFFFFFF.toInt(), 0.14f)
        val bottom = if (markBg == Palette.RED) 0xFFE0001A.toInt() else blend(markBg, 0xFF000000.toInt(), 0.16f)
        midColor = blend(top, bottom, 0.5f)
        disc.style = Paint.Style.FILL
        discShader = LinearGradient(0f, cy - rad, 0f, cy + rad, top, bottom, Shader.TileMode.CLAMP)
        disc.shader = discShader
        canvas.drawCircle(cx, cy, rad, disc)
        disc.shader = RadialGradient(cx, cy - rad * 0.9f, rad * 1.5f, 0x29FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, rad, disc)
        disc.shader = null
        disc.style = Paint.Style.STROKE
        disc.strokeWidth = rad * 0.02f
        disc.color = 0x40FFFFFF
        canvas.drawCircle(cx, cy, rad * 0.985f, disc)
        disc.color = 0xB3D0001A.toInt()
        canvas.drawCircle(cx, cy, rad * 0.995f, disc)
    }

    var color: Int
        get() = paint.color
        set(v) { paint.color = v; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    /** 바로콜 마크 (앱 아이콘): 운전대 + 번개. 번개는 찾는 중에만 반짝인다 (선우 요청). */
    private fun drawMark(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        // 앱 아이콘과 같은 크기: 번개 끝이 동그라미 밖으로 나가지 않을 만큼 꽉 차게 (테두리 없음, 선우).
        val k = minOf(width, height) / 82f
        fun x(v: Float) = cx + (v - 54f) * 0.9f * k
        fun y(v: Float) = cy + (v - 54f) * 0.9f * k
        if (depth) drawDisc(canvas, cx, cy)
        // 모양은 원래 바로콜 마크 그대로: 링 + 운전대 막대(9·3·6시). 깊이감 마크만 붉은 그림자를 더한다 (선우 12-18).
        val shadowR = 2.4f * k
        line.color = color
        line.strokeWidth = 7f * 0.9f * k
        if (depth) line.setShadowLayer(shadowR, 0f, 1.8f * k, 0x66A00014)
        canvas.drawCircle(cx, cy, 33f * 0.9f * k, line)
        canvas.drawLine(x(23f), y(54f), x(42f), y(54f), line)
        canvas.drawLine(x(66f), y(54f), x(85f), y(54f), line)
        canvas.drawLine(x(54f), y(66f), x(54f), y(87f), line)
        line.clearShadowLayer()
        path.reset()
        path.moveTo(x(66f), y(14f)); path.lineTo(x(32f), y(60f)); path.lineTo(x(52f), y(60f))
        path.lineTo(x(42f), y(94f)); path.lineTo(x(78f), y(46f)); path.lineTo(x(58f), y(46f)); path.close()
        // 반짝임: 1초마다 밝았다 흐려짐 (선우 12-12, 예전 1.2초). 반짝이지 않을 때는 늘 밝게.
        val t = (android.os.SystemClock.uptimeMillis() % 1000L) / 1000f
        val glow = if (blink) 0.25f + 0.75f * (0.5f + 0.5f * kotlin.math.cos(t * 2f * Math.PI.toFloat())) else 1f
        // 번개 바깥 테두리: 번개 끝이 바깥 동그라미 밖으로 튀어나오지 않게 가늘게 (선우 12-17, 10 → 6).
        // 깊이감 마크는 그라데이션 바탕의 가운데 색으로 칠해 번개 테두리가 도드라지지 않게 한다.
        val under = if (depth) midColor else markBg
        line.color = under
        // 바탕과 같은 그라데이션으로 칠해, 예전처럼 바탕에 녹아 고리만 끊어 보이게 한다 (모양 그대로).
        if (depth) line.shader = discShader
        line.strokeWidth = 6f * 0.9f * k
        canvas.drawPath(path, line)
        line.shader = null
        // 번개 안쪽은 바탕색으로 먼저 채운다: 번개가 흐려질 때 뒤의 운전대가 흰 점처럼 비쳐 보였다 (선우 12-17, 5번).
        // 운전대는 번개 바깥에 그대로 둔다.
        paint.color = under
        paint.alpha = 255
        if (depth) paint.shader = discShader
        canvas.drawPath(path, paint)
        paint.shader = null
        // 번개: 위 #FFE033 → 아래 #FFB800 쨍한 노랑, 깊이감 마크는 붉은 그림자
        paint.color = BOLT
        paint.shader = LinearGradient(0f, y(14f), 0f, y(94f), 0xFFFFE033.toInt(), 0xFFFFB800.toInt(), Shader.TileMode.CLAMP)
        if (depth) paint.setShadowLayer(shadowR, 0f, 1.8f * k, 0x66A00014)
        paint.alpha = (glow * 255).toInt()
        canvas.drawPath(path, paint)
        paint.clearShadowLayer()
        paint.shader = null
        paint.alpha = 255
        if (blink) postInvalidateDelayed(50)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        // 안쪽 동그라미 반지름: 테두리를 빼고.
        val r = minOf(width, height) / 2f - inset
        if (r <= 0) return
        path.reset()
        if (shape == Shape.MARK) {
            val keep = paint.color
            drawMark(canvas, cx, cy, r)
            paint.color = keep
            return
        }
        when (shape) {
            Shape.MARK -> Unit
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

    companion object {
        /** 번개 노랑 (앱 아이콘과 같음). */
        const val BOLT = 0xFFFFD21F.toInt()
    }
}
