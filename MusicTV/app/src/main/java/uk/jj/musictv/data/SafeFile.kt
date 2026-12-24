// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.data

import java.io.File
import java.io.FileOutputStream

/**
 * Saves small data files so a full disk, a missing folder or a power cut never loses what was
 * there before: write a temporary copy, flush it to storage, keep the last good file as .bak,
 * then swap. Reading falls back to the .bak copy, and a file that can't be read is kept aside
 * (never overwritten with empty data).
 */
object SafeFile {
    fun write(file: File, text: String): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use { out -> out.write(text.toByteArray()); out.flush(); runCatching { out.fd.sync() } }
        if (tmp.length() == 0L && text.isNotEmpty()) error("Nothing was written")
        val bak = File(file.parentFile, file.name + ".bak")
        if (file.exists()) { bak.delete(); if (!file.renameTo(bak)) file.copyTo(bak, true) }
        val size = tmp.length()
        if (!tmp.renameTo(file)) { tmp.copyTo(file, true); tmp.delete() }
        file.exists() && file.length() == size
    }.getOrDefault(false)

    /** Reads [file] (or its .bak copy) with [parse]; null when neither exists or both are unreadable. */
    fun <T> read(file: File, parse: (String) -> T): T? {
        val bak = File(file.parentFile, file.name + ".bak")
        if (file.exists()) {
            runCatching { return parse(file.readText()) }
            // Keep the unreadable copy for recovery instead of overwriting it.
            runCatching { file.copyTo(File(file.parentFile, file.name + ".unreadable-" + System.currentTimeMillis()), false) }
        }
        if (bak.exists()) runCatching { return parse(bak.readText()) }
        return null
    }
}
