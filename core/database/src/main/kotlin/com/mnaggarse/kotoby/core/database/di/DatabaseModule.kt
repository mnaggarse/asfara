package com.mnaggarse.kotoby.core.database.di

import android.content.Context
import androidx.room.Room
import com.mnaggarse.kotoby.core.database.KotobyDatabase
import com.mnaggarse.kotoby.core.database.dao.BookDao
import com.mnaggarse.kotoby.core.database.dao.BookmarkDao
import com.mnaggarse.kotoby.core.database.dao.CollectionDao
import com.mnaggarse.kotoby.core.database.repository.LibraryRepository
import com.mnaggarse.kotoby.core.database.repository.RoomLibraryRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): KotobyDatabase =
        Room.databaseBuilder(context, KotobyDatabase::class.java, "kotoby.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideBookDao(db: KotobyDatabase): BookDao = db.bookDao()

    @Provides
    fun provideCollectionDao(db: KotobyDatabase): CollectionDao = db.collectionDao()

    @Provides
    fun provideBookmarkDao(db: KotobyDatabase): BookmarkDao = db.bookmarkDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DatabaseBindingsModule {
    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: RoomLibraryRepository): LibraryRepository
}
