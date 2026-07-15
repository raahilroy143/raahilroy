package com.raahil.terminal

/**
 * Binds a [NativeLib] PTY session to a [TerminalEmulator] and exposes a simple
 * input/output API to the UI.
 */
class TerminalSession(
    private val emulator: TerminalEmulator,
    command: Array<String>,
    environment: Array<String>,
    cwd: String
) {
    private val native = NativeLib()
    val handle: Long

    var onUpdate: ((TerminalSession) -> Unit)? = null
    var onExit: ((Int) -> Unit)? = null

    init {
        native.onDataListener = { data ->
            emulator.write(data)
            onUpdate?.invoke(this)
        }
        handle = native.createSession(command, environment, cwd)
        if (handle < 0) throw IllegalStateException("Failed to start native session")
    }

    fun write(data: ByteArray) {
        if (handle >= 0) native.write(handle, data, data.size)
    }

    fun write(text: String) = write(text.toByteArray(Charsets.UTF_8))

    fun resize(cols: Int, rows: Int) {
        emulator.resize(cols, rows)
        if (handle >= 0) native.setWindowSize(handle, cols, rows)
    }

    fun emulator(): TerminalEmulator = emulator

    fun finish() {
        if (handle >= 0) native.close(handle)
        onExit?.invoke(0)
    }
}
