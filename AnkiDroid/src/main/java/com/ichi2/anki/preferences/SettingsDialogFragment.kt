// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.Window
import android.view.WindowManager
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.ime
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commitNow
import androidx.preference.PreferenceFragmentCompat
import com.bytehamster.lib.preferencesearch.SearchPreferenceResult
import com.ichi2.anki.R
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import com.ichi2.utils.FragmentFactoryUtils
import com.ichi2.anki.common.style.ShareStyleTokens as S

/**
 * Unified centered large modal dialog container for all Level 2 and Level 3 settings screens.
 *
 * Hosts any existing settings [Fragment] inside [childFragmentManager] without duplicating page
 * implementations. Multiple instances stack naturally on top of Level 1 ([HeaderFragment]), so
 * Back / swipe-back / scrim tap / top-bar Back arrow close only the topmost modal layer.
 */
class SettingsDialogFragment : DialogFragment() {
    internal var pendingFragment: Fragment? = null
    internal var pendingHighlight: SearchPreferenceResult? = null
    internal var onDismissedCallback: (() -> Unit)? = null

    internal var scrimRoot: FrameLayout? = null
        private set
    internal var cardContainer: FragmentContainerView? = null
        private set

    private var dismissing = false

    val contentFragment: Fragment?
        get() = if (isAdded) childFragmentManager.findFragmentById(R.id.settings_dialog_container) else null

    val hostedClassName: String?
        get() = arguments?.getString(ARG_FRAGMENT_CLASS)

