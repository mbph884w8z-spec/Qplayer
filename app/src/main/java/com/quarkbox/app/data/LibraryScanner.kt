package com.quarkbox.app.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

class LibraryScanner(
    private val store: AppStore,
    private val quark: QuarkClient,
    private val netdisk115: Netdisk115Client,
    private val webDav: WebDavClient,
    private val smb: SmbClient,
    private val metadata: MetadataService
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var scanJob: Job? = null

    private val _state = MutableStateFlow(ScanProgressState())
    val stateFlow: StateFlow<ScanProgressState> = _state.asStateFlow()

    val isRunning: Boolean get() = _state.value.running

    fun cancel() {
        scanJob?.cancel()
    }

    fun startScan(
        roots: List<ScanRoot>? = null,
        forceRevalidateMeta: Boolean = false,
        scanCategory: String = "all"
    ) {
        if (isRunning) return
        val useRoots = ScrapingGuard.filterLocalScanRoots(
            when {
                !roots.isNullOrEmpty() -> roots
                store.config.scanRoots.isNotEmpty() -> store.config.scanRoots
                else -> buildList {
                    val hasQuark = store.config.cookies.contains("__puus=") || store.config.cookies.contains("__pus=")
                    if (hasQuark) add(ScanRoot("0", "夸克全部文件", "/", "quark"))
                    if (netdisk115.hasAuth()) add(ScanRoot("0", "115 全部文件", "/", "115"))
                    if (isEmpty()) add(ScanRoot("0", "全部文件", "/", "quark"))
                }
            }
        )

        scanJob = scope.launch {
            _state.value = ScanProgressState(
                running = true,
                phase = "scanning",
                task = "sync",
                message = "正在连接云端资源库…",
                // H26：目录队列真实计数初值 = 本次要列出的勾选目录数
                dirsDone = 0,
                dirsPending = useRoots.size,
                scanCategory = scanCategory.ifBlank { "all" }
            )
            try {
                val videos = ArrayList<QuarkFileEntry>()
                val subs = ArrayList<QuarkFileEntry>()
                val visited = HashSet<String>()
                // H26：每个视频记录它来自哪个勾选目录（fid + 归类），供归类覆盖与按分类同步使用
                val rootOfVideo = HashMap<String, ScanRoot>()

                for (root in useRoots) {
                    val prov = root.provider.ifBlank { "quark" }
                    val prefix = if (root.path == "/") "" else root.path.trimEnd('/')
                    walkDir(prov, root.fid, prefix, visited, videos, subs, root, rootOfVideo)
                }

                _state.value = _state.value.copy(
                    phase = "parsing",
                    message = "正在进行影视意图识别与智能归类…",
                    currentItem = ""
                )

                // H26：sourceRootName 用真实文件夹名（路径末段），不再写「多个目录」
                val rootName = if (useRoots.size == 1) rlRootNameForScan(useRoots.first()) else ""
                val grouping = MediaParser.groupMedia(
                    videos = videos,
                    subs = subs,
                    rootName = rootName,
                    smartIntentFilter = store.config.smartIntentFilter
                )
                val grouped = grouping.items
                val noiseCount = grouping.filteredNoiseCount

                // Self-healing metadata preservation:
                //  1. ManualLocked items are ALWAYS preserved unconditionally (matching by Key OR any shared File.Fid)
                //     so user's local title / manual match is NEVER overwritten on re-sync!
                //  2. Non-locked cached metadata is reused only if it passes strict lexical consistency check.
                val oldByKey = store.library.associateBy { it.key.lowercase() }
                val oldLockedByFid = HashMap<String, MediaItem>()
                val oldDurationByFid = HashMap<String, Long>()
                for (old in store.library) {
                    for (f in old.files) {
                        if (f.fid.isNotBlank()) {
                            if (old.manualLocked) oldLockedByFid[f.fid] = old
                            if (f.durationMs > 0L) oldDurationByFid[f.fid] = f.durationMs
                        }
                    }
                }
                // H26：被文件夹显式指定归类（电影/剧集/动漫）的条目 id：仅这些条目在刮削后固定分类，
                // 其余仍按海报类型细化（动画→动漫 等），避免解析器的 movie/tv 兜底把动画吞成剧集
                val catOverrideIds = HashSet<String>()
                val merged = grouped.map { item ->
                    // H26：按勾选目录的归类覆盖分类；来源目录名记为真实文件夹名
                    val srcRoot = item.files.firstNotNullOfOrNull { rootOfVideo[it.fid] }
                    val catOverride = srcRoot?.category?.takeIf { it.isNotBlank() }
                    if (catOverride != null) catOverrideIds.add(item.id)
                    val restoredFiles = item.files.map { f ->
                        if (f.durationMs > 0L) f
                        else oldDurationByFid[f.fid]?.let { f.copy(durationMs = it) } ?: f
                    }
                    val baseItem = item.copy(
                        category = catOverride ?: item.category,
                        sourceRootName = srcRoot?.let { rlRootNameForScan(it) } ?: item.sourceRootName,
                        files = restoredFiles
                    )
                    val prevLocked = oldByKey[baseItem.key.lowercase()]?.takeIf { it.manualLocked }
                        ?: baseItem.files.firstNotNullOfOrNull { oldLockedByFid[it.fid] }
                    if (prevLocked != null) {
                        baseItem.copy(
                            title = prevLocked.title.ifBlank { baseItem.title },
                            kind = prevLocked.kind.ifBlank { baseItem.kind },
                            category = catOverride ?: prevLocked.category.ifBlank { baseItem.category },
                            year = prevLocked.year ?: baseItem.year,
                            coverLocal = prevLocked.coverLocal,
                            coverRemote = prevLocked.coverRemote,
                            meta = prevLocked.meta,
                            manualLocked = true
                        )
                    } else {
                        val prev = if (forceRevalidateMeta) null else oldByKey[baseItem.key.lowercase()]
                        val prevMeta = prev?.meta
                        if (prev != null && prevMeta != null && metadata.isMetaConsistentWithLocal(baseItem, prevMeta)) {
                            val distinctSeasons = baseItem.files.mapNotNull { it.season }.distinct().size
                            val cleanMetaTitle = if (baseItem.isTv && distinctSeasons >= 2) {
                                Regex("""[\s·:：\-]*(?:第\s*(?:\d{1,2}|[一二三四五六七八九十]+)\s*季|Season\s*\d{1,2})$""", RegexOption.IGNORE_CASE)
                                    .replace(prevMeta.title.trim(), "").ifBlank { prevMeta.title }
                            } else prevMeta.title
                            baseItem.copy(
                                title = cleanMetaTitle.ifBlank { baseItem.title },
                                // H26：没有文件夹显式归类时，按已有元数据类型重新细化（与刮削同一规则），
                                // 不再直接沿用 prev.category —— 否则「取消文件夹归类」后旧的覆盖值会永久残留
                                category = catOverride ?: rlRefineCategoryByGenres(prevMeta, baseItem.category),
                                year = prevMeta.year ?: baseItem.year,
                                coverLocal = prev.coverLocal,
                                coverRemote = prev.coverRemote,
                                meta = prevMeta
                            )
                        } else baseItem
                    }
                }.toMutableList()

                // H26：扫描范围 = 当前勾选目录（config.scanRoots；为空时退回本次 useRoots）。
                // 规则（定版）：只同步勾选过的文件夹；未勾选不扫描、不计数、不出现在片库；
                // 移除只从媒体库移除，不删除网盘文件（这里只改本地 library.json）。
                //   · 本次扫到的条目 → 用新结果（同 id 保留本次扫描的新条目）
                //   · 本次没扫到、但仍归属于其它已勾选目录的旧条目（如按分类同步其它分类、来源暂时离线）→ 保留
                //   · 不再归属于任何已勾选目录的旧条目（用户取消勾选 / 移除了该目录）→ 移出媒体库
                val scannedFids = HashSet<String>()
                for (v in videos) if (v.fid.isNotBlank()) scannedFids.add(v.fid)
                val scannedFileNames = HashSet<String>()
                for (v in videos) scannedFileNames.add("${v.provider}:${v.path}")
                val mergedIds = merged.map { it.id }.toHashSet()
                val selectionRoots = store.config.scanRoots.ifEmpty { useRoots }
                val keptOthers = store.library.filter { old ->
                    if (old.id in mergedIds) return@filter false
                    // 本次扫到的文件（同一 fid 或同一路径）被新结果取代：不保留旧条目
                    val inThisScan = old.files.any { it.fid in scannedFids || "${it.provider}:${it.path}" in scannedFileNames }
                    if (inThisScan) return@filter false
                    rlItemUnderAnyRoot(old, selectionRoots)
                }
                // 新结果在前（同 id 保留本次扫描的新条目），未扫到的旧条目在后
                val combined = (merged + keptOthers).distinctBy { it.id }
                merged.clear()
                merged.addAll(combined)

                store.setLibrary(merged)
                store.updateConfig { it.copy(lastScanAt = System.currentTimeMillis()) }

                _state.value = _state.value.copy(
                    itemsTotal = merged.size,
                    filteredNoiseCount = noiseCount
                )

                if (store.config.autoMatch) {
                    val indices = merged.indices.filter { idx ->
                        val it = merged[idx]
                        !it.manualLocked && (it.meta == null || !store.hasLocalCover(it))
                    }
                    if (indices.isNotEmpty()) {
                        _state.value = _state.value.copy(
                            phase = "metadata",
                            metadataTotal = indices.size,
                            metadataDone = 0
                        )
                        val sem = Semaphore(5)
                        val doneCount = AtomicInteger(0)
                        val listLock = Mutex()
                        coroutineScope {
                            indices.map { idx ->
                                async {
                                    sem.withPermit {
                                        val current = listLock.withLock { merged[idx] }
                                        _state.value = _state.value.copy(
                                            message = "正在并发匹配海报 (${doneCount.get() + 1}/${indices.size})：${current.title}",
                                            currentItem = current.title
                                        )
                                        // H26：无文件夹显式归类时先清空本地分类再刮削，让 applySearchResult 纯按类型细化，
                                        // 避免把旧的覆盖值/旧分类当作兜底原样带回来
                                        val lockedCat = current.id in catOverrideIds
                                        val forMatch = if (lockedCat) current else current.copy(category = "")
                                        val updated = runCatching { metadata.matchAndApply(forMatch) }.getOrNull()
                                        val doneNow = doneCount.incrementAndGet()
                                        listLock.withLock {
                                            if (updated != null) {
                                                merged[idx] = updated.copy(
                                                    category = if (lockedCat) current.category
                                                    else updated.category.ifBlank { rlRefineCategoryByGenres(updated.meta, current.category) },
                                                    rawTitle = updated.rawTitle.ifBlank { current.rawTitle },
                                                    title = updated.title.ifBlank { current.title }
                                                )
                                                if (doneNow % 5 == 0 || doneNow == indices.size) {
                                                    store.setLibrary(merged.toList())
                                                }
                                            }
                                        }
                                        _state.value = _state.value.copy(metadataDone = doneNow)
                                    }
                                }
                            }.awaitAll()
                        }
                        store.setLibrary(merged.toList())
                        _state.value = _state.value.copy(currentItem = "")
                    }
                }

                // 抓取横版背景图（backdrop）：为已匹配到 doubanId 的影片异步拉取横版剧照，
                // 供首页 Hero 全屏背景使用。拿不到时保持空，UI 层回退竖版海报。
                runCatching {
                    merged.forEachIndexed { idx, item ->
                        val doubanId = item.meta?.doubanId.orEmpty()
                        val hasBackdrop = !item.meta?.backdropLocal.isNullOrBlank() || !item.meta?.backdropUrl.isNullOrBlank()
                        if (doubanId.isBlank() || doubanId.startsWith("my_") || hasBackdrop) return@forEachIndexed
                        val bd = metadata.fetchBackdrop(item)
                        if (bd.isNotBlank()) {
                            val newMeta = item.meta?.copy(backdropLocal = bd) ?: item.meta
                            if (newMeta != null) {
                                merged[idx] = item.copy(meta = newMeta)
                                store.setLibrary(merged.toList())
                            }
                        }
                    }
                }.onFailure { Log.w("QuarkBoxScan", "抓取横版背景图失败: ${it.message}") }

                // Post-metadata smart deduplication: merge same movie/TV saved across messy duplicate folders!
                val deduped = mergeDuplicateItemsByMetadata(merged)
                if (deduped.size != merged.size) {
                    store.setLibrary(deduped)
                }

                val summary = if (noiseCount > 0) {
                    "已智能归类 ${deduped.size} 部影视（自动过滤 $noiseCount 个花絮/非影视/碎片文件）"
                } else {
                    "已智能归类 ${deduped.size} 部影视作品"
                }

                _state.value = ScanProgressState(
                    running = false,
                    phase = "done",
                    itemsTotal = deduped.size,
                    filesFound = videos.size,
                    filteredNoiseCount = noiseCount,
                    message = summary
                )
            } catch (_: CancellationException) {
                _state.value = ScanProgressState(
                    running = false,
                    phase = "cancelled",
                    message = "已取消扫描"
                )
            } catch (e: Exception) {
                _state.value = ScanProgressState(
                    running = false,
                    phase = "error",
                    error = e.message ?: "未知错误",
                    message = "扫描失败：${e.message ?: "请检查网络或重新登录"}"
                )
            }
        }
    }

    /**
     * Post-metadata unification:
     *  1. Absorbs unmatched Quark-masked sibling seasons (e.g. `是II相` S1 1986 -> matched `是，首相` S2 1987).
     *  2. Merges items sharing the exact same Douban/Maoyan ID OR multi-season TV items sharing the exact same
     *     base series title across disjoint seasons (e.g. `是，首相 第一季` + `是，首相 第二季`), upgrading to
     *     the richer Douban metadata and deduplicating multi-edition episode copies.
     */
    private fun mergeDuplicateItemsByMetadata(items: List<MediaItem>): List<MediaItem> {
        val working = items.toMutableList()
        val absorbed = HashSet<Int>()

        // Pass 1: Sibling obfuscated mask unification (never absorb manually locked items)
        for (i in working.indices) {
            val unmatched = working[i]
            if (unmatched.meta != null || unmatched.manualLocked) continue
            val raw = unmatched.rawTitle.ifBlank { unmatched.title }
            for (j in working.indices) {
                if (i == j || j in absorbed) continue
                val target = working[j]
                val tMeta = target.meta ?: continue
                if (target.kind != unmatched.kind || tMeta.title.isBlank()) continue
                if (!metadata.matchesWildcardMask(raw, tMeta.title)) continue
                if (unmatched.year != null && target.year != null && kotlin.math.abs(unmatched.year - target.year) > 6) continue
                if (unmatched.isTv && hasSeasonOverlap(target, unmatched)) continue
                working[j] = mergeItems(target, unmatched)
                absorbed.add(i)
                break
            }
        }

        // Pass 2: Merge by DoubanId OR multi-season base TV title
        val byMetaKey = LinkedHashMap<String, Int>()
        val byTvBaseTitle = LinkedHashMap<String, Int>()
        val out = ArrayList<MediaItem>()

        for (i in working.indices) {
            if (i in absorbed) continue
            val it = working[i]
            val mid = it.meta?.doubanId.orEmpty()
            if (mid.isBlank()) {
                out.add(it)
                continue
            }
            val mk = "${it.kind}:$mid"
            val existingIdx = byMetaKey[mk]
            if (existingIdx != null) {
                out[existingIdx] = mergeItems(out[existingIdx], it)
                continue
            }
            if (it.isTv && !it.meta?.title.isNullOrBlank()) {
                val baseSeries = MediaParser.normalizeKey(metadata.stripSeasonSuffix(it.meta!!.title))
                val tvIdx = if (baseSeries.length >= 2) byTvBaseTitle[baseSeries] else null
                if (tvIdx != null && !hasSeasonOverlap(out[tvIdx], it) &&
                    (out[tvIdx].year == null || it.year == null || kotlin.math.abs(out[tvIdx].year!! - it.year!!) <= 8)
                ) {
                    out[tvIdx] = mergeItems(out[tvIdx], it)
                    byMetaKey[mk] = tvIdx
                    continue
                }
                if (baseSeries.length >= 2 && baseSeries !in byTvBaseTitle) {
                    byTvBaseTitle[baseSeries] = out.size
                }
            }
            byMetaKey[mk] = out.size
            out.add(it)
        }
        return out
    }

    private fun hasSeasonOverlap(a: MediaItem, b: MediaItem): Boolean {
        val sa = a.files.mapNotNull { it.season }.toHashSet()
        return b.files.any { it.season != null && it.season in sa }
    }

    private fun mergeItems(target: MediaItem, src: MediaItem): MediaItem {
        val preferSrcMeta = src.meta != null && (
            target.meta == null ||
                (src.meta.source == "douban" && target.meta.source != "douban") ||
                (src.meta.detailLoaded && !target.meta.detailLoaded)
            )
        val bestMeta = if (preferSrcMeta) src.meta else target.meta
        val bestCoverLocal = if (preferSrcMeta && src.coverLocal.isNotBlank()) src.coverLocal else target.coverLocal
        val bestCoverRemote = if (preferSrcMeta && src.coverRemote.isNotBlank()) src.coverRemote else target.coverRemote

        val combinedFiles = (target.files + src.files)
            .distinctBy { it.fid }
            .let { list ->
                if (target.isTv) {
                    MediaParser.deduplicateTvEpisodes(list)
                        .sortedWith(compareBy<MediaFile>({ it.season ?: 1 }, { it.episode ?: 0 }, { it.name.lowercase() }))
                } else {
                    list.sortedByDescending { it.size }
                }
            }
        val combinedSubs = (target.subtitles + src.subtitles).distinctBy { it.fid }
        val distinctSeasons = combinedFiles.mapNotNull { it.season }.distinct().size
        val mergedTitle = if (target.isTv && distinctSeasons >= 2 && bestMeta != null && bestMeta.title.isNotBlank()) {
            metadata.stripSeasonSuffix(bestMeta.title).ifBlank { target.title }
        } else if (preferSrcMeta && bestMeta != null && bestMeta.title.isNotBlank()) {
            bestMeta.title
        } else {
            target.title
        }
        val mergedYear = if (target.isTv) {
            listOfNotNull(target.year, src.year).minOrNull() ?: target.year
        } else {
            bestMeta?.year ?: target.year
        }
        // H26：合并时保留文件夹显式指定的归类（任一侧归属的勾选目录带归类即采用，取最具体目录），
        // 避免被另一侧的自动归类吞掉；两侧都没有显式归类时沿用 target 的分类
        val overrideCat = rlExplicitCategoryOverride(target, store.config.scanRoots)
            ?: rlExplicitCategoryOverride(src, store.config.scanRoots)
        return target.copy(
            title = if (target.manualLocked) target.title else mergedTitle,
            year = mergedYear,
            meta = bestMeta,
            coverLocal = bestCoverLocal,
            coverRemote = bestCoverRemote,
            files = combinedFiles,
            defaultFid = combinedFiles.firstOrNull()?.fid ?: target.defaultFid,
            subtitles = combinedSubs,
            defaultSubtitle = combinedSubs.firstOrNull()?.fid ?: target.defaultSubtitle,
            manualLocked = target.manualLocked || src.manualLocked,
            category = overrideCat ?: rlRefineCategoryByGenres(bestMeta, target.category)
        )
    }

    fun enrichMissingPosters() {
        if (isRunning) return
        val currentList = store.library.toMutableList()
        val missingIndices = currentList.indices.filter { idx ->
            val it = currentList[idx]
            if (!ScrapingGuard.canRunLocalScraping(it.provider)) return@filter false
            if (it.manualLocked) return@filter false
            val meta = it.meta
            meta == null || !metadata.isMetaConsistentWithLocal(it, meta) || !store.hasLocalCover(it)
        }
        if (missingIndices.isEmpty()) {
            _state.value = ScanProgressState(
                running = false,
                phase = "done",
                task = "posters",
                message = "全部影视海报已精准匹配"
            )
            return
        }

        scanJob = scope.launch {
            _state.value = ScanProgressState(
                running = true,
                phase = "metadata",
                task = "posters",
                metadataTotal = missingIndices.size,
                metadataDone = 0,
                message = "正在智能校验与补全海报…"
            )
            val matched = AtomicInteger(0)
            val doneCount = AtomicInteger(0)
            val overrideRoots = store.config.scanRoots
            val sem = Semaphore(5)
            val listLock = Mutex()
            try {
                coroutineScope {
                    missingIndices.map { idx ->
                        async {
                            sem.withPermit {
                                val item = listLock.withLock {
                                    val orig = currentList[idx]
                                    val cleaned = if (orig.meta != null && !metadata.isMetaConsistentWithLocal(orig, orig.meta)) {
                                        orig.copy(title = orig.rawTitle.ifBlank { orig.title }, meta = null, coverLocal = "", coverRemote = "")
                                    } else orig
                                    currentList[idx] = cleaned
                                    cleaned
                                }
                                _state.value = _state.value.copy(
                                    message = "正在并发匹配 (${doneCount.get() + 1}/${missingIndices.size})：${item.title}",
                                    currentItem = item.title
                                )
                                val overrideCat = rlExplicitCategoryOverride(item, overrideRoots)
                                val forMatch = if (overrideCat != null) item else item.copy(category = "")
                                val updated = runCatching { metadata.matchAndApply(forMatch) }.getOrNull()
                                val doneNow = doneCount.incrementAndGet()
                                listLock.withLock {
                                    if (updated != null) {
                                        matched.incrementAndGet()
                                        currentList[idx] = updated.copy(
                                            category = overrideCat ?: updated.category.ifBlank { rlRefineCategoryByGenres(updated.meta, item.category) },
                                            rawTitle = updated.rawTitle.ifBlank { item.rawTitle },
                                            title = updated.title.ifBlank { item.title }
                                        )
                                    }
                                    if (doneNow % 5 == 0 || doneNow == missingIndices.size) {
                                        store.setLibrary(currentList.toList())
                                    }
                                }
                                _state.value = _state.value.copy(metadataDone = doneNow)
                            }
                        }
                    }.awaitAll()
                }
                store.setLibrary(currentList.toList())
                _state.value = _state.value.copy(currentItem = "")
                val deduped = mergeDuplicateItemsByMetadata(currentList)
                if (deduped.size != currentList.size) store.setLibrary(deduped)
                val matchedCount = matched.get()
                _state.value = ScanProgressState(
                    running = false,
                    phase = "done",
                    task = "posters",
                    message = if (matchedCount > 0) "已精准校验并补全 $matchedCount 张高清海报" else "海报智能校验完成"
                )
            } catch (_: CancellationException) {
                _state.value = ScanProgressState(running = false, phase = "cancelled", task = "posters", message = "已停止匹配")
            } catch (e: Exception) {
                _state.value = ScanProgressState(
                    running = false,
                    phase = "error",
                    task = "posters",
                    error = e.message.orEmpty(),
                    message = "补全失败：${e.message}"
                )
            }
        }
    }

    /**
     * 静默补抓横版背景图（backdrop）+ TMDB 评分 + 竖版海报兜底：
     * - 对已有元数据但缺少横版背景 / 未用 TMDB 评分的影片，优先豆瓣剧照，失败用 TMDB。
     * - 对「完全没有元数据 / 无竖版海报」的影片（豆瓣/猫眼刮削失败），用 TMDB 建立 meta 并下载竖版海报。
     * 失败静默忽略，不打断用户。
     */
    fun enrichMissingBackdrops() {
        if (isRunning) return
        val hasTmdbKey = metadata.hasTmdbApiKey()
        val omdbKey = OmdbService.getKey(store.appContext).orEmpty()
        val currentList = store.library.toMutableList()
        val needs = currentList.indices.filter { idx ->
            val it = currentList[idx]
            if (!ScrapingGuard.canRunLocalScraping(it.provider)) return@filter false
            if (it.manualLocked) {
                // 手动锁定海报的条目仍可静默补 OMDb 评分（不改海报/片名）
                val m = it.meta
                return@filter omdbKey.isNotBlank() && m != null && !m.omdbChecked &&
                    m.imdbRating.isBlank() && m.rottenTomatoes.isBlank() && m.metacritic.isBlank() &&
                    (m.imdbId.isNotBlank() || (hasTmdbKey && m.tmdbId > 0))
            }
            val meta = it.meta
            if (meta == null) return@filter hasTmdbKey
            val missingCover = !store.hasLocalCover(it)
            val doubanId = meta.doubanId.orEmpty()
            val hasDouban = doubanId.isNotBlank() && !doubanId.startsWith("my_")
            val noBackdrop = if (hasTmdbKey) {
                !metadata.isBackdropFresh(meta.backdropLocal)
            } else {
                meta.backdropLocal.isNullOrBlank()
            }
            val notTmdbRating = hasTmdbKey && meta.source != "tmdb"
            val notV2Poster = !metadata.isPosterFresh(meta.coverLocal) && (hasTmdbKey || missingCover ||
                PosterSourceRouter.classifyContent(
                    category = it.category,
                    isTv = it.isTv,
                    genres = meta.genres,
                    countries = meta.countries,
                    title = meta.title.ifBlank { it.title },
                    originalTitle = meta.originalTitle,
                    altTitle = it.altTitle
                ) != PosterContentKind.CJK_OR_OTHER)
            // H19/v3：无 logo 或旧缓存（v2 及以前，可能含实心黑底）都按 v3 重拉（仅在已配 TMDB Key 时）
            val noLogo = hasTmdbKey && !metadata.isLogoFresh(meta.clearLogoLocal)
            val noIntro = hasTmdbKey && meta.intro.isBlank() && meta.introLang != "none"
            val needOmdb = omdbKey.isNotBlank() && !meta.omdbChecked &&
                meta.imdbRating.isBlank() && meta.rottenTomatoes.isBlank() && meta.metacritic.isBlank() &&
                (meta.imdbId.isNotBlank() || (hasTmdbKey && meta.tmdbId > 0))
            missingCover || ((hasDouban || (hasTmdbKey && meta.tmdbId > 0)) && noBackdrop) || notTmdbRating || notV2Poster || noLogo || noIntro || needOmdb
        }
        if (needs.isEmpty()) return
        scope.launch {
            val sem = Semaphore(4)
            val listLock = Mutex()
            val dirtyCount = AtomicInteger(0)
            try {
                coroutineScope {
                    needs.map { idx ->
                        async {
                            sem.withPermit {
                                val item = listLock.withLock { currentList[idx] }
                                val baseMeta = item.meta ?: MediaMeta()
                                var newMeta = baseMeta

                                if (!item.manualLocked) {
                                    // 1) 用 TMDB 合并请求补齐：审美海报 + 横版背景 + v3 透明 Logo + 简介 + IMDb ID
                                    val enriched = metadata.enrichWithTmdb(item, newMeta)
                                    if (enriched != null) newMeta = enriched

                                    // 1.5) 五源海报路由（Bangumi / TMDB / iTunes / TVmaze / 豆瓣，后三者免 Key）
                                    val fiveSrcItem = metadata.enrichPosterWithFiveSources(
                                        item.copy(
                                            meta = newMeta,
                                            coverLocal = newMeta.coverLocal.ifBlank { item.coverLocal },
                                            coverRemote = newMeta.coverUrl.ifBlank { item.coverRemote }
                                        )
                                    )
                                    fiveSrcItem.meta?.let { newMeta = it }

                                    // 2) 若 TMDB 无背景图且有豆瓣 ID，回退豆瓣横版剧照
                                    val doubanId = newMeta.doubanId.orEmpty()
                                    if (newMeta.backdropLocal.isNullOrBlank() && doubanId.isNotBlank() && !doubanId.startsWith("my_")) {
                                        val bd = metadata.fetchBackdrop(item.copy(meta = newMeta))
                                        if (bd.isNotBlank()) newMeta = newMeta.copy(backdropLocal = bd)
                                    }
                                }

                                // 3) 补齐 OMDb 外部评分（IMDb / 烂番茄 / Metacritic）
                                if (omdbKey.isNotBlank() && !newMeta.omdbChecked &&
                                    newMeta.imdbRating.isBlank() && newMeta.rottenTomatoes.isBlank() && newMeta.metacritic.isBlank()
                                ) {
                                    val rated = runCatching { metadata.enrichWithOmdbRatings(item, newMeta, omdbKey) }.getOrNull()
                                    if (rated != null) newMeta = rated
                                }

                                if (newMeta != item.meta) {
                                    val updated = item.copy(
                                        meta = newMeta,
                                        coverLocal = if (item.manualLocked) item.coverLocal else newMeta.coverLocal.ifBlank { item.coverLocal },
                                        coverRemote = if (item.manualLocked) item.coverRemote else newMeta.coverUrl.ifBlank { item.coverRemote }
                                    )
                                    val n = listLock.withLock {
                                        currentList[idx] = updated
                                        val c = dirtyCount.incrementAndGet()
                                        if (c % 4 == 0) store.setLibrary(currentList.toList())
                                        c
                                    }
                                    if (n == 1) store.setLibrary(currentList.toList())
                                }
                            }
                        }
                    }.awaitAll()
                }
                if (dirtyCount.get() > 0) {
                    store.setLibrary(currentList.toList())
                }
            } catch (_: CancellationException) {
                // 静默
            } catch (e: Exception) {
                Log.w("QuarkBoxScan", "补抓背景图/评分失败: ${e.message}")
            }
        }
    }

    /** 设置页「补齐缺失评分」：重置空的 omdbChecked 后并发补查全库 OMDb 评分。 */
    fun enrichMissingOmdbRatings() {
        if (isRunning) return
        val omdbKey = OmdbService.getKey(store.appContext).orEmpty()
        if (omdbKey.isBlank()) {
            _state.value = ScanProgressState(
                running = false,
                phase = "error",
                task = "omdb",
                message = "请先设置 OMDb API Key"
            )
            return
        }
        store.resetEmptyOmdbChecks()
        val currentList = store.library.toMutableList()
        val needs = currentList.indices.filter { idx ->
            val it = currentList[idx]
            if (!ScrapingGuard.canRunLocalScraping(it.provider)) return@filter false
            val m = it.meta ?: return@filter false
            m.imdbRating.isBlank() && m.rottenTomatoes.isBlank() && m.metacritic.isBlank() &&
                (m.imdbId.isNotBlank() || m.tmdbId > 0)
        }
        if (needs.isEmpty()) {
            _state.value = ScanProgressState(
                running = false,
                phase = "done",
                task = "omdb",
                message = "全部影视均已有外部评分"
            )
            return
        }
        scanJob = scope.launch {
            _state.value = ScanProgressState(
                running = true,
                phase = "metadata",
                task = "omdb",
                metadataTotal = needs.size,
                metadataDone = 0,
                message = "正在补齐 OMDb 外部评分…"
            )
            val sem = Semaphore(4)
            val listLock = Mutex()
            val doneCount = AtomicInteger(0)
            val hitCount = AtomicInteger(0)
            try {
                coroutineScope {
                    needs.map { idx ->
                        async {
                            sem.withPermit {
                                val item = listLock.withLock { currentList[idx] }
                                val m = item.meta ?: return@withPermit
                                val rated = runCatching { metadata.enrichWithOmdbRatings(item, m, omdbKey) }.getOrNull()
                                val doneNow = doneCount.incrementAndGet()
                                listLock.withLock {
                                    if (rated != null && rated != m) {
                                        currentList[idx] = item.copy(meta = rated)
                                        if (rated.imdbRating.isNotBlank() || rated.rottenTomatoes.isNotBlank() || rated.metacritic.isNotBlank()) {
                                            hitCount.incrementAndGet()
                                        }
                                        if (doneNow % 4 == 0 || doneNow == needs.size) {
                                            store.setLibrary(currentList.toList())
                                        }
                                    }
                                }
                                _state.value = _state.value.copy(
                                    metadataDone = doneNow,
                                    currentItem = item.title,
                                    message = "正在补齐评分 ($doneNow/${needs.size})：${item.title}"
                                )
                            }
                        }
                    }.awaitAll()
                }
                store.setLibrary(currentList.toList())
                _state.value = ScanProgressState(
                    running = false,
                    phase = "done",
                    task = "omdb",
                    message = "评分补齐完成：命中 ${hitCount.get()} / ${needs.size} 部"
                )
            } catch (_: CancellationException) {
                _state.value = ScanProgressState(running = false, phase = "cancelled", task = "omdb", message = "已停止补齐评分")
            } catch (e: Exception) {
                _state.value = ScanProgressState(
                    running = false,
                    phase = "error",
                    task = "omdb",
                    error = e.message.orEmpty(),
                    message = "补齐评分失败：${e.message}"
                )
            }
        }
    }

    private suspend fun walkDir(
        provider: String,
        fid: String,
        prefix: String,
        visited: MutableSet<String>,
        videos: MutableList<QuarkFileEntry>,
        subs: MutableList<QuarkFileEntry>,
        root: ScanRoot? = null,
        rootOfVideo: MutableMap<String, ScanRoot>? = null
    ) {
        val vKey = "$provider:$fid"
        if (!visited.add(vKey)) return
        // H26：目录队列真实计数：每开始列一个目录 dirsDone+1（未知的待列目录数只做估算不下发），
        // 用于分类行「正在同步 N%」；只在扫描阶段刷新。
        val webDavId = parseWebDavRecordId(provider)
        val smbId = parseSmbRecordId(provider)
        val entries = try {
            when {
                webDavId != null -> webDav.listDir(webDavId, fid)
                smbId != null -> smb.listDir(smbId, fid)
                provider.equals("115", ignoreCase = true) -> netdisk115.listDir(fid)
                else -> quark.listDir(fid)
            }
        } catch (e: QuarkAuthException) {
            throw e
        } catch (e: Netdisk115AuthException) {
            throw e
        } catch (e: WebDavAuthException) {
            throw e
        } catch (e: SmbAuthException) {
            throw e
        } catch (_: Exception) {
            return
        }

        val provTag = when {
            webDavId != null -> "[WebDAV] "
            smbId != null -> "[SMB] "
            provider.equals("115", ignoreCase = true) -> "[115] "
            else -> ""
        }
        // H26：目录队列真实计数：出队当前目录（已列 +1，待列 -1），并入队它直接包含的子目录数。
        // 比例 = 已列 / (已列 + 待列)，是真实的「列目录进度」，不伪造。
        val doneNow = _state.value.dirsDone + 1
        val pendingNow = (_state.value.dirsPending - 1 + entries.count { it.isDir }).coerceAtLeast(0)
        _state.value = _state.value.copy(dirsDone = doneNow, dirsPending = pendingNow)
        for (e in entries) {
            val fullPath = if ((webDavId != null || smbId != null) && e.path.startsWith("/")) e.path else "$prefix/${e.name}"
            val withPath = e.copy(path = fullPath, provider = provider)
            when {
                e.isDir -> {
                    _state.value = _state.value.copy(
                        message = "正在扫描${provTag}目录：${e.name}",
                        currentItem = e.name
                    )
                    walkDir(provider, e.fid, fullPath, visited, videos, subs, root, rootOfVideo)
                }
                MediaParser.isVideo(e.name) -> {
                    videos.add(withPath)
                    if (root != null && rootOfVideo != null && e.fid.isNotBlank()) rootOfVideo[e.fid] = root
                    if (videos.size == 1 || videos.size % 5 == 0) {
                        _state.value = _state.value.copy(filesFound = videos.size)
                    }
                }
                MediaParser.isSubtitle(e.name) -> {
                    subs.add(withPath)
                }
            }
        }
    }
}

