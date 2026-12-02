package com.opendelete.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.video.VideoFrameDecoder
import com.opendelete.app.di.AppContainer
import com.opendelete.app.work.Notifications

class OpenDeleteApp : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannel(this)
    }

    /**
     * Um único ImageLoader: cache de memória em 25% do heap, sem cache de disco
     * (conteúdo já é local) e sem fetcher de rede (coil-network não está nas dependências).
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache { null }
            .build()
}
