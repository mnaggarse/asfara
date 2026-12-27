package com.mnaggarse.asfara.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.mnaggarse.asfara.core.database.dao.BookDao
import com.mnaggarse.asfara.core.database.dao.BookmarkDao
import com.mnaggarse.asfara.core.database.dao.CollectionDao
import com.mnaggarse.asfara.core.database.entity.BookCollectionCrossRef
import com.mnaggarse.asfara.core.database.entity.BookEntity
import com.mnaggarse.asfara.core.database.entity.BookmarkEntity
import com.mnaggarse.asfara.core.database.entity.CollectionEntity

@Database(
    entities = [
        BookEntity::class,
        CollectionEntity::class,
        BookCollectionCrossRef::class,
        BookmarkEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AsfaraDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun collectionDao(): CollectionDao
    abstract fun bookmarkDao(): BookmarkDao
}
