package com.quasi88re.clean

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.SparseArray
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

class PC88KeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class KeyBox(
        val def: PC88KeyMatrix.KeyDef,
        val rect: RectF
    )

    var hapticEnabled: Boolean = true
    var stickyModifiersEnabled: Boolean = true

    private val keyBoxes = ArrayList<KeyBox>()
    private val activePointers = SparseArray<PC88KeyMatrix.KeyDef>()
    private val pressedCountByMatrix = HashMap<Int, Int>()
    private val stickyLatched = HashMap<Int, PC88KeyMatrix.KeyDef>()

    private var capsLedOn = false
    private var kanaLedOn = false

    private val bgPaint = Paint().apply { color = Color.parseColor("#14171D") }
    private val keyBasePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val primaryTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
    }
    private val kanaTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        textAlign = Paint.Align.RIGHT
    }
    private val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun updateLockLeds(caps: Boolean, kana: Boolean) {
        if (capsLedOn != caps || kanaLedOn != kana) {
            capsLedOn = caps
            kanaLedOn = kana
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildKeyBoxes()
    }

    private fun matrixKey(port: Int, bit: Int): Int = (port shl 4) or bit

    private fun rebuildKeyBoxes() {
        keyBoxes.clear()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val rows = PC88KeyMatrix.FULL_ROWS

        val padX = (w * 0.012f).coerceAtLeast(6f)
        val padY = (h * 0.02f).coerceAtLeast(6f)
        val gapX = (w * 0.0055f).coerceAtLeast(3f)
        val gapY = (h * 0.015f).coerceAtLeast(4f)

        val usableW = w - padX * 2f
        val usableH = h - padY * 2f
        val rowCount = rows.size
        val rowH = (usableH - gapY * (rowCount - 1)) / rowCount

        for ((rIdx, row) in rows.withIndex()) {
            val totalWeight = row.sumOf { it.widthWeight.toDouble() }.toFloat()
            val rowUsableW = usableW - gapX * (row.size - 1)
            val top = padY + rIdx * (rowH + gapY)
            var x = padX

            // Subtle row-0 thinner function key strip
            val actualRowH = if (rIdx == 0) rowH * 0.88f else rowH
            val rowTop = if (rIdx == 0) top + (rowH - actualRowH) * 0.5f else top

            for (def in row) {
                val kw = rowUsableW * (def.widthWeight / totalWeight)
                keyBoxes.add(KeyBox(def, RectF(x, rowTop, x + kw, rowTop + actualRowH)))
                x += kw + gapX
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        for (box in keyBoxes) {
            val def = box.def
            val r = box.rect
            val mKey = matrixKey(def.port, def.bit)
            val isPressed = (pressedCountByMatrix[mKey] ?: 0) > 0
            val isSticky = stickyLatched.containsKey(mKey)
            val isLockActive = (def.port == 0x0a && def.bit == 7 && capsLedOn) ||
                               (def.port == 0x08 && def.bit == 5 && kanaLedOn)

            val corner = (r.height() * 0.16f).coerceIn(5f, 14f)

            // Key colors styled after NEC PC-8801mkIISR
            val fillColor: Int
            val textColor: Int
            val strokeColor: Int
            when {
                isPressed -> {
                    fillColor = Color.parseColor("#3B82F6")
                    textColor = Color.WHITE
                    strokeColor = Color.parseColor("#93C5FD")
                }
                isSticky -> {
                    fillColor = Color.parseColor("#D97706")
                    textColor = Color.WHITE
                    strokeColor = Color.parseColor("#FCD34D")
                }
                def.style == PC88KeyMatrix.KeyStyle.ACTION -> {
                    fillColor = Color.parseColor("#1D4ED8")
                    textColor = Color.parseColor("#F8FAFC")
                    strokeColor = Color.parseColor("#3B82F6")
                }
                def.style == PC88KeyMatrix.KeyStyle.FUNCTION -> {
                    fillColor = Color.parseColor("#334155")
                    textColor = Color.parseColor("#93C5FD")
                    strokeColor = Color.parseColor("#475569")
                }
                def.style == PC88KeyMatrix.KeyStyle.MODIFIER ||
                def.style == PC88KeyMatrix.KeyStyle.TOGGLE -> {
                    fillColor = Color.parseColor("#2A303C")
                    textColor = Color.parseColor("#E2E8F0")
                    strokeColor = Color.parseColor("#475569")
                }
                else -> {
                    fillColor = Color.parseColor("#E5E7EB")
                    textColor = Color.parseColor("#111827")
                    strokeColor = Color.parseColor("#9CA3AF")
                }
            }

            // Bottom shadow lip
            keyShadowPaint.color = Color.parseColor("#090B0E")
            canvas.drawRoundRect(r.left, r.top + 3f, r.right, r.bottom + 3f, corner, corner, keyShadowPaint)

            // Key cap
            keyBasePaint.color = fillColor
            val pressOffset = if (isPressed) 2f else 0f
            val capRect = RectF(r.left, r.top + pressOffset, r.right, r.bottom + pressOffset)
            canvas.drawRoundRect(capRect, corner, corner, keyBasePaint)

            keyStrokePaint.color = strokeColor
            canvas.drawRoundRect(capRect, corner, corner, keyStrokePaint)

            // Lock LED dot on CAPS / カナ
            if (def.isToggle) {
                ledPaint.color = if (isLockActive) Color.parseColor("#22C55E") else Color.parseColor("#4B5563")
                canvas.drawCircle(capRect.right - corner * 0.8f, capRect.top + corner * 0.8f, 4.5f, ledPaint)
            }

            val hasSub = (def.shift != null || def.kana != null)
            primaryTextPaint.color = textColor
            val baseSize = (capRect.height() * (if (def.primary.length > 2) 0.28f else 0.36f))
                .coerceIn(13f, 34f)
            primaryTextPaint.textSize = baseSize

            if (hasSub) {
                val subSize = (capRect.height() * 0.21f).coerceIn(10f, 19f)
                if (def.shift != null) {
                    subTextPaint.textSize = subSize
                    subTextPaint.color = if (isPressed) Color.WHITE else Color.parseColor("#374151")
                    canvas.drawText(def.shift, capRect.left + 6f, capRect.top + subSize + 3f, subTextPaint)
                }
                if (def.kana != null) {
                    kanaTextPaint.textSize = subSize
                    kanaTextPaint.color = if (isPressed) Color.WHITE else Color.parseColor("#1E40AF")
                    canvas.drawText(def.kana, capRect.right - 6f, capRect.bottom - 5f, kanaTextPaint)
                }
                canvas.drawText(
                    def.primary,
                    capRect.centerX() - (if (def.kana != null) 4f else 0f),
                    capRect.centerY() + baseSize * 0.26f,
                    primaryTextPaint
                )
            } else {
                val fm = primaryTextPaint.fontMetrics
                val textY = capRect.centerY() - (fm.ascent + fm.descent) * 0.5f
                canvas.drawText(def.primary, capRect.centerX(), textY, primaryTextPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val index = event.actionIndex

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val pointerId = event.getPointerId(index)
                val key = findKeyAt(event.getX(index), event.getY(index))
                if (key != null) {
                    handlePointerDown(pointerId, key)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val pointerId = event.getPointerId(i)
                    val prevKey = activePointers.get(pointerId)
                    val newKey = findKeyAt(event.getX(i), event.getY(i))
                    if (prevKey?.id != newKey?.id) {
                        if (prevKey != null) {
                            handlePointerUp(pointerId, prevKey, isSlideOff = true)
                        }
                        if (newKey != null) {
                            handlePointerDown(pointerId, newKey)
                        }
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val pointerId = event.getPointerId(index)
                val key = activePointers.get(pointerId)
                if (key != null) {
                    handlePointerUp(pointerId, key, isSlideOff = false)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                releaseAllTouchKeys()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun findKeyAt(x: Float, y: Float): PC88KeyMatrix.KeyDef? {
        for (box in keyBoxes) {
            if (box.rect.contains(x, y)) {
                return box.def
            }
        }
        return null
    }

    private fun handlePointerDown(pointerId: Int, key: PC88KeyMatrix.KeyDef) {
        activePointers.put(pointerId, key)
        if (hapticEnabled) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }

        if (key.isToggle) {
            val nowOn = Quasi88Native.nativeToggleLockKey(key.port, key.bit)
            if (key.port == 0x0a && key.bit == 7) capsLedOn = nowOn
            if (key.port == 0x08 && key.bit == 5) kanaLedOn = nowOn
            invalidate()
            return
        }

        val mKey = matrixKey(key.port, key.bit)
        val count = (pressedCountByMatrix[mKey] ?: 0) + 1
        pressedCountByMatrix[mKey] = count
        if (count == 1) {
            Quasi88Native.nativeSetKeyMatrix(key.port, key.bit, true)
        }
        invalidate()
    }

    private fun handlePointerUp(pointerId: Int, key: PC88KeyMatrix.KeyDef, isSlideOff: Boolean) {
        activePointers.remove(pointerId)
        if (key.isToggle) return

        val mKey = matrixKey(key.port, key.bit)
        val count = ((pressedCountByMatrix[mKey] ?: 1) - 1).coerceAtLeast(0)
        if (count == 0) {
            pressedCountByMatrix.remove(mKey)
            if (stickyModifiersEnabled && key.isStickyModifier && !isSlideOff) {
                if (stickyLatched.containsKey(mKey)) {
                    stickyLatched.remove(mKey)
                    Quasi88Native.nativeSetKeyMatrix(key.port, key.bit, false)
                } else {
                    stickyLatched[mKey] = key
                    Quasi88Native.nativeSetKeyMatrix(key.port, key.bit, true)
                }
            } else {
                Quasi88Native.nativeSetKeyMatrix(key.port, key.bit, false)
                // Auto-release sticky modifiers after pressing a non-modifier key
                if (!key.isStickyModifier && stickyLatched.isNotEmpty() && !isSlideOff) {
                    val toRelease = stickyLatched.values.toList()
                    stickyLatched.clear()
                    for (mod in toRelease) {
                        val modKey = matrixKey(mod.port, mod.bit)
                        if ((pressedCountByMatrix[modKey] ?: 0) == 0) {
                            Quasi88Native.nativeSetKeyMatrix(mod.port, mod.bit, false)
                        }
                    }
                }
            }
        } else {
            pressedCountByMatrix[mKey] = count
        }
        invalidate()
    }

    fun releaseAllTouchKeys() {
        for (i in 0 until activePointers.size()) {
            val k = activePointers.valueAt(i)
            if (!k.isToggle) Quasi88Native.nativeSetKeyMatrix(k.port, k.bit, false)
        }
        for (mod in stickyLatched.values) {
            Quasi88Native.nativeSetKeyMatrix(mod.port, mod.bit, false)
        }
        activePointers.clear()
        pressedCountByMatrix.clear()
        stickyLatched.clear()
        invalidate()
    }
}
