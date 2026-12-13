package io.github.bicang.mototweaklite

import android.content.Context
import com.highcapable.yukihookapi.hook.xposed.prefs.YukiHookPrefsBridge
import java.io.File

/**
 * 设置界面与 Hook 进程之间的“共享小本子”契约。
 * 两边用同一个文件名 mototweaklite_prefs，读写同一份 XML。
 */
object Config {
    const val PREFS_NAME = "mototweaklite_prefs"

    /**
     * 设置界面与 Hook 之间的“公共配置文件”。
     * 放在 /sdcard/Download 下，双方用 root 读写，绕开被 LSPosed 重定向的 SharedPreferences。
     * 格式：每行 键=值，例如 grid_columns=7
     */
    const val CONFIG_FILE = "/sdcard/Download/mototweaklite_config.txt"
    const val CONFIG_FILE_ALT = "/data/local/tmp/mototweaklite_config.txt"

    const val KEY_COLUMNS = "grid_columns"
    const val KEY_ROWS = "grid_rows"
    const val KEY_DOCK = "dock_icons"
    const val KEY_BATTERY = "battery_style"
    const val KEY_WIDGET_RESIZE = "widget_free_resize"

    // 默认值（同时也是合法范围）
    const val DEFAULT_COLUMNS = 6
    const val DEFAULT_ROWS = 6
    const val DEFAULT_DOCK = 6
    const val DEFAULT_BATTERY = "PILL"   // 见 BATTERY_STYLES
    const val DEFAULT_WIDGET_RESIZE = true

    const val MIN_GRID = 4
    const val MAX_GRID = 10

    private val BATTERY_STYLES = listOf(
        "SYSTEM", "HIDDEN", "PERCENT_ONLY", "CIRCLE", "CIRCLE_NUM", "PILL", "PILL_NUM"
    )
    fun normalizeBattery(value: String?): String =
        if (value in BATTERY_STYLES) value!! else DEFAULT_BATTERY

    fun getPrefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Hook 进程里由 HookEntry 注入的 prefs 桥接。
     * @Volatile 保证跨线程可见；Hooker 每次回调都从这里读最新值。
     */
    @Volatile
    var hookPrefs: YukiHookPrefsBridge? = null

    /** 设置界面写完后把 XML 设为可读，方便 Hook 侧/备份读取。 */
    fun makeWorldReadable(context: Context) {
        runCatching {
            val f = java.io.File(context.applicationInfo.dataDir, "shared_prefs/$PREFS_NAME.xml")
            if (f.exists()) {
                f.setReadable(true, false)
                f.parentFile?.setExecutable(true, false)
                runCatching { java.io.File(context.applicationInfo.dataDir).setExecutable(true, false) }
            }
        }
    }

    /**
     * 从公共配置文件读取字符串值（Hook 侧用）。找不到返回 null。
     * 依次尝试两个位置，任一可读即用。
     */
    fun readFileValue(key: String): String? {
        for (path in arrayOf(CONFIG_FILE, CONFIG_FILE_ALT)) {
            runCatching {
                val f = File(path)
                if (f.exists()) {
                    f.readLines().forEach { line ->
                        val trimmed = line.trim()
                        if (trimmed.startsWith("$key=")) return trimmed.substringAfter('=')
                    }
                }
            }
        }
        return null
    }

    // ==== Hook 侧读取：优先公共文件，回退 prefs 桥接，再回退默认值 ====
    fun columns(): Int = readFileValue(KEY_COLUMNS)?.toIntOrNull()
        ?: hookPrefs?.getInt(KEY_COLUMNS, DEFAULT_COLUMNS) ?: DEFAULT_COLUMNS
    fun rows(): Int = readFileValue(KEY_ROWS)?.toIntOrNull()
        ?: hookPrefs?.getInt(KEY_ROWS, DEFAULT_ROWS) ?: DEFAULT_ROWS
    fun dock(): Int = readFileValue(KEY_DOCK)?.toIntOrNull()
        ?: hookPrefs?.getInt(KEY_DOCK, DEFAULT_DOCK) ?: DEFAULT_DOCK
    fun battery(): String = normalizeBattery(readFileValue(KEY_BATTERY)
        ?: hookPrefs?.getString(KEY_BATTERY, DEFAULT_BATTERY))
    fun widgetResize(): Boolean = readFileValue(KEY_WIDGET_RESIZE)?.toBooleanStrictOrNull()
        ?: hookPrefs?.getBoolean(KEY_WIDGET_RESIZE, DEFAULT_WIDGET_RESIZE) ?: DEFAULT_WIDGET_RESIZE
}
