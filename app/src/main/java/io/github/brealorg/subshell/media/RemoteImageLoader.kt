package io.github.brealorg.subshell.media

import io.github.brealorg.subshell.offline.OfflineImageStore
import io.github.brealorg.subshell.data.network.toNetworkTransportFailureKind
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.data.error.LocalFailureKind
import io.github.brealorg.subshell.data.network.NetworkProtocolFailureKind
import io.github.brealorg.subshell.data.network.NetworkTransportFailureKind
import io.github.brealorg.subshell.data.linkpreview.PublicPreviewDns
import io.github.brealorg.subshell.data.linkpreview.isStructurallySafePreviewUrl
import io.github.brealorg.subshell.data.network.SubshellNetworkTransport
import io.github.brealorg.subshell.data.network.isRetryableHttpStatus
import io.github.brealorg.subshell.data.network.isRetryableTransportFailure
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class RemoteAnimatedImage(
    val encodedBytes: ByteArray,
    val drawable: Drawable,
    val width: Int,
    val height: Int,
)

/** ISSUE315_A_PICTURE_IS_DECODED_TO_THE_SIZE_SHOWN_V1: the area in pixels a picture covers. */
internal data class RemoteImageCover(val widthPx: Int, val heightPx: Int)

/**
 * ISSUE315_A_PICTURE_IS_DECODED_TO_THE_SIZE_SHOWN_V1 (#315): the size a
 * [width] x [height] picture is decoded to: just large enough to fill [cover]
 * (all of it when null), never over [maxDimension], never enlarged.
 */
internal fun decodedImageSize(
    width: Int,
    height: Int,
    cover: RemoteImageCover?,
    maxDimension: Int,
): Pair<Int, Int> {
    val cap = maxDimension.toDouble() / maxOf(width, height)
    val fill = cover?.let { maxOf(it.widthPx.toDouble() / width, it.heightPx.toDouble() / height) } ?: 1.0
    val scale = minOf(1.0, cap, fill)
    if (scale >= 1.0) return width to height
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}

/**
 * MEDIAAUDIT01_A_DECODE_RESERVES_ITS_PIXELS_V1: what a decode reserves from
 * [RemoteMediaMemoryBudget]: the decoded bitmap (4 bytes a pixel at the size it is
 * decoded to), not the file. A 300 KB PNG of 2048 x 2048 reserved 1 MiB and took 16.
 * The header is read without decoding; when it cannot be read, the file's size.
 */
internal fun decodeReservationBytes(bytes: ByteArray, cover: RemoteImageCover?): Long {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return bytes.size.toLong()
    val (width, height) = decodedImageSize(bounds.outWidth, bounds.outHeight, cover, RemoteImageLoader.REMOTE_IMAGE_MAX_DIMENSION)
    return maxOf(bytes.size.toLong(), width.toLong() * height.toLong() * 4L)
}

/** Before Android 9: the power of two that fits [maxDimension] and still fills [cover]. */
internal fun imageSampleSize(width: Int, height: Int, cover: RemoteImageCover?, maxDimension: Int): Int {
    var sampleSize = 1
    while (width / sampleSize > maxDimension || height / sampleSize > maxDimension) sampleSize *= 2
    if (cover != null) {
        while (width / (sampleSize * 2) >= cover.widthPx && height / (sampleSize * 2) >= cover.heightPx) sampleSize *= 2
    }
    return sampleSize
}

internal sealed interface RemoteMediaLoadResult<out T> {
    data class Ready<T>(val value: T) : RemoteMediaLoadResult<T>
    data class Failed(val details: FailureDetails) : RemoteMediaLoadResult<Nothing>
}

internal const val REMOTE_IMAGE_MAX_TRUSTED_REDIRECTS = 1

/**
 * ISSUE228_HTTP_IMAGES_ARE_TRIED_OVER_HTTPS_V1 (owner, #228): an image linked
 * over plain http (old posts and comments) is asked for at the same address
 * over https; most hosts serve both. A link with credentials stays refused.
 * Redirects keep the https-only rule.
 */
internal fun remoteImageRequestUrl(uri: String): HttpUrl? {
    val parsed = uri.toHttpUrlOrNull() ?: return null
    return if (parsed.scheme == "http" && parsed.username.isEmpty() && parsed.password.isEmpty()) {
        parsed.newBuilder().scheme("https").build()
    } else {
        parsed
    }
}

internal fun isSupportedRemoteImageRedirectCode(code: Int): Boolean =
    code == 301 ||
        code == 302 ||
        code == 303 ||
        code == 307 ||
        code == 308

private fun isRedditMatrixMediaPath(encodedPath: String): Boolean =
    encodedPath.startsWith("/_matrix/media/", ignoreCase = true) ||
        encodedPath.startsWith("/_matrix/client/v1/media/", ignoreCase = true)

