package com.raahil.terminal

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection

/**
 * Custom terminal renderer + input surface.
 *
 * It measures the available space into a grid of monospace cells, renders the
 * [TerminalEmulator] content (including 256-colour SGR and a block cursor),
 * supports touch scrolling through the scrollback, and routes hardware and soft
 * keyboard input to the active [TerminalSession].
 */
class TerminalView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null
) : View(context, attrs) {

    var session: TerminalSession? = null
        set(value) {
            field = value
            value?.let { it.resize(cols, rows) }
            invalidate()
        }

    var onSizeChanged: ((cols: Int, rows: Int) -> Unit)? = null

    var ctrlActive = false
    var altActive = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textSizePx = (14f * resources.displayMetrics.density)
    private var cellW = 8f
    private var cellH = 16f
    private var cols = 80
    private var rows = 24

    private var scrollOffset = 0 // lines scrolled up from the bottom

    private val gesture = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(
            e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float
        ): Boolean {
            val lines = (dy / cellH).toInt()
            scrollBy(lines)
            return true
        }
    })

    init {
        paint.typeface = Typeface.MONOSPACE
        paint.textSize = textSizePx
        paint.textAlign = Paint.Align.LEFT
        val fm = paint.fontMetrics
        cellH = (fm.descent - fm.ascent) * 1.1f
        cellW = paint.measureText("M") * 1.0f
    }

    private fun scrollBy(lines: Int) {
        val max = maxOf(0, (session?.emulator()?.lineCount ?: rows) - rows)
        scrollOffset = (scrollOffset - lines).coerceIn(0, max)
        invalidate()
    }

    fun followBottom() { scrollOffset = 0; invalidate() }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeSize()
    }

    private fun recomputeSize() {
        val newCols = maxOf(1, (width / cellW).toInt())
        val newRows = maxOf(1, (height / cellH).toInt())
        if (newCols != cols || newRows != rows) {
            cols = newCols
            rows = newRows
            session?.resize(cols, rows)
            onSizeChanged?.invoke(cols, rows)
        }
    }

    /** Force a (re)computation of the grid from the current view size. */
    fun measureNow() {
        if (width > 0 && height > 0) recomputeSize()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.BLACK)
        val em = session?.emulator() ?: return

        val total = em.lineCount
        val top = total - rows - scrollOffset
        val atBottom = scrollOffset == 0

        val baseline = cellH - (paint.fontMetrics.descent * 0.5f)
        for (r in 0 until rows) {
            val lineIndex = top + r
            val line = if (lineIndex in 0 until total) em.lineAt(lineIndex) else null
            val y = r * cellH + baseline
            if (line == null) continue
            var x = 0f
            for (c in 0 until cols) {
                val ch = line.text[c]
                if (ch == ' ') { x += cellW; continue }
                val style = line.style[c]
                val fg = TerminalColors.fg(style)
                val bg = TerminalColors.bg(style)
                if (bg != TerminalColors.DEFAULT) {
                    paint.color = TerminalColors.palette[bg]
                    canvas.drawRect(x, r * cellH, x + cellW, r * cellH + cellH, paint)
                }
                var fgColor = if (fg == TerminalColors.DEFAULT) 0xe0e0e0 else TerminalColors.palette[fg]
                if (TerminalColors.bold(style)) fgColor = lighten(fgColor)
                paint.color = fgColor
                canvas.drawText(ch.toString(), x, y, paint)
                if (TerminalColors.underline(style)) {
                    canvas.drawLine(x, r * cellH + cellH - 2, x + cellW, r * cellH + cellH - 2, paint)
                }
                x += cellW
            }
        }

        // Cursor (only when viewing the bottom of the buffer).
        if (atBottom && em.cursorVisible) {
            val cy = em.absoluteCursorY - total + rows
            if (cy in 0 until rows) {
                val cx = em.cursorX
                val x = cx * cellW
                val y = cy * cellH
                paint.color = Color.argb(120, 255, 255, 255)
                canvas.drawRect(x, y, x + cellW, y + cellH, paint)
            }
        }
    }

    private fun lighten(color: Int): Int {
        val r = (Color.red(color) + 255) / 2
        val g = (Color.green(color) + 255) / 2
        val b = (Color.blue(color) + 255) / 2
        return Color.rgb(r, g, b)
    }

    /* ----------------------------- input ------------------------------ */

    fun sendText(s: String) {
        session?.write(s)
        followBottom()
    }

    /** Returns true if the key was consumed by the terminal. */
    fun sendKey(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_ENTER -> sendText("\r")
            KeyEvent.KEYCODE_DEL -> sendText("\u007f")
            KeyEvent.KEYCODE_FORWARD_DEL -> sendText("\u001b[3~")
            KeyEvent.KEYCODE_TAB -> sendText("\t")
            KeyEvent.KEYCODE_ESCAPE -> sendText("\u001b")
            KeyEvent.KEYCODE_DPAD_UP -> sendText("\u001b[A")
            KeyEvent.KEYCODE_DPAD_DOWN -> sendText("\u001b[B")
            KeyEvent.KEYCODE_DPAD_RIGHT -> sendText("\u001b[C")
            KeyEvent.KEYCODE_DPAD_LEFT -> sendText("\u001b[D")
            KeyEvent.KEYCODE_MOVE_HOME -> sendText("\u001b[H")
            KeyEvent.KEYCODE_MOVE_END -> sendText("\u001b[F")
            KeyEvent.KEYCODE_PAGE_UP -> scrollBy(-(rows - 1))
            KeyEvent.KEYCODE_PAGE_DOWN -> scrollBy(rows - 1)
            else -> {
                var u = event.unicodeChar
                if (u == 0) return false
                if (ctrlActive) u = u and 0x1f
                val ch = u.toChar().toString()
                if (altActive) sendText("\u001b$ch") else sendText(ch)
            }
        }
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyDown(keyCode, event)
        return sendKey(event) || super.onKeyDown(keyCode, event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return gesture.onTouchEvent(event)
    }

    override fun isFocusable() = true
    override fun isFocusableInTouchMode() = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_NULL
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN
        outAttrs.initialSelStart = -1
        outAttrs.initialSelEnd = -1
        val editable = Editable.Factory.getInstance().newEditable("")
        Selection.setSelection(editable, 0)
        return object : BaseInputConnection(this, true) {
            override fun getEditable(): Editable = editable
            override fun commitText(text: CharSequence?, newCursorPos: Int): Boolean {
                text?.toString()?.let { sendText(it) }
                return true
            }
            override fun setComposingText(text: CharSequence?, newCursorPos: Int): Boolean {
                text?.toString()?.let { sendText(it) }
                return true
            }
            override fun deleteSurroundingText(inBefore: Int, inAfter: Int): Boolean {
                if (inBefore > 0) sendText("\u007f")
                return true
            }
            override fun sendKeyEvent(event: KeyEvent): Boolean {
                this@TerminalView.sendKey(event)
                return true
            }
        }
    }
}
