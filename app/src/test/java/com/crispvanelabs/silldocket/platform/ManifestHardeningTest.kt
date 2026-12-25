package com.crispvanelabs.silldocket.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Keeps the manifest's security posture from regressing silently (MASVS-PLATFORM / MASVS-STORAGE). */
class ManifestHardeningTest {

    private val androidNs = "http://schemas.android.com/apk/res/android"

    private fun parse(path: String): Element {
        val file = File(path)
        assertTrue("missing ${file.path}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun Element.children(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    @Test
    fun onlyInternetIsRequestedAndBackupCleartextAndProvidersAreLockedDown() {
        val manifest = parse("src/main/AndroidManifest.xml")
        assertEquals(
            listOf("android.permission.INTERNET"),
            manifest.children("uses-permission").map { it.getAttributeNS(androidNs, "name") }
        )
        val application = manifest.children("application").single()
        assertEquals("false", application.getAttributeNS(androidNs, "allowBackup"))
        assertEquals("false", application.getAttributeNS(androidNs, "fullBackupContent"))
        assertEquals("false", application.getAttributeNS(androidNs, "usesCleartextTraffic"))
        assertEquals("@xml/data_extraction_rules", application.getAttributeNS(androidNs, "dataExtractionRules"))
        assertFalse(application.hasAttributeNS(androidNs, "debuggable"))

        // No content providers are declared: the unused FileProvider was removed.
        assertTrue(manifest.children("provider").isEmpty())
        assertFalse(File("src/main/res/xml/file_paths.xml").exists())

        // Exactly one exported component (the launcher / share target); no services or receivers.
        assertTrue(manifest.children("service").isEmpty())
        assertTrue(manifest.children("receiver").isEmpty())
        val activity = manifest.children("activity").single()
        assertEquals("true", activity.getAttributeNS(androidNs, "exported"))
        val sharedTypes = activity.children("data").map { it.getAttributeNS(androidNs, "mimeType") }
        assertEquals(listOf("text/plain", "image/*"), sharedTypes)
    }

    @Test
    fun nothingIsIncludedInCloudBackupOrDeviceTransfer() {
        val rules = parse("src/main/res/xml/data_extraction_rules.xml")
        for (section in listOf("cloud-backup", "device-transfer")) {
            val element = rules.children(section).single()
            assertTrue(element.children("include").isEmpty())
            assertEquals(
                setOf("root", "file", "database", "sharedpref", "external"),
                element.children("exclude").map { it.getAttribute("domain") }.toSet()
            )
        }
    }

    @Test
    fun launchWindowIsPureWhiteInLightAndPureBlackInNightMode() {
        fun background(path: String): String {
            val style = parse(path).children("style").single { it.getAttribute("name") == "Theme.SillDocket" }
            return style.children("item").single { it.getAttribute("name") == "android:windowBackground" }.textContent.trim()
        }
        assertEquals("@android:color/white", background("src/main/res/values/themes.xml"))
        assertEquals("@android:color/black", background("src/main/res/values-night/themes.xml"))
    }
}
