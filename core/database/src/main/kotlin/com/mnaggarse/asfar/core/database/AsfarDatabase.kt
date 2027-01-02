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
    version = 3,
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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN isManual INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE books ADD COLUMN sourceFolderUri TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN inAllFiles INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
