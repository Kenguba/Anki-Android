// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ichi2.anki.ui.StudyScreenMode

@Composable
fun StudyScreenEntryScreen(
    defaultMode: StudyScreenMode,
    onEnterNow: (StudyScreenMode) -> Unit,
    onSetDefault: (StudyScreenMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val sideBySide = maxWidth >= 360.dp
            if (sideBySide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StudyScreenModeCard(
                        title = "New study screen",
                        subtitle = "Modern Material 3 layout with updated controls",
                        isDefault = defaultMode == StudyScreenMode.NEW,
                        onEnterNow = { onEnterNow(StudyScreenMode.NEW) },
                        onSetDefault = { onSetDefault(StudyScreenMode.NEW) },
                        modifier = Modifier.weight(1f),
                    )
                    StudyScreenModeCard(
                        title = "Classic study screen",
                        subtitle = "Original reviewer with full legacy options",
                        isDefault = defaultMode == StudyScreenMode.LEGACY,
                        onEnterNow = { onEnterNow(StudyScreenMode.LEGACY) },
                        onSetDefault = { onSetDefault(StudyScreenMode.LEGACY) },
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StudyScreenModeCard(
                        title = "New study screen",
                        subtitle = "Modern Material 3 layout with updated controls",
                        isDefault = defaultMode == StudyScreenMode.NEW,
                        onEnterNow = { onEnterNow(StudyScreenMode.NEW) },
                        onSetDefault = { onSetDefault(StudyScreenMode.NEW) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    StudyScreenModeCard(
                        title = "Classic study screen",
                        subtitle = "Original reviewer with full legacy options",
                        isDefault = defaultMode == StudyScreenMode.LEGACY,
                        onEnterNow = { onEnterNow(StudyScreenMode.LEGACY) },
                        onSetDefault = { onSetDefault(StudyScreenMode.LEGACY) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun StudyScreenModeCard(
    title: String,
    subtitle: String,
    isDefault: Boolean,
    onEnterNow: () -> Unit,
    onSetDefault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val border =
        if (isDefault) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = border,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onEnterNow,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Enter now")
            }
            FilledTonalButton(
                onClick = onSetDefault,
                enabled = !isDefault,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (isDefault) "Default" else "Set as default")
            }
        }
    }
}
