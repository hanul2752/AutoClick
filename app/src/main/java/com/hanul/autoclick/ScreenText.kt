package com.hanul.autoclick

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/** 화면에 보이는 글자 하나: 글자와 화면 위치. */
class ScreenTextItem(val text: String, val bounds: Rect, val clickable: Boolean)

/**
 * 접근성으로 지금 화면(다른 앱)에 표시된 글자를 읽는다.
 * 앱이 글자를 그림으로 그리면(게임·웹 일부 등) 읽히지 않는다.
 */
object ScreenText {
    private const val LIMIT = 400

    fun read(service: AccessibilityService): List<ScreenTextItem> {
        val own = service.packageName
        val roots = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            service.windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .mapNotNullTo(roots) { it.root }
        }
        if (roots.isEmpty()) service.rootInActiveWindow?.let { roots += it }
        val out = mutableListOf<ScreenTextItem>()
        for (root in roots) {
            if (root.packageName?.toString() == own) continue
            collect(root, out, false)
        }
        // 위에서 아래, 왼쪽에서 오른쪽 순서
        return out.sortedWith(compareBy<ScreenTextItem> { it.bounds.top }.thenBy { it.bounds.left })
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<ScreenTextItem>, parentClickable: Boolean) {
        if (out.size >= LIMIT) return
        if (!node.isVisibleToUser) return
        val clickable = parentClickable || node.isClickable
        val text = node.text?.toString()?.trim().orEmpty()
            .ifEmpty { node.contentDescription?.toString()?.trim().orEmpty() }
        if (text.isNotEmpty()) {
            val r = Rect()
            node.getBoundsInScreen(r)
            if (!r.isEmpty) out += ScreenTextItem(text.replace('\n', ' '), r, clickable)
        }
        for (i in 0 until node.childCount) {
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            collect(child, out, clickable)
        }
    }
}
