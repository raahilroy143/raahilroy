package com.raahil.terminal

import java.util.ArrayDeque

/**
 * A single line of terminal cells. Each cell is a character plus a packed style
 * integer (see [TerminalColors]).
 */
class TerminalLine(val cols: Int) {
    val text = CharArray(cols) { ' ' }
    val style = IntArray(cols)

    fun clear(ch: Char = ' ') {
        text.fill(ch)
        style.fill(0)
    }

    fun copy(): TerminalLine {
        val l = TerminalLine(cols)
        text.copyInto(l.text)
        style.copyInto(l.style)
        return l
    }
}

/**
 * A compact but functional VT100 / xterm-style terminal emulator.
 *
 * It maintains a scrollback ring buffer plus the visible screen, a cursor, a
 * scroll region and the current SGR attributes, and parses the control
 * sequences that interactive shells (bash/readline) actually emit:
 * cursor motion, line/display erase, insert/delete line & char, SGR colours,
 * scroll regions, save/restore cursor, reverse index, OSC window title and the
 * alternate screen buffer.
 */
class TerminalEmulator(
    initialCols: Int,
    initialRows: Int,
    private val maxScrollback: Int = 3000
) {

    var cols = initialCols
        private set
    var rows = initialRows
        private set

    private val history = ArrayDeque<TerminalLine>()
    private var screen = ArrayList<TerminalLine>()

    var cursorX = 0
        private set
    var cursorY = 0
        private set
    private var scrollTop = 0
    private var scrollBottom = rows - 1

    private var curFg = TerminalColors.DEFAULT
    private var curBg = TerminalColors.DEFAULT
    private var curBold = false
    private var curUnderline = false

    var cursorVisible = true
        private set
    var windowTitle = ""
        private set

    // Alternate screen support.
    private var useAlt = false
    private var savedScreen: List<TerminalLine>? = null
    private var savedCursorX = 0
    private var savedCursorY = 0
    private var savedScrollTop = 0
    private var savedScrollBottom = 0

    init {
        for (i in 0 until rows) screen.add(TerminalLine(cols))
    }

    /* ----------------------------- output ------------------------------ */

    fun write(data: ByteArray) {
        val s = String(data, Charsets.UTF_8)
        for (ch in s) handleChar(ch)
    }

    private var state = STATE_GROUND
    private val csiParams = StringBuilder()
    private var csiPrivate = false
    private val oscBuffer = StringBuilder()

    private fun handleChar(ch: Char) {
        when (state) {
            STATE_GROUND -> when {
                ch == ESC -> state = STATE_ESC
                ch == '\n' -> { newline() }
                ch == '\r' -> cursorX = 0
                ch == '\t' -> tab()
                ch == '\b' -> if (cursorX > 0) cursorX--
                ch == BEL -> { /* bell: ignore */ }
                ch == FF -> clearScreen(2)
                ch == VT -> newline()
                ch.code in 0x20..0x7e || ch.code >= 0xa0 -> putChar(ch)
            }
            STATE_ESC -> when (ch) {
                '[' -> { state = STATE_CSI; csiParams.clear(); csiPrivate = false }
                ']' -> { state = STATE_OSC; oscBuffer.clear() }
                '(' , ')' , '*' , '+' -> state = STATE_CHARSET
                '=' -> state = STATE_GROUND
                '>' -> state = STATE_GROUND
                'c' -> resetAll()
                'M' -> reverseIndex()
                'D' -> index()
                'E' -> { cursorX = 0; index() }
                '7' -> saveCursor()
                '8' -> restoreCursor()
                else -> state = STATE_GROUND
            }
            STATE_CHARSET -> state = STATE_GROUND
            STATE_CSI -> when {
                ch == '?' -> csiPrivate = true
                ch in '0'..'9' -> csiParams.append(ch)
                ch == ';' || ch == ':' -> csiParams.append(';')
                else -> { handleCsi(ch); state = STATE_GROUND }
            }
            STATE_OSC -> when (ch) {
                BEL -> { handleOsc(); state = STATE_GROUND }
                ESC -> { /* ST may follow; flush what we have */ handleOsc(); state = STATE_ESC }
                else -> oscBuffer.append(ch)
            }
        }
    }

    /* --------------------------- primitives ---------------------------- */

    private fun blankLine(): TerminalLine = TerminalLine(cols)

    private fun clampCursor() {
        if (cursorX < 0) cursorX = 0
        if (cursorX >= cols) cursorX = cols - 1
        if (cursorY < 0) cursorY = 0
        if (cursorY >= rows) cursorY = rows - 1
    }

    private fun tab() {
        cursorX = ((cursorX / 8) + 1) * 8
        if (cursorX >= cols) cursorX = cols - 1
    }

    private fun putChar(ch: Char) {
        if (cursorX >= cols) { cursorX = 0; index() }
        val line = screen[cursorY]
        line.text[cursorX] = ch
        line.style[cursorX] = TerminalColors.packStyle(curFg, curBg, curBold, curUnderline)
        cursorX++
        if (cursorX >= cols) { cursorX = 0; index() }
    }

    private fun index() {
        if (cursorY == scrollBottom) {
            scrollUp()
        } else if (cursorY < rows - 1) {
            cursorY++
        }
    }

    private fun reverseIndex() {
        if (cursorY == scrollTop) {
            scrollDown()
        } else if (cursorY > 0) {
            cursorY--
        }
    }

    private fun newline() {
        if (cursorY == scrollBottom) scrollUp() else if (cursorY < rows - 1) cursorY++
    }

    private fun scrollUp() {
        if (scrollTop < scrollBottom) {
            pushHistory(screen[scrollTop])
            for (i in scrollTop until scrollBottom) screen[i] = screen[i + 1]
            val nl = blankLine()
            screen[scrollBottom] = nl
        }
    }

    private fun scrollDown() {
        if (scrollTop < scrollBottom) {
            for (i in scrollBottom downTo scrollTop + 1) screen[i] = screen[i - 1]
            screen[scrollTop] = blankLine()
        }
    }

    private fun pushHistory(line: TerminalLine) {
        if (useAlt) return
        history.addLast(line.copy())
        while (history.size > maxScrollback) history.removeFirst()
    }

    private fun clearLine(from: Int, to: Int, y: Int) {
        val line = screen[y]
        for (x in from..to) { line.text[x] = ' '; line.style[x] = 0 }
    }

    private fun clearScreen(mode: Int) {
        when (mode) {
            0 -> { for (y in cursorY..rows - 1) clearLine(cursorX, cols - 1, y); for (y in cursorY + 1..rows - 1) screen[y].clear() }
            1 -> { for (y in 0..cursorY) clearLine(0, cursorX, y); for (y in 0 until cursorY) screen[y].clear() }
            2 -> for (y in 0 until rows) screen[y].clear()
            3 -> { history.clear() }
        }
    }

    private fun eraseInLine(mode: Int) {
        when (mode) {
            0 -> clearLine(cursorX, cols - 1, cursorY)
            1 -> clearLine(0, cursorX, cursorY)
            2 -> screen[cursorY].clear()
        }
    }

    private fun insertLines(n: Int) {
        for (i in 0 until n) {
            if (cursorY <= scrollBottom) {
                for (y in scrollBottom downTo cursorY + 1) screen[y] = screen[y - 1]
                screen[cursorY] = blankLine()
            }
        }
    }

    private fun deleteLines(n: Int) {
        for (i in 0 until n) {
            if (cursorY <= scrollBottom) {
                for (y in cursorY until scrollBottom) screen[y] = screen[y + 1]
                screen[scrollBottom] = blankLine()
            }
        }
    }

    private fun insertChars(n: Int) {
        val line = screen[cursorY]
        for (x in cols - 1 downTo cursorX + n) {
            line.text[x] = if (x - n >= cursorX) line.text[x - n] else ' '
            line.style[x] = if (x - n >= cursorX) line.style[x - n] else 0
        }
    }

    private fun deleteChars(n: Int) {
        val line = screen[cursorY]
        for (x in cursorX until cols) {
            val src = x + n
            if (src < cols) { line.text[x] = line.text[src]; line.style[x] = line.style[src] }
            else { line.text[x] = ' '; line.style[x] = 0 }
        }
    }

    private fun saveCursor() {
        if (!useAlt) { savedCursorX = cursorX; savedCursorY = cursorY }
    }

    private fun restoreCursor() {
        if (!useAlt) { cursorX = savedCursorX; cursorY = savedCursorY; clampCursor() }
    }

    private fun resetAll() {
        history.clear()
        for (i in 0 until rows) screen[i].clear()
        cursorX = 0; cursorY = 0
        scrollTop = 0; scrollBottom = rows - 1
        curFg = TerminalColors.DEFAULT; curBg = TerminalColors.DEFAULT
        curBold = false; curUnderline = false
        cursorVisible = true
        useAlt = false; savedScreen = null
    }

    private fun handleOsc() {
        val text = oscBuffer.toString()
        val sep = text.indexOf(';')
        if (sep < 0) return
        val ps = text.substring(0, sep)
        val value = text.substring(sep + 1)
        if (ps == "0" || ps == "2") windowTitle = value
    }

    /* ------------------------------ CSI -------------------------------- */

    private fun parseParams(): List<Int> {
        if (csiParams.isEmpty()) return emptyList()
        return csiParams.split(';').map { it.toIntOrNull() ?: 0 }
    }

    private fun p(list: List<Int>, i: Int, def: Int): Int {
        if (i >= list.size) return def
        return if (list[i] == 0) def else list[i]
    }

    private fun handleCsi(final: Char) {
        val params = parseParams()

        if (csiPrivate) {
            when (final) {
                'h' -> when (p(params, 0, 0)) {
                    25 -> cursorVisible = true
                    1049 -> enterAltScreen()
                    47, 1047 -> enterAltScreen()
                }
                'l' -> when (p(params, 0, 0)) {
                    25 -> cursorVisible = false
                    1049 -> exitAltScreen()
                    47, 1047 -> exitAltScreen()
                }
            }
            return
        }

        when (final) {
            'A' -> cursorY = maxOf(scrollTop, cursorY - maxOf(1, p(params, 0, 1)))
            'B' -> cursorY = minOf(scrollBottom, cursorY + maxOf(1, p(params, 0, 1)))
            'C' -> cursorX = minOf(cols - 1, cursorX + maxOf(1, p(params, 0, 1)))
            'D' -> cursorX = maxOf(0, cursorX - maxOf(1, p(params, 0, 1)))
            'E' -> { cursorX = 0; cursorY = minOf(rows - 1, cursorY + maxOf(1, p(params, 0, 1))) }
            'F' -> { cursorX = 0; cursorY = maxOf(0, cursorY - maxOf(1, p(params, 0, 1))) }
            'G', '`' -> cursorX = minOf(cols - 1, maxOf(0, p(params, 0, 1) - 1))
            'd' -> cursorY = minOf(rows - 1, maxOf(0, p(params, 0, 1) - 1))
            'H', 'f' -> {
                cursorY = minOf(rows - 1, maxOf(0, p(params, 0, 1) - 1))
                cursorX = minOf(cols - 1, maxOf(0, p(params, 1, 1) - 1))
            }
            'J' -> clearScreen(p(params, 0, 0))
            'K' -> eraseInLine(p(params, 0, 0))
            'L' -> insertLines(maxOf(1, p(params, 0, 1)))
            'M' -> deleteLines(maxOf(1, p(params, 0, 1)))
            'P' -> deleteChars(maxOf(1, p(params, 0, 1)))
            '@' -> insertChars(maxOf(1, p(params, 0, 1)))
            'm' -> applySgr(params)
            'r' -> {
                val top = maxOf(1, p(params, 0, 1))
                val bot = if (params.size > 1 && params[1] != 0) params[1] else rows
                if (top < bot && bot <= rows) {
                    scrollTop = top - 1
                    scrollBottom = bot - 1
                    cursorX = 0; cursorY = 0
                }
            }
            's' -> saveCursor()
            'u' -> restoreCursor()
        }
    }

    private fun applySgr(params: List<Int>) {
        if (params.isEmpty()) { resetStyle(); return }
        var i = 0
        while (i < params.size) {
            val code = params[i]
            when {
                code == 0 -> resetStyle()
                code == 1 -> curBold = true
                code == 2 -> curBold = false
                code == 4 -> curUnderline = true
                code == 22 -> curBold = false
                code == 24 -> curUnderline = false
                code == 7 -> { val t = curFg; curFg = curBg; curBg = t } // swap
                code == 27 -> { /* inverse off: ignore for simplicity */ }
                code in 30..37 -> curFg = (code - 30) + 1
                code in 90..97 -> curFg = (code - 90) + 9
                code == 39 -> curFg = TerminalColors.DEFAULT
                code in 40..47 -> curBg = (code - 40) + 1
                code in 100..107 -> curBg = (code - 100) + 9
                code == 49 -> curBg = TerminalColors.DEFAULT
                code == 38 -> { val (fg, skip) = readExtendedColor(params, i); curFg = fg; i = skip; }
                code == 48 -> { val (bg, skip) = readExtendedColor(params, i); curBg = bg; i = skip; }
            }
            i++
        }
    }

    private fun readExtendedColor(params: List<Int>, start: Int): Pair<Int, Int> {
        if (start + 1 >= params.size) return TerminalColors.DEFAULT to start
        return when (params[start + 1]) {
            5 -> (params[start + 2] + 1) to (start + 2) // 256-colour index
            else -> TerminalColors.DEFAULT to (start + 1) // 2 (truecolor) unsupported
        }
    }

    private fun resetStyle() {
        curFg = TerminalColors.DEFAULT; curBg = TerminalColors.DEFAULT
        curBold = false; curUnderline = false
    }

    /* ------------------------- alt screen ------------------------------ */

    private fun enterAltScreen() {
        if (useAlt) return
        useAlt = true
        savedScreen = screen.map { it.copy() }
        savedScrollTop = scrollTop; savedScrollBottom = scrollBottom
        for (i in 0 until rows) screen[i].clear()
        cursorX = 0; cursorY = 0
        scrollTop = 0; scrollBottom = rows - 1
    }

    private fun exitAltScreen() {
        if (!useAlt) return
        useAlt = false
        savedScreen?.let { backup ->
            for (i in 0 until rows) {
                if (i < backup.size) { backup[i].text.copyInto(screen[i].text); backup[i].style.copyInto(screen[i].style) }
                else screen[i].clear()
            }
        }
        savedScreen = null
        scrollTop = savedScrollTop; scrollBottom = savedScrollBottom
    }

    /* ----------------------------- resize ------------------------------ */

    fun resize(newCols: Int, newRows: Int) {
        if (newCols <= 0 || newRows <= 0) return
        val old = screen
        val newScreen = ArrayList<TerminalLine>()
        for (i in 0 until newRows) {
            val nl = TerminalLine(newCols)
            if (i < old.size) {
                old[i].text.copyInto(nl.text, 0, 0, minOf(cols, newCols))
                old[i].style.copyInto(nl.style, 0, 0, minOf(cols, newCols))
            }
            newScreen.add(nl)
        }
        screen = newScreen
        cols = newCols; rows = newRows
        scrollTop = 0; scrollBottom = rows - 1
        clampCursor()
    }

    /* --------------------------- accessors ----------------------------- */

    val lineCount: Int get() = history.size + rows

    fun lineAt(index: Int): TerminalLine? {
        if (index < 0 || index >= lineCount) return null
        return if (index < history.size) history[index] else screen[index - history.size]
    }

    val absoluteCursorY: Int get() = history.size + cursorY

    /* ------------------------------ state ------------------------------ */

    companion object {
        private const val ESC = '\u001b'
        private const val BEL = '\u0007'
        private const val FF = '\u000c'
        private const val VT = '\u000b'

        private const val STATE_GROUND = 0
        private const val STATE_ESC = 1
        private const val STATE_CSI = 2
        private const val STATE_OSC = 3
        private const val STATE_CHARSET = 4
    }
}
