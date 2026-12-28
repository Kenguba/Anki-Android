// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2014 Timothy Rae <perceptualchaos2@gmail.com>

package com.ichi2.anki

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout as LL
import android.widget.TextView
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.AttrRes
import androidx.annotation.CallSuper
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.LayoutRes
import androidx.annotation.VisibleForTesting
import androidx.appcompat.graphics.drawable.DrawerArrowDrawable
import androidx.appcompat.widget.Toolbar
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.app.ActivityCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.viewbinding.ViewBinding
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.NoteEditorFragment.Companion.NoteEditorCaller
import com.ichi2.anki.common.android.R as CommonR
import com.ichi2.anki.common.android.animationEnabled
import com.ichi2.anki.common.destinations.BrowserDestination
import com.ichi2.anki.common.destinations.DeferredNavigation
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.StatisticsDestination
import com.ichi2.anki.common.destinations.navigate
import com.ichi2.anki.common.destinations.toIntent
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.storage.grantedStoragePermissions
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.drawer.SpringDrawerLayout
import com.ichi2.anki.drawer.TouchZonePage
import com.ichi2.anki.preferences.AccessibilitySettingsFragment
import com.ichi2.anki.preferences.ControlsSettingsFragment
import com.ichi2.anki.preferences.PreferencesActivity
import com.ichi2.anki.preferences.ReviewerOptionsFragment
import com.ichi2.anki.preferences.ReviewingSettingsFragment
import com.ichi2.anki.preferences.TouchZoneSettingsFragment
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.DrawerMode
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.themes.Themes
import timber.log.Timber

