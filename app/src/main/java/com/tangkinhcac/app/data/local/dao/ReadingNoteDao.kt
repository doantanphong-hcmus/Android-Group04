package com.tangkinhcac.app.data.local.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.tangkinhcac.app.data.model.ReadingNote
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingNoteDao {
    @Query("SELECT * FROM reading_notes WHERE userId = :userId ORDER BY updatedAt DESC, id ASC LIMIT :limit")
    fun observe(
        userId: Long,
        limit: Int,
    ): Flow<List<ReadingNote>>

    @Query("SELECT * FROM reading_notes WHERE userId = :userId AND id = :id")
    suspend fun get(
        userId: Long,
        id: String,
    ): ReadingNote?

    @Upsert
    suspend fun upsert(note: ReadingNote)

    @Query("DELETE FROM reading_notes WHERE userId = :userId AND id = :id")
    suspend fun delete(
        userId: Long,
        id: String,
    )
}
