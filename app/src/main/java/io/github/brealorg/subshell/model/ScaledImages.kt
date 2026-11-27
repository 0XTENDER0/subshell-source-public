package io.github.brealorg.subshell.model

import android.util.DisplayMetrics

/**
 * ISSUE312_FEED_IMAGES_USE_REDDITS_SCALED_COPIES_V1 (owner #312): the smallest
 * of Reddit's scaled copies at least [targetWidthPx] wide, else the original.
 * Google: load images at the size they are shown.
 */
fun feedImageUri(original: String?, scaled: List<ScaledImage>, targetWidthPx: Int): String? {
    if (original == null || targetWidthPx <= 0) return original
    return scaled
        .filter { copy -> copy.width >= targetWidthPx }
        .minByOrNull(ScaledImage::width)
        ?.uri
        ?: original
}

/**
 * The width a card image is chosen for: the device's narrow side, so the feed,
 * the viewer's offline fallback and "Save for offline" pick the same copy in
 * either orientation.
 */
fun feedImageTargetWidthPx(metrics: DisplayMetrics): Int =
    minOf(metrics.widthPixels, metrics.heightPixels)

/**
 * ISSUE315_A_PICTURE_IS_DECODED_TO_THE_SIZE_SHOWN_V1: the copy width for a
 * cropped tile. The copies' heights are not stored, so a 16:9 picture must
 * still fill the tile's height; a tenth under that is not seen.
 */
fun thumbnailTargetWidthPx(tileWidthPx: Int, tileHeightPx: Int): Int =
    (maxOf(tileWidthPx.toFloat(), tileHeightPx * 16f / 9f) * 0.9f).toInt().coerceAtLeast(1)

/** The copy a card shows for this post's single image. */
fun Post.feedImageUri(targetWidthPx: Int): String? =
    feedImageUri(remoteImageUri, scaledImages, targetWidthPx)

/** The copy a gallery tile shows; a GIF keeps its original. */
fun GalleryItem.feedImageUri(targetWidthPx: Int): String? =
    if (format == MediaFormat.IMAGE) feedImageUri(remoteImageUri, scaledImages, targetWidthPx) else remoteImageUri
