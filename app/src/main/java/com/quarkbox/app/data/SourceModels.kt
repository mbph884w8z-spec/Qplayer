package com.quarkbox.app.data

/** 自建片库聚合来源 ID（夸克 / 115 / SMB / WebDAV 统一归入首页「自建片库」视角）。 */
const val LOCAL_LIBRARY_SOURCE_ID = "local"

enum class SourceType {
    LOCAL_QUARK,
    LOCAL_115,
    SMB,
    WEBDAV,
    EMBY
}

data class Source(
    val id: String,
    val type: SourceType,
    val name: String,
    val enabled: Boolean = true,
    val serverId: String = ""
)

data class CurrentSourceState(
    val activeSourceId: String = LOCAL_LIBRARY_SOURCE_ID
)

/** 资源库网格固定排序权重：夸克 → 115 → SMB → WebDAV → 各 Emby。 */
fun sourceGridOrderRank(type: SourceType): Int = when (type) {
    SourceType.LOCAL_QUARK -> 0
    SourceType.LOCAL_115 -> 1
    SourceType.SMB -> 2
    SourceType.WEBDAV -> 3
    SourceType.EMBY -> 4
}

fun webDavProviderKey(recordId: String): String = "webdav:$recordId"

fun parseWebDavRecordId(provider: String): String? =
    if (provider.startsWith("webdav:", ignoreCase = true)) {
        provider.substringAfter(":").takeIf { it.isNotBlank() }
    } else null

fun smbProviderKey(recordId: String): String = "smb:$recordId"

fun parseSmbRecordId(provider: String): String? =
    if (provider.startsWith("smb:", ignoreCase = true)) {
        provider.substringAfter(":").takeIf { it.isNotBlank() }
    } else null

fun embySourceId(recordId: String): String = "emby:$recordId"

fun parseEmbyRecordId(sourceOrProvider: String): String? =
    if (sourceOrProvider.startsWith("emby:", ignoreCase = true)) {
        sourceOrProvider.substringAfter(":").takeIf { it.isNotBlank() }
    } else null

fun sourceTypeFromProvider(provider: String): SourceType = when {
    parseEmbyRecordId(provider) != null -> SourceType.EMBY
    parseWebDavRecordId(provider) != null -> SourceType.WEBDAV
    parseSmbRecordId(provider) != null -> SourceType.SMB
    provider.equals("115", ignoreCase = true) -> SourceType.LOCAL_115
    else -> SourceType.LOCAL_QUARK
}
