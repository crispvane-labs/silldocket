package com.crispvanelabs.silldocket.data.db

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/**
 * Runs the real migration SQL (1 -> 2 -> 3 -> 4 -> 5 -> 6) against an in-memory SQLite database and
 * compares the result with the schema Room exports for version 6.
 *
 * Foreign-key enforcement is left OFF while migrating, exactly as on device: Room only issues
 * `PRAGMA foreign_keys = ON` from onOpen(), after the upgrade transaction has finished.
 */
class MigrationSqlTest {

    private lateinit var db: Connection

    @Before
    fun openDatabase() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
    }

    @After
    fun closeDatabase() {
        db.close()
    }

    private fun exec(sql: String) {
        db.createStatement().use { it.execute(sql) }
    }

    private fun columnsOf(table: String): Map<String, Boolean> {
        val result = linkedMapOf<String, Boolean>()
        db.createStatement().use { st ->
            st.executeQuery("PRAGMA table_info(`$table`)").use { rs ->
                while (rs.next()) result[rs.getString("name")] = rs.getInt("notnull") == 1
            }
        }
        return result
    }

    private fun tableNames(): Set<String> {
        val names = mutableSetOf<String>()
        db.createStatement().use { st ->
            st.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { rs ->
                while (rs.next()) names.add(rs.getString(1))
            }
        }
        return names
    }

    private fun scalar(sql: String): String? {
        db.createStatement().use { st ->
            st.executeQuery(sql).use { rs -> return if (rs.next()) rs.getString(1) else null }
        }
    }

    /** Version 1 as implied by the column list MIGRATION_3_4 copies, plus the tag tables. */
    private fun createVersion1Schema() {
        exec(
            """
            CREATE TABLE `wishlist_posts` (
                `id` TEXT NOT NULL, `title` TEXT NOT NULL, `productUrl` TEXT NOT NULL,
                `merchantName` TEXT NOT NULL, `imageUrl` TEXT, `priceMinorUnits` INTEGER,
                `priceScale` INTEGER, `currencyCode` TEXT, `targetBuyDateEpochDay` INTEGER,
                `isPinned` INTEGER NOT NULL, `createdAtEpochMs` INTEGER NOT NULL,
                `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        exec("CREATE TABLE `post_tags` (`slug` TEXT NOT NULL, `displayName` TEXT NOT NULL, PRIMARY KEY(`slug`))")
        exec(
            """
            CREATE TABLE `post_tag_cross_ref` (
                `postId` TEXT NOT NULL, `tagSlug` TEXT NOT NULL, PRIMARY KEY(`postId`, `tagSlug`),
                FOREIGN KEY(`postId`) REFERENCES `wishlist_posts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`tagSlug`) REFERENCES `post_tags`(`slug`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        exec("CREATE INDEX `index_post_tag_cross_ref_postId` ON `post_tag_cross_ref` (`postId`)")
        exec("CREATE INDEX `index_post_tag_cross_ref_tagSlug` ON `post_tag_cross_ref` (`tagSlug`)")
    }

    private fun runStep(fromVersion: Int) {
        val statements = SillDocketMigrationSql.ALL_STEPS.first { it.first == fromVersion }.second
        db.autoCommit = false
        try {
            statements.forEach { exec(it) }
            db.commit()
        } finally {
            db.autoCommit = true
        }
    }

    @Test
    fun fullUpgradePathPreservesPostsTagsAndNotesAndMatchesTheExportedVersion6Schema() {
        createVersion1Schema()
        exec(
            "INSERT INTO `wishlist_posts` VALUES " +
                "('p1','Kettle','https://shop.example.com/kettle','Shop','https://cdn.example.com/k.jpg',8900,2,'AUD',20850,1,1000,2000)," +
                "('p2','Lamp','https://shop.example.com/lamp','Shop',NULL,NULL,NULL,NULL,NULL,0,3000,4000)"
        )
        exec("INSERT INTO `post_tags` VALUES ('kitchen','Kitchen')")
        exec("INSERT INTO `post_tag_cross_ref` VALUES ('p1','kitchen')")

        runStep(1)
        exec(
            "INSERT INTO `post_blocks` VALUES " +
                "('b2','p1',2,'TEXT','second line',0,NULL,NULL,NULL,NULL)," +
                "('b1','p1',1,'TEXT','first line',0,NULL,NULL,NULL,NULL)," +
                "('b3','p1',3,'TEXT','   ',0,NULL,NULL,NULL,NULL)," +
                "('b4','p1',4,'IMAGE',NULL,0,'media/x.jpg','image/jpeg','x.jpg',123)"
        )
        runStep(2)
        assertTrue(columnsOf("wishlist_posts").containsKey("bloggerPostId"))
        runStep(3)
        assertFalse(columnsOf("wishlist_posts").containsKey("bloggerPostId"))
        assertTrue(columnsOf("wishlist_posts").containsKey("markdownFileName"))
        runStep(4)
        assertFalse(tableNames().contains("post_blocks"))
        runStep(5)

        // Data survived every step.
        assertEquals("2", scalar("SELECT COUNT(*) FROM `wishlist_posts`"))
        assertEquals("first line\nsecond line", scalar("SELECT `userNotes` FROM `wishlist_posts` WHERE `id` = 'p1'"))
        assertEquals("", scalar("SELECT `userNotes` FROM `wishlist_posts` WHERE `id` = 'p2'"))
        assertEquals("8900", scalar("SELECT `priceMinorUnits` FROM `wishlist_posts` WHERE `id` = 'p1'"))
        assertEquals("1", scalar("SELECT `isPinned` FROM `wishlist_posts` WHERE `id` = 'p1'"))
        assertEquals("1", scalar("SELECT COUNT(*) FROM `post_tag_cross_ref` WHERE `postId` = 'p1' AND `tagSlug` = 'kitchen'"))

        // MIGRATION_5_6 removed the remote image reference entirely (privacy / copyright posture).
        val finalColumns = columnsOf("wishlist_posts")
        assertFalse(finalColumns.containsKey("imageUrl"))
        assertFalse(scalar("SELECT sql FROM sqlite_master WHERE name = 'wishlist_posts'")!!.contains("imageUrl"))

        // No temporary tables are left behind and foreign keys are consistent once enforced.
        assertEquals(setOf("wishlist_posts", "post_tags", "post_tag_cross_ref"), tableNames())
        exec("PRAGMA foreign_keys = ON")
        assertEquals(null, scalar("PRAGMA foreign_key_check"))
        exec("DELETE FROM `wishlist_posts` WHERE `id` = 'p1'")
        assertEquals("0", scalar("SELECT COUNT(*) FROM `post_tag_cross_ref`"))

        assertEquals(exportedVersion6Columns(), finalColumns)
    }

    @Test
    fun fullUpgradePathWithForeignKeysEnabledPreservesChildRowsAndNotes() {
        exec("PRAGMA foreign_keys = ON")
        createVersion1Schema()
        exec(
            "INSERT INTO `wishlist_posts` VALUES " +
                "('p1','Kettle','https://shop.example.com/kettle','Shop','https://cdn.example.com/k.jpg',8900,2,'AUD',20850,1,1000,2000)"
        )
        exec("INSERT INTO `post_tags` VALUES ('kitchen','Kitchen')")
        exec("INSERT INTO `post_tag_cross_ref` VALUES ('p1','kitchen')")

        runStep(1)
        exec(
            "INSERT INTO `post_blocks` VALUES " +
                "('b1','p1',1,'TEXT','note before v4',0,NULL,NULL,NULL,NULL)"
        )
        runStep(2)
        runStep(3)
        assertEquals("1", scalar("SELECT COUNT(*) FROM `post_blocks` WHERE `postId` = 'p1'"))
        assertEquals("1", scalar("SELECT COUNT(*) FROM `post_tag_cross_ref` WHERE `postId` = 'p1' AND `tagSlug` = 'kitchen'"))
        runStep(4)
        assertEquals("note before v4", scalar("SELECT `userNotes` FROM `wishlist_posts` WHERE `id` = 'p1'"))
        runStep(5)

        assertEquals("1", scalar("SELECT COUNT(*) FROM `post_tag_cross_ref` WHERE `postId` = 'p1' AND `tagSlug` = 'kitchen'"))
        assertEquals("note before v4", scalar("SELECT `userNotes` FROM `wishlist_posts` WHERE `id` = 'p1'"))
        assertEquals(setOf("wishlist_posts", "post_tags", "post_tag_cross_ref"), tableNames())
        assertEquals(null, scalar("PRAGMA foreign_key_check"))
    }

    @Test
    fun everyVersionHasExactlyOneMigrationStepInOrder() {
        assertEquals(listOf(1, 2, 3, 4, 5), SillDocketMigrationSql.ALL_STEPS.map { it.first })
        assertTrue(SillDocketMigrationSql.ALL_STEPS.all { it.second.isNotEmpty() })
    }

    /** Column name -> NOT NULL, read from the schema JSON Room exports at build time. */
    private fun exportedVersion6Columns(): Map<String, Boolean> {
        val schemaFile = File("schemas/com.crispvanelabs.silldocket.data.db.SillDocketDatabase/6.json")
        assertTrue("Room schema export is missing: ${schemaFile.path}", schemaFile.isFile)
        val entities = JSONObject(schemaFile.readText()).getJSONObject("database").getJSONArray("entities")
        val result = linkedMapOf<String, Boolean>()
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            if (entity.getString("tableName") != "wishlist_posts") continue
            val fields = entity.getJSONArray("fields")
            for (f in 0 until fields.length()) {
                val field = fields.getJSONObject(f)
                result[field.getString("columnName")] = field.optBoolean("notNull", false)
            }
        }
        return result
    }
}
