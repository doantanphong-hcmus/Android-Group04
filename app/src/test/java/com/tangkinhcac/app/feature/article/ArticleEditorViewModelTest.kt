package com.tangkinhcac.app.feature.article

import com.tangkinhcac.app.data.model.ArticleDraft
import com.tangkinhcac.app.data.repository.ArticleSource
import com.tangkinhcac.app.data.repository.CommunityError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleEditorViewModelTest {
    private val repository = FakeArticleRepository()
    private val viewModel = ArticleEditorViewModel(repository, clock = { 1 })
    private val state get() = viewModel.state.value
    private val words = "chữ ".repeat(50)

    private fun write() {
        viewModel.title("  Một tiêu đề đủ dài ")
        viewModel.body("$words\n![Hình](in.png)")
        viewModel.cover("cover.jpg")
    }

    @Test
    fun `publishing uploads pictures once, renames them, and clears the draft`() {
        write()
        viewModel.publish()
        assertEquals(listOf("upload cover.jpg", "upload in.png", "publish "), repository.asked)
        val input = repository.inputs.single().second
        assertEquals("Một tiêu đề đủ dài", input.title)
        assertEquals("server-cover.jpg", input.coverImage)
        assertTrue(input.body.endsWith("![Hình](server-in.png)"))
        assertEquals(99L, state.publishedId)
        assertTrue(repository.draft().isEmpty)
    }

    @Test
    fun `a lost answer keeps the draft and retries with the same key and uploads`() {
        write()
        repository.fail("publish", CommunityError.NETWORK)
        viewModel.publish()
        assertFalse(state.publishing)
        assertEquals(CommunityError.NETWORK, state.notice?.failure?.reason)
        // Also when the app was closed in between.
        ArticleEditorViewModel(repository).publish()
        assertEquals(2, repository.asked.count { it.startsWith("upload") })
        assertEquals(repository.inputs[0], repository.inputs[1])
    }

    @Test
    fun `the chosen audience is kept in the draft, sent, and starts over afterwards`() {
        write()
        viewModel.setPrivate(true)
        assertTrue(repository.draft().isPrivate)
        viewModel.publish()
        assertTrue(
            repository.inputs
                .single()
                .second.isPrivate,
        )
        assertFalse(repository.draft().isPrivate)
    }

    @Test
    fun `changed text gets a new key`() {
        write()
        repository.fail("publish", CommunityError.NETWORK)
        viewModel.publish()
        viewModel.subtitle("Khác")
        viewModel.publish()
        assertNotEquals(repository.inputs[0].first, repository.inputs[1].first)
    }

    @Test
    fun `refused pictures are uploaded again on retry`() {
        write()
        repository.fail("publish", CommunityError.VALIDATION, setOf("body"))
        viewModel.publish()
        viewModel.publish()
        assertEquals(4, repository.asked.count { it.startsWith("upload") })
        assertEquals(99L, state.publishedId)
    }

    @Test
    fun `a second tap and edits are ignored while publishing`() {
        write()
        repository.hold = true
        viewModel.publish()
        viewModel.publish()
        viewModel.title("Tiêu đề khác hẳn")
        viewModel.discard()
        repository.release()
        assertEquals(1, repository.inputs.size)
        assertEquals("Một tiêu đề đủ dài", repository.inputs[0].second.title)
    }

    @Test
    fun `invalid drafts are never sent`() {
        fun errorFor(draft: ArticleDraft): ArticleEditorUiState.Error? {
            repository.saveDraft(draft)
            return ArticleEditorViewModel(repository)
                .apply { publish() }
                .state.value.error
        }
        val valid = ArticleDraft(title = "Một tiêu đề đủ dài", body = words)
        val pictures = (1..21).joinToString("\n") { "![]($it.png)" }
        assertEquals(ArticleEditorUiState.Error.TITLE_TOO_SHORT, errorFor(valid.copy(title = "Ngắn")))
        assertEquals(ArticleEditorUiState.Error.BODY_TOO_SHORT, errorFor(valid.copy(body = "Ngắn")))
        assertEquals(ArticleEditorUiState.Error.BODY_TOO_LONG, errorFor(valid.copy(body = "chữ ".repeat(12_501))))
        assertEquals(ArticleEditorUiState.Error.TOO_MANY_IMAGES, errorFor(valid.copy(body = "$words\n$pictures")))
        assertEquals(ArticleEditorUiState.Error.IMAGE, errorFor(valid.copy(coverFile = "lost.png")))
        assertTrue(repository.asked.isEmpty())
    }

    private fun editor(mine: Boolean = true): ArticleEditorViewModel {
        val article =
            testArticle(5).copy(
                title = "Một tiêu đề đủ dài",
                body = "$words\n![Hình](old.png)",
                images = mapOf("old.png" to "http://host/old"),
                coverImage = "cover.png",
                coverUrl = "http://host/cover",
                mine = mine,
            )
        repository.pages[ArticleSource.LATEST] = listOf(listOf(article))
        return ArticleEditorViewModel(repository, 5)
    }

    @Test
    fun `editing keeps published pictures, uploads new ones, and leaves the draft alone`() {
        viewModel.title("Nháp của bài khác")
        val editor = editor()
        editor.publish()
        assertTrue("nothing changed, nothing sent", repository.inputs.isEmpty())
        editor.body("$words\n![Hình](old.png)\n![Hình](new.png)")
        repository.fail("update", CommunityError.VALIDATION, setOf("body"))
        editor.publish()
        assertTrue(editor.state.value.changed)
        editor.publish()
        val (id, input) = repository.inputs.last()
        assertEquals("5", id)
        assertEquals("cover.png", input.coverImage)
        assertTrue(input.body.endsWith("![Hình](old.png)\n![Hình](server-new.png)"))
        assertEquals(setOf("upload new.png"), repository.asked.filter { it.startsWith("upload") }.toSet())
        assertEquals(5L, editor.state.value.publishedId)
        assertEquals("Nháp của bài khác", repository.draft().title)
    }

    @Test
    fun `someone else's article cannot be edited`() {
        val editor = editor(mine = false)
        assertEquals(
            CommunityError.FORBIDDEN,
            editor.state.value.loadFailure
                ?.reason,
        )
        editor.title("Một tiêu đề khác hẳn")
        editor.publish()
        assertTrue(repository.inputs.isEmpty())
    }
}
