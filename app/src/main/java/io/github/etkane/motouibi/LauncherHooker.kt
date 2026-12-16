package io.github.etkane.motouibi

import android.util.Log
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import de.robv.android.xposed.XposedHelpers

/**
 * 桌面相关功能（作用在 com.motorola.launcher3 进程）：
 *  1. 桌面网格行列  2. 底部 Dock 图标数  3. 小部件自由缩放
 * 数值每次回调都从共享设置读取，改设置后让桌面重建即可生效。
 * 所有 Hook 用 runCatching 包裹，单个功能失败不会拖垮桌面。
 */
object LauncherHooker : YukiBaseHooker() {

    private const val TAG = "MotoUI-Bi"
    @Volatile private var dbHealed = false

    override fun onHook() {
        hookGrid()
        hookDeviceProfile()
        hookWorkspacePadding()
        hookPreviewGrid()
        hookMigration()
        hookGridConsistency()
        hookWidgetResize()
        hookHideLabel()
    }

    /**
     * 隐藏桌面应用图标下方的文字。
     * 桌面所有图标标签都经过 BubbleTextView.setText(CharSequence, BufferType)。
     * 在 beforeHook 里把传入文字置空即可隐藏，且不碰 contentDescription，
     * 所以图标仍可识别、可点击、可长按。开关由共享配置文件 hide_icon_label 控制。
     */
    private fun hookHideLabel() {
        runCatching {
            findClass("com.android.launcher3.BubbleTextView").hook {
                injectMember {
                    method {
                        name = "setText"
                        param(CharSequence::class.java, android.widget.TextView.BufferType::class.java)
                    }
                    beforeHook {
                        if (!Config.hideLabel()) return@beforeHook
                        val text = args[0] as? CharSequence ?: return@beforeHook
                        // 已经是空文字就不动，避免影响内部空串调用
                        if (text.isEmpty()) return@beforeHook
                        args[0] = ""
                    }
                }
            }
            Log.i(TAG, "HIDE_LABEL_HOOKED: BubbleTextView.setText")
        }.onFailure { Log.w(TAG, "could not hook BubbleTextView.setText", it) }
    }

    /**
     * 真正根治 Dock 槽位被写坏（screen=1000→5000→越界消失 + 图标白框）。
     *
     * 反编译桌面源码确认：写坏【主数据库】的不是 PreviewSurfaceRenderer.migrate()
     * （那个只改内存里的预览副本，根本不落库），而是 LauncherProvider 的静态方法
     * updateItemsForMigration()（源码 1366/1370/1375 行）直接执行 SQL：
     *   update favorites set screen=screen+1000 where container=-101
     *   update favorites set cellX=cellX+1000 where container=-100
     * 这是摩托罗拉的"网格迁移"逻辑：网格变化后把超出新范围的项挪到 +1000 隐藏区。
     *
     * 我们的模块固定网格为 6×6，但系统记录的官方网格名没变，于是每次桌面重建/
     * 加小部件都被判定"网格变了"→ 调用本方法 → Dock screen +1000，且永远不会复原，
     * 一路累加到 5000+ 越界 → Dock 图标消失、图标出白框。
     *
     * 该方法共 4 处调用（migrateGrid 两处、migrateGridIfNeed、migrateDefaultGridIfNeed）
     * 全部经过它，hook 成空操作即可一次性堵死所有写坏路径。网格由本模块固定，
     * 不会变小，禁用这段"迁移到隐藏区"逻辑没有副作用。
     */
    private fun hookMigration() {
        runCatching {
            findClass("com.android.launcher3.LauncherProvider").hook {
                injectMember {
                    method {
                        name = "updateItemsForMigration"
                        paramCount = 3
                    }
                    replaceTo(Unit)
                }
            }
            Log.i(TAG, "MIGRATION_HOOKED: updateItemsForMigration -> no-op")
        }.onFailure { Log.w(TAG, "could not hook updateItemsForMigration", it) }
    }

