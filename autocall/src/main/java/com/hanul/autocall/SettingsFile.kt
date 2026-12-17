package com.hanul.autocall

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * 설정 공유하기 / 가져오기 (선우): 설정 전체(칸·지역·요금 등)를 글자 파일 하나로 주고받는다.
 * 첫 줄 표시 + JSON. 테스트 모드 두 스위치와 탈출모드는 기기마다 따로 둔다.
 */
object SettingsFile {
    const val MARK = "바로콜 설정"

    /** 보내는 내용 (탈출모드는 끈 상태로, 되돌릴 설정은 빼고). */
    fun text(c: Config, mapSets: JSONObject? = null): String {
        val o = c.toJson().put("escapeOn", false).put("escapeSaved", "")
        // 지도 세팅(이름 붙여 저장한 칸 목록)은 설정 키가 아니라 파일에만 따로 담는다. 예전 파일에는 없다.
        if (mapSets != null) o.put("mapSets", mapSets)
        return MARK + "\n" + o.toString()
    }

    fun write(context: Context): File {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, LogProvider.SETTINGS_FILE)
        f.writeText(text(ConfigStore.get(context), MapSets.all(context)))
        return f
    }

    /** 파일 글자에서 설정을 읽는다. 바로콜 설정이 아니면 null. */
    fun parse(text: String): Config? {
        val a = text.indexOf('{')
        val b = text.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        val o = runCatching { JSONObject(text.substring(a, b + 1)) }.getOrNull() ?: return null
        if (!o.has("v") || !o.has("basePrice")) return null
        return runCatching { Config.fromJson(o) }.getOrNull()
    }

    /** 파일 글자에 든 지도 세팅 (없으면 null: 예전 파일). */
    fun parseMapSets(text: String): JSONObject? {
        val a = text.indexOf('{')
        val b = text.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        return runCatching { JSONObject(text.substring(a, b + 1)).optJSONObject("mapSets") }.getOrNull()
    }

    /** 가져온 설정으로 바꾼다. 테스트 모드는 지금 값 그대로, 탈출모드는 끔. */
    fun apply(context: Context, got: Config, mapSets: JSONObject? = null) {
        val now = ConfigStore.get(context)
        got.practice = now.practice
        got.tmapPractice = now.tmapPractice
        got.escapeOn = false
        got.escapeSaved = ""
        ConfigStore.replace(context, got)
        // 지도 세팅은 지금 것에 더한다 (같은 이름이면 파일 것으로).
        if (mapSets != null) MapSets.merge(context, mapSets)
    }
}
