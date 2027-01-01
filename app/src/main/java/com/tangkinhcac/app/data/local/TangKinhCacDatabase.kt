package com.tangkinhcac.app.data.local

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.tangkinhcac.app.data.local.dao.BookProgressDao
import com.tangkinhcac.app.data.local.dao.CachedBookDao
import com.tangkinhcac.app.data.local.dao.ReadingNoteDao
import com.tangkinhcac.app.data.local.entity.CachedBookEntity
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ReadingNote

/**
 * Local cache database. Feature-specific entities and DAOs are added only with a concrete offline requirement.
 */
@Database(
    entities = [CachedBookEntity::class, BookProgress::class, ReadingNote::class],
    version = 4,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
    ],
)
abstract class TangKinhCacDatabase : RoomDatabase() {
    abstract fun cachedBookDao(): CachedBookDao

    abstract fun bookProgressDao(): BookProgressDao

    abstract fun readingNoteDao(): ReadingNoteDao

    companion object {
        private const val DATABASE_NAME = "tang_kinh_cac.db"

        fun create(context: Context): TangKinhCacDatabase =
            Room
                .databaseBuilder<TangKinhCacDatabase>(
                    context = context.applicationContext,
                    name = DATABASE_NAME,
                ).setDriver(AndroidSQLiteDriver())
                .build()
    }
}
