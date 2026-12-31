package com.tangkinhcac.app.feature.community

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.tangkinhcac.app.R
import kotlinx.coroutines.Job

internal data class CommunityRow(
    val key: String,
    val value: List<Any?>,
    val create: () -> View,
) {
    fun hasSameContent(other: CommunityRow): Boolean = value == other.value
}

internal class CommunityRowsAdapter : ListAdapter<CommunityRow, CommunityRowsAdapter.Holder>(DIFF) {
    init {
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    class Holder(
        val container: FrameLayout,
    ) : RecyclerView.ViewHolder(container)

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(
        FrameLayout(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(-1, -2)
        },
    )

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        clearImages(holder.container)
        holder.container.removeAllViews()
        holder.container.addView(getItem(position).create())
    }

    override fun onViewRecycled(holder: Holder) {
        clearImages(holder.container)
        holder.container.removeAllViews()
    }

    private fun clearImages(root: View) {
        (root.getTag(R.id.community_follow_job) as? Job)?.cancel()
        root.setTag(R.id.community_follow_job, null)
        root.animate().cancel()
        if (root is ImageView) {
            (root.getTag(R.id.community_image_job) as? Job)?.cancel()
            root.setTag(R.id.community_image_job, null)
            root.setImageDrawable(null)
        }
        if (root is ViewGroup) for (index in 0 until root.childCount) clearImages(root.getChildAt(index))
    }

    companion object {
        private val DIFF =
            object : DiffUtil.ItemCallback<CommunityRow>() {
                override fun areItemsTheSame(
                    old: CommunityRow,
                    new: CommunityRow,
                ) = old.key == new.key

                override fun areContentsTheSame(
                    old: CommunityRow,
                    new: CommunityRow,
                ) = old.hasSameContent(new)
            }
    }
}

internal fun Fragment.communityList(
    root: View,
    adapter: CommunityRowsAdapter,
): RecyclerView {
    val container = root.findViewById<FrameLayout>(R.id.community_screen_list)
    container.isVisible = true
    return RecyclerView(requireContext()).apply {
        id = R.id.community_recycler
        layoutManager = LinearLayoutManager(context)
        this.adapter = adapter
        itemAnimator = null
        container.addView(this, FrameLayout.LayoutParams(-1, -1))
    }
}
