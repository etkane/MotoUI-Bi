# MotoUI-Bi

> 作者：毕沧（Bi Cang）
> 一个基于 LSPosed / Vector 的摩托罗拉系统增强模块，参照开源项目
> [Devola-Sun/Motorola-Tweak-Mod](https://github.com/Devola-Sun/Motorola-Tweak-Mod) 重写，
> 去掉了原应用中会崩溃的部分，只保留稳定、实用的功能，并提供可视化中文设置界面。

> **应用 ID（Application ID）**：`io.github.etkane.motouibi`
> 本项目已提交至 LSPosed / Vector 官方模块仓库。

## 功能

| 功能 | 说明 | 作用范围 |
|---|---|---|
| 桌面网格行列 | 每行图标数、每列图标数均可调（4–10） | `com.motorola.launcher3` |
| 底部 Dock 图标数 | 屏幕底部固定图标数量可调 | `com.motorola.launcher3` |
| 小部件自由缩放 | 解除桌面小部件缩放限制 | `com.motorola.launcher3` |
| 隐藏应用图标文字 | 开关控制桌面图标下方文字的显示/隐藏 | `com.motorola.launcher3` |
| 状态栏电池样式 | 7 种样式，充电时用颜色区分 | `com.android.systemui` |

电池 7 种样式：系统原生 / 隐藏图标 / 仅数字 / 圆环 / 圆环+数字 / 药丸 / 药丸+数字。

### 电池 styles 一览

| 样式 | 说明 |
|---|---|
| 系统原生 | 恢复系统默认电池图标 |
| 隐藏图标 | 不显示电池图标 |
| 仅数字 | 只显示百分比数字 |
| 圆环 | 环形电量图标 |
| 圆环+数字 | 环形图标，中间显示百分比 |
| 药丸 | 横向药丸电量条 |
| 药丸+数字 | 药丸电量条内显示百分比 |

**充电状态用颜色区分**：未充电为系统默认色，充电时整体变绿。

## 安装与使用

1. 先安装 [Vector（LSPosed 分支）](https://github.com/JingMatrix/Vector) 并取得 root 权限。
2. 安装本模块的 APK（见 [Releases](../../releases)）。
3. 打开 LSPosed / Vector → 模块 → 找到 **MotoUI-Bi** → 启用，并勾选作用域：
   - `com.motorola.launcher3`（桌面）
   - `com.android.systemui`（状态栏）
4. 给 MotoUI-Bi 授予 root / 超级用户权限（设置界面重启进程需要）。
5. **完整重启一次手机**，让 LSPosed 注入模块代码。
6. 打开桌面上的 MotoUI-Bi 图标进入设置界面调整。

## 让改动生效

设置界面底部有两个按钮：

- **重启桌面并生效（不锁屏）**：改网格 / Dock / 小部件后点它，只重启桌面，不会锁屏。
- **重启状态栏·电池样式生效（会锁屏）**：改电池样式后点它。锁屏界面（Keyguard）运行在 SystemUI
  进程内，重启状态栏会短暂锁屏，这是 Android 机制，无法避免，解锁即可。

若按钮无效，最稳妥的方式是手动重启手机。

## 从源码构建

需要 JDK 17 与 Android SDK（compileSdk 37 / build-tools 37.0.0）。

```bash
git clone https://github.com/etkane/MotoUI-Bi.git
cd MotoUI-Bi
# 在项目根目录创建 local.properties，写入：sdk.dir=你的AndroidSDK路径
./gradlew assembleDebug
```

产物在 `app/build/outputs/apk/debug/app-debug.apk`。

## 技术栈

Kotlin + YukiHookAPI 1.3.2 + KavaRef 1.0.3 + Xposed API；设置界面采用纯原生控件，避开
AppCompat Switch 在无文字时的测量崩溃。

## 已知限制

- 需要 root 与 LSPosed / Vector 环境。
- 电池图标视觉效果因机型 / 系统版本可能略有差异。
- 每次覆盖安装新版本后，建议完整重启一次手机。

## 致谢

- [Devola-Sun/Motorola-Tweak-Mod](https://github.com/Devola-Sun/Motorola-Tweak-Mod) —— 功能灵感来源
- [JingMatrix/Vector](https://github.com/JingMatrix/Vector) —— Xposed 框架

---

*作者：毕沧（Bi Cang）*
