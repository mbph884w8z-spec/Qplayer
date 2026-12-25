package com.quarkbox.app.data

/**
 * 纯 Kotlin 来源聚合与排序仓库（不依赖 Android Context，便于 JVM 单元测试）。
 *
 * - 资源库网格固定顺序：夸克 → 115 → SMB → WebDAV → 各 Emby；
 * - 未真实连接（status != "connected"）的 SMB / WebDAV / Emby 记录一律不展示；
 * - 首页来源胶囊将全部自建来源聚合为单一「自建片库」项，各 Emby 服务器独立成项。
 */
object SourceRepository {

    fun buildConfiguredSources(
        config: AppConfig,
        quarkLoggedIn: Boolean,
        net115LoggedIn: Boolean
    ): List<Source> = buildList {
        val quarkRoots = config.scanRoots.filter { it.provider.equals("quark", true) }
        val net115Roots = config.scanRoots.filter { it.provider.equals("115", true) }

        if (quarkLoggedIn || quarkRoots.isNotEmpty()) {
            add(
                Source(
                    id = "source:quark",
                    type = SourceType.LOCAL_QUARK,
                    name = config.sourceAliases["quark"]?.takeIf { it.isNotBlank() } ?: "夸克网盘",
                    enabled = quarkLoggedIn
                )
            )
        }

        if (net115LoggedIn || net115Roots.isNotEmpty()) {
            add(
                Source(
                    id = "source:115",
                    type = SourceType.LOCAL_115,
                    name = config.sourceAliases["115"]?.takeIf { it.isNotBlank() } ?: "115 网盘",
                    enabled = net115LoggedIn
                )
            )
        }

        config.sources
            .filter { it.status.equals("connected", ignoreCase = true) }
            .forEach { rec ->
                val type = when (rec.type.lowercase()) {
                    "smb" -> SourceType.SMB
                    "webdav" -> SourceType.WEBDAV
                    "emby" -> SourceType.EMBY
                    else -> null
                } ?: return@forEach

                val defaultName = when (type) {
                    SourceType.SMB -> "NAS 共享"
                    SourceType.WEBDAV -> "WebDAV"
                    SourceType.EMBY -> "Emby"
                    SourceType.LOCAL_QUARK -> "夸克网盘"
                    SourceType.LOCAL_115 -> "115 网盘"
                }

                add(
                    Source(
                        id = "source:rec:${rec.id}",
                        type = type,
                        name = rec.name.ifBlank { defaultName },
                        enabled = true,
                        serverId = rec.id
                    )
                )
            }
    }.sortedBy { sourceGridOrderRank(it.type) }

    fun buildSwitchableHomeSources(
        config: AppConfig,
        quarkLoggedIn: Boolean,
        net115LoggedIn: Boolean
    ): List<Source> {
        val configured = buildConfiguredSources(config, quarkLoggedIn, net115LoggedIn)
        val hasSelfBuilt = configured.any { it.type != SourceType.EMBY }
        val embySources = configured.filter { it.type == SourceType.EMBY && it.enabled }

        return buildList {
            if (hasSelfBuilt || embySources.isEmpty()) {
                add(
                    Source(
                        id = LOCAL_LIBRARY_SOURCE_ID,
                        type = SourceType.LOCAL_QUARK,
                        name = "自建片库",
                        enabled = true
                    )
                )
            }
            embySources.forEach { s ->
                add(
                    Source(
                        id = "emby:${s.serverId}",
                        type = SourceType.EMBY,
                        name = s.name,
                        enabled = true,
                        serverId = s.serverId
                    )
                )
            }
        }
    }

    fun shouldShowSourceCapsule(switchableSources: List<Source>): Boolean =
        switchableSources.size > 1

    fun resolveActiveSourceId(
        savedActiveId: String,
        switchableSources: List<Source>
    ): String {
        if (switchableSources.any { it.id == savedActiveId }) {
            return savedActiveId
        }
        return switchableSources.firstOrNull()?.id ?: LOCAL_LIBRARY_SOURCE_ID
    }

    fun computeGridColumns(
        availableWidthDp: Float,
        cardWidthDp: Float,
        gapDp: Float
    ): Int {
        if (cardWidthDp <= 0f) return 1
        return ((availableWidthDp + gapDp) / (cardWidthDp + gapDp)).toInt().coerceAtLeast(1)
    }
}
