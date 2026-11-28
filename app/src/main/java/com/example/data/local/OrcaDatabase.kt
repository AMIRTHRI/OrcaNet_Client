package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.license.IssuedLicenseEntity
import com.example.data.panel.PanelAccountEntity

@Database(
    entities = [
        ProfileEntity::class,
        SubscriptionEntity::class,
        LatencyRecordEntity::class,
        ProxyServer::class,
        PanelAccountEntity::class,
        IssuedLicenseEntity::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class OrcaDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun latencyDao(): LatencyDao
    abstract fun proxyServerDao(): ProxyServerDao
    abstract fun panelAccountDao(): PanelAccountDao
    abstract fun issuedLicenseDao(): IssuedLicenseDao

    companion object {
        @Volatile
        private var INSTANCE: OrcaDatabase? = null

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE panel_accounts ADD COLUMN allowInsecureTls INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        fun getInstance(context: Context): OrcaDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    OrcaDatabase::class.java,
                    "orca_client.db"
                )
                    .addMigrations(MIGRATION_3_4)
                    .fallbackToDestructiveMigration(false)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
