package app.jotfile.notes.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import app.jotfile.core.markdown.MarkdownScanner
import app.jotfile.core.markdown.SpanKind

class MdColors(val text: Color, val accent: Color) {
    val marker = text.copy(alpha = 0.32f)
    val quote = text.copy(alpha = 0.65f)
    val codeBg = text.copy(alpha = 0.08f)
    val frontMatter = text.copy(alpha = 0.45f)
}

/**
 * Styles Markdown while keeping the text itself untouched (identity offset mapping), so the cursor, selection and
 * undo behave exactly as in a plain text field. The last result is cached: selection changes don't rescan.
 */
class MarkdownTransformation(private val c: MdColors) : VisualTransformation {
    private var cachedText: String? = null
    private var cached: AnnotatedString? = null

    /** How long the last scan plus styling took, in milliseconds. */
    var lastBuildMs = 0.0
        private set

    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val hit = cached
        if (hit != null && s == cachedText) return TransformedText(hit, OffsetMapping.Identity)
        val t0 = System.nanoTime()
        val built = build(s)
        lastBuildMs = (System.nanoTime() - t0) / 1e6
        cachedText = s
        cached = built
        return TransformedText(built, OffsetMapping.Identity)
    }

    private fun build(s: String): AnnotatedString {
        val spans = MarkdownScanner.scan(s)
        return buildAnnotatedString {
            append(s)
            // Markers last, so dimming wins over link/heading colours.
            for (sp in spans) if (sp.kind != SpanKind.Marker) addStyle(style(sp.kind), sp.start, sp.end)
            for (sp in spans) if (sp.kind == SpanKind.Marker) addStyle(style(SpanKind.Marker), sp.start, sp.end)
        }
    }

    private fun style(kind: SpanKind): SpanStyle = when (kind) {
        SpanKind.Marker -> SpanStyle(color = c.marker, fontWeight = FontWeight.Normal)
        SpanKind.FrontMatter -> SpanStyle(color = c.frontMatter, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
        SpanKind.Heading1 -> SpanStyle(fontSize = 27.sp, fontWeight = FontWeight.Bold)
        SpanKind.Heading2 -> SpanStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold)
        SpanKind.Heading3 -> SpanStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        SpanKind.Heading4 -> SpanStyle(fontWeight = FontWeight.SemiBold)
        SpanKind.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
        SpanKind.Italic -> SpanStyle(fontStyle = FontStyle.Italic)
        SpanKind.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
        SpanKind.Code, SpanKind.CodeBlock -> SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, background = c.codeBg)
        SpanKind.Quote -> SpanStyle(color = c.quote, fontStyle = FontStyle.Italic)
        SpanKind.Link -> SpanStyle(color = c.accent, textDecoration = TextDecoration.Underline)
        SpanKind.Image -> SpanStyle(color = c.accent, fontStyle = FontStyle.Italic)
    }
}
