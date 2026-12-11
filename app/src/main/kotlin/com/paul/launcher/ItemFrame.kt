package com.paul.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal const val ItemCardTag = "itemCard"
internal const val ItemTitleTag = "itemTitle"

/**
 * [content] in the frame [look] gives it, drawn as an app box draws its own: with Card a rounded card
 * [BOX_GAP_DP] / 2 in from the top and bottom (see [cardColors] for its colours on a drawer whose background is
 * [onTheme]); with [ItemLook.showTitle] a [BOX_TITLE_DP] line on top showing [title], on a card in its strip colour,
 * at least [titleStart] ([titleEnd]) in from the start (end). [content] gets the rest. Bare and untitled it is just [content].
 */
@Composable
internal fun ItemFrame(
    look: ItemLook,
    title: String,
    onTheme: Boolean,
    modifier: Modifier = Modifier,
    titleStart: Dp = 0.dp,
    titleEnd: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val card = look.style == AppBoxStyle.Card
    if (!card && !look.showTitle) {
        Box(modifier) { content() }
        return
    }
    val colors = cardColors(AppBoxLook(style = look.style, opaque = look.opaque), onTheme, MaterialTheme.colorScheme, LocalContentColor.current)
    Column(
        modifier.padding(vertical = if (card) (BOX_GAP_DP / 2).dp else 0.dp)
            .then(if (card) Modifier.clip(MaterialTheme.shapes.large).background(colors.container).testTag(ItemCardTag) else Modifier),
    ) {
        CardContent(colors) {
            if (look.showTitle) {
                Box(
                    Modifier.fillMaxWidth().height(BOX_TITLE_DP.dp).then(if (card) Modifier.background(colors.strip) else Modifier),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val style = MaterialTheme.typography.labelMedium
                    Text(
                        title,
                        Modifier.padding(start = maxOf(12.dp, titleStart), end = maxOf(12.dp, titleEnd)).testTag(ItemTitleTag),
                        style = if (LocalLabelShadow.current) style.copy(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f)) else style,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) { content() }
        }
    }
}
