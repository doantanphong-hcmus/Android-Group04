package com.tangkinhcac.app.data.repository

import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.content.edit
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleDraft
import com.tangkinhcac.app.data.model.ArticleInput
import com.tangkinhcac.app.data.model.CommunityProfile
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal class BackendArticleRepository(
    private val context: Context,
    private val service: ArticleService,
    private val community: CommunityRepository,
    private val accountId: () -> Long?,
) : ArticleRepository,
    ArticleService by service {
    // The draft belongs to the signed-in account, like reading notes.
    private val prefs get() = context.getSharedPreferences("articles_${accountId() ?: 0}", Context.MODE_PRIVATE)
    private val imageDir get() = File(context.filesDir, "article_images").apply { mkdirs() }

    override var changes = 0
        private set

    override fun update(
        id: Long,
        input: ArticleInput,
        done: (CommunityResult<Article>) -> Unit,
    ) = service.update(id, input) { result ->
        if (result is CommunityResult.Success) changes++
        done(result)
    }

    override fun setPrivate(
        id: Long,
        private: Boolean,
        done: (CommunityResult<Article>) -> Unit,
    ) = service.setPrivate(id, private) { result ->
        if (result is CommunityResult.Success) changes++
        done(result)
    }

    override fun delete(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    ) = service.delete(id) { result ->
        // Already gone, for example when the answer to an earlier attempt was lost.
        val gone = result is CommunityResult.Failure && result.reason == CommunityError.NOT_FOUND
        val outcome = if (gone) CommunityResult.Success(Unit) else result
        if (outcome is CommunityResult.Success) changes++
        done(outcome)
    }

    override fun follow(
        authorId: Long,
        enabled: Boolean,
        done: (CommunityResult<CommunityProfile>) -> Unit,
    ) = community.follow(authorId, enabled, done)

    // shortcut: wins over the server until the app restarts, so reading on a second device meanwhile shows late.
    private val progress = mutableMapOf<Pair<Long?, Long>, Int>()

    override fun progress(article: Article): Int = progress[accountId() to article.id] ?: article.progress

    override fun saveProgress(
        articleId: Long,
        percent: Int,
        done: (CommunityResult<Unit>) -> Unit,
    ) {
        progress[accountId() to articleId] = percent
        service.saveProgress(articleId, percent, done)
    }

    override fun draft(): ArticleDraft {
        val json = prefs.getString(KEY_DRAFT, null)?.let(::JSONObject) ?: return ArticleDraft()
        val uploads = json.optJSONObject("uploads") ?: JSONObject()
        return ArticleDraft(
            title = json.optString("title"),
            subtitle = json.optString("subtitle"),
            body = json.optString("body"),
            coverFile = json.optString("cover_file").ifEmpty { null },
            isPrivate = json.optBoolean("private"),
            savedAt = json.optLong("saved_at"),
            publishKey = json.optString("publish_key").ifEmpty { null },
            uploads = uploads.keys().asSequence().associateWith(uploads::getString),
        )
    }

    override fun saveDraft(draft: ArticleDraft) {
        val json =
            JSONObject()
                .put("title", draft.title)
                .put("subtitle", draft.subtitle)
                .put("body", draft.body)
                .put("cover_file", draft.coverFile.orEmpty())
                .put("private", draft.isPrivate)
                .put("saved_at", draft.savedAt)
                .put("publish_key", draft.publishKey.orEmpty())
                .put("uploads", JSONObject(draft.uploads))
        // apply runs on every keystroke; Android flushes pending applies before the activity stops.
        prefs.edit { putString(KEY_DRAFT, json.toString()) }
    }

    // shortcut: pictures stay after publishing or discarding, delete unused ones if storage becomes a concern.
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

    private companion object {
        const val KEY_DRAFT = "draft"
        const val KEY_TEXT_SIZE = "reader_text_size"
        const val DEFAULT_TEXT_SIZE = 18
        const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        val IMAGE_NAME = Regex("""^[A-Za-z0-9-]+\.(jpg|png|webp)$""")
    }
}
