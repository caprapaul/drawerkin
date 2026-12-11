package com.paul.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The drawers' search field: a pill with a search icon, [query] with a placeholder while it is empty, and a button that
 * clears it while it isn't. The [look] picks the Material 3 search bar colours (opaque, as on the Theme drawer
 * background, [onTheme]) or the drawer's content colour (translucent), and whether the icon and the hint show. Not [interactive], it is the same pill without a text field, which
 * edit mode previews it with and a pill that opens another drawer's search is drawn as. [fieldModifier] is for the
 * text field, which fills the pill.
 */
@Composable
internal fun SearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onTheme: Boolean,
    look: SearchLook,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    fieldModifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val content = LocalContentColor.current
    val opaque = look.opaqueOn(if (onTheme) DrawerBackground.Theme else DrawerBackground.Wallpaper)
    val container = if (opaque) scheme.surfaceContainerHigh else content.copy(alpha = 0.12f)
    val text = if (opaque) scheme.onSurface else content
    val icon = if (opaque) scheme.onSurfaceVariant else content
    val placeholder = if (opaque) scheme.onSurfaceVariant else content.copy(alpha = 0.7f)
    val textStyle = MaterialTheme.typography.bodyLarge
    // The text field fills the pill, so its bounds, focus and taps are the pill's; the pill's content is its decoration.
    val row: @Composable (@Composable () -> Unit) -> Unit = { field ->
        val clearable = interactive && query.isNotEmpty()
        Row(Modifier.fillMaxSize().padding(start = 16.dp, end = if (clearable) 4.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (look.showIcon) Icon(Icons.Filled.Search, null, Modifier.size(24.dp).testTag(SearchIconTag))
            Box(Modifier.weight(1f).padding(start = if (look.showIcon) 12.dp else 0.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty() && look.showHint) {
                    Text(
                        stringResource(R.string.search_apps), color = placeholder, style = textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(SearchHintTag),
                    )
                }
                field()
            }
            if (clearable) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Close, stringResource(R.string.clear_search))
                }
            }
        }
    }
    Surface(shape = CircleShape, color = container, contentColor = icon, modifier = modifier.fillMaxWidth().height(56.dp)) {
        if (interactive) {
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = fieldModifier.fillMaxSize(),
                textStyle = textStyle.copy(color = text),
                singleLine = true,
                cursorBrush = SolidColor(text),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }, onGo = { onSearch() }),
                decorationBox = { inner -> row(inner) },
            )
        } else {
            row {}
        }
    }
}

internal const val SearchIconTag = "searchIcon"
internal const val SearchHintTag = "searchHint"
