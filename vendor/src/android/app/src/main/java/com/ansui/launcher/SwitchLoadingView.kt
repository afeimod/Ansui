package com.ansui.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min
import kotlin.math.sin

/** Native boot animation; all artwork is drawn locally. */
class SwitchLoadingView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private var phase = 0f
    private var loading = false
    private var viewportReady = false
    private var animator: ValueAnimator? = null

    init {
        visibility = GONE
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setLoading(value: Boolean) {
        loading = value
        visibility = if (value && viewportReady) VISIBLE else GONE
        updateAnimation()
    }

    fun setViewportReady(ready: Boolean) {
        viewportReady = ready
        visibility = if (loading && ready) VISIBLE else GONE
        updateAnimation()
    }

    fun setStatus(@Suppress("UNUSED_PARAMETER") value: String) = Unit

    private fun updateAnimation() {
        if (loading && isAttachedToWindow && windowVisibility == VISIBLE && isShown) {
            if (animator != null) return
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1800L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    phase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            animator?.cancel()
            animator?.removeAllUpdateListeners()
            animator = null
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimation()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator?.removeAllUpdateListeners()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val screen = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val scale = min(screen.width() / 1280f, screen.height() / 720f)
        if (scale <= 0f) return
        canvas.save()
        canvas.drawColor(Color.BLACK)
        canvas.translate(screen.centerX(), screen.centerY())
        canvas.scale(scale, scale)
        val slide = (1f - (phase / .23f).coerceIn(0f, 1f)).let { it * it * 52f }
        paint.color = Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 7f
        bounds.set(-69f, -91f, -8f, 55f)
        canvas.drawRoundRect(bounds, 23f, 23f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(-38f, -47f, 12f, paint)
        bounds.set(8f, -91f - slide, 69f, 55f - slide)
        canvas.drawRoundRect(bounds, 23f, 23f, paint)
        paint.color = Color.BLACK
        canvas.drawCircle(38f, 10f - slide, 12f, paint)
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 22f
        paint.alpha = 255
        canvas.drawText("加载中…", 0f, 126f, paint)
        for (i in 0..2) {
            paint.alpha = (90 + 165 * ((sin((phase * 2f - i * .3f) * Math.PI) + 1f) / 2f)).toInt()
            canvas.drawCircle(498f + i * 16f, 286f, 4f, paint)
        }
        paint.alpha = 255
        canvas.restore()
    }
}
