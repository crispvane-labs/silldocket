package com.crispvanelabs.silldocket.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WishlistPostEntity::class,
        PostTagEntity::class,
        PostTagCrossRef::class,
        PostBlockEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class SillDocketDatabase : RoomDatabase() {
    abstract fun wishlistDao(): WishlistDao

    companion object {
        @Volatile
        private var instance: SillDocketDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `post_blocks` (
                        `id` TEXT NOT NULL,
                        `postId` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `blockType` TEXT NOT NULL,
                        `textContent` TEXT,
                        `isChecked` INTEGER NOT NULL,
                        `mediaRelativePath` TEXT,
                        `mimeType` TEXT,
                        `displayName` TEXT,
                        `fileSizeBytes` INTEGER,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`postId`) REFERENCES `wishlist_posts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_post_blocks_postId_sortOrder` ON `post_blocks` (`postId`, `sortOrder`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `wishlist_posts` ADD COLUMN `bloggerPostId` TEXT")
                db.execSQL("ALTER TABLE `wishlist_posts` ADD COLUMN `bloggerBlogId` TEXT")
                db.execSQL("ALTER TABLE `wishlist_posts` ADD COLUMN `lastSyncedAtEpochMs` INTEGER")
            }
        }

        fun getInstance(context: Context): SillDocketDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SillDocketDatabase::class.java,
                    "silldocket.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
