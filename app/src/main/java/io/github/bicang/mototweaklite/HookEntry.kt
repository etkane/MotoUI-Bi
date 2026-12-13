package io.github.bicang.mototweaklite

import android.util.Log
import com.highcapable.yukihookapi.YukiHookAPI
import com.highcapable.yukihookapi.annotation.xposed.InjectYukiHookWithXposed
import com.highcapable.yukihookapi.hook.xposed.proxy.IYukiHookXposedInit

/**
 * MotoTweakLite 模块入口。
 * 当前功能：桌面网格行列 / Dock 数量 / 小部件自由缩放 + 状态栏电池样式。
 * 设置值通过共享 prefs 从设置界面传入，每次 Hook 回调都重新读取。
 * 验证日志 tag：MotoTweakLite
 */
@InjectYukiHookWithXposed(modulePackageName = "io.github.bicang.mototweaklite")
object HookEntry : IYukiHookXposedInit {

    private const val TAG = "MotoTweakLite"
    private const val LAUNCHER = "com.motorola.launcher3"
    private const val SYSTEMUI = "com.android.systemui"

    override fun onInit() {
        YukiHookAPI.configs { isDebug = true }
    }

    override fun onHook() {
        Log.i(TAG, "===== onHook() entered =====")
        YukiHookAPI.encase {
            // 桌面进程：网格 / Dock / 小部件
            loadApp(name = LAUNCHER) {
                Log.i(TAG, "LAUNCHER loaded, process=$processName")
                Config.hookPrefs = runCatching { prefs(Config.PREFS_NAME) }.getOrNull()
                Log.i(TAG, "CONFIG: cols=${Config.columns()} rows=${Config.rows()} dock=${Config.dock()} widget=${Config.widgetResize()}")
                runCatching { loadHooker(LauncherHooker) }.onFailure {
                    Log.w(TAG, "LauncherHooker failed", it)
                }
            }
            // 状态栏进程：电池样式
            loadApp(name = SYSTEMUI) {
                Log.i(TAG, "SYSTEMUI loaded, process=$processName")
                Config.hookPrefs = runCatching { prefs(Config.PREFS_NAME) }.getOrNull()
                Log.i(TAG, "CONFIG: battery=${Config.battery()}")
                runCatching { loadHooker(BatteryHooker) }.onFailure {
                    Log.w(TAG, "BatteryHooker failed", it)
                }
            }
        }
    }
}
