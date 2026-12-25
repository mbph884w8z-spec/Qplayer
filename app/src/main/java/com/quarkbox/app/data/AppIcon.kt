package com.quarkbox.app.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.quarkbox.app.R

/**
 * 十二款应用图标（入口 = 独立启动 Activity 子类）。
 *
 * 入口方案说明：application 层声明过 android:banner，且 activity-alias 无法覆盖
 * android:banner，因此每款图标对应一个薄启动 Activity（LauncherEntryActivity 子类，
 * 不带界面，启动后立即转交 MainActivity 并结束），各自带 android:icon + android:banner
 * + MAIN/LAUNCHER + MAIN/LEANBACK_LAUNCHER，任一时刻只启用一个，其余 enabled=false；
 * MainActivity 本身不带启动入口。界面始终运行在不受切换影响的 MainActivity 上，
 * 因此切换图标不会结束前台 Activity、不重启应用、不丢页面状态。
 */
enum class AppIcon(
    val id: String,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
    @DrawableRes val bannerRes: Int,
    val launcherClass: String,
    val darkRow: Boolean
) {
    GOLD("gold", R.string.icon_gold, R.mipmap.ic_launcher_gold, R.drawable.banner_gold, "com.quarkbox.app.launcher.LauncherGold", true),
    OCEAN("ocean", R.string.icon_ocean, R.mipmap.ic_launcher_ocean, R.drawable.banner_ocean, "com.quarkbox.app.launcher.LauncherOcean", true),
    RED("red", R.string.icon_red, R.mipmap.ic_launcher_red, R.drawable.banner_red, "com.quarkbox.app.launcher.LauncherRed", true),
    GRAPHITE("graphite", R.string.icon_graphite, R.mipmap.ic_launcher_graphite, R.drawable.banner_graphite, "com.quarkbox.app.launcher.LauncherGraphite", true),
    VIOLET("violet", R.string.icon_violet, R.mipmap.ic_launcher_violet, R.drawable.banner_violet, "com.quarkbox.app.launcher.LauncherViolet", true),
    AMBER("amber", R.string.icon_amber, R.mipmap.ic_launcher_amber, R.drawable.banner_amber, "com.quarkbox.app.launcher.LauncherAmber", true),
    MINT("mint", R.string.icon_mint, R.mipmap.ic_launcher_mint, R.drawable.banner_mint, "com.quarkbox.app.launcher.LauncherMint", true),
    GOLD_WHITE("gold_white", R.string.icon_gold, R.mipmap.ic_launcher_gold_white, R.drawable.banner_gold_white, "com.quarkbox.app.launcher.LauncherGoldWhite", false),
    OCEAN_WHITE("ocean_white", R.string.icon_ocean, R.mipmap.ic_launcher_ocean_white, R.drawable.banner_ocean_white, "com.quarkbox.app.launcher.LauncherOceanWhite", false),
    GRAPHITE_WHITE("graphite_white", R.string.icon_graphite, R.mipmap.ic_launcher_graphite_white, R.drawable.banner_graphite_white, "com.quarkbox.app.launcher.LauncherGraphiteWhite", false),
    VIOLET_WHITE("violet_white", R.string.icon_violet, R.mipmap.ic_launcher_violet_white, R.drawable.banner_violet_white, "com.quarkbox.app.launcher.LauncherVioletWhite", false),
    YELLOW_WHITE("yellow_white", R.string.icon_yellow, R.mipmap.ic_launcher_yellow_white, R.drawable.banner_yellow_white, "com.quarkbox.app.launcher.LauncherYellowWhite", false);

    companion object {
        val DEFAULT: AppIcon = GRAPHITE_WHITE

        val darkRowIcons: List<AppIcon> = entries.filter { it.darkRow }
        val whiteRowIcons: List<AppIcon> = entries.filter { !it.darkRow }

        /** 未知 / 空值一律回落默认款（首次安装与升级缺字段都走这里，不重置已选值）。 */
        fun fromId(id: String?): AppIcon = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** 启用目标图标入口、禁用其余十一个；DONT_KILL_APP 不重启应用、不丢页面状态。
 *  必须先启用目标组件再禁用旧组件，避免切换瞬间出现 0 个可用启动入口导致桌面丢失/缓存异常。 */
object AppIconManager {

    private fun isEffectivelyEnabled(pm: PackageManager, packageName: String, entry: AppIcon): Boolean {
        val component = ComponentName(packageName, entry.launcherClass)
        return when (pm.getComponentEnabledSetting(component)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> entry == AppIcon.DEFAULT
        }
    }

    fun apply(context: Context, icon: AppIcon) {
        val pm = context.packageManager
        val pkg = context.packageName
        // 1. 先启用目标启动入口
        if (!isEffectivelyEnabled(pm, pkg, icon)) {
            pm.setComponentEnabledSetting(
                ComponentName(pkg, icon.launcherClass),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        // 2. 再禁用其余十一个入口
        for (entry in AppIcon.entries) {
            if (entry == icon) continue
            if (isEffectivelyEnabled(pm, pkg, entry)) {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, entry.launcherClass),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }

    /** 启动时按持久化值做一次幂等校正：首次安装 → graphite_white；已选过 → 保持原选择。 */
    fun reconcile(context: Context, savedId: String?) {
        apply(context, AppIcon.fromId(savedId))
    }
}