/** H26：条目是否归属于任一已勾选目录（同 provider 且文件路径位于该目录下） */
private fun rlItemUnderAnyRoot(item: MediaItem, roots: List<ScanRoot>): Boolean = roots.any { root ->
    val prov = root.provider.ifBlank { "quark" }
    if (!item.provider.equals(prov, ignoreCase = true)) return@any false
    val prefix = if (root.path == "/" || root.path.isBlank()) "/" else root.path.trimEnd('/') + "/"
    item.files.any { f ->
        f.provider.equals(prov, ignoreCase = true) &&
            (prefix == "/" || f.path == root.path || f.path.startsWith(prefix))
    } || (prefix != "/" && item.sourcePath.startsWith(prefix))
}

/**
 * H26：按元数据类型细化分类（与刮削 applySearchResult 同一规则：动画→动漫、纪录→纪录片、综艺→综艺），
 * 没有类型线索时用兜底分类。用于「无文件夹显式归类」时重建分类，避免旧覆盖值残留。
 */
internal fun rlRefineCategoryByGenres(meta: MediaMeta?, fallback: String): String = when {
    meta?.genres?.any { it.contains("动画") || it.contains("动漫") } == true -> "anime"
    meta?.genres?.any { it.contains("纪录") } == true -> "documentary"
    meta?.genres?.any { it.contains("真人秀") || it.contains("脱口秀") || it.contains("综艺") } == true -> "variety"
    else -> fallback
}

/**
 * H26：条目所属的勾选目录若显式指定了归类（电影/剧集/动漫），返回该归类（多个命中取路径最具体的目录）；
 * 没有显式指定（全部为自动识别）返回 null。用于刮削 / 补全 / 修复 / 去重合并后保留用户的文件夹归类。
 */
internal fun rlExplicitCategoryOverride(item: MediaItem, roots: List<ScanRoot>): String? =
    roots.asSequence()
        .filter { it.category.isNotBlank() && rlItemUnderAnyRoot(item, listOf(it)) }
        .maxByOrNull { it.path.length }
        ?.category

/** H26：扫描用的真实目录名（取路径末段；根目录用 root.name） */
internal fun rlRootNameForScan(root: ScanRoot): String {
    val trimmed = root.path.trimEnd('/')
    val last = trimmed.substringAfterLast('/').trim()
    return last.ifBlank { root.name.ifBlank { "全部文件" } }
}
