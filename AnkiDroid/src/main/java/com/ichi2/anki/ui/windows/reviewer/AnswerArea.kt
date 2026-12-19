// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.R
import com.ichi2.compose.theme.ankiColors
import com.ichi2.compose.theme.ankiDimensions
import com.ichi2.compose.theme.widgetBorder
import com.ichi2.anki.common.android.R as CommonR

@Composable
fun AnswerArea(
    isAnswerShown: Boolean,
    nextTimes: AnswerButtonsNextTime?,
    onRatingClicked: (Rating) -> Unit,
    onShowAnswerClicked: () -> Unit,
    modifier: Modifier = Modifier,
    showHardAndEasyButtons: Boolean = true,
    buttonsHeightPercentage: Int = 100,
    useThemeColors: Boolean = false,
    largeAnswerButtons: Boolean = false,
    enabled: Boolean = true,
    classicStyle: Boolean = false,
) {
    val colors = MaterialTheme.ankiColors
    val colorScheme = MaterialTheme.colorScheme
    val gap = if (classicStyle) 0.dp else dimensionResource(R.dimen.answer_button_margin_horizontal) * 2
    val effPct = if (largeAnswerButtons && !showHardAndEasyButtons) (buttonsHeightPercentage * 2).coerceAtMost(400) else buttonsHeightPercentage

    fun background(default: Color) = if (useThemeColors) colorScheme.primaryContainer else default

    fun content(default: Color) = if (useThemeColors) colorScheme.onPrimaryContainer else default

    @Composable
    fun RowScope.btn(e: Int, t: String?, fg: Color, bg: Color, r: Rating) = RatingButton(e, t, content(fg), background(bg), { onRatingClicked(r) }, enabled, classicStyle)

    Box(
        modifier = modifier.fillMaxWidth().relativeHeight(effPct),
        propagateMinConstraints = true,
    ) {
        if (largeAnswerButtons && showHardAndEasyButtons) {
            Column(Modifier.invisibleIf(!isAnswerShown)) {
                val rowMod = Modifier.height(IntrinsicSize.Min)
                Row(rowMod, horizontalArrangement = Arrangement.spacedBy(gap)) {
                    btn(CommonR.string.ease_button_again, nextTimes?.again, colors.onAgainButton, colors.againButton, Rating.AGAIN)
                    btn(CommonR.string.ease_button_hard, nextTimes?.hard, colors.onHardButton, colors.hardButton, Rating.HARD)
                }
                Row(rowMod, horizontalArrangement = Arrangement.spacedBy(gap)) {
                    btn(CommonR.string.ease_button_good, nextTimes?.good, colors.onGoodButton, colors.goodButton, Rating.GOOD)
                    btn(CommonR.string.ease_button_easy, nextTimes?.easy, colors.onEasyButton, colors.easyButton, Rating.EASY)
                }
            }
        } else {
            Row(Modifier.height(IntrinsicSize.Min).invisibleIf(!isAnswerShown), horizontalArrangement = Arrangement.spacedBy(gap)) {
                btn(CommonR.string.ease_button_again, nextTimes?.again, colors.onAgainButton, colors.againButton, Rating.AGAIN)
                if (showHardAndEasyButtons) btn(CommonR.string.ease_button_hard, nextTimes?.hard, colors.onHardButton, colors.hardButton, Rating.HARD)
                btn(CommonR.string.ease_button_good, nextTimes?.good, colors.onGoodButton, colors.goodButton, Rating.GOOD)
                if (showHardAndEasyButtons) btn(CommonR.string.ease_button_easy, nextTimes?.easy, colors.onEasyButton, colors.easyButton, Rating.EASY)
            }
        }
        AnswerButton(
            text = AnnotatedString(stringResource(CommonR.string.show_answer)),
            textColor = content(Color.White),
            backgroundColor = background(colors.showAnswerButton),
            onClick = onShowAnswerClicked,
            classicStyle = classicStyle,
            modifier = Modifier.matchParentSize().invisibleIf(isAnswerShown),
        )
    }
}

@Composable
private fun RowScope.RatingButton(
    @StringRes easeName: Int,
    nextTime: String?,
    textColor: Color,
    backgroundColor: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
    classicStyle: Boolean = false,
) {
    val name = stringResource(easeName)
    val text =
        if (nextTime == null) {
            AnnotatedString(name)
        } else {
            buildAnnotatedString {
                withStyle(SpanStyle(fontSize = 0.8.em)) { append(nextTime) }
                append("\n")
                append(name)
            }
        }
    AnswerButton(
        text = text,
        textColor = textColor,
        backgroundColor = backgroundColor,
        onClick = onClick,
        enabled = enabled,
        classicStyle = classicStyle,
        modifier = Modifier.weight(1f).fillMaxHeight(),
    )
}

@Composable
private fun AnswerButton(
    text: AnnotatedString,
    textColor: Color,
    backgroundColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    classicStyle: Boolean = false,
) {
    val elevation = if (classicStyle) 0.dp else MaterialTheme.ankiDimensions.studyScreenElevation
    val shape = if (classicStyle) RectangleShape else RoundedCornerShape(dimensionResource(R.dimen.answer_button_corner_radius))
    val border = if (classicStyle) BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)) else MaterialTheme.widgetBorder
    val baseMod = if (classicStyle) modifier.heightIn(min = 48.dp) else modifier.padding(vertical = 4.dp)
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        ElevatedButton(
            onClick = onClick,
            modifier = baseMod,
            enabled = enabled,
            shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = backgroundColor, contentColor = textColor),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = elevation, pressedElevation = elevation),
            border = border,
            contentPadding = PaddingValues(0.dp),
        ) {
            Text(text, textAlign = TextAlign.Center)
        }
    }
}

private fun Modifier.relativeHeight(percentage: Int): Modifier {
    if (percentage == 100) return this
    return layout { measurable, constraints ->
        val height =
            (measurable.minIntrinsicHeight(constraints.maxWidth) * percentage / 100)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
        val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

private fun Modifier.invisibleIf(invisible: Boolean): Modifier {
    if (!invisible) return this
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {}
    }
}
