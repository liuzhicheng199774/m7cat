# 本地翻页阅读器

把 TXT 或文字 EPUB 导入手机，断网也能读。无需登录，没有广告、视频解锁、统计 SDK 或在线书城。阅读进度、书签和偏好保存在本机。

**[下载 v1.2.0 签名 APK](https://github.com/liuzhicheng199774/m7cat/releases/download/v1.2.0/OfflineReader-1.2.0.apk)**　·　[版本说明](CHANGELOG.md)　·　[隐私说明](PRIVACY.txt)　·　[Apache-2.0](LICENSE)

**像浏览网页一样读书。** 默认连续滚动，手指上下拖动，正文实时跟随。松手后按速度滑行，章节首尾自然衔接。点正文中间 → 设置 → 阅读，可切回「整页翻动」。

| 本地书架 | 翻页练习 | 阅读设置 |
| --- | --- | --- |
| ![书架和续读进度](docs/screens/library.png) | ![连续滚动跨章](docs/screens/reader.png) | ![连续滚动和整页翻动](docs/screens/gestures.png) |

## 安装与升级

**鸿蒙真机已通过卓易通成功安装 v1.2.0。** 该结果来自用户实测，仅覆盖这台设备的安装过程。鸿蒙上的离线启动、导入和阅读功能仍待验证，详见[实测记录](docs/TEST-RESULTS.md)。

本版提供 Android APK，最低 Android 6.0，无原生 CPU 库，暂无鸿蒙原生 HAP。安装、覆盖升级和阅读测试已在 Android 9 模拟器上通过。

1. 将 `OfflineReader-1.2.0.apk` 传到手机。可直接安装 Android 软件的系统用文件管理器打开。老用户请先保留原书，直接覆盖安装，避免卸载后丢失进度。
2. 使用鸿蒙设备时，按[华为的安装说明](https://consumer.huawei.com/cn/support/content/zh-cn16061787/)尝试通过卓易通打开 APK。能否安装取决于设备和宿主支持，首次配置和系统安全检查可能需要网络。请保留系统安全保护。
3. 点「导入本地书」。使用卓易通时可尝试「我的设备（鸿蒙）」或 MyHarmonyDevice → Download，参见[华为文件选择说明](https://consumer.huawei.com/cn/support/content/zh-cn16048495/)。也可以使用文件互传，或点「＋ 导入 → 粘贴文本」。
4. 暂时没有文件时，点「＋ 导入 → 试读《翻页练习》」。这是随包提供的 AI 生成操作示例。

可用 PowerShell 的 `Get-FileHash .\OfflineReader-1.2.0.apk` 核对[发布包 SHA-256 和签名指纹](docs/TEST-RESULTS.md)。

## 阅读操作

| 想做什么 | 操作 |
| --- | --- |
| 加书和续读 | 在系统选择器中选书，或通过支持分享或打开文件的应用导入。改名后重新导入相同文件会打开已有副本。点书架上方的卡片续读。 |
| 连续滚动 | 上下拖动，快速轻划后松手可惯性滑动。轻触停止滑行。也可用鼠标滚轮。点右侧或左滑看下一屏，点左侧或右滑回看上一屏。 |
| 整页翻动 | 在设置中选「整页翻动」即可恢复分页。可设置仅上下、仅左右或上下左右，支持关闭翻页动画。两种阅读方式都能打开音量键翻页。 |
| 自动翻页 | 点正文中间 → 自动翻页。连续模式匀速滚动，整页模式定时翻页。默认 12 秒一屏或一页，可调到 3–60 秒。 |
| 手动回看 | 自动阅读中上下滑动、轻点两侧或按音量键都不会退出。按住暂时停下，松手并结束惯性后自动继续。整页模式从手动翻页后重新计时。 |
| 调速与退出 | 点正文中间暂时停下，可以调速、进阅读菜单或继续。**点「退出自动翻页」才关闭这本书的自动阅读**。离开前台或读到末尾会暂停，返回或往回翻后继续。重新打开同一本书也会记得开关。 |
| 查找和标记 | 从工具栏跳章、拖动全书进度、查看目录、增删书签或使用放大镜在书内精确查找。最多列出 200 处匹配。 |
| 调整排版 | 可选 14–32 号字、三档行距和边距、白纸、米纸、浅绿和夜间。亮度仅作用在阅读窗口。重新排版时按原文位置恢复。 |
| 移除一本书 | 长按书目或点省略号确认移除，删除本机阅读副本、书签和进度，保留外部原件。 |

### 支持范围

- TXT 支持 UTF-8、GB18030（含常见 GBK）、带 BOM 的 UTF-16。识别常见中英文章名。长章约每两万 UTF-16 单元拆段，段落空白按阅读版式整理。
- EPUB 仅支持无加密、以标准 XHTML 为正文的文字书。按书脊顺序提取文字，不保留插图、复杂样式或交互。单个解析的 XML 或 XHTML 文件限 4 MiB，解析内容累计限 64 MiB。
- 单个导入文件上限 64 MiB，最多 5 万节。暂不支持 PDF、MOBI 和漫画。
- 仅导入有权使用的内容。副本没有额外加密，应用没有云端备份。卸载、清除数据或清空宿主空间可能导致本地书、粘贴内容和进度丢失。请保留原件。

## 从源码构建

使用 Windows x64 和 Python 3.10 或更高版本。首次执行前请阅读[构建工具和再分发说明](docs/DISTRIBUTION.md)。初始化时从 Amazon 和 Google 下载缺少的工具，核对摘要后放入 `.toolchain`，随后可离线构建。

```powershell
python build.py --setup
python tests/run.py
python tests/check_release.py
```

以后运行 `python build.py` 即可。输出文件为 `dist/OfflineReader-1.2.0.apk`。首次构建会在 `.signing` 生成本机密钥和口令，请私下妥善备份，切勿提交或分发。新签名不能覆盖安装本仓库发布的 APK。

Android 集成测试会安装测试包、写入测试书并重置偏好。仅在**专用模拟器**进行，先构建 APK，再将 adb 加入 PATH 或放在 `.toolchain/platform-tools`，运行 `python tests/android/run.py emulator-5572`，按实际情况替换设备编号。

[功能范围](docs/PRODUCT.md) · [交互设计](docs/DESIGN.md) · [测试计划](docs/TEST-PLAN.md) · [实测记录](docs/TEST-RESULTS.md)

## 参与研发

[![Reader CI](https://github.com/liuzhicheng199774/m7cat/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/liuzhicheng199774/m7cat/actions/workflows/ci.yml)

提出需求时描述当前体验、期望结果和交付范围即可。AI 助手从 [AGENTS.md](AGENTS.md) 开始，按 [贡献指南](CONTRIBUTING.md) 完成需求分析、设计、开发、验收和审查。仓库包含开发、测试、审查与发布四个 Skill。

日常开发在 Windows 上首次运行 `python scripts/check.py --setup`，以后运行 `python scripts/check.py`。该命令执行仓库检查、自动化回归、临时签名构建和 APK 校验，保留现有正式包与签名。使用 JDK 17 时可运行 `python scripts/check.py --quick` 跳过 APK 构建。设备测试另行执行。

[路线图](docs/ROADMAP.md) · [需求归档](docs/requirements/README.md) · [架构](docs/ARCHITECTURE.md) · [编码规范](docs/CODING-STANDARDS.md) · [发布与回退](docs/RELEASE.md)

## 开源

本项目采用 [Apache License 2.0](LICENSE)，提供 [NOTICE](NOTICE) 和[再分发说明](docs/DISTRIBUTION.md)。代码、绘图和文档在 AI 辅助下制作。APK 内可从「＋ 导入 → 隐私与开源许可」查看许可全文、内容来源和隐私说明。
