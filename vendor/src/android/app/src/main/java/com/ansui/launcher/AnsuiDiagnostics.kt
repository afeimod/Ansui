// SPDX-License-Identifier: GPL-3.0-or-later
package com.ansui.launcher

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Build
import org.yuzu.yuzu_emu.utils.DirectoryInitialization
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** An explicit, local diagnostic export; never reads keys, ROMs, saves or configuration files. */
object AnsuiDiagnostics {
    fun export(context: Context, destination: Uri) {
        val stream: OutputStream = if (destination.scheme == "file") {
            FileOutputStream(File(requireNotNull(destination.path)))
        } else requireNotNull(context.contentResolver.openOutputStream(destination, "wt"))
        ZipOutputStream(stream.buffered()).use { zip ->
            fun text(name: String, value: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
            text("device.txt", buildString {
                appendLine("Package: ${context.packageName}")
                appendLine("Version: ${packageInfo.versionName} (${packageInfo.longVersionCode})")
                appendLine("Android: ${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT}")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
                appendLine("Memory available/total: ${memory.availMem}/${memory.totalMem}")
                appendLine("Low memory: ${memory.lowMemory}")
                appendLine("Exported: ${java.time.Instant.now()}")
                appendLine("Native compiler evidence is included separately with the delivered source/build report.")
            })
            if (Build.VERSION.SDK_INT >= 30) {
                val exits = manager.getHistoricalProcessExitReasons(context.packageName, 0, 6)
                text("process-exits.txt", exits.mapIndexed { index, exit ->
                    "#${index + 1} time=${java.time.Instant.ofEpochMilli(exit.timestamp)} reason=${exit.reason} status=${exit.status} importance=${exit.importance} pssKiB=${exit.pss} rssKiB=${exit.rss}\n${exit.description.orEmpty()}"
                }.joinToString("\n\n").ifEmpty { "No historical process exits reported by Android." })
                exits.forEachIndexed { index, exit ->
                    runCatching {
                        exit.traceInputStream?.use { input ->
                            zip.putNextEntry(ZipEntry("process-exit-${index + 1}-trace.txt"))
                            copyBounded(input, zip, 2L * 1024 * 1024)
                            zip.closeEntry()
                        }
                    }
                }
            }
            if (DirectoryInitialization.areDirectoriesReady) {
                val root = DirectoryInitialization.userDirectory?.let(::File)
                val logDirectory = root?.let { File(it, "log") }
                val logs = logDirectory?.listFiles().orEmpty()
                    .filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) &&
                        (it.name.endsWith(".txt") || it.name.endsWith(".log")) }
                    .sortedByDescending { it.lastModified() }.take(3)
                for (file in logs) {
                    zip.putNextEntry(ZipEntry("eden-logs/${file.name}"))
                    file.inputStream().use { copyBounded(it, zip, 4L * 1024 * 1024) }
                    zip.closeEntry()
                }
                if (logs.isEmpty()) text("eden-logs/README.txt", "No Eden log files found. Native crashes may appear in Android historical exit traces.")
            }
            text("README.txt", "Local diagnostic export. Files contain device/process information and bounded recent emulator logs, which can include local game paths. No keys, firmware, ROMs, saves or configuration files were collected. Review the ZIP before sharing it. Include the game name, GPU driver and the stage where the crash occurred when reporting an issue.")
        }
    }

    private fun copyBounded(input: java.io.InputStream, output: OutputStream, limit: Long) {
        val buffer = ByteArray(16 * 1024)
        var remaining = limit
        while (remaining > 0) {
            val size = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (size < 0) break
            output.write(buffer, 0, size)
            remaining -= size
        }
    }
}