internal fun resolveTrustedRedditMatrixMediaRedirect(
    source: HttpUrl,
    location: String?,
): HttpUrl? {
    if (!source.isHttps ||
        !source.host.equals("matrix.redditspace.com", ignoreCase = true) ||
        !isRedditMatrixMediaPath(source.encodedPath)
    ) {
        return null
    }
    val target = location
        ?.trim()
        ?.takeIf(String::isNotEmpty)
        ?.let(source::resolve)
        ?: return null
    val targetIsMatrixMedia =
        target.host.equals("matrix.redditspace.com", ignoreCase = true) &&
            isRedditMatrixMediaPath(target.encodedPath)
    val targetIsRedditImageCdn =
        target.host.lowercase() in setOf(
            "i.redd.it",
            "preview.redd.it",
            "external-preview.redd.it",
            "reddit-uploaded-media.s3-accelerate.amazonaws.com",
        ) &&
            target.encodedPath.isNotBlank() &&
            target.encodedPath != "/"
    if (!target.isHttps ||
        target.username.isNotEmpty() ||
        target.password.isNotEmpty() ||
        (!targetIsMatrixMedia && !targetIsRedditImageCdn) ||
        target.queryParameterNames.any { name ->
            name.equals("access_token", ignoreCase = true)
        }
    ) {
        return null
    }
    return target
}

internal fun isAllowedRemoteImageContentType(
    host: String,
    encodedPath: String,
    type: String?,
    subtype: String?,
): Boolean {
    if (type.equals("image", ignoreCase = true)) return true
    return host.equals("matrix.redditspace.com", ignoreCase = true) &&
        isRedditMatrixMediaPath(encodedPath) &&
        type.equals("application", ignoreCase = true) &&
        subtype.equals("octet-stream", ignoreCase = true)
}

/** MEDIAGONE01: a 404/410 source no longer exists (removed post, deleted upload). */
internal fun FailureDetails.isRemoteMediaGone(): Boolean = httpStatusCode == 404 || httpStatusCode == 410

/**
 * MEDIAGONE01_MEDIA_SCOPE_NAMES_THE_SOURCE_V1: the diagnostic scope of an
 * image or GIF failure names the kind of source (no address), so a report
 * tells i.redd.it, previews, imgur and other hosts apart.
 */
internal fun remoteMediaDiagnosticScope(kind: String, uri: String?): String {
    // ISSUE262: a failed gallery image's internal address is served by i.redd.it.
    val host = failedGalleryImageCandidates(uri.orEmpty())?.let { "i.redd.it" }
        ?: remoteImageRequestUrl(uri.orEmpty())?.host?.lowercase().orEmpty()
    val source = when {
        host == "i.redd.it" -> "i_redd_it"
        host == "preview.redd.it" -> "preview_redd_it"
        host == "external-preview.redd.it" -> "external_preview"
        host.endsWith("redditmedia.com") || host.endsWith("redditstatic.com") -> "redditmedia"
        host == "imgur.com" || host.endsWith(".imgur.com") -> "imgur"
        host.endsWith("giphy.com") -> "giphy"
        else -> "other"
    }
    return "${kind}_$source"
}

