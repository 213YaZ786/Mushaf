package org.mushaf.app.feature.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.mushaf.app.ui.component.FloatingPane
import org.mushaf.app.ui.component.WholeText
import org.mushaf.app.ui.component.chosenTint
import org.mushaf.app.ui.component.rememberHaptics
import org.mushaf.app.ui.glass.LocalGlass
import kotlin.math.ceil

/**
 * Items that fill the whole width: as many on a row as [minSlot] and the
 * longest word of them allow, the rows balanced (seven make four and three,
 * not six and one), each item stretched to its share, so no row ends on
 * empty space, and the controls of a row as tall as its tallest.
 */
@Composable
fun EvenRows(modifier: Modifier = Modifier, minSlot: Dp = 52.dp, gap: Dp = 8.dp, content: @Composable () -> Unit) {
    Layout(content = { CompositionLocalProvider(LocalEvenRow provides true, content) }, modifier = modifier.fillMaxWidth()) { measurables, constraints ->
        val n = measurables.size
        if (n == 0) return@Layout layout(constraints.maxWidth, 0) {}
        val width = constraints.maxWidth
        val g = gap.roundToPx()
        val word = measurables.maxOf { it.minIntrinsicWidth(Constraints.Infinity) }
        val fit = ((width + g) / (maxOf(minSlot.roundToPx(), word) + g)).coerceIn(1, n)
        val rows = ceil(n / fit.toFloat()).toInt()
        val perRow = ceil(n / rows.toFloat()).toInt()
        val placeables = measurables.chunked(perRow).map { row ->
            val slot = (width - g * (row.size - 1)) / row.size
            val tallest = row.maxOf { if (it.layoutId == LocalEvenRow) it.minIntrinsicHeight(slot) else 0 }
            row.map {
                it.measure(if (it.layoutId == LocalEvenRow) Constraints.fixed(slot, tallest) else Constraints.fixedWidth(slot).copy(maxHeight = constraints.maxHeight))
            }
        }
        val heights = placeables.map { row -> row.maxOf { it.height } }
        val height = heights.sum() + g * (heights.size - 1)
        layout(width, height) {
            var y = 0
            placeables.forEachIndexed { r, row ->
                var x = 0
                for (p in row) {
                    p.placeRelative(x, y + (heights[r] - p.height) / 2)
                    x += p.width + g
                }
                y += heights[r] + g
            }
        }
    }
}

/** A control of an [EvenRows]: a pill of glass as wide as its share, an icon in it, faded while not [enabled]. */
@Composable
fun IconControl(icon: ImageVector, label: String, onClick: () -> Unit, accent: Boolean = false, tint: Color = Color.Unspecified, enabled: Boolean = true, overlay: @Composable () -> Unit = {}) {
    val haptics = rememberHaptics()
    FloatingPane(
        shape = CircleShape,
        accent = accent,
        onClick = { haptics.tick(); onClick() }.takeIf { enabled },
        modifier = Modifier.layoutId(LocalEvenRow).fillMaxWidth().heightIn(min = ControlHeight)
            .semantics { contentDescription = label; if (!enabled) disabled() }
    ) {
        // Material's disabled content, 38 %.
        val shown = Modifier.alpha(if (enabled) 1f else 0.38f)
        Box(if (LocalEvenRow.current) shown.fillMaxSize() else shown.fillMaxWidth().height(ControlHeight), contentAlignment = Alignment.Center) {
            // On the accent wash the sign is read there, not as on the plain glass.
            val look = LocalGlass.current
            val scheme = MaterialTheme.colorScheme
            Icon(icon, contentDescription = null, tint = tint.takeOrElse { if (accent && look != null) chosenTint(look, scheme) else scheme.primary }, modifier = Modifier.size(22.dp))
            overlay()
        }
    }
}

/**
 * A control of an [EvenRows] with a word in it, whole on the lines it needs.
 * [others] are the words the same control may show in turn: it keeps their
 * room, so the rows stay as they are under the finger.
 */
@Composable
fun TextControl(text: String, onClick: (() -> Unit)?, accent: Boolean = false, others: List<String> = emptyList(), modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    val style = MaterialTheme.typography.labelLarge
    FloatingPane(
        shape = CircleShape, accent = accent, onClick = onClick?.let { act -> { haptics.tick(); act() } },
        modifier = modifier.layoutId(LocalEvenRow).fillMaxWidth().heightIn(min = ControlHeight)
    ) {
        Box((if (LocalEvenRow.current) Modifier.fillMaxSize() else Modifier.fillMaxWidth().heightIn(min = ControlHeight)).padding(horizontal = 6.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            for (other in others) WholeText(other, style = style, modifier = Modifier.alpha(0f).clearAndSetSemantics {})
            WholeText(text, style = style, textAlign = TextAlign.Center)
        }
    }
}

val ControlHeight = 48.dp

/** True in an [EvenRows], where a control fills the height of its row. */
private val LocalEvenRow = staticCompositionLocalOf { false }
