package com.tangkinhcac.app.data.local

import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.content.edit
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.ArticleDraft
import com.tangkinhcac.app.data.model.CommentReportReason
import com.tangkinhcac.app.data.repository.ArticleRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

// shortcut: articles live on this device (seed plus the reader's own); replace with a gateway once the API ships.
class LocalArticleRepository(
    private val context: Context,
    private val accountId: () -> Long?,
) : ArticleRepository {
    private val seedJson: List<JSONObject> by lazy {
        val json =
            context.resources
                .openRawResource(R.raw.articles_seed)
                .bufferedReader()
                .use { it.readText() }
        JSONArray(json).let { array -> List(array.length()) { array.getJSONObject(it) } }
    }
    private val seed: List<Article> by lazy { seedJson.map { it.toArticle(mine = false) } }
    private val seedComments: Map<String, List<ArticleComment>> by lazy {
        seedJson.associate { article ->
            val id = article.getString("id")
            id to (article.optJSONArray("comments") ?: JSONArray()).toComments(mine = false, seedPrefix = "seed:$id:")
        }
    }

    // Drafts and published articles belong to the signed-in account, like reading notes.
    private val prefs get() = context.getSharedPreferences("articles_${accountId() ?: 0}", Context.MODE_PRIVATE)
    private val imageDir get() = File(context.filesDir, "article_images").apply { mkdirs() }

    override fun articles(): List<Article> = (mine() + seed).sortedByDescending { it.publishedAt }

    override fun article(id: String): Article? = articles().firstOrNull { it.id == id }

    override fun draft(): ArticleDraft {
        val json = prefs.getString(KEY_DRAFT, null)?.let(::JSONObject) ?: return ArticleDraft()
        return ArticleDraft(
            title = json.optString("title"),
            subtitle = json.optString("subtitle"),
            body = json.optString("body"),
            coverFile = json.optString("cover_file").ifEmpty { null },
            savedAt = json.optLong("saved_at"),
        )
    }

    override fun saveDraft(draft: ArticleDraft) {
        val json =
            JSONObject()
                .put("title", draft.title)
                .put("subtitle", draft.subtitle)
                .put("body", draft.body)
                .put("cover_file", draft.coverFile.orEmpty())
                .put("saved_at", draft.savedAt)
        // apply runs on every keystroke; Android flushes pending applies before the activity stops.
        prefs.edit { putString(KEY_DRAFT, json.toString()) }
    }

    override fun publish(
        draft: ArticleDraft,
        author: String,
    ): Article {
        require(draft.title.isNotBlank() && draft.body.isNotBlank())
        val article =
            Article(
                id = "mine-" + UUID.randomUUID(),
                title = draft.title.trim(),
                subtitle = draft.subtitle.trim(),
                author = author,
                publishedAt = System.currentTimeMillis(),
                body = draft.body.trim(),
                coverFile = draft.coverFile,
                mine = true,
            )
        val published = JSONArray(prefs.getString(KEY_PUBLISHED, "[]")).put(article.toJson())
        // Commit before the editor navigates away so the reader always finds the new article.
        prefs.edit(commit = true) {
            putString(KEY_PUBLISHED, published.toString())
            remove(KEY_DRAFT)
        }
        return article
    }

    override fun saveImage(bytes: ByteArray): String {
        require(bytes.size <= MAX_IMAGE_BYTES)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth in 1..8000 && bounds.outHeight in 1..8000)
        val extension =
            when (bounds.outMimeType) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> throw IllegalArgumentException("unsupported image")
            }
        val name = "${UUID.randomUUID()}.$extension"
        File(imageDir, name).writeBytes(bytes)
        return name
    }

    override fun imageFile(name: String): File? =
        name.takeIf { IMAGE_NAME.matches(it) }?.let { File(imageDir, it) }?.takeIf(File::isFile)

    override var readerTextSize: Int
        get() = prefs.getInt(KEY_TEXT_SIZE, DEFAULT_TEXT_SIZE)
        set(value) {
            prefs.edit { putInt(KEY_TEXT_SIZE, value) }
        }

    override fun comments(articleId: String): List<ArticleComment> {
        val mine = JSONObject(prefs.getString(KEY_COMMENTS, "{}")).optJSONArray(articleId) ?: JSONArray()
        val votes = JSONObject(prefs.getString(KEY_VOTES, "{}"))
        val reported = JSONObject(prefs.getString(KEY_REPORTS, "{}"))
        return (mine.toComments(mine = true) + seedComments[articleId].orEmpty())
            .filterNot { reported.has(it.id) }
            .map { comment ->
                val vote = votes.optInt(comment.id)
                comment.copy(
                    likes = comment.likes + if (vote == 1) 1 else 0,
                    dislikes = comment.dislikes + if (vote == -1) 1 else 0,
                    myVote = vote,
                )
            }.sortedByDescending { it.createdAt }
    }

    override fun vote(
        commentId: String,
        vote: Int,
    ) {
        require(vote in -1..1)
        val votes = JSONObject(prefs.getString(KEY_VOTES, "{}"))
        if (vote == 0) votes.remove(commentId) else votes.put(commentId, vote)
        prefs.edit { putString(KEY_VOTES, votes.toString()) }
    }

    // shortcut: reports stay on this device and only hide the comment for the reporter; send them once moderation ships.
    override fun report(
        commentId: String,
        reason: CommentReportReason,
        detail: String,
    ) {
        require(detail.length <= MAX_REPORT_DETAIL)
        val reports = JSONObject(prefs.getString(KEY_REPORTS, "{}"))
        reports.put(commentId, JSONObject().put("reason", reason.name).put("detail", detail))
        prefs.edit { putString(KEY_REPORTS, reports.toString()) }
    }

    override fun addComment(
        articleId: String,
        author: String,
        body: String,
    ): ArticleComment {
        require(body.isNotBlank() && body.length <= MAX_COMMENT_LENGTH)
        val comment =
            ArticleComment("mine:" + UUID.randomUUID(), author, body.trim(), System.currentTimeMillis(), mine = true)
        val all = JSONObject(prefs.getString(KEY_COMMENTS, "{}"))
        val list = (all.optJSONArray(articleId) ?: JSONArray()).put(comment.toJson())
        prefs.edit { putString(KEY_COMMENTS, all.put(articleId, list).toString()) }
        return comment
    }

    override fun readingProgress(): Map<String, Int> {
        val array = JSONArray(prefs.getString(KEY_PROGRESS, "[]"))
        return List(array.length()) { array.getJSONObject(it) }
            .associate { it.getString("id") to it.getInt("percent") }
    }

    override fun saveProgress(
        articleId: String,
        percent: Int,
    ) {
        val entries =
            listOf(articleId to percent.coerceIn(0, 100)) +
                readingProgress().filterKeys { it != articleId }.toList()
        val array = JSONArray()
        entries.take(MAX_PROGRESS_ENTRIES).forEach { (id, value) ->
            array.put(JSONObject().put("id", id).put("percent", value))
        }
        prefs.edit { putString(KEY_PROGRESS, array.toString()) }
    }

    override fun followedAuthors(): Set<String> = prefs.getStringSet(KEY_FOLLOWING, null).orEmpty().toSet()

    override fun setFollowing(
        author: String,
        following: Boolean,
    ) {
        val authors = if (following) followedAuthors() + author else followedAuthors() - author
        prefs.edit { putStringSet(KEY_FOLLOWING, authors) }
    }

    private fun ArticleComment.toJson() =
        JSONObject()
            .put("id", id)
            .put("author", author)
            .put("body", body)
            .put("created_at", createdAt)

    /** Seed comments have no id in the file, so their place in it names them. */
    private fun JSONArray.toComments(
        mine: Boolean,
        seedPrefix: String? = null,
    ) = List(length()) { index ->
        val json = getJSONObject(index)
        val createdAt = json.getLong("created_at")
        ArticleComment(
            id = seedPrefix?.let { it + index } ?: json.optString("id").ifEmpty { "mine:$createdAt" },
            author = json.getString("author"),
            body = json.getString("body"),
            createdAt = createdAt,
            mine = mine,
            likes = json.optInt("likes"),
            dislikes = json.optInt("dislikes"),
        )
    }

    private fun mine(): List<Article> =
        JSONArray(prefs.getString(KEY_PUBLISHED, "[]")).let { array ->
            List(array.length()) { array.getJSONObject(it).toArticle(mine = true) }
        }

    private fun Article.toJson() =
        JSONObject()
            .put("id", id)
            .put("title", title)
            .put("subtitle", subtitle)
            .put("author", author)
            .put("published_at", publishedAt)
            .put("body", body)
            .put("cover_file", coverFile.orEmpty())

    private fun JSONObject.toArticle(mine: Boolean) =
        Article(
            id = getString("id"),
            title = getString("title"),
            subtitle = optString("subtitle"),
            author = getString("author"),
            publishedAt = getLong("published_at"),
            body = getString("body"),
            coverFile = optString("cover_file").ifEmpty { null },
            featured = optBoolean("featured"),
            mine = mine,
        )

    private companion object {
        const val KEY_DRAFT = "draft"
        const val KEY_PUBLISHED = "published"
        const val KEY_TEXT_SIZE = "reader_text_size"
        const val KEY_COMMENTS = "comments"
        const val KEY_PROGRESS = "progress"
        const val KEY_FOLLOWING = "following"
        const val KEY_VOTES = "comment_votes"
        const val KEY_REPORTS = "comment_reports"
        const val MAX_PROGRESS_ENTRIES = 50
        const val DEFAULT_TEXT_SIZE = 18
        const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        const val MAX_COMMENT_LENGTH = 1000
        const val MAX_REPORT_DETAIL = 500
        val IMAGE_NAME = Regex("""^[A-Za-z0-9-]+\.(jpg|png|webp)$""")
    }
}
