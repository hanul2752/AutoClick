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
    private val listeners = mutableSetOf<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    private fun file(context: Context) = File(context.filesDir, "log.json")

    fun all(context: Context): List<Entry> {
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
        return list
    }

    fun add(context: Context, verdict: String, reason: String, call: String, where: String = "", screen: String = "", details: String = "") {
        val list = all(context) as MutableList<Entry>
        list.add(0, Entry(System.currentTimeMillis(), verdict, reason, call, where, screen, details))
        while (list.size > MAX) list.removeAt(list.size - 1)
        list.drop(MAX_SCREENS).forEach { it.screen = "" }
        save(context)
    }

    fun clear(context: Context) {
        (all(context) as MutableList<Entry>).clear()
        save(context)
    }

    private fun save(context: Context) {
        val arr = JSONArray()
        all(context).forEach { arr.put(JSONObject().put("t", it.time).put("v", it.verdict).put("r", it.reason).put("c", it.call).put("w", it.where).put("s", it.screen).put("d", it.details)) }
        runCatching { file(context).writeText(arr.toString()) }
        listeners.toList().forEach { it() }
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
