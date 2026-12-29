# 阅读器架构

基线为 v1.2.0。应用是单进程 Android APK，包名 `cn.moye.reader`，最低 API 23，目标 API 34。两个 Activity 使用平台控件和自绘 View。无应用服务器、网络权限或第三方运行库。鸿蒙通过卓易通运行 APK，实际验证范围见 [设备记录](TEST-RESULTS.md)。

## 从入口到正文

```mermaid
flowchart LR
    Input[选择文件 / 分享 / 粘贴 / 练习] --> Shelf[MainActivity]
    Shelf --> Import[Importer]
    Import -->|书脊和正文| EPUB[Epub]
    Import -->|提交副本| Files[(text + index)]
    Files --> Book
    Shelf -->|图书 ID| Activity[ReaderActivity]
    Book --> Page[ReaderPage]
    Activity --> Page
    Activity --> Library[ReaderLibrary]
    Book --> Library
    Library -->|原文位置| Page
    Page --> Scroll[Flow + ScrollPosition]
    Page --> Paged[Page + PageGesture]
    Activity --> Prefs[(SharedPreferences)]
    Page --> Prefs
```

源码在 [cn.moye.reader](../app/src/main/java/cn/moye/reader/)。从改动场景选择入口。

| 改动 | 关键职责 | 主要回归 |
| --- | --- | --- |
| 书架、选择文件、分享 | [MainActivity](../app/src/main/java/cn/moye/reader/MainActivity.java) 用单工作线程串行导入与刷新。ShelfArt 绘制展示资源。只有书架对外导出 | H02、I03、I04、R05 |
| 文本和 EPUB | [Importer](../app/src/main/java/cn/moye/reader/Importer.java) 复制去重、解码、切章和提交。Epub 按书脊读 ZIP 内 XHTML，Book 校验索引并按章随机读取 | I01–I03、ImportTests |
| 版式和移动 | [ReaderPage](../app/src/main/java/cn/moye/reader/ReaderPage.java) 用 StaticLayout 排版。Flow 管连续滚动，Page 管整页。ScrollPosition 处理跨章坐标，PageGesture 判定方向与轻点 | R01–R04、V01–V03、C01–C06 |
| 自动阅读、弹层和焦点 | [ReaderActivity](../app/src/main/java/cn/moye/reader/ReaderActivity.java) 协调页面与单一推进回调，ReaderTheme 提供全局阅读偏好与主题 | A01–A05、C03–C05、H05 |
| 目录、书签和查找 | [ReaderLibrary](../app/src/main/java/cn/moye/reader/ReaderLibrary.java) 在工作线程按章查找，最多返回 200 处。关闭或替换任务后忽略旧结果 | R03、R05，补充搜索取消与定位实测 |

编号详见 [测试计划](TEST-PLAN.md)。表中列的是回归范围，结果以当次测试证据为准。

## 数据契约

1. 选择的输入流写入私有目录中的 `import-*.part`，同时计算原始字节 SHA-256。相同内容改名重导仍定位同一 ID。有效副本可复用，损坏副本可用原件重建。
2. 在对应 `.work` 目录构造 `text` 和 `index`，完成后重命名为 `filesDir/<64 位小写十六进制 ID>/`。失败时清理临时文件，刷新时清理中断残留。移除时只处理应用副本和本书记录。
3. `text` 为整理后的 UTF-16BE 正文。`index` 按 DataOutputStream 顺序写入书名和格式（writeUTF）、正文长度和章节数（int）、各章标题和起点（writeUTF、int）。首章起点为 0，后续严格递增。读取偏移按 UTF-16 代码单元计算，字节位置等于偏移乘二。
4. `book_<id>` 保存 `opened`、`position`、`subLine`、`finished`、`marks`、`automatic`。书签为原文偏移的字符串集合。`reader` 保存字号、纸色、夜间、行距、边距、亮度、速度、动画、音量键、`continuous`、`swipeMode` 及提示标记。旧书缺少行内比例时使用 0，缺少自动开关时默认关闭。
5. 副本没有额外加密。修改格式前须考虑旧版没有显式格式版本，先准备旧数据样本和失败恢复方案，详见 [存储决策](decisions/002-storage.md)。

## 自动阅读与渲染

`enabledAuto` 表示本书的用户选择，`running` 表示此刻有回调在推进。`canAdvance()` 要求开关开启、处于前台且窗口有焦点、正文可用、没有弹层或手势占用、未到末尾。

- `syncAuto()` 按条件开始一次调度。连续模式逐帧按屏高和经过时间推进，慢帧最多追赶 100 毫秒。整页模式以秒数设定下一次回调。
- `holdAuto()` 移除回调和常亮。触摸、惯性、菜单、失焦或书末仅暂停。松手结束惯性、收起面板、回到前台或往回翻后重新判断。显式退出才清除用户选择。
- 连续模式保留可见章及相邻章的排版，保存首行偏移与行内比例。移动期间约每 1.5 秒保存进度，操作结束或失焦时也保存。分页重排按原文定位，页码仅用于展示。

## 性能与失败边界

单本输入上限 64 MiB，最多 5 万节，长章约每 2 万 UTF-16 单元分段。EPUB 只解析包内文件，单个解析文件上限 4 MiB，累计 64 MiB。避免把整本书读入主线程或移除边界校验。纯 Java 回归的导入测试有 96 MiB 堆限制，不能由此推断所有真机性能。

构建使用 [build.py](../build.py) 编排 aapt2、javac、D8、zipalign 和 apksigner。日常与 CI 通过 [检查脚本](../scripts/check.py) 复用构建并隔离签名，正式发布见 [发布规范](RELEASE.md)。
