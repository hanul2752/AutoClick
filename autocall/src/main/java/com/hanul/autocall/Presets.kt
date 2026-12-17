package com.hanul.autocall

import android.content.Context
import org.json.JSONObject

/**
 * 설정 프리셋 (선우 12-17): 지금 설정 전체(요금·귀환모드·선호/비선호·칠한 칸 등)와 지도 세팅을 이름을 붙여 저장해 두고,
 * 버튼 하나로 바로 바꾼다. 이름은 마음대로, 계속 추가할 수 있다. 폰에만 저장 (설정 파일 공유와는 따로).
 * 카카오·티맵 수동 수락 스위치는 기기 값 그대로 둔다 (설정 파일 가져오기와 같음).
 */
object Presets {
    private fun prefs(c: Context) = c.getSharedPreferences("presets", Context.MODE_PRIVATE)

    private fun all(c: Context): JSONObject = runCatching { JSONObject(prefs(c).getString("list", "{}") ?: "{}") }.getOrDefault(JSONObject())

    private fun write(c: Context, o: JSONObject) = prefs(c).edit().putString("list", o.toString()).apply()

    /** 마지막으로 불러오거나 저장한 프리셋 (활성 프리셋). 설정을 조금 고쳐도 계속 이 프리셋으로 본다. 없으면 빈 글자. */
    fun active(c: Context): String = prefs(c).getString("active", "")?.takeIf { it in names(c) } ?: ""

    private fun setActive(c: Context, name: String) = prefs(c).edit().putString("active", name).apply()

    /** 저장한 순서대로 이름. */
    fun names(c: Context): List<String> = all(c).keys().asSequence().toList()

    /** 같은 이름이 있으면 덮어쓴다. 이름은 앞뒤 빈칸을 뺀다. 빈 이름은 false. */
    fun save(c: Context, name: String, cfg: Config, mapSets: JSONObject): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        write(c, all(c).put(n, JSONObject().put("config", body(cfg)).put("mapSets", mapSets)))
        setActive(c, n)
        return true
    }

    /**
     * 설정 파일에서 가져온 설정을 이름 붙여 새 프리셋으로만 넣는다 (선우). 지금 설정·활성 프리셋은 건드리지 않는다.
     * 담기는 범위는 save와 같다: 설정 전체(칠한 칸 포함, 수동 수락 스위치 제외) + 지도 세팅(파일에 든 것, 없으면 빈 것).
     * 같은 이름이 있으면 덮어쓴다. 빈 이름은 false.
     */
    fun addImported(c: Context, name: String, got: Config, mapSets: JSONObject?): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        write(c, all(c).put(n, JSONObject().put("config", body(got)).put("mapSets", mapSets ?: JSONObject())))
        return true
    }

    fun delete(c: Context, name: String) {
        write(c, all(c).also { it.remove(name) })
        if (prefs(c).getString("active", "") == name) setActive(c, "")
    }

    /** 이름 바꾸기 (순서는 맨 뒤). 같은 이름이 이미 있거나 빈 이름이면 false. */
    fun rename(c: Context, old: String, name: String): Boolean {
        val n = name.trim()
        val o = all(c)
        if (n.isEmpty() || (n != old && o.has(n))) return false
        val v = o.optJSONObject(old) ?: return false
        o.remove(old)
        write(c, o.put(n, v))
        if (prefs(c).getString("active", "") == old) setActive(c, n)
        return true
    }

    /** 이 프리셋의 설정으로 바꾼다. 지도 세팅은 지금 것에 더한다. 없으면 false. */
    fun apply(c: Context, name: String): Boolean {
        val p = all(c).optJSONObject(name) ?: return false
        val got = runCatching { Config.fromJson(p.getJSONObject("config")) }.getOrNull() ?: return false
        val now = ConfigStore.get(c)
        got.practice = now.practice
        got.tmapPractice = now.tmapPractice
        ConfigStore.replace(c, got)
        p.optJSONObject("mapSets")?.let { MapSets.merge(c, it) }
        setActive(c, name)
        return true
    }

    /** 지금 설정이 이 프리셋과 같은지 (수동 수락 스위치는 빼고 비교). */
    fun matches(c: Context, name: String, cfg: Config): Boolean {
        val p = all(c).optJSONObject(name)?.optJSONObject("config") ?: return false
        return p.toString() == body(cfg).toString()
    }

    private fun body(cfg: Config): JSONObject = cfg.toJson().apply { remove("practice"); remove("tmapPractice") }
}
