package com.quarkbox.app.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.quarkbox.app.MainActivity

/**
 * 十二个应用图标启动入口的公共薄基类：不绘制任何界面，只把启动请求转交给 MainActivity 后立即结束。
 *
 * 这样切换图标时只启用/禁用这些入口组件，前台真正承载页面的 MainActivity 不受影响，
 * 不会重启应用、不丢页面状态（若把界面直接放在被禁用的入口组件上，系统会强制结束该 Activity）。
 */
abstract class LauncherEntryActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        startActivity(intent)
        finish()
        overridePendingTransition(0, 0)
    }
}
