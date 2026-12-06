// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ichi2.anki.ui.NavDrawerMode
import kotlin.math.roundToInt

@Composable
fun DrawerSettingsScreen(
    mode: NavDrawerMode,
    widthPercent: Int,
    onModeChange: (NavDrawerMode) -> Unit,
    onWidthPercentChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var previewOpen by remember { mutableStateOf(true) }
    val clampedPercent = NavDrawerMode.clampWidthPercent(widthPercent)

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DrawerLivePreviewCard(
            mode = mode,
            widthPercent = clampedPercent,
            isOpen = previewOpen,
            onToggle = { previewOpen = !previewOpen },
        )

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Drawer mode",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(modifier = Modifier.height(8.dp))
                DrawerModeOptionRow(
                    title = "Push content",
                    subtitle = "Slides the main page alongside the drawer",
                    selected = mode == NavDrawerMode.PUSH,
                    onClick = { onModeChange(NavDrawerMode.PUSH) },
                )
                DrawerModeOptionRow(
                    title = "Overlay",
                    subtitle = "Drawer floats above the main page",
                    selected = mode == NavDrawerMode.OVERLAY,
                    onClick = { onModeChange(NavDrawerMode.OVERLAY) },
                )
                DrawerModeOptionRow(
                    title = "Full page",
                    subtitle = "Drawer expands to full screen width",
                    selected = mode == NavDrawerMode.FULL_PAGE,
                    onClick = { onModeChange(NavDrawerMode.FULL_PAGE) },
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Drawer width",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (mode == NavDrawerMode.FULL_PAGE) "100%" else "$clampedPercent%",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Slider(
                    value = clampedPercent.toFloat(),
                    onValueChange = { onWidthPercentChange(it.roundToInt()) },
                    valueRange =
                        NavDrawerMode.MIN_WIDTH_PERCENT.toFloat()..
                            NavDrawerMode.MAX_WIDTH_PERCENT.toFloat(),
                    steps = (NavDrawerMode.MAX_WIDTH_PERCENT - NavDrawerMode.MIN_WIDTH_PERCENT) / 5 - 1,
                    enabled = mode != NavDrawerMode.FULL_PAGE,
                )
            }
        }
    }
}

@Composable
private fun DrawerLivePreviewCard(
    mode: NavDrawerMode,
    widthPercent: Int,
    isOpen: Boolean,
    onToggle: () -> Unit,
) {
    val openFraction by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        label = "drawerPreviewFraction",
    )
    val drawerFraction = if (mode == NavDrawerMode.FULL_PAGE) 1f else widthPercent / 100f

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceDim,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(180.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
                .clickable(onClick = onToggle),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Simulated main page (pushes right in PUSH mode)
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .offset {
                            val shift =
                                if (mode == NavDrawerMode.PUSH) {
                                    (240.dp.toPx() * drawerFraction * openFraction).roundToInt()
                                } else {
                                    0
                                }
                            IntOffset(shift, 0)
                        }.background(MaterialTheme.colorScheme.surface)
                        .padding(16.dp),
            ) {
                Text(
                    text = "Tap to toggle preview",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }

            // Simulated 5-item card drawer
            if (openFraction > 0.01f) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(drawerFraction * openFraction)
                            .clip(
                                RoundedCornerShape(
                                    topEnd = if (mode == NavDrawerMode.FULL_PAGE) 0.dp else 20.dp,
                                    bottomEnd = if (mode == NavDrawerMode.FULL_PAGE) 0.dp else 20.dp,
                                ),
                            ).background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(16.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceBright),
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        repeat(2) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(16.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceBright),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerModeOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
