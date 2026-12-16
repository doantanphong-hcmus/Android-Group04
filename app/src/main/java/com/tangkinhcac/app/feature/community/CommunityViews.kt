package com.tangkinhcac.app.feature.community

import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
import androidx.navigation.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.time.Instant

internal val Fragment.communityApp get() = requireActivity().application as TangKinhCacApplication
private val communityImagePermits = Semaphore(3)

internal fun View.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

internal fun Fragment.communityLabel(
    text: CharSequence,
    bold: Boolean = false,
): TextView =
    TextView(requireContext()).apply {
        this.text = text
        textSize = if (bold) 16f else 14f
        setTextColor(ContextCompat.getColor(context, R.color.community_text_primary))
        setPadding(dp(12), dp(8), dp(12), dp(8))
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

internal fun Fragment.communityButton(
    text: CharSequence,
    click: () -> Unit,
): Button =
    Button(requireContext()).apply {
        this.text = text
        isAllCaps = false
        minHeight = dp(48)
        backgroundTintList =
            android.content.res.ColorStateList
                .valueOf(android.graphics.Color.TRANSPARENT)
        setTextColor(
            android.content.res.ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(
                    ContextCompat.getColor(context, R.color.community_text_secondary),
                    ContextCompat.getColor(context, R.color.community_accent),
                ),
            ),
        )
        stateListAnimator = null
        setOnClickListener { click() }
    }

internal fun Fragment.communityInput(
    hint: Int,
    multiline: Boolean = false,
    limit: Int = 100,
): EditText =
    EditText(requireContext()).apply {
        setHint(hint)
        inputType =
            if (multiline) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            } else {
                InputType.TYPE_CLASS_TEXT
            }
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        filters = arrayOf(InputFilter.LengthFilter(limit))
        minHeight = dp(48)
        gravity = Gravity.TOP or Gravity.START
        setTextColor(ContextCompat.getColor(context, R.color.community_text_primary))
        setHintTextColor(ContextCompat.getColor(context, R.color.community_text_secondary))
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

internal fun Fragment.communityRow(): LinearLayout =
    LinearLayout(requireContext()).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

internal fun Fragment.communityColumn(): LinearLayout =
    LinearLayout(requireContext()).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

internal fun Fragment.openCommunityPost(
    id: Long,
    commentId: Long? = null,
) {
    requireActivity().findNavController(R.id.main_nav_host).navigate(
        R.id.communityPostDetailFragment,
        Bundle().apply {
            putLong(CommunityPostDetailFragment.ARG_POST_ID, id)
            commentId?.let { putLong("comment_id", it) }
        },
    )
}

internal fun Fragment.openCommunityEditor(id: Long? = null) {
    requireActivity().findNavController(R.id.main_nav_host).navigate(
        R.id.communityCreatePostFragment,
        Bundle().apply { id?.let { putLong("post_id", it) } },
    )
}

internal fun Fragment.openCommunityAuthor(id: Long) {
    requireActivity().findNavController(R.id.main_nav_host).navigate(
        R.id.communityListFragment,
        Bundle().apply {
            putString("feed", "AUTHOR")
            putString("key", id.toString())
        },
    )
}

internal fun Fragment.openCommunityNotifications() {
    requireActivity().findNavController(R.id.main_nav_host).navigate(
        R.id.communityListFragment,
        Bundle().apply { putBoolean("notifications", true) },
    )
}

internal fun Fragment.openCommunityCollection(feed: String) {
    requireActivity().findNavController(R.id.main_nav_host).navigate(
        R.id.communityListFragment,
        Bundle().apply { putString("feed", feed) },
    )
}

internal fun Fragment.communityStatus(
    root: View,
    failure: CommunityResult.Failure?,
    empty: Boolean,
    retry: () -> Unit,
) {
    val status = root.findViewById<TextView>(R.id.community_screen_status)
    status.isVisible = failure != null || empty
    status.text =
        when (failure?.reason) {
            null -> getString(R.string.social_empty)
            CommunityError.NETWORK -> getString(R.string.social_error_network)
            CommunityError.SIGN_IN -> getString(R.string.social_error_sign_in)
            CommunityError.NOT_FOUND -> getString(R.string.social_error_missing)
            CommunityError.FORBIDDEN -> getString(R.string.social_error_forbidden)
            CommunityError.VALIDATION ->
                getString(
                    if ("image" in
                        failure.fields
                    ) {
                        R.string.social_error_image
                    } else {
                        R.string.social_error_validation
                    },
                )
            CommunityError.CONFLICT -> getString(R.string.social_error_conflict)
            CommunityError.RATE_LIMIT -> getString(R.string.social_error_rate, failure.retryAfterSeconds.toString())
            CommunityError.SERVER -> getString(R.string.social_error_server)
        }
    status.setOnClickListener {
        if (failure?.reason == CommunityError.SIGN_IN) {
            requireActivity().findNavController(R.id.main_nav_host).navigate(
                R.id.loginFragment,
                null,
                NavOptions.Builder().setPopUpTo(R.id.nav_main, true).build(),
            )
        } else {
            retry()
        }
    }
    status.contentDescription = status.text
}

internal fun Fragment.communityConfirm(
    message: Int,
    action: () -> Unit,
) {
    MaterialAlertDialogBuilder(requireContext())
        .setMessage(message)
        .setNegativeButton(R.string.social_cancel, null)
        .setPositiveButton(R.string.social_confirm) { _, _ -> action() }
        .show()
}

internal fun Fragment.communityTime(value: String): CharSequence =
    runCatching {
        DateUtils.getRelativeTimeSpanString(
            Instant.parse(value).toEpochMilli(),
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
        )
    }.getOrDefault(value)

internal fun Fragment.communityImage(
    view: ImageView,
    url: String?,
    avatar: Boolean = false,
) {
    view.setImageResource(if (avatar) R.drawable.ic_profile else R.drawable.ic_community_photo)
    if (url.isNullOrBlank()) return
    val repository = communityApp.communityRepository
    val job =
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                communityImagePermits.withPermit {
                    val bytes = repository.image(url)
                    val bitmap =
                        withContext(Dispatchers.Default) {
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                            require(bounds.outWidth in 1..8000 && bounds.outHeight in 1..8000)
                            val options =
                                BitmapFactory.Options().apply {
                                    var sample = 1
                                    val target = if (avatar) 128 else 1200
                                    while (bounds.outWidth / sample > target ||
                                        bounds.outHeight / sample > target
                                    ) {
                                        sample *= 2
                                    }
                                    inSampleSize = sample
                                }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                        }
                    if (bitmap != null) view.setImageBitmap(bitmap)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                view.contentDescription = getString(R.string.social_image_unavailable)
            }
        }
    view.setTag(R.id.community_image_job, job)
}

internal fun Fragment.showCommunityImage(url: String) {
    val image =
        ImageView(requireContext()).apply {
            adjustViewBounds = true
            contentDescription = getString(R.string.community_create_selected_photo)
            minimumHeight = dp(220)
        }
    communityImage(image, url)
    MaterialAlertDialogBuilder(requireContext()).setView(image).setPositiveButton(R.string.social_close, null).show()
}
