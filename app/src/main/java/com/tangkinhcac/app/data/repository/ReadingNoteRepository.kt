package com.tangkinhcac.app.data.repository

import com.tangkinhcac.app.data.model.ReadingNote
import kotlinx.coroutines.flow.Flow

interface ReadingNoteRepository {
    suspend fun accountId(): Long

    fun observe(
        userId: Long,
        limit: Int,
    ): Flow<List<ReadingNote>>

    suspend fun get(
        userId: Long,
        id: String,
    ): ReadingNote?

    suspend fun save(note: ReadingNote)

    suspend fun delete(
        userId: Long,
        id: String,
    )
}
