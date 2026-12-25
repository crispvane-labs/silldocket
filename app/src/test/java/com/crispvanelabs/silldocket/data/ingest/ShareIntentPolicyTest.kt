package com.crispvanelabs.silldocket.data.ingest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit regression tests for incoming ACTION_SEND handling (MASVS-PLATFORM-1). */
class ShareIntentPolicyTest {

    @Test
    fun shareIntentIsProcessedOnlyOnAFreshDeliveryNotOnRecreationOrRecentsRelaunch() {
        assertTrue(ShareIntentPolicy.shouldProcessShareIntent(isRestoredFromSavedState = false, isLaunchedFromHistory = false))
        assertFalse(ShareIntentPolicy.shouldProcessShareIntent(isRestoredFromSavedState = true, isLaunchedFromHistory = false))
        assertFalse(ShareIntentPolicy.shouldProcessShareIntent(isRestoredFromSavedState = false, isLaunchedFromHistory = true))
        assertFalse(ShareIntentPolicy.shouldProcessShareIntent(isRestoredFromSavedState = true, isLaunchedFromHistory = true))
    }

    @Test
    fun onlyForeignContentUrisAreAcceptedForSharedImages() {
        val own = "com.crispvanelabs.silldocket"
        assertTrue(ShareIntentPolicy.isAcceptableSharedImageUri("content", "media", own))
        assertTrue(ShareIntentPolicy.isAcceptableSharedImageUri("content", "com.android.providers.media.documents", own))
        assertTrue(ShareIntentPolicy.isAcceptableSharedImageUri("CONTENT", "10@media", own))

        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("file", "", own))
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("file", null, own))
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("http", "example.com", own))
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("android.resource", own, own))
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri(null, "media", own))
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("content", "", own))
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("content", null, own))
        // The app's own providers must never be readable through a crafted share.
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("content", "$own.fileprovider", own))
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("content", "$own.androidx-startup", own))
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("content", own, own))
        assertFalse(ShareIntentPolicy.isAcceptableSharedImageUri("content", "0@$own.fileprovider", own))
        // A different package that merely shares a prefix is still a foreign app.
        assertTrue(ShareIntentPolicy.isAcceptableSharedImageUri("content", "${own}pro.files", own))
    }

    @Test
    fun sharedTextIsBoundedAndMimeTypesAreClassifiedStrictly() {
        assertNull(ShareIntentPolicy.clampSharedText(null))
        assertEquals("short", ShareIntentPolicy.clampSharedText("short"))
        val huge = "x".repeat(ShareIntentPolicy.MAX_SHARED_TEXT_CHARS * 4)
        assertEquals(ShareIntentPolicy.MAX_SHARED_TEXT_CHARS, ShareIntentPolicy.clampSharedText(huge)!!.length)

        assertEquals(ShareIntentPolicy.ShareKind.TEXT, ShareIntentPolicy.classifyShareMimeType("text/plain"))
        assertEquals(ShareIntentPolicy.ShareKind.TEXT, ShareIntentPolicy.classifyShareMimeType(" Text/Plain "))
        assertEquals(ShareIntentPolicy.ShareKind.IMAGE, ShareIntentPolicy.classifyShareMimeType("image/png"))
        assertEquals(ShareIntentPolicy.ShareKind.UNSUPPORTED, ShareIntentPolicy.classifyShareMimeType("text/html"))
        assertEquals(ShareIntentPolicy.ShareKind.UNSUPPORTED, ShareIntentPolicy.classifyShareMimeType("application/pdf"))
        assertEquals(ShareIntentPolicy.ShareKind.UNSUPPORTED, ShareIntentPolicy.classifyShareMimeType(null))
    }

    @Test
    fun sharedLinkExtractionStillWorksOnClampedTextAndStripsTrackingParams() {
        val text = "Great kettle https://shop.example.com/kettle?utm_source=share&color=black " + "z".repeat(20_000)
        val payload = SharedLinkExtractor.extract(ShareIntentPolicy.clampSharedText(text))
        assertEquals("https://shop.example.com/kettle?color=black", payload?.url)
    }
}
