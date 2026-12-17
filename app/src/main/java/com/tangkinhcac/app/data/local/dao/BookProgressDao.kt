package com.tangkinhcac.app.data.local.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import kotlinx.coroutines.flow.Flow

@Dao
interface BookProgressDao {
    @Query("SELECT * FROM book_progress WHERE userId = :userId AND bookId = :bookId AND kind = :kind")
    suspend fun get(
        userId: Long,
        bookId: String,
        kind: ProgressKind,
    ): BookProgress?

    @Query(
        "SELECT * FROM book_progress WHERE userId = :userId AND kind = :kind " +
            "ORDER BY updatedAt DESC, bookId ASC LIMIT :limit",
    )
    fun observe(
        userId: Long,
        kind: ProgressKind,
        limit: Int,
    ): Flow<List<BookProgress>>

    @Upsert
    suspend fun upsert(progress: BookProgress)
}
