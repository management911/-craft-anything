package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [CraftProjectEntity::class], version = 2, exportSchema = false)
abstract class CraftDatabase : RoomDatabase() {
    abstract fun craftProjectDao(): CraftProjectDao

    companion object {
        @Volatile
        private var INSTANCE: CraftDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE craft_projects ADD COLUMN unknownsJson TEXT")
            }
        }

        fun getInstance(context: Context): CraftDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CraftDatabase::class.java,
                    "craft_anything.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}
