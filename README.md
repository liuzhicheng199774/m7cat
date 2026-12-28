# 本地翻页阅读器

把 TXT 或文字 EPUB 导入手机，断网也能读。无需登录，没有广告、视频解锁、统计 SDK 或在线书城。阅读进度、书签和偏好保存在本机。

**[下载 v1.1.0 签名 APK](https://github.com/liuzhicheng199774/m7cat/releases/download/v1.1.0/OfflineReader-1.1.0.apk)**　·　[版本说明](CHANGELOG.md)　·　[隐私说明](PRIVACY.txt)　·　[Apache-2.0](LICENSE)

**上滑看下一页，下滑回上一页。** 默认也支持左右滑动。点正文中间，打开「设置 → 手势」，可切换到「仅上下」或「仅左右」。每次滑动翻一整页，支持跨章。

| 本地书架 | 翻页练习 | 阅读设置 |
| --- | --- | --- |
| ![书架和续读进度](docs/screens/library.png) | ![向上滑动看下一页](docs/screens/reader.png) | ![三种手势方向](docs/screens/gestures.png) |

## 安装与升级

安装包为 Android APK，最低 Android 6.0，无原生 CPU 库。在 Android 9 模拟器上通过了安装、覆盖升级和阅读测试。**尚未在鸿蒙真机或卓易通上验证**，本版本没有原生 HAP。

1. 将 `OfflineReader-1.1.0.apk` 传到手机。可直接安装 Android 软件的系统用文件管理器打开。老用户请先保留原书，直接覆盖安装，避免卸载后丢失进度。
2. 使用鸿蒙设备时，按[华为的安装说明](https://consumer.huawei.com/cn/support/content/zh-cn16061787/)尝试通过卓易通打开 APK。能否安装取决于设备和宿主支持，首次配置和系统安全检查可能需要网络。请保留系统安全保护。
3. 点「导入本地书」。使用卓易通时可尝试「我的设备（鸿蒙）」或 MyHarmonyDevice → Download，参见[华为文件选择说明](https://consumer.huawei.com/cn/support/content/zh-cn16048495/)。也可以使用文件互传，或点「＋ 导入 → 粘贴文本」。
4. 暂时没有文件时，点「＋ 导入 → 试读《翻页练习》」。这是随包提供的 AI 生成操作示例。

可用 PowerShell 的 `Get-FileHash .\OfflineReader-1.1.0.apk` 核对[发布包 SHA-256 和签名指纹](docs/TEST-RESULTS.md)。

## 阅读操作

| 想做什么 | 操作 |
| --- | --- |
| 加书和续读 | 在系统选择器中选书，或通过支持分享或打开文件的应用导入。改名后重新导入相同文件会打开已有副本。点书架上方的卡片续读。 |
| 手动翻页 | 上滑、左滑或轻点右侧看下一页。下滑、右滑或轻点左侧看上一页。中间区域切换工具栏。还可以打开音量键翻页，或关闭翻页动画。 |
| 自动翻页 | 点正文中间 → 自动翻页。默认每页 12 秒，触摸正文可暂停，再调为 3–60 秒或退出。支持自动跨章，到末页停止，离开前台会暂停。 |
| 查找和标记 | 从工具栏跳章、拖动全书进度、查看目录、增删书签或使用放大镜在书内精确查找。最多列出 200 处匹配。 |
| 调整排版 | 可选 14–32 号字、三档行距和边距、白纸、米纸、浅绿和夜间。亮度仅作用在阅读窗口。重新排版时按原文位置恢复。 |
| 移除一本书 | 长按书目或点省略号确认移除，删除本机阅读副本、书签和进度，保留外部原件。 |

### 支持范围

- TXT 支持 UTF-8、GB18030（含常见 GBK）、带 BOM 的 UTF-16。识别常见中英文章名。长章约每两万 UTF-16 单元拆段，段落空白按阅读版式整理。
- EPUB 仅支持无加密、以标准 XHTML 为正文的文字书。按书脊顺序提取文字，不保留插图、复杂样式或交互。单个解析的 XML 或 XHTML 文件限 4 MiB，解析内容累计限 64 MiB。
- 单个导入文件上限 64 MiB，最多 5 万节。暂不支持 PDF、MOBI、漫画和连续滚屏。
- 仅导入有权使用的内容。副本没有额外加密，应用没有云端备份。卸载、清除数据或清空宿主空间可能导致本地书、粘贴内容和进度丢失。请保留原件。

## 从源码构建

使用 Windows x64 和 Python 3.10 或更高版本。首次执行前请阅读[构建工具和再分发说明](docs/DISTRIBUTION.md)。初始化时从 Amazon 和 Google 下载缺少的工具，核对摘要后放入 `.toolchain`，随后可离线构建。

```powershell
python build.py --setup
python tests/run.py
python tests/check_release.py
```

以后运行 `python build.py` 即可。输出文件为 `dist/OfflineReader-1.1.0.apk`。首次构建会在 `.signing` 生成本机密钥和口令，请私下妥善备份，切勿提交或分发。新签名不能覆盖安装本仓库发布的 APK。

Android 集成测试会安装测试包、写入测试书并重置偏好。仅在**专用模拟器**进行，先构建 APK，再将 adb 加入 PATH 或放在 `.toolchain/platform-tools`，运行 `python tests/android/run.py emulator-5572`，按实际情况替换设备编号。

[功能范围](docs/PRODUCT.md) · [交互设计](docs/DESIGN.md) · [测试计划](docs/TEST-PLAN.md) · [实测记录](docs/TEST-RESULTS.md)

## 开源

本项目采用 [Apache License 2.0](LICENSE)，提供 [NOTICE](NOTICE) 和[再分发说明](docs/DISTRIBUTION.md)。代码、绘图和文档在 AI 辅助下制作。APK 内可从「＋ 导入 → 隐私与开源许可」查看许可全文、内容来源和隐私说明。
