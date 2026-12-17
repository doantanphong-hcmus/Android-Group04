package com.tangkinhcac.app.data.local

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.tangkinhcac.app.data.local.dao.BookProgressDao
import com.tangkinhcac.app.data.local.dao.CachedBookDao
import com.tangkinhcac.app.data.local.entity.CachedBookEntity
import com.tangkinhcac.app.data.model.BookProgress

/**
 * Local cache database. Feature-specific entities and DAOs are added only with a concrete offline requirement.
 */
@Database(
    entities = [CachedBookEntity::class, BookProgress::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class TangKinhCacDatabase : RoomDatabase() {
    abstract fun cachedBookDao(): CachedBookDao

    abstract fun bookProgressDao(): BookProgressDao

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
