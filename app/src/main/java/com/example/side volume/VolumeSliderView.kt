package com.example.sidevolume

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

fun Context.dpf(value: Float): Float =
    value * resources.displayMetrics.density

/**
 * Control de volumen vertical u horizontal.
 * El relleno llega hasta el extremo de la pista (sin línea ni hueco intermedio),
 * se anima suavemente y el icono hace un pequeño "pulso" al cambiar el valor.
 */
class VolumeSliderView(context: Context) : View(context) {

    var horizontal: Boolean = false

    /** Píxeles por dp, ya multiplicado por la escala del panel. */
    var unit: Float = context.resources.displayMetrics.density

    /** Valor objetivo 0f..1f. */
    var progress: Float = 0f
        private set

    /** Valor que se dibuja (se anima hacia [progress]). */
    private var shown: Float = 0f

    var icon: Drawable? = null
        set(value) {
            field = value
            invalidate()
        }
    var iconTinted: Boolean = true
    var iconSizeDp: Float = 22f
    var showPercent: Boolean = false
    var haptics: Boolean = false
    var steps: Int = 15

    var trackColor: Int = 0xFFD8D1E2.toInt()
    var fillColor: Int = 0xFF52658F.toInt()
    var iconColor: Int = 0xFF252333.toInt()
    var iconOnFillColor: Int = 0xFFF0EAF6.toInt()

    var onUserChange: ((Float) -> Unit)? = null
    var onTouching: ((Boolean) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val trackRect = RectF()
    private val drawRect = RectF()
    private val clipPath = Path()

    private var progressAnimator: ValueAnimator? = null
    private var pulseAnimator: ValueAnimator? = null
    private var pulseScale = 1f
    private var lastStep = -1
    private var activePointerId = MotionEvent.INVALID_POINTER_ID

    init {
        isClickable = true
        isFocusable = true
    }

    /** Fija el valor sin animación. */
    fun jumpTo(value: Float) {
        progressAnimator?.cancel()
        progress = value.coerceIn(0f, 1f)
        shown = progress
        invalidate()
    }

    /** Cambia el valor (por ejemplo desde las teclas físicas) con animación y pulso opcionales. */
    fun setTarget(value: Float, animate: Boolean, pulse: Boolean, durationMs: Long) {
        val v = value.coerceIn(0f, 1f)
        if (abs(v - progress) < 0.0005f) return
        progress = v
        progressAnimator?.cancel()
        if (animate) {
            progressAnimator = ValueAnimator.ofFloat(shown, v).apply {
                duration = durationMs
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener {
                    shown = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            shown = v
            invalidate()
        }
        if (pulse) pulseIcon(durationMs)
    }

    private fun pulseIcon(baseMs: Long) {
        pulseAnimator?.cancel()
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = (baseMs * 1.4f).toLong().coerceAtLeast(160L)
            addUpdateListener {
                pulseScale = 1f + 0.28f * sin(Math.PI * it.animatedFraction).toFloat()
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    pulseScale = 1f
                    invalidate()
                }
            })
            start()
        }
    }

    override fun onDetachedFromWindow() {
        progressAnimator?.cancel()
        pulseAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val thickness = if (horizontal) h else w
        val length = if (horizontal) w else h
        val radius = thickness * 0.36f

        // Pista
        trackRect.set(0f, 0f, w, h)
        paint.color = trackColor
        canvas.drawRoundRect(trackRect, radius, radius, paint)

        // Relleno: llega hasta el extremo de la pista cuando el volumen es máximo
        val fillLen = shown * length
        if (fillLen > 0.5f) {
            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(trackRect, radius, radius, Path.Direction.CW)
            canvas.clipPath(clipPath)
            paint.color = fillColor
            if (horizontal) {
                drawRect.set(-radius, 0f, fillLen, h)
            } else {
                drawRect.set(0f, h - fillLen, w, h + radius)
            }
            canvas.drawRoundRect(drawRect, radius, radius, paint)
            canvas.restore()
        }

        // Icono (arriba en vertical, a la izquierda en horizontal)
        icon?.let { d ->
            val size = iconSizeDp * unit
            val pad = (thickness - size) / 2f
            val cx = if (horizontal) pad + size / 2f else w / 2f
            val cy = if (horizontal) h / 2f else pad + size / 2f
            val covered = if (horizontal) fillLen >= cx else (h - fillLen) <= cy
            d.setBounds(
                (cx - size / 2f).roundToInt(),
                (cy - size / 2f).roundToInt(),
                (cx + size / 2f).roundToInt(),
                (cy + size / 2f).roundToInt()
            )
            if (iconTinted) {
                d.setTint(if (covered) iconOnFillColor else iconColor)
            } else {
                d.setTintList(null)
            }
            canvas.save()
            canvas.scale(pulseScale, pulseScale, cx, cy)
            d.draw(canvas)
            canvas.restore()
        }

        // Porcentaje opcional
        if (showPercent) {
            val label = (shown * 100f).roundToInt().toString()
            textPaint.textSize = 12f * unit
            val tx = if (horizontal) w - thickness * 0.75f else w / 2f
            val ty = (if (horizontal) h / 2f else h - thickness * 0.75f) +
                textPaint.textSize * 0.35f
            val covered = if (horizontal) {
                fillLen >= tx + textPaint.measureText(label) / 2f
            } else {
                (h - fillLen) <= ty - textPaint.textSize
            }
            textPaint.color = if (covered) iconOnFillColor else iconColor
            canvas.drawText(label, tx, ty, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                lastStep = -1
                parent?.requestDisallowInterceptTouchEvent(true)
                onTouching?.invoke(true)
                updateFromTouch(event.x, event.y)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activePointerId)
                if (index >= 0) updateFromTouch(event.getX(index), event.getY(index))
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) == activePointerId) {
                    val replacement = if (index == 0) 1 else 0
                    if (replacement < event.pointerCount) {
                        activePointerId = event.getPointerId(replacement)
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                performClick()
                activePointerId = MotionEvent.INVALID_POINTER_ID
                onTouching?.invoke(false)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                activePointerId = MotionEvent.INVALID_POINTER_ID
                onTouching?.invoke(false)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun updateFromTouch(x: Float, y: Float) {
        if (width <= 0 || height <= 0) return
        val fraction = if (horizontal) x / width else 1f - y / height
        val v = fraction.coerceIn(0f, 1f)
        progressAnimator?.cancel()
        progress = v
        shown = v
        invalidate()
        if (haptics) {
            val step = (v * steps).roundToInt()
            if (step != lastStep) {
                if (lastStep != -1) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                lastStep = step
            }
        }
        onUserChange?.invoke(v)
    }
}
