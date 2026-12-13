package io.github.bicang.mototweaklite

import android.graphics.Color
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.type.java.BooleanType
import com.highcapable.yukihookapi.hook.type.java.IntType
import de.robv.android.xposed.XposedHelpers
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * 电池样式（作用在 com.android.systemui 进程）。
 *
 * 把状态栏原生电池图标替换成自定义的圆形电量环 / 药丸电量条。
 * 样式在此处编译期选择，改完重新编译即可。所有操作 runCatching 包裹。
 */
object BatteryHooker : YukiBaseHooker() {

    private const val TAG = "MotoTweakLite"
    private const val BATTERY_METER_VIEW = "com.android.systemui.battery.BatteryMeterView"

    // 电池样式每次从共享设置读取（默认 PILL），改设置后状态栏重建即生效
    private val style: BatteryIconStyle
        get() = BatteryIconStyle.fromKey(Config.battery())

    private val originalDrawables = WeakHashMap<ImageView, android.graphics.drawable.Drawable>()
    private val originalLayouts = WeakHashMap<ImageView, IntArray>()

    override fun onHook() {
        runCatching {
            findClass(BATTERY_METER_VIEW).hook {
                injectMember {
                    method { name = "onAttachedToWindow"; emptyParam() }
                    afterHook { runCatching { applyIcon(instance) }.onFailure { logFail("onAttachedToWindow", it) } }
                }
                injectMember {
                    method { name = "onBatteryLevelChanged"; param(IntType, BooleanType) }
                    afterHook { runCatching { applyIcon(instance) }.onFailure { logFail("onBatteryLevelChanged", it) } }
                }
                injectMember {
                    method { name = "updateColors"; param(IntType, IntType, IntType) }
                    afterHook { runCatching { applyIcon(instance) }.onFailure { logFail("updateColors", it) } }
                }
            }
            Log.i(TAG, "BATTERY_HOOKED: style=$style")
        }.onFailure {
            Log.w(TAG, "could not hook BatteryMeterView", it)
        }
    }

    private fun logFail(where: String, t: Throwable) = Log.w(TAG, "battery apply[$where] failed", t)

    private fun applyIcon(target: Any?) {
        val host = target as? View ?: return
        val icon = runCatching {
            XposedHelpers.getObjectField(host, "mBatteryIconView") as? ImageView
        }.getOrNull() ?: return
        val context = host.context ?: return

        // 系统状态栏自带一个百分比文字控件 mBatteryPercentView。
        // 除了"系统原生"样式，其他样式都由我们自己画数字，必须隐藏它，
        // 否则会出现两个数字（两个 80）且位置与预览不符。
        val style = this.style
        runCatching {
            val percentView = XposedHelpers.getObjectField(host, "mBatteryPercentView") as? TextView
            if (percentView != null) {
                percentView.visibility = if (style == BatteryIconStyle.SYSTEM) View.VISIBLE else View.GONE
            }
        }

        when (style) {
            BatteryIconStyle.SYSTEM -> {
                restore(icon)
                icon.visibility = View.VISIBLE
            }
            BatteryIconStyle.HIDDEN -> {
                restore(icon)
                icon.visibility = View.GONE
            }
            BatteryIconStyle.CIRCLE, BatteryIconStyle.CIRCLE_NUM,
            BatteryIconStyle.PILL, BatteryIconStyle.PILL_NUM,
            BatteryIconStyle.PERCENT_ONLY -> {
                icon.visibility = View.VISIBLE
                val level = runCatching { XposedHelpers.getIntField(host, "mLevel") }.getOrDefault(0)
                val charging = runCatching { XposedHelpers.getBooleanField(host, "mPluggedIn") }.getOrDefault(false)
                var tint = runCatching { XposedHelpers.getIntField(host, "mTextColor") }.getOrDefault(0)
                if (tint == 0) tint = Color.WHITE
                val showNum = style == BatteryIconStyle.CIRCLE_NUM || style == BatteryIconStyle.PILL_NUM
                remember(icon)
                applyLayout(icon, BatteryIconSize.forStyle(style) ?: return)
                val current = icon.drawable as? BatteryStyleDrawable
                if (current != null && current.style == style) {
                    current.update(level, charging, tint, showNum)
                } else {
                    icon.setImageDrawable(BatteryStyleDrawable(context, style, level, charging, tint, showNum))
                }
                Log.i(TAG, "BATTERY_OK: style=$style level=$level")
            }
        }
    }

    private fun remember(icon: ImageView) {
        if (originalDrawables.containsKey(icon)) return
        val drawable = icon.drawable ?: return
        if (drawable is BatteryStyleDrawable) return
        originalDrawables[icon] = drawable
        val params = icon.layoutParams
        originalLayouts[icon] = intArrayOf(
            params?.width ?: -1, params?.height ?: -1,
            icon.paddingLeft, icon.paddingTop, icon.paddingRight, icon.paddingBottom
        )
    }

    private fun applyLayout(icon: ImageView, size: BatteryIconSize) {
        val density = icon.resources.displayMetrics.density
        val width = (size.widthDp * density).roundToInt()
        val height = (size.heightDp * density).roundToInt()
        val params = icon.layoutParams
        if (params != null) {
            params.width = width
            params.height = height
            if (params is LinearLayout.LayoutParams) params.gravity = Gravity.CENTER_VERTICAL
            icon.layoutParams = params
        }
        icon.setPadding(0, 0, 0, 0)
        icon.scaleType = ImageView.ScaleType.FIT_CENTER
    }

    private fun restore(icon: ImageView) {
        val original = originalDrawables.remove(icon)
        if (icon.drawable is BatteryStyleDrawable && original != null) icon.setImageDrawable(original)
        val layout = originalLayouts.remove(icon) ?: return
        val params = icon.layoutParams
        if (params != null) {
            if (layout[0] >= 0) params.width = layout[0]
            if (layout[1] >= 0) params.height = layout[1]
            if (params is LinearLayout.LayoutParams) params.gravity = Gravity.CENTER_VERTICAL
            icon.layoutParams = params
        }
        icon.setPadding(layout[2], layout[3], layout[4], layout[5])
    }
}