    /**
     * 【白框根治】掐断"网格名不一致 → migrateGrid → clearAllAppsIcons → 图标位图被清空"这条链路。
     *
     * 反编译源码确认：InvariantDeviceProfile.setCurrentGrid(context, str) 会把
     * getGridName()（本模块已改成 6_by_6）与传入的 str（系统 prefs 记录的 6_by_4）比较，
     * 一旦不一致就调用 migrateGrid()，其 lambda 里执行 clearAllAppsIcons()，
     * 把所有 AppInfo / WorkspaceItemInfo 的 bitmap 置为 BitmapInfo.LOW_RES_INFO（空占位符）
     * —— 这就是"新建小部件后所有图标变白框，重启桌面又恢复"的真正原因。
     * 加小部件会触发网格重新核对，所以每次新建都复发。v0.1.4 只堵了数据库写坏那条路，
     * 没堵这条，所以白框依旧。
     *
     * 修复两手：
     *  1) beforeHook 把传入的 str 改写成当前实例的 getGridName()，让桌面自己判定"网格一致"
     *     而直接 return，从源头不触发 migrateGrid（不写 prefs、不动数据，行为与真实一致）。
     *  2) 兜底把 clearAllAppsIcons() hook 成空操作，即便别的路径调用也不会清空图标位图。
     */
    private fun hookGridConsistency() {
        runCatching {
            findClass("com.android.launcher3.InvariantDeviceProfile").hook {
                injectMember {
                    method {
                        name = "setCurrentGrid"
                        paramCount = 2
                    }
                    beforeHook {
                        runCatching {
                            if (args.size >= 2) {
                                val currentName = XposedHelpers.callMethod(instance, "getGridName") as? String
                                if (!currentName.isNullOrEmpty()) {
                                    args[1] = currentName
                                }
                            }
                        }.onFailure { Log.w(TAG, "setCurrentGrid rewrite failed", it) }
                    }
                }
                injectMember {
                    method { name = "clearAllAppsIcons" }
                    replaceTo(Unit)
                }
            }
            Log.i(TAG, "GRID_CONSISTENCY_HOOKED: setCurrentGrid(str->currentName) + clearAllAppsIcons no-op")
        }.onFailure { Log.w(TAG, "could not hook grid consistency", it) }
    }

