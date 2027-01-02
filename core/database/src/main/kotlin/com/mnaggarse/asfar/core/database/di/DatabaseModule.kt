package com.mnaggarse.asfar.core.database.di

import android.content.Context
import androidx.room.Room
import com.mnaggarse.asfar.core.database.AsfarDatabase
import com.mnaggarse.asfar.core.database.dao.BookDao
import com.mnaggarse.asfar.core.database.dao.BookmarkDao
import com.mnaggarse.asfar.core.database.dao.CollectionDao
import com.mnaggarse.asfar.core.database.repository.LibraryRepository
import com.mnaggarse.asfar.core.database.repository.RoomLibraryRepository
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
    fun provideDatabase(@ApplicationContext context: Context): AsfarDatabase =
        Room.databaseBuilder(context, AsfarDatabase::class.java, "asfar.db")
            .addMigrations(AsfarDatabase.MIGRATION_1_2, AsfarDatabase.MIGRATION_2_3)
            .build()

    @Provides
    fun provideBookDao(db: AsfarDatabase): BookDao = db.bookDao()

    @Provides
    fun provideCollectionDao(db: AsfarDatabase): CollectionDao = db.collectionDao()

    @Provides
    fun provideBookmarkDao(db: AsfarDatabase): BookmarkDao = db.bookmarkDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DatabaseBindingsModule {
    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: RoomLibraryRepository): LibraryRepository
}
