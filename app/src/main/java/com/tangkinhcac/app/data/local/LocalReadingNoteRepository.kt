package com.tangkinhcac.app.data.local

import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.local.dao.ReadingNoteDao
import com.tangkinhcac.app.data.model.ReadingNote
import com.tangkinhcac.app.data.repository.ReadingNoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// shortcut: notes are local to this device; add synchronization when the server exposes an annotation API.
class LocalReadingNoteRepository(
    private val dao: ReadingNoteDao,
    private val tokens: AuthTokenStore,
    private val account: suspend () -> Long,
) : ReadingNoteRepository {
    override suspend fun accountId(): Long = account().also { checkAccount(it) }

    override fun observe(
        userId: Long,
        limit: Int,
    ): Flow<List<ReadingNote>> {
        checkAccount(userId)
        return dao.observe(userId, limit).map { entries ->
            checkAccount(userId)
            entries
        }
    }

    override suspend fun get(
        userId: Long,
        id: String,
    ): ReadingNote? {
        checkAccount(userId)
        return dao.get(userId, id).also { checkAccount(userId) }
    }

    override suspend fun save(note: ReadingNote) {
        checkAccount(note.userId)
        require(note.id.isNotBlank() && note.bookId.isNotBlank())
        require(note.chapterIndex >= 0 && note.startOffset >= 0)
        require(note.quote.isNotBlank() && note.quote.length <= 20000)
        require(note.note.length <= 4000)
        dao.upsert(note)
    }

    override suspend fun delete(
        userId: Long,
        id: String,
    ) {
        checkAccount(userId)
        dao.delete(userId, id)
    }

    private fun checkAccount(userId: Long) {
        check(userId > 0 && tokens.accountId == userId)
    }
}
