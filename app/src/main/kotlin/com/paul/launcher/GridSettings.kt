package com.paul.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal const val ThemedIconTag = "themedIcon"

private val PREVIEW_SLOT = 28.dp

/** The Icon size segment's preview circle: 20, 24 or 28 dp. */
internal val IconSize.previewSize: Dp
    get() = when (this) {
        IconSize.Small -> 20.dp
        IconSize.Medium -> 24.dp
        IconSize.Large -> 28.dp
    }

/** A masked adaptive-icon placeholder: an `onPrimaryContainer` glyph on a `primaryContainer` circle. */
@Composable
internal fun ThemedIconPlaceholder(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).testTag(ThemedIconTag).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_apps), null, Modifier.size(size * 0.6f), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/**
 * One drawer's grid controls: Icon size and Show labels, which set how many units its apps span. Every change goes out
 * through [onGridChange].
 */
@Composable
internal fun GridSettings(grid: DrawerGrid, onGridChange: (DrawerGrid) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_icon_size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val sizeLabels = mapOf(
                IconSize.Small to stringResource(R.string.settings_icon_small),
                IconSize.Medium to stringResource(R.string.settings_icon_medium),
                IconSize.Large to stringResource(R.string.settings_icon_large),
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                IconSize.entries.forEachIndexed { i, option ->
                    SegmentedButton(
                        selected = option == grid.iconSize,
                        onClick = { onGridChange(grid.copy(iconSize = option)) },
                        shape = SegmentedButtonDefaults.itemShape(i, IconSize.entries.size),
                        icon = {},
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(PREVIEW_SLOT), contentAlignment = Alignment.Center) { ThemedIconPlaceholder(option.previewSize) }
                            Text(sizeLabels.getValue(option))
                        }
                    }
                }
            }
        }

        SettingsSwitchRow(
            headline = stringResource(R.string.settings_show_labels),
            checked = grid.showLabels,
            onCheckedChange = { onGridChange(grid.copy(showLabels = it)) },
            supporting = stringResource(R.string.settings_show_labels_hint),
            leading = { Icon(painterResource(R.drawable.ic_apps), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        )
    }
}
