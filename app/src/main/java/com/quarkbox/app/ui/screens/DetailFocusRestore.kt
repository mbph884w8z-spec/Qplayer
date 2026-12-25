package com.quarkbox.app.ui.screens

/**
 * Pure JVM-testable encoding/decoding of the exact entry that opened MediaDetailScreen,
 * so closing the Detail overlay restores focus directly to the original poster/Hero
 * without confusing two rows that share the same item ID (e.g. "电影" vs "4K / HDR").
 */
object DetailFocusRestore {
    const val HERO_TOKEN = "__HERO__"

    fun forHero(): String = HERO_TOKEN
    fun forRecent(itemId: String): String = "recent:$itemId"
    fun forCategory(rowTitle: String, itemId: String): String = "cat:$rowTitle:$itemId"
    fun forWall(itemId: String): String = "wall:$itemId"
    fun forEmbyRow(viewId: String, itemId: String): String = "emby_row:$viewId:$itemId"
    fun forEmbyResume(itemId: String): String = "emby_resume:$itemId"

    fun isHero(token: String?): Boolean = token == HERO_TOKEN

    fun matchRecent(token: String?): String? =
        token?.takeIf { it.startsWith("recent:") }?.removePrefix("recent:")?.takeIf { it.isNotBlank() }

    fun matchCategory(token: String?, rowTitle: String): String? {
        val prefix = "cat:$rowTitle:"
        return token?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.isNotBlank() }
    }

    fun matchWall(token: String?): String? =
        token?.takeIf { it.startsWith("wall:") }?.removePrefix("wall:")?.takeIf { it.isNotBlank() }

    fun matchEmbyRow(token: String?, viewId: String): String? {
        val prefix = "emby_row:$viewId:"
        return token?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.isNotBlank() }
    }

    fun matchEmbyResume(token: String?): String? =
        token?.takeIf { it.startsWith("emby_resume:") }?.removePrefix("emby_resume:")?.takeIf { it.isNotBlank() }

    fun extractItemId(token: String?): String? {
        if (token.isNullOrBlank() || token == HERO_TOKEN) return null
        return when {
            token.startsWith("recent:") -> token.removePrefix("recent:")
            token.startsWith("wall:") -> token.removePrefix("wall:")
            token.startsWith("emby_resume:") -> token.removePrefix("emby_resume:")
            token.startsWith("cat:") -> token.removePrefix("cat:").substringAfter(':', "")
            token.startsWith("emby_row:") -> token.removePrefix("emby_row:").substringAfter(':', "")
            else -> token
        }.takeIf { it.isNotBlank() }
    }
}
