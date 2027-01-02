package com.tangkinhcac.app.feature.article

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.addCallback
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.findNavController
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleAuthor
import com.tangkinhcac.app.feature.community.communityRecover
import kotlinx.coroutines.launch
import java.text.NumberFormat

class ArticleListFragment : Fragment(R.layout.fragment_article_list) {
    private val viewModel: ArticleListViewModel by viewModels { ArticleListViewModel.factory(articleRepository) }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val adapter = ArticleRowsAdapter(this, ::open, viewModel::search, viewModel::follow, ::recover)
        val write = view.findViewById<ExtendedFloatingActionButton>(R.id.article_write)
        view.findViewById<RecyclerView>(R.id.article_list).apply {
            val manager = LinearLayoutManager(context)
            layoutManager = manager
            this.adapter = adapter
            // Shrink the write button while reading down so it does not cover article text.
            addOnScrollListener(
                object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(
                        recyclerView: RecyclerView,
                        dx: Int,
                        dy: Int,
                    ) {
                        if (dy > 0) {
                            write.shrink()
                        } else if (dy < 0) {
                            write.extend()
                        }
                        // Posted: the list cannot change while it is laying out.
                        post { viewModel.prefetch(manager.findLastVisibleItemPosition(), manager.itemCount) }
                    }
                },
            )
        }
        write.setOnClickListener {
            requireActivity().findNavController(R.id.main_nav_host).navigate(R.id.articleEditorFragment)
        }
        val search = view.findViewById<EditText>(R.id.article_search)
        val clear = view.findViewById<View>(R.id.article_search_clear)
        val feeds = view.findViewById<View>(R.id.article_feeds)
        val explore = view.findViewById<TextView>(R.id.article_feed_explore)
        val following = view.findViewById<TextView>(R.id.article_feed_following)
        val empty = view.findViewById<TextView>(R.id.article_empty)
        search.doAfterTextChanged { viewModel.search(it?.toString().orEmpty()) }
        search.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) hideKeyboard(search)
            action == EditorInfo.IME_ACTION_SEARCH
        }
        clear.setOnClickListener { search.text = null }
        empty.setOnClickListener { recover() }
        explore.setOnClickListener { viewModel.feed(ArticleFeed.EXPLORE) }
        following.setOnClickListener { viewModel.feed(ArticleFeed.FOLLOWING) }
        // Back first leaves the search, the way the library search behaves.
        val leaveSearch =
            requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, enabled = false) {
                search.text = null
                hideKeyboard(search)
            }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Returning from the editor or reader may have published, commented or moved progress.
                viewModel.refresh()
                viewModel.state.collect { state ->
                    if (search.text.toString() != state.query) {
                        search.setText(state.query)
                        search.setSelection(search.length())
                    }
                    clear.isVisible = state.query.isNotEmpty()
                    leaveSearch.isEnabled = state.query.isNotEmpty()
                    feeds.isVisible = !state.searching
                    selectChip(explore, state.feed == ArticleFeed.EXPLORE)
                    selectChip(following, state.feed == ArticleFeed.FOLLOWING)
                    write.setText(if (state.hasDraft) R.string.article_continue_draft else R.string.article_write)
                    empty.text =
                        when {
                            state.loading -> getString(R.string.social_loading)
                            state.failure != null -> articleErrorText(state.failure)
                            state.searching -> getString(R.string.article_search_empty)
                            else -> getString(R.string.article_empty)
                        }
                    empty.isClickable = state.failure != null
                    empty.isVisible = state.rows.isEmpty()
                    adapter.submitList(state.rows)
                    (state.notice as? ArticleNotice.Failed)?.let {
                        viewModel.noticeShown()
                        showArticleFailure(it)
                    }
                }
            }
        }
    }

    private fun recover() {
        communityRecover(viewModel.state.value.failure, viewModel::retry)
    }

    private fun selectChip(
        chip: TextView,
        selected: Boolean,
    ) {
        chip.isSelected = selected
        chip.setBackgroundResource(if (selected) R.drawable.bg_library_chip_selected else R.drawable.bg_library_chip)
        chip.setTextColor(
            ContextCompat.getColor(chip.context, if (selected) android.R.color.white else R.color.library_text_primary),
        )
    }

    private fun hideKeyboard(input: View) {
        input.clearFocus()
        WindowCompat.getInsetsController(requireActivity().window, input).hide(WindowInsetsCompat.Type.ime())
    }

    private fun open(id: Long) {
        requireActivity().findNavController(R.id.main_nav_host).navigate(
            R.id.articleReaderFragment,
            bundleOf(ArticleReaderFragment.ARG_ARTICLE_ID to id),
        )
    }
}

