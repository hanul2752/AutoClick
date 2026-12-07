package com.hanul.autocall

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 최근 판정 기록 (최대 200개). 잡은 콜, 열어 둔 콜, 넘긴 콜과 그 이유. */
object CallLog {
    class Entry(val time: Long, val verdict: String, val reason: String, val call: String)

    private const val MAX = 200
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
                list += Entry(o.optLong("t"), o.optString("v"), o.optString("r"), o.optString("c"))
            }
        }
        cache = list
        return list
    }

    fun add(context: Context, verdict: String, reason: String, call: String) {
        val list = all(context) as MutableList<Entry>
        list.add(0, Entry(System.currentTimeMillis(), verdict, reason, call))
        while (list.size > MAX) list.removeAt(list.size - 1)
        save(context)
    }

    fun clear(context: Context) {
        (all(context) as MutableList<Entry>).clear()
        save(context)
    }

    private fun save(context: Context) {
        val arr = JSONArray()
        all(context).forEach { arr.put(JSONObject().put("t", it.time).put("v", it.verdict).put("r", it.reason).put("c", it.call)) }
        runCatching { file(context).writeText(arr.toString()) }
        listeners.toList().forEach { it() }
    }

    fun time(t: Long): String = SimpleDateFormat("M/d HH:mm:ss", Locale.KOREA).format(Date(t))
}
