package io.github.etkane.motouibi

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * 设置界面（纯原生控件，避免 AppCompat Switch 在无文字时的崩溃）。
 * 所有改动写入共享 prefs；桌面/状态栏在下次重建时读取新值。
 */
class SettingsActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private var columns = Config.DEFAULT_COLUMNS
    private var rows = Config.DEFAULT_ROWS
    private var dock = Config.DEFAULT_DOCK
    private var battery = Config.DEFAULT_BATTERY
    private var widgetResize = Config.DEFAULT_WIDGET_RESIZE
    private var hideLabel = Config.DEFAULT_HIDE_LABEL

    // 7 种电池样式，点击时按顺序循环切换
    private val batteryStyles = listOf(
        "SYSTEM", "HIDDEN", "PERCENT_ONLY", "CIRCLE", "CIRCLE_NUM", "PILL", "PILL_NUM"
    )
    private val batteryLabels = mapOf(
        "SYSTEM" to "系统原生",
        "HIDDEN" to "隐藏图标",
        "PERCENT_ONLY" to "仅数字",
        "CIRCLE" to "圆环",
        "CIRCLE_NUM" to "圆环+数字",
        "PILL" to "药丸",
        "PILL_NUM" to "药丸+数字"
    )

    private lateinit var tvColumns: TextView
    private lateinit var tvRows: TextView
    private lateinit var tvDock: TextView
    private lateinit var tvBattery: TextView
    private lateinit var tvWidget: TextView
    private lateinit var tvHideLabel: TextView
    private lateinit var batteryPreview: ImageView

    // GitHub 仓库（版本对比 / 更新下载）
    private val githubReleases = "https://github.com/etkane/MotoUI-Bi/releases"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "MotoUI-Bi 设置"
        prefs = Config.getPrefs(this)
        load()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(0xF5, 0xF5, 0xF7))
            val pad = 40
            // 顶部多留一段空白，避开屏幕开孔（打孔前置摄像头），标题不再被挡
            setPadding(pad, pad + 90, pad, pad)
        }

        root.addView(header("MotoUI-Bi"))
        root.addView(sub("摩托罗拉系统精简定制 · 改动后需让桌面/状态栏重建才生效"))

        // 版本信息 + GitHub 更新入口
        root.addView(section("版本 / 更新"))
        root.addView(sub("当前版本：${BuildConfig.VERSION_NAME}（版本号 ${BuildConfig.VERSION_CODE}）· 作者 毕沧 Bi Cang"))
        root.addView(button("在 GitHub 查看最新版本 / 下载更新") { openGithub() })

        root.addView(section("桌面网格"))
        tvColumns = stepper(root, "每行图标数（列）", Config.KEY_COLUMNS, columns) { columns = it }
        tvRows = stepper(root, "每列图标数（行）", Config.KEY_ROWS, rows) { rows = it }
        tvDock = stepper(root, "底部固定图标数", Config.KEY_DOCK, dock) { dock = it }
        tvHideLabel = toggler(root, "隐藏应用图标文字", hideLabel, Config.KEY_HIDE_LABEL) { hideLabel = it }

        root.addView(section("状态栏 / 小部件"))
        tvBattery = batteryRow(root, battery) { battery = it }
        tvWidget = toggler(root, "小部件自由缩放", widgetResize, Config.KEY_WIDGET_RESIZE) { widgetResize = it }

        root.addView(section("生效方式"))
        root.addView(sub("改网格/Dock/缩放：点第一个按钮，不会锁屏。改电池样式：点第二个按钮，会短暂锁屏（Android 机制，无法避免）。"))
        root.addView(button("重启桌面并生效（不锁屏）") { restartAndApply() })
        root.addView(button("重启状态栏·电池样式生效（会锁屏）") { restartSystemUI() })
        root.addView(button("恢复默认设置") {
            columns = Config.DEFAULT_COLUMNS
            rows = Config.DEFAULT_ROWS
            dock = Config.DEFAULT_DOCK
            battery = Config.DEFAULT_BATTERY
            widgetResize = Config.DEFAULT_WIDGET_RESIZE
            hideLabel = Config.DEFAULT_HIDE_LABEL
            saveAll()
            refresh()
            Toast.makeText(this, "已恢复默认，记得让桌面重建", Toast.LENGTH_SHORT).show()
        })

        setContentView(ScrollView(this).apply { addView(root) })
        refresh()
    }

    private fun load() {
        columns = prefs.getInt(Config.KEY_COLUMNS, Config.DEFAULT_COLUMNS)
        rows = prefs.getInt(Config.KEY_ROWS, Config.DEFAULT_ROWS)
        dock = prefs.getInt(Config.KEY_DOCK, Config.DEFAULT_DOCK)
        battery = Config.normalizeBattery(prefs.getString(Config.KEY_BATTERY, Config.DEFAULT_BATTERY))
        widgetResize = prefs.getBoolean(Config.KEY_WIDGET_RESIZE, Config.DEFAULT_WIDGET_RESIZE)
        hideLabel = prefs.getBoolean(Config.KEY_HIDE_LABEL, Config.DEFAULT_HIDE_LABEL)
    }

    private fun saveAll() {
        prefs.edit()
            .putInt(Config.KEY_COLUMNS, columns)
            .putInt(Config.KEY_ROWS, rows)
            .putInt(Config.KEY_DOCK, dock)
            .putString(Config.KEY_BATTERY, battery)
            .putBoolean(Config.KEY_WIDGET_RESIZE, widgetResize)
            .putBoolean(Config.KEY_HIDE_LABEL, hideLabel)
            .commit()
        writeConfigFile()
    }

    private fun flush() = writeConfigFile()

    /**
     * 把设置写到一个公共文本文件，Hook 侧直接读它。
     * 用 root 写 /data/local/tmp（所有进程可读），绕开被 LSPosed 重定向的 SharedPreferences。
     */
    private fun writeConfigFile() {
        val alt = Config.CONFIG_FILE_ALT
        val main = Config.CONFIG_FILE
        // 【根因修复】Kotlin 把 Boolean 插值进字符串会得到首字母大写的 "True"/"False"，
        // 而 Hook 侧 toBooleanStrictOrNull() 只认小写 true/false → 解析失败回退默认值，
        // 隐藏开关因此永远不生效（小部件开关默认值恰好也是 true 才看似正常）。
        // 这里显式 .lowercase() 保证写入的是标准小写 true/false。
        // 【根因修复2】runRoot 逐行把命令喂给 su，每行是独立 shell，跨行变量会丢失，
        // 导致 chown 拿到空值 0:0（root），主配置变成 root:root + 600，桌面进程读不了。
        // 把「取属主」和「chown」合并成一条命令，命令替换在同一 shell 内求值即可修复。
        // 【根因修复3】KernelSU 的 su 默认继承应用的 mount namespace，看不到其它应用的
        // /data/data 私有目录；runRoot 里对涉及 /data/data 的命令用 `su -M` 切到全局命名空间。
        val wResize = widgetResize.toString().lowercase()
        val wHide = hideLabel.toString().lowercase()
        val printfLine = "printf '%s\\n' 'grid_columns=$columns' 'grid_rows=$rows' " +
            "'dock_icons=$dock' 'battery_style=$battery' " +
            "'widget_free_resize=$wResize' 'hide_icon_label=$wHide'"
        runRoot(
            "mkdir -p /data/data/com.motorola.launcher3/files",
            "$printfLine > $main",
            "chown \$(stat -c %u:%g /data/data/com.motorola.launcher3) $main",
            "chmod 600 $main",
            "$printfLine > $alt",
            "chmod 644 $alt",
            "sync"
        )
        Config.makeWorldReadable(this)
    }

    /** 用 root 权限强制重启桌面和状态栏，让 Hook 重新注入并读取新设置。 */
    private fun openGithub() {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(githubReleases)))
        }.onFailure {
            Toast.makeText(this, "打开失败：请安装浏览器后重试", Toast.LENGTH_SHORT).show()
        }
    }

    private fun restartAndApply() {
        saveAll()
        Toast.makeText(this, "正在重启桌面，请稍候…", Toast.LENGTH_SHORT).show()
        Thread {
            // 只重启桌面，不碰 SystemUI，因此不会锁屏。
            // 用 kill -9 而非 force-stop：force-stop 会让 LSPosed 拒绝重新注入。
            val ok = runRoot(
                "for p in \$(pidof com.motorola.launcher3); do kill -9 \$p; done",
                "sleep 1"
            )
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (ok) "桌面已重启，设置生效" else "重启失败：需要 root 权限，请重启手机",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    /** 重启状态栏让电池样式生效：Keyguard 在 SystemUI 内，会短暂锁屏。 */
    private fun restartSystemUI() {
        saveAll()
        Toast.makeText(this, "正在重启状态栏，稍后会短暂锁屏，请解锁…", Toast.LENGTH_LONG).show()
        Thread {
            val ok = runRoot(
                "for p in \$(pidof com.android.systemui); do kill -9 \$p; done",
                "sleep 2"
            )
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (ok) "状态栏已重启，请解锁查看电池样式" else "重启失败：需要 root 权限，请重启手机",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    private fun runRoot(vararg commands: String): Boolean {
        return try {
            // 用 -M 切到全局 mount namespace：默认 su 继承应用命名空间，
            // 看不到其它应用(/data/data/com.motorola.launcher3)的私有目录。
            val process = Runtime.getRuntime().exec(if (commands.any { it.contains("/data/data/") }) "su -M" else "su")
            val writer = process.outputStream.bufferedWriter()
            commands.forEach { writer.write(it); writer.newLine() }
            writer.write("exit"); writer.newLine()
            writer.flush(); writer.close()
            process.waitFor() == 0
        } catch (e: Exception) {
            false
        }
    }

    private fun refresh() {
        if (::tvColumns.isInitialized) {
            tvColumns.text = "$columns"
            tvRows.text = "$rows"
            tvDock.text = "$dock"
            tvBattery.text = batteryLabels[battery] ?: battery
            tvWidget.text = if (widgetResize) "已开启" else "已关闭"
            tvHideLabel.text = if (hideLabel) "已开启" else "已关闭"
            updateBatteryPreview()
        }
    }

    /** 在样式文字后实时渲染预览（假电量 82）。 */
    private fun updateBatteryPreview() {
        if (!::batteryPreview.isInitialized) return
        val style = BatteryIconStyle.fromKey(battery)
        val tint = Color.rgb(0x33, 0x33, 0x38)
        val showNum = style == BatteryIconStyle.CIRCLE_NUM || style == BatteryIconStyle.PILL_NUM
        val drawable: Drawable = when (style) {
            BatteryIconStyle.SYSTEM -> PreviewTextDrawable("图标", tint)
            BatteryIconStyle.HIDDEN -> PreviewTextDrawable("隐藏", tint)
            else -> BatteryStyleDrawable(this, style, 82, false, tint, showNum)
        }
        batteryPreview.setImageDrawable(drawable)
    }

    // ==== 控件工厂 ====

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        textSize = 16f
        setTextColor(Color.rgb(0x33, 0x33, 0x38))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun row(container: LinearLayout): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(4, 10, 4, 10)
        container.addView(this)
    }

    private fun miniBtn(text: String) = Button(this).apply {
        this.text = text
        textSize = 20f
        isAllCaps = false
        layoutParams = LinearLayout.LayoutParams(90, 84)
    }

    private fun stepper(
        container: LinearLayout, labelText: String, key: String, initial: Int, onChanged: (Int) -> Unit
    ): TextView {
        var value = initial
        val display = TextView(this).apply {
            text = "$value"
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(0x1A, 0x1A, 0x1E))
            minWidth = 64
        }
        val minus = miniBtn("-")
        val plus = miniBtn("+")
        minus.setOnClickListener {
            if (value > Config.MIN_GRID) {
                value--
                prefs.edit().putInt(key, value).commit()
                onChanged(value)
                flush()
                display.text = "$value"
            }
        }
        plus.setOnClickListener {
            if (value < Config.MAX_GRID) {
                value++
                prefs.edit().putInt(key, value).commit()
                onChanged(value)
                flush()
                display.text = "$value"
            }
        }
        row(container).apply {
            addView(label(labelText))
            addView(minus)
            addView(display)
            addView(plus)
        }
        return display
    }

    /** 电池样式行：整行可点击循环切换，右侧实时预览。无按钮，避免显示不全。 */
    private fun batteryRow(
        container: LinearLayout, initial: String, onChanged: (String) -> Unit
    ): TextView {
        val display = TextView(this).apply {
            text = batteryLabels[initial] ?: initial
            gravity = Gravity.END
            setTextColor(Color.rgb(0x1A, 0x1A, 0x1E))
            minWidth = 180
        }
        batteryPreview = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(96, 60).apply { leftMargin = 8 }
            adjustViewBounds = true
        }
        val clicker = View.OnClickListener {
            val idx = (batteryStyles.indexOf(battery) + 1) % batteryStyles.size
            battery = batteryStyles[idx]
            prefs.edit().putString(Config.KEY_BATTERY, battery).commit()
            flush()
            display.text = batteryLabels[battery] ?: battery
            updateBatteryPreview()
            onChanged(battery)
        }
        val theRow = row(container)
        theRow.setOnClickListener(clicker)
        display.setOnClickListener(clicker)
        batteryPreview.setOnClickListener(clicker)
        theRow.addView(label("电池样式（点整行切换）"))
        theRow.addView(batteryPreview)
        theRow.addView(display.apply { setPadding(0, 0, 4, 0) })
        return display
    }

    /** 缩放开关行：整行可点击切换，无按钮。 */
    private fun toggler(
        container: LinearLayout, labelText: String, initial: Boolean,
        prefKey: String, onChanged: (Boolean) -> Unit
    ): TextView {
        val display = TextView(this).apply {
            text = if (initial) "已开启" else "已关闭"
            gravity = Gravity.END
            setTextColor(Color.rgb(0x1A, 0x1A, 0x1E))
        }
        val clicker = View.OnClickListener {
            val current = prefs.getBoolean(prefKey, initial)
            val next = !current
            prefs.edit().putBoolean(prefKey, next).commit()
            // 【修复】必须先更新全局状态变量，再 flush() 写配置，
            // 否则 writeConfigFile() 读到的还是旧值（界面开了但配置写的是关）。
            onChanged(next)
            flush()
            display.text = if (next) "已开启" else "已关闭"
        }
        val theRow = row(container)
        theRow.setOnClickListener(clicker)
        display.setOnClickListener(clicker)
        theRow.addView(label("$labelText（点整行切换）"))
        theRow.addView(display.apply { setPadding(0, 0, 4, 0) })
        return display
    }

    private fun header(text: String) = TextView(this).apply {
        this.text = text
        textSize = 26f
        setTextColor(Color.rgb(0x1A, 0x1A, 0x1E))
        gravity = Gravity.CENTER
        setPadding(0, 10, 0, 16)
    }

    private fun sub(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(Color.rgb(0x77, 0x77, 0x80))
        setPadding(4, 8, 4, 20)
    }

    private fun section(text: String) = TextView(this).apply {
        this.text = text
        textSize = 17f
        setTextColor(Color.rgb(0x2B, 0x6C, 0x9E))
        setPadding(4, 22, 4, 10)
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 20 }
    }
}

/** 预览用：SYSTEM/HIDDEN 样式画一个简短文字，替代真实图标。 */
private class PreviewTextDrawable(private val text: String, private val color: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 26f
        textAlign = Paint.Align.CENTER
        this.color = color
    }
    override fun draw(canvas: Canvas) {
        val fm = paint.fontMetrics
        canvas.drawText(text, bounds.exactCenterX(), bounds.exactCenterY() - (fm.ascent + fm.descent) / 2f, paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
