package com.screentranslate.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.screentranslate.R
import com.screentranslate.core.AppConstants
import com.screentranslate.core.OverlayBubble
import com.screentranslate.core.SettingsStore

/**
 * 悬浮窗控制器。
 *
 * 三块悬浮层：
 *  1. 控制球（可触摸、可拖动）—— 仅此窗口拦截触摸；
 *  2. 译文气泡窗（FLAG_NOT_TOUCHABLE 穿透触摸）—— 不拦截任何点击/滑动/输入；
 *  3. 选区翻译层（用户主动触发，可触摸）。
 *
 * 全部使用 TYPE_APPLICATION_OVERLAY（Android 8.0+），需要 SYSTEM_ALERT_WINDOW。
 */
class OverlayController(private val context: Context) {

    private val wm = context.getSystemService(WindowManager::class.java)
    private val settings = SettingsStore.get(context)

    private var bubbleWindow: FrameLayout? = null
    private var controlView: ControlBallView? = null
    private var controlParams: WindowManager.LayoutParams? = null
    private var selectionWindow: FrameLayout? = null
    private var selectionView: SelectionOverlayView? = null

    val isControlShowing: Boolean get() = controlView != null

    // ---------- 控制球 ----------

    fun showControl(onTap: () -> Unit, onLongPress: () -> Unit) {
        if (controlView != null) return

        val ball = ControlBallView(context)
        ball.paused = settings.paused
        ball.onTap = onTap
        ball.onLongPress = onLongPress
        ball.onMoveBy = { dx, dy -> moveControl(dx, dy) }

        val size = dp(56)
        val params = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = restoreControlX()
            y = restoreControlY()
        }

        runCatching { wm.addView(ball, params) }.onFailure { return }

        controlView = ball
        controlParams = params
    }

    fun hideControl() {
        controlView?.let { runCatching { wm.removeView(it) } }
        controlView = null
        controlParams = null
    }

    fun updateControlPaused(paused: Boolean) {
        controlView?.paused = paused
    }

    private fun moveControl(dx: Float, dy: Float) {
        val p = controlParams ?: return
        val v = controlView ?: return
        val screenW = context.resources.displayMetrics.widthPixels
        val screenH = context.resources.displayMetrics.heightPixels
        p.x = (p.x + dx.toInt()).coerceIn(0, screenW - v.width)
        p.y = (p.y + dy.toInt()).coerceIn(0, screenH - v.height)
        runCatching { wm.updateViewLayout(v, p) }
        settings.controlX = p.x
        settings.controlY = p.y
    }

    private fun restoreControlX(): Int {
        val saved = settings.controlX
        if (saved >= 0) return saved
        return context.resources.displayMetrics.widthPixels - dp(72)
    }

    private fun restoreControlY(): Int {
        val saved = settings.controlY
        if (saved >= 0) return saved
        return context.resources.displayMetrics.heightPixels / 2
    }

    // ---------- 译文气泡（穿透触摸） ----------

    fun showBubbles(items: List<OverlayBubble>) {
        if (items.isEmpty()) {
            clearBubbles()
            return
        }
        val container = ensureBubbleWindow() ?: return
        val keys = items.map { it.source }.toSet()

        // 移除已消失的原文气泡
        for (i in container.childCount - 1 downTo 0) {
            val child = container.getChildAt(i)
            val key = child.tag as? String
            if (key !in keys) container.removeView(child)
        }

        // 新增 / 更新
        for (item in items) {
            var tv = container.findViewWithTag<TextView>(item.source)
            if (tv == null) {
                tv = createBubble(item.source)
                container.addView(tv, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                ))
            }
            tv.text = render(item)
            tv.alpha = settings.bubbleOpacity
            positionBubble(tv, item.bounds)
        }
    }

    fun clearBubbles() {
        bubbleWindow?.removeAllViews()
    }

    /** 在屏幕顶部居中显示一条状态提示（如“正在下载翻译模型…”），数秒后自动消失 */
    fun showStatusBubble(message: String) {
        val container = ensureBubbleWindow() ?: return
        container.findViewWithTag<TextView>("status_bubble")?.let { container.removeView(it) }
        val tv = TextView(context).apply {
            tag = "status_bubble"
            text = message
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.argb(230, 33, 33, 33))
                cornerRadius = dp(20).toFloat()
            }
        }
        container.addView(tv, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = dp(90) })
        tv.postDelayed({ runCatching { container.removeView(tv) } }, 6000)
    }

    private fun ensureBubbleWindow(): FrameLayout? {
        bubbleWindow?.let { return it }
        val container = FrameLayout(context)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            // 关键：FLAG_NOT_TOUCHABLE 让整个译文层完全穿透触摸
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        return try {
            wm.addView(container, params)
            bubbleWindow = container
            container
        } catch (e: Exception) {
            null
        }
    }

    private fun createBubble(tag: String): TextView {
        val tv = TextView(context).apply {
            this.tag = tag
            textSize = 13f
            setTextColor(ContextCompat.getColor(context, R.color.bubble_text))
            setPadding(dp(8), dp(5), dp(8), dp(5))
            maxWidth = (context.resources.displayMetrics.widthPixels * 0.7f).toInt()
            background = GradientDrawable().apply {
                setColor(ContextCompat.getColor(context, R.color.bubble_bg))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), ContextCompat.getColor(context, R.color.bubble_border))
            }
        }
        return tv
    }

    private fun render(item: OverlayBubble): String =
        if (settings.showSource && item.source != item.translated)
            "${item.translated}\n${item.source}"
        else item.translated

    private fun positionBubble(tv: TextView, bounds: Rect?) {
        val lp = tv.layoutParams as FrameLayout.LayoutParams
        if (bounds == null) {
            lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            lp.topMargin = dp(120)
            lp.leftMargin = 0
        } else {
            lp.gravity = Gravity.TOP or Gravity.START
            val screenH = context.resources.displayMetrics.heightPixels
            val gap = dp(4)
            lp.leftMargin = bounds.left.coerceAtLeast(0)
            // 优先放在原文下方；若超出屏幕底部则放在原文上方
            var top = bounds.bottom + gap
            val measured = tv.height
            if (top + measured > screenH) {
                top = (bounds.top - measured - gap).coerceAtLeast(0)
            }
            lp.topMargin = top
        }
        tv.layoutParams = lp
    }

    // ---------- 选区翻译层 ----------

    fun showSelection(onConfirm: (Rect) -> Unit, onCancel: () -> Unit) {
        if (selectionWindow != null) return

        val container = FrameLayout(context)
        val sel = SelectionOverlayView(context)

        // 顶部按钮栏
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val cancelBtn = Button(context).apply {
            text = context.getString(R.string.selection_cancel)
            setOnClickListener {
                onCancel()
                hideSelection()
            }
        }
        val confirmBtn = Button(context).apply {
            text = context.getString(R.string.selection_confirm)
            setOnClickListener {
                onConfirm(sel.getSelectionRect())
            }
        }
        bar.addView(cancelBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        })
        bar.addView(confirmBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(6)
        })

        container.addView(sel, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        container.addView(bar, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        ))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        runCatching { wm.addView(container, params) }.onFailure { return }
        selectionWindow = container
        selectionView = sel
    }

    fun hideSelection() {
        selectionWindow?.let { runCatching { wm.removeView(it) } }
        selectionWindow = null
        selectionView = null
    }

    fun destroy() {
        hideControl()
        hideSelection()
        bubbleWindow?.let { runCatching { wm.removeView(it) } }
        bubbleWindow = null
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()
    private fun dp(v: Float): Float = v * context.resources.displayMetrics.density
}
