package com.cleanmind.ai.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Lightweight zero-dependency Markdown renderer for AI Detective chat replies.
 * Cleanly formats headings (#/##/###), **bold**, inline `code/paths`, and bullet lists.
 */
@Composable
fun MarkdownText(
    markdown: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val annotated = remember(markdown, color, codeBg, primaryColor) {
        parseSimpleMarkdown(markdown, primaryColor, codeBg)
    }
    Text(
        text = annotated,
        color = color,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier
    )
}

internal fun parseSimpleMarkdown(
    text: String,
    accentColor: Color,
    codeBg: Color
): AnnotatedString = buildAnnotatedString {
    val lines = text.lines()
    lines.forEachIndexed { lineIdx, rawLine ->
        val trimmed = rawLine.trimStart()
        when {
            trimmed.startsWith("### ") -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = accentColor))
                appendInline(trimmed.removePrefix("### "), codeBg)
                pop()
            }
            trimmed.startsWith("## ") -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, color = accentColor))
                appendInline(trimmed.removePrefix("## "), codeBg)
                pop()
            }
            trimmed.startsWith("# ") -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = accentColor))
                appendInline(trimmed.removePrefix("# "), codeBg)
                pop()
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                append("• ")
                appendInline(trimmed.drop(2), codeBg)
            }
            else -> {
                appendInline(rawLine, codeBg)
            }
        }
        if (lineIdx < lines.lastIndex) append("\n")
    }
}

private fun AnnotatedString.Builder.appendInline(line: String, codeBg: Color) {
    var i = 0
    while (i < line.length) {
        if (line.startsWith("**", i)) {
            val end = line.indexOf("**", i + 2)
            if (end > i + 2) {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(line.substring(i + 2, end))
                pop()
                i = end + 2
                continue
            }
        }
        if (line[i] == '`') {
            val end = line.indexOf('`', i + 1)
            if (end > i + 1) {
                pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, fontSize = 13.sp))
                append(" ${line.substring(i + 1, end)} ")
                pop()
                i = end + 1
                continue
            }
        }
        append(line[i])
        i++
    }
}
