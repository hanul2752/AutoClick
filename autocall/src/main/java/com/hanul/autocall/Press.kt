package com.hanul.autocall

/**
 * 누른 뒤 눌렸는지 확인 (선우 12-11: 안 눌리면 바로 다시).
 * 바로콜이 누르면 [start], 그 앱에서 '눌림'(클릭)이나 화면 바뀜 알림이 오면 [confirm]. 정한 시간에 [missed]면 안 눌린 것.
 */
class PressCheck {
    /** 확인을 기다리는 앱 (없으면 null). */
    var pkg: String? = null
        private set
    /** 지금까지 누른 표 번호 (마지막). */
    var id = 0
        private set
    /** [mark] 뒤 처음 눌림이 확인된 표 번호 (0이면 아직). 몇 번째 누름이 실제로 눌렸는지 기록용. */
    var firstConfirmed = 0
        private set

    /** 새로 세기 시작 (콜 하나를 상세가 뜰 때까지 누르기 시작할 때). */
    fun mark() { firstConfirmed = 0 }

    /** 새로 눌렀다: 앞의 것은 잊고 이 누르기의 표 번호를 준다. */
    fun start(p: String?): Int {
        pkg = p
        return ++id
    }

    /** 앱에서 눌림·화면 바뀜 알림이 왔다. 기다리던 앱이면 true. */
    fun confirm(p: String?): Boolean {
        if (pkg == null || p != pkg) return false
        pkg = null
        if (firstConfirmed == 0) firstConfirmed = id
        return true
    }

    /** [token] 누르기가 아직 확인 안 됐으면 true (그 뒤 다른 누르기를 했으면 false). */
    fun missed(token: Int) = pkg != null && token == id

    fun clear() { pkg = null }
}

/** 바로콜 전체에서 하나 (찾기가 멈춘 뒤 수락 확인도 받게). */
object Press {
    val check = PressCheck()

    /** 콜 앱 화면(창)이 바뀐 마지막 때 (uptime). 누른 뒤 창이 바뀌면 상세가 뜨는 중이라 그 화면을 한 번 더 읽고 나서 다시 누른다. */
    @Volatile var windowAt = 0L
        private set

    /** 접근성 알림: 그 앱에서 눌림(TYPE_VIEW_CLICKED) 또는 화면 바뀜(TYPE_WINDOW_STATE_CHANGED). */
    fun seen(pkg: String?, window: Boolean = false) {
        if (window) windowAt = android.os.SystemClock.uptimeMillis()
        check.confirm(pkg)
    }
}