private class ArticleRowsAdapter(
    private val fragment: Fragment,
    private val open: (Long) -> Unit,
    private val showWriter: (String) -> Unit,
    private val follow: (ArticleAuthor) -> Unit,
    private val recover: () -> Unit,
) : ListAdapter<ArticleRow, RecyclerView.ViewHolder>(rowDiff()) {
    override fun getItemViewType(position: Int) =
        when (getItem(position)) {
            is ArticleRow.Hero -> VIEW_HERO
            is ArticleRow.Section -> R.layout.item_article_section
            is ArticleRow.Item -> R.layout.item_article
            is ArticleRow.Writer -> R.layout.item_article_writer
            is ArticleRow.Status -> R.layout.item_article_status
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val view = inflater.inflate(if (viewType < 0) R.layout.item_article_carousel else viewType, parent, false)
        if (view is RecyclerView) {
            view.layoutManager = LinearLayoutManager(parent.context, RecyclerView.HORIZONTAL, false)
            PagerSnapHelper().attachToRecyclerView(view)
        }
        return object : RecyclerView.ViewHolder(view) {}
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) {
        val view = holder.itemView
        val context = view.context
        when (val row = getItem(position)) {
            is ArticleRow.Hero -> (view as RecyclerView).adapter = HeroAdapter(row.items, fragment, open)
            is ArticleRow.Section -> {
                val (title, hint) =
                    when (row.section) {
                        ArticleSection.LATEST -> R.string.article_section_latest to R.string.article_section_latest_hint
                        ArticleSection.FOLLOWING -> R.string.article_section_following to null
                        ArticleSection.SUGGESTED ->
                            R.string.article_section_suggested to
                                R.string.article_section_suggested_hint
                        ArticleSection.WRITERS -> R.string.article_section_writers to null
                        ArticleSection.RESULTS -> R.string.article_section_results to null
                    }
                view.findViewById<TextView>(R.id.article_section_title).apply {
                    setText(title)
                    ViewCompat.setAccessibilityHeading(this, true)
                }
                view.findViewById<TextView>(R.id.article_section_hint).apply {
                    text = hint?.let(context::getString)
                    isVisible = hint != null
                }
            }
            is ArticleRow.Item -> bindItem(view, row.article)
            is ArticleRow.Writer -> {
                val writer = row.writer
                view.findViewById<TextView>(R.id.article_avatar).showAvatar(writer.name)
                view.findViewById<TextView>(R.id.article_author).text = writer.name
                view.findViewById<TextView>(R.id.article_author_count).text =
                    context.resources.getQuantityString(
                        R.plurals.article_author_articles,
                        writer.articles,
                        writer.articles,
                    )
                view.findViewById<TextView>(R.id.article_follow).apply {
                    showFollow(writer.name, writer.following)
                    setOnClickListener { follow(writer) }
                }
                view.setOnClickListener { showWriter(writer.name) }
            }
            is ArticleRow.Status -> {
                (view as TextView).text =
                    row.failure?.let(fragment::articleErrorText) ?: context.getString(R.string.social_loading)
                view.setOnClickListener { recover() }
                view.isClickable = row.failure != null
            }
        }
    }

    private fun bindItem(
        view: View,
        article: Article,
    ) {
        val context = view.context
        view.findViewById<TextView>(R.id.article_title).text = article.title
        view.findViewById<TextView>(R.id.article_excerpt).text = article.excerpt
        view.findViewById<ImageView>(R.id.article_cover).let { fragment.showPicture(it, article.coverUrl) }
        view.findViewById<TextView>(R.id.article_avatar).showAvatar(article.author.name)
        view.findViewById<TextView>(R.id.article_author).text = article.author.name
        view.findViewById<TextView>(R.id.article_meta).text =
            listOfNotNull(
                context.articleMeta(article),
                context.getString(audienceLabel(true)).takeIf { article.isPrivate },
            ).joinToString(" · ")
        view.findViewById<TextView>(R.id.article_state).apply {
            text =
                if (article.progress >= READ_PERCENT) {
                    context.getString(R.string.article_read)
                } else {
                    context.getString(R.string.article_percent, article.progress)
                }
            isVisible = article.progress > 0
        }
        view.findViewById<View>(R.id.article_comments).apply {
            isVisible = article.comments > 0
            contentDescription =
                context.resources.getQuantityString(R.plurals.article_comment_count, article.comments, article.comments)
        }
        view.findViewById<TextView>(R.id.article_comment_count).text =
            NumberFormat.getIntegerInstance().format(article.comments)
        view.setOnClickListener { open(article.id) }
    }

    private companion object {
        // Negative so it never collides with the layout ids used as the other view types.
        const val VIEW_HERO = -1

        fun rowDiff() =
            object : DiffUtil.ItemCallback<ArticleRow>() {
                override fun areItemsTheSame(
                    oldItem: ArticleRow,
                    newItem: ArticleRow,
                ) = key(oldItem) == key(newItem)

                override fun areContentsTheSame(
                    oldItem: ArticleRow,
                    newItem: ArticleRow,
                ) = oldItem == newItem

                fun key(row: ArticleRow): String =
                    when (row) {
                        is ArticleRow.Hero -> "hero"
                        is ArticleRow.Section -> "section:" + row.section
                        is ArticleRow.Item -> "article:" + row.article.id
                        is ArticleRow.Writer -> "writer:" + row.writer.id
                        is ArticleRow.Status -> "status"
                    }
            }
    }
}

private class HeroAdapter(
    private val items: List<Article>,
    private val fragment: Fragment,
    private val open: (Long) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    override fun getItemCount() = items.size

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_article_hero, parent, false)
        view.clipToOutline = true
        // A single card fills the row; several leave a peek of the next one to invite a swipe.
        val width = parent.resources.displayMetrics.widthPixels
        view.updateLayoutParams {
            this.width =
                if (items.size > 1) (width * 0.86f).toInt() else width - parent.paddingStart * 2
        }
        return object : RecyclerView.ViewHolder(view) {}
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) {
        val article = items[position]
        val view = holder.itemView
        val context = view.context
        view.findViewById<TextView>(R.id.article_title).text = article.title
        view.findViewById<TextView>(R.id.article_excerpt).text = article.excerpt
        view.findViewById<ImageView>(R.id.article_cover).let { fragment.showPicture(it, article.coverUrl) }
        view.findViewById<TextView>(R.id.article_avatar).showAvatar(article.author.name)
        view.findViewById<TextView>(R.id.article_author).text = article.author.name
        view.findViewById<TextView>(R.id.article_meta).text =
            context.getString(R.string.article_minutes, article.minutes)
        view.setOnClickListener { open(article.id) }
    }
}
