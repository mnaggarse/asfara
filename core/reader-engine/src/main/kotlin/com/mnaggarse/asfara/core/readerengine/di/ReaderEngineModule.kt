package com.mnaggarse.asfara.core.readerengine.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ReaderIoScope

@Module
@InstallIn(SingletonComponent::class)
object ReaderEngineModule {
    @Provides
    @Singleton
    @ReaderIoScope
    fun provideReaderIoScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
