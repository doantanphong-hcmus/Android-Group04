package com.tangkinhcac.app.data.repository

import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface ProgressRepository {
    val hasSaveError: StateFlow<Boolean>

    suspend fun accountId(): Long

    suspend fun get(
        userId: Long,
        bookId: String,
        kind: ProgressKind,
    ): BookProgress?

    fun observe(
        userId: Long,
        kind: ProgressKind,
        limit: Int,
    ): Flow<List<BookProgress>>

    fun save(progress: BookProgress)
}
