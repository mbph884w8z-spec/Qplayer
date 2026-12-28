package com.quarkbox.app

import android.content.Context
import android.content.ContextWrapper
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.BangumiPosterClient
import com.quarkbox.app.data.ItunesPosterClient
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MediaMeta
import com.quarkbox.app.data.MetadataService
import com.quarkbox.app.data.PosterCandidateAsset
import com.quarkbox.app.data.PosterContentKind
import com.quarkbox.app.data.PosterSlot
import com.quarkbox.app.data.PosterSourceRouter
import com.quarkbox.app.data.TvmazePosterClient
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class FiveSourcePosterScrapingTest {

    private class FakeDirContext(private val rootDir: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = rootDir
    }

    private fun createTempStore(): AppStore {
        val dir = Files.createTempDirectory("quarkbox_five_src_test_").toFile()
        dir.deleteOnExit()
        return AppStore(FakeDirContext(dir))
    }

    private val fakeJpegBytes = ByteArray(2500) { idx -> ((idx * 13 + 7) and 0xFF).toByte() }

    private fun mockHttpClient(
        recordedUrls: MutableList<String>,
        handler: (String) -> Pair<Int, Any>
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain ->
            val url = chain.request().url.toString()
            recordedUrls.add(url)
            val (code, body) = handler(url)
            val responseBody = when (body) {
                is ByteArray -> body.toResponseBody("image/jpeg".toMediaType())
                else -> body.toString().toResponseBody("application/json".toMediaType())
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else "ERR")
                .body(responseBody)
                .build()
        })
        .build()

    /* ==================== 1. Pure Priority Matrix for All 4 Content Classes ==================== */

    @Test
    fun priorityMatrix_anime_bangumiThenTmdbThenDoubanThenItunes() {
        val kind = PosterSourceRouter.classifyContent(
            category = "anime",
            isTv = true,
            genres = listOf("动画", "奇幻"),
            countries = listOf("日本"),
            title = "葬送的芙莉莲"
        )
        assertEquals(PosterContentKind.ANIME, kind)

        // With TMDB key: Bangumi -> TMDB(ZH/EN) -> Douban -> iTunes
        assertEquals(
            listOf(
                PosterSlot.BANGUMI,
                PosterSlot.TMDB_ZH,
                PosterSlot.TMDB_EN,
                PosterSlot.DOUBAN,
                PosterSlot.ITUNES_PORTRAIT,
                PosterSlot.ITUNES_SQUARE_FALLBACK
            ),
            PosterSourceRouter.priorityOrder(kind, hasTmdbKey = true, isTv = true)
        )
        // Without TMDB key: Bangumi -> Douban -> iTunes
        assertEquals(
            listOf(
                PosterSlot.BANGUMI,
                PosterSlot.DOUBAN,
                PosterSlot.ITUNES_PORTRAIT,
                PosterSlot.ITUNES_SQUARE_FALLBACK
            ),
            PosterSourceRouter.priorityOrder(kind, hasTmdbKey = false, isTv = true)
        )
    }

    @Test
    fun priorityMatrix_westernMovie_tmdbZhThenItunesThenTmdbEnThenDouban() {
        val kind = PosterSourceRouter.classifyContent(
            category = "movie",
            isTv = false,
            genres = listOf("科幻", "冒险"),
            countries = listOf("美国"),
            title = "沙丘2",
            originalTitle = "Dune: Part Two"
        )
        assertEquals(PosterContentKind.WESTERN_MOVIE, kind)

        assertEquals(
            listOf(
                PosterSlot.TMDB_ZH,
                PosterSlot.ITUNES_ANY,
                PosterSlot.TMDB_EN,
                PosterSlot.DOUBAN
            ),
            PosterSourceRouter.priorityOrder(kind, hasTmdbKey = true, isTv = false)
        )
        assertEquals(
            listOf(PosterSlot.ITUNES_ANY, PosterSlot.DOUBAN),
            PosterSourceRouter.priorityOrder(kind, hasTmdbKey = false, isTv = false)
        )
    }

    @Test
    fun priorityMatrix_westernTv_tmdbZhThenItunesPortraitThenTvmazeThenTmdbEnThenDouban_squareOnlyLastResort() {
        val kind = PosterSourceRouter.classifyContent(
            category = "tv",
            isTv = true,
            genres = listOf("剧情", "犯罪"),
            countries = listOf("美国"),
            title = "绝命毒师",
            originalTitle = "Breaking Bad"
        )
        assertEquals(PosterContentKind.WESTERN_TV, kind)

        assertEquals(
            listOf(
                PosterSlot.TMDB_ZH,
                PosterSlot.ITUNES_PORTRAIT,
                PosterSlot.TVMAZE,
                PosterSlot.TMDB_EN,
                PosterSlot.DOUBAN,
                PosterSlot.ITUNES_SQUARE_FALLBACK
            ),
            PosterSourceRouter.priorityOrder(kind, hasTmdbKey = true, isTv = true)
        )

        // When iTunes returns 1:1 square and TVmaze has portrait -> MUST pick TVmaze, not iTunes square
        val pickTvmaze = PosterSourceRouter.selectBestPoster(
            kind = kind,
            hasTmdbKey = true,
            isTv = true,
            available = mapOf(
                PosterSlot.ITUNES_PORTRAIT to PosterCandidateAsset(PosterSlot.ITUNES_PORTRAIT, "https://itunes/sq.jpg", isSquare = true),
                PosterSlot.TVMAZE to PosterCandidateAsset(PosterSlot.TVMAZE, "https://tvmaze/poster.jpg", isSquare = false),
                PosterSlot.ITUNES_SQUARE_FALLBACK to PosterCandidateAsset(PosterSlot.ITUNES_SQUARE_FALLBACK, "https://itunes/sq.jpg", isSquare = true)
            )
        )
        assertEquals(PosterSlot.TVMAZE, pickTvmaze?.slot)

        // Only when ALL other sources have NO image does iTunes 1:1 square win as fallback
        val pickSquareFallback = PosterSourceRouter.selectBestPoster(
            kind = kind,
            hasTmdbKey = true,
            isTv = true,
            available = mapOf(
                PosterSlot.ITUNES_PORTRAIT to PosterCandidateAsset(PosterSlot.ITUNES_PORTRAIT, "https://itunes/sq.jpg", isSquare = true),
                PosterSlot.ITUNES_SQUARE_FALLBACK to PosterCandidateAsset(PosterSlot.ITUNES_SQUARE_FALLBACK, "https://itunes/sq.jpg", isSquare = true)
            )
        )
        assertEquals(PosterSlot.ITUNES_SQUARE_FALLBACK, pickSquareFallback?.slot)
    }

    @Test
    fun priorityMatrix_cjkRegression_legacyDoubanTmdbRelativeOrderUnchanged_itunesOnlyFillsGaps() {
        val cnKind = PosterSourceRouter.classifyContent(
            category = "movie",
            isTv = false,
            genres = listOf("剧情"),
            countries = listOf("中国大陆"),
            title = "流浪地球2"
        )
        val krKind = PosterSourceRouter.classifyContent(
            category = "tv",
            isTv = true,
            genres = listOf("悬疑"),
            countries = listOf("韩国"),
            title = "信号"
        )
        assertEquals(PosterContentKind.CJK_OR_OTHER, cnKind)
        assertEquals(PosterContentKind.CJK_OR_OTHER, krKind)

        // Legacy relative order with TMDB key: TMDB (ZH -> EN) overrides Douban; iTunes only fills gaps
        assertEquals(
            listOf(PosterSlot.TMDB_ZH, PosterSlot.TMDB_EN, PosterSlot.DOUBAN, PosterSlot.ITUNES_ANY),
            PosterSourceRouter.priorityOrder(cnKind, hasTmdbKey = true, isTv = false)
        )
        // Legacy relative order without TMDB key: Douban first; iTunes only fills gaps
        assertEquals(
            listOf(PosterSlot.DOUBAN, PosterSlot.ITUNES_ANY),
            PosterSourceRouter.priorityOrder(cnKind, hasTmdbKey = false, isTv = false)
        )
    }

    /* ==================== 2. End-to-End Service Tests for All 4 Classes + Regressions ==================== */

    @Test
    fun e2e_animePrefersBangumiOverTmdbAndDouban_andCachesResult() = runBlocking {
        val store = createTempStore()
        val calls = CopyOnWriteArrayList<String>()
        val client = mockHttpClient(calls) { url ->
            when {
                url.contains("mock.bgm.local/search/subject/") -> 200 to """
                    {
                      "list": [
                        {
                          "id": 400602,
                          "name": "葬送のフリーレン",
                          "name_cn": "葬送的芙莉莲",
                          "air_date": "2023-09-29",
                          "images": { "large": "https://mock.img.local/bgm_400602.jpg" }
                        }
                      ]
                    }
                """.trimIndent()
                url.contains("mock.img.local/") -> 200 to fakeJpegBytes
                else -> 404 to "{}"
            }
        }
        val service = MetadataService(
            store = store,
            tmdbApiKeyProvider = { "synthetic_test_tmdb_key_00000000" },
            omdbApiKeyProvider = { null },
            tmdbApiBase = "https://mock.tmdb.local/3",
            tmdbImgBase = "https://mock.img.local/t/p",
            httpClient = client,
            itunesApiBase = "https://mock.itunes.local",
            bangumiApiBase = "https://mock.bgm.local",
            tvmazeApiBase = "https://mock.tvmaze.local",
            freeApiMinIntervalMs = 0L
        )
        val item = MediaItem(
            id = "anime1",
            key = "anime1",
            title = "葬送的芙莉莲",
            rawTitle = "葬送的芙莉莲",
            year = 2023,
            kind = "tv",
            category = "anime",
            provider = "quark",
            meta = MediaMeta(
                doubanId = "36087474",
                tmdbId = 209867,
                isTv = true,
                title = "葬送的芙莉莲",
                genres = listOf("动画", "奇幻"),
                countries = listOf("日本"),
                source = "douban"
            )
        )

        val updated = service.enrichPosterWithFiveSources(item)
        assertTrue("Expected Bangumi poster cached with v5 bgm prefix, got: ${updated.coverLocal}",
            File(updated.coverLocal).name.startsWith("poster_v5_bgm_400602"))
        // Should not even hit TMDB once Bangumi succeeded
        assertTrue(calls.none { it.contains("mock.tmdb.local") })

        // Re-running uses existing local cache (zero new HTTP calls)
        val beforeCount = calls.size
        val cachedAgain = service.enrichPosterWithFiveSources(updated)
        assertEquals(beforeCount, calls.size)
        assertEquals(updated.coverLocal, cachedAgain.coverLocal)
    }

    @Test
    fun e2e_westernMovie_noTmdbZh_picksItunesOverTmdbEnAndDouban() = runBlocking {
        val store = createTempStore()
        val calls = CopyOnWriteArrayList<String>()
        val client = mockHttpClient(calls) { url ->
            when {
                url.contains("mock.tmdb.local/3/movie/693134?") -> 200 to """
                    {
                      "id": 693134,
                      "images": {
                        "posters": [
                          { "file_path": "/en_only.jpg", "iso_639_1": "en", "iso_3166_1": "US", "aspect_ratio": 0.667, "width": 1000, "vote_average": 8.0, "vote_count": 50 }
                        ]
                      }
                    }
                """.trimIndent()
                url.contains("mock.itunes.local/search") && url.contains("country=us") -> 200 to """
                    {
                      "results": [
                        {
                          "trackId": 1732550123,
                          "trackName": "Dune: Part Two",
                          "releaseDate": "2024-03-01T08:00:00Z",
                          "artworkUrl100": "https://mock.img.local/itunes/dune/100x100bb.jpg"
                        }
                      ]
                    }
                """.trimIndent()
                url.contains("mock.img.local/") -> 200 to fakeJpegBytes
                else -> 404 to "{}"
            }
        }
        val service = MetadataService(
            store = store,
            tmdbApiKeyProvider = { "synthetic_test_tmdb_key_00000000" },
            omdbApiKeyProvider = { null },
            tmdbApiBase = "https://mock.tmdb.local/3",
            tmdbImgBase = "https://mock.img.local/t/p",
            httpClient = client,
            itunesApiBase = "https://mock.itunes.local",
            bangumiApiBase = "https://mock.bgm.local",
            tvmazeApiBase = "https://mock.tvmaze.local",
            freeApiMinIntervalMs = 0L
        )
        val item = MediaItem(
            id = "wm1",
            key = "wm1",
            title = "沙丘2",
            rawTitle = "沙丘2",
            altTitle = "Dune: Part Two",
            year = 2024,
            kind = "movie",
            category = "movie",
            provider = "quark",
            meta = MediaMeta(
                doubanId = "35490167",
                tmdbId = 693134,
                title = "沙丘2",
                originalTitle = "Dune: Part Two",
                countries = listOf("美国"),
                genres = listOf("科幻"),
                coverUrl = "https://mock.img.local/douban_dune.jpg",
                source = "tmdb"
            )
        )

        val updated = service.enrichPosterWithFiveSources(item)
        assertTrue("Expected iTunes poster to beat TMDB EN when TMDB ZH is absent, got: ${updated.coverLocal}",
            File(updated.coverLocal).name.startsWith("poster_v5_itunes_1732550123"))
        assertTrue(updated.coverRemote.contains("600x900bb.jpg"))
    }

    @Test
    fun e2e_westernTv_skipsItunesSquareAndPicksTvmaze() = runBlocking {
        val store = createTempStore()
        val calls = CopyOnWriteArrayList<String>()
        val client = mockHttpClient(calls) { url ->
            when {
                url.contains("mock.itunes.local/search") -> 200 to """
                    {
                      "results": [
                        {
                          "collectionId": 999111,
                          "collectionName": "Breaking Bad",
                          "releaseDate": "2008-01-20T08:00:00Z",
                          "artworkUrl100": "https://mock.img.local/itunes/bb/100x100bb.jpg"
                        }
                      ]
                    }
                """.trimIndent()
                url.contains("mock.tvmaze.local/search/shows") -> 200 to """
                    [
                      {
                        "show": {
                          "id": 169,
                          "name": "Breaking Bad",
                          "premiered": "2008-01-20",
                          "image": { "original": "https://mock.img.local/tvmaze_169.jpg" }
                        }
                      }
                    ]
                """.trimIndent()
                url.contains("mock.img.local/") -> 200 to fakeJpegBytes
                else -> 404 to "{}"
            }
        }
        val service = MetadataService(
            store = store,
            tmdbApiKeyProvider = { null },
            omdbApiKeyProvider = { null },
            tmdbApiBase = "https://mock.tmdb.local/3",
            tmdbImgBase = "https://mock.img.local/t/p",
            httpClient = client,
            itunesApiBase = "https://mock.itunes.local",
            bangumiApiBase = "https://mock.bgm.local",
            tvmazeApiBase = "https://mock.tvmaze.local",
            freeApiMinIntervalMs = 0L
        )
        val item = MediaItem(
            id = "wtv1",
            key = "wtv1",
            title = "绝命毒师",
            rawTitle = "绝命毒师",
            altTitle = "Breaking Bad",
            year = 2008,
            kind = "tv",
            category = "tv",
            provider = "quark",
            meta = MediaMeta(
                doubanId = "2373195",
                isTv = true,
                title = "绝命毒师",
                originalTitle = "Breaking Bad",
                countries = listOf("美国"),
                genres = listOf("剧情"),
                source = "douban"
            )
        )

        val updated = service.enrichPosterWithFiveSources(item)
        assertTrue("Expected TVmaze portrait poster instead of iTunes 1:1 square, got: ${updated.coverLocal}",
            File(updated.coverLocal).name.startsWith("poster_v5_tvmaze_169"))
    }

    @Test
    fun e2e_cjkLegacyRegression_keepsDoubanWhenPresentWithoutTmdbKey_andUsesItunesOnlyWhenMissing() = runBlocking {
        val store = createTempStore()
        val calls = CopyOnWriteArrayList<String>()
        val client = mockHttpClient(calls) { url ->
            when {
                url.contains("mock.itunes.local/search") && url.contains("country=hk") -> 200 to """
                    {
                      "results": [
                        {
                          "trackId": 555001,
                          "trackName": "流浪地球2",
                          "releaseDate": "2023-01-22T08:00:00Z",
                          "artworkUrl100": "https://mock.img.local/itunes/wandering/100x100bb.jpg"
                        }
                      ]
                    }
                """.trimIndent()
                url.contains("mock.itunes.local/search") -> 200 to """{ "results": [] }"""
                url.contains("mock.img.local/") -> 200 to fakeJpegBytes
                else -> 404 to "{}"
            }
        }
        val service = MetadataService(
            store = store,
            tmdbApiKeyProvider = { null },
            omdbApiKeyProvider = { null },
            httpClient = client,
            itunesApiBase = "https://mock.itunes.local",
            bangumiApiBase = "https://mock.bgm.local",
            tvmazeApiBase = "https://mock.tvmaze.local",
            freeApiMinIntervalMs = 0L
        )

        // Case A: CJK movie already has valid local Douban poster -> keeps Douban without calling iTunes
        val doubanCover = File(store.coverDir, "douban_35267208.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(fakeJpegBytes)
        }
        val withDouban = MediaItem(
            id = "cn1",
            key = "cn1",
            title = "流浪地球2",
            rawTitle = "流浪地球2",
            year = 2023,
            kind = "movie",
            provider = "quark",
            coverLocal = doubanCover.absolutePath,
            meta = MediaMeta(
                doubanId = "35267208",
                title = "流浪地球2",
                countries = listOf("中国大陆"),
                coverLocal = doubanCover.absolutePath,
                coverUrl = "https://mock.img.local/douban_wandering.jpg",
                source = "douban"
            )
        )
        val kept = service.enrichPosterWithFiveSources(withDouban)
        assertEquals(doubanCover.absolutePath, kept.coverLocal)
        assertTrue("Douban cover exists -> must not call iTunes", calls.isEmpty())

        // Case B: CJK movie missing Douban cover -> fills gap via iTunes with country retry (cn -> hk)
        val missingCover = withDouban.copy(
            id = "cn2",
            coverLocal = "",
            meta = withDouban.meta!!.copy(coverLocal = "", coverUrl = "")
        )
        val filled = service.enrichPosterWithFiveSources(missingCover)
        assertTrue("Missing cover should be filled by iTunes after country fallback cn->hk, got: ${filled.coverLocal}",
            File(filled.coverLocal).name.startsWith("poster_v5_itunes_555001"))
        assertTrue(calls.any { it.contains("country=cn") })
        assertTrue(calls.any { it.contains("country=hk") })
    }

    @Test
    fun itunesFallbackEntryCreation_andManualLockedNeverOverwritten() = runBlocking {
        val store = createTempStore()
        val calls = CopyOnWriteArrayList<String>()
        val client = mockHttpClient(calls) { url ->
            when {
                url.contains("mock.itunes.local/search") && url.contains("country=gb") -> 200 to """
                    {
                      "results": [
                        {
                          "trackId": 888999,
                          "trackName": "Rare Indie Film",
                          "releaseDate": "2022-05-10T08:00:00Z",
                          "primaryGenreName": "Drama",
                          "longDescription": "Fallback overview from iTunes.",
                          "artworkUrl100": "https://mock.img.local/itunes/indie/100x100bb.jpg"
                        }
                      ]
                    }
                """.trimIndent()
                url.contains("mock.itunes.local/search") -> 200 to """{ "results": [] }"""
                url.contains("mock.img.local/") -> 200 to fakeJpegBytes
                else -> 404 to "{}"
            }
        }
        val service = MetadataService(
            store = store,
            tmdbApiKeyProvider = { null },
            omdbApiKeyProvider = { null },
            httpClient = client,
            itunesApiBase = "https://mock.itunes.local",
            bangumiApiBase = "https://mock.bgm.local",
            tvmazeApiBase = "https://mock.tvmaze.local",
            freeApiMinIntervalMs = 0L
        )
        val unmatched = MediaItem(
            id = "indie1",
            key = "indie1",
            title = "Rare Indie Film",
            rawTitle = "Rare Indie Film",
            year = 2022,
            kind = "movie",
            provider = "quark"
        )
        val created = service.fallbackMatchViaItunes(unmatched)
        assertNotNull(created)
        assertEquals("itunes", created!!.meta?.source)
        assertEquals("Rare Indie Film", created.title)
        assertTrue(File(created.coverLocal).exists())

        // manualLocked MUST NEVER be overwritten
        val lockedCover = File(store.coverDir, "manual_custom.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(fakeJpegBytes)
        }
        val lockedItem = created.copy(
            coverLocal = lockedCover.absolutePath,
            manualLocked = true,
            meta = created.meta!!.copy(coverLocal = lockedCover.absolutePath)
        )
        val beforeCalls = calls.size
        val afterLocked = service.enrichPosterWithFiveSources(lockedItem)
        assertEquals(lockedCover.absolutePath, afterLocked.coverLocal)
        assertEquals(beforeCalls, calls.size)
    }

    @Test
    fun bangumiAndTvmaze_respectBoundedRetriesAndFailSilentlyOn429Or500() = runBlocking {
        val bgmAttempts = AtomicInteger(0)
        val tvmAttempts = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                val code = when {
                    url.contains("mock.bgm.local") -> {
                        bgmAttempts.incrementAndGet()
                        429
                    }
                    else -> {
                        tvmAttempts.incrementAndGet()
                        503
                    }
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("Rate Limited")
                    .body("".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val bgm = BangumiPosterClient(
            http = client,
            apiBase = "https://mock.bgm.local",
            minIntervalMs = 0L,
            maxRetries = 2,
            baseRetryDelayMs = 1L
        )
        val tvm = TvmazePosterClient(
            http = client,
            apiBase = "https://mock.tvmaze.local",
            minIntervalMs = 0L,
            maxRetries = 2,
            baseRetryDelayMs = 1L
        )

        val bgmRes = bgm.searchBestPoster(listOf("Frieren"), 2023) { _, _ -> 1.0 }
        val tvmRes = tvm.searchBestPoster(listOf("Breaking Bad"), 2008) { _, _ -> 1.0 }

        assertEquals(null, bgmRes)
        assertEquals(null, tvmRes)
        // 1 initial try + maxRetries(2) = 3 bounded attempts total
        assertEquals(3, bgmAttempts.get())
        assertEquals(3, tvmAttempts.get())

        // Verify iTunes artwork normalization
        val (movieArt, movieSq) = ItunesPosterClient.normalizeArtwork("https://is1.mzstatic.com/100x100bb.jpg", isTv = false)
        assertFalse(movieSq)
        assertTrue(movieArt.endsWith("/600x900bb.jpg"))
        val (tvArt, tvSq) = ItunesPosterClient.normalizeArtwork("https://is1.mzstatic.com/100x100bb.jpg", isTv = true)
        assertTrue(tvSq)
        assertTrue(tvArt.endsWith("/600x600bb.jpg"))
    }
}
