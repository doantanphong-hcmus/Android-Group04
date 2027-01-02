package com.tangkinhcac.app.feature.article

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.DateUtils
import android.text.style.StyleSpan
import android.text.style.URLSpan
import android.util.LruCache
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.repository.ArticleRepository
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityResult
import com.tangkinhcac.app.feature.community.communityApp
import com.tangkinhcac.app.feature.community.communityErrorText
import com.tangkinhcac.app.feature.community.communityImagePermits
import com.tangkinhcac.app.feature.community.communityRecover
import com.tangkinhcac.app.ui.decodeSampledImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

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
internal fun Context.articleMeta(article: Article): String =
    getString(
        R.string.article_meta,
        getString(R.string.article_minutes, article.minutes),
        articleDate(article.publishedAt),
    )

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

/** A picture of the draft, still on this device. */
internal fun ArticleRepository.bitmap(
    name: String,
    maxSide: Int,
): Bitmap? = imageFile(name)?.let { runCatching { decodeSampledImage(it.readBytes(), maxSide) }.getOrNull() }

/** Lists rebind rows often; keeping decoded pictures avoids a download and a flicker each time. */
private val pictures =
    object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(
            key: String,
            value: Bitmap,
        ) = value.byteCount
    }

/** The published picture at [url], null when it cannot be loaded. */
internal suspend fun Fragment.loadPicture(url: String): Bitmap? {
    pictures[url]?.let { return it }
    val repository = communityApp.communityRepository
    return try {
        communityImagePermits
            .withPermit {
                val bytes = repository.image(url)
                withContext(Dispatchers.Default) { decodeSampledImage(bytes, COVER_MAX_SIDE) }
            }.also { pictures.put(url, it) }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}

/** Shows the published picture at [url]; [done] tells whether there is one to show. */
internal fun Fragment.showPicture(
    view: ImageView,
    url: String?,
    done: (Boolean) -> Unit = { view.isVisible = it },
) {
    (view.getTag(R.id.community_image_job) as? Job)?.cancel()
    val ready = url?.let(pictures::get)
    view.setImageBitmap(ready)
    view.isVisible = url != null
    if (url == null || ready != null) return done(ready != null)
    val job =
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = loadPicture(url)
            if (bitmap != null) view.setImageBitmap(bitmap)
            done(bitmap != null)
        }
    view.setTag(R.id.community_image_job, job)
}

/** Something to tell the reader once. */
internal sealed interface ArticleNotice {
    class Failed(
        val failure: CommunityResult.Failure,
        val retry: () -> Unit,
    ) : ArticleNotice

    data object Reported : ArticleNotice

    data object CommentSent : ArticleNotice

    data object AudienceChanged : ArticleNotice
}

internal fun Fragment.articleErrorText(failure: CommunityResult.Failure): String =
    if (failure.reason == CommunityError.VALIDATION) {
        getString(R.string.article_error_validation)
    } else {
        communityErrorText(failure)
    }

/** The messages ask for a tap, so the whole bar retries or signs in. */
internal fun Fragment.showArticleFailure(notice: ArticleNotice.Failed) {
    Snackbar.make(requireView(), articleErrorText(notice.failure), Snackbar.LENGTH_LONG).apply {
        view.setOnClickListener {
            dismiss()
            communityRecover(notice.failure, notice.retry)
        }
        show()
    }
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
