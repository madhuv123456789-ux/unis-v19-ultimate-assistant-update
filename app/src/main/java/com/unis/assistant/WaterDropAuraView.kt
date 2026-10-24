package com.unis.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min

class WaterDropAuraView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val dropPath = Path()
    private val pathMeasure = PathMeasure()
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 8f * resources.displayMetrics.density
        color = Color.parseColor("#88305FCC")
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.5f * resources.displayMetrics.density
    }
    private var pathLength = 0f
    private var animator: ValueAnimator? = null
    private var lastAnimationInvalidateAt = 0L
    private val animationFrameIntervalMs = 1000L / 30L

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        val inset = 6f * resources.displayMetrics.density
        val scale = (min(width, height) - inset * 2f).coerceAtLeast(0f) / 100f
        val offsetX = (width - 100f * scale) / 2f
        val offsetY = (height - 100f * scale) / 2f

        dropPath.reset()
        dropPath.moveTo(offsetX + 50f * scale, offsetY + 6f * scale)
        dropPath.cubicTo(
            offsetX + 50f * scale, offsetY + 6f * scale,
            offsetX + 87f * scale, offsetY + 49f * scale,
            offsetX + 87f * scale, offsetY + 65f * scale
        )
        dropPath.arcTo(
            RectF(
                offsetX + 13f * scale,
                offsetY + 32f * scale,
                offsetX + 87f * scale,
                offsetY + 98f * scale
            ),
            0f,
            180f,
            false
        )
        dropPath.cubicTo(
            offsetX + 13f * scale, offsetY + 49f * scale,
            offsetX + 50f * scale, offsetY + 6f * scale,
            offsetX + 50f * scale, offsetY + 6f * scale
        )
        dropPath.close()
        pathMeasure.setPath(dropPath, true)
        pathLength = pathMeasure.length

        val colors = intArrayOf(
            Color.parseColor("#030914"),
            Color.parseColor("#154A9C"),
            Color.parseColor("#8FC7FF"),
            Color.parseColor("#347EF0"),
            Color.parseColor("#030914")
        )
        val gradient = SweepGradient(width / 2f, height / 2f, colors, null)
        highlightPaint.shader = gradient
        startTravelAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pathLength <= 0f) return

        val dashLength = pathLength * 0.16f
        val gapLength = pathLength - dashLength
        val phase = (animator?.animatedValue as? Float) ?: 0f
        val pathEffect = DashPathEffect(floatArrayOf(dashLength, gapLength), phase)
        highlightPaint.pathEffect = pathEffect
        canvas.drawPath(dropPath, auraPaint)
        canvas.drawPath(dropPath, highlightPaint)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimationVisibility()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimationVisibility()
    }

    override fun onDetachedFromWindow() {
        stopTravelAnimation()
        super.onDetachedFromWindow()
    }

    private fun updateAnimationVisibility() {
        if (isShown) {
            startTravelAnimation()
        } else {
            stopTravelAnimation()
        }
    }

    private fun stopTravelAnimation() {
        animator?.cancel()
        animator = null
    }

    private fun startTravelAnimation() {
        if (!isShown || pathLength <= 0f || animator != null) return
        animator = ValueAnimator.ofFloat(0f, pathLength).apply {
            duration = 2400L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { invalidateAtAnimationFrame() }
            start()
        }
    }

    private fun invalidateAtAnimationFrame() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastAnimationInvalidateAt < animationFrameIntervalMs) return
        lastAnimationInvalidateAt = now
        postInvalidateOnAnimation()
    }
}