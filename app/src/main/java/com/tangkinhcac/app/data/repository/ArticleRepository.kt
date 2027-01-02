package com.tangkinhcac.app.data.repository

import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleAuthor
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.ArticleDraft
import com.tangkinhcac.app.data.model.ArticleInput
import com.tangkinhcac.app.data.model.CommentReportReason
import com.tangkinhcac.app.data.model.CommunityPage
import com.tangkinhcac.app.data.model.CommunityProfile
import java.io.File

enum class ArticleSource { LATEST, FOLLOWING, SEARCH }

/** Operations the server answers; failures follow the Community contract. */
interface ArticleService {
    /** [query] only matters to [ArticleSource.SEARCH]. */
    fun articles(
        source: ArticleSource,
        query: String,
        page: Int,
        done: (CommunityResult<CommunityPage<Article>>) -> Unit,
    )

    fun featured(done: (CommunityResult<List<Article>>) -> Unit)

    /** Writers matching [query], or the ones worth following when it is null. */
    fun writers(
        query: String?,
        done: (CommunityResult<List<ArticleAuthor>>) -> Unit,
    )

    fun article(
        id: Long,
        done: (CommunityResult<Article>) -> Unit,
    )

    /** Returns the name the server refers to the picture by. */
    fun uploadImage(
        file: File,
        done: (CommunityResult<String>) -> Unit,
    )

    /** Sending the same [key] again returns the first article instead of publishing twice. */
    fun publish(
        input: ArticleInput,
        key: String,
        done: (CommunityResult<Article>) -> Unit,
    )

    /** Replaces the text and pictures of the reader's own article; a cover left out is removed. */
    fun update(
        id: Long,
        input: ArticleInput,
        done: (CommunityResult<Article>) -> Unit,
    )

    /** Hides the reader's own article from everyone else, or shows it again. */
    fun setPrivate(
        id: Long,
        private: Boolean,
        done: (CommunityResult<Article>) -> Unit,
    )

    /** Deletes the reader's own article. */
    fun delete(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    )

    /** Ranked by the server, the reader's own first. */
    fun comments(
        articleId: Long,
        page: Int,
        done: (CommunityResult<CommunityPage<ArticleComment>>) -> Unit,
    )

    fun addComment(
        articleId: Long,
        body: String,
        done: (CommunityResult<ArticleComment>) -> Unit,
    )

    /** [vote] is 1 (like), -1 (dislike) or 0 to take it back. */
    fun vote(
        commentId: Long,
        vote: Int,
        done: (CommunityResult<ArticleComment>) -> Unit,
    )

    fun report(
        commentId: Long,
        reason: CommentReportReason,
        detail: String,
        done: (CommunityResult<Unit>) -> Unit,
    )

    fun saveProgress(
        articleId: Long,
        percent: Int,
        done: (CommunityResult<Unit>) -> Unit,
    )
}

/** Articles from the server, plus the draft and reading preferences kept on this device. */
interface ArticleRepository : ArticleService {
    /** Grows when the reader edits, hides or deletes an article, so lists loaded before know they are out of date. */
    val changes: Int

    fun follow(
        authorId: Long,
        enabled: Boolean,
        done: (CommunityResult<CommunityProfile>) -> Unit,
    )

    /** Percent read, including what the server has not been told or has not answered yet. */
    fun progress(article: Article): Int

    fun draft(): ArticleDraft

    fun saveDraft(draft: ArticleDraft)

    /** Stores a validated picture for the draft and returns the name its text refers to it by. */
    fun saveImage(bytes: ByteArray): String

    fun imageFile(name: String): File?

    var readerTextSize: Int
}
