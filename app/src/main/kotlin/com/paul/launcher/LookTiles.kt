package com.paul.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag

/** The three looks an app box or item frame can have, over the stored `style` + `opaque` pair. */
enum class FrameLook { Card, Translucent, Bare }

/** Bare whenever [style] is Bare; otherwise Card when [opaque], else Translucent. */
fun frameLookOf(style: AppBoxStyle, opaque: Boolean): FrameLook = when {
    style == AppBoxStyle.Bare -> FrameLook.Bare
    opaque -> FrameLook.Card
    else -> FrameLook.Translucent
}

val FrameLook.style: AppBoxStyle get() = if (this == FrameLook.Bare) AppBoxStyle.Bare else AppBoxStyle.Card

val FrameLook.opaque: Boolean get() = this == FrameLook.Card

internal const val LookTilesTag = "lookTiles"

/** Three tiles, one per [FrameLook], each a small drawing of the look (with a title bar when [showTitle]), in the drawer page's background tiles' manner. */
@Composable
internal fun LookTiles(look: FrameLook, showTitle: Boolean, onPick: (FrameLook) -> Unit) {
    val tiles = listOf(
        FrameLook.Card to R.string.app_box_style_card,
        FrameLook.Translucent to R.string.look_translucent_card,
        FrameLook.Bare to R.string.app_box_style_bare,
    )
    Row(Modifier.fillMaxWidth().testTag(LookTilesTag), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { (value, label) ->
            val selected = look == value
            Column(
                Modifier.weight(1f).selectable(selected = selected, role = Role.RadioButton) { if (!selected) onPick(value) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1.1f).background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.large)) {
                    LookSketch(value, showTitle, Modifier.matchParentSize().padding(12.dp))
                    if (selected) {
                        Box(Modifier.matchParentSize().border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large))
                        Box(
                            Modifier.align(Alignment.BottomEnd).padding(8.dp).size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** [look] drawn small: a card behind four app dots (solid, see-through at about 12% or none for Bare), a title bar above them when [showTitle]. */
@Composable
private fun LookSketch(look: FrameLook, showTitle: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val card = when (look) {
        FrameLook.Card -> Modifier.background(colors.surfaceContainerHighest, MaterialTheme.shapes.medium)
        FrameLook.Translucent -> Modifier.background(colors.onSurface.copy(alpha = 0.12f), MaterialTheme.shapes.medium)
        FrameLook.Bare -> Modifier
    }
    Column(modifier.then(card).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showTitle) {
            Box(Modifier.fillMaxWidth(0.5f).height(6.dp).background(colors.onSurface.copy(alpha = 0.6f), CircleShape))
        }
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(2) { Box(Modifier.size(14.dp).background(colors.primary.copy(alpha = 0.7f), CircleShape)) }
            }
        }
    }
}
