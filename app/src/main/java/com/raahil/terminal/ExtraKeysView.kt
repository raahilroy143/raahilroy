package com.raahil.terminal

import android.content.Context
import android.graphics.Color
import android.widget.Button
import android.widget.LinearLayout
import android.util.AttributeSet
import android.view.Gravity

/**
 * A compact extra-keys bar (Termux-style) that sends common control sequences
 * to the [TerminalView]. The CTRL / ALT keys are sticky toggles; while active
 * the next typed character is sent as a control / meta combination.
 */
class ExtraKeysView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private var terminal: TerminalView? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setBackgroundColor(Color.BLACK)
        post { build() }
    }

    fun attach(term: TerminalView) {
        terminal = term
        build()
    }

    private fun build() {
        removeAllViews()
        val keys = listOf(
            "ESC" to { terminal?.sendText("\u001b") },
            "CTRL" to { toggle(1) },
            "ALT" to { toggle(2) },
            "TAB" to { terminal?.sendText("\t") },
            "←" to { terminal?.sendText("\u001b[D") },
            "↑" to { terminal?.sendText("\u001b[A") },
            "↓" to { terminal?.sendText("\u001b[B") },
            "→" to { terminal?.sendText("\u001b[C") }
        )
        for ((label, action) in keys) {
            val b = Button(context).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.DKGRAY)
                setOnClickListener { action() }
                minWidth = 0
                minHeight = 0
                val p = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                p.setMargins(2, 2, 2, 2)
                layoutParams = p
            }
            addView(b)
        }
    }

    private fun toggle(which: Int) {
        val t = terminal ?: return
        if (which == 1) {
            t.ctrlActive = !t.ctrlActive
            t.altActive = false
        } else {
            t.altActive = !t.altActive
            t.ctrlActive = false
        }
        // Refresh highlight.
        for (i in 0 until childCount) {
            val b = getChildAt(i) as Button
            b.setBackgroundColor(Color.DKGRAY)
        }
        val idx = if (which == 1) 1 else 2
        (getChildAt(idx) as? Button)?.setBackgroundColor(
            if (which == 1 && t.ctrlActive || which == 2 && t.altActive) Color.parseColor("#40c4ff") else Color.DKGRAY
        )
    }
}
