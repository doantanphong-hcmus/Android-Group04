package com.tangkinhcac.app.data.local

import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.local.dao.ReadingNoteDao
import com.tangkinhcac.app.data.model.ReadingNote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalReadingNoteRepositoryTest {
    private val tokens =
        object : AuthTokenStore {
            override val token = "token"
            override var accountId: Long? = 1L

            override fun save(token: String) = true

            override fun clear() {
                accountId = null
            }
        }
    private val dao = FakeNoteDao()
    private val repository = LocalReadingNoteRepository(dao, tokens) { tokens.accountId ?: error("Signed out") }
    private val note = ReadingNote(1, "note", "book", "Book", "chapter", "Chapter", 0, 4, "passage", "My note", 1)

    @Test fun `editing replaces a note and a new repository sees the saved quote and position`() =
        runBlocking {
            repository.save(note)
            repository.save(note.copy(note = "Edited", updatedAt = 2))
            val reopened = LocalReadingNoteRepository(dao, tokens) { 1L }
            assertEquals(note.copy(note = "Edited", updatedAt = 2), reopened.get(1, "note"))
            assertEquals(1, reopened.observe(1, 20).first().size)
            reopened.delete(1, "note")
            assertNull(reopened.get(1, "note"))
        }

    @Test fun `identical note ids in different accounts stay separate`() =
        runBlocking {
            repository.save(note)
            tokens.accountId = 2L
            repository.save(note.copy(userId = 2, note = "Other account"))
            repository.delete(2, note.id)
            tokens.accountId = 1L
            assertEquals(note, repository.get(1, note.id))
        }

    @Test(expected = IllegalStateException::class)
    fun `stale account cannot change a saved note`() =
        runBlocking {
            repository.save(note)
            tokens.accountId = 2L
            repository.save(note.copy(note = "Wrong account"))
        }

    @Test(expected = IllegalStateException::class)
    fun `stale account cannot read another account note`() =
        runBlocking {
            repository.save(note)
            tokens.accountId = 2L
            repository.get(1, note.id)
            Unit
        }

    @Test(expected = IllegalArgumentException::class)
    fun `empty quote cannot be persisted`() = runBlocking { repository.save(note.copy(quote = " ")) }

    @Test fun `notes are paged newest first and a quote can be saved without commentary`() =
        runBlocking {
            repeat(25) { repository.save(note.copy(id = "$it", note = "", updatedAt = it.toLong())) }
            val page = repository.observe(1, 20).first()
            assertEquals(20, page.size)
            assertEquals("24", page.first().id)
            assertEquals("", page.first().note)
        }

    private class FakeNoteDao : ReadingNoteDao {
        private val entries = MutableStateFlow(emptyList<ReadingNote>())

        override fun observe(
            userId: Long,
            limit: Int,
        ) = entries.map { notes ->
            notes.filter { it.userId == userId }.sortedByDescending { it.updatedAt }.take(limit)
        }

        override suspend fun get(
            userId: Long,
            id: String,
        ) = entries.value.firstOrNull { it.userId == userId && it.id == id }

        override suspend fun upsert(note: ReadingNote) {
            entries.value = entries.value.filterNot { it.userId == note.userId && it.id == note.id } + note
        }

        override suspend fun delete(
            userId: Long,
            id: String,
        ) {
            entries.value = entries.value.filterNot { it.userId == userId && it.id == id }
        }
    }
}
