package com.quarkbox.app

import android.content.Context
import android.content.ContextWrapper
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MediaMeta
import com.quarkbox.app.data.MetadataService
import com.quarkbox.app.data.TmdbKeyStore
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

class TmdbKeyGuardTest {

    private class FakeDirContext(private val rootDir: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = rootDir
    }

    private fun createTempStore(): AppStore {
        val dir = Files.createTempDirectory("quarkbox_tmdb_test_").toFile()
        dir.deleteOnExit()
        return AppStore(FakeDirContext(dir))
    }

    private fun createRecordingClient(
        recordedUrls: MutableList<String>,
        handler: (String) -> Pair<Int, String>
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain ->
            val url = chain.request().url.toString()
            recordedUrls.add(url)
            val (code, body) = handler(url)
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else "ERR")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        })
        .build()

    @Test
    fun tmdbKeyStore_formatValidation() {
        assertFalse(TmdbKeyStore.isValidFormat(""))
        assertFalse(TmdbKeyStore.isValidFormat("short123"))
        assertFalse(TmdbKeyStore.isValidFormat("synthetic key with spaces 123456"))
        assertTrue(TmdbKeyStore.isValidFormat("synthetic_test_tmdb_key_00000000"))
    }

    @Test
    fun withoutTmdbKey_skipsAllTmdbCallsAndPreservesDoubanFallback() = runBlocking {
        val store = createTempStore()
        val calls = CopyOnWriteArrayList<String>()
        val client = createRecordingClient(calls) { 200 to "{}" }

        val service = MetadataService(
            store = store,
            tmdbApiKeyProvider = { null },
            omdbApiKeyProvider = { null },
            tmdbApiBase = "https://mock.tmdb.local/3",
            tmdbImgBase = "https://mock.tmdb.local/t/p",
            httpClient = client
        )

        assertFalse(service.hasTmdbApiKey())

        val doubanMeta = MediaMeta(
            doubanId = "1292052",
            title = "肖申克的救赎",
            originalTitle = "The Shawshank Redemption",
            year = 1994,
            rating = 9.7,
            intro = "豆瓣简介保留",
            directors = listOf("弗兰克·德拉邦特"),
            actors = listOf("蒂姆·罗宾斯"),
            source = "douban"
        )
        val item = MediaItem(
            id = "m1",
            key = "m1",
            title = "肖申克的救赎",
            rawTitle = "肖申克的救赎",
            altTitle = "The Shawshank Redemption",
            year = 1994,
            kind = "movie",
            provider = "quark",
            meta = doubanMeta
        )

        // 无 Key 时所有 TMDB 路径均静默返回且不触发任何 TMDB 网络请求
        assertNull(service.enrichWithTmdb(item, doubanMeta))
        val applied = service.enrichAppliedWithTmdb(item, skipRuntimeCheck = true)
        assertEquals("douban", applied.meta?.source)
        assertEquals("豆瓣简介保留", applied.meta?.intro)
        assertEquals(9.7, applied.meta?.rating ?: 0.0, 0.001)
        assertEquals(0, service.ensureTmdbId(item))
        assertTrue(service.fetchTmdbPosterCandidates(278, false).isEmpty())
        assertTrue(service.fetchCast(item.copy(meta = doubanMeta.copy(tmdbId = 278))).isEmpty())
        assertTrue(service.fetchSimilarInLibrary(item.copy(meta = doubanMeta.copy(tmdbId = 278))).isEmpty())
        assertTrue(
            service.fetchSeasonEpisodes(
                item.copy(kind = "tv", meta = doubanMeta.copy(isTv = true, tmdbId = 1396)),
                season = 1
            ).isEmpty()
        )
        assertTrue("Expected zero TMDB HTTP calls when key is blank, got: $calls", calls.isEmpty())
    }

    @Test
    fun withTmdbKey_invokesTmdbEndpointsAndMergesMetadata() = runBlocking {
        val store = createTempStore()
        val calls = CopyOnWriteArrayList<String>()
        val fakeKey = "synthetic_test_tmdb_key_00000000"
        val client = createRecordingClient(calls) { url ->
            when {
                url.contains("/search/movie") -> 200 to """
                    {
                      "results": [
                        {
                          "id": 278,
                          "title": "肖申克的救赎",
                          "release_date": "1994-09-23",
                          "vote_average": 8.7,
                          "vote_count": 26000,
                          "poster_path": "",
                          "backdrop_path": ""
                        }
                      ]
                    }
                """.trimIndent()
                url.contains("/movie/278?") -> 200 to """
                    {
                      "id": 278,
                      "overview": "TMDB 补充简介",
                      "runtime": 142,
                      "external_ids": { "imdb_id": "tt0111161" },
                      "images": { "posters": [], "backdrops": [], "logos": [] }
                    }
                """.trimIndent()
                else -> 404 to "{}"
            }
        }

        val service = MetadataService(
            store = store,
            tmdbApiKeyProvider = { fakeKey },
            omdbApiKeyProvider = { null },
            tmdbApiBase = "https://mock.tmdb.local/3",
            tmdbImgBase = "https://mock.tmdb.local/t/p",
            httpClient = client
        )

        assertTrue(service.hasTmdbApiKey())

        val doubanMeta = MediaMeta(
            doubanId = "1292052",
            title = "肖申克的救赎",
            originalTitle = "The Shawshank Redemption",
            year = 1994,
            rating = 9.7,
            intro = "",
            directors = listOf("弗兰克·德拉邦特"),
            source = "douban"
        )
        val item = MediaItem(
            id = "m1",
            key = "m1",
            title = "肖申克的救赎",
            rawTitle = "肖申克的救赎",
            altTitle = "The Shawshank Redemption",
            year = 1994,
            kind = "movie",
            provider = "quark",
            meta = doubanMeta
        )

        val enriched = service.enrichAppliedWithTmdb(item, skipRuntimeCheck = true)
        assertNotNull(enriched.meta)
        assertEquals("tmdb", enriched.meta?.source)
        assertEquals(278, enriched.meta?.tmdbId)
        assertEquals("tt0111161", enriched.meta?.imdbId)
        assertEquals(8.7, enriched.meta?.rating ?: 0.0, 0.001)
        assertEquals("TMDB 补充简介", enriched.meta?.intro)
        // 保留豆瓣已有导演与 doubanId
        assertEquals("1292052", enriched.meta?.doubanId)
        assertEquals(listOf("弗兰克·德拉邦特"), enriched.meta?.directors)

        assertTrue("Expected TMDB search call with configured key, got: $calls", calls.any { it.contains("/search/movie") && it.contains("api_key=$fakeKey") })
        assertTrue("Expected TMDB bundle call with configured key, got: $calls", calls.any { it.contains("/movie/278?") && it.contains("api_key=$fakeKey") })
    }
}
