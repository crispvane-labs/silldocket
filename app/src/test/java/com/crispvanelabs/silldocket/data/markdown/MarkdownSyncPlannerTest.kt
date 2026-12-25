package com.crispvanelabs.silldocket.data.markdown

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit regression tests for bi-directional Markdown sync decisions. */
class MarkdownSyncPlannerTest {

    private val t0 = 1_766_610_000_000L

    private fun post(
        id: String,
        title: String = "Item $id",
        updatedAt: Long = t0,
        fileName: String? = "$id.md",
        notes: String = ""
    ) = WishlistPost(
        id = id,
        title = title,
        productUrl = "https://shop.example.com/$id",
        merchantName = "Shop",
        price = PriceMoney.parse("10.00", "AUD"),
        tags = listOf("tag"),
        targetBuyDate = null,
        isPinned = false,
        createdAtEpochMs = t0,
        updatedAtEpochMs = updatedAt,
        userNotes = notes,
        markdownFileName = fileName
    )

    private fun noteOf(p: WishlistPost, fileName: String = p.markdownFileName!!, mtime: Long = p.updatedAtEpochMs) =
        ExternalNote(fileName, MarkdownNoteCodec.toMarkdown(p), mtime)

    private val handWritten = """
        ## Product Title
        Hand Written Lamp

        ## Product Link
        https://shop.example.com/lamp
    """.trimIndent()

    /** Applies a plan to an in-memory model of Room + the folder, like the engine does. */
    private fun applyPlan(
        local: List<WishlistPost>,
        notes: List<ExternalNote>,
        plan: SyncPlan,
        writeTime: Long
    ): Pair<List<WishlistPost>, List<ExternalNote>> {
        val posts = local.associateBy { it.id }.toMutableMap()
        val files = notes.associateBy { it.fileName }.toMutableMap()
        plan.actions.forEach { action ->
            when (action) {
                is SyncAction.ImportNote -> posts[action.post.id] = action.post
                is SyncAction.WriteNote -> files[action.fileName] = ExternalNote(
                    action.fileName,
                    MarkdownNoteCodec.toMarkdown(action.post.copy(markdownFileName = action.fileName)),
                    writeTime
                )
                is SyncAction.RecordFileName ->
                    posts[action.postId]?.let { posts[action.postId] = it.copy(markdownFileName = action.fileName) }
                is SyncAction.DeleteNoteFile -> files.remove(action.fileName)
                is SyncAction.ClearTombstone -> Unit
            }
        }
        return posts.values.toList() to files.values.toList()
    }

    @Test
    fun handWrittenNoteWithoutIdIsImportedOnceAndThenSyncIsQuiescent() {
        var local = emptyList<WishlistPost>()
        var notes = listOf(ExternalNote("my-lamp.md", handWritten, t0))

        val first = MarkdownSyncPlanner.plan(local, notes)
        assertEquals(1, first.importedCount)
        applyPlan(local, notes, first, t0 + 5_000).let { local = it.first; notes = it.second }

        // The previous implementation generated a random ID per pass: every 1.5 s poll imported
        // the same note again as a new post and wrote an extra file for each duplicate.
        repeat(5) { pass ->
            val plan = MarkdownSyncPlanner.plan(local, notes)
            assertTrue("pass $pass must be a no-op but was ${plan.actions}", plan.actions.isEmpty())
            applyPlan(local, notes, plan, t0 + 10_000L * (pass + 2)).let { local = it.first; notes = it.second }
        }
        assertEquals(1, local.size)
        assertEquals(1, notes.size)
    }

