package com.crispvanelabs.silldocket.data.db

/**
 * Plain SQL for every schema migration, kept free of Android types so the complete
 * 1 -> 6 upgrade path is executed against a real SQLite engine in JVM unit tests.
 */
object SillDocketMigrationSql {

    val V1_TO_V2: List<String> = listOf(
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
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS `index_post_blocks_postId_sortOrder` ON `post_blocks` (`postId`, `sortOrder`)"
    )

    val V2_TO_V3: List<String> = listOf(
        "ALTER TABLE `wishlist_posts` ADD COLUMN `bloggerPostId` TEXT",
        "ALTER TABLE `wishlist_posts` ADD COLUMN `bloggerBlogId` TEXT",
        "ALTER TABLE `wishlist_posts` ADD COLUMN `lastSyncedAtEpochMs` INTEGER"
    )

    val V3_TO_V4: List<String> = listOf(
        "CREATE TEMP TABLE `post_blocks_v3_backup` AS SELECT * FROM `post_blocks`",
        "CREATE TEMP TABLE `post_tag_cross_ref_v3_backup` AS SELECT * FROM `post_tag_cross_ref`",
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
        """.trimIndent(),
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
        """.trimIndent(),
        "DROP TABLE `wishlist_posts`",
        "ALTER TABLE `wishlist_posts_new` RENAME TO `wishlist_posts`",
        "INSERT OR IGNORE INTO `post_blocks` SELECT * FROM `post_blocks_v3_backup`",
        "INSERT OR IGNORE INTO `post_tag_cross_ref` SELECT * FROM `post_tag_cross_ref_v3_backup`",
        "DROP TABLE `post_blocks_v3_backup`",
        "DROP TABLE `post_tag_cross_ref_v3_backup`"
    )

    val V4_TO_V5: List<String> = listOf(
        "ALTER TABLE `wishlist_posts` ADD COLUMN `userNotes` TEXT NOT NULL DEFAULT ''",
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
        """.trimIndent(),
        "DROP TABLE IF EXISTS `post_blocks`"
    )

    val V5_TO_V6: List<String> = listOf(
        "CREATE TEMP TABLE `post_tag_cross_ref_v5_backup` AS SELECT * FROM `post_tag_cross_ref`",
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
        """.trimIndent(),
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
        """.trimIndent(),
        "DROP TABLE `wishlist_posts`",
        "ALTER TABLE `wishlist_posts_v6` RENAME TO `wishlist_posts`",
        "INSERT OR IGNORE INTO `post_tag_cross_ref` SELECT * FROM `post_tag_cross_ref_v5_backup`",
        "DROP TABLE `post_tag_cross_ref_v5_backup`"
    )

    /** Ordered (fromVersion to statements) list covering every supported upgrade step. */
    val ALL_STEPS: List<Pair<Int, List<String>>> = listOf(
        1 to V1_TO_V2,
        2 to V2_TO_V3,
        3 to V3_TO_V4,
        4 to V4_TO_V5,
        5 to V5_TO_V6
    )
}
