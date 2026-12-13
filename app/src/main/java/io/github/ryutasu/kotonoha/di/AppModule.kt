package io.github.ryutasu.kotonoha.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.ryutasu.kotonoha.data.ProgressDao
import io.github.ryutasu.kotonoha.data.ProgressDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun progressDatabase(@ApplicationContext context: Context): ProgressDatabase =
        Room.databaseBuilder(context, ProgressDatabase::class.java, "progress.db")
            .addMigrations(*ProgressDatabase.MIGRATIONS)
            .build()

    @Provides
    fun progressDao(db: ProgressDatabase): ProgressDao = db.dao()
}
