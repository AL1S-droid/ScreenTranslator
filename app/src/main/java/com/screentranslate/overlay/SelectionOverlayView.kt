package com.screentranslate.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.screentranslate.R

/**
 * 选区翻译的全屏半透明选择层。
 *
 * 交互：
 *  - 拖动方框内部：移动选区；
 *  - 拖动右下角手柄：调整选区大小；
 *  - 顶部按钮（由外部容器提供）触发确认/取消。
 *
 * 本视图拦截触摸（进入选区模式即用户主动操作，属预期行为）。
 */
class SelectionOverlayView(context: Context) : View(context) {

    private val minSize = dp(100)
    private val handleSize = dp(48)

    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.selection_dim)
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.selection_border)
        style = Paint.Style.STROKE
        strokeWidth = dp(2)
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.selection_border)
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(14)
        textAlign = Paint.Align.CENTER
    }

    private var rect = RectF()
    private var startRect = RectF()
    private var startX = 0f
    private var startY = 0f
    private var mode = Mode.NONE

    private enum class Mode { NONE, MOVE, RESIZE }

    init {
        isClickable = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (rect.isEmpty) {
            val insetW = w * 0.15f
            val insetH = h * 0.25f
            rect.set(insetW, insetH, w - insetW, h - insetH)
        }
    }

    fun getSelectionRect(): Rect = Rect().apply {
        left = rect.left.toInt()
        top = rect.top.toInt()
        right = rect.right.toInt()
        bottom = rect.bottom.toInt()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)

        // 挖出选区（用 clear 方式显示原图区域）
        canvas.save()
        canvas.clipRect(rect)
        canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        canvas.restore()

        canvas.drawRect(rect, borderPaint)

        // 右下角手柄
        val hx = rect.right
        val hy = rect.bottom
        canvas.drawRect(hx - handleSize / 2, hy - handleSize / 2, hx + handleSize / 2, hy + handleSize / 2, handlePaint)
        canvas.drawRect(hx - handleSize / 4, hy - handleSize / 4, hx + handleSize / 4, hy + handleSize / 4, borderPaint)

        // 提示文字
        canvas.drawText(
            "拖动方框移动 · 拖动右下角调整大小",
            width / 2f,
            rect.bottom + dp(28),
            textPaint
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mode = detectMode(event.x, event.y)
                startRect.set(rect)
                startX = event.x
                startY = event.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - startX
                val dy = event.y - startY
                when (mode) {
                    Mode.MOVE -> {
                        rect.set(startRect)
                        rect.offset(dx, dy)
                        clampRect()
                    }
                    Mode.RESIZE -> {
                        rect.set(startRect)
                        rect.right = (startRect.right + dx).coerceAtLeast(rect.left + minSize)
                        rect.bottom = (startRect.bottom + dy).coerceAtLeast(rect.top + minSize)
                        clampRect()
                    }
                    Mode.NONE -> Unit
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mode = Mode.NONE
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun detectMode(x: Float, y: Float): Mode {
        val nearHandle = x >= rect.right - handleSize && y >= rect.bottom - handleSize
        if (nearHandle) return Mode.RESIZE
        if (rect.contains(x, y)) return Mode.MOVE
        return Mode.NONE
    }

    private fun clampRect() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (rect.left < 0) rect.offset(-rect.left, 0f)
        if (rect.top < 0) rect.offset(0f, -rect.top)
        if (rect.right > w) rect.offset(w - rect.right, 0f)
        if (rect.bottom > h) rect.offset(0f, h - rect.bottom)
        // 再次确保最小尺寸
        rect.right = rect.right.coerceAtLeast(rect.left + minSize).coerceAtMost(w)
        rect.bottom = rect.bottom.coerceAtLeast(rect.top + minSize).coerceAtMost(h)
        rect.left = rect.left.coerceAtLeast(0f)
        rect.top = rect.top.coerceAtLeast(0f)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
    private fun dp(v: Int): Float = v * resources.displayMetrics.density
}
