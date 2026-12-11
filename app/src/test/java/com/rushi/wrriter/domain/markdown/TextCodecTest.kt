package com.rushi.wrriter.domain.markdown

import org.junit.Assert.assertEquals
import org.junit.Test

class TextCodecTest {

    @Test
    fun `plain LF text round trips with no BOM`() {
        val bytes = "# Title\n\nBody text\n".toByteArray(Charsets.UTF_8)

        val decoded = TextCodec.decode(bytes)
        assertEquals(false, decoded.hadBom)
        assertEquals(LineEnding.LF, decoded.lineEnding)

        val reencoded = TextCodec.encode(decoded.content, decoded.hadBom, decoded.lineEnding)
        assertEquals(bytes.toList(), reencoded.toList())
    }

    @Test
    fun `CRLF line endings are detected and restored`() {
        val bytes = "Line one\r\nLine two\r\n".toByteArray(Charsets.UTF_8)

        val decoded = TextCodec.decode(bytes)
        assertEquals(LineEnding.CRLF, decoded.lineEnding)
        assertEquals("Line one\nLine two\n", decoded.content)

        val reencoded = TextCodec.encode(decoded.content, decoded.hadBom, decoded.lineEnding)
        assertEquals(bytes.toList(), reencoded.toList())
    }

    @Test
    fun `a leading BOM is detected, stripped and restored`() {
        val bytes = ("﻿" + "Hello\n").toByteArray(Charsets.UTF_8)

        val decoded = TextCodec.decode(bytes)
        assertEquals(true, decoded.hadBom)
        assertEquals("Hello\n", decoded.content)

        val reencoded = TextCodec.encode(decoded.content, decoded.hadBom, decoded.lineEnding)
        assertEquals(bytes.toList(), reencoded.toList())
    }

    @Test
    fun `unedited content re-encodes to the exact original bytes`() {
        val bytes = ("﻿" + "Title\r\n\r\nBody\r\n").toByteArray(Charsets.UTF_8)

        val decoded = TextCodec.decode(bytes)
        val reencoded = TextCodec.encode(decoded.content, decoded.hadBom, decoded.lineEnding)

        assertEquals(bytes.toList(), reencoded.toList())
    }

    @Test
    fun `an edit keeps the original line ending and BOM`() {
        val bytes = ("﻿" + "Old\r\n").toByteArray(Charsets.UTF_8)
        val decoded = TextCodec.decode(bytes)

        val edited = TextCodec.encode("New\nSecond line\n", decoded.hadBom, decoded.lineEnding)

        assertEquals("﻿New\r\nSecond line\r\n", edited.toString(Charsets.UTF_8))
    }
}
