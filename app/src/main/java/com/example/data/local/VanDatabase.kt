package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        FollowedArtistEntity::class,
        RadarQueueEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class VanDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun followedArtistDao(): FollowedArtistDao
    abstract fun radarQueueDao(): RadarQueueDao

    companion object {
        @Volatile
        private var INSTANCE: VanDatabase? = null

        fun getInstance(context: Context): VanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VanDatabase::class.java,
                    "van_music_offline.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
