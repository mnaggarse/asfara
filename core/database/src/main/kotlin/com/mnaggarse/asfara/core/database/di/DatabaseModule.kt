package com.mnaggarse.asfara.core.database.di

import android.content.Context
import androidx.room.Room
import com.mnaggarse.asfara.core.database.AsfaraDatabase
import com.mnaggarse.asfara.core.database.dao.BookDao
import com.mnaggarse.asfara.core.database.dao.BookmarkDao
import com.mnaggarse.asfara.core.database.dao.CollectionDao
import com.mnaggarse.asfara.core.database.repository.LibraryRepository
import com.mnaggarse.asfara.core.database.repository.RoomLibraryRepository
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
    fun provideDatabase(@ApplicationContext context: Context): AsfaraDatabase =
        Room.databaseBuilder(context, AsfaraDatabase::class.java, "asfara.db")
            .addMigrations(AsfaraDatabase.MIGRATION_1_2)
            .build()

    @Provides
    fun provideBookDao(db: AsfaraDatabase): BookDao = db.bookDao()

    @Provides
    fun provideCollectionDao(db: AsfaraDatabase): CollectionDao = db.collectionDao()

    @Provides
    fun provideBookmarkDao(db: AsfaraDatabase): BookmarkDao = db.bookmarkDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DatabaseBindingsModule {
    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: RoomLibraryRepository): LibraryRepository
}
