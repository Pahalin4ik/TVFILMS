package com.pavlo.tvfilms.core.ui

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache

object CoilSetup {
    fun createTvImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            // Обмежуємо пам'ять під кеш (макс. 15% RAM для бюджетних ТБ-боксів)
            .memoryCache {
                MemoryCache.Builder(context)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024) // 100 MB дискового кешу
                    .build()
            }
            .respectCacheHeaders(false) // Примусово кешуємо обкладинки
            .crossfade(true)
            .build()
    }
}
