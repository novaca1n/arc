package com.novacain.arc.ui

import com.novacain.arc.ui.components.NoteBlock
import com.novacain.arc.ui.components.ReleaseNotesFormatter
import com.novacain.arc.ui.components.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesFormatterTest {

    @Test
    fun formatsHeadingsBulletsLinksAndParagraphs() {
        val raw = """
            ## What's New
            - **Added** built-in [updater](https://github.com/novaca1n/arc)
            * Fixed `Guard` crash

            First line of notes
            second line of notes
        """.trimIndent()

        val blocks = ReleaseNotesFormatter.format(raw)
        assertEquals(
            listOf(
                NoteBlock.Heading("What's New"),
                NoteBlock.Bullet("Added built-in updater"),
                NoteBlock.Bullet("Fixed Guard crash"),
                NoteBlock.Paragraph("First line of notes second line of notes"),
            ),
            blocks,
        )
    }

    @Test
    fun formatsBytesHumanReadably() {
        assertEquals("Unknown size", formatBytes(-1L))
        assertEquals("512 B", formatBytes(512L))
        assertEquals("820 KB", formatBytes(820L * 1024L))
        assertEquals("12.3 MB", formatBytes((12.3 * 1024 * 1024).toLong()))
    }
}
