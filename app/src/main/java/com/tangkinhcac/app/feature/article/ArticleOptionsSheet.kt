package com.tangkinhcac.app.feature.article

import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.Article

/** What the author can do with their own article. */
internal fun Fragment.showArticleOptions(
    article: Article,
    edit: () -> Unit,
    setPrivate: (Boolean) -> Unit,
    delete: () -> Unit,
) {
    val sheet = articleSheet(article.title, requireContext().articleMeta(article))
    sheet.option(
        R.drawable.ic_article_edit,
        R.string.article_manage_edit,
        getString(R.string.article_manage_edit_hint),
    ) {
        sheet.dismiss()
        edit()
    }
    sheet.option(
        audienceIcon(article.isPrivate),
        R.string.community_create_audience,
        getString(audienceLabel(article.isPrivate)),
    ) {
        sheet.dismiss()
        showArticleAudience(article.isPrivate, setPrivate)
    }
    sheet.option(
        R.drawable.ic_article_delete,
        R.string.article_manage_delete,
        getString(R.string.article_manage_delete_hint),
        R.color.library_accent,
    ) {
        sheet.dismiss()
        confirmArticleDelete(article, delete)
    }
    sheet.show()
}

/** Taps only preview the choice, so a private article is never made public by a stray touch. */
internal fun Fragment.showArticleAudience(
    current: Boolean,
    setPrivate: (Boolean) -> Unit,
) {
    val sheet =
        articleSheet(getString(R.string.community_create_audience), getString(R.string.article_audience_message))
    var chosen = current
    val rows = mutableMapOf<Boolean, View>()
    val confirm =
        sheet.confirm(R.string.article_editor_save) {
            setPrivate(chosen)
        }

    fun choose(private: Boolean) {
        chosen = private
        rows.forEach { (value, row) ->
            row.isSelected = value == private
            row.findViewById<View>(R.id.article_option_check).isVisible = value == private
        }
        confirm.isEnabled = private != current
        confirm.alpha = if (confirm.isEnabled) 1f else 0.4f
    }
    listOf(false to R.string.article_audience_public_hint, true to R.string.article_audience_private_hint)
        .forEach { (private, hint) ->
            rows[private] =
                sheet.option(audienceIcon(private), audienceLabel(private), getString(hint)) { choose(private) }
        }
    choose(chosen)
    sheet.show()
}

private fun Fragment.confirmArticleDelete(
    article: Article,
    delete: () -> Unit,
) {
    val sheet =
        articleSheet(
            getString(R.string.article_delete_title),
            listOfNotNull(
                getString(R.string.article_delete_message, article.title),
                getString(R.string.article_delete_hide_hint).takeIf { !article.isPrivate },
            ).joinToString("\n\n"),
        )
    sheet.confirm(R.string.article_manage_delete, delete)
    sheet.show()
}

/** The chip that names who can see the article and opens the choice. */
internal fun TextView.showAudience(private: Boolean) {
    setText(audienceLabel(private))
    contentDescription = context.getString(R.string.community_create_audience) + ": " + text
    setCompoundDrawablesRelativeWithIntrinsicBounds(audienceIcon(private), 0, 0, 0)
}

internal fun audienceLabel(private: Boolean) =
    if (private) R.string.community_create_audience_private else R.string.community_create_audience_public

internal fun audienceIcon(private: Boolean) = if (private) R.drawable.ic_lock else R.drawable.ic_community_audience

private fun Fragment.articleSheet(
    title: String,
    message: String,
): BottomSheetDialog =
    BottomSheetDialog(requireContext()).apply {
        setContentView(R.layout.sheet_article_options)
        // A tint, because the sheet's behavior replaces its background drawable on first layout.
        (part<View>(R.id.article_sheet).parent as View).backgroundTintList =
            ContextCompat.getColorStateList(context, R.color.library_background)
        part<TextView>(R.id.article_sheet_title).text = title
        part<TextView>(R.id.article_sheet_message).text = message
        // Landscape would otherwise open half a sheet and hide the last action.
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        behavior.skipCollapsed = true
    }

private fun BottomSheetDialog.option(
    icon: Int,
    label: Int,
    hint: String,
    color: Int = R.color.library_text_primary,
    onClick: () -> Unit,
): View {
    val options = part<LinearLayout>(R.id.article_sheet_options)
    val row = layoutInflater.inflate(R.layout.item_article_option, options, false) as ViewGroup
    val tone = ContextCompat.getColor(context, color)
    row.findViewById<ImageView>(R.id.article_option_icon).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(tone)
    }
    row.findViewById<TextView>(R.id.article_option_label).apply {
        setText(label)
        setTextColor(tone)
    }
    row.findViewById<TextView>(R.id.article_option_hint).text = hint
    row.setOnClickListener { onClick() }
    options.addView(row)
    return row
}

private fun BottomSheetDialog.confirm(
    label: Int,
    onClick: () -> Unit,
): View {
    part<View>(R.id.article_sheet_cancel).apply {
        isVisible = true
        setOnClickListener { dismiss() }
    }
    return part<TextView>(R.id.article_sheet_confirm).apply {
        isVisible = true
        setText(label)
        setOnClickListener {
            dismiss()
            onClick()
        }
    }
}

private fun <T : View> BottomSheetDialog.part(id: Int): T = requireNotNull(findViewById(id))
