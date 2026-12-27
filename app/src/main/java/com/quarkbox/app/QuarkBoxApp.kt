package com.quarkbox.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.EmbyClient
import com.quarkbox.app.data.EmbyMediaRepository
import com.quarkbox.app.data.LibraryScanner
import com.quarkbox.app.data.LocalMediaRepository
import com.quarkbox.app.data.LocalStreamProxy
import com.quarkbox.app.data.MetadataService
import com.quarkbox.app.data.Netdisk115Client
import com.quarkbox.app.data.QuarkClient
import com.quarkbox.app.data.SmbClient
import com.quarkbox.app.data.WebDavClient
import com.quarkbox.app.data.WebDavTlsHelper
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext

class QuarkBoxApp : Application(), ImageLoaderFactory {

    lateinit var store: AppStore
        private set
    lateinit var quarkClient: QuarkClient
        private set
    lateinit var netdisk115Client: Netdisk115Client
        private set
    lateinit var webDavClient: WebDavClient
        private set
    lateinit var smbClient: SmbClient
        private set
    lateinit var embyClient: EmbyClient
        private set
    lateinit var localMediaRepository: LocalMediaRepository
        private set
    lateinit var embyMediaRepository: EmbyMediaRepository
        private set
    lateinit var metadataService: MetadataService
        private set
    lateinit var scanner: LibraryScanner
        private set
    lateinit var imageOkHttpClient: OkHttpClient
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        // 启动时主动把旧版 AndroidKeyStore 密文（TMDB / OMDb / 射手网 / SMB / WebDAV / Emby）
        // 迁移到内部持久化 SharedPreferences，确保后续应用内更新绝不丢 Key
        runCatching { com.quarkbox.app.data.PersistentSecretStore.migrateAllLegacySecrets(this) }
        store = AppStore(this)
        LocalStreamProxy.initCacheDir(cacheDir)
        quarkClient = QuarkClient(store)
        netdisk115Client = Netdisk115Client(store)
        webDavClient = WebDavClient(store)
        smbClient = SmbClient(store)
        embyClient = EmbyClient(store)
        localMediaRepository = LocalMediaRepository(store)
        embyMediaRepository = EmbyMediaRepository(store, embyClient)
        metadataService = MetadataService(store)
        scanner = LibraryScanner(store, quarkClient, netdisk115Client, webDavClient, smbClient, metadataService)
        imageOkHttpClient = buildImageOkHttpClient()
        // H27：按持久化的 appIcon 幂等校正十二个启动入口的启用状态
        // （首次安装默认 ocean；升级安装保留 prefs.json 里已选的值）
        runCatching { com.quarkbox.app.data.AppIconManager.reconcile(this, store.prefs.appIcon) }
    }

    private fun buildImageOkHttpClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                val b = req.newBuilder()
                    .header("User-Agent", QuarkClient.WEB_UA)
                when {
                    url.contains("douban") -> b.header("Referer", "https://movie.douban.com/")
                    url.contains("pipi.cn") || url.contains("meituan") -> b.header("Referer", "https://m.maoyan.com/")
                    url.contains("quark.cn") -> b.header("Referer", "https://pan.quark.cn/")
                }
                // Inject Emby auth headers strictly for configured Emby server origin+basePath.
                embyClient.resolveAuthHeadersForUrl(url)?.let { (token, authHeader) ->
                    b.header("X-Emby-Token", token)
                    b.header("X-Emby-Authorization", authHeader)
                }
                chain.proceed(b.build())
            }
        return builder.build()
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(imageOkHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "poster_cache"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }

    companion object {
        lateinit var instance: QuarkBoxApp
            private set
    }
}
