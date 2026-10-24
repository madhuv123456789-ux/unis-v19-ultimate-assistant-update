package com.unis.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.sin

class WaterDropWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val wavePath = Path()
    private val waveFillPath = Path()
    private val orbitPath = Path()
    private val orbitTrailPath = Path()
    private val orbitMeasure = PathMeasure()
    private val orbitBounds = RectF()
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 3.5f * density
        alpha = 82
    }
    private val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.6f * density
    }
    private val ribbonFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val centerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.6f * density
    }
    private val centerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 3f * density
        alpha = 58
    }
    private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val orbitGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 5.5f * density
        alpha = 155
        setShadowLayer(7f * density, 0f, 0f, 0xFF247BFF.toInt())
    }
    private val orbitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.1f * density
    }
    private val orbitHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFE8FDFF.toInt()
        setShadowLayer(6f * density, 0f, 0f, 0xFF25E8FF.toInt())
    }
    private var phase = 0f
    private var animator: ValueAnimator? = null
    private var orbitAnimator: ValueAnimator? = null
    private var orbitProgress: Float? = null
    private var lastAnimationInvalidateAt = 0L
    private val animationFrameIntervalMs = 1000L / 30L

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        if (width <= 0 || height <= 0) return
        val colors = intArrayOf(
            0x00C800FF,
            0xFFE000FF.toInt(),
            0xFF4935FF.toInt(),
            0xFF00E8FF.toInt(),
            0xFF176BFF.toInt(),
            0xFF00F0D8.toInt(),
            0xFFE000FF.toInt(),
            0x00C800FF
        )
        val positions = floatArrayOf(0f, .14f, .30f, .44f, .58f, .72f, .88f, 1f)
        val gradient = LinearGradient(0f, 0f, width.toFloat(), 0f, colors, positions, Shader.TileMode.CLAMP)
        glowPaint.shader = gradient
        ribbonPaint.shader = gradient
        centerGlowPaint.shader = gradient
        ribbonFillPaint.shader = LinearGradient(
            0f,
            0f,
            width.toFloat(),
            0f,
            intArrayOf(
                0x00030018,
                0x804E0870.toInt(),
                0xA52B138F.toInt(),
                0xB5005DAD.toInt(),
                0xC5007D91.toInt(),
                0x9B4B087A.toInt(),
                0x00030018
            ),
            floatArrayOf(0f, .16f, .34f, .49f, .66f, .84f, 1f),
            Shader.TileMode.CLAMP
        )
        orbitGlowPaint.shader = gradient
        orbitPaint.shader = gradient
        centerLinePaint.shader = LinearGradient(
            0f,
            0f,
            width.toFloat(),
            0f,
            intArrayOf(
                0x00FF00E5,
                0xFFE000FF.toInt(),
                0xFF00E8FF.toInt(),
                0xFF175EFF.toInt(),
                0xFF00F0D8.toInt(),
                0x00FF00E5
            ),
            floatArrayOf(0f, .22f, .42f, .58f, .78f, 1f),
            Shader.TileMode.CLAMP
        )
        val centerX = width * .5f
        val halfDropWidth = 37f * density
        val top = 17f * density
        val bottom = 107f * density
        orbitBounds.set(centerX - halfDropWidth, top, centerX + halfDropWidth, bottom)
        orbitPath.reset()
        orbitPath.moveTo(centerX, top)
        orbitPath.cubicTo(centerX + 2f * density, top + 13f * density,
            orbitBounds.right, top + 39f * density, orbitBounds.right, top + 53f * density)
        orbitPath.cubicTo(orbitBounds.right, bottom - 19f * density,
            centerX + 20f * density, bottom, centerX, bottom)
        orbitPath.cubicTo(centerX - 20f * density, bottom,
            orbitBounds.left, bottom - 19f * density, orbitBounds.left, top + 53f * density)
        orbitPath.cubicTo(orbitBounds.left, top + 39f * density,
            centerX - 2f * density, top + 13f * density, centerX, top)
        orbitMeasure.setPath(orbitPath, false)
        startWaveAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val width = width.toFloat()
        val height = height.toFloat()
        if (width <= 0f || height <= 0f) return

        orbitProgress?.let { drawOrbitIntro(canvas, width, height, it) }

        val baseY = height * .5f
        val waveAmplitude = 19f * density
        drawRibbon(canvas, width, baseY, waveAmplitude, phase, -1)
        drawRibbon(canvas, width, baseY, 15f * density, phase + .48f, 1)
        drawRibbon(canvas, width, baseY, 11f * density, phase + 1.08f, -1)

        wavePath.reset()
        wavePath.moveTo(0f, baseY)
        wavePath.lineTo(width, baseY)
        canvas.drawPath(wavePath, centerGlowPaint)
        canvas.drawPath(wavePath, centerLinePaint)
        drawMovingGlint(canvas, width, baseY, waveAmplitude, .31f, phase + .8f, 0xFF60F7FF.toInt())
        drawMovingGlint(canvas, width, baseY, waveAmplitude, .68f, phase + 3.7f, 0xFFF08BFF.toInt())
    }

    fun startOrbitIntro() {
        orbitAnimator?.cancel()
        orbitProgress = 0f
        orbitAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1900L
            interpolator = LinearInterpolator()
            addUpdateListener {
                orbitProgress = it.animatedValue as Float
                invalidateAtAnimationFrame()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (orbitAnimator === animation) {
                        orbitProgress = null
                        orbitAnimator = null
                        invalidate()
                    }
                }
            })
            start()
        }
        invalidate()
    }

    private fun drawOrbitIntro(canvas: Canvas, width: Float, height: Float, progress: Float) {
        val circuitEnd = .82f
        val orbitLength = orbitMeasure.length
        if (orbitLength <= 0f) return

        val runner = FloatArray(2)
        if (progress < circuitEnd) {
            val circuitProgress = progress / circuitEnd
            val distance = orbitLength * circuitProgress
            val trailLength = orbitLength * .18f
            orbitTrailPath.reset()
            orbitMeasure.getSegment(
                (distance - trailLength).coerceAtLeast(0f),
                distance,
                orbitTrailPath,
                true
            )
            val alpha = (175 + 55 * sin(progress * PI / circuitEnd).toFloat()).toInt()
            orbitGlowPaint.alpha = alpha
            orbitPaint.alpha = 245
            canvas.drawPath(orbitTrailPath, orbitGlowPaint)
            canvas.drawPath(orbitTrailPath, orbitPaint)
            if (orbitMeasure.getPosTan(distance, runner, null)) {
                orbitHeadPaint.alpha = 255
                canvas.drawCircle(runner[0], runner[1], 2.6f * density, orbitHeadPaint)
            }
        }
    }

    private fun drawRibbon(
        canvas: Canvas,
        width: Float,
        centerY: Float,
        amplitude: Float,
        phaseOffset: Float,
        direction: Int
    ) {
        wavePath.reset()
        waveFillPath.reset()
        val step = (3f * density).coerceAtLeast(1f)
        var x = 0f
        val firstY = waveY(x, width, centerY, amplitude, phaseOffset, direction)
        wavePath.moveTo(x, firstY)
        waveFillPath.moveTo(x, centerY)
        waveFillPath.lineTo(x, firstY)
        while (x < width) {
            x = (x + step).coerceAtMost(width)
            val y = waveY(x, width, centerY, amplitude, phaseOffset, direction)
            wavePath.lineTo(x, y)
            waveFillPath.lineTo(x, y)
        }
        waveFillPath.lineTo(width, centerY)
        waveFillPath.close()
        canvas.drawPath(waveFillPath, ribbonFillPaint)
        glowPaint.alpha = 48
        ribbonPaint.alpha = 228
        canvas.drawPath(wavePath, glowPaint)
        canvas.drawPath(wavePath, ribbonPaint)
        glowPaint.alpha = 82
        ribbonPaint.alpha = 255
    }

    private fun waveY(
        x: Float,
        width: Float,
        centerY: Float,
        amplitude: Float,
        phaseOffset: Float,
        direction: Int
    ): Float {
        val normalizedX = (x / width).coerceIn(0f, 1f)
        val envelope = sin(normalizedX * PI).toFloat().coerceAtLeast(0f).let {
            it * (0.72f + 0.28f * it)
        }
        val travel = normalizedX * PI * 2.0
        val mainWave = sin(travel * 1.45 + phase + phaseOffset).toFloat()
        val secondaryWave = sin(travel * 2.7 - phase * .72 + phaseOffset).toFloat() * .2f
        val fineWave = sin(travel * 3.1 + phase * 1.15 + phaseOffset).toFloat() * .06f
        return centerY + (mainWave + secondaryWave + fineWave) * amplitude * envelope * direction
    }

    private fun drawMovingGlint(
        canvas: Canvas,
        width: Float,
        centerY: Float,
        amplitude: Float,
        position: Float,
        glintPhase: Float,
        color: Int
    ) {
        val x = width * position
        val y = waveY(x, width, centerY, amplitude, glintPhase, 1)
        glintPaint.color = color
        glintPaint.alpha = (150 + (sin(glintPhase.toDouble()) * 70f).toInt()).coerceIn(70, 220)
        canvas.drawCircle(x, y, 2f * density, glintPaint)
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
        stopAnimations()
        super.onDetachedFromWindow()
    }

    private fun updateAnimationVisibility() {
        if (isShown) {
            startWaveAnimation()
        } else {
            stopAnimations()
        }
    }

    private fun stopAnimations() {
        animator?.cancel()
        animator = null
        orbitAnimator?.cancel()
        orbitAnimator = null
        orbitProgress = null
    }

    private fun startWaveAnimation() {
        if (!isShown || width == 0 || height == 0 || animator != null) return
        animator = ValueAnimator.ofFloat(0f, (PI * 2.0).toFloat()).apply {
            duration = 3600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidateAtAnimationFrame()
            }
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
