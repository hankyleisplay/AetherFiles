package com.aether.files.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.aether.files.util.MarkdownBlock
import com.aether.files.util.MarkdownParser

private val inlineRegex = Regex("""(\*\*[^*]+\*\*|__[^_]+__|`[^`]+`|\[[^\]]+\]\([^)]+\)|\*[^*]+\*|_[^_]+_)""")

@Composable
fun rememberInlineMarkdown(text: String, baseColor: Color): AnnotatedString {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    return remember(text, baseColor, linkColor) {
        buildAnnotatedString {
            var last = 0
            for (match in inlineRegex.findAll(text)) {
                if (match.range.first > last) append(text.substring(last, match.range.first))
                val token = match.value
                when {
                    token.startsWith("**") || token.startsWith("__") ->
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = baseColor)) {
                            append(token.drop(2).dropLast(2))
                        }
                    token.startsWith("`") ->
                        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, color = baseColor)) {
                            append(token.drop(1).dropLast(1))
                        }
                    token.startsWith("[") -> {
                        val label = token.substringAfter("[").substringBefore("]")
                        val url = token.substringAfter("(").substringBeforeLast(")")
                        pushStringAnnotation("URL", url)
                        withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) { append(label) }
                        pop()
                    }
                    else ->
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = baseColor)) {
                            append(token.drop(1).dropLast(1))
                        }
                }
                last = match.range.last + 1
            }
            if (last < text.length) append(text.substring(last))
        }
    }
}

@Composable
private fun InlineText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val annotated = rememberInlineMarkdown(text, color)
    val uriHandler = LocalUriHandler.current
    ClickableText(
        text = annotated,
        style = style.copy(color = color),
        modifier = modifier,
        onClick = { offset ->
            annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let {
                runCatching { uriHandler.openUri(it.item) }
            }
        }
    )
}

@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }
    val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> InlineText(
                    text = block.text,
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium
                        2 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.labelLarge
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp)
                )
                is MarkdownBlock.Paragraph -> InlineText(block.text, MaterialTheme.typography.bodySmall, bodyColor)
                is MarkdownBlock.Bullet -> Row(modifier = Modifier.fillMaxWidth().padding(start = 4.dp)) {
                    Text(
                        text = if (block.ordered) "${block.number}. " else "• ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    InlineText(block.text, MaterialTheme.typography.bodySmall, bodyColor, Modifier.weight(1f))
                }
                is MarkdownBlock.CodeBlock -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(8.dp))
                        .padding(8.dp)
                )
                is MarkdownBlock.Quote -> Row(modifier = Modifier.fillMaxWidth()) {
                    Text("▎", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    InlineText(block.text, MaterialTheme.typography.bodySmall, bodyColor, Modifier.weight(1f))
                }
                MarkdownBlock.Divider -> HorizontalDivider()
            }
        }
    }
}
