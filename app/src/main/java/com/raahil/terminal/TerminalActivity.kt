package com.raahil.terminal

import android.os.Bundle
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import com.raahil.terminal.databinding.ActivityTerminalBinding

class TerminalActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTerminalBinding
    private var session: TerminalSession? = null
    private var emulator: TerminalEmulator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTerminalBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.extraKeys.attach(binding.terminalView)

        binding.terminalView.onSizeChanged = { cols, rows ->
            session?.resize(cols, rows)
        }

        binding.terminalView.setOnClickListener {
            showKeyboard()
        }

        // Install / locate the bootstrap, then start the shell.
        Bootstrap.ensureInstalled(
            this,
            onProgress = { /* could surface in a status line */ },
            onDone = { info -> runOnUiThread { startSession(info) } },
            onError = { e ->
                runOnUiThread {
                    binding.bootstrapProgress.visibility = android.view.View.GONE
                    startFallbackSession(e)
                }
            }
        )

        showKeyboard()
    }

    private fun startSession(info: Bootstrap.BootstrapInfo) {
        binding.bootstrapProgress.visibility = android.view.View.GONE
        val view = binding.terminalView
        view.measureNow()
        val emulator = TerminalEmulator(view.cols, view.rows)
        this.emulator = emulator
        val session = TerminalSession(emulator, info.shellCommand, info.environment, info.cwd)
        session.onUpdate = { view.post { view.invalidate() } }
        this.session = session
        view.session = session
        view.invalidate()
        showKeyboard()
    }

    private fun startFallbackSession(e: Exception) {
        val view = binding.terminalView
        view.measureNow()
        val emulator = TerminalEmulator(view.cols, view.rows)
        this.emulator = emulator
        val env = arrayOf(
            "HOME=${filesDir.absolutePath}",
            "PATH=/system/bin:/system/xbin:/sbin",
            "TERM=xterm-256color",
            "LANG=C.UTF-8"
        )
        val session = TerminalSession(emulator, arrayOf("/system/bin/sh", "-l"), env, filesDir.absolutePath)
        session.onUpdate = { view.post { view.invalidate() } }
        this.session = session
        view.session = session
        view.invalidate()
        showKeyboard()
    }

    private fun showKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        binding.terminalView.requestFocus()
        imm.showSoftInput(binding.terminalView, InputMethodManager.SHOW_IMPLICIT)
    }

    override fun onDestroy() {
        session?.finish()
        super.onDestroy()
    }
}
