package he.opticaltransfer.llo.core.storage

import android.content.Context
import android.net.Uri
import he.opticaltransfer.llo.core.protocol.Container
import java.io.File

class TempMediaCache(private val context: Context) {
    private val dir: File get() = File(context.cacheDir, "received_media")

    fun stageMedia(name: String, bytes: ByteArray): Uri {
        val targetDir = dir.apply { mkdirs() }
        targetDir.listFiles()?.forEach { it.delete() }
        val safe = Container.safeFileName(name)
        val file = File(targetDir, safe)
        file.writeBytes(bytes)
        return Uri.fromFile(file)
    }

    fun cacheSizeBytes(): Long {
        val targetDir = dir
        if (!targetDir.exists()) return 0L
        return targetDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun hasCachedMedia(): Boolean = cacheSizeBytes() > 0L

    fun clearCache() {
        val targetDir = dir
        if (targetDir.exists()) {
            targetDir.listFiles()?.forEach { it.delete() }
        }
    }
}
