// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.reviewer

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.databinding.ItemReviewerMenuBinding

private val USER_ACTION_SUFFIX_RE = Regex("""\s*[1-9]$""")

internal fun formatToolbarCardTitle(
    action: ViewerAction,
    fullTitle: String,
): String = if (action.name.startsWith("USER_ACTION_")) fullTitle.replace(USER_ACTION_SUFFIX_RE, "") else fullTitle

class ReviewerMenuSettingsAdapter(
    val items: MutableList<ViewerAction>,
    private val onLongPress: (View, ViewerAction) -> Unit,
) : RecyclerView.Adapter<ReviewerMenuSettingsAdapter.ActionViewHolder>() {
    var draggedAction: ViewerAction? = null

    init {
        setHasStableIds(true)
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ActionViewHolder = ActionViewHolder(ItemReviewerMenuBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: ActionViewHolder,
        position: Int,
    ) = holder.bind(items[position])

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = items[position].ordinal.toLong()

    inner class ActionViewHolder(
        private val binding: ItemReviewerMenuBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(action: ViewerAction) {
            val fullTitle = action.title(itemView.context)
            binding.title.text = formatToolbarCardTitle(action, fullTitle)
            binding.root.contentDescription = fullTitle
            val res = action.drawableRes
            if (res != null) {
                binding.icon.setImageResource(res)
                binding.icon.visibility = View.VISIBLE
            } else {
                binding.icon.setImageDrawable(null)
                binding.icon.visibility = View.GONE
            }
            binding.root.setCardBackgroundColor(ShareStyleTokens.clCardWhite(itemView.context))
            binding.root.alpha = if (action == draggedAction) 0.25f else 1f
            binding.root.setOnLongClickListener {
                onLongPress(binding.root, action)
                true
            }
        }
    }
}