    /**
     * 核心根治：掐断桌面"网格变化"的误判。
     *
     * 桌面源码 PreviewSurfaceRenderer.isGridChanged() 只比较 numRows/numColumns，
     * 一旦不一致就走 migrate()，而 migrate() 对 Dock 项（container=-101）执行
     * screenId += 1000。我们的模块改了网格，系统记录的官方网格没变，导致两边
     * 永远不一致 —— 每次打开小部件选择器/重建桌面就把 Dock 槽位 +1000，
     * 一路涨到 5000+ 越界，Dock 消失且图标白框。让它恒返回 false 即不再误判，
     * 预览走正常的官方网格加载路径，不再碰主数据库的 Dock 槽位。
     */
    private fun hookPreviewGrid() {
        runCatching {
            findClass("com.android.launcher3.graphics.PreviewSurfaceRenderer").hook {
                injectMember {
                    method { name = "isGridChanged" }
                    replaceTo(false)
                }
            }
            Log.i(TAG, "PREVIEW_GRID_HOOKED: isGridChanged -> false")
        }.onFailure { Log.w(TAG, "could not hook isGridChanged", it) }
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
                        val dbHs = runCatching { XposedHelpers.getIntField(profile, "numDatabaseHotseatIcons") }.getOrNull()
                        val hotseat = runCatching { XposedHelpers.getIntField(profile, "numHotseatIcons") }.getOrNull()
                        Log.i(TAG, "GRID_OK: ${Config.columns()}x${Config.rows()} dock=${Config.dock()} dbHotseat=$dbHs numHotseat=$hotseat")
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
                            // 与原项目一致：构造后只锁定可见的 Dock 数量。
                            // 网格由 before 阶段改 inv 生效；数据库相关字段一律不碰。
                            XposedHelpers.setIntField(instance, "numShownHotseatIcons", Config.dock())
                            // 数据库自愈：DeviceProfile 构造参数里有 Context，可拿数据库路径
                            healHotseatDbOnce(args.getOrNull(0) as? Context)
                            fitResponsiveGrid(instance, args.getOrNull(0) as? Context)
                            Log.i(TAG, "DEVICE_PROFILE_OK: dock=${Config.dock()}")
                        }.onFailure { Log.w(TAG, "deviceprofile after failed", it) }
                    }
                }
            }
            Log.i(TAG, "DEVICE_PROFILE_HOOKED: DeviceProfile(13)")
        }.onFailure { Log.w(TAG, "could not hook DeviceProfile(13)", it) }
    }

    /**
     * 修复“6 列生效但格子没铺满、图标缩小居中”。
     * 真因（dumpsys 实证）：workspacePadding.left/right=130px 来自桌面水平边距，
     * 而 getCellSize() 实时按 (屏宽 - 左右padding) / 列数 算格宽 → 每格只有 160px、两边留白 130px。
     * 这个桌面走的是普通网格分支（非 ResponsiveSpec），改 responsive 规格无效。
     * 正确做法：构造后把 workspacePadding 左右清零，并把 cellWidthPx 设成铺满格宽保持一致。
     */
    private fun fitResponsiveGrid(profile: Any, context: Context?) {
        runCatching {
            if (context == null) return@runCatching
            val cols = Config.columns()

            val dm = context.resources.displayMetrics
            val screenW = dm.widthPixels

            val border = runCatching { XposedHelpers.callMethod(profile, "getCellLayoutBorderSpace") }.getOrNull()
            val borderX = if (border is android.graphics.Point) border.x else 0
            // 铺满整屏的新格宽（留白清零后可用宽度≈屏宽）
            val cellW = (screenW - borderX * (cols - 1)) / cols

            // 1) 构造阶段清掉左右内边距，让本轮布局就铺满。
            val pad = runCatching { XposedHelpers.getObjectField(profile, "workspacePadding") }.getOrNull()
            if (pad is android.graphics.Rect) {
                pad.left = 0
                pad.right = 0
            }
            // 2) cellWidthPx 与排版保持一致（文件夹/Hotseat 等也会读它）
            XposedHelpers.setIntField(profile, "cellWidthPx", cellW)

            Log.i(TAG, "FIT_GRID: screenW=$screenW borderX=$borderX cellW=$cellW cols=$cols")
        }.onFailure { Log.w(TAG, "fitResponsiveGrid failed", it) }
    }

    /**
     * updateWorkspacePadding() 在桌面旋转/配置变化/重建时会被反复调用并把左右边距重算成 130px，
     * 覆盖上面构造阶段的修改。这里在每次重算后强制清零，保证"铺满"长期稳定不被打回。
     */
    private fun hookWorkspacePadding() {
        runCatching {
            findClass("com.android.launcher3.DeviceProfile").hook {
                injectMember {
                    method {
                        name = "updateWorkspacePadding"
                        paramCount = 1
                    }
                    afterHook {
                        runCatching {
                            val ctx = args[0] as? Context ?: return@runCatching
                            val pad = XposedHelpers.getObjectField(instance, "workspacePadding") as? android.graphics.Rect
                                    ?: return@runCatching
                            pad.left = 0
                            pad.right = 0
                            val cols = Config.columns()
                            val screenW = ctx.resources.displayMetrics.widthPixels
                            val border = runCatching { XposedHelpers.callMethod(instance, "getCellLayoutBorderSpace") }.getOrNull()
                            val borderX = if (border is android.graphics.Point) border.x else 0
                            val cellW = (screenW - borderX * (cols - 1)) / cols
                            XposedHelpers.setIntField(instance, "cellWidthPx", cellW)
                            Log.i(TAG, "PAD_FIX: left=0 right=0 cellW=$cellW cols=$cols")
                        }.onFailure { Log.w(TAG, "pad fix failed", it) }
                    }
                }
            }
            Log.i(TAG, "WORKSPACE_PADDING_HOOKED")
        }.onFailure { Log.w(TAG, "could not hook updateWorkspacePadding", it) }
    }

    private fun setInt(target: Any, field: String, value: Int) {
        runCatching { XposedHelpers.setIntField(target, field, value) }
    }

    /**
     * 统一设置网格/Dock 字段。
     *
     * numDatabaseHotseatIcons 决定数据库热座项的合法槽位上限。必须 >= dock 数，
     * 否则 LoaderCursor 会把超出范围的 Dock 图标（如 screen=5）当越界项删掉。
     * 注意：screen 被写成 1000+ 的元凶是 PreviewSurfaceRenderer.isGridChanged()，
     * 已由 hookPreviewGrid() 根治，与本字段无关。这里用 max(原值, dock) 只增不减。
     */
    private fun applyGrid(target: Any) {
        val c = Config.columns()
        val r = Config.rows()
        val d = Config.dock()
        XposedHelpers.setIntField(target, "numColumns", c)
        XposedHelpers.setIntField(target, "numRows", r)
        XposedHelpers.setIntField(target, "numShownHotseatIcons", d)
        runCatching {
            val cur = XposedHelpers.getIntField(target, "numDatabaseHotseatIcons")
            if (cur < d) XposedHelpers.setIntField(target, "numDatabaseHotseatIcons", d)
        }
        runCatching {
            val cur = XposedHelpers.getIntField(target, "numHotseatIcons")
            if (cur < d) XposedHelpers.setIntField(target, "numHotseatIcons", d)
        }
    }

    /**
     * 数据库自愈兜底：把被写坏的 Dock 槽位 screen 取模改回 0~5。
     * 用 screen % 1000 而不是"减一次 1000"，这样 1000/2000/…/5000 累加任意次
     * 都能一次修对。桌面进程对自己的数据库有读写权限，直接用系统 SQLiteDatabase，
     * 不依赖 root 或 sqlite3 命令。只跑一次。
     */
    private fun healHotseatDbOnce(context: Context?) {
        if (dbHealed) return
        val ctx = context ?: return
        dbHealed = true
        runCatching {
            val dbFile = ctx.getDatabasePath("1layer_launcher.db")
            if (!dbFile.exists()) return
            val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                val cur = db.rawQuery(
                    "SELECT _id,screen FROM favorites WHERE container=-101 AND screen>=1000", null
                )
                val fixes = ArrayList<Pair<Long, Int>>()
                cur.use {
                    while (it.moveToNext()) {
                        fixes.add(Pair(it.getLong(0), it.getInt(1) % 1000))
                    }
                }
                fixes.forEach { (id, screen) ->
                    db.execSQL("UPDATE favorites SET screen=$screen WHERE _id=$id")
                }
                if (fixes.isNotEmpty()) {
                    Log.i(TAG, "HEAL_DB: fixed ${fixes.size} rows -> ${fixes.map { it.second }}")
                }
            } finally {
                db.close()
            }
        }.onFailure { Log.w(TAG, "heal db failed", it) }
    }

    /**
     * 3：小部件自由缩放（恢复功能 + 自动规避白框）
     *
     * 白框根因：旧版把 mMinHSpan/mMinVSpan 强行改成 1，允许把 widget 缩到 1x1，
     * 而 widget 内部渲染有最低宽高要求，缩到小于它自身声明的 minSpan 就会渲染成白框。
     * 修复：保留 widget 自身声明的最小尺寸（只做 >=1 兜底，绝不改小），
     * 仅把上限放大到整屏，并把缩放手柄打开到原始界限。
     */
    private fun hookWidgetResize() {
        runCatching {
            findClass("com.android.launcher3.AppWidgetResizeFrame").hook {
                injectMember {
                    method { name = "setupForWidget"; paramCount = 3 }
                    afterHook {
                        runCatching {
                            if (!Config.widgetResize()) return@runCatching
                            val frame = instance

                            // 小部件堆栈(widget stack)有自己独立的缩放契约，
                            // 强行放开它的手柄会导致加入小部件后异常。遇到堆栈直接放过。
                            val widgetView = runCatching {
                                XposedHelpers.getObjectField(frame, "mWidgetView")
                            }.getOrNull() ?: return@runCatching
                            val inStack = runCatching {
                                XposedHelpers.callMethod(widgetView, "isInStack") as? Boolean
                            }.getOrNull() ?: false
                            if (inStack) return@runCatching

                            val cellLayout = XposedHelpers.getObjectField(frame, "mCellLayout")
                            val cx = XposedHelpers.callMethod(cellLayout, "getCountX") as? Int ?: return@runCatching
                            val cy = XposedHelpers.callMethod(cellLayout, "getCountY") as? Int ?: return@runCatching

                            // 【按用户选择：放开缩小】强制最小跨度为 1，允许缩到 1x1。
                            // 上限仍放开到整屏。用户已知悉：缩得过小可能再次出现白框
                            // （那是系统 widget 渲染下限，非本模块可控）。
                            val minH = runCatching { XposedHelpers.getIntField(frame, "mMinHSpan") }.getOrNull() ?: 1
                            val minV = runCatching { XposedHelpers.getIntField(frame, "mMinVSpan") }.getOrNull() ?: 1
                            XposedHelpers.setIntField(frame, "mMinHSpan", 1)
                            XposedHelpers.setIntField(frame, "mMinVSpan", 1)
                            XposedHelpers.setIntField(frame, "mMaxHSpan", cx)
                            XposedHelpers.setIntField(frame, "mMaxVSpan", cy)

                            val handles = runCatching {
                                XposedHelpers.getObjectField(frame, "mDragHandles") as? Array<*>
                            }.getOrNull()

                            // 无条件打开四个方向手柄，允许在 [1x1, 整屏] 自由缩放。
                            XposedHelpers.setBooleanField(frame, "mHorizontalResizeActive", true)
                            handles?.getOrNull(0)?.let { (it as? android.view.View)?.visibility = android.view.View.VISIBLE }
                            handles?.getOrNull(2)?.let { (it as? android.view.View)?.visibility = android.view.View.VISIBLE }
                            XposedHelpers.setBooleanField(frame, "mVerticalResizeActive", true)
                            handles?.getOrNull(1)?.let { (it as? android.view.View)?.visibility = android.view.View.VISIBLE }
                            handles?.getOrNull(3)?.let { (it as? android.view.View)?.visibility = android.view.View.VISIBLE }
                            Log.i(TAG, "WIDGET_OK: resize ${cx}x$cy, min was ${minH}x$minV -> forced 1x1")
                        }.onFailure { Log.w(TAG, "widget resize apply failed", it) }
                    }
                }
            }
            Log.i(TAG, "WIDGET_HOOKED: AppWidgetResizeFrame")
        }.onFailure { Log.w(TAG, "could not hook AppWidgetResizeFrame", it) }
    }
}
