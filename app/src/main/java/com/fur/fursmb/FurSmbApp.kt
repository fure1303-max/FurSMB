package com.fur.fursmb

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.fur.fursmb.core.worker.AutoBackupScheduler
import com.fur.fursmb.data.local.PreferenceManager

class FurSmbApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()

        // Initialize consolidated micro-thumbnail cache and SmbStreamProxy
        com.fur.fursmb.core.thumbnail.MicroThumbnailCache.getInstance().init(this)
        com.fur.fursmb.core.smb.SmbStreamProxy.getInstance().initCache(this)

        // Apply background auto-backup schedule if previously enabled
        val prefManager = PreferenceManager.getInstance(this)
        val autoConfig = prefManager.getAutoBackupConfig()
        if (autoConfig.isEnabled) {
            AutoBackupScheduler.updateSchedule(this, autoConfig)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            // Eliminate redundant Coil double disk caching; single consolidated LRU cache
            // is strictly enforced in MicroThumbnailCache (<= 120MB cap).
            .diskCache(null)
            .crossfade(true)
            .build()
    }
}
