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
        PostTagCrossRef::class
    ],
    version = 6,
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

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `wishlist_posts_new` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `productUrl` TEXT NOT NULL,
                        `merchantName` TEXT NOT NULL,
                        `imageUrl` TEXT,
                        `priceMinorUnits` INTEGER,
                        `priceScale` INTEGER,
                        `currencyCode` TEXT,
                        `targetBuyDateEpochDay` INTEGER,
                        `isPinned` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        `markdownFileName` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `wishlist_posts_new` (
                        `id`, `title`, `productUrl`, `merchantName`, `imageUrl`,
                        `priceMinorUnits`, `priceScale`, `currencyCode`,
                        `targetBuyDateEpochDay`, `isPinned`, `createdAtEpochMs`, `updatedAtEpochMs`, `markdownFileName`
                    )
                    SELECT
                        `id`, `title`, `productUrl`, `merchantName`, `imageUrl`,
                        `priceMinorUnits`, `priceScale`, `currencyCode`,
                        `targetBuyDateEpochDay`, `isPinned`, `createdAtEpochMs`, `updatedAtEpochMs`, NULL
                    FROM `wishlist_posts`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `wishlist_posts`")
                db.execSQL("ALTER TABLE `wishlist_posts_new` RENAME TO `wishlist_posts`")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `wishlist_posts` ADD COLUMN `userNotes` TEXT NOT NULL DEFAULT ''")
                // Preserve any prior text filenotes into userNotes before removing post_blocks
                db.execSQL(
                    """
                    UPDATE `wishlist_posts`
                    SET `userNotes` = COALESCE(
                        (
                            SELECT GROUP_CONCAT(`textContent`, char(10))
                            FROM (
                                SELECT `postId`, `textContent`
                                FROM `post_blocks`
                                WHERE `textContent` IS NOT NULL AND TRIM(`textContent`) != ''
                                ORDER BY `sortOrder` ASC
                            ) b
                            WHERE b.`postId` = `wishlist_posts`.`id`
                        ),
                        ''
                    )
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE IF EXISTS `post_blocks`")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `wishlist_posts_v6` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `productUrl` TEXT NOT NULL,
                        `merchantName` TEXT NOT NULL,
                        `priceMinorUnits` INTEGER,
                        `priceScale` INTEGER,
                        `currencyCode` TEXT,
                        `targetBuyDateEpochDay` INTEGER,
                        `isPinned` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        `userNotes` TEXT NOT NULL,
                        `markdownFileName` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `wishlist_posts_v6` (
                        `id`, `title`, `productUrl`, `merchantName`,
                        `priceMinorUnits`, `priceScale`, `currencyCode`,
                        `targetBuyDateEpochDay`, `isPinned`, `createdAtEpochMs`,
                        `updatedAtEpochMs`, `userNotes`, `markdownFileName`
                    )
                    SELECT
                        `id`, `title`, `productUrl`, `merchantName`,
                        `priceMinorUnits`, `priceScale`, `currencyCode`,
                        `targetBuyDateEpochDay`, `isPinned`, `createdAtEpochMs`,
                        `updatedAtEpochMs`, `userNotes`, `markdownFileName`
                    FROM `wishlist_posts`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `wishlist_posts`")
                db.execSQL("ALTER TABLE `wishlist_posts_v6` RENAME TO `wishlist_posts`")
            }
        }

        fun getInstance(context: Context): SillDocketDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SillDocketDatabase::class.java,
                    "silldocket.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