    @Test
    fun exportingExistingPostsConvergesAfterOnePassDespiteNewerFileTimestamps() {
        var local = listOf(post("a"), post("b", fileName = null))
        var notes = emptyList<ExternalNote>()

        val first = MarkdownSyncPlanner.plan(local, notes)
        assertEquals(2, first.writtenCount)
        // Files are written much later than the posts were last edited (mtime >> updated_at).
        applyPlan(local, notes, first, t0 + 86_400_000L).let { local = it.first; notes = it.second }

        val second = MarkdownSyncPlanner.plan(local, notes)
        assertTrue("identical content must not be re-imported: ${second.actions}", second.actions.isEmpty())
        assertEquals(t0, local.first { it.id == "a" }.updatedAtEpochMs)
    }

    @Test
    fun newerExternalEditIsImportedAndNewerLocalEditIsWrittenToTheSameFile() {
        val local = listOf(post("a"), post("b", title = "Local newer", updatedAt = t0 + 60_000))
        val notes = listOf(
            noteOf(post("a", title = "Edited in Drive"), mtime = t0 + 60_000),
            noteOf(post("b", title = "Stale on disk"), mtime = t0)
        )
        val plan = MarkdownSyncPlanner.plan(local, notes)

        val imported = plan.actions.filterIsInstance<SyncAction.ImportNote>().single()
        assertEquals("Edited in Drive", imported.post.title)
        val written = plan.actions.filterIsInstance<SyncAction.WriteNote>().single()
        assertEquals("b", written.post.id)
        assertEquals("b.md", written.fileName)
    }

    @Test
    fun conflictingEditsInsideTheClockSkewWindowDoNotRevertTheLocalEdit() {
        val local = listOf(post("a", title = "Just edited in app", updatedAt = t0 + 500))
        val notes = listOf(noteOf(post("a", title = "Old on disk"), mtime = t0))
        assertTrue(MarkdownSyncPlanner.plan(local, notes).actions.isEmpty())
    }

    @Test
    fun deletedPostIsNotResurrectedAndItsLeftoverFileIsRemoved() {
        val deleted = post("gone")
        val notes = listOf(noteOf(deleted))
        val tombstones = mapOf("gone" to DeletedPostTombstone("gone", t0 + 10_000, "gone.md"))

        val plan = MarkdownSyncPlanner.plan(emptyList(), notes, tombstones)
        assertEquals(0, plan.importedCount)
        assertEquals(listOf(SyncAction.DeleteNoteFile("gone", "gone.md")), plan.actions)

        // Without the tombstone (old behaviour) the note would simply be imported again.
        assertEquals(1, MarkdownSyncPlanner.plan(emptyList(), notes).importedCount)
    }

    @Test
    fun staleSnapshotOfADeletedPostIsNotWrittenBackToTheFolder() {
        val tombstones = mapOf("gone" to DeletedPostTombstone("gone", t0 + 10_000, "gone.md"))
        val plan = MarkdownSyncPlanner.plan(listOf(post("gone")), emptyList(), tombstones)
        assertTrue(plan.actions.isEmpty())
    }

    @Test
    fun tombstoneNeverDeletesADifferentFileAndYieldsToANoteRestoredAfterDeletion() {
        val tombstones = mapOf("gone" to DeletedPostTombstone("gone", t0 + 10_000, "gone.md"))

        val copyElsewhere = listOf(noteOf(post("gone"), fileName = "archive-copy.md"))
        assertTrue(MarkdownSyncPlanner.plan(emptyList(), copyElsewhere, tombstones).actions.isEmpty())

        val restored = listOf(noteOf(post("gone", title = "Restored"), mtime = t0 + 120_000))
        val plan = MarkdownSyncPlanner.plan(emptyList(), restored, tombstones)
        assertEquals(SyncAction.ClearTombstone("gone"), plan.actions.first())
        assertEquals(1, plan.importedCount)
    }

