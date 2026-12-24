package com.crispvanelabs.silldocket.data.media

import android.content.Context
import coil.ImageLoader
import coil.memory.MemoryCache

object SillDocketImageLoader {
    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        return instance ?: synchronized(this) {
            instance ?: ImageLoader.Builder(context.applicationContext)
                .memoryCache {
                    // Cap bitmap memory cache at 15% of app heap for Google Play P90 memory compliance
                    MemoryCache.Builder(context.applicationContext)
                        .maxSizePercent(0.15)
                        .build()
                }
                .crossfade(false)
                .respectCacheHeaders(true)
                .build()
                .also { instance = it }
        }
    }
}
