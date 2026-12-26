package com.quarkbox.app

import com.quarkbox.app.data.EmbyDetailInfoFormatter
import com.quarkbox.app.data.EmbyDetailParser
import com.quarkbox.app.data.EmbyEpisodeDto
import com.quarkbox.app.data.EmbyParser
import com.quarkbox.app.data.EmbyUrlHelper
import com.quarkbox.app.data.MediaFile
import com.quarkbox.app.data.MediaInfoCardWidthAllocator
import com.quarkbox.app.data.MediaInfoColumn
import com.quarkbox.app.data.MediaInfoColumnBuilder
import com.quarkbox.app.data.MediaInfoColumnKind
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MediaQuality
import com.quarkbox.app.data.SubtitleTrack
import com.quarkbox.app.data.toReadOnlyDetailMediaItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbyDetailInfoTest {

    private val fullItemJson = """
        {
          "Items": [
            {
              "Id": "m-hateful",
              "Name": "八恶人",
              "OriginalTitle": "The Hateful Eight",
              "Type": "Movie",
              "ProductionYear": 2015,
              "PremiereDate": "2015-12-25T00:00:00.0000000Z",
              "CommunityRating": 8.7,
              "Overview": "冰天雪地的怀俄明州，八名陌生人因暴风雪困在驿站。",
              "Genres": ["剧情", "悬疑", "西部"],
              "RunTimeTicks": 100200000000,
              "Studios": [
                {"Name": "The Weinstein Company"},
                {"Name": "Double Feature Films"}
              ],
              "Tags": ["昆汀", "暴风雪山庄"],
              "Chapters": [
                {"StartPositionTicks": 0, "Name": "Last Stage to Red Rock"},
                {"StartPositionTicks": 12000000000, "Name": "Son of a Gun"}
              ],
              "MediaSources": [
                {
                  "Id": "ms-4k",
                  "Name": "4K Dolby Vision Remux",
                  "Container": "mkv",
                  "Size": 68719476736,
                  "Bitrate": 54800000,
                  "SupportsDirectPlay": true,
                  "SupportsDirectStream": true,
                  "SupportsTranscoding": true,
                  "MediaStreams": [
                    {
                      "Type": "Video",
                      "Codec": "hevc",
                      "Profile": "Main 10",
                      "Width": 3840,
                      "Height": 2160,
                      "AverageFrameRate": 23.976025,
                      "BitDepth": 10,
                      "VideoRangeType": "DOVIWithHDR10",
                      "DvProfile": 8,
                      "BitRate": 48200000
                    },
                    {
                      "Type": "Audio",
                      "Codec": "truehd",
                      "Profile": "Dolby TrueHD + Dolby Atmos",
                      "ChannelLayout": "7.1",
                      "Channels": 8,
                      "SampleRate": 48000,
                      "Language": "eng",
                      "IsDefault": true
                    },
                    {
                      "Type": "Audio",
                      "Codec": "dts",
                      "Profile": "DTS-HD MA",
                      "ChannelLayout": "5.1(side)",
                      "Channels": 6,
                      "SampleRate": 48000,
                      "Language": "chi",
                      "IsDefault": false
                    },
                    {
                      "Type": "Subtitle",
                      "Language": "zh-Hans",
                      "Codec": "ass",
                      "IsExternal": false,
                      "IsForced": true
                    },
                    {
                      "Type": "Subtitle",
                      "Language": "eng",
                      "Codec": "subrip",
                      "IsExternal": true,
                      "IsForced": false
                    }
                  ]
                },
                {
                  "Id": "ms-1080",
                  "Name": "1080p BluRay",
                  "Container": "mp4",
                  "Size": 8589934592,
                  "Bitrate": 6400000,
                  "SupportsDirectPlay": true,
                  "SupportsDirectStream": false,
                  "SupportsTranscoding": false,
                  "MediaStreams": [
                    {
                      "Type": "Video",
                      "Codec": "h264",
                      "Profile": "High",
                      "Width": 1920,
                      "Height": 1080,
                      "RealFrameRate": 24.0,
                      "BitDepth": 8,
                      "BitRate": 5800000
                    },
                    {
                      "Type": "Audio",
                      "Codec": "aac",
                      "ChannelLayout": "stereo",
                      "Channels": 2,
                      "SampleRate": 44100,
                      "Language": "eng",
                      "IsDefault": true
                    }
                  ]
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun parseItems_onDemandDetailFlag_avoidsListMemoryOverhead() {
        val ep = EmbyUrlHelper.parseEndpoint("http://10.0.2.2:18096")

        // Default list parsing MUST NOT attach embyDetail to catalog items.
        val listItems = EmbyParser.parseItems(fullItemJson, recordId = "srv1", endpoint = ep)
        assertEquals(1, listItems.size)
        assertNull(listItems[0].embyDetail)

        // Detail parsing (fetchItemDetail) attaches full embyDetail on demand.
        val detailItems = EmbyParser.parseItems(fullItemJson, recordId = "srv1", endpoint = ep, includeDetail = true)
        assertEquals(1, detailItems.size)
        val detail = detailItems[0].embyDetail
        assertNotNull(detail)
        assertEquals(2, detail!!.mediaSources.size)
        assertEquals(2, detail.chapters.size)
        assertEquals(listOf("The Weinstein Company", "Double Feature Films"), detail.studios)
        assertEquals(listOf("昆汀", "暴风雪山庄"), detail.tags)
        assertEquals("2015-12-25", detail.premiereDate)

        // Read-only detail MediaItem populates MediaFile size/ext/quality so detail & hero stay consistent.
        val readOnly = detailItems[0].toReadOnlyDetailMediaItem()
        val f0 = readOnly.files.first()
        assertEquals(68719476736L, f0.size)
        assertEquals("MKV", f0.ext)
        assertEquals("HEVC", f0.quality.codec)
        assertEquals("4K", f0.quality.resolution)
        assertTrue(f0.quality.hdr)
        assertEquals(2, f0.embyMediaSources.size)
    }

    @Test
    fun detailFormatter_formatsAllGroupsAndMultiVersionSwitching() {
        val ep = EmbyUrlHelper.parseEndpoint("http://10.0.2.2:18096")
        val item = EmbyParser.parseItems(fullItemJson, recordId = "srv1", endpoint = ep, includeDetail = true).first()
        val detail = item.embyDetail!!

        // Version 0: 4K Dolby Vision Remux
        val v0 = EmbyDetailInfoFormatter.buildDisplayModel(detail, selectedSourceIndex = 0)
        assertTrue(v0.hasAnySection)
        assertEquals(2, v0.versions.size)
        assertEquals(listOf("4K Dolby Vision Remux", "1080p BluRay"), v0.versions.map { it.label })

        val resMap0 = v0.resourceRows.toMap()
        assertEquals("4K Dolby Vision Remux", resMap0["当前版本"])
        assertEquals("MKV", resMap0["容器"])
        assertEquals("64.00 GB", resMap0["大小"])
        assertEquals("54.8 Mbps", resMap0["总码率"])
        assertEquals("直连 / 转码", resMap0["播放支持"])

        assertEquals(1, v0.videoStreamGroups.size)
        val vidMap0 = v0.videoStreamGroups[0].toMap()
        assertEquals("HEVC · Main 10", vidMap0["编码 / Profile"])
        assertEquals("3840×2160", vidMap0["分辨率"])
        assertEquals("23.976 fps", vidMap0["帧率"])
        assertEquals("10 bit", vidMap0["位深"])
        assertEquals("Dolby Vision · HDR10 (Profile 8)", vidMap0["动态范围"])
        assertEquals("48.2 Mbps", vidMap0["视频码率"])

        assertEquals(2, v0.audioStreamLines.size)
        assertEquals("英语 · TrueHD Atmos · 7.1 · 48 kHz · 默认", v0.audioStreamLines[0])
        assertEquals("中文 · DTS-HD MA · 5.1 · 48 kHz", v0.audioStreamLines[1])

        assertEquals(2, v0.subtitleStreamLines.size)
        assertEquals("简体中文 · ASS · 内封 · 强制", v0.subtitleStreamLines[0])
        assertEquals("英语 · SRT · 外挂", v0.subtitleStreamLines[1])

        assertEquals(
            listOf("00:00" to "Last Stage to Red Rock", "20:00" to "Son of a Gun"),
            v0.chapterRows
        )

        val extraMap = v0.extraMetaRows.toMap()
        assertEquals("2015-12-25", extraMap["首映日期"])
        assertEquals("The Weinstein Company · Double Feature Films", extraMap["工作室"])
        assertEquals("昆汀 · 暴风雪山庄", extraMap["标签"])

        // Version 1: 1080p BluRay (direct only, 24 fps, 44.1 kHz, stereo -> 2.0, no HDR/subtitles)
        val v1 = EmbyDetailInfoFormatter.buildDisplayModel(detail, selectedSourceIndex = 1)
        val resMap1 = v1.resourceRows.toMap()
        assertEquals("1080p BluRay", resMap1["当前版本"])
        assertEquals("MP4", resMap1["容器"])
        assertEquals("8.00 GB", resMap1["大小"])
        assertEquals("6.4 Mbps", resMap1["总码率"])
        assertEquals("仅直连", resMap1["播放支持"])

        val vidMap1 = v1.videoStreamGroups[0].toMap()
        assertEquals("H.264 · High", vidMap1["编码 / Profile"])
        assertEquals("1920×1080", vidMap1["分辨率"])
        assertEquals("24 fps", vidMap1["帧率"])
        assertEquals("8 bit", vidMap1["位深"])
        assertFalse("Missing HDR must be hidden", vidMap1.containsKey("动态范围"))
        assertEquals("5.8 Mbps", vidMap1["视频码率"])

        assertEquals(listOf("英语 · AAC · 2.0 · 44.1 kHz · 默认"), v1.audioStreamLines)
        assertTrue(v1.subtitleStreamLines.isEmpty())
    }

    @Test
    fun missingOrZeroServerFields_strictlyHiddenNeverFabricated() {
        val sparseJson = JSONObject(
            """
            {
              "Id": "m-sparse",
              "Name": "极简条目",
              "PremiereDate": "0001-01-01T00:00:00Z",
              "MediaSources": [
                {
                  "Id": "ms-1",
                  "Container": "mov,mp4,m4a",
                  "Size": 0,
                  "Bitrate": 0,
                  "MediaStreams": [
                    {
                      "Type": "Video",
                      "Codec": "h264",
                      "Width": 0,
                      "Height": 0,
                      "AverageFrameRate": 0,
                      "BitDepth": 0,
                      "BitRate": 0
                    },
                    {
                      "Type": "Audio",
                      "Codec": "aac",
                      "Channels": 0,
                      "SampleRate": 0,
                      "Language": "und",
                      "IsDefault": false
                    },
                    {
                      "Type": "Subtitle",
                      "Codec": "subrip",
                      "Language": "und",
                      "IsForced": false
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val detail = EmbyDetailParser.parseItemDetail(sparseJson)
        val model = EmbyDetailInfoFormatter.buildDisplayModel(detail)

        val resMap = model.resourceRows.toMap()
        assertEquals("MP4", resMap["容器"])
        assertFalse(resMap.containsKey("大小"))
        assertFalse(resMap.containsKey("总码率"))
        assertFalse(resMap.containsKey("播放支持"))
        assertFalse(resMap.containsKey("版本名"))

        val vidMap = model.videoStreamGroups[0].toMap()
        assertEquals("H.264", vidMap["编码 / Profile"])
        assertFalse(vidMap.containsKey("分辨率"))
        assertFalse(vidMap.containsKey("帧率"))
        assertFalse(vidMap.containsKey("位深"))
        assertFalse(vidMap.containsKey("动态范围"))
        assertFalse(vidMap.containsKey("视频码率"))

        assertEquals(listOf("AAC"), model.audioStreamLines)
        // Server omitted IsExternal -> neither 内封 nor 外挂 is fabricated; und language hidden.
        assertEquals(listOf("SRT"), model.subtitleStreamLines)
        assertTrue(model.chapterRows.isEmpty())
        assertTrue(model.extraMetaRows.isEmpty())

        // Verify zero-value strings never sneak into any rendered row.
        val allRendered = model.resourceRows.map { it.second } +
            model.videoStreamGroups.flatten().map { it.second } +
            model.audioStreamLines +
            model.subtitleStreamLines
        assertTrue(allRendered.none { it == "0" || it.contains("0×0") || it.contains("0 fps") || it.contains("0 bit") || it.contains("0 kHz") })
    }

    @Test
    fun tvEpisodeMediaSources_populatedOnReadOnlyMediaFile() {
        val ep = EmbyUrlHelper.parseEndpoint("http://10.0.2.2:18096")
        val seriesJson = """
            {
              "Items": [
                {
                  "Id": "s1",
                  "Name": "绝命毒师",
                  "Type": "Series",
                  "PremiereDate": "2008-01-20T00:00:00Z",
                  "Studios": [{"Name": "AMC"}],
                  "TagItems": [{"Name": "犯罪"}]
                }
              ]
            }
        """.trimIndent()
        val seriesUi = EmbyParser.parseItems(seriesJson, "srv1", ep, includeDetail = true).first()
        val epObj = JSONObject(
            """
            {
              "MediaSources": [
                {
                  "Id": "ep-ms-1",
                  "Container": "mkv",
                  "Size": 4294967296,
                  "Bitrate": 12000000,
                  "SupportsDirectPlay": true,
                  "MediaStreams": [
                    {"Type": "Video", "Codec": "hevc", "Width": 3840, "Height": 2160, "BitDepth": 10},
                    {"Type": "Audio", "Codec": "eac3", "ChannelLayout": "5.1", "SampleRate": 48000, "Language": "eng", "IsDefault": true}
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        val epSources = EmbyDetailParser.parseMediaSources(epObj)
        val epDto = EmbyEpisodeDto(
            id = "e1",
            title = "试播集",
            season = 1,
            episode = 1,
            overview = "",
            runtimeMs = 3480_000L,
            stillUrl = "",
            size = 4294967296L,
            resolutionLabel = "4K",
            isHdr = false,
            mediaSources = epSources,
            chapters = emptyList()
        )
        val item = seriesUi.toReadOnlyDetailMediaItem(listOf(epDto))
        assertEquals(1, item.files.size)
        assertEquals("MKV", item.files[0].ext)
        assertEquals(4294967296L, item.files[0].size)
        assertEquals(1, item.files[0].embyMediaSources.size)
        assertEquals("2008-01-20", item.embyDetail?.premiereDate)
        assertEquals(listOf("AMC"), item.embyDetail?.studios)
        assertEquals(listOf("犯罪"), item.embyDetail?.tags)
    }

    @Test
    fun mediaInfoColumnBuilder_embyFourColumnsAndOmitsEmptyColumns() {
        val ep = EmbyUrlHelper.parseEndpoint("http://10.0.2.2:18096")
        val item = EmbyParser.parseItems(fullItemJson, recordId = "srv1", endpoint = ep, includeDetail = true).first()
        val detail = item.embyDetail!!

        // Version 0 has all 4 categories: SOURCE, VIDEO, AUDIO, SUBTITLE
        val cols0 = MediaInfoColumnBuilder.fromEmbyDisplay(
            EmbyDetailInfoFormatter.buildDisplayModel(detail, selectedSourceIndex = 0)
        )
        assertEquals(
            listOf(
                MediaInfoColumnKind.SOURCE,
                MediaInfoColumnKind.VIDEO,
                MediaInfoColumnKind.AUDIO,
                MediaInfoColumnKind.SUBTITLE
            ),
            cols0.map { it.kind }
        )
        assertEquals("来源信息", cols0[0].title)
        assertEquals("视频流", cols0[1].title)
        assertEquals("音频流（2）", cols0[2].title)
        assertEquals("字幕流（2）", cols0[3].title)

        // Version 1 has no subtitles -> SUBTITLE column omitted cleanly, leaving 3 columns
        val cols1 = MediaInfoColumnBuilder.fromEmbyDisplay(
            EmbyDetailInfoFormatter.buildDisplayModel(detail, selectedSourceIndex = 1)
        )
        assertEquals(
            listOf(
                MediaInfoColumnKind.SOURCE,
                MediaInfoColumnKind.VIDEO,
                MediaInfoColumnKind.AUDIO
            ),
            cols1.map { it.kind }
        )
    }

    @Test
    fun mediaInfoColumnBuilder_localItemUsesOnlyRealFieldsAndNeverFabricatesAudio() {
        val localItem = MediaItem(
            id = "m_local_1",
            key = "movie:dune:2024",
            kind = "movie",
            title = "沙丘2",
            sourceRootName = "夸克影视 / 4K 原盘",
            files = listOf(
                MediaFile(
                    fid = "f1",
                    name = "Dune.Part.Two.2024.2160p.BluRay.HEVC.mkv",
                    ext = "mkv",
                    size = 58_420_000_000L,
                    quality = MediaQuality(
                        resolution = "4K",
                        source = "BluRay",
                        hdr = true,
                        codec = "HEVC",
                        label = "4K 杜比视界"
                    )
                )
            ),
            subtitles = listOf(
                SubtitleTrack(name = "Dune.Part.Two.chs.ass", ext = "ass", isDefault = true),
                SubtitleTrack(name = "Dune.Part.Two.eng.srt", ext = "srt", isDefault = false)
            )
        )
        val cols = MediaInfoColumnBuilder.fromLocalItem(localItem)
        // Audio has no local metadata -> omitted, leaving SOURCE / VIDEO / SUBTITLE
        assertEquals(
            listOf(
                MediaInfoColumnKind.SOURCE,
                MediaInfoColumnKind.VIDEO,
                MediaInfoColumnKind.SUBTITLE
            ),
            cols.map { it.kind }
        )
        val srcMap = cols[0].fields.toMap()
        assertEquals("Dune.Part.Two.2024.2160p.BluRay.HEVC.mkv", srcMap["文件名"])
        assertEquals("MKV", srcMap["容器"])
        assertEquals("BluRay", srcMap["片源"])
        assertEquals("夸克影视 / 4K 原盘", srcMap["来源目录"])

        val vidMap = cols[1].fields.toMap()
        assertEquals("HEVC", vidMap["编码"])
        assertEquals("4K", vidMap["分辨率"])
        assertEquals("杜比视界", vidMap["动态范围"])

        assertEquals("字幕流（2）", cols[2].title)
        assertEquals("Dune.Part.Two.chs.ass · 默认", cols[2].fields[0].second)
        assertEquals("Dune.Part.Two.eng.srt", cols[2].fields[1].second)

        // Sparse local item without quality or subtitles -> only SOURCE column appears
        val sparseLocal = MediaItem(
            id = "m_local_2",
            key = "movie:sparse",
            kind = "movie",
            title = "极简片源",
            files = listOf(MediaFile(fid = "f2", name = "clip.mp4", ext = "mp4"))
        )
        val sparseCols = MediaInfoColumnBuilder.fromLocalItem(sparseLocal)
        assertEquals(listOf(MediaInfoColumnKind.SOURCE), sparseCols.map { it.kind })
    }

    @Test
    fun mediaInfoCardWidthAllocator_singleCardFitsContentWithoutStretchingFullWidth() {
        val singleSource = listOf(
            MediaInfoColumn(
                kind = MediaInfoColumnKind.SOURCE,
                title = "来源信息",
                fields = listOf(
                    "文件名" to "clip.mp4",
                    "容器" to "MP4",
                    "大小" to "1.2 GB",
                    "来源目录" to "夸克影视 / 纪录片"
                )
            )
        )
        val widths = MediaInfoCardWidthAllocator.allocateRowWidthsDp(
            columns = singleSource,
            availableWidthDp = 880f
        )
        assertEquals(1, widths.size)
        assertTrue("Single card should stay >= 200dp", widths[0] >= 200f)
        assertTrue("Single card must NOT stretch across full 880dp row", widths[0] <= 880f * 0.46f + 0.5f)
    }

    @Test
    fun mediaInfoCardWidthAllocator_fourCardsProportionalAndNeverOverflowRow() {
        val cols = listOf(
            MediaInfoColumn(
                kind = MediaInfoColumnKind.SOURCE,
                title = "来源信息",
                fields = listOf("容器" to "MKV", "大小" to "58.4 GB", "播放方式" to "直连 / 转码")
            ),
            MediaInfoColumn(
                kind = MediaInfoColumnKind.VIDEO,
                title = "视频流",
                fields = listOf("编码" to "HEVC", "分辨率" to "3840×2160")
            ),
            MediaInfoColumn(
                kind = MediaInfoColumnKind.AUDIO,
                title = "音频流（3）",
                fields = listOf("音轨 1" to "English · Dolby TrueHD Atmos · 7.1 · 48 kHz · 默认")
            ),
            MediaInfoColumn(
                kind = MediaInfoColumnKind.SUBTITLE,
                title = "字幕流（4）",
                fields = listOf("字幕 1" to "简体中文 · ASS · 内封 · 默认")
            )
        )
        val available = 880f
        val gap = MediaInfoCardWidthAllocator.CARD_GAP_DP
        val widths = MediaInfoCardWidthAllocator.allocateRowWidthsDp(cols, available, gap)
        assertEquals(4, widths.size)
        val total = widths.sum() + gap * 3
        assertTrue("4 cards + gaps ($total) must fit within available ($available)", total <= available + 0.5f)
        // Audio card has much longer lines than Video card -> Audio must receive wider allocation than Video
        assertTrue("Longer audio card (${widths[2]}) should be wider than compact video card (${widths[1]})", widths[2] > widths[1])
    }
}
