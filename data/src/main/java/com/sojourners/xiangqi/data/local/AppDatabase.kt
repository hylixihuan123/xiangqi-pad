package com.sojourners.xiangqi.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sojourners.xiangqi.data.local.dao.BookConfigDao
import com.sojourners.xiangqi.data.local.dao.EngineDao
import com.sojourners.xiangqi.data.local.dao.GameRecordDao
import com.sojourners.xiangqi.data.local.dao.OpenBookDao
import com.sojourners.xiangqi.data.local.entity.BookConfigEntity
import com.sojourners.xiangqi.data.local.entity.EngineEntity
import com.sojourners.xiangqi.data.local.entity.GameRecordEntity
import com.sojourners.xiangqi.data.local.entity.OpenBookEntity

@Database(
    entities = [
        EngineEntity::class,
        OpenBookEntity::class,
        GameRecordEntity::class,
        BookConfigEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun engineDao(): EngineDao
    abstract fun openBookDao(): OpenBookDao
    abstract fun gameRecordDao(): GameRecordDao
    abstract fun bookConfigDao(): BookConfigDao

    companion object {
        const val DATABASE_NAME = "xiangqi.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE game_records ADD COLUMN category TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE game_records ADD COLUMN comments TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        // 引擎表结构变更：path→多个字段，新增key/nnueFileName等
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // 重建引擎表以支持新字段结构
                database.execSQL("DROP TABLE IF EXISTS engines")
                database.execSQL("""
                    CREATE TABLE engines (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        key TEXT NOT NULL,
                        name TEXT NOT NULL,
                        protocol TEXT NOT NULL DEFAULT 'ucci',
                        binaryName TEXT NOT NULL,
                        nnueFileName TEXT,
                        libName TEXT NOT NULL,
                        configFileName TEXT,
                        hasDotprodVariant INTEGER NOT NULL DEFAULT 0,
                        binaryNameDotprod TEXT,
                        libNameDotprod TEXT,
                        isBuiltin INTEGER NOT NULL DEFAULT 1,
                        isActive INTEGER NOT NULL DEFAULT 1,
                        options TEXT NOT NULL DEFAULT '',
                        sortOrder INTEGER NOT NULL DEFAULT 0
                    )
                """)
                // 插入内置皮卡鱼引擎
                database.execSQL("""
                    INSERT INTO engines (key, name, protocol, binaryName, nnueFileName, libName, hasDotprodVariant, binaryNameDotprod, libNameDotprod, isBuiltin, sortOrder)
                    VALUES ('pikafish', '皮卡鱼', 'ucci', 'pikafish-armv8', 'pikafish.nnue', 'libpikafish.so', 1, 'pikafish-armv8-dotprod', 'libpikafish-dotprod.so', 1, 0)
                """)
            }
        }

        // 添加开局库配置表
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE book_configs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        path TEXT NOT NULL,
                        name TEXT NOT NULL,
                        isBuiltin INTEGER NOT NULL DEFAULT 0,
                        sortOrder INTEGER NOT NULL DEFAULT 0
                    )
                """)
            }
        }

        // 给 game_records 添加 sortOrder 字段，用于同分类内按文件内顺序排序
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE game_records ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0"
                )
            }
        }
    }
}
