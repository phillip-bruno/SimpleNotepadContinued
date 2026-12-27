package com.wolfcola.simplenotepadcontinued.ui.editor

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import com.wolfcola.simplenotepadcontinued.text.Links
import com.wolfcola.simplenotepadcontinued.text.SearchText
import com.wolfcola.simplenotepadcontinued.text.TextLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Text of a read-only note. Web, email, phone and address links open the correct app. */
@Composable
fun ReadOnlyText(text: String, style: TextStyle, find: String, mark: SpanStyle, modifier: Modifier = Modifier, onLayout: (TextLayoutResult) -> Unit = {}) {
    val context = LocalContext.current
    val uris = LocalUriHandler.current
    val links by produceState(emptyList<TextLink>(), text) { value = withContext(Dispatchers.Default) { Links.find(context, text) } }
    val linkStyle = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    val annotated = buildAnnotatedString {
        append(text)
        links.filter { it.end <= text.length }.forEach { link ->
            // Without an app for this type of link, openUri throws an exception.
            addLink(LinkAnnotation.Url(link.url, linkStyle) { runCatching { uris.openUri(link.url) } }, link.start, link.end)
        }
        if (find.isNotBlank()) SearchText.findAll(text, listOf(SearchText.normalize(find.trim()))).forEach { addStyle(mark, it.first, it.last + 1) }
    }
    SelectionContainer(modifier) { Text(annotated, style = style, onTextLayout = onLayout) }
}
