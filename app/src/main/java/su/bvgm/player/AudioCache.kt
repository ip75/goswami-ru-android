package su.bvgm.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.OkHttpClient
import java.io.File

@UnstableApi
object AudioCache {
    private const val MAX_CACHE_BYTES: Long = 512L * 1024 * 1024 // 512 MB; old chunks evicted automatically

    @Volatile private var cache: SimpleCache? = null
    @Volatile private var cacheDataSourceFactory: CacheDataSource.Factory? = null

    fun dataSourceFactory(context: Context): CacheDataSource.Factory {
        return cacheDataSourceFactory ?: synchronized(this) {
            cacheDataSourceFactory ?: buildFactory(context.applicationContext).also { cacheDataSourceFactory = it }
        }
    }

    private fun buildFactory(appContext: Context): CacheDataSource.Factory {
        val cacheDir = File(appContext.cacheDir, "audio_cache")
        val db = StandaloneDatabaseProvider(appContext)
        val simpleCache = cache ?: SimpleCache(cacheDir, LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES), db).also { cache = it }

        val upstream = DefaultDataSource.Factory(
            appContext,
            OkHttpDataSource.Factory(OkHttpClient())
        )
        return CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}