internal object RemoteImageLoader {
    private val bitmapCache = object : LruCache<String, Bitmap>(REMOTE_IMAGE_MEMORY_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1_024).coerceAtLeast(1)
    }

    private val goneCache = LruCache<String, FailureDetails>(REMOTE_GONE_CACHE_ENTRIES)
    private val encodedCache = object : LruCache<String, ByteArray>(REMOTE_IMAGE_ENCODED_CACHE_KB) {
        override fun sizeOf(key: String, value: ByteArray): Int =
            (value.size / 1_024).coerceAtLeast(1)
    }

    /**
     * ISSUE314_IMAGE_MEMORY_CACHES_FOLLOW_THE_DEVICE_V1 (#314): the caches are
     * sized from the memory Android gives the app ([imageMemoryCacheSizesKb]);
     * called once by [io.github.brealorg.subshell.SubshellApplication]. Until
     * then (tests, workers before the application) they keep 24 MB each.
     */
    internal fun sizeMemoryCaches(memoryClassMb: Int) {
        val (decodedKb, encodedKb) = imageMemoryCacheSizesKb(memoryClassMb)
        resizeMemoryCachesKb(decodedKb, encodedKb)
    }

    internal fun resizeMemoryCachesKb(decodedKb: Int, encodedKb: Int) {
        bitmapCache.resize(decodedKb)
        encodedCache.resize(encodedKb)
        encodedCacheLimitKb = encodedKb
    }

    // The encoded cache's limit, read by [shouldCacheEncodedImage] without the cache.
    @Volatile
    private var encodedCacheLimitKb = REMOTE_IMAGE_ENCODED_CACHE_KB

    /** The size every process starts with, until [sizeMemoryCaches] runs. */
    internal const val DEFAULT_MEMORY_CACHE_KB = 24 * 1_024

    /**
     * ISSUE314_IMAGE_MEMORY_IS_RELEASED_ON_TRIM_V1 (#314): when the app's UI is
     * hidden both caches drop to half; when Android asks a background app for
     * memory they are emptied. The record of gone sources is kept (small, and
     * it saves a request).
     */
    internal fun onTrimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                bitmapCache.evictAll()
                encodedCache.evictAll()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                bitmapCache.trimToSize(bitmapCache.maxSize() / 2)
                encodedCache.trimToSize(encodedCache.maxSize() / 2)
            }
            // MEDIAAUDIT01_A_RUNNING_APP_SHORT_OF_MEMORY_TRIMS_TOO_V1: Android 8-13 tell
            // an app in use that memory runs low; those levels trimmed nothing.
            level >= TRIM_RUNNING_CRITICAL -> {
                bitmapCache.evictAll()
                encodedCache.evictAll()
            }
            level >= TRIM_RUNNING_LOW -> {
                bitmapCache.trimToSize(bitmapCache.maxSize() / 2)
                encodedCache.trimToSize(encodedCache.maxSize() / 2)
            }
        }
    }

    // ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW / _CRITICAL, deprecated since API 34
    // (Android 14 no longer sends them) and still sent below it.
    private const val TRIM_RUNNING_LOW = 10
    private const val TRIM_RUNNING_CRITICAL = 15

    /** Test hook: (decoded, encoded) bytes held now and the caches' limits, in KB. */
    internal fun memoryCacheUse(): List<Int> =
        listOf(bitmapCache.size(), encodedCache.size(), bitmapCache.maxSize(), encodedCache.maxSize())

    // STEP3_IMAGE_LOADER_CALL_FACTORY_IS_A_PARAMETER_V1: the network is a
    // parameter (default: the shared media read client) so a test can answer
    // the request; every caller uses the default.
    /** The decoded image already in memory, read without waiting (VIDEOTABSWITCH01). */
    fun cachedBitmap(uri: String, cover: RemoteImageCover? = null): Bitmap? = bitmapCache.get(bitmapKey(uri, cover))

    // ISSUE265_SAVE_FOR_OFFLINE_V1: images saved for offline reading are read
    // before the network. Set once by MainActivity and the save worker; null
    // in tests that do not provide one.
    @Volatile
    internal var offlineImageStore: OfflineImageStore? = null

    // ISSUE313_IMAGES_HAVE_A_DISK_CACHE_V1 (#313): displayed images kept on disk
    // between runs. Set once by MainActivity; null in tests and workers.
    @Volatile
    internal var imageDiskCache: OfflineImageStore? = null

    /**
     * Saves one image for offline reading with the same HTTPS, host, redirect,
     * content-type and size rules as display. True when it is stored (already
     * or now).
     */
    internal suspend fun saveForOffline(
        uri: String,
        store: OfflineImageStore,
        callFactory: Call.Factory = publicMediaReadCallFactory,
    ): Boolean {
        if (withContext(Dispatchers.IO) { store.contains(uri) }) return true
        val bytes = when (val result = loadEncodedBytes(uri, callFactory, skipOfflineStore = true)) {
            is RemoteMediaLoadResult.Ready -> result.value
            is RemoteMediaLoadResult.Failed -> return false
        }
        return withContext(Dispatchers.IO) { store.write(uri, bytes) }
    }

    /** The memory cache keeps a picture decoded for a small area apart from the whole one. */
    private fun bitmapKey(uri: String, cover: RemoteImageCover?): String =
        if (cover == null) uri else "$uri\n${cover.widthPx}x${cover.heightPx}"

    /**
     * True when [uri] can be shown without the network. It only orders the
     * addresses; [load] still makes every check.
     */
    internal suspend fun isStoredLocally(uri: String, cover: RemoteImageCover? = null): Boolean =
        // MEDIAAUDIT01_A_THUMBNAIL_DECODED_IN_MEMORY_COUNTS_AS_STORED_V1: thumbnails are
        // kept under the cover's key, so the bare address missed them every time.
        bitmapCache.get(uri) != null || bitmapCache.get(bitmapKey(uri, cover)) != null ||
            encodedCache.get(uri) != null || withContext(Dispatchers.IO) {
            offlineImageStore?.contains(uri) == true || imageDiskCache?.contains(imageDiskCacheKey(uri)) == true
        }

    /** [cover] null: the whole picture (up to 2048 px), as the viewer needs it. */
    suspend fun load(
        uri: String,
        callFactory: Call.Factory = publicMediaReadCallFactory,
        cover: RemoteImageCover? = null,
    ): RemoteMediaLoadResult<Bitmap> {
        (bitmapCache.get(uri) ?: bitmapCache.get(bitmapKey(uri, cover)))?.let { return RemoteMediaLoadResult.Ready(it) }
        val bytes = when (val result = loadEncodedBytes(uri, callFactory)) {
            is RemoteMediaLoadResult.Ready -> result.value
            is RemoteMediaLoadResult.Failed -> return result
        }
        val bitmap = try {
            RemoteMediaMemoryBudget.shared.withReservation(decodeReservationBytes(bytes, cover)) {
                withContext(Dispatchers.Default) { decodeBoundedBitmap(bytes, cover) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            // MEDIA02: an image too large for the heap fails to show; it must
            // not take the app down.
            null
        } ?: return RemoteMediaLoadResult.Failed(
            FailureDetails(
                retryable = false,
                localKind = LocalFailureKind.DECODING,
            ),
        )
        bitmapCache.put(bitmapKey(uri, cover), bitmap)
        return RemoteMediaLoadResult.Ready(bitmap)
    }

    /**
     * ISSUE35_MEDIA_STREAMING_V1: streams remote media into [file] for sharing
     * and saving, with the same HTTPS, trusted-redirect and content-type rules
     * as display loading but no size cap and nothing held in memory. Ready
     * carries the leading bytes of the file, for type detection.
     */
    internal suspend fun downloadToFile(uri: String, file: File): RemoteMediaLoadResult<ByteArray> {
        failedGalleryImageCandidates(uri)?.let { candidates ->
            var last: RemoteMediaLoadResult<ByteArray> = RemoteMediaLoadResult.Failed(
                FailureDetails(retryable = false, localKind = LocalFailureKind.VALIDATION),
            )
            for (candidate in candidates) {
                last = downloadToFile(candidate, file)
                if (last is RemoteMediaLoadResult.Ready) return last
                if (!(last as RemoteMediaLoadResult.Failed).details.isRemoteMediaGone()) return last
            }
            return last
        }
        val parsed = remoteImageRequestUrl(uri)
            ?: return RemoteMediaLoadResult.Failed(
                FailureDetails(
                    retryable = false,
                    localKind = LocalFailureKind.VALIDATION,
                ),
            )
        if (!isPublicRemoteMediaUrl(parsed)) {
            return RemoteMediaLoadResult.Failed(
                FailureDetails(
                    retryable = false,
                    localKind = LocalFailureKind.SECURITY,
                ),
            )
        }
        val result = try {
            withContext(Dispatchers.IO) {
                loadEncodedBytesFromNetwork(parsed, sink = file)
            }
        } catch (cancelled: CancellationException) {
            file.delete()
            throw cancelled
        } catch (error: IOException) {
            RemoteMediaLoadResult.Failed(error.toFailureDetails())
        }
        if (result is RemoteMediaLoadResult.Failed) file.delete()
        return result
    }

    suspend fun loadAnimated(
        uri: String,
        callFactory: Call.Factory = publicMediaReadCallFactory,
    ): RemoteMediaLoadResult<RemoteAnimatedImage> {
        // MEDIAGONE01_LARGE_GIFS_UP_TO_100_MB_V1 (owner 2026-10-18): a report
        // showed a GIF over the 40 MB image limit; GIFs may be 100 MB. The bytes
        // are held in memory; an out-of-memory decode still fails quietly.
        val bytes = when (val result = loadEncodedBytes(uri, callFactory, REMOTE_GIF_MAX_BYTES)) {
            is RemoteMediaLoadResult.Ready -> result.value
            is RemoteMediaLoadResult.Failed -> return result
        }
        val drawable = try {
            RemoteMediaMemoryBudget.shared.withReservation(bytes.size.toLong()) {
                withContext(Dispatchers.Default) {
                    decodeRemoteDrawable(bytes)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } ?: return RemoteMediaLoadResult.Failed(
            FailureDetails(
                retryable = false,
                localKind = LocalFailureKind.DECODING,
            ),
        )
        return RemoteMediaLoadResult.Ready(
            RemoteAnimatedImage(
                encodedBytes = bytes,
                drawable = drawable,
                width = drawable.intrinsicWidth.coerceAtLeast(1),
                height = drawable.intrinsicHeight.coerceAtLeast(1),
            ),
        )
    }

    private suspend fun loadEncodedBytes(
        uri: String,
        callFactory: Call.Factory = publicMediaReadCallFactory,
        maxBytes: Long = REMOTE_IMAGE_MAX_BYTES,
        skipOfflineStore: Boolean = false,
    ): RemoteMediaLoadResult<ByteArray> {
        encodedCache.get(uri)?.let { return RemoteMediaLoadResult.Ready(it) }
        // ISSUE262_FAILED_GALLERY_IMAGES_STILL_SHOW_V1: the first extension
        // i.redd.it serves; each candidate keeps its own gone/encoded caching.
        failedGalleryImageCandidates(uri)?.let { candidates ->
            if (!skipOfflineStore) readOfflineImage(uri)?.let { return RemoteMediaLoadResult.Ready(it) }
            var last: RemoteMediaLoadResult<ByteArray> = RemoteMediaLoadResult.Failed(
                FailureDetails(retryable = false, localKind = LocalFailureKind.VALIDATION),
            )
            for (candidate in candidates) {
                last = loadEncodedBytes(candidate, callFactory, maxBytes, skipOfflineStore)
                if (last is RemoteMediaLoadResult.Ready) {
                    if (shouldCacheEncodedImage(last.value.size)) encodedCache.put(uri, last.value)
                    return last
                }
                if (!(last as RemoteMediaLoadResult.Failed).details.isRemoteMediaGone()) return last
            }
            return last
        }
        goneCache.get(uri)?.let { return RemoteMediaLoadResult.Failed(it) }
        val parsed = remoteImageRequestUrl(uri)
            ?: return RemoteMediaLoadResult.Failed(
                FailureDetails(
                    retryable = false,
                    localKind = LocalFailureKind.VALIDATION,
                ),
            )
        if (!isPublicRemoteMediaUrl(parsed)) {
            return RemoteMediaLoadResult.Failed(
                FailureDetails(
                    retryable = false,
                    localKind = LocalFailureKind.SECURITY,
                ),
            )
        }
        // ISSUE265_SAVE_FOR_OFFLINE_V1: a saved image is read only for an
        // address that passed the same checks as the network.
        if (!skipOfflineStore) readOfflineImage(uri)?.let { return RemoteMediaLoadResult.Ready(it) }
        // ISSUE313_IMAGES_HAVE_A_DISK_CACHE_V1: read only for an address that
        // passed the same checks as the network; bytes were written only after
        // the network read passed its content-type and size checks.
        readDiskCachedImage(uri)?.let { return RemoteMediaLoadResult.Ready(it) }

        val result = try {
            withContext(Dispatchers.IO) {
                loadEncodedBytesFromNetwork(parsed, callFactory = callFactory, maxBytes = maxBytes)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            RemoteMediaLoadResult.Failed(error.toFailureDetails())
        } catch (_: OutOfMemoryError) {
            RemoteMediaLoadResult.Failed(
                FailureDetails(
                    retryable = false,
                    localKind = LocalFailureKind.DECODING,
                ),
            )
        }

        if (result is RemoteMediaLoadResult.Ready && shouldCacheEncodedImage(result.value.size)) {
            encodedCache.put(uri, result.value)
        }
        if (result is RemoteMediaLoadResult.Ready) writeDiskCachedImage(uri, result.value)
        // MEDIAGONE01_A_GONE_SOURCE_IS_NOT_FETCHED_AGAIN_V1: a 404/410 source is
        // remembered for the session, so scrolling back does not fetch (and
        // report) the dead link again.
        if (result is RemoteMediaLoadResult.Failed && result.details.isRemoteMediaGone()) {
            goneCache.put(uri, result.details)
        }
        return result
    }

    private suspend fun readDiskCachedImage(uri: String): ByteArray? {
        val cache = imageDiskCache ?: return null
        val cached = withContext(Dispatchers.IO) { cache.read(imageDiskCacheKey(uri)) } ?: return null
        if (shouldCacheEncodedImage(cached.size)) encodedCache.put(uri, cached)
        return cached
    }

    private suspend fun writeDiskCachedImage(uri: String, bytes: ByteArray) {
        val cache = imageDiskCache ?: return
        if (bytes.size > IMAGE_DISK_CACHE_MAX_FILE_BYTES) return
        withContext(Dispatchers.IO) { cache.write(imageDiskCacheKey(uri), bytes) }
    }

    private suspend fun readOfflineImage(uri: String): ByteArray? {
        val store = offlineImageStore ?: return null
        val saved = withContext(Dispatchers.IO) { store.read(uri) } ?: return null
        if (shouldCacheEncodedImage(saved.size)) encodedCache.put(uri, saved)
        return saved
    }

    private sealed interface RemoteImageHttpOutcome {
        data class Redirect(
            val target: HttpUrl,
            val statusCode: Int,
        ) : RemoteImageHttpOutcome

        data class Terminal(
            val result: RemoteMediaLoadResult<ByteArray>,
        ) : RemoteImageHttpOutcome
    }

    private suspend fun loadEncodedBytesFromNetwork(
        initialUrl: HttpUrl,
        sink: File? = null,
        callFactory: Call.Factory = publicMediaReadCallFactory,
        maxBytes: Long = REMOTE_IMAGE_MAX_BYTES,
    ): RemoteMediaLoadResult<ByteArray> {
        var currentUrl = initialUrl
        var followedRedirects = 0
        while (true) {
            when (val outcome = executeRemoteImageRequest(currentUrl, sink, callFactory, maxBytes)) {
                is RemoteImageHttpOutcome.Redirect -> {
                    if (followedRedirects >= REMOTE_IMAGE_MAX_TRUSTED_REDIRECTS) {
                        return RemoteMediaLoadResult.Failed(
                            FailureDetails(
                                httpStatusCode = outcome.statusCode,
                                retryable = false,
                            ),
                        )
                    }
                    currentUrl = outcome.target
                    followedRedirects += 1
                }
                is RemoteImageHttpOutcome.Terminal -> return outcome.result
            }
        }
    }

    private suspend fun executeRemoteImageRequest(
        url: HttpUrl,
        sink: File? = null,
        callFactory: Call.Factory = publicMediaReadCallFactory,
        maxBytes: Long = REMOTE_IMAGE_MAX_BYTES,
    ): RemoteImageHttpOutcome {
        // MEDIA02_CANCELLABLE_MEDIA_BODY_READS_V1: the body copy loops run on
        // a blocking IO thread; they stop as soon as this coroutine is
        // cancelled instead of transferring the whole body first.
        val job = currentCoroutineContext()[Job]
        val stillWanted = { job?.isActive != false }
        val call = callFactory.newCall(
            Request.Builder()
                .url(url)
                .get()
                .header("Accept", "image/*")
                .header("User-Agent", REMOTE_IMAGE_USER_AGENT)
                .build(),
        )
        return call.awaitResponse().use { response ->
            if (isSupportedRemoteImageRedirectCode(response.code)) {
                val target = resolveTrustedRedditMatrixMediaRedirect(
                    source = url,
                    location = response.header("Location"),
                )
                if (target != null) {
                    RemoteImageHttpOutcome.Redirect(
                        target = target,
                        statusCode = response.code,
                    )
                } else {
                    RemoteImageHttpOutcome.Terminal(
                        RemoteMediaLoadResult.Failed(
                            FailureDetails(
                                httpStatusCode = response.code,
                                retryable = false,
                                localKind = LocalFailureKind.SECURITY,
                            ),
                        ),
                    )
                }
            } else {
                RemoteImageHttpOutcome.Terminal(
                    when {
                        !response.isSuccessful -> RemoteMediaLoadResult.Failed(
                            FailureDetails(
                                httpStatusCode = response.code,
                                retryable = isRetryableHttpStatus(response.code),
                            ),
                        )
                        !isAllowedRemoteImageContentType(
                            host = url.host,
                            encodedPath = url.encodedPath,
                            type = response.body.contentType()?.type,
                            subtype = response.body.contentType()?.subtype,
                        ) -> RemoteMediaLoadResult.Failed(
                            FailureDetails(
                                retryable = false,
                                protocolKind = NetworkProtocolFailureKind.UNEXPECTED_CONTENT_TYPE,
                            ),
                        )
                        response.body.contentLength() == 0L -> RemoteMediaLoadResult.Failed(
                            FailureDetails(
                                retryable = false,
                                protocolKind = NetworkProtocolFailureKind.EMPTY_BODY,
                            ),
                        )
                        sink == null &&
                            response.body.contentLength() > maxBytes -> RemoteMediaLoadResult.Failed(
                            FailureDetails(
                                retryable = false,
                                protocolKind = NetworkProtocolFailureKind.BODY_TOO_LARGE,
                            ),
                        )
                        sink != null -> streamImageBodyToFile(response, sink, stillWanted)
                        // SECAUDIT13_MEDIA_BYTES_SHARE_ONE_MEMORY_BUDGET_V1: the
                        // declared length, or the cap when the server sends none.
                        else -> RemoteMediaMemoryBudget.shared.withReservation(
                            response.body.contentLength().takeIf { it > 0L } ?: maxBytes,
                        ) {
                            readBoundedImageBody(response, stillWanted, maxBytes)
                        }
                    },
                )
            }
        }
    }

    private fun readBoundedImageBody(
        response: Response,
        stillWanted: () -> Boolean,
        maxBytes: Long,
    ): RemoteMediaLoadResult<ByteArray> {
        val bytes = response.body.byteStream().use { input ->
            readBoundedMediaBytes(
                input = input,
                declaredLength = response.body.contentLength(),
                maxBytes = maxBytes,
                stillWanted = stillWanted,
            )
        } ?: return RemoteMediaLoadResult.Failed(
            FailureDetails(
                retryable = false,
                protocolKind = NetworkProtocolFailureKind.BODY_TOO_LARGE,
            ),
        )
        return if (bytes.isEmpty()) {
            RemoteMediaLoadResult.Failed(
                FailureDetails(
                    retryable = false,
                    protocolKind = NetworkProtocolFailureKind.EMPTY_BODY,
                ),
            )
        } else {
            RemoteMediaLoadResult.Ready(bytes)
        }
    }

    private fun streamImageBodyToFile(
        response: Response,
        file: File,
        stillWanted: () -> Boolean,
    ): RemoteMediaLoadResult<ByteArray> {
        val streamed = response.body.byteStream().use { input ->
            streamToFileKeepingLeadingBytes(input, file, REMOTE_MEDIA_LEADING_BYTES, stillWanted)
        }
        return if (streamed.totalBytes == 0L) {
            RemoteMediaLoadResult.Failed(
                FailureDetails(
                    retryable = false,
                    protocolKind = NetworkProtocolFailureKind.EMPTY_BODY,
                ),
            )
        } else {
            RemoteMediaLoadResult.Ready(streamed.leadingBytes)
        }
    }

    private fun IOException.toFailureDetails(): FailureDetails {
        // NET03_TLS_ONLY_FOR_HANDSHAKE_FAILURES_V1
        val kind = toNetworkTransportFailureKind()
        return FailureDetails(
            retryable = isRetryableTransportFailure(kind),
            transportKind = kind,
        )
    }

    private fun decodeRemoteDrawable(bytes: ByteArray): Drawable? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeAnimatedDrawable(bytes)
        } else {
            // LOW_MEDIA_BOUNDED_DECODE_BEFORE_P_V1 (OCB-646): before Android 9
            // the drawable is static anyway; decode it bounded like any image.
            decodeBoundedBitmap(bytes)?.let { bitmap ->
                android.graphics.drawable.BitmapDrawable(null as android.content.res.Resources?, bitmap)
            }
        }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeAnimatedDrawable(bytes: ByteArray): Drawable =
        ImageDecoder.decodeDrawable(
            ImageDecoder.createSource(ByteBuffer.wrap(bytes).asReadOnlyBuffer()),
        ) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val largest = maxOf(width, height)
            if (largest > REMOTE_IMAGE_MAX_DIMENSION) {
                val scale = REMOTE_IMAGE_MAX_DIMENSION.toFloat() / largest.toFloat()
                decoder.setTargetSize(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }

    private fun decodeBoundedBitmap(bytes: ByteArray, cover: RemoteImageCover? = null): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeBitmapToSize(bytes, cover)
        } else {
            decodeSampledBitmap(bytes, cover)
        }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeBitmapToSize(bytes: ByteArray, cover: RemoteImageCover?): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            // Software pixels: the notification icon and others read them.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            // As BitmapFactory did: a cut-off file shows the part that came.
            decoder.setOnPartialImageListener { true }
            val (width, height) = decodedImageSize(info.size.width, info.size.height, cover, REMOTE_IMAGE_MAX_DIMENSION)
            if (width != info.size.width || height != info.size.height) decoder.setTargetSize(width, height)
        }

    private fun decodeSampledBitmap(bytes: ByteArray, cover: RemoteImageCover?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sampleSize = imageSampleSize(bounds.outWidth, bounds.outHeight, cover, REMOTE_IMAGE_MAX_DIMENSION)
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize },
        )
    }

    private suspend fun Call.awaitResponse(): Response =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        continuation.resume(response) { _, responseToClose, _ ->
                            responseToClose.close()
                        }
                    }
                },
            )
        }

    /**
     * MEDIA02: an encoded image larger than a quarter of the cache is not
     * kept. LruCache evicts everything to fit an entry, and one larger than
     * the whole cache (the display cap is 40 MiB, the cache 24 MiB) emptied
     * it and was not kept either. #314: a quarter of the cache's current size.
     */
    internal fun shouldCacheEncodedImage(sizeBytes: Int): Boolean =
        sizeBytes / 1_024 <= encodedCacheLimitKb / 4

    // Display only: the whole body is held in memory before a bounded decode.
    // Sharing and saving stream to a file instead (downloadToFile).
    private const val REMOTE_IMAGE_MAX_BYTES = 40L * 1_024L * 1_024L
    private const val REMOTE_GIF_MAX_BYTES = 100L * 1_024L * 1_024L
    private const val REMOTE_GONE_CACHE_ENTRIES = 256
    private const val REMOTE_MEDIA_LEADING_BYTES = 16
    internal const val REMOTE_IMAGE_MAX_DIMENSION = 2_048
    private const val REMOTE_IMAGE_MEMORY_CACHE_KB = DEFAULT_MEMORY_CACHE_KB
    private const val REMOTE_IMAGE_ENCODED_CACHE_KB = DEFAULT_MEMORY_CACHE_KB
    private const val REMOTE_IMAGE_USER_AGENT = "subshell-media/1.0"
}

