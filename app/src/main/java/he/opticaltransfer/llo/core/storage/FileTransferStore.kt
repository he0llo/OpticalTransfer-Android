package he.opticaltransfer.llo.core.storage

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import he.opticaltransfer.llo.core.protocol.Container
import he.opticaltransfer.llo.core.protocol.OpticalError
import he.opticaltransfer.llo.core.protocol.OpticalErrorCode
import he.opticaltransfer.llo.core.protocol.OpticalFile
import java.io.ByteArrayOutputStream
import java.io.File

data class ReadSourceFile(
    val name: String,
    val mimeType: String,
    val bytes: ByteArray,
)

class FileTransferStore(private val context: Context) {

    fun readSourceFile(uri: Uri): ReadSourceFile {
        val resolver = context.contentResolver
        var displayName = "transfer.bin"
        var declaredSize = -1L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        declaredSize = cursor.getLong(sizeIdx)
                    }
                }
            }

        if (declaredSize == 0L) throw OpticalError(OpticalErrorCode.FILE_EMPTY)
        if (declaredSize > Container.MAX_FILE_BYTES) {
            throw OpticalError(OpticalErrorCode.FILE_OVER_LIMIT, Container.MAX_FILE_LABEL)
        }

        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val bos = ByteArrayOutputStream(if (declaredSize > 0) declaredSize.toInt().coerceAtMost(256 * 1024) else 64 * 1024)
        val buf = ByteArray(32 * 1024)
        var total = 0L
        resolver.openInputStream(uri)?.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > Container.MAX_FILE_BYTES) {
                    throw OpticalError(OpticalErrorCode.FILE_OVER_LIMIT, Container.MAX_FILE_LABEL)
                }
                bos.write(buf, 0, read)
            }
        } ?: throw OpticalError(OpticalErrorCode.FILE_EMPTY)

        if (total == 0L) throw OpticalError(OpticalErrorCode.FILE_EMPTY)
        return ReadSourceFile(
            name = Container.safeFileName(displayName),
            mimeType = mime,
            bytes = bos.toByteArray(),
        )
    }

    fun writeBytesToUri(uri: Uri, bytes: ByteArray) {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
            out.flush()
        }
    }

    fun shareFile(file: OpticalFile): Intent {
        val dir = File(context.cacheDir, "transfers").apply { mkdirs() }
        // Clean stale shared files before staging the new one
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, Container.safeFileName(file.name))
        target.writeBytes(file.bytes)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        return Intent(Intent.ACTION_SEND).apply {
            type = file.type
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun shareText(text: String): Intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }

    fun copyToClipboard(label: String, text: String): Boolean = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    }.getOrDefault(false)

    fun readClipboardText(): String? = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull()
}
