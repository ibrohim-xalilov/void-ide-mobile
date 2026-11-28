package uz.alien.voidide.pytools

/** Why a tool (ty, ruff) cannot be used on this phone right now; the app says it in words. */
enum class ToolUnavailable {
    /** x86_64 (an emulator): the tools' musl builds are killed by the app seccomp filter. */
    UnsupportedAbi,
    /** The binary is not in the APK (a build made without tools/fetch_tools.py). */
    NotInstalled,
    /** The process did not start, or did not answer the LSP handshake. */
    NotStarted,
    /** The process stopped while in use. */
    Stopped,
    /** It took too long and was stopped (ruff on a huge file). */
    TimedOut,
}