internal class StreamedFile(val totalBytes: Long, val leadingBytes: ByteArray)

/** Copies [input] into [file] without holding it in memory, keeping its first [leadingCount] bytes. */
internal fun streamToFileKeepingLeadingBytes(
    input: InputStream,
    file: File,
    leadingCount: Int,
    stillWanted: () -> Boolean = { true },
): StreamedFile {
    val leading = ByteArray(leadingCount)
    var leadingSize = 0
    var totalBytes = 0L
    FileOutputStream(file).use { output ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            if (!stillWanted()) throw CancellationException("Media download cancelled")
            val read = input.read(buffer)
            if (read < 0) break
            if (leadingSize < leading.size) {
                val take = minOf(read, leading.size - leadingSize)
                buffer.copyInto(leading, leadingSize, 0, take)
                leadingSize += take
            }
            output.write(buffer, 0, read)
            totalBytes += read
        }
        output.fd.sync()
    }
    return StreamedFile(totalBytes = totalBytes, leadingBytes = leading.copyOf(leadingSize))
}

/**
 * MEDIA02_BOUNDED_MEDIA_BYTES_V1
 * Reads at most [maxBytes] (null when the body is larger). A known
 * [declaredLength] is read straight into an array of that size, so the
 * common case holds the image once instead of twice (a growing buffer plus
 * its toByteArray copy). Stops when [stillWanted] turns false.
 */
