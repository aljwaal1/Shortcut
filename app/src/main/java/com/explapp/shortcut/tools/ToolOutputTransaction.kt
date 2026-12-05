package com.explapp.shortcut.tools

/** Publish only after the writer has finished, including flushing and closing its streams. */
internal fun <T> publishToolOutput(
    output: T,
    write: (T) -> Unit,
    publish: (T) -> Unit,
    discard: (T) -> Unit,
): T {
    try {
        write(output)
        publish(output)
        return output
    } catch (failure: Throwable) {
        runCatching { discard(output) }.exceptionOrNull()?.let { cleanup ->
            if (cleanup !== failure) failure.addSuppressed(cleanup)
        }
        throw failure
    }
}
