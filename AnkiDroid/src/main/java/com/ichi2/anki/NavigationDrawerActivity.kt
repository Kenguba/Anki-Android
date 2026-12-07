// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2014 Timothy Rae <perceptualchaos2@gmail.com>

package com.ichi2.anki

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.CallSuper
import androidx.annotation.DrawableRes
import androidx.annotation.LayoutRes
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.widget.Toolbar
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.app.ActivityCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.drawerlayout.widget.ClosableDrawerLayout
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import androidx.viewbinding.ViewBinding
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.NoteEditorFragment.Companion.NoteEditorCaller
import com.ichi2.anki.common.android.animationEnabled
import com.ichi2.anki.common.destinations.BrowserDestination
import com.ichi2.anki.common.destinations.DeferredNavigation
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.StatisticsDestination
import com.ichi2.anki.common.destinations.navigate
import com.ichi2.anki.common.destinations.toIntent
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.storage.grantedStoragePermissions
import com.ichi2.anki.common.utils.android.HandlerUtils
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.dialogs.help.HelpDialog
import com.ichi2.anki.drawer.DrawerMotionController
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.DrawerMode
import com.ichi2.anki.utils.ext.showDialogFragment
import com.ichi2.anki.workarounds.FullDraggableContainerFix
import timber.log.Timber
import com.google.android.material.R as MaterialR
import com.ichi2.anki.common.android.R as CommonR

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
    lateinit var drawerLayout: DrawerLayout
    private var navigationDrawerContainer: View? = null
    private val drawerRows = linkedMapOf<Int, View>()
    private var selectedNavItemId = -1
    private var lastStartInset = 0
    private var experienceDrawerOpened = false
    private val drawerGeometry = DrawerMotionController.Geometry()
    private var contentCornerRadiusPx = 0f
    private val contentOutlineProvider =
        object : ViewOutlineProvider() {
            override fun getOutline(
                view: View,
                outline: Outline,
            ) {
                outline.setRoundRect(0, 0, view.width, view.height, contentCornerRadiusPx)
            }
        }
    private var appliedDrawerMode: DrawerMode? = null
    lateinit var drawerToggle: ActionBarDrawerToggle
        private set

    /**
     * runnable that will be executed after the drawer has been closed.
     */
    private var pendingRunnable: Runnable? = null
    private var pendingHandler: Handler? = null

    private val drawerBackCallback =
        object : OnBackPressedCallback(enabled = false) {
            override fun handleOnBackPressed() {
                Timber.d("drawerBackCallback")
                closeDrawer()
            }
        }

    override fun setViewBinding(binding: ViewBinding) {
        val preferences = baseContext.sharedPrefs()

        // Using ClosableDrawerLayout as a parent view.
        val closableDrawerLayout =
            LayoutInflater.from(this).inflate(
                navigationDrawerLayout,
                null,
                false,
            ) as ClosableDrawerLayout

        val coordinatorLayout = binding.root
        if (preferences.getBoolean(PREF_FULL_SCREEN_NAVIGATION_DRAWER, false)) {
            // If full screen navigation drawer is needed, then add FullDraggableContainer as a child view of closableDrawerLayout.
            // Then add coordinatorLayout as a child view of fullDraggableContainer.
            val fullDraggableContainer = FullDraggableContainerFix(this)
            fullDraggableContainer.addView(coordinatorLayout)
            closableDrawerLayout.addView(fullDraggableContainer, 0)
        } else {
            // If full screen navigation drawer is not needed, then directly add coordinatorLayout as the child view.
            closableDrawerLayout.addView(coordinatorLayout, 0)
        }
        setContentView(closableDrawerLayout)
    }

    override fun setContentView(
        @LayoutRes layoutResID: Int,
    ) {
        val preferences = baseContext.sharedPrefs()

        // Using ClosableDrawerLayout as a parent view.
        val closableDrawerLayout =
            LayoutInflater.from(this).inflate(
                navigationDrawerLayout,
                null,
                false,
            ) as ClosableDrawerLayout
        // Get CoordinatorLayout using resource ID
        val coordinatorLayout =
            LayoutInflater
                .from(this)
                .inflate(layoutResID, closableDrawerLayout, false) as CoordinatorLayout
        if (preferences.getBoolean(PREF_FULL_SCREEN_NAVIGATION_DRAWER, false)) {
            // If full screen navigation drawer is needed, then add FullDraggableContainer as a child view of closableDrawerLayout.
            // Then add coordinatorLayout as a child view of fullDraggableContainer.
            val fullDraggableContainer = FullDraggableContainerFix(this)
            fullDraggableContainer.addView(coordinatorLayout)
            closableDrawerLayout.addView(fullDraggableContainer, 0)
        } else {
            // If full screen navigation drawer is not needed, then directly add coordinatorLayout as the child view.
            closableDrawerLayout.addView(coordinatorLayout, 0)
        }
        setContentView(closableDrawerLayout)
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
        // Force transparent status bar with primary dark color underlaid so that the drawer displays under status bar
        window.statusBarColor = getColor(CommonR.color.transparent)
        drawerLayout.setStatusBarBackgroundColor(
            MaterialColors.getColor(
                this,
                CommonR.attr.appBarColor,
                0,
            ),
        )
        // Setup toolbar and hamburger
        navigationDrawerContainer =
            drawerLayout.findViewById<View>(R.id.navdrawer_items_container).apply {
                bindDrawerRows(this)
                setupDrawerInsets(this)
                applyDrawerConfig(this)
            }
        val toolbar: Toolbar? = mainView.findViewById(R.id.toolbar)
        if (toolbar != null) {
            setSupportActionBar(toolbar)
            // enable ActionBar app icon to behave as action to toggle nav drawer
            supportActionBar!!.setDisplayHomeAsUpEnabled(true)
            supportActionBar!!.setHomeButtonEnabled(true)

            // Decide which action to take when the navigation button is tapped.
            toolbar.setNavigationOnClickListener { onNavigationPressed() }
        }
        setupBackPressedCallbacks()
        // ActionBarDrawerToggle ties together the the proper interactions
        // between the sliding drawer and the action bar app icon
        drawerToggle =
            object : ActionBarDrawerToggle(
                this,
                drawerLayout,
                CommonString.drawer_open,
                CommonString.drawer_close,
            ) {
                override fun onDrawerSlide(
                    drawerView: View,
                    slideOffset: Float,
                ) {
                    super.onDrawerSlide(drawerView, slideOffset)
                    syncContentShift(slideOffset)
                }

                override fun onDrawerClosed(drawerView: View) {
                    super.onDrawerClosed(drawerView)
                    syncContentShift(0f)
                    invalidateOptionsMenu()
                    drawerBackCallback.isEnabled = false
                    // If animations are disabled, this is executed before onNavigationItemSelected is called
                    // PERF: May be able to reduce this delay
                    pendingHandler?.removeCallbacksAndMessages(null)
                    pendingHandler =
                        HandlerUtils.postDelayedOnNewHandler({
                            pendingHandler = null
                            val action = pendingRunnable ?: return@postDelayedOnNewHandler
                            pendingRunnable = null
                            if (!isFinishing && !isDestroyed && !supportFragmentManager.isStateSaved) action.run()
                        }, 100)
                }

                override fun onDrawerOpened(drawerView: View) {
                    super.onDrawerOpened(drawerView)
                    syncContentShift(1f)
                    invalidateOptionsMenu()
                    drawerBackCallback.isEnabled = true
                }
            }
        if (drawerLayout is ClosableDrawerLayout) {
            (drawerLayout as ClosableDrawerLayout).setAnimationEnabled(animationEnabled())
        } else {
            Timber.w("Unexpected Drawer layout - could not modify navigation animation")
        }
        drawerToggle.isDrawerSlideAnimationEnabled = animationEnabled()
        drawerLayout.addDrawerListener(drawerToggle)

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
        bindRow(container, R.id.nav_settings, R.id.nav_settings, R.drawable.ic_settings_black, getString(CommonString.settings), false)
        bindRow(container, R.id.nav_help, R.id.nav_help, R.drawable.ic_help_black, getString(CommonString.help), false)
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
        if (fitsSystemWindows()) return
        val content = container.findViewById<View>(R.id.navdrawer_content)
        val cardMargin = resources.getDimensionPixelSize(R.dimen.nav_drawer_card_margin)
        ViewCompat.setOnApplyWindowInsetsListener(container) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val isRtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
            val startInset = if (isRtl) bars.right else bars.left
            content.updatePadding(
                left = cardMargin + if (isRtl) 0 else startInset,
                top = bars.top,
                right = cardMargin + if (isRtl) startInset else 0,
                bottom = cardMargin + bars.bottom,
            )
            lastStartInset = startInset
            applyDrawerConfig(view)
            insets
        }
    }

    private fun applyDrawerConfig(container: View) {
        if (!::drawerLayout.isInitialized) return
        val mode = Prefs.drawerMode
        val vp = drawerViewportPx()
        val targetW = if (mode == DrawerMode.FULL_PAGE) vp else (resolveDrawerBaseWidthPx() + lastStartInset).coerceAtMost(vp)
        if (container.layoutParams.width != targetW) container.updateLayoutParams { width = targetW }
        if (appliedDrawerMode != mode) {
            appliedDrawerMode = mode
            if (mode == DrawerMode.OVERLAY) {
                container.setBackgroundResource(R.drawable.bg_nav_drawer_surface)
                drawerLayout.drawerElevation = 18.dp.toPx(this).toFloat()
                drawerLayout.setScrimColor(DEFAULT_SCRIM)
            } else {
                container.setBackgroundColor(MaterialColors.getColor(this, MaterialR.attr.colorSurfaceDim, 0))
                drawerLayout.drawerElevation = 0f
                drawerLayout.setScrimColor(Color.TRANSPARENT)
            }
        }
        syncContentShift(if (isDrawerOpen) 1f else 0f)
    }

    /**
     * Applies jpdict's drawer Geometry to the content view on every slide:
     * content shift and scale for all modes, plus the PUSH depth treatment
     * (content corner radius and elevation) and the PUSH menu parallax on the
     * drawer's inner content. DrawerLayout still owns the drawer view's own
     * motion, so the spring/fling feel is not jpdict's; only the geometry is.
     */
    private fun syncContentShift(offset: Float) {
        val content = drawerLayout.getChildAt(0) ?: return
        val drawer = navigationDrawerContainer ?: return
        val mode = Prefs.drawerMode
        val w = drawer.width.takeIf { it > 0 } ?: drawer.layoutParams.width.coerceAtLeast(0)
        drawerGeometry.update(mode, offset, 1f, w.toFloat(), resources.displayMetrics.density)
        val rtl = drawerLayout.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val sign = if (rtl) -1f else 1f
        content.translationX = drawerGeometry.pageX * sign
        content.pivotX = if (rtl) 0f else content.width.toFloat()
        content.pivotY = content.height / 2f
        content.scaleX = drawerGeometry.pageScale
        content.scaleY = drawerGeometry.pageScale
        val fraction = drawerGeometry.fraction
        content.elevation = if (mode == DrawerMode.PUSH) 16.dp.toPx(this) * fraction else 0f
        val radius = if (mode == DrawerMode.PUSH) 18.dp.toPx(this) * fraction else 0f
        if (content.outlineProvider !== contentOutlineProvider || radius != contentCornerRadiusPx) {
            contentCornerRadiusPx = radius
            content.outlineProvider = contentOutlineProvider
            content.clipToOutline = radius > 0f
            content.invalidateOutline()
        }
        val inner = drawer.findViewById<View>(R.id.navdrawer_content)
        if (mode == DrawerMode.PUSH && inner != null) {
            inner.translationX = drawerGeometry.menuX * sign
            inner.translationY = drawerGeometry.menuY
            inner.pivotX = if (rtl) inner.width.toFloat() else 0f
            inner.pivotY = inner.height / 2f
            inner.scaleX = drawerGeometry.menuScale
            inner.scaleY = drawerGeometry.menuScale
        } else if (inner != null && (inner.translationX != 0f || inner.translationY != 0f || inner.scaleX != 1f || inner.scaleY != 1f)) {
            inner.translationX = 0f
            inner.translationY = 0f
            inner.scaleX = 1f
            inner.scaleY = 1f
        }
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
        // Sync the toggle state after onRestoreInstanceState has occurred.
        drawerToggle.syncState()
        navigationDrawerContainer?.let(::applyDrawerConfig)
        // "Try the current style now" from the drawer settings screen: land
        // with the drawer already open; back returns to the settings screen
        if (!experienceDrawerOpened && intent.getBooleanExtra(EXTRA_EXPERIENCE_DRAWER, false)) {
            experienceDrawerOpened = true
            drawerLayout.post { if (!isFinishing && !isDestroyed) openDrawer() }
        }
    }

    override fun onResume() {
        super.onResume()
        navigationDrawerContainer?.let(::applyDrawerConfig)
    }

    override fun onDestroy() {
        pendingHandler?.removeCallbacksAndMessages(null)
        pendingHandler = null
        pendingRunnable = null
        super.onDestroy()
    }

    private val preferences: SharedPreferences
        get() = this@NavigationDrawerActivity.sharedPrefs()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Pass any configuration change to the drawer toggles
        if (::drawerToggle.isInitialized) {
            drawerToggle.onConfigurationChanged(newConfig)
        }
        navigationDrawerContainer?.let(::applyDrawerConfig)
    }

    /**
     * This function locks the navigation drawer closed in regards to swipes,
     * but continues to allowed it to be opened via it's indicator button. This
     * function in a noop if the drawer hasn't been initialized.
     */
    protected fun disableDrawerSwipe() {
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
    }

    /**
     * This function allows swipes to open the navigation drawer. This
     * function in a noop if the drawer hasn't been initialized.
     */
    protected fun enableDrawerSwipe() {
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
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
            if (this is Reviewer && preferences.getBoolean("tts", false)) {
                // Workaround to kick user back to StudyOptions after opening settings from Reviewer
                // because onDestroy() of old Activity interferes with TTS in new Activity
                finish()
            } else {
                ActivityCompat.recreate(this)
            }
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
        if (itemId == selectedNavItemId) {
            closeDrawer()
            return
        }

        /*
         * This runnable will be executed in onDrawerClosed(...)
         * to make the animation more fluid on older devices.
         */
        pendingRunnable =
            Runnable {
                // Take action if a different item selected
                when (itemId) {
                    R.id.nav_decks -> {
                        Timber.i("Navigating to decks")
                        val deckPicker = Intent(this@NavigationDrawerActivity, DeckPicker::class.java)
                        // opening DeckPicker should use the instance on the back stack & clear back history
                        deckPicker.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        startActivity(deckPicker)
                    }

                    R.id.nav_browser -> {
                        Timber.i("Navigating to card browser")
                        openCardBrowser()
                    }

                    R.id.nav_stats -> {
                        Timber.i("Navigating to stats")
                        openStatistics()
                    }

                    R.id.nav_drawer_settings -> {
                        Timber.i("Navigating to drawer settings")
                        openDrawerSettings()
                    }

                    R.id.nav_settings -> {
                        Timber.i("Navigating to settings")
                        openSettings()
                    }

                    R.id.nav_help -> {
                        Timber.i("Navigating to help")
                        showDialogFragment(HelpDialog.newHelpInstance())
                    }
                }
            }
        closeDrawer()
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
        preferencesLauncher.navigate(PreferencesDestination.DrawerSettings)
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
        get() = drawerLayout.isDrawerOpen(GravityCompat.START)

    /** Opens the drawer if closed, closes it if open */
    @Suppress("unused")
    fun toggleDrawer() {
        if (!isDrawerOpen) {
            openDrawer()
        } else {
            closeDrawer()
        }
    }

    private fun openDrawer() {
        drawerLayout.openDrawer(GravityCompat.START, animationEnabled())
    }

    private fun closeDrawer() {
        drawerLayout.closeDrawer(GravityCompat.START, animationEnabled())
    }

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
        // jpdict's Overlay geometry caps the shade at 0.659 of black
        private const val DEFAULT_SCRIM = 0xA8000000.toInt()

        /** Intent extra: open the drawer as soon as the activity is ready (drawer-settings "try it" flow). */
        const val EXTRA_EXPERIENCE_DRAWER = "com.ichi2.anki.EXPERIENCE_DRAWER"

        // Intent request codes
        const val REQUEST_PREFERENCES_UPDATE = 100
        const val PREF_FULL_SCREEN_NAVIGATION_DRAWER = "gestureFullScreenNavigationDrawer"

        const val EXTRA_STARTED_WITH_SHORTCUT = "com.ichi2.anki.StartedWithShortcut"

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
                Reviewer.getIntent(context).apply {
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
