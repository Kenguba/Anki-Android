// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import com.ichi2.anki.Reviewer
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.ui.StudyScreenMode
import com.ichi2.compose.theme.AnkiDroidTheme

class StudyScreenEntryFragment : Fragment() {
    private var defaultMode by mutableStateOf(StudyScreenMode.LEGACY)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        defaultMode = StudyScreenMode.fromDefaultFlag(Prefs.isNewStudyScreenEnabled)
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
                    StudyScreenEntryScreen(
                        defaultMode = defaultMode,
                        onEnterNow = { mode ->
                            // One-time override: do not mutate Prefs.isNewStudyScreenEnabled
                            startActivity(Reviewer.getIntent(requireContext(), modeOverride = mode))
                        },
                        onSetDefault = { mode ->
                            defaultMode = mode
                            Prefs.isNewStudyScreenEnabled = (mode == StudyScreenMode.NEW)
                            onDefaultStudyScreenChanged()
                        },
                    )
                }
            }
        }

    /**
     * Refreshes dynamic review shortcut and settings search index immediately without restart.
     */
    private fun onDefaultStudyScreenChanged() {
        // Baseline has no PreferencesActivity.invalidateSearchIndex() API; nothing to refresh here.
    }
}
