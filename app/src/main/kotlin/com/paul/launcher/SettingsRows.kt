package com.paul.launcher

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

// An extra starts where the texts do under a 24 dp leading icon: 16 dp side + icon + 16 dp gap.
private val ExtraStart = 56.dp
private val ListSide = 16.dp

/** A group's label: small and in the primary colour, flush with the page column's edge, like the content below it. */
@Composable
internal fun SectionTitle(text: String) {
    Text(text, Modifier.padding(top = 16.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** Rows of one grouped list, 2 dp apart; give each row its corners with [com.paul.launcher.ui.theme.groupShape]. */
@Composable
internal fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

/**
 * One Material 3 list row on a `surfaceContainer` surface: [headline] with an optional [supporting] line, [leading]
 * and [trailing] content (one line is 56 dp tall, two lines 72 dp), tappable when [onClick] is given. [extra] is drawn
 * under the texts, inside the same row.
 */
@Composable
internal fun SettingsRow(
    headline: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    onClick: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
    selected: Boolean = false,
) {
    ListRow(headline, modifier, @Composable { if (onClick != null) Modifier.clickable(interactionSource = it, indication = LocalIndication.current, onClick = onClick) else Modifier }, supporting, leading, trailing, shape, extra, selected)
}

/** A [SettingsRow] that toggles as a whole, with a [Switch] at its end showing [checked]. */
@Composable
internal fun SettingsSwitchRow(
    headline: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    extra: (@Composable () -> Unit)? = null,
) {
    ListRow(
        headline = headline,
        modifier = modifier,
        interaction = @Composable { Modifier.toggleable(value = checked, interactionSource = it, indication = LocalIndication.current, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange) },
        supporting = supporting,
        leading = leading,
        trailing = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        shape = shape,
        extra = extra,
    )
}

/**
 * The surface and list item behind both rows. [interaction] sits on the node whose semantics merge the texts, so that is
 * the one node that is clickable or toggleable. A row with [extra] holds its list item and [extra] in a column that is
 * that node, so [extra] gets the row's full width from the texts' start, past the trailing content.
 */
@Composable
private fun ListRow(
    headline: String,
    modifier: Modifier,
    interaction: @Composable (MutableInteractionSource) -> Modifier,
    supporting: String?,
    leading: (@Composable () -> Unit)?,
    trailing: (@Composable () -> Unit)?,
    shape: Shape,
    extra: (@Composable () -> Unit)?,
    selected: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Also keeps pagesChangeThroughAnimatedContent's frame timing, which the old Card's press animation provided.
    val color by animateColorAsState(
        when {
            pressed -> MaterialTheme.colorScheme.surfaceContainerHigh
            selected -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        label = "settingsRowColor",
    )
    val item: @Composable (Modifier) -> Unit = { itemModifier ->
        ListItem(
            headlineContent = { Text(headline, style = MaterialTheme.typography.bodyLarge) },
            modifier = itemModifier,
            supportingContent = supporting?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
            leadingContent = leading,
            trailingContent = trailing,
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
    Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = color) {
        if (extra == null) {
            item(interaction(source))
        } else {
            // The list item merges its own semantics, which would leave the column's node without its texts: the column
            // takes them over instead, so that it is the one node with the texts, the action and the extra's texts.
            val texts = listOfNotNull(headline, supporting).map { AnnotatedString(it) }
            Column(interaction(source).semantics(mergeDescendants = true) { this[SemanticsProperties.Text] = texts }) {
                item(Modifier.clearAndSetSemantics {})
                Box(Modifier.padding(start = ExtraStart, end = ListSide, bottom = ListSide)) { extra() }
            }
        }
    }
}
