package io.github.brealorg.subshell.data.network.reddit

import io.github.brealorg.subshell.data.network.SubshellNetworkJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MEDIAMETA01_ONE_BAD_PICTURE_DOES_NOT_HIDE_THE_POST_V1 (diagnostic report 2026-11-21): the
 * 1.0.5 release left a feed post out with json_path=$.data.children[14].media_metadata. A
 * media_metadata value or entry of an unexpected shape now costs at most that picture.
 */
class MediaMeta01ToleratesBadEntriesTest {
    private val json = SubshellNetworkJson.providerJson

    private val valid = """{"status":"valid","e":"Image","m":"image/jpeg","s":{"x":800,"y":600,"u":"https://preview.redd.it/ok1.jpeg?s=a"},"p":[]}"""

    private fun post(id: String, mediaMetadata: String) =
        """{"kind":"t3","data":{"id":"$id","title":"Post $id","media_metadata":$mediaMetadata}}"""

    private fun metadataOf(mediaMetadata: String): Map<String, RedditMediaMetadataDto> =
        json.decodeFromString(RedditThingDto.serializer(), post("one", mediaMetadata)).data.mediaMetadata

    @Test
    fun aValueThatIsNotAnObjectReadsAsNoMetadata() {
        assertEquals(emptyMap<String, RedditMediaMetadataDto>(), metadataOf("null"))
        assertEquals(emptyMap<String, RedditMediaMetadataDto>(), metadataOf("[]"))
        assertEquals(emptyMap<String, RedditMediaMetadataDto>(), metadataOf("\"x\""))
    }

    @Test
    fun aNullFieldInAnEntryTakesItsDefault() {
        val read = metadataOf("""{"k2x9":{"status":"unprocessed","p":null,"s":null}}""")
        assertEquals(setOf("k2x9"), read.keys)
        assertEquals(emptyList<RedditMediaImageSourceDto>(), read.getValue("k2x9").previews)
    }

    @Test
    fun anUnreadableEntryIsLeftOutAndTheOthersStay() {
        val read = metadataOf("""{"ok1":$valid,"bad1":{"s":{"x":"wide"}},"bad2":[1,2],"bad3":null}""")
        assertEquals(setOf("ok1"), read.keys)
        assertEquals("https://preview.redd.it/ok1.jpeg?s=a", read.getValue("ok1").source?.url)
    }

    @Test
    fun aListingKeepsEveryPostWhateverItsMediaMetadata() {
        val children = listOf(
            post("a", """{"ok1":$valid}"""),
            post("b", "null"),
            post("c", """{"bad":{"p":"not a list"}}"""),
            post("d", "[]"),
        )
        val page = json.decodeFromString(
            RedditReadListingDto.serializer(),
            """{"kind":"Listing","data":{"after":null,"children":[${children.joinToString(",")}]}}""",
        ).toNetworkPage(json, nowEpochSeconds = 1_794_600_000L)
        assertEquals(listOf("a", "b", "c", "d"), page.items.map { it.id })
        assertTrue(page.items.isNotEmpty())
    }
}
