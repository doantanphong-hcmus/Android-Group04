package com.tangkinhcac.app.feature.community

import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.CommunityAuthor
import com.tangkinhcac.app.data.repository.CommunityError
import kotlinx.coroutines.launch

internal fun Fragment.communityFollowBadge(
    button: ImageButton,
    author: CommunityAuthor,
    viewerId: Long?,
    model: CommunityFollowViewModel,
) {
    button.isVisible = viewerId != null && viewerId != author.id
    if (!button.isVisible) return
    var previous: Boolean? = null
    val job =
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    val following = state.following[author.id] == true
                    button.isEnabled = author.id !in state.busy && !following
                    button.contentDescription =
                        getString(
                            if (following) R.string.community_author_followed else R.string.community_follow_author,
                            author.fullName,
                        )
                    if (previous != following) {
                        button.setImageResource(
                            if (following) R.drawable.ic_community_check else R.drawable.ic_community_follow_add,
                        )
                        if (previous != null) {
                            button.animate().cancel()
                            button.alpha = 0f
                            button.scaleX = 0.85f
                            button.scaleY = 0.85f
                            button
                                .animate()
                                .alpha(1f)
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(180)
                                .setInterpolator(DecelerateInterpolator())
                                .start()
                        }
                        previous = following
                    }
                    button
                        .animate()
                        .alpha(if (author.id in state.busy) 0.55f else 1f)
                        .setDuration(180)
                        .start()
                }
            }
        }
    button.setTag(R.id.community_follow_job, job)
    button.setOnClickListener {
        button.isEnabled = false
        button
            .animate()
            .scaleX(0.92f)
            .scaleY(0.92f)
            .setDuration(90)
            .withEndAction {
                button
                    .animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(120)
                    .start()
            }.start()
        model.follow(author.id) { failure ->
            if (failure == null || !isAdded || !button.isAttachedToWindow) return@follow
            button.isEnabled = true
            button
                .animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(120)
                .start()
            val message =
                when (failure.reason) {
                    CommunityError.NETWORK -> getString(R.string.social_error_network)
                    CommunityError.SIGN_IN -> getString(R.string.social_error_sign_in)
                    CommunityError.FORBIDDEN -> getString(R.string.social_error_forbidden)
                    CommunityError.RATE_LIMIT ->
                        getString(
                            R.string.social_error_rate,
                            failure.retryAfterSeconds.toString(),
                        )
                    else -> getString(R.string.social_error_server)
                }
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
        }
    }
}
