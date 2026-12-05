# HyperNavBar

只做小白条。HyperNavBar 是面向 MIUI / HyperOS 全面屏手势的 LSPosed 模块，可调整小白条的外观和动画，不包含 MIUI Extra 的其他功能。

**开发分支：[api102](https://github.com/KANGKKKKKKK/HyperNavBar/tree/api102)** · **[发布页](https://github.com/KANGKKKKKKK/HyperNavBar/releases)**。仅维护 `api102` 一条基线，不自动同步或跟随上游；保留原作者署名与许可证。模块以 API 102 编译，最低声明支持现代 libxposed API 101，不支持 legacy Xposed。API 101 兼容性已核对源码，尚未完成对应框架的真机验证。

## 功能

- **横向跟手**：从底部手势栏开始左右滑动时，小白条会跟着手指移动；松手或手势取消后回到当前状态的设定位置。默认开启，可独立关闭；不拦截系统手势，也不会扩大手势栏的占位。
- **三组状态**：分别设置「默认」「按下」「桌面」的透明度、横纵缩放、X/Y 偏移及动画时长。支持滑块和精确数字输入，设置页提供可拖动的预览。
- **沉浸与模糊**：可选取消手势栏占位或使用系统高级材质。沉浸可能影响应用布局；模糊依赖 ROM 和系统设置。未移植上游会扩大导航栏的实验性增强模式。
- **配置迁移**：「模块管理」支持 `.json` 备份和恢复，也可导入 MIUI Extra / MIUINavBar 备份中的兼容小白条设置。

## 安装与使用

1. 使用全面屏手势，并在支持 **libxposed API 101 或更新版本**的 LSPosed 框架中启用 HyperNavBar。模块目标为 API 102，固定作用域是 `com.android.systemui`。
2. HyperNavBar 可与 MIUI Extra、MIUINavBar 并存安装，但不要让多个小白条模块同时作用于 SystemUI。要迁移设置，先从旧模块导出 JSON，再到 HyperNavBar 的「模块管理 → 恢复配置」导入。
3. 打开「启用小白条增强」，然后重启系统界面或重启手机。横向跟手与动画参数可在模块加载后调整；切换总开关或沉浸模式后建议再次重启系统界面。Root 仅用于应用内的重启按钮。

适配基线为兼容的 MIUI / HyperOS 系统界面，而非所有 Android ROM。已在 Redmi K50 / HyperOS 2 / Android 14 / LSPosed API 102 上验证模块加载；其他 ROM 的 SystemUI 实现可能不同。

## 构建

需要 JDK 25（本项目使用此版本验证）、Android SDK 37.2 和 Build Tools 37.0.0；Gradle Wrapper 会下载项目使用的 Gradle 版本。

```sh
sh ./gradlew :app:testDebugUnitTest :app:assembleDebug
sh ./gradlew :app:assembleRelease
```

可用 `-PversionCode`、`-PversionName` 覆盖版本号。签名可通过本地 `local.properties` 配置 `STORE_FILE`、`STORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。不要把签名凭据提交到仓库。独立包名为 `io.github.kangkkkkkkk.hypernavbar`；覆盖安装同一包名需要相同签名。

## 开发者与致谢

- **[Ruin](https://github.com/KANGKKKKKKK)** — HyperNavBar 的当前维护者。
- **[NotWayOut](https://github.com/NotWayOut)** — [MIUINavBar](https://github.com/NotWayOut/MIUINavBar-by-MIUI-Extra) 作者，提取小白条功能并将其移植至 libxposed 和 miuix。
- **[Art-Chen](https://github.com/Art-Chen)** — [MIUI Extra](https://github.com/Art-Chen/MIUI-Extra-YukiAPI) 原作者，小白条动画、跟手效果和沉浸式手势栏的原始实现来自该项目。[支持原作者](https://afdian.com/a/art_chen)。
- 感谢 [libxposed](https://github.com/libxposed)、[LSPosed](https://github.com/LSPosed/LSPosed)、[miuix](https://github.com/compose-miuix-ui/miuix)、[YukiHookAPI](https://github.com/HighCapable/YukiHookAPI)、[XiaomiHelper](https://github.com/HowieHChen/XiaomiHelper) 和 [AOSP](https://source.android.com/)。

按上游的 [GNU AGPL-3.0 许可证](LICENSE) 分发。下游修改和分发应保留相关署名与许可，并按许可证提供对应源码。
