package com.tangkinhcac.app.data.local

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tangkinhcac.app.data.local.entity.CachedBookEntity
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TangKinhCacDatabaseTest {
    private lateinit var database: TangKinhCacDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database =
            Room
                .inMemoryDatabaseBuilder<TangKinhCacDatabase>(context.applicationContext)
                .setDriver(AndroidSQLiteDriver())
                .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun cachedBooksCanBeReplacedAndCleared() =
        runBlocking {
            val dao = database.cachedBookDao()
            dao.upsertAll(
                listOf(
                    CachedBookEntity(id = "2", title = "Truyen Kieu", author = "Nguyen Du"),
                    CachedBookEntity(id = "1", title = "Dai Viet Su Ky", author = "Le Van Huu"),
                ),
            )

            assertEquals(listOf("Dai Viet Su Ky", "Truyen Kieu"), dao.getAll().map { it.title })

            dao.clear()
            assertEquals(emptyList<CachedBookEntity>(), dao.getAll())
        }

    @Test
    fun progressSurvivesReopeningAndKeepsAccountAndModeBoundaries() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val name = "progress-reopen-test.db"
            context.deleteDatabase(name)

            fun open() =
                Room.databaseBuilder<TangKinhCacDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
            val entry =
                BookProgress(
                    1,
                    "book",
                    ProgressKind.READING,
                    "Book",
                    "chapter",
                    "Chapter",
                    0,
                    1,
                    20,
                    100,
                    0.2f,
                    false,
                    1,
                )
            try {
                open().let { disk ->
                    disk.bookProgressDao().upsert(entry)
                    disk.bookProgressDao().upsert(entry.copy(kind = ProgressKind.LISTENING, position = 30))
                    disk.bookProgressDao().upsert(entry.copy(userId = 2, position = 50))
                    disk.close()
                }
                open().let { reopened ->
                    assertEquals(20L, reopened.bookProgressDao().get(1, "book", ProgressKind.READING)?.position)
                    assertEquals(30L, reopened.bookProgressDao().get(1, "book", ProgressKind.LISTENING)?.position)
                    assertEquals(50L, reopened.bookProgressDao().get(2, "book", ProgressKind.READING)?.position)
                    assertEquals(
                        1,
                        reopened
                            .bookProgressDao()
                            .observe(1, ProgressKind.READING, 20)
                            .first()
                            .size,
                    )
                    reopened.close()
                }
            } finally {
                context.deleteDatabase(name)
            }
        }

    @Test
    fun migrationAddsProgressWithoutDeletingCachedBooks() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val name = "progress-migration-test.db"
            context.deleteDatabase(name)
            val path = context.getDatabasePath(name)
            path.parentFile?.mkdirs()
            AndroidSQLiteDriver().open(path.absolutePath).use { connection ->
                listOf(
                    "CREATE TABLE cached_books (id TEXT NOT NULL, title TEXT NOT NULL, " +
                        "author TEXT NOT NULL, PRIMARY KEY(id))",
                    "INSERT INTO cached_books VALUES ('old-book', 'Existing book', 'Author')",
                    "PRAGMA user_version = 1",
                ).forEach { sql -> connection.prepare(sql).use { it.step() } }
            }
            try {
                val migrated =
                    Room
                        .databaseBuilder<TangKinhCacDatabase>(
                            context,
                            name,
                        ).setDriver(AndroidSQLiteDriver())
                        .build()
                assertEquals(
                    "Existing book",
                    migrated
                        .cachedBookDao()
                        .getAll()
                        .single()
                        .title,
                )
                assertEquals(
                    emptyList<BookProgress>(),
                    migrated.bookProgressDao().observe(1, ProgressKind.READING, 20).first(),
                )
                migrated.close()
            } finally {
                context.deleteDatabase(name)
            }
        }
}
