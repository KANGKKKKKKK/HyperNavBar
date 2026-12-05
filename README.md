# HyperNavBar

只做小白条。HyperNavBar 是面向 MIUI / HyperOS 全面屏手势的 LSPosed 模块，可调整小白条的外观和动画，不包含 MIUI Extra 的其他功能。

仅独立维护 [api102 分支](https://github.com/KANGKKKKKKK/HyperNavBar/tree/api102)，不自动同步或跟随上游；保留原作者署名与许可证。目前没有正式 Release，构建 APK 不等于发布版本。

## 兼容性与验证范围

- 以现代 **libxposed API 102** 编译，最低声明支持现代 API 101；不支持 legacy Xposed。API 101 仅核对了源码兼容性，尚未在对应框架上实测。
- 适配目标是兼容的 MIUI / HyperOS 系统界面（SystemUI），不是所有 Android ROM。应用最低安装版本为 Android 12（API 31），不代表该版本的 ROM 均已适配。
- 已有 Redmi K50（`rubens`）/ HyperOS 2 / Android 14 / LSPosed API 102 的有限验证记录：模块加载、重启后的 Hook 安装与一次横向跟手事件。它们不是对所有功能、ROM 或后续构建的验收。

详细证据与未覆盖项见[预览验证记录](docs/preview-validation.md)和[稳定性验证记录](docs/stability-validation.md)。

## 功能

- **横向跟手**：从底部手势栏开始左右滑动时，小白条会跟着手指移动；松手或手势取消后回到当前状态的设定位置。默认开启，可独立关闭；不拦截系统手势，也不会扩大手势栏的占位。
- **三组状态**：分别设置「默认」「按下」「桌面」的透明程度、长度、粗细、横向与纵向偏移及动画时长。支持滑块和精确数字输入，设置页提供可拖动的预览。
- **沉浸与模糊**：可选取消手势栏占位或使用系统高级材质。沉浸可能影响应用布局；模糊依赖 ROM 和系统设置。未移植上游会扩大导航栏的实验性增强模式。
- **配置迁移**：「模块管理」支持 JSON 备份和恢复，也可导入 MIUI Extra / MIUINavBar 备份中的兼容小白条设置。

## 安装与使用

1. 使用全面屏手势，在支持现代 libxposed API 的 LSPosed 框架中启用 HyperNavBar；版本要求及实测边界见上文。固定作用域为 `com.android.systemui`。
2. HyperNavBar 可与 MIUI Extra、MIUINavBar 并存安装，但不要让多个小白条模块同时作用于 SystemUI。迁移前先从旧模块导出 JSON。
3. 连接框架后，打开「启用小白条增强」，然后重启系统界面或重启手机。横向跟手与动画参数可在模块加载后调整；切换总开关或沉浸模式后建议再次重启系统界面。应用本身仅在使用重启按钮时请求 Root。

### 配置与备份

- 框架未连接时，设置处于**离线只读**状态；本地旧值不会自动覆盖框架配置。断开连接后不能继续保存设置，备份和恢复也需要先连接框架。
- 在「模块管理 → 恢复配置」选择 UTF-8 编码的 `.json` 文件，大小不得超过 **256 KiB**。程序先校验整个文档，再写入配置；可识别字段的类型或范围不合法时，拒绝整份导入。
- **新格式是完整快照**：包含全部 29 项小白条设置（含默认值），恢复时覆盖这些设置。
- **旧格式按稀疏合并恢复**：兼容的 MIUI Extra / MIUINavBar 数组备份仅覆盖其中提供的小白条字段，未提供的设置保持不变。
- 两种格式均不导入「隐藏桌面图标」选项；新快照也不导出该选项。其他不相关配置不会被清空。

## 构建

构建需要 Android SDK 37.2 和 Build Tools 37.0.0；本项目曾使用 JDK 25 构建，最近的 Debug 构建与单元测试使用 JDK 21。Gradle Wrapper 使用 Gradle 9.6.0，首次构建需要下载相应工具与依赖。

```sh
sh ./gradlew :app:testDebugUnitTest :app:assembleDebug
sh ./gradlew :app:assembleRelease
```

- 版本号：通过 `-PversionCode`、`-PversionName` 覆盖默认值，也可设置环境变量 `VERSION_CODE`、`VERSION_NAME`；Gradle 项目属性优先。
- 签名：在本地 `local.properties` 或环境变量中配置 `STORE_FILE`、`STORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`（兼容旧名 `KEY_PWD`）。本地属性优先；密钥库类型为 PKCS12。不要把签名凭据提交到仓库。
- 签名字段全部未配置时，Release 构建使用 debug 签名；仅配置部分字段会报错。因此 `assembleRelease` 成功并不代表完成正式签名或发布。
- 独立包名为 `io.github.kangkkkkkkk.hypernavbar`；覆盖安装同一包名需要相同签名。源码命名空间沿用上游，与安装包名不同。

## 开发者与致谢

- **[Ruin](https://github.com/KANGKKKKKKK)** — HyperNavBar 的当前维护者。
- **[NotWayOut](https://github.com/NotWayOut)** — [MIUINavBar](https://github.com/NotWayOut/MIUINavBar-by-MIUI-Extra) 作者，提取小白条功能并将其移植至 libxposed 和 miuix。
- **[Art-Chen](https://github.com/Art-Chen)** — [MIUI Extra](https://github.com/Art-Chen/MIUI-Extra-YukiAPI) 原作者，小白条动画、跟手效果和沉浸式手势栏的原始实现来自该项目。[支持原作者](https://afdian.com/a/art_chen)。
- 感谢 [libxposed](https://github.com/libxposed)、[LSPosed](https://github.com/LSPosed/LSPosed)、[miuix](https://github.com/compose-miuix-ui/miuix)、[YukiHookAPI](https://github.com/HighCapable/YukiHookAPI)、[XiaomiHelper](https://github.com/HowieHChen/XiaomiHelper) 和 [AOSP](https://source.android.com/)。

按上游的 [GNU AGPL-3.0 许可证](LICENSE) 分发。下游修改和分发应保留相关署名与许可，并按许可证提供对应源码。
