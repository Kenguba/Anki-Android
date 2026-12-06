// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import com.ichi2.anki.preferences.sharedPrefs
import com.ichi2.anki.ui.NavDrawerMode
import com.ichi2.anki.ui.compose.theme.AnkiDroidTheme

class DrawerSettingsFragment : Fragment() {
    private var mode by mutableStateOf(NavDrawerMode.DEFAULT_MODE)
    private var widthPercent by mutableIntStateOf(NavDrawerMode.DEFAULT_WIDTH_PERCENT)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = requireContext().sharedPrefs()
        mode = NavDrawerMode.fromPrefValue(prefs.getString(NavDrawerMode.PREF_KEY_MODE, null))
        widthPercent =
            NavDrawerMode.clampWidthPercent(
                prefs.getInt(NavDrawerMode.PREF_KEY_WIDTH_PERCENT, NavDrawerMode.DEFAULT_WIDTH_PERCENT),
            )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AnkiDroidTheme {
                    DrawerSettingsScreen(
                        mode = mode,
                        widthPercent = widthPercent,
                        onModeChange = { next ->
                            mode = next
                            requireContext().sharedPrefs().edit {
                                putString(NavDrawerMode.PREF_KEY_MODE, next.prefValue)
                            }
                        },
                        onWidthPercentChange = { next ->
                            val clamped = NavDrawerMode.clampWidthPercent(next)
                            widthPercent = clamped
                            requireContext().sharedPrefs().edit {
                                putInt(NavDrawerMode.PREF_KEY_WIDTH_PERCENT, clamped)
                            }
                        },
                    )
                }
            }
        }
}
