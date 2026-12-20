package com.ramesh.sms.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ramesh.sms.R
import com.ramesh.sms.data.model.SimInfo
import com.ramesh.sms.theme.PillShape

/** A SIM card outline: square-ish, with the top-right corner clipped off, like a physical card. */
private val SimCardShape: Shape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val cut = size.width * 0.34f
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width - cut, 0f)
            lineTo(size.width, cut)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        return Outline.Generic(path)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SimToggleButton(
    selectedSim: SimInfo?,
    availableSims: List<SimInfo>,
    onToggleSim: () -> Unit,
    onSelectSim: (SimInfo) -> Unit,
    modifier: Modifier = Modifier,
    /** Colour of the SIM card; the chat passes the send button's colour. */
    tint: Color = MaterialTheme.colorScheme.primary,
    /**
     * Colour of the slot number printed on the card. It has to be the colour of the surface the
     * button sits on, so the number reads as a cut-out, the way a SIM number is printed on a card.
     */
    cutoutColor: Color = MaterialTheme.colorScheme.surfaceContainer
) {
    if (availableSims.size <= 1) return

    var menuExpanded by remember { mutableStateOf(false) }
    val slotNumber = selectedSim?.slotNumber ?: 1

    // Flat like the send button beside it: no pill, no border, no background. The slot number sits
    // inside the icon instead of next to it, in the same colour, so the two read as one glyph.
    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(PillShape)
                .combinedClickable(
                    onClick = {
                        if (availableSims.size == 2) {
                            onToggleSim()
                        } else {
                            menuExpanded = true
                        }
                    },
                    onLongClick = {
                        menuExpanded = true
                    }
                )
        ) {
            // A solid SIM card in the send colour, with its slot number cut out of it.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 24.dp, height = 30.dp)
                    .clip(SimCardShape)
                    .background(tint)
            ) {
                AnimatedContent(
                    targetState = slotNumber,
                    transitionSpec = {
                        slideInVertically { it } togetherWith slideOutVertically { -it }
                    },
                    label = "SimSlotAnim"
                ) { targetSlot ->
                    Text(
                        text = "$targetSlot",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = cutoutColor,
                        fontSize = 15.sp
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            availableSims.forEach { sim ->
                val isSelected = sim.subscriptionId == selectedSim?.subscriptionId
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = sim.displayLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                            if (sim.number.isNotBlank()) {
                                Text(
                                    text = sim.number,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.SimCard,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        )
                    },
                    trailingIcon = {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = stringResource(R.string.comp_selected),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    onClick = {
                        onSelectSim(sim)
                        menuExpanded = false
                    }
                )
            }
        }
    }
}
