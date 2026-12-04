package com.explapp.shortcut.ui

import java.io.File

internal object WorkspaceTemporaryFiles {
    private const val AGE_MS = 7L * 24L * 60L * 60L * 1000L
    private val known = Regex("""(?:shortcut_reader_\w+\.pdf|shortcut_pdf_\w+\.pdf|(?:persistent_)?capture_\d+\.png)""")

    fun clean(cache: File, nowMs: Long = System.currentTimeMillis()): Int =
        runCatching {
            val root = cache.canonicalFile
            root.listFiles().orEmpty().count { file ->
                runCatching {
                    file.isFile && file.canonicalFile == file.absoluteFile &&
                        known.matches(file.name) && file.lastModified() in 1 until (nowMs - AGE_MS) &&
                        file.delete()
                }.getOrDefault(false)
            }
        }.getOrDefault(0)
}
