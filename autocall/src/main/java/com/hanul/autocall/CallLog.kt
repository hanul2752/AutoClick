package com.hanul.autocall

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 최근 판정 기록 (최대 200개). 잡은 콜, 열어 둔 콜, 넘긴 콜과 그 이유, 그때 화면 글자(최근 60개만). */
object CallLog {
    class Entry(
        val time: Long,
        val verdict: String,
        val reason: String,
        val call: String,
        /** 어느 화면에서 (목록·팝업·상세). */
        val where: String = "",
        /** 그때 화면 글자와 위치 (Snapshot.dump). */
        var screen: String = "",
        /** 조건마다 어떻게 봤는지 (✓/✗ 줄들). */
        val details: String = "",
    )

    private const val MAX = 200
    private const val MAX_SCREENS = 60
    private var cache: MutableList<Entry>? = null
    private val lock = Any()
    private val listeners = mutableSetOf<() -> Unit>()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    /** 기록 정리·파일 쓰기는 이 한 줄짜리 일꾼이 한다 (콜 누르기를 늦추지 않게). */
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    private fun file(context: Context) = File(context.filesDir, "log.json")

    private fun list(context: Context): MutableList<Entry> = synchronized(lock) {
        cache?.let { return it }
        val list = mutableListOf<Entry>()
        runCatching {
            val arr = JSONArray(file(context).readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list += Entry(o.optLong("t"), o.optString("v"), o.optString("r"), o.optString("c"), o.optString("w"), o.optString("s"), o.optString("d"))
            }
        }
        cache = list
        list
    }

    /** 기록 전체 (복사본, 새것부터). */
    fun all(context: Context): List<Entry> = synchronized(lock) { list(context).toList() }

    @Volatile private var lastCrashAt = 0L

    /**
     * 바로콜 안에서 난 오류를 기록한다 (30초에 한 번, 어디서 났는지와 오류 내용). 오류가 나도 앱이 꺼지지 않고
     * 계속 콜을 찾게 하려고 잡은 것이라, 기록을 보고 원인을 고친다. 기록 쓰기에서 또 오류가 나도 무시한다.
     */
    fun crash(context: Context, where: String, t: Throwable) {
        val now = android.os.SystemClock.uptimeMillis()
        if (lastCrashAt != 0L && now - lastCrashAt < 30_000L) return
        lastCrashAt = now
        runCatching {
            add(context, "오류⚠", "$where 중 오류 → 꺼지지 않고 계속 찾음 (${t.javaClass.simpleName}: ${t.message.orEmpty().take(200)})", "", "앱", "", t.stackTraceToString().take(3000))
        }
    }

    fun add(context: Context, verdict: String, reason: String, call: String, where: String = "", screen: String = "", details: String = "") =
        addLater(context, verdict, reason, call, where) { screen to details }

    /** 화면 글자·조건 줄처럼 만드는 데 시간이 드는 것은 [extra]로 넘기면 뒤에서 만든다. 시각은 지금. */
    fun addLater(context: Context, verdict: String, reason: String, call: String, where: String, extra: () -> Pair<String, String>) {
        val time = System.currentTimeMillis()
        val app = context.applicationContext
        worker.execute {
            val (screen, details) = runCatching(extra).getOrDefault("" to "")
            synchronized(lock) {
                val list = list(app)
                // 뒤에서 만들어도 시각 순서는 지킨다.
                val at = list.indexOfFirst { it.time <= time }.let { if (it < 0) list.size else it }
                list.add(at, Entry(time, verdict, reason, call, where, screen, details))
                while (list.size > MAX) list.removeAt(list.size - 1)
                list.drop(MAX_SCREENS).forEach { it.screen = "" }
            }
            save(app)
        }
    }

    fun clear(context: Context) {
        val app = context.applicationContext
        worker.execute {
            synchronized(lock) { list(app).clear() }
            save(app)
        }
    }

    private fun save(context: Context) {
        val arr = JSONArray()
        all(context).forEach { arr.put(JSONObject().put("t", it.time).put("v", it.verdict).put("r", it.reason).put("c", it.call).put("w", it.where).put("s", it.screen).put("d", it.details)) }
        runCatching { file(context).writeText(arr.toString()) }
        main.post { listeners.toList().forEach { it() } }
    }

    /** 보내기용 글 파일: 앱 버전, 설정(규칙), 기록과 화면 글자. */
    fun export(context: Context): File {
        val sb = StringBuilder()
        sb.append("바로콜 기록 · 버전 ").append(Updater.currentVersion(context))
            .append(" · 만든 때 ").append(time(System.currentTimeMillis())).append('\n')
        sb.append("화면 크기 ").append(Screen.size(context).let { "${it.x}x${it.y}" }).append("\n\n")
        sb.append("[설정]\n").append(ConfigStore.get(context).toJson().toString(1)).append("\n\n")
        all(context).forEach { e ->
            sb.append("=== ").append(time(e.time)).append(" · ").append(e.where.ifEmpty { "?" })
                .append(" · ").append(e.verdict).append(" · ").append(e.reason).append('\n')
            sb.append(e.call).append('\n')
            if (e.details.isNotEmpty()) sb.append(e.details).append('\n')
            if (e.screen.isNotEmpty()) sb.append("[화면 글자]\n").append(e.screen).append('\n')
            sb.append('\n')
        }
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        return File(dir, LogProvider.FILE).apply { writeText(sb.toString()) }
    }

    fun time(t: Long): String = SimpleDateFormat("M/d HH:mm:ss", Locale.KOREA).format(Date(t))
}
