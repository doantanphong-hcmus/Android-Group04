package com.tangkinhcac.app.feature.promotion

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.getSystemService
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.tangkinhcac.app.R
import com.tangkinhcac.app.feature.library.BookDetailFragment
import com.tangkinhcac.app.feature.library.LibrarySearchCatalog
import java.time.format.DateTimeFormatter

/** One promotion explained, followed by every other promotion. */
class PromotionFragment : Fragment(R.layout.fragment_promotion) {
    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.promotion_back).setOnClickListener { parentFragmentManager.popBackStack() }

        val id = requireArguments().getString(ARG_PROMOTION_ID)
        val (current, others) = PromotionMockData.promotions.partition { it.id == id }
        val promotion = current.first()
        bindPromotion(view, promotion)
        bindOffer(view.findViewById(R.id.promotion_offer), promotion)
        bindArticle(view, promotion)

        view.findViewById<View>(R.id.promotion_others_title).isVisible = others.isNotEmpty()
        val container = view.findViewById<LinearLayout>(R.id.promotion_others)
        others.forEach { other ->
            addPromotionRow(container, other).setOnClickListener { openInHomeTab(newInstance(other.id)) }
        }
    }

    /** The books on sale, or the code to copy. */
    private fun bindOffer(
        offer: LinearLayout,
        promotion: Promotion,
    ) {
        if (promotion.code != null) addPromotionRow(offer, promotion)
        promotion.bookIds.forEach { bookId ->
            val book = LibrarySearchCatalog.books.first { it.id == bookId }
            val cover = layoutInflater.inflate(R.layout.item_promotion_book, offer, false) as ImageView
            cover.setImageResource(book.coverResId)
            cover.contentDescription = book.title
            cover.clipToOutline = true
            cover.setOnClickListener { openInHomeTab(BookDetailFragment.newInstance(book.id)) }
            offer.addView(cover)
        }
    }

    private fun bindArticle(
        view: View,
        promotion: Promotion,
    ) {
        view.findViewById<TextView>(R.id.promotion_intro).text = promotion.intro
        val kind = if (promotion.code == null) R.string.promotion_kind_sale else R.string.promotion_kind_code
        val dates = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        val period =
            getString(R.string.promotion_period, promotion.startsOn.format(dates), promotion.endsOn.format(dates))
        val sections = view.findViewById<LinearLayout>(R.id.promotion_sections)
        listOf(
            R.string.promotion_kind_title to getString(kind),
            R.string.promotion_period_title to period,
            R.string.promotion_applies_title to promotion.appliesTo,
            R.string.promotion_how_title to promotion.howToUse,
            R.string.promotion_vip_title to promotion.vipNote,
        ).forEach { (title, body) ->
            val section = layoutInflater.inflate(R.layout.item_promotion_section, sections, false)
            section.findViewById<TextView>(R.id.promotion_section_title).setText(title)
            section.findViewById<TextView>(R.id.promotion_section_body).text = body
            sections.addView(section)
        }
    }

    private fun addPromotionRow(
        container: LinearLayout,
        promotion: Promotion,
    ): View {
        val row = layoutInflater.inflate(R.layout.item_promotion, container, false)
        bindPromotion(row, promotion)
        row.clipToOutline = true
        val copy = row.findViewById<Button>(R.id.promotion_copy)
        copy.isVisible = promotion.code != null
        row.findViewById<View>(R.id.promotion_days_left).isVisible = promotion.code == null
        if (promotion.code != null) {
            row.findViewById<TextView>(R.id.promotion_title).text = promotion.code
            copy.setOnClickListener {
                requireContext()
                    .getSystemService<ClipboardManager>()
                    ?.setPrimaryClip(ClipData.newPlainText(promotion.title, promotion.code))
                copy.setText(R.string.promotion_copied)
            }
        } else {
            row.findViewById<ImageView>(R.id.promotion_picture).apply {
                setPadding(0, 0, 0, 0)
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(coverOf(promotion.bookIds.first()))
            }
        }
        container.addView(row)
        return row
    }

    companion object {
        private const val ARG_PROMOTION_ID = "promotion_id"

        fun newInstance(promotionId: String) =
            PromotionFragment().apply { arguments = bundleOf(ARG_PROMOTION_ID to promotionId) }
    }
}

/** Shows the sale that ends soonest, or nothing when there is none. */
internal fun Fragment.bindPromotionBanner(banner: View) {
    val promotion = PromotionMockData.promotions.firstOrNull { it.code == null }
    banner.isVisible = promotion != null
    if (promotion == null) return
    bindPromotion(banner, promotion)
    val covers = listOf(R.id.promotion_cover_front, R.id.promotion_cover_left, R.id.promotion_cover_right)
    covers.forEachIndexed { index, coverId ->
        banner.findViewById<ImageView>(coverId).apply {
            val bookId = promotion.bookIds.getOrNull(index)
            isVisible = bookId != null
            clipToOutline = true
            bookId?.let { setImageResource(coverOf(it)) }
        }
    }
    banner.setOnClickListener { openInHomeTab(PromotionFragment.newInstance(promotion.id)) }
}

private fun coverOf(bookId: String) = LibrarySearchCatalog.books.first { it.id == bookId }.coverResId

private fun Fragment.bindPromotion(
    root: View,
    promotion: Promotion,
) {
    root.findViewById<TextView>(R.id.promotion_title).text = promotion.title
    root.findViewById<TextView>(R.id.promotion_discount).text =
        getString(R.string.promotion_discount, promotion.discountPercent)
    root.findViewById<TextView>(R.id.promotion_days_left).text =
        resources.getQuantityString(R.plurals.promotion_days_left, promotion.daysLeft, promotion.daysLeft)
}

private fun Fragment.openInHomeTab(fragment: Fragment) {
    parentFragmentManager
        .beginTransaction()
        .replace(R.id.main_content_container, fragment)
        .setPrimaryNavigationFragment(fragment)
        .addToBackStack(null)
        .commit()
}
