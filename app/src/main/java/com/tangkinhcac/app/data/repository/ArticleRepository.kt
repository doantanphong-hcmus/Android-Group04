package com.tangkinhcac.app.data.repository

import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.ArticleDraft
import com.tangkinhcac.app.data.model.CommentReportReason
import java.io.File

// shortcut: calls are synchronous because articles are local seed data; move to callbacks with a server gateway.
interface ArticleRepository {
    fun articles(): List<Article>

    fun article(id: String): Article?

    fun draft(): ArticleDraft

    fun saveDraft(draft: ArticleDraft)

    fun publish(
        draft: ArticleDraft,
        author: String,
    ): Article

    /** Stores a validated picture and returns the name articles refer to it by. */
    fun saveImage(bytes: ByteArray): String

    fun imageFile(name: String): File?

    var readerTextSize: Int

    /** Newest first, without the ones the reader reported. */
    fun comments(articleId: String): List<ArticleComment>

    fun addComment(
        articleId: String,
        author: String,
        body: String,
    ): ArticleComment

    /** [vote] is 1 (like), -1 (dislike) or 0 to take it back. */
    fun vote(
        commentId: String,
        vote: Int,
    )

    fun report(
        commentId: String,
        reason: CommentReportReason,
        detail: String,
    )

    /** Article id to percent read (0-100), most recently opened first. */
    fun readingProgress(): Map<String, Int>

    fun saveProgress(
        articleId: String,
        percent: Int,
    )

    /** Writers the reader follows, by name. */
    fun followedAuthors(): Set<String>

    fun setFollowing(
        author: String,
        following: Boolean,
    )
}
