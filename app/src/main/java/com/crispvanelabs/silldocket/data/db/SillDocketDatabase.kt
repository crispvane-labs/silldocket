package com.crispvanelabs.silldocket.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WishlistPostEntity::class,
        PostTagEntity::class,
        PostTagCrossRef::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SillDocketDatabase : RoomDatabase() {
    abstract fun wishlistDao(): WishlistDao

    companion object {
        @Volatile
        private var instance: SillDocketDatabase? = null

        fun getInstance(context: Context): SillDocketDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SillDocketDatabase::class.java,
                    "silldocket.db"
                ).build().also { instance = it }
            }
        }
    }
}
