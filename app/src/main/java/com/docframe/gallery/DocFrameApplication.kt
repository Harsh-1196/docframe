package com.docframe.gallery

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.docframe.gallery.data.image.SafPhotoThumbnailKeyer
import com.docframe.gallery.data.image.SafThumbnailFetcher
import com.docframe.gallery.data.repository.PhotoRepository
import com.docframe.gallery.di.AppContainer
import okio.Path.Companion.toOkioPath

class DocFrameApplication : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notificationHelper.ensureChannels()
    }

    override fun newImageLoader(context: Context): ImageLoader {
        val cacheDir = context.cacheDir.resolve(PhotoRepository.THUMB_CACHE_DIR_NAME)
        return ImageLoader.Builder(context)
            // Instantaneous appearance with zero alpha-blend overdraw while scrolling
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, percent = 0.30)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.toOkioPath())
                    .maxSizeBytes(300L * 1024L * 1024L) // 300 MB persistent thumbnail cache
                    .build()
            }
            .components {
                add(SafPhotoThumbnailKeyer())
                add(SafThumbnailFetcher.Factory(context))
            }
            .build()
    }
}
