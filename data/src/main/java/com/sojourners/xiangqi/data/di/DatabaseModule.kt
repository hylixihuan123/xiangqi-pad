package com.sojourners.xiangqi.data.di

import android.content.Context
import androidx.room.Room
import com.sojourners.xiangqi.data.local.AppDatabase
import com.sojourners.xiangqi.data.local.dao.BookConfigDao
import com.sojourners.xiangqi.data.local.dao.EngineDao
import com.sojourners.xiangqi.data.local.dao.GameRecordDao
import com.sojourners.xiangqi.data.local.dao.OpenBookDao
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
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            AppDatabase.DATABASE_NAME
        )
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    fun provideEngineDao(db: AppDatabase): EngineDao = db.engineDao()

    @Provides
    fun provideOpenBookDao(db: AppDatabase): OpenBookDao = db.openBookDao()

    @Provides
    fun provideGameRecordDao(db: AppDatabase): GameRecordDao = db.gameRecordDao()

    @Provides
    fun provideBookConfigDao(db: AppDatabase): BookConfigDao = db.bookConfigDao()
}