    @Test
    fun copiedNoteWithDuplicateIdBecomesItsOwnPostAndSyncSettles() {
        var local = listOf(post("a"))
        var notes = listOf(noteOf(post("a")), noteOf(post("a", title = "Copy of a"), fileName = "a copy.md", mtime = t0 + 90_000))

        val first = MarkdownSyncPlanner.plan(local, notes)
        val imported = first.actions.filterIsInstance<SyncAction.ImportNote>().single()
        assertEquals(MarkdownNoteCodec.deterministicIdForFileName("a copy.md"), imported.post.id)
        assertEquals(0, first.writtenCount)
        applyPlan(local, notes, first, t0 + 100_000).let { local = it.first; notes = it.second }

        assertEquals(2, local.size)
        assertEquals("Item a", local.first { it.id == "a" }.title)
        assertTrue(MarkdownSyncPlanner.plan(local, notes).actions.isEmpty())
    }

    @Test
    fun noteThatLostItsFrontMatterKeepsTheIdentityOfThePostOwningTheFile() {
        val local = listOf(post("a", fileName = "my-lamp.md"))
        val notes = listOf(ExternalNote("my-lamp.md", handWritten, t0 + 60_000))
        val plan = MarkdownSyncPlanner.plan(local, notes)
        val imported = plan.actions.filterIsInstance<SyncAction.ImportNote>().single()
        assertEquals("a", imported.post.id)
        assertEquals("Hand Written Lamp", imported.post.title)
    }

    @Test
    fun externallyRenamedNoteIsAdoptedInsteadOfBeingDuplicated() {
        val local = listOf(post("a", fileName = "old-name.md"))
        val notes = listOf(noteOf(post("a"), fileName = "new-name.md"))
        assertEquals(
            listOf<SyncAction>(SyncAction.RecordFileName("a", "new-name.md")),
            MarkdownSyncPlanner.plan(local, notes).actions
        )
    }

    @Test
    fun unreadableOrUnsafelyNamedFilesAreIgnoredAndCounted() {
        val notes = listOf(
            ExternalNote("broken.md", "not a note", t0),
            ExternalNote("..evil.md", MarkdownNoteCodec.toMarkdown(post("x")), t0),
            ExternalNote("local-link.md", handWritten.replace("https://shop.example.com/lamp", "http://127.0.0.1/"), t0)
        )
        val plan = MarkdownSyncPlanner.plan(emptyList(), notes)
        assertTrue(plan.actions.isEmpty())
        assertEquals(3, plan.ignoredNoteCount)
        assertEquals(0, plan.readableNoteCount)
    }

    @Test
    fun tombstoneCodecRoundTripsPrunesAndRejectsGarbage() {
        val now = t0
        val encoded = TombstoneCodec.encode(DeletedPostTombstone("id-1", now, "note one.md"))
        assertEquals(DeletedPostTombstone("id-1", now, "note one.md"), TombstoneCodec.decode(encoded))
        assertNull(TombstoneCodec.decode("garbage"))
        assertNull(TombstoneCodec.decode("|123|x.md"))
        assertNull(TombstoneCodec.decode("id|not-a-number|x.md"))
        assertNull(TombstoneCodec.decode("id-2|$now|../../evil.md")!!.fileName)

        var set = emptySet<String>()
        set = TombstoneCodec.addAndPrune(set, DeletedPostTombstone("old", now - TombstoneCodec.MAX_AGE_MS - 1, null), now - TombstoneCodec.MAX_AGE_MS - 1)
        repeat(TombstoneCodec.MAX_TOMBSTONES + 20) { i ->
            set = TombstoneCodec.addAndPrune(set, DeletedPostTombstone("id-$i", now + i, "f$i.md"), now + i)
        }
        val decoded = TombstoneCodec.decodeAll(set)
        assertEquals(TombstoneCodec.MAX_TOMBSTONES, decoded.size)
        assertFalse(decoded.containsKey("old"))
        assertFalse(decoded.containsKey("id-0"))
        assertTrue(decoded.containsKey("id-${TombstoneCodec.MAX_TOMBSTONES + 19}"))

        val removed = TombstoneCodec.remove(set, "id-100")
        assertFalse(TombstoneCodec.decodeAll(removed).containsKey("id-100"))
        assertEquals(set.size - 1, removed.size)
    }
}
