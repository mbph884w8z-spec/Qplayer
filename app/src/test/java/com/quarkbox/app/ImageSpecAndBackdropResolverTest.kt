package com.quarkbox.app

import com.quarkbox.app.data.EmbyParser
import com.quarkbox.app.data.EmbyUrlHelper
import com.quarkbox.app.data.MetadataService
import com.quarkbox.app.data.toReadOnlyDetailMediaItem
import com.quarkbox.app.ui.screens.DetailBackdropResolver
import com.quarkbox.app.ui.screens.DetailBackdropSource
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageSpecAndBackdropResolverTest {

    @Test
    fun embyParser_usesOriginalBackdropAndUpgradedPrimaryPoster() {
        val ep = EmbyUrlHelper.parseEndpoint("https://emby.example.com:8443/emby")
        val json = """
            {
              "Items": [
                {
                  "Id": "m42",
                  "Name": "View from the Top",
                  "Type": "Movie",
                  "ProductionYear": 2003,
                  "ImageTags": {"Primary": "pTag42"},
                  "BackdropImageTags": ["bTag42"]
                }
              ]
            }
        """.trimIndent()
        val item = EmbyParser.parseItems(json, recordId = "nya", endpoint = ep, viewId = "v1").first()
        val backdropUrl = item.backdropModel as String
        val posterUrl = item.posterModel as String

        assertTrue("Expected Emby Backdrop endpoint: $backdropUrl", backdropUrl.contains("/Images/Backdrop?tag=bTag42"))
        assertFalse("Emby Backdrop should not force maxWidth thumbnail downscale: $backdropUrl", backdropUrl.contains("maxWidth="))
        assertTrue("Emby Primary poster should use maxWidth=600: $posterUrl", posterUrl.contains("maxWidth=600"))
        assertFalse(EmbyUrlHelper.containsSensitiveToken(backdropUrl))
        assertFalse(EmbyUrlHelper.containsSensitiveToken(posterUrl))

        // 验证 Emby 详情页转换后保留原图 backdropUrl 且 DetailBackdropResolver 直接选中远程原图（不再跌落竖版海报）
        val detailItem = item.toReadOnlyDetailMediaItem()
        assertEquals(backdropUrl, detailItem.meta?.backdropUrl)
        val resolved = DetailBackdropResolver.resolve(
            backdropLocal = detailItem.meta?.backdropLocal,
            backdropUrl = detailItem.meta?.backdropUrl,
            hasCoverModel = true,
            fileExistsAndValid = { false }
        )
        assertEquals(DetailBackdropSource.RemoteUrl(backdropUrl), resolved)
    }

    @Test
    fun detailBackdropResolver_matchesHeroPriorityOrder() {
        // 1. 本地有效文件最优先
        val local = DetailBackdropResolver.resolve(
            backdropLocal = "/cache/tmdb_hd_1_backdrop.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/original/a.jpg",
            hasCoverModel = true,
            fileExistsAndValid = { true }
        )
        assertEquals(DetailBackdropSource.LocalFile("/cache/tmdb_hd_1_backdrop.jpg"), local)

        // 2. 本地缺失时直接用远程高清 backdropUrl（对齐 Hero，不跌落竖版封面）
        val remote = DetailBackdropResolver.resolve(
            backdropLocal = "/cache/missing.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/original/a.jpg",
            hasCoverModel = true,
            fileExistsAndValid = { false }
        )
        assertEquals(DetailBackdropSource.RemoteUrl("https://image.tmdb.org/t/p/original/a.jpg"), remote)

        // 3. 无横版图时才回退竖版封面
        val cover = DetailBackdropResolver.resolve(
            backdropLocal = "",
            backdropUrl = "",
            hasCoverModel = true,
            fileExistsAndValid = { false }
        )
        assertEquals(DetailBackdropSource.CoverFallback, cover)

        // 4. 全无图时回退深色渐变
        val gradient = DetailBackdropResolver.resolve(
            backdropLocal = null,
            backdropUrl = null,
            hasCoverModel = false,
            fileExistsAndValid = { false }
        )
        assertEquals(DetailBackdropSource.GradientFallback, gradient)
    }

    @Test
    fun selectBestBackdropPath_prefersTextlessHighResLandscape() {
        assertEquals("tmdb_hd_", MetadataService.BACKDROP_FILE_PREFIX)

        val arr = JSONArray().apply {
            // 竖版图（应过滤）
            put(JSONObject().apply {
                put("file_path", "/portrait.jpg"); put("aspect_ratio", 0.667); put("width", 2000)
                put("iso_639_1", JSONObject.NULL); put("vote_average", 10.0); put("vote_count", 100)
            })
            // 1280 宽带字横版
            put(JSONObject().apply {
                put("file_path", "/en_1280.jpg"); put("aspect_ratio", 1.778); put("width", 1280)
                put("iso_639_1", "en"); put("vote_average", 9.0); put("vote_count", 50)
            })
            // 1280 无字横版
            put(JSONObject().apply {
                put("file_path", "/textless_1280.jpg"); put("aspect_ratio", 1.778); put("width", 1280)
                put("iso_639_1", JSONObject.NULL); put("vote_average", 9.5); put("vote_count", 80)
            })
            // 3840 无字 4K 横版（应胜出）
            put(JSONObject().apply {
                put("file_path", "/textless_4k.jpg"); put("aspect_ratio", 1.778); put("width", 3840)
                put("iso_639_1", JSONObject.NULL); put("vote_average", 8.2); put("vote_count", 20)
            })
        }
        assertEquals("/textless_4k.jpg", MetadataService.selectBestBackdropPath(arr, "/fallback.jpg"))
    }
}
