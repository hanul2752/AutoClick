package com.hanul.autocall

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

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

        /** 동·리마다 걸친 칸 (assets/dongs.tsv 그대로). */
        @JavascriptInterface
        fun dongs(): String = runCatching { assets.open("dongs.tsv").bufferedReader().use { it.readText() } }.getOrDefault("")

        /** 이름 붙여 저장한 지도 세팅 {이름: [칸...]}. 설정(config)과 따로 폰에 저장한다. */
        @JavascriptInterface
        fun sets(): String = setsPrefs().getString("sets", "{}") ?: "{}"

        @JavascriptInterface
        fun saveSet(name: String, json: String) {
            runCatching {
                val o = JSONObject(sets())
                o.put(name, JSONArray(json))
                setsPrefs().edit().putString("sets", o.toString()).apply()
            }
        }

        @JavascriptInterface
        fun deleteSet(name: String) {
            runCatching {
                val o = JSONObject(sets())
                o.remove(name)
                setsPrefs().edit().putString("sets", o.toString()).apply()
            }
        }

        /** 현재위치를 한 번 가져와 지도로 알린다 (권한이 없으면 먼저 묻는다). */
        @JavascriptInterface
        fun locate() { runOnUiThread { locateNow() } }

        @JavascriptInterface
        fun close() { runOnUiThread { finish() } }
    }

    private fun setsPrefs() = getSharedPreferences("mapsets", MODE_PRIVATE)

    private fun js(code: String) = web.evaluateJavascript(code, null)

    private fun locateNow() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION), 7)
            return
        }
        val lm = getSystemService(android.location.LocationManager::class.java)
        val last = runCatching {
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        }.getOrNull()
        if (last != null && System.currentTimeMillis() - last.time < 60_000) { js("onLoc(${last.latitude},${last.longitude})"); return }
        val provider = listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER)
            .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (provider == null) {
            if (last != null) js("onLoc(${last.latitude},${last.longitude})") else js("onLocFail('위치(GPS)가 꺼져 있어요')")
            return
        }
        js("onLocFail('위치를 찾는 중이에요')")
        @Suppress("DEPRECATION")
        runCatching {
            lm.requestSingleUpdate(provider, object : android.location.LocationListener {
                override fun onLocationChanged(loc: android.location.Location) { js("onLoc(${loc.latitude},${loc.longitude})") }
            }, android.os.Looper.getMainLooper())
        }.onFailure { js("onLocFail('위치를 못 찾았어요')") }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 7) return
        if (grantResults.any { it == android.content.pm.PackageManager.PERMISSION_GRANTED } && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) locateNow()
        else js("onLocFail('위치 권한이 필요해요')")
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
