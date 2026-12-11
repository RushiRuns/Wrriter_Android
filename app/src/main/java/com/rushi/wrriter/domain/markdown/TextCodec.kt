package com.rushi.wrriter.domain.markdown

/**
 * How a note's raw bytes are shaped, so a save round-trips the parts nobody
 * touched back to the same bytes the file had on disk: whether a UTF-8 BOM was
 * present, and which line-ending style was used. Ported in spirit from the
 * desktop app's byte-preserving markdown serializer (src/shared/markdown there);
 * SAF gives Android far weaker write guarantees than that file's atomic rename,
 * so this only covers what Android can actually promise, the bytes themselves,
 * not the write's atomicity.
 */
enum class LineEnding(val raw: String) {
    LF("\n"),
    CRLF("\r\n");

    companion object {
        fun detect(text: String): LineEnding = if (text.contains("\r\n")) CRLF else LF
    }
}

data class DecodedText(
    val content: String,
    val hadBom: Boolean,
    val lineEnding: LineEnding,
)

private const val UTF8_BOM = '﻿'

object TextCodec {
    /** Raw file bytes to editable text. BOM and CRLF are normalized away so the
     *  text field only ever sees plain "\n" text, with no literal BOM character
     *  to accidentally edit or duplicate. */
    fun decode(bytes: ByteArray): DecodedText {
        val raw = bytes.toString(Charsets.UTF_8)
        val hadBom = raw.startsWith(UTF8_BOM)
        val withoutBom = if (hadBom) raw.substring(1) else raw
        val lineEnding = LineEnding.detect(withoutBom)
        val normalized = withoutBom.replace("\r\n", "\n")
        return DecodedText(content = normalized, hadBom = hadBom, lineEnding = lineEnding)
    }

    /** The inverse of [decode]: re-applies the original line ending and BOM, so
     *  saving content that wasn't touched re-encodes to the exact bytes it had
     *  on disk (see TextCodecTest's round-trip cases). */
    fun encode(content: String, hadBom: Boolean, lineEnding: LineEnding): ByteArray {
        val withLineEndings = if (lineEnding == LineEnding.CRLF) {
            content.replace("\n", "\r\n")
        } else {
            content
        }
        val withBom = if (hadBom) UTF8_BOM + withLineEndings else withLineEndings
        return withBom.toByteArray(Charsets.UTF_8)
    }
}
