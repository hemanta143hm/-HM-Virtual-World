package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlayerProfileEntity::class,
        AvatarConfigEntity::class,
        InventoryItemEntity::class,
        VehicleEntity::class,
        MissionProgressEntity::class,
        AchievementEntity::class,
        CollectibleEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class HmWorldDatabase : RoomDatabase() {
    abstract fun hmWorldDao(): HmWorldDao

    companion object {
        @Volatile
        private var INSTANCE: HmWorldDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE player_profile ADD COLUMN parkourBestSec REAL")
                db.execSQL("ALTER TABLE player_profile ADD COLUMN cricketHighScore INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE player_profile ADD COLUMN footballHighScore INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE avatar_config ADD COLUMN bodyType TEXT NOT NULL DEFAULT 'ATHLETIC'")
                db.execSQL("ALTER TABLE avatar_config ADD COLUMN facialExpression TEXT NOT NULL DEFAULT 'HAPPY'")

                db.execSQL("ALTER TABLE vehicles ADD COLUMN engineLevel INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN armorLevel INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN fuel REAL NOT NULL DEFAULT 100.0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE avatar_config ADD COLUMN faceStyleIndex INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE avatar_config ADD COLUMN eyeColorHex INTEGER NOT NULL DEFAULT 4281212438")
            }
        }

        fun getInstance(context: Context): HmWorldDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HmWorldDatabase::class.java,
                    "hm_world_game.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
