// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

/**
 * Explicit study screen target for unified entry routing (Item 3, Plan A).
 */
enum class StudyScreenMode {
    LEGACY,
    NEW,
    ;

    companion object {
        const val EXTRA_STUDY_SCREEN_MODE_OVERRIDE = "studyScreenModeOverride"

        fun fromDefaultFlag(isNewStudyScreenEnabled: Boolean): StudyScreenMode =
            if (isNewStudyScreenEnabled) NEW else LEGACY

        /**
         * Resolves the effective study screen mode for a single launch.
         * When [modeOverride] is non-null, it takes precedence without altering the persisted default.
         */
        fun resolveEffectiveMode(
            defaultNewEnabled: Boolean,
            modeOverride: StudyScreenMode? = null,
        ): StudyScreenMode = modeOverride ?: fromDefaultFlag(defaultNewEnabled)
    }
}
