package com.tangkinhcac.app.data.model

import androidx.room3.Entity
import androidx.room3.Index

@Entity(
    tableName = "reading_notes",
    primaryKeys = ["userId", "id"],
    indices = [Index(value = ["userId", "updatedAt"])],
)
data class ReadingNote(
    val userId: Long,
    val id: String,
    val bookId: String,
    val bookTitle: String,
    val chapterId: String,
    val chapterTitle: String,
    val chapterIndex: Int,
    val startOffset: Int,
    val quote: String,
    val note: String,
    val updatedAt: Long,
)
