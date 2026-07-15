package com.raahil.terminal

/**
 * JNI bridge to the native PTY backend (terminal_native.c).
 *
 * Each [TerminalSession] owns its own [NativeLib] instance. The native reader
 * thread invokes [onData] on that instance, which forwards bytes to the
 * session's emulator.
 */
class NativeLib {

    companion object {
        init {
            System.loadLibrary("terminal-native")
        }
    }

    /** Set by the owning session to receive PTY output. */
    var onDataListener: ((ByteArray) -> Unit)? = null

    external fun createSession(
        cmd: Array<String>,
        env: Array<String>,
        cwd: String
    ): Long

    external fun write(session: Long, data: ByteArray, len: Int): Int

    external fun setWindowSize(session: Long, cols: Int, rows: Int)

    external fun waitForExit(session: Long, timeoutMs: Int): Int

    external fun close(session: Long)

    /** Called from the native reader thread. Do not call directly. */
    @Suppress("unused")
    fun onData(data: ByteArray) {
        onDataListener?.invoke(data)
    }
}