    private val childLifecycleCallbacks =
        object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentViewCreated(
                fm: FragmentManager,
                f: Fragment,
                v: View,
                savedInstanceState: Bundle?,
            ) {
                adaptHostedView(f, v)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.registerFragmentLifecycleCallbacks(childLifecycleCallbacks, false)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val ctx = requireContext()
        val dialog = ComponentDialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setWindowAnimations(0)
            clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(resolveUnifiedDimAmount(ctx))
            WindowCompat.setDecorFitsSystemWindows(this, false)
            setLayout(MATCH_PARENT, MATCH_PARENT)
        }
        dialog.onBackPressedDispatcher.addCallback(
            dialog,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    dismissWithAnimation()
                }
            },
        )
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val mgHPx = (S.MG_H_16 * d + 0.5f).toInt()
        val mgVPx = (S.MG_V_24 * d + 0.5f).toInt()
        val sw = S.widgetStrokeWidthPx(ctx)

        val card =
            FragmentContainerView(ctx).apply {
                id = R.id.settings_dialog_container
                layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER)
                isClickable = true
                background =
                    GradientDrawable().apply {
                        cornerRadius = S.RD_DLG * d
                        setColor(S.clCard(ctx))
                        if (sw > 0) setStroke(sw, S.widgetStrokeColor(ctx))
                    }
                outlineProvider = ViewOutlineProvider.BACKGROUND
                clipToOutline = true
                elevation = S.SP_8 * d
            }

        val root =
            FrameLayout(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
                setPadding(mgHPx, mgVPx, mgHPx, mgVPx)
                isClickable = true
                setOnClickListener { dismissWithAnimation() }
                addView(card)
            }

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(systemBars() or displayCutout())
            val imeInsets = insets.getInsets(ime())
            v.setPadding(
                bars.left + mgHPx,
                bars.top + mgVPx,
                bars.right + mgHPx,
                maxOf(bars.bottom, imeInsets.bottom) + mgVPx,
            )
            WindowInsetsCompat.CONSUMED
        }

        scrimRoot = root
        cardContainer = card
        return root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState == null && childFragmentManager.findFragmentById(R.id.settings_dialog_container) == null) {
            val fragment =
                pendingFragment?.also { pendingFragment = null }
                    ?: instantiateFromArgs()
            if (fragment != null) {
                childFragmentManager.commitNow {
                    replace(R.id.settings_dialog_container, fragment, fragment.javaClass.name)
                }
                applyPendingHighlight(fragment)
            }
        }
        val card = cardContainer ?: return
        if (savedInstanceState == null && shouldAnimate()) {
            card.doOnPreDraw {
                it.pivotX = it.width / 2f
                it.pivotY = it.height / 2f
                it.scaleX = S.SC_DLG_IN
                it.scaleY = S.SC_DLG_IN
                it.alpha = 0f
                it
                    .animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(S.DU_150)
                    .setInterpolator(S.ezSpring())
                    .start()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setLayout(MATCH_PARENT, MATCH_PARENT)
            setWindowAnimations(0)
            clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        onDismissedCallback?.invoke()
    }

    override fun onDestroyView() {
        cardContainer?.animate()?.cancel()
        scrimRoot = null
        cardContainer = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        childFragmentManager.unregisterFragmentLifecycleCallbacks(childLifecycleCallbacks)
        super.onDestroy()
    }

    /** Dismisses only this modal layer with the reverse `100% -> 95%` exit animation. */
    fun dismissWithAnimation() {
        if (dismissing || !isAdded) return
        dismissing = true
        val card = cardContainer
        if (card == null || !shouldAnimate() || card.width == 0 || card.height == 0) {
            dismissAllowingStateLoss()
            return
        }
        card.animate().cancel()
        card.pivotX = card.width / 2f
        card.pivotY = card.height / 2f
        card
            .animate()
            .scaleX(S.SC_DLG_IN)
            .scaleY(S.SC_DLG_IN)
            .alpha(0f)
            .setDuration(S.DU_150)
            .setInterpolator(S.ezMain())
            .withEndAction {
                if (isAdded) dismissAllowingStateLoss()
            }.start()
    }

    private fun shouldAnimate(): Boolean {
        val ctx = context ?: return false
        if (S.widgetStrokeWidthPx(ctx) > 0) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
    }

    private fun instantiateFromArgs(): Fragment? {
        val className = arguments?.getString(ARG_FRAGMENT_CLASS) ?: return null
        val fragmentArgs = arguments?.getBundle(ARG_FRAGMENT_ARGS)
        return FragmentFactoryUtils.instantiate<Fragment>(requireActivity(), className).apply {
            if (fragmentArgs != null) arguments = fragmentArgs
        }
    }

    private fun applyPendingHighlight(fragment: Fragment) {
        val result = pendingHighlight ?: return
        pendingHighlight = null
        when (fragment) {
            is ControlsSettingsFragment -> fragment.highlightPreference(result)
            is PreferenceFragmentCompat -> result.highlight(fragment)
        }
    }

    private fun adaptHostedView(
        fragment: Fragment,
        view: View,
    ) {
        val ctx = requireContext()
        val cardSurface = S.clCard(ctx)
        if (fragment !is ReviewerOptionsFragment) {
            view.setBackgroundColor(cardSurface)
        }
        val topBar = findTopAppBar(view)
        if (topBar != null) {
            topBar.applyStatusBarInsets = false
            topBar.setBackgroundColor(cardSurface)
            topBar.setNavigationMode(MyTopAppBarTokens.NavMode.BACK)
            topBar.setOnNavigationClickListener { dismissWithAnimation() }
        }
    }

    private fun findTopAppBar(root: View): MyTopAppBarView? {
        root.findViewById<MyTopAppBarView>(R.id.my_top_app_bar)?.let { return it }
        if (root is MyTopAppBarView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findTopAppBar(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun resolveUnifiedDimAmount(ctx: android.content.Context): Float {
        val tv = TypedValue()
        return if (ctx.theme.resolveAttribute(android.R.attr.backgroundDimAmount, tv, true) && tv.type == TypedValue.TYPE_FLOAT) {
            tv.float
        } else {
            DEFAULT_DIM_AMOUNT
        }
    }

    companion object {
        const val TAG_PREFIX = "settings_modal_"
        private const val ARG_FRAGMENT_CLASS = "settings_modal_fragment_class"
        private const val ARG_FRAGMENT_ARGS = "settings_modal_fragment_args"
        private const val DEFAULT_DIM_AMOUNT = 0.5f

        fun newInstance(
            fragmentClassName: String,
            fragmentArgs: Bundle? = null,
        ): SettingsDialogFragment =
            SettingsDialogFragment().apply {
                arguments =
                    Bundle().apply {
                        putString(ARG_FRAGMENT_CLASS, fragmentClassName)
                        if (fragmentArgs != null) putBundle(ARG_FRAGMENT_ARGS, fragmentArgs)
                    }
            }

        fun newInstance(
            fragment: Fragment,
            highlight: SearchPreferenceResult? = null,
        ): SettingsDialogFragment =
            newInstance(fragment.javaClass.name, fragment.arguments).apply {
                pendingFragment = fragment
                pendingHighlight = highlight
            }

        /**
         * If [fragment] is hosted inside a [SettingsDialogFragment], dismisses that modal layer
         * and returns `true`; otherwise returns `false` so standalone callers can pop backstack.
         */
        fun dismissHost(fragment: Fragment): Boolean {
            val host = fragment.parentFragment as? SettingsDialogFragment ?: return false
            host.dismissWithAnimation()
            return true
        }
    }
}
