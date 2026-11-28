package com.screentranslate.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.screentranslate.core.AppConstants
import com.screentranslate.core.ScreenText
import com.screentranslate.core.SettingsStore
import com.screentranslate.engine.TranslationEngine

/**
 * 无障碍服务：读取屏幕文本节点（首选方案，无需截屏）。
 *
 * 只读取，不改动：
 *  - 不执行 performAction / 不模拟点击；
 *  - 不注入文本；
 *  - 不做任何持久化，文本仅在内存中流转。
 *
 * 事件触发防抖：窗口内容变化/滚动/状态变化等高频事件在 800ms 内合并为一次提取。
 */
class ScreenReaderAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val settings get() = SettingsStore.get(this)

    private val debounceRunnable = Runnable { extractAndDispatch() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        // 服务连接后立即做一次提取，便于用户开启后马上看到效果
        handler.removeCallbacks(debounceRunnable)
        handler.postDelayed(debounceRunnable, 300L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!settings.enabled) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                handler.removeCallbacks(debounceRunnable)
                handler.postDelayed(debounceRunnable, AppConstants.ACCESSIBILITY_DEBOUNCE_MS)
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(debounceRunnable)
        super.onDestroy()
    }

    private fun extractAndDispatch() {
        val root = rootInActiveWindow ?: return
        val items = collectTextNodes(root)
        TranslationEngine.onAccessibilityText(items)
    }

    /**
     * 迭代遍历节点树，收集可见、在屏内、带文本的节点。
     * 跳过本应用自身与系统 UI（通知栏/导航栏），避免翻译自身或无关系统元素。
     */
    private fun collectTextNodes(root: AccessibilityNodeInfo): List<ScreenText> {
        val out = mutableListOf<ScreenText>()
        val screenRect = Rect().apply {
            right = resources.displayMetrics.widthPixels
            bottom = resources.displayMetrics.heightPixels
        }
        val tmpRect = Rect()

        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var budget = 3000 // 节点预算，防止超长遍历阻塞

        while (stack.isNotEmpty() && budget-- > 0) {
            val node = stack.removeLast()

            // 先取子节点（getChild 返回的节点独立于父节点，recycle 父节点不影响它们）
            val childCount = node.childCount
            val children = Array<AccessibilityNodeInfo?>(childCount) { i ->
                if (i < childCount) node.getChild(i) else null
            }

            val text = node.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                val pkg = node.packageName?.toString().orEmpty()
                if (pkg != AppConstants.PACKAGE_NAME && pkg != "com.android.systemui") {
                    node.getBoundsInScreen(tmpRect)
                    if (tmpRect.width() > 0 && tmpRect.height() > 0 && Rect.intersects(tmpRect, screenRect)) {
                        out.add(ScreenText(text, Rect(tmpRect)))
                    }
                }
            }

            // 回收非根节点，避免泄漏
            if (node !== root) node.recycle()

            for (child in children) {
                if (child != null) stack.addLast(child)
            }
        }

        // 根节点由框架持有，不 recycle
        return out
    }
}
