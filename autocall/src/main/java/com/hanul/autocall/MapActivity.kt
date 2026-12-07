package com.hanul.autocall

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast

/** 금액 지도: PC 금액 지도와 같은 화면. 대표지역별 도착지 금액과 운행 시간 요금을 칠하고 고친다. */
class MapActivity : Activity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            addJavascriptInterface(Bridge(), "Android")
            loadUrl("file:///android_asset/map.html")
        }
        setContentView(web)
        applyInsets(web, top = true, bottom = true)
    }

    inner class Bridge {
        @JavascriptInterface
        fun load(): String = Spots.mapJson(ConfigStore.get(this@MapActivity))

        @JavascriptInterface
        fun save(json: String) {
            runOnUiThread {
                runCatching {
                    Spots.load(ConfigStore.get(this@MapActivity), json)
                    ConfigStore.save(this@MapActivity)
                }.onFailure { Toast.makeText(this@MapActivity, "저장하지 못했어요", Toast.LENGTH_SHORT).show() }
            }
        }

        @JavascriptInterface
        fun close() { runOnUiThread { finish() } }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 저장 안 한 칠하기가 있으면 지도에서 먼저 물어본다.
        web.evaluateJavascript("window.appBack?appBack():Android.close()", null)
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }
}
