package com.mnaggarse.asfar.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mnaggarse.asfar.core.database.dao.BookDao
import com.mnaggarse.asfar.core.database.dao.BookmarkDao
import com.mnaggarse.asfar.core.database.dao.CollectionDao
import com.mnaggarse.asfar.core.database.entity.BookCollectionCrossRef
import com.mnaggarse.asfar.core.database.entity.BookEntity
import com.mnaggarse.asfar.core.database.entity.BookmarkEntity
import com.mnaggarse.asfar.core.database.entity.CollectionEntity

@Database(
    entities = [
        BookEntity::class,
        CollectionEntity::class,
        BookCollectionCrossRef::class,
        BookmarkEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AsfarDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun collectionDao(): CollectionDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN scrollAnchorPage INTEGER")
                db.execSQL("ALTER TABLE books ADD COLUMN scrollOffsetFraction REAL NOT NULL DEFAULT 0")
            }
        }
    }
}