internal fun readBoundedMediaBytes(
    input: InputStream,
    declaredLength: Long,
    maxBytes: Long,
    stillWanted: () -> Boolean = { true },
): ByteArray? {
    if (declaredLength > maxBytes) return null
    if (declaredLength > 0L) {
        val exact = ByteArray(declaredLength.toInt())
        var filled = 0
        while (filled < exact.size) {
            if (!stillWanted()) throw CancellationException("Media load cancelled")
            val read = input.read(exact, filled, exact.size - filled)
            // LOW_MEDIA_TRUNCATED_IMAGE_IS_NOT_COMPLETE_V1 (OCB-647): a body
            // that ends before its declared length is a failed read (retried),
            // not a complete image to decode and cache.
            if (read < 0) {
                throw java.io.EOFException("Image body ended after $filled of $declaredLength bytes")
            }
            filled += read
        }
        val next = input.read()
        if (next < 0) return exact
        // The server sent more than it declared: continue bounded.
        val output = ByteArrayOutputStream(exact.size + DEFAULT_BUFFER_SIZE)
        output.write(exact)
        output.write(next)
        return readRemainingBounded(input, output, maxBytes, stillWanted)
    }
    return readRemainingBounded(input, ByteArrayOutputStream(), maxBytes, stillWanted)
}

