package io.github.bicang.mototweaklite

/**
 * 电池图标样式（共 7 种）。
 * SYSTEM=系统原生；HIDDEN=隐藏；PERCENT_ONLY=只数字；
 * CIRCLE/CIRCLE_NUM=圆形电量环（后者带数字）；
 * PILL/PILL_NUM=药丸电量条（后者带数字）。
 */
enum class BatteryIconStyle(val key: String) {
    SYSTEM("SYSTEM"),
    HIDDEN("HIDDEN"),
    PERCENT_ONLY("PERCENT_ONLY"),
    CIRCLE("CIRCLE"),
    CIRCLE_NUM("CIRCLE_NUM"),
    PILL("PILL"),
    PILL_NUM("PILL_NUM");

    companion object {
        fun fromKey(v: String?): BatteryIconStyle = entries.firstOrNull { it.key == v } ?: SYSTEM
    }
}

/** 紧凑状态栏尺寸（dp）。SYSTEM/HIDDEN 用系统自己的图标，故无尺寸。 */
data class BatteryIconSize(val widthDp: Int, val heightDp: Int) {
    companion object {
        fun forStyle(style: BatteryIconStyle): BatteryIconSize? = when (style) {
            BatteryIconStyle.CIRCLE, BatteryIconStyle.CIRCLE_NUM -> BatteryIconSize(18, 18)
            BatteryIconStyle.PILL, BatteryIconStyle.PILL_NUM -> BatteryIconSize(26, 16)
            BatteryIconStyle.PERCENT_ONLY -> BatteryIconSize(24, 16)
            BatteryIconStyle.SYSTEM, BatteryIconStyle.HIDDEN -> null
        }
    }
}
