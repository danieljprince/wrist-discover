package com.wristdiscover.wear.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Ultra-lightweight thumbnail loader optimized for Wear OS (Pixel Watch 3):
 * - RAM LruCache for instant zero-jank scrolling
 * - Disk cache of downsampled JPEGs (capped to keep storage tiny)
 * - In-flight request deduplication
 * - Subsampled decoding via BitmapFactory.Options.inSampleSize (no full-res bitmap spikes!)
 */
class ThumbnailCache private constructor(context: Context) {

    private val cacheDir = File(context.cacheDir, "thumbs").apply { mkdirs() }

    private val memoryCache = object : LruCache<String, ImageBitmap>(5 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            value.width * value.height * 2
    }

    private val inFlight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getCached(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        return memoryCache.get(url)
    }

    suspend fun load(url: String, maxWidthPx: Int = 360): ImageBitmap? {
        if (!url.startsWith("http")) return null
        memoryCache.get(url)?.let { return it }

        return coroutineScope {
            val existing = inFlight[url]
            if (existing != null && existing.isActive) {
                return@coroutineScope existing.await()
            }

            val job = async(Dispatchers.IO) {
                try {
                    val keyFile = fileForUrl(url)
                    val bitmap = if (keyFile.exists() && keyFile.length() > 128L) {
                        decodeSampled(keyFile.readBytes(), maxWidthPx)
                    } else {
                        val bytes = download(url) ?: return@async null
                        val decoded = decodeSampled(bytes, maxWidthPx) ?: return@async null
                        // Persist small compressed JPEG to disk cache for instant relaunches
                        runCatching {
                            FileOutputStream(keyFile).use { out ->
                                decoded.compress(Bitmap.CompressFormat.JPEG, 78, out)
                            }
                            trimDiskCacheIfNeeded()
                        }
                        decoded
                    }

                    val imageBitmap = bitmap?.asImageBitmap()
                    if (imageBitmap != null) {
                        memoryCache.put(url, imageBitmap)
                    }
                    imageBitmap
                } catch (_: Exception) {
                    null
                } finally {
                    inFlight.remove(url)
                }
            }
            inFlight[url] = job
            job.await()
        }
    }

    private fun download(url: String): ByteArray? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val bytes = resp.body?.bytes() ?: return null
            if (bytes.size > 4_000_000 || bytes.size < 256) return null
            bytes
        }
    }.getOrNull()

    private fun decodeSampled(bytes: ByteArray, maxWidthPx: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxWidthPx) {
            sample *= 2
        }

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565 // Half the memory & faster GPU uploads on Wear OS!
        }
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        if (raw.width > maxWidthPx) {
            val scaledH = (raw.height.toFloat() * maxWidthPx / raw.width).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(raw, maxWidthPx, scaledH, true)
            if (scaled !== raw) raw.recycle()
            scaled
        } else {
            raw
        }
    }.getOrNull()

    private fun fileForUrl(url: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(url.toByteArray(Charsets.UTF_8))
            .take(12).joinToString("") { "%02x".format(it) }
        return File(cacheDir, "$hash.jpg")
    }

    private fun trimDiskCacheIfNeeded() {
        val files = cacheDir.listFiles() ?: return
        if (files.size <= 50) return
        files.sortedBy { it.lastModified() }.take(files.size - 35).forEach { it.delete() }
    }

    companion object {
        @Volatile
        private var instance: ThumbnailCache? = null

        fun get(context: Context): ThumbnailCache =
            instance ?: synchronized(this) {
                instance ?: ThumbnailCache(context.applicationContext).also { instance = it }
            }
    }
}
