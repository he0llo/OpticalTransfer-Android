package he.opticaltransfer.llo.core.protocol

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

object Snippet {
    const val SNIPPET_MEDIA_TYPE = "application/vnd.decimen.snippet"
    const val SNIPPET_FILE_NAME = "snippet.txt"
    const val MAX_SNIPPET_BYTES = 4 * 1024 * 1024
    const val MAX_SNIPPET_LABEL = "4 MB"

    fun isSnippet(file: OpticalFile): Boolean = file.type == SNIPPET_MEDIA_TYPE

    fun packSnippet(text: String): PackedOpticalFile {
        if (text.trim().isEmpty()) throw OpticalError(OpticalErrorCode.SNIPPET_EMPTY)
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size > MAX_SNIPPET_BYTES) {
            throw OpticalError(OpticalErrorCode.SNIPPET_OVER_LIMIT, MAX_SNIPPET_LABEL)
        }
        return Container.packFile(SNIPPET_FILE_NAME, SNIPPET_MEDIA_TYPE, bytes)
    }

    fun snippetText(file: OpticalFile): String {
        if (!isSnippet(file)) throw OpticalError(OpticalErrorCode.SNIPPET_NOT_TEXT)
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(file.bytes)).toString()
        } catch (_: CharacterCodingException) {
            throw OpticalError(OpticalErrorCode.SNIPPET_BAD_UTF8)
        }
    }
}
