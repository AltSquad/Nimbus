package space.moltenstar.nimbus.runtime

import android.content.Context
import android.system.Os
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream

object AlpineBootstrap {
    private const val ASSET_NAME = "alpine-minirootfs-aarch64.tar.gz"
    private const val MARKER_NAME = ".nimbus_alpine_3_21_ready"

    fun rootfsDir(context: Context): File = File(context.filesDir, "alpine")

    fun isReady(context: Context): Boolean {
        val dir = rootfsDir(context)
        return File(dir, MARKER_NAME).exists() && File(dir, "bin/sh").exists()
    }

    fun hasBundledAsset(context: Context): Boolean {
        return runCatching {
            context.assets.open(ASSET_NAME).use { true }
        }.getOrDefault(false)
    }

    /**
     * Extracts bundled alpine-minirootfs-aarch64.tar.gz into app-private filesDir/alpine,
     * preserving POSIX symlinks, hardlinks, and executable mode bits.
     */
    fun ensureExtracted(context: Context, onProgress: (String) -> Unit = {}): Boolean {
        if (isReady(context)) return true
        if (!hasBundledAsset(context)) return false

        val targetDir = rootfsDir(context)
        onProgress("Extracting Alpine Linux rootfs...")

        if (targetDir.exists()) {
            targetDir.deleteRecursively()
        }
        targetDir.mkdirs()

        val canonicalRoot = targetDir.canonicalPath
        val deferredLinks = mutableListOf<Pair<File, File>>()

        context.assets.open(ASSET_NAME).use { assetStream ->
            GZIPInputStream(BufferedInputStream(assetStream, 65536)).use { gzip ->
                TarArchiveInputStream(gzip).use { tar ->
                    val buffer = ByteArray(32768)
                    var entry = tar.nextEntry
                    while (entry != null) {
                        val relName = entry.name.trimStart('.', '/')
                        if (relName.isNotEmpty()) {
                            val outFile = File(targetDir, relName)
                            val canonicalOut = outFile.canonicalPath
                            if (canonicalOut == canonicalRoot || canonicalOut.startsWith("$canonicalRoot/")) {
                                when {
                                    entry.isDirectory -> {
                                        outFile.mkdirs()
                                        applyMode(outFile, entry.mode)
                                    }
                                    entry.isSymbolicLink -> {
                                        outFile.parentFile?.mkdirs()
                                        if (outFile.exists()) outFile.delete()
                                        runCatching { Os.symlink(entry.linkName, outFile.absolutePath) }
                                    }
                                    entry.isLink -> {
                                        val linkTarget = File(targetDir, entry.linkName.trimStart('.', '/'))
                                        deferredLinks.add(linkTarget to outFile)
                                    }
                                    entry.isFile -> {
                                        outFile.parentFile?.mkdirs()
                                        if (outFile.exists()) outFile.delete()
                                        FileOutputStream(outFile).use { fos ->
                                            var read = tar.read(buffer)
                                            while (read > 0) {
                                                fos.write(buffer, 0, read)
                                                read = tar.read(buffer)
                                            }
                                        }
                                        applyMode(outFile, entry.mode)
                                    }
                                }
                            }
                        }
                        entry = tar.nextEntry
                    }
                }
            }
        }

        for ((target, link) in deferredLinks) {
            if (target.exists()) {
                link.parentFile?.mkdirs()
                if (link.exists()) link.delete()
                val linked = runCatching {
                    Os.link(target.absolutePath, link.absolutePath)
                    true
                }.getOrDefault(false)
                if (!linked) {
                    runCatching { target.copyTo(link, overwrite = true) }
                    link.setExecutable(target.canExecute(), false)
                }
            }
        }

        // Configure DNS and standard mount points inside Alpine rootfs
        File(targetDir, "etc").mkdirs()
        File(targetDir, "etc/resolv.conf").writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        File(targetDir, "workspace").mkdirs()
        File(targetDir, "root").mkdirs()
        File(targetDir, "tmp").mkdirs()
        applyMode(File(targetDir, "tmp"), 0b111_111_111)

        File(targetDir, MARKER_NAME).writeText("ok\n")
        return isReady(context)
    }

    private fun applyMode(file: File, mode: Int) {
        val masked = mode and 0b111_111_111
        if (masked != 0) {
            runCatching { Os.chmod(file.absolutePath, masked) }
        }
    }
}