private fun readRemainingBounded(
    input: InputStream,
    output: ByteArrayOutputStream,
    maxBytes: Long,
    stillWanted: () -> Boolean,
): ByteArray? {
    if (output.size() > maxBytes) return null
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        if (!stillWanted()) throw CancellationException("Media load cancelled")
        val read = input.read(buffer)
        if (read < 0) break
        if (output.size().toLong() + read > maxBytes) return null
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}

/**
 * SECAUDIT14_POST_MEDIA_ONLY_FROM_PUBLIC_HOSTS_V1 (security audit #14): a post
 * can name an image on any https host, and loading it from a private address
 * (the reader's router, a LAN service) sent a blind GET from the reader's
 * device. Post media now follows the link-preview rule: https, no user info,
 * no local names or private literal addresses, and a host whose DNS answer is
 * private is refused at connect time.
 */
internal fun isPublicRemoteMediaUrl(url: HttpUrl): Boolean = isStructurallySafePreviewUrl(url)

internal val publicMediaReadCallFactory: Call.Factory by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    (SubshellNetworkTransport.mediaReadCallFactory as OkHttpClient).newBuilder()
        .dns(PublicPreviewDns)
        .build()
}

/** i.redd.it addresses to try for a failed gallery image, or null for any other address. */
internal fun failedGalleryImageCandidates(uri: String): List<String>? {
    val prefix = "${io.github.brealorg.subshell.data.network.reddit.FAILED_REDDIT_GALLERY_IMAGE_SCHEME}://"
    if (!uri.startsWith(prefix)) return null
    val mediaId = uri.removePrefix(prefix).takeIf { id -> id.isNotEmpty() && id.all(Char::isLetterOrDigit) }
        ?: return emptyList()
    // .jpg is not served (only .jpeg); .webp for an uploaded WebP (owner 2026-10-26).
    return listOf("jpeg", "png", "gif", "webp").map { extension -> "https://i.redd.it/$mediaId.$extension" }
}

