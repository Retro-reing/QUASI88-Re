// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
package com.quasi88re.clean

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** Compact FDD1 & FDD2 access lamps styled after NEC PC-8801. */
class DriveLampView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var fd1Active = false
    private var fd2Active = false
    private var fd1Mounted = false
    private var fd2Mounted = false

    private val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#181C24")
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B4252")
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val lampW = dp(18f)
    private val lampH = dp(10f)
    private val gap = dp(5f)
    private val pad = dp(2f)

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (lampW * 2f + gap + pad * 2f).toInt()
        val h = (lampH + pad * 2f).toInt()
        setMeasuredDimension(
            resolveSize(w, widthMeasureSpec),
            resolveSize(h, heightMeasureSpec)
        )
    }

    fun updateFromStatusFlags(flags: Int) {
        val a1 = (flags and Quasi88Native.STATUS_FD1_ACTIVE) != 0
        val a2 = (flags and Quasi88Native.STATUS_FD2_ACTIVE) != 0
        val m1 = (flags and Quasi88Native.STATUS_FD1_MOUNTED) != 0
        val m2 = (flags and Quasi88Native.STATUS_FD2_MOUNTED) != 0
        if (a1 != fd1Active || a2 != fd2Active || m1 != fd1Mounted || m2 != fd2Mounted) {
            fd1Active = a1
            fd2Active = a2
            fd1Mounted = m1
            fd2Mounted = m2
            invalidate()
        }
    }

    private fun drawLamp(canvas: Canvas, left: Float, top: Float, mounted: Boolean, active: Boolean) {
        val outer = RectF(left, top, left + lampW, top + lampH)
        val corner = dp(2.5f)
        canvas.drawRoundRect(outer, corner, corner, bezelPaint)
        canvas.drawRoundRect(outer, corner, corner, borderPaint)

        val inset = dp(1.5f)
        val inner = RectF(left + inset, top + inset, left + lampW - inset, top + lampH - inset)
        val color = when {
            active -> Color.parseColor("#FF2424")
            mounted -> Color.parseColor("#5C1818")
            else -> Color.parseColor("#282E3A")
        }
        if (active) {
            glowPaint.color = Color.argb(95, 255, 36, 36)
            canvas.drawRoundRect(
                RectF(left - inset, top - inset, left + lampW + inset, top + lampH + inset),
                corner + inset, corner + inset, glowPaint
            )
        }
        ledPaint.color = color
        canvas.drawRoundRect(inner, dp(1.5f), dp(1.5f), ledPaint)
    }

    override fun onDraw(canvas: Canvas) {
        val top = (height - lampH) * 0.5f
        val startX = (width - (lampW * 2f + gap)) * 0.5f
        drawLamp(canvas, startX, top, fd1Mounted, fd1Active)
        drawLamp(canvas, startX + lampW + gap, top, fd2Mounted, fd2Active)
    }
}
