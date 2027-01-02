package io.github.aedev.flow.di

import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.util.DebugLogger
import coil3.video.VideoFrameDecoder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.data.localmedia.MediaRetrieverDecoderFactory
import io.github.aedev.flow.data.localmedia.MediaStoreThumbnailFetcher
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.player.cache.PlayerCacheManager
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import javax.inject.Singleton

/** The image cache folder under the app's cache directory. */
const val IMAGE_CACHE_DIR = "image_cache"

private const val AUTOMATIC_DISK_SHARE = 0.05
private const val AUTOMATIC_DISK_MIN_BYTES = 32L * 1024L * 1024L
private const val AUTOMATIC_DISK_MAX_BYTES = 512L * 1024L * 1024L
private const val IMAGE_CROSSFADE_MS = 100
private const val IMAGE_MAX_REQUESTS = 32
private const val IMAGE_MAX_REQUESTS_PER_HOST = 12

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideYouTube(): YouTube = YouTube

    /** Delegates to the legacy singleton so injected consumers share the one engine the app already runs. */
    @Provides
    @Singleton
    fun provideFlowNeuroEngine(
        @ApplicationContext context: Context,
    ): FlowNeuroEngine = FlowNeuroEngine.getInstance(context)

    @Provides
    @Singleton
    fun provideImageLoader(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
    ): ImageLoader {
        // Thumbnails mostly come from one host (i.ytimg.com), so the shared client's
        // per-host cap of 5 serialized list artwork behind each other. Images get their
        // own dispatcher with a higher per-host cap; newBuilder shares the connection
        // pool, HTTP cache, proxy selector/authenticator and timeouts with the app client,
        // so proxy switches still apply live and no second pool is created.
        val imageClient =
            okHttpClient.newBuilder()
                .dispatcher(
                    Dispatcher().apply {
                        maxRequests = IMAGE_MAX_REQUESTS
                        maxRequestsPerHost = IMAGE_MAX_REQUESTS_PER_HOST
                    },
                ).build()
        return ImageLoader
            .Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { imageClient }))
                add(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AnimatedImageDecoder.Factory() else GifDecoder.Factory())
                add(MediaRetrieverDecoderFactory(VideoFrameDecoder.Factory()))
                add(MediaStoreThumbnailFetcher.Factory(context))
            }.memoryCache {
                // 20% of heap (was 10%): list scrolling on low-RAM devices re-decoded
                // thumbnails that had just been evicted. Still below Coil's 25% default.
                MemoryCache
                    .Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }.diskCache {
                // Coil builds this lazily on its first disk access, off the main thread, so the size
                // setting is read there rather than on the cold-start path.
                val limit = PlayerCacheManager.configuredLimits(context).artworkBytes
                DiskCache
                    .Builder()
                    .directory(context.cacheDir.resolve(IMAGE_CACHE_DIR).toOkioPath())
                    .apply {
                        if (limit != null) {
                            maxSizeBytes(limit)
                        } else {
                            // 5% of storage (was 2%), capped so big-storage phones do not
                            // grow an unbounded artwork cache.
                            val automatic =
                                (context.cacheDir.totalSpace * AUTOMATIC_DISK_SHARE).toLong()
                                    .coerceIn(AUTOMATIC_DISK_MIN_BYTES, AUTOMATIC_DISK_MAX_BYTES)
                            maxSizeBytes(automatic)
                        }
                    }.build()
            }.crossfade(IMAGE_CROSSFADE_MS)
            .apply { if (BuildConfig.DEBUG) logger(DebugLogger()) }
            .build()
    }
}