abstract class NavigationDrawerActivity(
    @LayoutRes contentLayoutId: Int? = null,
) : AnkiActivity(contentLayoutId) {
    /**
     * Navigation Drawer
     */
    open var fragmented = false
        protected set
    private var navButtonGoesBack = false

    // Navigation drawer list item entries
    lateinit var drawerLayout: SpringDrawerLayout
    private var navigationDrawerContainer: View? = null
    private val drawerRows = linkedMapOf<Int, View>()
    private var selectedNavItemId = -1; private var lastNavMs = 0L
    private var lastStartInset = 0
    private var experienceDrawerOpened = false
    private var restoreDrawerOpen = false
    private var savedDrawerScrollY = 0
    private var appliedDrawerMode: DrawerMode? = null
    lateinit var drawerToggle: DrawerToggle
        private set

    inner class DrawerToggle : SpringDrawerLayout.DrawerListener {
        private val arrow = DrawerArrowDrawable(supportActionBar?.themedContext ?: this@NavigationDrawerActivity)
        var isDrawerSlideAnimationEnabled = true
        var isDrawerIndicatorEnabled = true
            set(value) {
                if (field == value) return
                field = value
                syncIndicator()
            }

        fun syncState() {
            updateArrow(if (isDrawerOpen) 1f else 0f)
            if (isDrawerIndicatorEnabled) syncIndicator()
        }

        fun onOptionsItemSelected(item: MenuItem?): Boolean {
            if (item?.itemId != android.R.id.home || !isDrawerIndicatorEnabled) return false
            toggleDrawer()
            return true
        }

        override fun onDrawerSlide(
            drawerView: View,
            slideOffset: Float,
        ) {
            updateArrow(if (isDrawerSlideAnimationEnabled) slideOffset.coerceIn(0f, 1f) else 0f)
            if (!drawerLayout.isUpdatingVisuals) drawerLayout.applyProgress(slideOffset, notify = false)
        }

        override fun onDrawerClosed(drawerView: View) = setSettled(false)

        override fun onDrawerOpened(drawerView: View) = setSettled(true)

        override fun onDrawerActiveChanged(active: Boolean) {
            drawerBackCallback.isEnabled = active
        }

        private fun setSettled(open: Boolean) {
            val pos = if (open) 1f else 0f
            updateArrow(pos)
            if (!drawerLayout.isUpdatingVisuals) drawerLayout.applyProgress(pos, notify = false)
            if (isDrawerIndicatorEnabled) {
                supportActionBar?.setHomeActionContentDescription(if (open) CommonString.drawer_close else CommonString.drawer_open)
            }
            invalidateOptionsMenu()
            drawerBackCallback.isEnabled = open
        }

        private fun updateArrow(pos: Float) {
            when (pos) {
                1f -> arrow.setVerticalMirror(true)
                0f -> arrow.setVerticalMirror(false)
            }
            arrow.progress = pos
        }

        private fun syncIndicator() {
            val bar = supportActionBar ?: return
            bar.setHomeAsUpIndicator(if (isDrawerIndicatorEnabled) arrow else null)
            bar.setHomeActionContentDescription(
                when {
                    !isDrawerIndicatorEnabled -> 0
                    isDrawerOpen -> CommonString.drawer_close
                    else -> CommonString.drawer_open
                },
            )
        }
    }

    private val drawerBackCallback =
        object : OnBackPressedCallback(enabled = false) {
            private var peeking = false

            override fun handleOnBackStarted(backEvent: BackEventCompat) = peek(backEvent.progress)

            override fun handleOnBackProgressed(backEvent: BackEventCompat) = peek(backEvent.progress)

            override fun handleOnBackCancelled() {
                if (peeking) {
                    peeking = false
                    openDrawer()
                }
            }

            private fun peek(p: Float) {
                peeking = true
                drawerLayout.setBackPeekProgress(p)
            }

            override fun handleOnBackPressed() {
                peeking = false
                Timber.d("drawerBackCallback")
                closeDrawer()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let {
            restoreDrawerOpen = it.getBoolean(STATE_DRAWER_OPEN, false)
            savedDrawerScrollY = it.getInt(STATE_SCROLL_Y, 0)
            experienceDrawerOpened = it.getBoolean(STATE_EXPERIENCE, false)
            selectedNavItemId = it.getInt(STATE_SELECTED_NAV, -1)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val openNow = ::drawerLayout.isInitialized && isDrawerOpen
        outState.putBoolean(STATE_DRAWER_OPEN, openNow)
        outState.putInt(STATE_SCROLL_Y, drawerScroll()?.scrollY ?: savedDrawerScrollY)
        outState.putBoolean(STATE_EXPERIENCE, experienceDrawerOpened)
        outState.putInt(STATE_SELECTED_NAV, selectedNavItemId)
    }

    private fun inflateDrawerHost(): SpringDrawerLayout =
        LayoutInflater.from(this).inflate(navigationDrawerLayout, null, false) as SpringDrawerLayout

    override fun setViewBinding(binding: ViewBinding) {
        setContentView(inflateDrawerHost().apply { addView(binding.root, 0) })
    }

    override fun setContentView(
        @LayoutRes layoutResID: Int,
    ) {
        val host = inflateDrawerHost()
        host.addView(LayoutInflater.from(this).inflate(layoutResID, host, false) as CoordinatorLayout, 0)
        setContentView(host)
    }

    @get:LayoutRes
    private val navigationDrawerLayout: Int
        get() = if (fitsSystemWindows()) R.layout.activity_navigation_drawer else R.layout.activity_navigation_drawer_fullscreen

    /** Whether android:fitsSystemWindows="true" should be applied to the navigation drawer  */
    protected open fun fitsSystemWindows(): Boolean = true

    fun navDrawerIsReady(): Boolean = navigationDrawerContainer != null

    private fun drawerViewportPx(): Int =
        drawerLayout.width.takeIf { ::drawerLayout.isInitialized && it > 0 } ?: resources.displayMetrics.widthPixels

    protected open fun resolveDrawerBaseWidthPx(): Int {
        val vp = drawerViewportPx()
        // jpdict model: drawer width is the viewport width multiplied by the
        // current mode's own ratio (0-100); there is no dp clamping
        return vp * Prefs.drawerRatio(Prefs.drawerMode) / 100
    }

    // Navigation drawer initialisation
    @Suppress("DEPRECATION", "API35 properly handle edge-to-edge")
    protected fun initNavigationDrawer(mainView: View = findViewById(android.R.id.content)) {
        // Create inherited navigation drawer layout here so that it can be used by parent class
        drawerLayout = mainView.findViewById(R.id.drawer_layout)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes =
                window.attributes.apply {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
        }
        drawerLayout.fitsSystemWindows = false
        // 抽屉宿主须从 y=0 连片伸进状态栏：清掉祖先链被系统加的顶部 padding 并重派 insets
        var ancestor: View? = drawerLayout
        while (ancestor != null) {
            ancestor.fitsSystemWindows = false; if (ancestor.paddingTop > 0) ancestor.updatePadding(top = 0)
            ancestor = ancestor.parent as? View
        }
        ViewCompat.requestApplyInsets(drawerLayout)
        navigationDrawerContainer =
            drawerLayout.findViewById<View>(R.id.navdrawer_items_container).apply {
                drawerLayout.bindDrawer(this, { Prefs.drawerMode }) { applyDrawerConfig(this) }
                val night = Themes.isNightTheme
                val eink = Themes.currentTheme == DayTheme.EINK || Themes.currentTheme == NightTheme.EINK
                drawerLayout.configureTheme(
                    themeColor(MaterialR.attr.colorSurfaceDim, 0),
                    themeColor(android.R.attr.colorBackground, Color.WHITE),
                    themeColor(androidx.appcompat.R.attr.colorPrimary, Color.TRANSPARENT),
                    themeColor(CommonR.attr.widgetStrokeColor, if (night) Color.WHITE else Color.BLACK),
                    night,
                    eink,
                )
                bindDrawerRows(this)
                setupDrawerInsets(this)
                applyDrawerConfig(this)
            }
        val toolbar: Toolbar? = mainView.findViewById(R.id.toolbar)
        if (toolbar != null) {
            com.ichi2.anki.ui.topbar.MyTopAppBarView.applyShareStyle(toolbar, keepBg = true)
            setSupportActionBar(toolbar)
            // enable ActionBar app icon to behave as action to toggle nav drawer
            supportActionBar!!.setDisplayHomeAsUpEnabled(true)
            supportActionBar!!.setHomeButtonEnabled(true)

            // Decide which action to take when the navigation button is tapped.
            toolbar.setNavigationOnClickListener { onNavigationPressed() }
        }
        setupBackPressedCallbacks()
        drawerToggle = DrawerToggle()
        drawerLayout.animationEnabled = animationEnabled()
        drawerToggle.isDrawerSlideAnimationEnabled = animationEnabled()
        drawerLayout.drawerListener = drawerToggle

        enablePostShortcut(this)
    }

    private fun bindDrawerRows(container: View) {
        drawerRows.clear()
        bindRow(container, R.id.nav_decks, R.id.nav_decks, R.drawable.ic_list_black, TR.actionsDecks(), true)
        val browserLabel = getString(CommonString.card_browser)
        bindRow(container, R.id.drawer_item_browser, R.id.nav_browser, R.drawable.ic_flashcard_black, browserLabel, true)
        bindRow(container, R.id.drawer_item_stats, R.id.nav_stats, R.drawable.ic_bar_chart_black, TR.statisticsTitle(), true)
        bindRow(
            container,
            R.id.nav_drawer_settings,
            R.id.nav_drawer_settings,
            R.drawable.ic_tune_white,
            getString(CommonR.string.drawer_settings_title),
            false,
        )
        bindRow(container, R.id.nav_touch_zone_settings, R.id.nav_touch_zone_settings, R.drawable.ic_touch, getString(R.string.tz_entry), false)
        container.findViewById<LL>(R.id.navdrawer_bottom_bar)?.apply {
            val a = this@NavigationDrawerActivity; val d = a.resources.displayMetrics.density; val h = (S.HT_44 * d).toInt(); val sp = (S.SP_8 * d).toInt(); val tx2 = S.clTx2(a)
            fun bg() = android.graphics.drawable.GradientDrawable().apply { cornerRadius = S.RD_FULL * d; setColor(S.clCard2(a)); setStroke(S.bd05Px(a), S.clLn(a)) }
            addView(ImageView(a).apply { id = R.id.nav_settings; contentDescription = getString(CommonString.settings); scaleType = ImageView.ScaleType.CENTER; setImageResource(R.drawable.ic_settings_black); setColorFilter(S.clTx(a)); background = bg(); setOnClickListener { openSettings() } }, LL.LayoutParams(h, h))
            addView(TextView(a).apply { text = "${TR.actionsSearch()} ${getString(CommonString.settings)}"; textSize = 14f; gravity = 16; setTextColor(tx2); setPadding(sp * 2, 0, sp * 2, 0); background = bg(); com.ichi2.anki.ui.topbar.MyTopAppBarView.applySearchBar(this, text, tx2); setOnClickListener { startActivity(with(DeferredNavigation){PreferencesDestination.Root.toIntent()}.putExtra("open_search", true)) } }, LL.LayoutParams(0, h, 1f).apply { marginStart = sp })
        }
        bindRow(container, R.id.nav_study_screen, R.id.nav_study_screen, R.drawable.ic_cards_star, getString(CommonString.pref_cat_reviewer), false)
        bindRow(container, R.id.nav_controls_settings, R.id.nav_controls_settings, R.drawable.ic_touch, getString(CommonString.pref_cat_controls), false)
        bindRow(container, R.id.nav_accessibility_settings, R.id.nav_accessibility_settings, R.drawable.ic_accessibility_24, getString(CommonString.accessibility), false)
        bindRow(container, R.id.nav_reviewing_settings, R.id.nav_reviewing_settings, R.drawable.ic_flashcard_black, getString(CommonString.pref_cat_reviewing), false)
    }

    private fun bindRow(
        container: View,
        viewId: Int,
        itemId: Int,
        @DrawableRes iconRes: Int,
        label: CharSequence,
        checkable: Boolean,
    ) {
        val row = container.findViewById<View>(viewId) ?: return
        row.findViewById<ImageView>(R.id.drawer_row_icon).setImageResource(iconRes)
        row.findViewById<TextView>(R.id.drawer_row_label).text = label
        row.setOnClickListener { onDrawerItemClicked(itemId) }
        if (checkable) {
            ViewCompat.setAccessibilityDelegate(
                row,
                object : AccessibilityDelegateCompat() {
                    override fun onInitializeAccessibilityNodeInfo(
                        host: View,
                        info: AccessibilityNodeInfoCompat,
                    ) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.isCheckable = true
                        info.setChecked(
                            if (host.isSelected) {
                                AccessibilityNodeInfoCompat.CHECKED_STATE_TRUE
                            } else {
                                AccessibilityNodeInfoCompat.CHECKED_STATE_FALSE
                            },
                        )
                    }
                },
            )
        }
        drawerRows[itemId] = row
    }

    /** Edge to edge: extend drawer surface under system bars while keeping cards inside safe insets. */
    private fun setupDrawerInsets(container: View) {
        val content = container.findViewById<View>(R.id.navdrawer_content)
        val cardMargin = resources.getDimensionPixelSize(R.dimen.nav_drawer_card_margin)
        ViewCompat.setOnApplyWindowInsetsListener(container) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val isRtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
            val startInset = if (isRtl) bars.right else bars.left
            val l = cardMargin + if (isRtl) 0 else startInset; val r = cardMargin + if (isRtl) startInset else 0; val b = maxOf(bars.bottom, insets.getInsets(WindowInsetsCompat.Type.tappableElement() or WindowInsetsCompat.Type.mandatorySystemGestures()).bottom); content.updatePadding(l, bars.top, r, cardMargin); container.findViewById<View>(R.id.navdrawer_bottom_bar)?.updatePadding(l, (S.SP_8 * resources.displayMetrics.density).toInt(), r, cardMargin + b); lastStartInset = startInset; applyDrawerConfig(view)
            insets
        }
        ViewCompat.requestApplyInsets(container)
    }

    @ColorInt
    private fun themeColor(
        @AttrRes attr: Int,
        @ColorInt fallback: Int,
    ): Int = MaterialColors.getColor(this, attr, fallback)

    private fun applyDrawerConfig(container: View) {
        if (!::drawerLayout.isInitialized) return
        val mode = Prefs.drawerMode
        val targetW = (resolveDrawerBaseWidthPx() + lastStartInset).coerceAtMost(drawerViewportPx())
        if (container.layoutParams.width != targetW) container.updateLayoutParams { width = targetW }
        if (appliedDrawerMode != mode) {
            appliedDrawerMode = mode
            if (mode == DrawerMode.OVERLAY) {
                container.setBackgroundResource(R.drawable.bg_nav_drawer_surface)
            } else {
                container.setBackgroundColor(themeColor(android.R.attr.colorBackground, Color.WHITE))
            }
        }
        val cfg = Prefs.drawerConfig(mode)
        drawerLayout.configureDrawer(targetW, cfg.ratio, cfg.overlayScale, cfg.overlayMask)
        val tz = Prefs.touchZoneStorage
        val page = when (this) {
            is DeckPicker -> TouchZonePage.DECK_PICKER
            is CardBrowser -> TouchZonePage.CARD_BROWSER
            else -> null
        }
        drawerLayout.configureTouchZone(tz.effectivePercent(page), tz.edgeSensitivity, tz.edgeDamping, tz.edgeStiffness)
    }

    /**
     * A method which allows control of the ordering of adding the [OnBackPressedCallback]
     * for the drawer.
     *
     * Typically, call super after initialization code, so the drawer takes priority
     */
    @CallSuper
    protected open fun setupBackPressedCallbacks() {
        onBackPressedDispatcher.addCallback(this, drawerBackCallback)
    }

    /**
     * Sets selected navigation drawer item
     */
    protected fun selectNavigationItem(itemId: Int) {
        if (itemId == -1) {
            selectedNavItemId = -1
            drawerRows.values.forEach { it.isSelected = false }
        } else if (drawerRows.containsKey(itemId)) {
            selectedNavItemId = itemId
            drawerRows.forEach { (id, row) -> row.isSelected = id == itemId }
        } else {
            Timber.e("Could not find item %d", itemId)
        }
    }

    override fun setTitle(title: CharSequence) {
        if (supportActionBar != null) {
            supportActionBar!!.title = title
        }
        super.setTitle(title)
    }

    /**
     * When using the ActionBarDrawerToggle, you must call it during
     * onPostCreate() and onConfigurationChanged()...
     */
    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        navigationDrawerContainer?.let(::applyDrawerConfig)
        if (!::drawerToggle.isInitialized || !::drawerLayout.isInitialized) return
        if (restoreDrawerOpen) {
            restoreDrawerOpen = false
            if (drawerToggle.isDrawerIndicatorEnabled) {
                val y = savedDrawerScrollY
                drawerLayout.openDrawer(false)
                drawerScroll()?.let { s ->
                    s.scrollTo(0, y)
                    s.post { if (!isFinishing && !isDestroyed) s.scrollTo(0, y) }
                }
            }
        }
        if (selectedNavItemId != -1 && drawerRows.containsKey(selectedNavItemId)) selectNavigationItem(selectedNavItemId)
        drawerToggle.syncState()
        drawerBackCallback.isEnabled = isDrawerOpen
        if (savedInstanceState == null && !experienceDrawerOpened && intent.getBooleanExtra(EXTRA_EXPERIENCE_DRAWER, false)) {
            experienceDrawerOpened = true
            if (drawerToggle.isDrawerIndicatorEnabled) drawerLayout.post { if (!isFinishing && !isDestroyed) openDrawer() }
        }
    }

    override fun onResume() {
        super.onResume()
        navigationDrawerContainer?.let(::applyDrawerConfig)
        if (!::drawerToggle.isInitialized || !::drawerLayout.isInitialized) return
        if (!drawerToggle.isDrawerIndicatorEnabled && isDrawerOpen) drawerLayout.closeDrawer(false)
        drawerBackCallback.isEnabled = isDrawerOpen
    }

    override fun onDestroy() {
        if (::drawerLayout.isInitialized) drawerLayout.motion.stop()
        super.onDestroy()
    }

    private fun drawerScroll(): View? = navigationDrawerContainer?.findViewById(R.id.navdrawer_scroll)

    private val preferences: SharedPreferences
        get() = this@NavigationDrawerActivity.sharedPrefs()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::drawerToggle.isInitialized) drawerToggle.syncState()
        navigationDrawerContainer?.let(::applyDrawerConfig)
    }

    /**
     * This function locks the navigation drawer closed in regards to swipes,
     * but continues to allowed it to be opened via it's indicator button. This
     * function in a noop if the drawer hasn't been initialized.
     */
    protected fun disableDrawerSwipe() {
        if (::drawerLayout.isInitialized) drawerLayout.swipeEnabled = false
    }

    protected fun enableDrawerSwipe() {
        if (::drawerLayout.isInitialized) drawerLayout.swipeEnabled = true
    }

    private val preferencesLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val preferences = preferences
            Timber.i(
                "Handling Activity Result: %d. Result: %d",
                REQUEST_PREFERENCES_UPDATE,
                result.resultCode,
            )

            // We trigger a notifications channel set-up since the user may have changed the locale set
            // from within the app, which should cause the notification channel names to be reloaded to
            // match the new locale
            setupNotificationChannels(applicationContext)
            // Restart the activity on preference change
            // collection path hasn't been changed so just restart the current activity
            ActivityCompat.recreate(this)
        }

    /**
     * Called, when navigation button of the action bar is pressed.
     * Design pattern: template method. Subclasses can override this to define their own behaviour.
     */
    open fun onNavigationPressed() {
        if (navButtonGoesBack) {
            finish()
        } else {
            openDrawer()
        }
    }

    private fun onDrawerItemClicked(itemId: Int) {
        // Don't do anything if user selects already selected position
        if (itemId == selectedNavItemId) { closeDrawer(); return }
        val now = android.os.SystemClock.elapsedRealtime(); if (now - lastNavMs < 600L) return; lastNavMs = now

        // Return to origin: the drawer is the first layer, so entering a page
        // must not close it. Navigate immediately; this activity only stops,
        // so the drawer is still open and unchanged when the user returns.
        when (itemId) {
            R.id.nav_decks -> {
                val deckPicker = Intent(this@NavigationDrawerActivity, DeckPicker::class.java)
                // opening DeckPicker should use the instance on the back stack & clear back history
                deckPicker.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                startActivity(deckPicker)
            }

            R.id.nav_browser -> {
                openCardBrowser()
            }

            R.id.nav_stats -> {
                openStatistics()
            }

            R.id.nav_drawer_settings -> {
                openDrawerSettings()
            }

            R.id.nav_touch_zone_settings -> {
                startActivity(SingleFragmentActivity.getIntent(this, TouchZoneSettingsFragment::class))
            }

            R.id.nav_study_screen -> startActivity(PreferencesActivity.getIntent(this, ReviewerOptionsFragment::class))
            R.id.nav_controls_settings -> startActivity(PreferencesActivity.getIntent(this, ControlsSettingsFragment::class))
            R.id.nav_accessibility_settings -> startActivity(PreferencesActivity.getIntent(this, AccessibilitySettingsFragment::class))
            R.id.nav_reviewing_settings -> startActivity(PreferencesActivity.getIntent(this, ReviewingSettingsFragment::class))
        }
    }

    protected fun openCardBrowser() {
        navigate(BrowserDestination.Open)
    }

    /**
     * Opens the Statistics Screen.
     */
    protected fun openStatistics() {
        Timber.i("launching statistics")
        navigate(StatisticsDestination)
    }

    /**
     * Opens AnkiDroid's Settings Screen.
     */
    protected fun openSettings() {
        preferencesLauncher.navigate(PreferencesDestination.Root)
    }

    /**
     * Opens the drawer opening-style settings screen directly.
     */
    protected fun openDrawerSettings() {
        navigate(PreferencesDestination.DrawerSettings)
    }

    /**
     * Hides the navigation drawer indicator (hamburger icon) and any back arrows
     * from the toolbar. Used when bottom navigation is active.
     */
    protected fun disableDrawerIndicator() {
        drawerToggle.isDrawerIndicatorEnabled = false
        supportActionBar?.setDisplayHomeAsUpEnabled(false)
        navButtonGoesBack = false
    }

    protected fun showBackIcon() {
        drawerToggle.isDrawerIndicatorEnabled = false
        if (supportActionBar != null) {
            supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        }
        navButtonGoesBack = true
    }

    protected fun restoreDrawerIcon() {
        drawerToggle.isDrawerIndicatorEnabled = true
        navButtonGoesBack = false
    }

    @VisibleForTesting
    open val isDrawerOpen: Boolean
        get() = drawerLayout.isDrawerOpen

    @Suppress("unused")
    fun toggleDrawer() = if (isDrawerOpen) closeDrawer() else openDrawer()

    private fun openDrawer() = drawerLayout.openDrawer(animationEnabled())

    private fun closeDrawer() = drawerLayout.closeDrawer(animationEnabled())

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (!isDrawerOpen) {
            return super.onKeyDown(keyCode, event)
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            closeDrawer()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        private const val STATE_DRAWER_OPEN = "drawerOpen"
        private const val STATE_SCROLL_Y = "drawerScrollY"
        private const val STATE_EXPERIENCE = "expDrawer"
        private const val STATE_SELECTED_NAV = "selectedNavId"

        /** Intent extra: open the drawer as soon as the activity is ready (drawer-settings "try it" flow). */
        const val EXTRA_EXPERIENCE_DRAWER = "asia.jpedu.anki.EXPERIENCE_DRAWER"

        // Intent request codes
        const val REQUEST_PREFERENCES_UPDATE = 100

        const val EXTRA_STARTED_WITH_SHORTCUT = "asia.jpedu.anki.StartedWithShortcut"

        // The main reason to use dynamic shortcut is that it ensures that they are only available when permission is granted to access the collection.
        // Even if we were going to ensure that all shortcut can deal nicely with missing permission, we probably would still need to use dynamic shortcuts because:
        // * this ensure we don't offer shortcut until we have permission to access the collection
        // * to use static shortcut, the package name must be given in res/shortcuts.xml. See https://developer.android.com/develop/ui/views/launch/shortcuts/creating-shortcuts#static
        // * AnkiDroid package name is not constant. For example in debug variant, it is com.ichi2.anki.debug
        // * having variables in shortcuts used to be doable with https://plugins.gradle.org/plugin/de.timfreiheit.resourceplaceholders, however
        // * after manually testing it, and looking at open issue https://github.com/timfreiheit/ResourcePlaceholdersPlugin/issues/13 , it seems this was broken with recent version of gradle
        fun enablePostShortcut(context: Context) {
            if (runCatching { grantedStoragePermissions(context, showToast = false) }.getOrNull() != true) {
                Timber.w("No storage access, not enabling shortcuts")
                return
            }
            // Review Cards Shortcut
            val intentReviewCards =
                com.ichi2.anki.ui.windows.reviewer.ReviewerFragment.getIntent(context).apply {
                    action = Intent.ACTION_VIEW
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_STARTED_WITH_SHORTCUT, true)
                }
            val deckPickerIntent =
                Intent(context, IntentHandler::class.java).apply {
                    action = Intent.ACTION_VIEW
                }
            val reviewCardsShortcut =
                ShortcutInfoCompat
                    .Builder(context, "reviewCardsShortcutId")
                    .setShortLabel(context.getString(CommonString.studyoptions_start))
                    .setLongLabel(context.getString(CommonString.studyoptions_start))
                    .setIcon(IconCompat.createWithResource(context, R.drawable.review_shortcut))
                    .setIntents(arrayOf(deckPickerIntent, intentReviewCards))
                    .build()

            // Add Shortcut
            val intentAddNote = Intent(context, IntentHandler2::class.java)
            intentAddNote.action = Intent.ACTION_VIEW
            intentAddNote.flags = Intent.FLAG_ACTIVITY_CLEAR_TASK
            intentAddNote.putExtra(NoteEditorFragment.EXTRA_CALLER, NoteEditorCaller.DECKPICKER.value)
            val noteEditorShortcut =
                ShortcutInfoCompat
                    .Builder(context, "noteEditorShortcutId")
                    .setShortLabel(context.getString(CommonString.menu_add))
                    .setLongLabel(context.getString(CommonString.menu_add))
                    .setIcon(IconCompat.createWithResource(context, R.drawable.add_shortcut))
                    .setIntent(intentAddNote)
                    .build()

            // CardBrowser Shortcut
            val intentCardBrowser = with(DeferredNavigation) { BrowserDestination.Open.toIntent() }
            intentCardBrowser.action = Intent.ACTION_VIEW
            intentCardBrowser.flags = Intent.FLAG_ACTIVITY_CLEAR_TASK
            val cardBrowserShortcut =
                ShortcutInfoCompat
                    .Builder(context, "cardBrowserShortcutId")
                    .setShortLabel(context.getString(CommonString.card_browser))
                    .setLongLabel(context.getString(CommonString.card_browser))
                    .setIcon(IconCompat.createWithResource(context, R.drawable.browse_shortcut))
                    .setIntent(intentCardBrowser)
                    .build()
            ShortcutManagerCompat.addDynamicShortcuts(
                context,
                listOf(
                    reviewCardsShortcut,
                    noteEditorShortcut,
                    cardBrowserShortcut,
                ),
            )
        }
    }
}

fun Fragment.requireNavigationDrawerActivity() = (requireActivity() as NavigationDrawerActivity)
