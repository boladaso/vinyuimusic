package com.azeitao.vinyuimusic.di

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition

/**
 * Palette extraction from cover URLs.
 *
 * Crash-safety rules (learned the hard way — SIGABRT
 * "cannot access an invalid/free'd bitmap here!" in
 * Palette$Builder.getPixelsFromBitmap on an AsyncTask):
 *
 * 1. The [resource] bitmap is owned by GLIDE. When the target is cleared
 *    (screen left, request cancelled) Glide may recycle it — any ASYNC work
 *    still holding it crashes in libhwui.
 * 2. [Palette.generate] with a listener is ASYNCHRONOUS (internal AsyncTask);
 *    recycling the bitmap in a `finally` right after scheduling it was a
 *    guaranteed use-after-free. Only the parameterless [Palette.generate]
 *    (which returns the Palette synchronously on the calling thread) is safe
 *    to follow with a recycle.
 *
 * So: always build OUR OWN small copy, generate synchronously (a 64x64
 * bitmap takes microseconds), then recycle only our copy. Glide's bitmap is
 * never touched.
 */
class Palette {

    /**
     * Extracts the dominant color from [imageUrl] and delivers it via [onColorExtracted]
     * (called on the main thread).
     */
    fun extractFirstColorFromImageUrl(context: Context, imageUrl: String, onColorExtracted: (Color) -> Unit) {
        Glide.with(context)
            .asBitmap()
            .load(imageUrl)
            .into(object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    val swatch = runCatching {
                        ownCopy(resource)?.let { copy ->
                            try {
                                Palette.from(copy).generate()?.darkVibrantSwatch
                            } finally {
                                recycleOwn(copy, resource)
                            }
                        }
                    }.getOrNull()
                    swatch?.rgb?.let {
                        // Convert RGB color integer to ARGB color integer with full opacity
                        onColorExtracted(Color(it or (0xFF shl 24)))
                    }
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    // Glide owns `resource`; nothing to release here.
                }
            })
    }

    /**
     * Extracts the cover's identity color and delivers it via [onColorExtracted]
     * (called on the main thread).
     *
     * Swatch priority is vibrant-first: the muted swatch is a desaturated mauve/grey
     * that made the player background clash with a vivid cover (the UI showed a
     * grey-mauve band over a red artwork). darkVibrant keeps the artwork's own
     * hue; vibrant/muted remain as fallbacks for covers that lack one.
     */
    fun extractSecondColorFromCoverUrl(context: Context, imageUrl: String, onColorExtracted: (Color) -> Unit) {
        Glide.with(context)
            .asBitmap()
            .load(imageUrl)
            .into(object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    val swatch = runCatching {
                        ownCopy(resource)?.let { copy ->
                            try {
                                val palette = Palette.from(copy).generate()
                                palette?.darkVibrantSwatch
                                    ?: palette?.vibrantSwatch
                                    ?: palette?.mutedSwatch
                            } finally {
                                recycleOwn(copy, resource)
                            }
                        }
                    }.getOrNull()
                    swatch?.rgb?.let {
                        // Convert RGB color integer to ARGB color integer with full opacity
                        onColorExtracted(Color(it or (0xFF shl 24)))
                    }
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    // Glide owns `resource`; nothing to release here.
                }
            })
    }

    /** Small private copy so our lifetime never depends on Glide's recycling. */
    private fun ownCopy(resource: Bitmap): Bitmap? = runCatching {
        Bitmap.createScaledBitmap(resource, 64, 64, true)
    }.getOrNull()

    /** Recycles only a bitmap we created ourselves (never Glide's). */
    private fun recycleOwn(bitmap: Bitmap, glideBitmap: Bitmap) {
        if (bitmap !== glideBitmap) runCatching { bitmap.recycle() }
    }
}