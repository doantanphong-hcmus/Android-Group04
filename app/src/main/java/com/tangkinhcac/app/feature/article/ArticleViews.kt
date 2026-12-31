package com.tangkinhcac.app.feature.article

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.DateUtils
import android.text.style.StyleSpan
import android.text.style.URLSpan
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.repository.ArticleRepository
import com.tangkinhcac.app.feature.library.LibrarySearchCatalog
import com.tangkinhcac.app.ui.decodeSampledImage

internal val Fragment.articleRepository: ArticleRepository
    get() = (requireActivity().application as TangKinhCacApplication).articleRepository

internal fun inlineText(text: String): CharSequence {
    val builder = SpannableStringBuilder()
    ArticleMarkup.inline(text).forEach { run ->
        val start = builder.length
        builder.append(run.text)
        val style =
            when {
                run.bold -> StyleSpan(Typeface.BOLD)
                run.italic -> StyleSpan(Typeface.ITALIC)
                run.url != null -> URLSpan(run.url)
                else -> null
            }
        style?.let { builder.setSpan(it, start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }
    return builder
}

internal fun articleDate(millis: Long): CharSequence =
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS)

/** Reading time first: it is what readers weigh before opening an article. */
internal fun Context.articleMeta(
    article: Article,
    minutes: Int,
): String =
    getString(R.string.article_meta, getString(R.string.article_minutes, minutes), articleDate(article.publishedAt))

/** A monogram in one of a few ink tones, stable per name, until authors can upload a picture. */
internal fun TextView.showAvatar(name: String) {
    val words = name.split(' ').filter(String::isNotBlank)
    val initials = (words.take(1) + words.drop(1).takeLast(1)).joinToString("") { it.take(1) }.uppercase()
    text = initials
    val tone = AVATAR_TONES[Math.floorMod(name.hashCode(), AVATAR_TONES.size)]
    background =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ContextCompat.getColor(context, tone))
            setStroke(
                (resources.displayMetrics.density * 1.5f).toInt(),
                ContextCompat.getColor(context, R.color.library_background),
            )
        }
}

private val AVATAR_TONES =
    intArrayOf(
        R.color.article_avatar_cinnabar,
        R.color.article_avatar_ochre,
        R.color.article_avatar_jade,
        R.color.article_avatar_indigo,
        R.color.article_avatar_plum,
    )

/** Seeded articles name catalog covers ("tay-du-ky.jpg"); the reader's own pictures live in the repository. */
internal fun ArticleRepository.bitmap(
    context: Context,
    name: String,
    maxSide: Int,
): Bitmap? {
    LibrarySearchCatalog.books.firstOrNull { "${it.id}.jpg" == name }?.let {
        return BitmapFactory.decodeResource(context.resources, it.coverResId)
    }
    val file = imageFile(name) ?: return null
    return runCatching { decodeSampledImage(file.readBytes(), maxSide) }.getOrNull()
}

internal fun ImageView.showCover(
    repository: ArticleRepository,
    article: Article,
) {
    val picture = article.coverFile?.let { repository.bitmap(context, it, COVER_MAX_SIDE) }
    setImageBitmap(picture)
    isVisible = picture != null
}

/** Filled while not followed so the action stands out; quiet once following. */
internal fun TextView.showFollow(
    author: String,
    following: Boolean,
) {
    setText(if (following) R.string.article_following else R.string.article_follow)
    contentDescription =
        context.getString(if (following) R.string.article_unfollow_author else R.string.article_follow_author, author)
    setBackgroundResource(if (following) R.drawable.bg_library_chip else R.drawable.bg_library_chip_selected)
    setTextColor(
        ContextCompat.getColor(context, if (following) R.color.library_text_primary else android.R.color.white),
    )
}

internal const val COVER_MAX_SIDE = 1080