/**
 * ISSUE314_IMAGE_MEMORY_CACHES_FOLLOW_THE_DEVICE_V1: (decoded, encoded) cache
 * sizes in KB for a memory class in MB. Decoded pictures get an eighth of it
 * (Google's guidance for a bitmap cache), 16-64 MB; the encoded bytes, which
 * #313's disk cache also holds, a sixteenth, 8-32 MB.
 */
internal fun imageMemoryCacheSizesKb(memoryClassMb: Int): Pair<Int, Int> {
    val decodedKb = (memoryClassMb * 1_024 / 8).coerceIn(16 * 1_024, 64 * 1_024)
    val encodedKb = (memoryClassMb * 1_024 / 16).coerceIn(8 * 1_024, 32 * 1_024)
    return decodedKb to encodedKb
}

/** ISSUE313_IMAGES_HAVE_A_DISK_CACHE_V1: a larger file (a long GIF) is not kept on disk. */
internal const val IMAGE_DISK_CACHE_MAX_FILE_BYTES = 20 * 1_024 * 1_024

/**
 * ISSUE313_IMAGES_HAVE_A_DISK_CACHE_V1: the disk cache key. Reddit's preview
 * hosts sign each address (`s=`); the same picture at the same width is one
 * entry whatever the signature. Every other address is its own key.
 */
internal fun imageDiskCacheKey(uri: String): String {
    val url = uri.toHttpUrlOrNull() ?: return uri
    if (url.host != "preview.redd.it" && url.host != "external-preview.redd.it") return uri
    if (url.queryParameter("s") == null) return uri
    return url.newBuilder().removeAllQueryParameters("s").build().toString()
}
