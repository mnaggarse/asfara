package com.mnaggarse.kotoby.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.mnaggarse.kotoby.core.database.dao.BookDao
import com.mnaggarse.kotoby.core.database.dao.BookmarkDao
import com.mnaggarse.kotoby.core.database.dao.CollectionDao
import com.mnaggarse.kotoby.core.database.entity.BookCollectionCrossRef
import com.mnaggarse.kotoby.core.database.entity.BookEntity
import com.mnaggarse.kotoby.core.database.entity.BookmarkEntity
import com.mnaggarse.kotoby.core.database.entity.CollectionEntity

@Database(
    entities = [
        BookEntity::class,
        CollectionEntity::class,
        BookCollectionCrossRef::class,
        BookmarkEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class KotobyDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun collectionDao(): CollectionDao
    abstract fun bookmarkDao(): BookmarkDao
}
