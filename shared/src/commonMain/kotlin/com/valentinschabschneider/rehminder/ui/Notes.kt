package com.valentinschabschneider.rehminder.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink

/** A part of a note that opens another app: [uri] is the web page, mail address or phone number to open. */
internal data class NoteLink(val range: IntRange, val uri: String)

private val WEB = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"]+""")
private val MAIL = Regex("""[\w.+-]+@[\w-]+(?:\.[\w-]+)*\.[a-zA-Z]{2,}""")

/** Starts with + or 0, as numbers to call do, so that times, dates and amounts are left alone. */
private val PHONE = Regex("""(?<![\w+/.])(?:\+|0)\d[\d /-]{4,}\d(?!\w)""")

/** Punctuation that ends a sentence rather than a link. */
private const val TRAILING = ".,;:!?)]}'\""

/** The web pages, mail addresses and phone numbers in a note, in order and without overlaps. */
internal fun findLinks(text: String): List<NoteLink> {
    val found = mutableListOf<NoteLink>()
    WEB.findAll(text).forEach { match ->
        val link = match.value.trimEnd { it in TRAILING }
        val uri = if (link.startsWith("www.", ignoreCase = true)) "https://$link" else link
        found += NoteLink(match.range.first until match.range.first + link.length, uri)
    }
    MAIL.findAll(text).forEach { found += NoteLink(it.range, "mailto:${it.value}") }
    PHONE.findAll(text).forEach { match ->
        val digits = match.value.filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } >= 6) found += NoteLink(match.range, "tel:$digits")
    }
    val result = mutableListOf<NoteLink>()
    found.sortedBy { it.range.first }.forEach { link ->
        if (result.none { it.range.last >= link.range.first }) result += link
    }
    return result
}

/** A note as text in which links, mail addresses and phone numbers can be tapped. */
@Composable
internal fun NotesText(
    notes: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = Color.Unspecified,
    linkColor: Color = MaterialTheme.colorScheme.primary,
    maxLines: Int = Int.MAX_VALUE,
) {
    val uriHandler = LocalUriHandler.current
    val linkStyle = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
    val text = remember(notes, linkStyle) {
        buildAnnotatedString {
            var position = 0
            findLinks(notes).forEach { link ->
                append(notes.substring(position, link.range.first))
                // Opened by hand, because a phone without a fitting app would crash otherwise.
                val annotation = LinkAnnotation.Clickable(link.uri, linkStyle) {
                    try {
                        uriHandler.openUri(link.uri)
                    } catch (_: Exception) {
                    }
                }
                withLink(annotation) { append(notes.substring(link.range)) }
                position = link.range.last + 1
            }
            append(notes.substring(position))
        }
    }
    Text(text, modifier, color = color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
