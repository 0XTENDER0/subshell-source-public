package io.github.brealorg.subshell.data.network.reddit

import io.github.brealorg.subshell.data.cache.SubshellCacheCodec
import io.github.brealorg.subshell.data.network.SubshellNetworkJson
import io.github.brealorg.subshell.model.CrosspostPreview
import io.github.brealorg.subshell.model.GalleryItem
import io.github.brealorg.subshell.model.MediaFormat
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.model.ScaledImage
import io.github.brealorg.subshell.model.feedImageUri
import io.github.brealorg.subshell.offline.offlineImageUris
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * #312 (owner 2026-11-22): feed cards loaded the full-size original (a 4000 px
 * camera photo for a ~1080 px card) although Reddit sends scaled copies.
 * ISSUE312_FEED_IMAGES_USE_REDDITS_SCALED_COPIES_V1: the copies are read, kept
 * in the cache, and a card shows the smallest copy at least as wide as the
 * device's narrow side; "Save for offline" stores that copy (owner).
 */
class Issue312ScaledFeedImagesTest {
    private val json = SubshellNetworkJson.providerJson

    private fun parse(data: String): Post =
        json.decodeFromString(RedditThingDto.serializer(), """{"kind":"t3","data":$data}""").data.toPost(0L)

    private val original = "https://i.redd.it/photo.jpg"
    private fun copy(width: Int) = "https://preview.redd.it/photo.jpg?width=$width&s=sig$width"

    private val imagePost = """{"id":"a1","name":"t3_a1","title":"A photo","post_hint":"image","domain":"i.redd.it",
        |"url_overridden_by_dest":"$original","preview":{"images":[{"source":{"url":"https://preview.redd.it/photo.jpg?s=full","width":4000,"height":3000},
        |"resolutions":[{"url":"https://preview.redd.it/photo.jpg?width=108&amp;s=sig108","width":108,"height":81},
        |{"url":"https://preview.redd.it/photo.jpg?width=640&amp;s=sig640","width":640,"height":480},
        |{"url":"https://preview.redd.it/photo.jpg?width=1080&amp;s=sig1080","width":1080,"height":810},
        |{"url":"http://preview.redd.it/insecure.jpg","width":960,"height":720}]}]}}""".trimMargin()

    @Test
    fun anImagePostKeepsRedditsScaledCopiesAndTheOriginal() {
        val post = parse(imagePost)
        assertEquals(PostKind.IMAGE, post.kind)
        assertEquals(original, post.remoteImageUri)
        assertEquals(
            listOf(ScaledImage(copy(108), 108), ScaledImage(copy(640), 640), ScaledImage(copy(1080), 1080)),
            post.scaledImages,
        )
    }

    @Test
    fun aGalleryKeepsEachPicturesCopiesAndAGifKeepsNone() {
        val post = parse(
            """{"id":"g1","name":"t3_g1","title":"Gallery","is_gallery":true,
            |"gallery_data":{"items":[{"media_id":"m1"},{"media_id":"m2"}]},
            |"media_metadata":{
            |"m1":{"status":"valid","e":"Image","m":"image/jpeg","s":{"x":3000,"y":2000,"u":"https://preview.redd.it/m1.jpg?s=full"},
            |"p":[{"x":320,"y":213,"u":"https://preview.redd.it/m1.jpg?width=320&amp;s=a"},{"x":1080,"y":720,"u":"https://preview.redd.it/m1.jpg?width=1080&amp;s=b"}]},
            |"m2":{"status":"valid","e":"AnimatedImage","m":"image/gif","s":{"x":500,"y":500,"gif":"https://i.redd.it/m2.gif","u":"https://preview.redd.it/m2.gif?s=full"},"p":[]}}}""".trimMargin(),
        )
        assertEquals(PostKind.GALLERY, post.kind)
        assertEquals(
            listOf(
                ScaledImage("https://preview.redd.it/m1.jpg?width=320&s=a", 320),
                ScaledImage("https://preview.redd.it/m1.jpg?width=1080&s=b", 1080),
            ),
            post.gallery[0].scaledImages,
        )
        assertEquals(emptyList<ScaledImage>(), post.gallery[1].scaledImages)
        assertEquals(MediaFormat.GIF, post.gallery[1].format)
    }

