package com.tangkinhcac.app.data.local

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tangkinhcac.app.data.model.ProgressKind
import com.tangkinhcac.app.data.model.ReadingNote
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReadingNoteDatabaseTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val note = ReadingNote(1, "note", "book", "Book", "chapter", "Chapter", 0, 6, "quote", "Thought", 1)

    private fun open(name: String) =
        Room.databaseBuilder<TangKinhCacDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()

    @Test fun notesSurviveReopeningAndOnlyDeleteWithinTheirAccount() =
        runBlocking {
            val name = "notes-reopen-test.db"
            context.deleteDatabase(name)
            try {
                open(name).let { disk ->
                    try {
                        disk.readingNoteDao().upsert(note)
                        disk.readingNoteDao().upsert(note.copy(userId = 2, note = "Other account"))
                    } finally {
                        disk.close()
                    }
                }
                open(name).let { disk ->
                    try {
                        val dao = disk.readingNoteDao()
                        assertEquals(note, dao.get(1, "note"))
                        assertEquals(1, dao.observe(1, 20).first().size)
                        dao.upsert(note.copy(note = "Edited"))
                        assertEquals("Edited", dao.get(1, "note")?.note)
                        dao.delete(1, "note")
                        assertNull(dao.get(1, "note"))
                        assertEquals("Other account", dao.get(2, "note")?.note)
                    } finally {
                        disk.close()
                    }
                }
            } finally {
                context.deleteDatabase(name)
            }
        }

    @Test fun migrationFromVersionTwoKeepsReadingProgressAndAddsNotes() =
        runBlocking {
            val name = "notes-migration-test.db"
            context.deleteDatabase(name)
            val path = context.getDatabasePath(name)
            path.parentFile?.mkdirs()
            AndroidSQLiteDriver().open(path.absolutePath).use { connection ->
                listOf(
                    "CREATE TABLE cached_books (id TEXT NOT NULL, title TEXT NOT NULL, " +
                        "author TEXT NOT NULL, PRIMARY KEY(id))",
                    "CREATE TABLE book_progress (userId INTEGER NOT NULL, bookId TEXT NOT NULL, kind TEXT NOT NULL, " +
                        "title TEXT NOT NULL, chapterId TEXT NOT NULL, chapterTitle TEXT NOT NULL, " +
                        "chapterIndex INTEGER NOT NULL, chapterCount INTEGER NOT NULL, position INTEGER NOT NULL, " +
                        "duration INTEGER NOT NULL, fraction REAL NOT NULL, completed INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, speed REAL NOT NULL, PRIMARY KEY(userId, bookId, kind))",
                    "CREATE INDEX index_book_progress_userId_kind_updatedAt ON book_progress (userId, kind, updatedAt)",
                    "INSERT INTO book_progress VALUES (1, 'book', 'READING', 'Book', 'chapter', 'Chapter', " +
                        "0, 1, 6, 100, 0.06, 0, 1, 1.0)",
                    "PRAGMA user_version = 2",
                ).forEach { sql -> connection.prepare(sql).use { it.step() } }
            }
            try {
                open(name).let { migrated ->
                    try {
                        assertEquals(6L, migrated.bookProgressDao().get(1, "book", ProgressKind.READING)?.position)
                        migrated.readingNoteDao().upsert(note)
                        assertEquals(note, migrated.readingNoteDao().get(1, "note"))
                    } finally {
                        migrated.close()
                    }
                }
            } finally {
                context.deleteDatabase(name)
            }
        }
}
