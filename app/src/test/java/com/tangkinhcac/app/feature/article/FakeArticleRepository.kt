package com.tangkinhcac.app.feature.article

import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleAuthor
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.ArticleDraft
import com.tangkinhcac.app.data.model.ArticleInput
import com.tangkinhcac.app.data.model.CommentReportReason
import com.tangkinhcac.app.data.model.CommunityAuthor
import com.tangkinhcac.app.data.model.CommunityPage
import com.tangkinhcac.app.data.model.CommunityProfile
import com.tangkinhcac.app.data.repository.ArticleRepository
import com.tangkinhcac.app.data.repository.ArticleSource
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityResult
import java.io.File

/** Answers at once unless [hold] is set; then [release] answers what was asked meanwhile. */
internal class FakeArticleRepository : ArticleRepository {
    val pages = mutableMapOf<ArticleSource, List<List<Article>>>()
    var featured = emptyList<Article>()
    var writers = emptyList<ArticleAuthor>()
    var commentPages = listOf(emptyList<ArticleComment>())
    val asked = mutableListOf<String>()
    val inputs = mutableListOf<Pair<String, ArticleInput>>()

    /** Failures by call name, used up one at a time. */
    val failures = mutableMapOf<String, CommunityResult.Failure>()
    var hold = false
    private val held = mutableListOf<() -> Unit>()
    private var draft = ArticleDraft()
    override var readerTextSize = 18
    override var changes = 0

    fun fail(
        call: String,
        reason: CommunityError,
        fields: Set<String> = emptySet(),
    ) {
        failures[call] = CommunityResult.Failure(reason, fields)
    }

    fun release() {
        hold = false
        held.toList().also { held.clear() }.forEach { it() }
    }

    private fun <T> answer(
        call: String,
        detail: Any?,
        done: (CommunityResult<T>) -> Unit,
        value: () -> T,
    ) {
        asked += "$call $detail"
        val result = failures.remove(call) ?: CommunityResult.Success(value())
        if (hold) held += { done(result) } else done(result)
    }

    override fun articles(
        source: ArticleSource,
        query: String,
        page: Int,
        done: (CommunityResult<CommunityPage<Article>>) -> Unit,
    ) = answer("articles", "$source $query $page", done) {
        val all = pages[source] ?: listOf(emptyList())
        CommunityPage(all[page - 1], page, all.size)
    }

    override fun featured(done: (CommunityResult<List<Article>>) -> Unit) = answer("featured", "", done) { featured }

    override fun writers(
        query: String?,
        done: (CommunityResult<List<ArticleAuthor>>) -> Unit,
    ) = answer("writers", query, done) { writers }

    override fun article(
        id: Long,
        done: (CommunityResult<Article>) -> Unit,
    ) = answer("article", id, done) {
        pages.values
            .flatten()
            .flatten()
            .first { it.id == id }
    }

    override fun uploadImage(
        file: File,
        done: (CommunityResult<String>) -> Unit,
    ) = answer("upload", file.name, done) { "server-${file.name}" }

    override fun publish(
        input: ArticleInput,
        key: String,
        done: (CommunityResult<Article>) -> Unit,
    ) {
        inputs += key to input
        answer("publish", "", done) { testArticle(99) }
    }

    override fun comments(
        articleId: Long,
        page: Int,
        done: (CommunityResult<CommunityPage<ArticleComment>>) -> Unit,
    ) = answer("comments", page, done) { CommunityPage(commentPages[page - 1], page, commentPages.size) }

    override fun addComment(
        articleId: Long,
        body: String,
        done: (CommunityResult<ArticleComment>) -> Unit,
    ) = answer("addComment", body, done) { testComment(50, mine = true) }

    override fun vote(
        commentId: Long,
        vote: Int,
        done: (CommunityResult<ArticleComment>) -> Unit,
    ) = answer("vote", "$commentId $vote", done) { testComment(commentId, vote = vote) }

    override fun report(
        commentId: Long,
        reason: CommentReportReason,
        detail: String,
        done: (CommunityResult<Unit>) -> Unit,
    ) = answer("report", commentId, done) { }

    override fun saveProgress(
        articleId: Long,
        percent: Int,
        done: (CommunityResult<Unit>) -> Unit,
    ) = answer("progress", percent, done) { }

    override fun update(
        id: Long,
        input: ArticleInput,
        done: (CommunityResult<Article>) -> Unit,
    ) {
        inputs += "$id" to input
        answer("update", id, done) { testArticle(id) }
    }

    override fun setPrivate(
        id: Long,
        private: Boolean,
        done: (CommunityResult<Article>) -> Unit,
    ) = answer("setPrivate", "$id $private", done) { testArticle(id).copy(isPrivate = private) }

    override fun delete(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    ) = answer("delete", id, done) { }

    override fun follow(
        authorId: Long,
        enabled: Boolean,
        done: (CommunityResult<CommunityProfile>) -> Unit,
    ) = answer("follow", "$authorId $enabled", done) {
        CommunityProfile(CommunityAuthor(authorId, "w", "W"), 1, 0, enabled)
    }

    override fun progress(article: Article) = article.progress

    override fun draft() = draft

    override fun saveDraft(draft: ArticleDraft) {
        this.draft = draft
    }

    override fun saveImage(bytes: ByteArray) = error("unused")

    override fun imageFile(name: String): File? = File(name).takeIf { !name.startsWith("lost") }
}

internal fun testArticle(
    id: Long,
    progress: Int = 0,
    comments: Int = 0,
) = Article(
    id,
    "Title $id",
    "",
    "",
    1,
    ArticleAuthor(7, "W", 1, false),
    0,
    body = "Body",
    comments = comments,
    progress = progress,
)

internal fun testComment(
    id: Long,
    mine: Boolean = false,
    vote: Int = 0,
) = ArticleComment(id, CommunityAuthor(8, "r", "R"), "B", 0, mine, myVote = vote)
