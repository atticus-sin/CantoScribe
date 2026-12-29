package com.cantoscribe.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * Material 3 Expressive connected toggle button group with shape-morphing active states
 * and TalkBack RadioButton semantics.
 */
@Composable
fun <T> ConnectedChoiceRow(
    items: List<T>,
    selectedItem: T,
    labelFor: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    tonal: Boolean = false,
) {
    if (items.isEmpty()) return

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        items.forEachIndexed { index, item ->
            val checked = item == selectedItem
            val shapes = when {
                items.size == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == items.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            val itemModifier = Modifier
                .weight(1f)
                .semantics { role = Role.RadioButton }

            if (tonal) {
                FilledTonalToggleButton(
                    checked = checked,
                    onCheckedChange = { if (it || !checked) onSelect(item) },
                    shapes = shapes,
                    modifier = itemModifier,
                ) {
                    Text(
                        text = labelFor(item),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                ToggleButton(
                    checked = checked,
                    onCheckedChange = { if (it || !checked) onSelect(item) },
                    shapes = shapes,
                    modifier = itemModifier,
                ) {
                    Text(
                        text = labelFor(item),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
