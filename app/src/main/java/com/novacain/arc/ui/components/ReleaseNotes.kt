package com.novacain.arc.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

sealed interface NoteBlock {
    data class Heading(val text: String) : NoteBlock
    data class Bullet(val text: String) : NoteBlock
    data class Paragraph(val text: String) : NoteBlock
}

object ReleaseNotesFormatter {
    private val headingRegex = Regex("""^#{1,6}\s*(.+)$""")
    private val bulletRegex = Regex("""^[-*+]\s+(.+)$""")
    private val linkRegex = Regex("""\[([^\]]+)]\([^)]+\)""")
    private val inlineDecorationRegex = Regex("""(\*\*|__|`)""")

    fun format(body: String): List<NoteBlock> {
        if (body.isBlank()) return emptyList()
        val blocks = ArrayList<NoteBlock>()
        val paragraphLines = ArrayList<String>()

        fun flushParagraph() {
            if (paragraphLines.isNotEmpty()) {
                val joined = paragraphLines.joinToString(" ").trim()
                if (joined.isNotEmpty()) {
                    blocks += NoteBlock.Paragraph(cleanInline(joined))
                }
                paragraphLines.clear()
            }
        }

        val normalized = body.replace("\r\n", "\n").replace('\r', '\n')
        for (rawLine in normalized.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                flushParagraph()
                continue
            }
            val headingMatch = headingRegex.matchEntire(line)
            if (headingMatch != null) {
                flushParagraph()
                val text = cleanInline(headingMatch.groupValues[1].trim())
                if (text.isNotEmpty()) blocks += NoteBlock.Heading(text)
                continue
            }
            val bulletMatch = bulletRegex.matchEntire(line)
            if (bulletMatch != null) {
                flushParagraph()
                val text = cleanInline(bulletMatch.groupValues[1].trim())
                if (text.isNotEmpty()) blocks += NoteBlock.Bullet(text)
                continue
            }
            paragraphLines += line
        }
        flushParagraph()
        return blocks
    }

    private fun cleanInline(text: String): String {
        val unlinked = linkRegex.replace(text) { it.groupValues[1] }
        return inlineDecorationRegex.replace(unlinked, "").trim()
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 0L) return "Unknown size"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

@Composable
fun ReleaseNotesText(
    body: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val blocks = remember(body) { ReleaseNotesFormatter.format(body) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (block in blocks) {
            when (block) {
                is NoteBlock.Heading -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                is NoteBlock.Bullet -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
                is NoteBlock.Paragraph -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}
