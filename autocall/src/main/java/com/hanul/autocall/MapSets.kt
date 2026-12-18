package com.hanul.autocall

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 지도 세팅: 이름을 붙여 저장한 칸 목록 {이름: [칸...]}. 설정(config)과 따로 폰에 저장하고, 설정 파일에는 'mapSets'로 담는다. */
object MapSets {
    private fun prefs(c: Context) = c.getSharedPreferences("mapsets", Context.MODE_PRIVATE)

    fun json(c: Context): String = prefs(c).getString("sets", "{}") ?: "{}"

    fun all(c: Context): JSONObject = runCatching { JSONObject(json(c)) }.getOrDefault(JSONObject())

    private fun write(c: Context, o: JSONObject) = prefs(c).edit().putString("sets", o.toString()).apply()

    fun save(c: Context, name: String, cells: JSONArray) = write(c, all(c).put(name, cells))

    fun delete(c: Context, name: String) = write(c, all(c).also { it.remove(name) })

    /** 이름을 바꾼다 (새 이름이 이미 있으면 그 세팅을 덮어쓴다). */
    fun rename(c: Context, old: String, new: String) {
        val o = all(c)
        val a = o.optJSONArray(old) ?: return
        if (old == new || new.isBlank()) return
        o.remove(old); o.put(new, a); write(c, o)
    }

    /** 파일에서 가져온 세팅을 더한다 (같은 이름이면 가져온 것으로). */
    fun merge(c: Context, add: JSONObject) {
        val o = all(c)
        val it = add.keys()
        while (it.hasNext()) { val k = it.next(); add.optJSONArray(k)?.let { a -> o.put(k, a) } }
        write(c, o)
    }
}
