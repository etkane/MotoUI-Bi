package io.github.bicang.mototweaklite

import android.util.Log
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import de.robv.android.xposed.XposedHelpers

/**
 * 桌面相关功能（作用在 com.motorola.launcher3 进程）：
 *  1. 桌面网格行列  2. 底部 Dock 图标数  3. 小部件自由缩放
 * 数值每次回调都从共享设置读取，改设置后让桌面重建即可生效。
 * 所有 Hook 用 runCatching 包裹，单个功能失败不会拖垮桌面。
 */
object LauncherHooker : YukiBaseHooker() {

    private const val TAG = "MotoTweakLite"

    override fun onHook() {
        hookGrid()
        hookDeviceProfile()
        hookWidgetResize()
    }

    /** 1+2：改 InvariantDeviceProfile 构造后的实例 */
    private fun hookGrid() {
        runCatching {
            findClass("com.android.launcher3.InvariantDeviceProfile").hook {
                injectMember {
                    constructor { paramCount = 1 }
                    afterHook {
                        runCatching {
                            val profile = instance
                            applyGrid(profile)
                            Log.i(TAG, "GRID_OK: ${Config.columns()}x${Config.rows()} dock=${Config.dock()}")
                        }.onFailure { Log.w(TAG, "grid apply failed", it) }
                    }
                }
            }
            Log.i(TAG, "GRID_HOOKED: InvariantDeviceProfile")
        }.onFailure { Log.w(TAG, "could not hook InvariantDeviceProfile", it) }
    }

    /**
     * 2b：DeviceProfile(13 参数) 构造 —— 网格真正生效的关键。
     * before 写进 args[1] 让构造函数按新网格算尺寸；after 在最终实例上再覆盖一遍。
     */
    private fun hookDeviceProfile() {
        runCatching {
            findClass("com.android.launcher3.DeviceProfile").hook {
                injectMember {
                    constructor { paramCount = 13 }
                    beforeHook {
                        runCatching {
                            if (args.size < 2) return@runCatching
                            val inv = args[1] ?: return@runCatching
                            applyGrid(inv)
                        }.onFailure { Log.w(TAG, "deviceprofile before failed", it) }
                    }
                    afterHook {
                        runCatching {
                            applyGrid(instance)
                            Log.i(TAG, "DEVICE_PROFILE_OK: ${Config.columns()}x${Config.rows()} dock=${Config.dock()}")
                        }.onFailure { Log.w(TAG, "deviceprofile after failed", it) }
                    }
                }
            }
            Log.i(TAG, "DEVICE_PROFILE_HOOKED: DeviceProfile(13)")
        }.onFailure { Log.w(TAG, "could not hook DeviceProfile(13)", it) }
    }

    /** 统一设置网格/Dock 字段（忽略不存在的可选字段） */
    private fun applyGrid(target: Any) {
        val c = Config.columns()
        val r = Config.rows()
        val d = Config.dock()
        XposedHelpers.setIntField(target, "numColumns", c)
        XposedHelpers.setIntField(target, "numRows", r)
        XposedHelpers.setIntField(target, "numShownHotseatIcons", d)
        runCatching { XposedHelpers.setIntField(target, "numHotseatIcons", d) }
        runCatching {
            val db = XposedHelpers.getIntField(target, "numDatabaseHotseatIcons")
            if (db < d) XposedHelpers.setIntField(target, "numDatabaseHotseatIcons", d)
        }
    }

    /** 3：小部件自由缩放 */
    private fun hookWidgetResize() {
        runCatching {
            findClass("com.android.launcher3.AppWidgetResizeFrame").hook {
                injectMember {
                    method { name = "setupForWidget"; paramCount = 3 }
                    afterHook {
                        runCatching {
                            if (!Config.widgetResize()) return@runCatching
                            val frame = instance
                            val cellLayout = XposedHelpers.getObjectField(frame, "mCellLayout")
                            val cx = XposedHelpers.callMethod(cellLayout, "getCountX") as? Int ?: return@runCatching
                            val cy = XposedHelpers.callMethod(cellLayout, "getCountY") as? Int ?: return@runCatching
                            XposedHelpers.setIntField(frame, "mMinHSpan", 1)
                            XposedHelpers.setIntField(frame, "mMaxHSpan", cx)
                            XposedHelpers.setIntField(frame, "mMinVSpan", 1)
                            XposedHelpers.setIntField(frame, "mMaxVSpan", cy)
                            XposedHelpers.setBooleanField(frame, "mHorizontalResizeActive", true)
                            XposedHelpers.setBooleanField(frame, "mVerticalResizeActive", true)
                            val handles = runCatching {
                                XposedHelpers.getObjectField(frame, "mDragHandles") as? Array<*>
                            }.getOrNull()
                            handles?.forEach { (it as? android.view.View)?.visibility = android.view.View.VISIBLE }
                            Log.i(TAG, "WIDGET_OK: resize ${cx}x$cy")
                        }.onFailure { Log.w(TAG, "widget resize apply failed", it) }
                    }
                }
            }
            Log.i(TAG, "WIDGET_HOOKED: AppWidgetResizeFrame")
        }.onFailure { Log.w(TAG, "could not hook AppWidgetResizeFrame", it) }
    }
}