    @Test
    fun theCardTakesTheSmallestCopyAtLeastAsWideAsTheScreenElseTheOriginal() {
        val post = parse(imagePost)
        assertEquals(copy(1080), post.feedImageUri(1080))
        assertEquals(copy(640), post.feedImageUri(600))
        assertEquals(copy(108), post.feedImageUri(1))
        assertEquals(original, post.feedImageUri(1600))
        assertEquals(original, post.feedImageUri(0))
        assertEquals(original, post.copy(scaledImages = emptyList()).feedImageUri(1080))
    }

    @Test
    fun saveForOfflineStoresTheCopyTheCardShowsAndAGifItsOriginal() {
        val post = parse(imagePost)
        assertEquals(listOf(copy(1080)), offlineImageUris(post, targetWidthPx = 1080))
        val gallery = post.copy(
            remoteImageUri = null,
            scaledImages = emptyList(),
            gallery = listOf(
                GalleryItem("m1", "a", format = MediaFormat.IMAGE, remoteImageUri = original, scaledImages = listOf(ScaledImage(copy(1080), 1080))),
                GalleryItem("m2", "b", format = MediaFormat.GIF, remoteImageUri = "https://i.redd.it/m2.gif", scaledImages = listOf(ScaledImage(copy(640), 640))),
            ),
        )
        assertEquals(listOf(copy(1080), "https://i.redd.it/m2.gif"), offlineImageUris(gallery, targetWidthPx = 1080))
    }

    private val cached = Post(
        id = "t3_a1",
        community = "photos",
        author = "someone",
        age = "1h",
        title = "A photo",
        score = 1,
        comments = 0,
        kind = PostKind.IMAGE,
        remoteImageUri = original,
        scaledImages = listOf(ScaledImage(copy(640), 640), ScaledImage(copy(1080), 1080)),
        gallery = listOf(
            GalleryItem("m1", "Image 1", format = MediaFormat.IMAGE, remoteImageUri = original, scaledImages = listOf(ScaledImage(copy(320), 320))),
        ),
        crosspost = CrosspostPreview(
            community = "pics",
            author = "other",
            title = "Original",
            score = 2,
            kind = PostKind.IMAGE,
            remoteImageUri = original,
            scaledImages = listOf(ScaledImage(copy(960), 960)),
        ),
    )

    @Test
    fun theCopiesSurviveTheCache() {
        assertEquals(cached, SubshellCacheCodec.decodePost(SubshellCacheCodec.encodePost(cached)))
    }

    @Test
    fun payloadsWrittenBeforeTheFieldReadWithoutCopies() {
        val fields = SubshellCacheCodec.decodeMutationFields(SubshellCacheCodec.encodePost(cached), expectedSize = 39)
        // The gallery list (field 14) and the crosspost (field 16) as an older
        // build wrote them: 9 gallery fields, 25 crosspost fields.
        val galleryItems = SubshellCacheCodec.decodeMutationFields(fields[14]!!, expectedSize = 1)
        val oldItem = SubshellCacheCodec.encodeMutationFields(
            *SubshellCacheCodec.decodeMutationFields(galleryItems[0]!!, expectedSize = 10).take(9).toTypedArray(),
        )
        val oldCrosspost = SubshellCacheCodec.encodeMutationFields(
            *SubshellCacheCodec.decodeMutationFields(fields[16]!!, expectedSize = 26).take(25).toTypedArray(),
        )
        val historical = fields.take(38).toMutableList().apply {
            this[14] = SubshellCacheCodec.encodeMutationFields(oldItem)
            this[16] = oldCrosspost
        }
        val decoded = SubshellCacheCodec.decodePost(SubshellCacheCodec.encodeMutationFields(*historical.toTypedArray()))
        assertEquals(
            cached.copy(
                scaledImages = emptyList(),
                gallery = cached.gallery.map { it.copy(scaledImages = emptyList()) },
                crosspost = cached.crosspost!!.copy(scaledImages = emptyList()),
            ),
            decoded,
        )
    }
}
