// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import com.ichi2.anki.R
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.DrawerMode
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.widgetBorder
import com.ichi2.compose.ui.components.GroupedList
import kotlin.math.roundToInt
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

class DrawerSettingsFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AnkiDroidTheme {
                    var mode by remember { mutableStateOf(Prefs.drawerMode) }
                    var pct by remember { mutableIntStateOf(Prefs.drawerWidthPercent.coerceIn(DrawerMode.MIN_PCT, DrawerMode.MAX_PCT)) }
                    DrawerSettingsScreen(
                        mode = mode,
                        widthPercent = pct,
                        onModeChange = {
                            mode = it
                            Prefs.drawerMode = it
                        },
                        onWidthChange = {
                            pct = it.coerceIn(DrawerMode.MIN_PCT, DrawerMode.MAX_PCT)
                            Prefs.drawerWidthPercent = pct
                        },
                        onBack = { requireActivity().onBackPressedDispatcher.onBackPressed() },
                    )
                }
            }
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerSettingsScreen(
    mode: DrawerMode,
    widthPercent: Int,
    onModeChange: (DrawerMode) -> Unit,
    onWidthChange: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(CommonR.string.drawer_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painterResource(R.drawable.ic_baseline_arrow_back_24),
                            stringResource(AppCompatR.string.abc_action_bar_up_description),
                        )
                    }
                },
            )
        },
    ) { pad ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .consumeWindowInsets(pad)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DrawerPreview(mode, widthPercent)
            Text(stringResource(CommonR.string.drawer_style_title), style = MaterialTheme.typography.titleSmall, color = cs.primary)
            GroupedList(Modifier.selectableGroup()) {
                for (opt in DrawerMode.entries) {
                    val sel = opt == mode
                    val (titleRes, summaryRes) = opt.labels()
                    item(
                        modifier = Modifier.selectable(sel, role = Role.RadioButton) { onModeChange(opt) },
                        leadingContent = { ModeGlyph(opt, sel) },
                        trailingContent = { RadioButton(sel, onClick = null) },
                    ) {
                        Column {
                            Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(summaryRes), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
            }
            val enabled = mode != DrawerMode.FULL_PAGE
            val wTitle = stringResource(CommonR.string.drawer_width_title)
            val wVal = stringResource(CommonR.string.percentage, (if (enabled) widthPercent else 100).toString())
            val step = DrawerMode.STEP_PCT
            GroupedList {
                item {
                    CompositionLocalProvider(LocalContentColor provides cs.onSurface.copy(alpha = if (enabled) 1f else 0.38f)) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(wTitle, Modifier.weight(1f))
                                Text(wVal)
                            }
                            Slider(
                                value = widthPercent.toFloat(),
                                onValueChange = { onWidthChange((it / step).roundToInt() * step) },
                                modifier =
                                    Modifier.semantics {
                                        contentDescription = wTitle
                                        stateDescription = wVal
                                    },
                                valueRange = DrawerMode.MIN_PCT.toFloat()..DrawerMode.MAX_PCT.toFloat(),
                                steps = (DrawerMode.MAX_PCT - DrawerMode.MIN_PCT) / step - 1,
                                enabled = enabled,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerPreview(
    mode: DrawerMode,
    widthPercent: Int,
) {
    val animOn = LocalInspectionMode.current || Animations.areAnimationsEnabled(LocalContext.current)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var dragOn by remember { mutableStateOf(false) }
    var target by remember { mutableFloatStateOf(0.85f) }
    var drag by remember { mutableFloatStateOf(0.85f) }
    val anim by animateFloatAsState(target, label = "drawerPreview")
    val p = if (dragOn) drag else if (animOn) anim else target
    val frac = if (mode == DrawerMode.FULL_PAGE) 1f else widthPercent / 100f
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val wb = MaterialTheme.widgetBorder
    val border = if (wb != null) Modifier.border(wb, shape) else Modifier.border(1.dp, cs.outlineVariant, shape)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(CommonR.string.drawer_live_preview_title),
            Modifier.weight(1f),
            color = cs.primary,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(CommonR.string.percentage, (frac * 100).roundToInt().toString()),
            color = cs.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(144.dp)
            .clip(shape)
            .background(cs.surface)
            .then(border)
            .clickable {
                target = if (target > 0.5f) 0f else 1f
                drag = target
            },
    ) {
        val dPx = (with(LocalDensity.current) { maxWidth.toPx() } * frac).coerceAtLeast(1f)
        Canvas(
            Modifier.fillMaxSize().pointerInput(frac, rtl) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragOn = true
                        drag = p
                    },
                    onDragEnd = {
                        dragOn = false
                        target = if (drag >= 0.45f) 1f else 0f
                    },
                    onDragCancel = { dragOn = false },
                    onHorizontalDrag = { _, d -> drag = (drag + (if (rtl) -d else d) / dPx).coerceIn(0f, 1f) },
                )
            },
        ) {
            val (w, h) = size.width to size.height
            val dw = w * frac
            val pad = 9.dp.toPx()
            val cr = CornerRadius(7.dp.toPx())
            val sx = if (mode == DrawerMode.OVERLAY) 0f else dw * p * if (rtl) -1f else 1f
            drawRect(cs.surface, Offset(sx, 0f), size)
            drawRoundRect(cs.onSurface.copy(alpha = 0.25f), Offset(sx + pad, pad), Size(58.dp.toPx(), 9.dp.toPx()), cr)
            repeat(3) { i ->
                drawRoundRect(cs.surfaceContainerHigh, Offset(sx + pad, pad * 3 + i * 34.dp.toPx()), Size(w - pad * 2, 24.dp.toPx()), cr)
            }
            if (mode == DrawerMode.OVERLAY && p > 0f) drawRect(Color.Black.copy(alpha = 0.32f * p))
            val dx = if (rtl) w - dw * p else dw * (p - 1f)
            val dCr = if (mode == DrawerMode.OVERLAY) CornerRadius(14.dp.toPx()) else CornerRadius.Zero
            drawRoundRect(cs.surfaceDim, Offset(dx, 0f), Size(dw, h), dCr)
            if (mode == DrawerMode.OVERLAY) drawRect(cs.surfaceDim, Offset(if (rtl) dx + dw / 2f else dx, 0f), Size(dw / 2f, h))
            drawRoundRect(cs.primary.copy(alpha = 0.7f), Offset(dx + pad, pad), Size(44.dp.toPx(), 8.dp.toPx()), cr)
            val cw = (dw - pad * 2).coerceAtLeast(0f)
            drawRoundRect(cs.surfaceContainerLowest, Offset(dx + pad, pad * 2.5f), Size(cw, 54.dp.toPx()), cr)
            repeat(3) { i ->
                val c = if (i == 0) cs.secondaryContainer else cs.surfaceContainerHigh
                drawRoundRect(c, Offset(dx + pad * 1.5f, pad * 3 + i * 16.dp.toPx()), Size((cw - pad).coerceAtLeast(0f), 11.dp.toPx()), cr)
            }
            drawRoundRect(cs.surfaceContainerLowest, Offset(dx + pad, pad * 3.2f + 54.dp.toPx()), Size(cw, 36.dp.toPx()), cr)
        }
    }
    Text(stringResource(CommonR.string.drawer_live_preview_hint), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
}

@Composable
private fun ModeGlyph(
    mode: DrawerMode,
    sel: Boolean,
) {
    val c = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(6.dp)
    Canvas(Modifier.size(32.dp, 22.dp).clip(shape).border(1.5.dp, c, shape)) {
        when (mode) {
            DrawerMode.PUSH -> {
                val x = size.width * 0.55f
                drawRect(c.copy(alpha = 0.28f), size = Size(x, size.height))
                drawLine(c, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
            }
            DrawerMode.OVERLAY -> {
                drawRect(c.copy(alpha = 0.1f))
                drawRoundRect(c.copy(alpha = 0.36f), size = Size(size.width * 0.62f, size.height), cornerRadius = CornerRadius(4.dp.toPx()))
            }
            DrawerMode.FULL_PAGE -> drawRect(c.copy(alpha = 0.28f))
        }
    }
}

private fun DrawerMode.labels(): Pair<Int, Int> =
    when (this) {
        DrawerMode.PUSH -> CommonR.string.drawer_mode_push_title to CommonR.string.drawer_mode_push_summary
        DrawerMode.OVERLAY -> CommonR.string.drawer_mode_overlay_title to CommonR.string.drawer_mode_overlay_summary
        DrawerMode.FULL_PAGE -> CommonR.string.drawer_mode_full_page_title to CommonR.string.drawer_mode_full_page_summary
    }
