package com.tangkinhcac.app.data.model

import androidx.room3.Entity
import androidx.room3.Index

enum class ProgressKind {
    READING,
    LISTENING,
}

@Entity(
    tableName = "book_progress",
    primaryKeys = ["userId", "bookId", "kind"],
    indices = [Index(value = ["userId", "kind", "updatedAt"])],
)
data class BookProgress(
    val userId: Long,
    val bookId: String,
    val kind: ProgressKind,
    val title: String,
    val chapterId: String,
    val chapterTitle: String,
    val chapterIndex: Int,
    val chapterCount: Int,
    val position: Long,
    val duration: Long,
    val fraction: Float,
    val completed: Boolean,
    val updatedAt: Long,
    val speed: Float = 1f,
    /** Narration voice of [chapterId]; null for reading or a human recording. */
    val voice: String? = null,
)
