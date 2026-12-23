package dev.liquiddroid.preview

import dev.runedroid.gallery.componentIds
import dev.runedroid.gallery.components
import dev.runedroid.gallery.nativeIds
import dev.runedroid.gallery.pickerIds
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewLinksTest {
    private val prefix = "liquiddroid-preview://component/"

    @Test fun everyPublishedComponentHasOneWorkingLink() {
        val showcase = File("../../tools/android-viewer/showcase.mjs").readText()
        val viewerIds = Regex("^\\s*\\w+\\('([a-z0-9-]+)'", RegexOption.MULTILINE)
            .findAll(showcase).map { it.groupValues[1] }.toList()
        assertEquals(51, viewerIds.size)
        assertEquals(components.size, componentIds.size)
        assertEquals(componentIds.sorted(), viewerIds.sorted())
        for (id in viewerIds) assertEquals(id, componentFromLink(prefix + id))
        assertEquals(12, nativeIds.size)
        assertEquals(10, pickerIds.size)
        assertTrue(nativeIds.intersect(pickerIds).isEmpty())
    }

    @Test fun rejectUnexpectedInputsBeforeRendering() {
        val invalid = listOf(
            null, "", prefix, "dock", "https://component/dock", "liquiddroid-preview://other/dock",
            "liquiddroid-preview://component:80/dock", "liquiddroid-preview://host@component/dock",
            prefix + "DOCK", prefix + "unknown", prefix + "dock/", prefix + "%64ock",
            prefix + "dock?token=demo", prefix + "calendar#fragment", prefix + "../dock",
            prefix + "button\n", prefix + "a".repeat(4096),
        )
        for (value in invalid) assertNull(componentFromLink(value))
    }
}
