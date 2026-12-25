package he.opticaltransfer.llo.core.protocol

enum class OpticalErrorCode {
    FILE_EMPTY,
    FILE_OVER_LIMIT,
    FILE_NAME_TOO_LONG,
    INFLATE_OVERFLOW,
    CONTAINER_TRUNCATED,
    CONTAINER_BAD_MAGIC,
    CONTAINER_BAD_COMPRESSION,
    CONTAINER_LENGTH_MISMATCH,
    GZIP_INCOMPLETE,
    GZIP_LENGTH_MISMATCH,
    DECOMPRESSED_LENGTH_MISMATCH,
    STREAM_CHECKSUM_MISMATCH,
    SHA256_FAILED,
    SNIPPET_EMPTY,
    SNIPPET_OVER_LIMIT,
    SNIPPET_NOT_TEXT,
    SNIPPET_BAD_UTF8,
}

class OpticalError(
    val code: OpticalErrorCode,
    val limitLabel: String? = null,
) : Exception(defaultMessage(code, limitLabel)) {
    companion object {
        fun defaultMessage(code: OpticalErrorCode, limitLabel: String?): String = when (code) {
            OpticalErrorCode.FILE_EMPTY -> "Choose a non-empty file."
            OpticalErrorCode.FILE_OVER_LIMIT -> "Files are limited to ${limitLabel ?: "64 MB"}."
            OpticalErrorCode.FILE_NAME_TOO_LONG -> "The file name or media type is too long."
            OpticalErrorCode.INFLATE_OVERFLOW -> "The recovered file expands past its declared length."
            OpticalErrorCode.CONTAINER_TRUNCATED -> "The recovered file header is incomplete."
            OpticalErrorCode.CONTAINER_BAD_MAGIC -> "The recovered file header is invalid."
            OpticalErrorCode.CONTAINER_BAD_COMPRESSION -> "The recovered file uses unsupported compression."
            OpticalErrorCode.CONTAINER_LENGTH_MISMATCH -> "The recovered file length does not match its header."
            OpticalErrorCode.GZIP_INCOMPLETE -> "The recovered gzip payload is incomplete."
            OpticalErrorCode.GZIP_LENGTH_MISMATCH -> "The gzip payload length does not match its file header."
            OpticalErrorCode.DECOMPRESSED_LENGTH_MISMATCH -> "The decompressed file length does not match its header."
            OpticalErrorCode.STREAM_CHECKSUM_MISMATCH -> "The optical stream checksum did not match."
            OpticalErrorCode.SHA256_FAILED -> "The recovered file failed SHA-256 verification."
            OpticalErrorCode.SNIPPET_EMPTY -> "Paste or type some text before sending."
            OpticalErrorCode.SNIPPET_OVER_LIMIT -> "Text snippets are limited to ${limitLabel ?: "4 MB"}."
            OpticalErrorCode.SNIPPET_NOT_TEXT -> "This stream is not a text snippet."
            OpticalErrorCode.SNIPPET_BAD_UTF8 -> "The recovered snippet is not valid UTF-8."
        }
    }
}
