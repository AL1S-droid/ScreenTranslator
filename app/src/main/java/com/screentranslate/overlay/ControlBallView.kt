package com.screentranslate.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import com.screentranslate.R
import kotlin.math.abs
import kotlin.math.max

/**
 * 悬浮控制球。
 *
 * 交互设计：
 *  - 拖动：移动悬浮球位置；
 *  - 单击：暂停 / 继续翻译；
 *  - 长按：打开主界面（设置）；
 *  - 运行中为蓝色，暂停为橙色。
 *
 * 仅此控件可接收触摸；译文气泡窗口完全穿透触摸，不影响用户操作。
 */
class ControlBallView(context: Context) : View(context) {

    var paused: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var onTap: (() -> Unit)? = null
    var onLongPress: (() -> Unit)? = null

    /** 拖动回调，参数为相对上次位置的位移（raw px） */
    var onMoveBy: ((Float, Float) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(50, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var moved = false
    private var downTime = 0L

    init {
        isClickable = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = width / 2f - dp(2)

        // 阴影
        canvas.drawCircle(cx + dp(1.5f), cy + dp(1.5f), r, shadowPaint)
        // 主体
        bgPaint.color = if (paused) ContextCompat.getColor(context, R.color.control_paused_bg)
        else ContextCompat.getColor(context, R.color.control_bg)
        canvas.drawCircle(cx, cy, r, bgPaint)

        // 图标：运行中显示“译”，暂停显示“‖”
        textPaint.textSize = if (paused) dp(20) else dp(22)
        val label = if (paused) "‖" else "译"
        val baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, cx, baseline, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                moved = false
                downTime = SystemClock.uptimeMillis()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - lastRawX
                val dy = event.rawY - lastRawY
                if (abs(event.rawX - downRawX) > touchSlop || abs(event.rawY - downRawY) > touchSlop) {
                    moved = true
                }
                if (moved) {
                    onMoveBy?.invoke(dx, dy)
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val duration = SystemClock.uptimeMillis() - downTime
                if (!moved) {
                    if (duration > LONG_PRESS_MS) onLongPress?.invoke() else onTap?.invoke()
                }
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
    private fun dp(v: Int): Float = v * resources.displayMetrics.density

    private companion object {
        const val LONG_PRESS_MS = 600L
    }
}
