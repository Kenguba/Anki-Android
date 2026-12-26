// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.reviewer

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.ActionMenuView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import com.ichi2.anki.R
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.databinding.FragmentPreferencesReviewerMenuBinding
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.utils.ext.sharedPrefs
import dev.androidbroadcast.vbpd.viewBinding
import kotlinx.coroutines.launch

class ReviewerMenuSettingsFragment :
    Fragment(R.layout.fragment_preferences_reviewer_menu),
    ActionMenuView.OnMenuItemClickListener {
    private lateinit var repository: ReviewerMenuRepository
    private val binding by viewBinding(FragmentPreferencesReviewerMenuBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = ReviewerMenuRepository(sharedPrefs())
        setupColumns()
        binding.myTopAppBar.setOnNavigationClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.reviewerMenuView.setOnMenuItemClickListener(this)
    }

    private fun setupColumns() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val sp6 = (ShareStyleTokens.SP_6 * d).toInt()
        val sp8 = (ShareStyleTokens.SP_8 * d).toInt()
        val gap = (2 * d).toInt()
        val colPad = (7 * d).toInt()
        val pad4 = (4 * d).toInt()
        val rPx = ShareStyleTokens.RD_16 * d
        val baseC = ShareStyleTokens.clColBg(ctx)
        val dragC = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(ShareStyleTokens.clPriSoft(ctx), 72), baseC)
        fun bg(c: Int) = GradientDrawable().apply { cornerRadius = rPx; setColor(c) }
        val semibold = ShareStyleTokens.semiboldTypeface()
        val headerColor = ShareStyleTokens.clColTx(ctx)
        binding.rootLayout.isVerticalScrollBarEnabled = false
        binding.columnsContainer.isVerticalScrollBarEnabled = false
        val menuItems = repository.getActionsByMenuDisplayTypes()
        val lists = MenuDisplayType.entries.map { menuItems.getValue(it).toMutableList() }

        lateinit var dragController: ReviewerMenuDragController
        val columns = MenuDisplayType.entries.mapIndexed { idx, type ->
            val baseBg = bg(baseC)
            val dragBg = bg(dragC)
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = baseBg
                setPadding(colPad, pad4, colPad, pad4)
                layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { setMargins(gap, 0, gap, 0) }
            }
            val header = TextView(ctx).apply {
                setText(type.title)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(headerColor)
                typeface = semibold
                gravity = Gravity.CENTER
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, sp6, 0, sp6)
            }
            val adapter = ReviewerMenuSettingsAdapter(lists[idx]) { card, action -> dragController.startDrag(idx, card, action) }
            val rv = RecyclerView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
                layoutManager = LinearLayoutManager(ctx)
                this.adapter = adapter
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                scrollBarSize = 0
                isVerticalFadingEdgeEnabled = false
                setFadingEdgeLength(0)
                overScrollMode = View.OVER_SCROLL_NEVER
                clipToPadding = false
                setPadding(0, 0, 0, sp8)
            }
            col.addView(header)
            col.addView(rv)
            binding.columnsContainer.addView(col)
            ToolbarColumn(col, rv, adapter, baseBg, dragBg)
        }

        dragController = ReviewerMenuDragController(columns, { persistAndRefresh(lists[0], lists[1], lists[2]) }) { refreshTopToolbar(lists[0], lists[1]) }.also { it.attach() }

        ViewCompat.setOnApplyWindowInsetsListener(binding.columnsContainer) { _, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            columns.forEach { it.recyclerView.updatePadding(bottom = sp8 + navBottom) }
            insets
        }
    }

    private fun refreshTopToolbar(always: List<ViewerAction>, menuOnly: List<ViewerAction>) {
        if (view == null) return
        binding.reviewerMenuView.apply { clear(); addActions(always, menuOnly) }
        viewLifecycleOwner.lifecycleScope.launch { binding.reviewerMenuView.setFlagTitles() }
    }

    private fun persistAndRefresh(always: List<ViewerAction>, menuOnly: List<ViewerAction>, disabled: List<ViewerAction>) {
        repository.setDisplayTypeActions(alwaysShowActions = always, menuOnlyActions = menuOnly, disabledActions = disabled)
        refreshTopToolbar(always, menuOnly)
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        val action = ViewerAction.fromId(item.itemId)
        if (action.isSubMenu()) return false
        item.title?.let { showSnackbar(it, Snackbar.LENGTH_SHORT) }
        return true
    }
}
