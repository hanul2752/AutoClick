package com.hanul.autocall

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

private val STRIP_OK = 0xFF2E9E5B.toInt()
private val STRIP_WARN = 0xFFD9830A.toInt()
private val STRIP_LOCK = 0xFFE0001A.toInt()

/** 메인 하단(탭 바로 위) 한 줄 띠: 남은 일수 + 날짜(오른쪽 끝). 코드가 필요하면 날짜 자리에 [코드 받기]. 설명 글은 넣지 않는다. */
fun Activity.trialStrip(onGetCode: () -> Unit): View {
    val st = Trial.status(this)
    val (bg, left) = when (st) {
        is Trial.Status.Active -> (if (st.remaining <= 7) STRIP_WARN else STRIP_OK) to "남은 ${st.remaining}일"
        is Trial.Status.Expired -> STRIP_LOCK to "사용 기간이 끝났습니다"
        else -> STRIP_LOCK to "코드가 필요합니다"
    }
    return hbox(10).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = roundRect(bg, dp(16).toFloat())
        setPadding(dp(16), dp(10), dp(16), dp(10))
        addView(label(left, 18f, 0xFFFFFFFF.toInt(), HEAVY).apply { isSingleLine = true })
        val spacer = View(context)
        addView(spacer, lp(0, 1, 1f))
        fun codeButton() = label("코드 받기", 15f, bg, HEAVY).apply {
            gravity = Gravity.CENTER
            background = roundRect(0xFFFFFFFF.toInt(), dp(18).toFloat())
            setPadding(dp(14), dp(7), dp(14), dp(7))
            isClickable = true
            setOnClickListener { onGetCode() }
        }
        if (st is Trial.Status.Active) {
            if (st.remaining <= 7) addView(codeButton())
            addView(label(TrialCore.format(st.lastDay) + "까지", 15f, 0xFFFFFFFF.toInt(), BOLD).apply { isSingleLine = true })
        } else addView(codeButton())
    }
}

/** 코드 받기 화면: 기기 번호(자동), 전화번호, 체험/30일 고르기, 요청 보내기, 직접 붙여넣기. 코드가 오면 앱이 자동으로 받는다. */
fun Activity.codeScreen(onApplied: () -> Unit): View {
    val root = vbox(12)
    val handler = Handler(Looper.getMainLooper())
    var kind = "trial"
    val statusBox = vbox()
    val deviceHex = Trial.deviceHex(this)

    fun setStatus(text: String?, color: Int = 0xFFFFF6E0.toInt(), fg: Int = 0xFF8A5A00.toInt()) {
        statusBox.removeAllViews()
        if (text == null) return
        statusBox.addView(label(text, 16f, fg, BOLD).apply {
            background = roundRect(color, dp(14).toFloat())
            setPadding(dp(14), dp(12), dp(14), dp(12))
        })
    }

    fun refreshPending() {
        if (Trial.hasPending(this)) setStatus("⏳ 요청을 보냈습니다 (${Trial.savedPhone(this)})")
    }
    refreshPending()
    root.addView(statusBox)

    root.addView(card(16, 14).apply {
        addView(label("내 기기 번호", 13f, Palette.TEXT2, BOLD))
        addView(label(TrialCore.groupDevice(deviceHex), 22f, Palette.TEXT, HEAVY).apply {
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(0, dp(10), 0, dp(4))
        })
    })

    val phone = EditText(this).apply {
        setText(Trial.savedPhone(context))
        hint = "010-0000-0000"
        inputType = InputType.TYPE_CLASS_PHONE
        setSingleLine()
        textSize = 18f
        setTextColor(Palette.TEXT)
        background = inputBg()
        setPadding(dp(14), dp(10), dp(14), dp(10))
    }
    root.addView(card(16, 14).apply {
        addView(label("전화번호", 13f, Palette.TEXT2, BOLD))
        addView(phone, lp(MATCH, dp(52)).apply { topMargin = dp(6) })
        addView(label("어떤 코드가 필요하세요?", 13f, Palette.TEXT2, BOLD).apply { setPadding(0, dp(14), 0, dp(6)) })
        addView(Segment(context, listOf("체험 7일", "30일"), 0) { kind = if (it == 0) "trial" else "30" }.view)
        addView(pillButton("요청 보내기", Palette.ACCENT, Palette.ON_DARK, heightDp = 52) {
            val num = phone.text.toString().filter { it.isDigit() || it == '-' || it == '+' }
            if (num.filter { it.isDigit() }.length < 9) {
                Toast.makeText(context, "전화번호를 입력하십시오", Toast.LENGTH_SHORT).show()
                return@pillButton
            }
            setStatus("요청을 보내는 중…")
            Trial.request(context, num, kind) { ok ->
                runOnUiThread {
                    if (ok) setStatus("⏳ 요청을 보냈습니다 ($num)")
                    else setStatus("보내지 못했습니다. 인터넷을 확인하고 다시 눌러 주십시오", 0xFFFDE4E0.toInt(), 0xFFB00020.toInt())
                }
            }
        }, lp(MATCH, dp(52)).apply { topMargin = dp(14) })
    })

    val paste = EditText(this).apply {
        hint = "받은 코드를 붙여넣으세요"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        minLines = 3
        textSize = 14f
        setTextColor(Palette.TEXT)
        background = inputBg()
        setPadding(dp(14), dp(10), dp(14), dp(10))
    }
    root.addView(card(16, 14).apply {
        addView(label("코드를 직접 받으셨다면", 13f, Palette.TEXT2, BOLD))
        addView(paste, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        addView(pillButton("코드 적용", Palette.SOFT, Palette.TEXT, heightDp = 48) {
            val err = Trial.apply(context, paste.text.toString())
            if (err == null) onApplied()
            else setStatus(err, 0xFFFDE4E0.toInt(), 0xFFB00020.toInt())
        }, lp(MATCH, dp(48)).apply { topMargin = dp(10) })
    })

    // 요청을 보낸 뒤에는 5초마다 코드가 왔는지 확인해 자동으로 받는다 (화면이 열려 있는 동안).
    val tick = object : Runnable {
        override fun run() {
            if (!root.isAttachedToWindow) return
            if (Trial.hasPending(this@codeScreen)) {
                Trial.poll(this@codeScreen) { applied -> if (applied) runOnUiThread { onApplied() } }
            }
            handler.postDelayed(this, 5000)
        }
    }
    root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { handler.postDelayed(tick, 3000) }
        override fun onViewDetachedFromWindow(v: View) { handler.removeCallbacks(tick) }
    })
    return root
}
