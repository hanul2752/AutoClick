package com.hanul.autocall

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import org.json.JSONArray

/** 지도 칸 칠하기: 오픈스트리트맵 위 250m 칸을 눌러 가는 곳을 칠하고 저장한다 (지도를 볼 때만 인터넷). */
class GridActivity : Activity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // 오픈스트리트맵 지도 조각 이용 규칙: 앱 이름을 밝힌다.
            settings.userAgentString = settings.userAgentString + " BaroCall-autocall"
            addJavascriptInterface(Bridge(), "Android")
            loadUrl("file:///android_asset/grid.html")
        }
        val box = android.widget.FrameLayout(this).apply {
            setBackgroundColor(Palette.BG)
            addView(web, android.widget.FrameLayout.LayoutParams(MATCH, MATCH))
        }
        setContentView(box)
        applyInsets(box, top = true, bottom = true)
    }

    inner class Bridge {
        @JavascriptInterface
        fun load(): String = JSONArray(ConfigStore.get(this@GridActivity).cells.toList()).toString()

        @JavascriptInterface
        fun save(json: String) {
            runOnUiThread {
                runCatching {
                    val a = JSONArray(json)
                    val cfg = ConfigStore.get(this@GridActivity)
                    cfg.cells.clear()
                    for (i in 0 until a.length()) a.optString(i).takeIf { it.contains(':') }?.let { cfg.cells += it }
                    ConfigStore.save(this@GridActivity)
                    Toast.makeText(this@GridActivity, "가는 곳 ${cfg.cells.size}칸 저장", Toast.LENGTH_SHORT).show()
                }.onFailure { Toast.makeText(this@GridActivity, "저장하지 못했습니다", Toast.LENGTH_SHORT).show() }
            }
        }

        @JavascriptInterface
        fun close() { runOnUiThread { finish() } }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("window.appBack?appBack():Android.close()", null)
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }
}
