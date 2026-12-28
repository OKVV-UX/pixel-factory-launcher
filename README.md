# 像素工厂启动器（Mindustry 载体启动器）

一个**不需要把游戏安装到系统**的 Mindustry Android 启动器：导入未安装的 `.apk` 后，由启动器的 `:game` 进程直接注入目标 APK 的 dex、assets 与 native 库并启动游戏的 `AndroidLauncher`。每个导入的 APK 拥有独立实例与数据槽位，模组、存档、`settings.bin` 互不覆盖；内置自研性能优化与完整中文界面。

- 包名：`com.dsh.mindustrylauncher`
- 当前版本：**11.0**（versionCode 118）
- 适用系统：Android 5.0+（minSdk 21，targetSdk 30）
- 发布产物：`release/像素工厂启动器-11.0.apk`（Android 版）
- PC 版发布包：`release/pixel-factory-launcher-pc-11.0.zip`（Windows / Linux / macOS，源码在 `pc/`，同样挂在 v11.0 Release）
- 宣传片：`pixel-factory-launcher-promo-8.7.mp4`（v8.7 Release 资产，64 秒 1080p 原创配乐 + 中文逐字字幕；PC 版“关于”里也可点“观看宣传片”）
- 游戏截图（60 FPS 实测，Adreno 613）：

  ![游戏运行截图](docs/screenshot-game.jpg)

> ⚠️ 本启动器不包含 Mindustry 游戏本体，也不提供游戏 APK 下载。请使用你自己合法持有的游戏 APK。与 Mindustry 官方（Anuke）无关。

---

## 目录

- [功能特性](#功能特性)
- [工作原理](#工作原理)
- [自研性能优化](#自研性能优化)
- [PC 版（电脑端）](#pc-版电脑端)
- [宣传片](#宣传片)
- [使用步骤](#使用步骤)
- [模组说明](#模组说明)
- [目录结构](#目录结构)
- [构建说明](#构建说明)
- [兼容性与测试环境](#兼容性与测试环境)
- [常见问题 / 排障](#常见问题--排障)
- [更新记录](#更新记录)
- [免责声明与许可](#免责声明与许可)

---

## 功能特性

全中文界面、固定横屏，左侧固定导航、右侧独立滚动；六个标签页：**实例 / 模组 / 图形 / 诊断 / 设置 / 音乐**（早期版本的“版本”“存档/备份”标签已移除）。

### 实例
- 导入 `.apk` 安装包，由启动器直接以载体方式运行，不需要系统安装游戏。
- 实例 ID 为 `inst-<文件名 sha1 前 16 位>`，每个实例有独立数据槽位（`carrier_slots/<id>`），同包名不同版本（135.2 / 146 / 153 / 160.7 等同为 `io.anuke.mindustry`）也能各自隔离，模组、存档、`settings.bin` 与载体缓存互不覆盖。
- 实例详情显示真实包名、版本、构建号、是否已安装、安装包大小；支持“编辑详细信息”只修改启动器内的显示名称与头像（不改动 APK 文件、游戏代码/数据或原始模组名，不含备注字段），删除实例时一并清理。
- 右下角“当前实例”弹窗切换实例（自定义深色弹窗，非原生下拉框），切换后其余四页立即刷新一次。
- “当前实例 + 启动”仅实例页显示；实例页只显示当前实例详情，卡片仅保留“删除”。
- 实例页固定不滚动，其他页面独立纵向滚动，无 WebView 回弹。

### 模组
- 读取模组头像、完整元数据：名称、作者、版本、类型（代码模组 / 脚本或内容模组）、最低游戏版本、当前构建、兼容性、入口类 `main`、仓库地址、文件名与大小；卡片默认折叠，点击展开。
- 支持 `.zip` / `.jar` / 目录形式；支持 `mod.json` / `mod.hjson` / `plugin.json`、`icon.png`、`minGameVersion`。
- Java / 代码模组识别：包含 `.class`、`classes.dex` 或声明 `main` 的模组识别为“代码模组”。
- 版本隔离（默认开启）：只显示“模组最低游戏版本 ≤ 当前实例构建号”的模组，可按需关闭；被隐藏的不兼容模组可在模组页点“查看不兼容”展开，下载到不兼容模组时也会弹窗说明并可一键关闭版本隔离查看。
- 模组页“下载”：打开游戏内模组浏览器对应的 GitHub 列表（`Anuken/MindustryMods`），自动尝试 GitHub 直连与镜像（ghproxy.net / gh-proxy.com 等）；支持最低版本筛选、模糊搜索（多关键词、子序列匹配）、星标/相关度排序、已安装/代码模组/最低版本提示，Java 模组优先下载最新 Release jar。
- 自动汉化（设置页“文/英”开关，默认开启）：下载时检测压缩包 `bundles/`，已有中文语言包则不改，否则翻译其他语言文件生成 `bundle_zh_CN.properties`（保护颜色标记、占位符、格式符），并翻译 `mod.json` / `mod.hjson` / `plugin.json` 的英文简介；模组卡片简介默认折叠、点按展开，浏览/已安装/来源模组的英文简介在展开时自动翻译并缓存；只修改启动器下载到本地的模组副本，不改原仓库。
- 启用/禁用（读写实例 `settings.bin` 的 `mod-<name>-enabled` 与 `mods-disabled`）、删除、从导入来源目录导入。
- 清理 Mindustry 颜色标记（`[#000FF]`、`[green]` 等），统一纯白显示。
- 导入来源目录默认 `/sdcard/像素工厂/启动器/mods`（存在时；否则回退 `/sdcard/像素工厂/模组`），导入为复制到实例私有槽位，不会移动/删除来源目录里的原始文件。

### 音乐播放器
- 启动器内“音乐”页签与游戏内音乐弹窗共用本地 `kf` 目录与同一套播放逻辑。
- 本地音乐目录：`/storage/emulated/0/Android/data/com.dsh.mindustrylauncher/files/kf`（所有实例共享，不随实例切换清空或替换）；启动器音乐页支持“导入音乐”（系统文件选择器多选，自动复制到 `kf`，弹窗显示路径并尽量定位到该目录）。
- 游戏内播放器：主菜单“载入游戏”右侧与暂停菜单有“音乐”按钮（内置模组 `pfmusic` 1.6 实现，不修改游戏 APK/数据）；打开的是与游戏风格一致的 Mindustry 原生弹窗（BaseDialog，居中显示、不占满全屏），支持播放/暂停、上一首/下一首、15 秒快退/快进、音量、播放模式（顺序播放 / 单曲循环 / 随机播放）、停止、刷新列表与 kf 曲目列表；播放模式写入 kf 下 `.pfmusic_mode` 持久化。
- 启动器播放器功能：播放/暂停、上一首/下一首、15 秒快退/快进、进度、时长、音量、搜索、播放模式弹窗（顺序播放 / 单曲循环 / 随机播放，SharedPreferences 持久化）、播放列表滚动（整页锁定不滚动）、记住当前选中/播放曲目、启动时自动播放 kf 背景音乐；进入游戏时自动停止启动器音乐，避免与游戏内同时播放。
- 游戏内播放本地音乐时自动暂停游戏自带音乐（临时将 `musicvol` 置 0 并停止当前音乐，用 kf 下 `.pfmusic_musicvol` 标记原音量；暂停/停止恢复；崩溃后下次启动自动恢复）。
- 支持 mp3 / flac / wav / ogg / m4a / aac；不包含 QQ 音乐 / 网易云音乐登录或在线曲库。

### 图形
- 只显示游戏内“图形”菜单对应的设置项（白名单），动态跟随 `settings.bin` 增删；未知自定义键也能显示并保持原类型保存。
- 提供“流畅优先 / 均衡 / 原版默认”预设；流畅优先会联动开启载体极致性能渲染。
- 支持通过游戏设置键 `rust_bigcore` 与载体双大核开关配合。

### 诊断
- 设备信息、数据占用、性能摘要（真实 FPS、平均/最大帧时间、卡顿帧数、glcache 命中率、生命周期）。
- 查看载体日志、游戏崩溃日志、`carrier_error.txt`、`carrier_perf.log`；一键复制全部日志、生成完整诊断报告。
- 数据目录诊断、实例与模组列表诊断。

### 设置
- 权限状态与快捷入口（所有文件访问、安装未知应用、数据目录授权）。
- 自定义路径：模组目录、导入来源目录、存档目录、备份保存目录。
- 固定横屏：检测游戏内“锁定横屏”（`settings.bin` 的 `landscape`）与系统竖屏锁定/旋转方向，载体页与目标 `AndroidLauncher` 强制传感器横屏并在生命周期内持续纠正，修复竖屏锁定下游戏画面缩成中间一条的问题。
- 版本隔离开关。
- 自动汉化 / 英文简介翻译（“文/英”开关，默认开启）。
- 性能优化（重启游戏生效）：极致性能渲染（跳过阴影/光照/黑暗/Bloom，并额外跳过光照收集/护盾/天气；视觉粒子/特效跟随游戏内“建筑特效”设置，关闭则完全跳过、开启则正常显示，音效始终保留）、双大核绑定、SpriteBatch 排序优化、GLES 状态缓存。
- 内置模组（全版本通用，默认开启，自动适配各版本 `minGameVersion`）：`pfoptimizer` 1.6（低帧率动态降级、视觉特效跟随建筑特效、关闭 MI2 Utilities 建筑库存/物品数量标签、研究页打开时跳过世界渲染只保留研究界面，退出自动恢复）与 `pfmusic` 1.6（游戏内音乐播放器）。
- 本地音乐播放器（“音乐”页签）：详见下方“音乐播放器”说明；启动器启动时可选自动播放 kf 背景音乐。
- 游戏画面比例：16:9（默认）或跟随屏幕，保持比例不拉伸，黑边填充。
- 自定义背景：从相册/图片选择器选图，居中裁切（`background-size: cover`）、不拉伸，持久保存，可恢复默认。
- 所有确认弹窗、选择器、Toast 均为启动器自定义深色样式，不使用系统原生 `confirm` / `select` / Toast（页面不可用时才回退系统 Toast）。

---

## 工作原理

1. **载体启动**（`CarrierActivity`，运行在 `:game` 进程）
   - 读取导入的 APK，使用 `DexClassLoader` 加载目标 APK 的 `classes.dex`。
   - 解压目标 APK 对应 ABI 的 `.so`（`arm64-v8a` / `armeabi-v7a`）并 `System.load`；反射设置 `arc.util.SharedLibraryLoader.setLoaded(name)` 避免重复加载。
   - 通过 `AssetManager.addAssetPath` 挂载目标 APK 的 assets。
   - 反射启动 `mindustry.android.AndroidLauncher`（可指定目标类）。
2. **实例隔离**
   - 每个实例 ID 对应 `filesDir/carrier_slots/<safeId>` 数据槽位，同时映射目标包名的存档、`settings.bin`、`mods` 等目录。
   - 146 / 153 / 160.7 虽然包名同为 `io.anuke.mindustry`，仍按实例槽位隔离。
3. **覆盖层注入**（可选）
   - `assets/carrier/` 内按游戏构建号提供四个版本的独立覆盖包：`override_{135,146,153,160}_{renderer,gl20,batch}.zip`，各自为精简的 `classes.dex`，启动时按构建号选择注入。
   - 内置模组 `pfoptimizer` 开启时注入 Renderer/EffectState/Effect 覆盖层；研究页打开（`HotOpt.skipWorldDrawForUi()`）时跳过世界渲染并清屏，仅保留研究界面 UI，退出自动恢复。
   - `ovr_mask` 位掩码控制三层（1=Renderer，2=GL20，4=SpriteBatch）；安全模式不注入任何覆盖层。
4. **模组隔离**
   - 每个实例的模组目录为 `<slot>/mods`；导入模组时复制到该目录，原始来源目录保持不变。
   - 模组启用状态写入目标 `settings.bin`，不修改来源 zip。

---

## 自研性能优化

1. **Renderer 覆盖（135.2 / 146 / 153 / 160.7）**
   - 极致性能渲染（`carrier_fast`）开启时跳过阴影、光照、黑暗、Bloom 四个全屏后期通道；视觉粒子/特效严格跟随游戏内“建筑特效”开关（关闭则完全不创建不绘制；极致性能或低帧率动态降级时同样跳过，开启则正常显示），音效由 `HotOpt.effectsEnabled` 始终保留。
   - 研究页优化：`pfoptimizer` 脚本调用 `HotOpt.setResearchOpt(true)`，检测到 `Vars.ui.research.isShown()` 为真时清屏并让 `Renderer.draw` 提前返回，跳过世界渲染，退出研究页自动恢复。
   - 四个版本（135.2 / 146 / 153 / 160.7）的 Renderer 覆盖包由干净原始 smali 重建，修复 146 `Renderer.draw` 的 VerifyError（`register v2 Conflict expected Float`）；覆盖包包含 Renderer + EffectState + Effect，并通过类/字段/方法引用核对。
   - 在帧首/帧尾插入 `FrameStats`，统计真实渲染 FPS、平均/最大帧时间与卡顿帧数，供诊断页读取。
2. **AndroidGL20 覆盖 + GLES 状态缓存（GLCache）**
   - 缓存并跳过重复的纹理 / FBO / Renderbuffer / Shader / `glEnable` / `glDisable` / 混合 / 视口 / 裁剪 / 深度 / 颜色 / 清屏等状态调用。
   - 缓冲绑定不做跳过（避免 GLES3 VAO 的 `ELEMENT_ARRAY_BUFFER` 状态错乱）；`glActiveTexture` 始终真实执行；暂停恢复时安全处理纹理单元。
3. **SpriteBatch 覆盖**
   - 批处理排序前先做 O(n) 有序检测，已排序时跳过排序；153/160 使用快速复制到 copy 缓冲。
4. **载体级功能**
    - **双大核原生库 `libcarrier_opt.so`**：纯 syscall 无 libc 依赖，读取 `/sys/devices/system/cpu/cpu*/cpufreq` 检测最高频大核，把 GLThread / main / RenderThread 绑定到大核并提升调度优先级。
   - **16:9 画面比例**：把目标游戏 `GLSurfaceView` 布局为居中 16:9 区域，背景黑色填充，保持比例不拉伸；切换“跟随屏幕”后铺满。
   - **Rust 精确帧限速**（`rust-src/`）：`libmindustry_rust.so` 供 135.2 游戏内 `mindustry.RustBridge` 使用；老版本 135.2 的 `fpscap` 使用 `Thread.sleep`，剩余等待小于 2ms 时容易睡过头导致 60→30 掉帧，Rust 版在剩余 <2ms 时不睡、交给 Android vsync，剩余 >2ms 时先睡再自旋最后 1ms；同时修复 `RustBridge.loaded` 被重置的问题。
   - 宿主声明 `largeHeap`、`isGame`、`appCategory=game`。
5. **安全与回退**
   - 渲染分辨率缩放与安全模式已移除。
   - Renderer / AndroidGL20 / SpriteBatch 覆盖包严格按版本匹配（135.2 / 146 / 153 / 160.7）；覆盖包每次启动从 APK 重新提取，失败会写入 `carrier_perf.log`。

---

## 使用步骤

1. 安装 `release/像素工厂启动器-11.0.apk`（首次安装需允许安装未知应用）。
2. 打开启动器，按提示开启“所有文件访问权限”（Android 设置 → 特殊应用权限 → 所有文件访问）。
3. 进入“设置”页，点击“授权数据目录”，在系统选择器停在内部存储的 `Android` 这一层，直接点“使用此文件夹”（不要进入 `Android/data` 子目录）。
4. 回到“实例”页，点击“导入安装包”，选择手机里的 Mindustry APK。
5. 点击右下角“启动”即可通过载体运行；不同版本 APK 可同时导入为多个实例。
6. 需要模组时，把 `.zip` / `.jar` 放入默认来源目录 `/sdcard/像素工厂/启动器/mods`（或设置页自定义），在“模组”页导入到当前实例。

> 更完整的旧版图文说明见 `docs/使用说明.md`（保留历史版本内容）；以本 README 与 `docs/启动器说明.txt` 的最新修订为准。

---

## 模组说明

- 支持脚本/内容模组与 Java/代码模组；支持 Mindustry 的 `mod.json`、`mod.hjson`、`plugin.json`。
- 模组可包含自定义 GLSL 着色器（非 `16:9` 缩放不改变逻辑分辨率，不会破坏着色器坐标）。
- 模组启用状态存储在实例数据槽位的 `settings.bin`，不会修改原始模组 zip。
- 启动器导入模组时会把文件复制到实例私有目录；修改来源目录中的 zip 后，需要在启动器“模组”页删除旧副本并重新导入，才能让游戏内副本同步。
- 启动器内置两个通用模组 `pfmusic`（游戏内音乐播放器）与 `pfoptimizer`（性能优化），自动安装并适配 135.2 / 146 / 153 / 160.7；`/sdcard/像素工厂/启动器/mods` 中为个人模组存放目录，不属于本仓库。

---

## PC 版（电脑端）

同一仓库、同一 **v11.0 Release** 还提供专门给电脑玩家使用的 PC 版启动器（`pc/` 目录，发布包 `release/pixel-factory-launcher-pc-11.0.zip`）。Windows / Linux / macOS 均可运行，需要 Java 8 或更高版本（Mindustry PC 版本本身也需要 Java）。

- 启动方式：解压后 Windows 双击 `启动器.bat`；Linux/macOS 运行 `./启动器.sh`；或 `java -jar PixelFactoryLauncher-PC-11.0.jar`
- 实例：导入 Mindustry 桌面版 `Mindustry.jar`（或“自动检测 Steam 安装”：解析 `steamapps/libraryfolders.vdf`、Windows 注册表与常见路径，支持其他盘符/自定义库），查看 JAR、版本、数据目录、运行状态；支持切换、重命名、修改版本号、删除、启动/停止
- 模组：读取头像与完整元数据，卡片折叠/展开，导入（`.zip`/`.jar`，可多选）、启用/禁用、删除、刷新、版本隔离（按实例版本号过滤）
- 图形：读写游戏 `settings.bin`，提供“流畅优先 / 均衡 / 原版默认”预设；首次修改前备份为 `settings.bin.pc.bak`
- 诊断：系统/Java/内存信息、实例信息与启动命令、数据占用、`last_log.txt` / `launch.log` / `crashes` 日志查看、复制诊断报告
- 设置：Java 路径（留空时优先使用游戏目录自带的 `jre`/`runtime`，否则用当前 Java）、最大内存（`-Xmx`）、JVM / 游戏附加参数、当前实例数据目录模式（系统默认 / 实例隔离）、版本隔离开关、复制系统数据到隔离目录；“关于”里可观看宣传片
- 数据目录隔离：实例隔离模式下启动游戏时通过环境变量（Windows `APPDATA` / Linux `XDG_DATA_HOME` / macOS `-Duser.home`）把 `settings.bin`、`mods`、`saves` 等读写到该实例自己的目录，多实例互不覆盖
- 截图与更详细说明见 [`pc/README.md`](pc/README.md) 与 `pc/使用说明.txt`

| 实例 | 模组 |
| --- | --- |
| ![PC 实例页](pc/screenshots/instances.png) | ![PC 模组页](pc/screenshots/mods.png) |

| 图形 | 设置 |
| --- | --- |
| ![PC 图形页](pc/screenshots/graphics.png) | ![PC 设置页](pc/screenshots/settings.png) |

---

## 宣传片

[![像素工厂启动器宣传片预览](docs/promo-preview.gif)](https://github.com/OKVV-UX/pixel-factory-launcher/releases/download/v8.7/pixel-factory-launcher-promo-8.7.mp4)

- 时长 64 秒 · 1920×1080 · 30fps · H.264 + AAC
- 原创电子配乐（贴合游戏风格的合成器/鼓点，无版权问题，无人声）
- 中文逐字打字机字幕，主要展示 PC 版五个页面与弹窗
- 片尾强调 **双端通用**（宣传片为 8.7 版：Android 载体启动器 8.7 + PC 版启动器 8.7）；当前 11.0 双端同样同仓库、v11.0 Release 同步发布
- 下载/在线播放：[`pixel-factory-launcher-promo-8.7.mp4`](https://github.com/OKVV-UX/pixel-factory-launcher/releases/download/v8.7/pixel-factory-launcher-promo-8.7.mp4)
- PC 版启动器“设置 → 关于”里也有“观看宣传片”按钮，会外链打开该视频

---

## 目录结构

```text
.
├── AndroidManifest.xml                # 宿主清单（包名/权限/:game 载体 Activity）
├── src/com/dsh/mindustrylauncher/     # 启动器 Java 源码（约 4300 行）
│   ├── MainActivity.java              # WebView 主界面入口
│   ├── LauncherBridge.java            # @JavascriptInterface 桥接层（核心逻辑）
│   ├── CarrierActivity.java           # :game 进程载体：注入 dex/assets/so 并启动游戏
│   ├── GLCache.java                   # GLES 状态缓存（返回值约定：true=执行真实 GL 调用）
│   ├── HotOpt.java                    # 高负载优化/粒子与标签开关
│   ├── MusicActivity.java             # 本地音乐播放器界面 / 文件导入
│   ├── MusicManager.java              # 本地音乐 MediaPlayer 播放内核
│   ├── ModBrowser.java                # 模组下载/镜像/自动汉化
│   ├── FrameStats.java                # 帧率/帧时间统计
│   ├── SettingsBin.java               # 读写游戏 settings.bin
│   ├── Fs.java                        # 文件/挂载路径工具
│   └── InstallResultReceiver.java     # 安装结果广播接收
├── assets/
│   ├── index.html                     # 启动器全部界面（HTML/CSS/JS）
│   ├── builtin/                       # 内置优化模组 + 音乐入口模组
│   ├── music/index.html               # 内置音乐播放器界面
│   ├── logo.png                       # MINDUSTRY 标题 Logo
│   ├── fonts/                         # font.woff、tech.ttf
│   └── carrier/                       # libcarrier_opt.so + override_* 覆盖包
├── res/drawable/ic_launcher.png       # 应用图标
├── csrc/carrier_opt.c                 # 双大核绑定原生库源码
├── rust-src/                          # 135.2 Rust 精确帧限速 JNI 模块源码
├── docs/
│   ├── 使用说明.md                    # 使用说明（11.0）
│   ├── 启动器说明.txt                 # 完整更新记录（至 11.0）
│   └── screenshot-game.jpg            # 游戏内 60 FPS 实测截图
├── pc/                                # PC 版（Windows / Linux / macOS）源码与说明
│   ├── src/com/dsh/mindustrylauncher/pc/
│   ├── res/pc_res/                    # logo/字体/图标资源
│   ├── screenshots/                   # PC 版界面截图
│   ├── build.sh / build.bat
│   ├── README.md / 使用说明.txt
├── release/
│   ├── 像素工厂启动器-11.0.apk        # Android 已签名发布 APK
│   └── pixel-factory-launcher-pc-11.0.zip # PC 版发布包（jar + bat + sh + 说明）
```

---

## 构建说明

仓库内已包含预编译的 `assets/carrier/libcarrier_opt.so`、`assets/carrier/override_*.zip` 与 `rust-src/` 源码。重建步骤概要：

1. **Java / APK**
   - 环境：JDK 8、Android SDK build-tools（`aapt2`、`d8`、`zipalign`、`apksigner`）与 `android.jar`（API 30）。
   - `aapt2 compile res/` 后 `aapt2 link` 合并 `AndroidManifest.xml` 与 `assets/` 生成基础 APK。
   - `javac -source 8 -target 8 -cp android.jar` 编译 `src/`，再用 `d8 --lib android.jar` 生成 `classes.dex`。
   - 将 `classes.dex` 加入 APK，`zipalign -p 4`，`apksigner sign` 签名；如要覆盖安装旧版本，需使用与旧版本相同的签名密钥。
2. **C 原生库**（可选）
   - 用 Android NDK clang 以 `aarch64-linux-android` 目标编译 `csrc/carrier_opt.c` 为 `libcarrier_opt.so`，放入 `assets/carrier/`。
3. **Rust 模块**（可选）
   - 见 `rust-src/说明.txt`：配置 rustup 与 `aarch64-linux-android` 目标，`cargo build --release --target aarch64-linux-android`，产物 `libmindustry_rust.so`。
4. **覆盖层 `override_*.zip`**
   - 由修改后的 Mindustry/Arc 类编译为 dex 后打包；本仓库只保留预编译产物，不包含覆盖层的 Java 源码（见下方许可说明）。

---

## 兼容性与测试环境

- 测试设备：vivo V2444A（Android 15 / SDK 35，arm64，2×2.2GHz 大核 + 6×1.958GHz 小核，Adreno 613 / OpenGL ES 3.2，11.2GB 运存）。
- 游戏版本：Mindustry 135.2、146、153、160.7（覆盖层按构建号自动匹配）。
- 模组：支持脚本/内容模组与 Java/代码模组；支持 Java 8 字节码与自定义 GLSL。
- 截图中的 60 FPS 为优化后实测（配合脚本模组性能优化）。

---

## 常见问题 / 排障

**画面异常 / 闪退排查流程**
1. 在启动器设置页关闭“极致性能渲染”“GLES 状态缓存”“SpriteBatch 排序优化”“双大核绑定”后重启游戏测试。
2. 若仍异常，关闭“内置性能优化模组”并重启游戏。
3. 打开“诊断”页复制日志或生成报告反馈。

**其他提示**
- 无法读取 `Android/data` 下的存档/模组：请在设置页重新“授权数据目录”，系统选择器停在 `Android` 层点击“使用此文件夹”。
- 修改了模组目录里的 zip 但游戏内不生效：模组导入时会复制到实例私有槽位，需要在模组页删除后重新导入。
- 切换游戏版本后模组列表变少：版本隔离默认开启，只显示兼容当前构建号的模组，可在设置页关闭；也可在模组页点“查看不兼容”查看被隐藏的模组。
- 下载模组后找不到：若下载的模组最低版本高于当前实例构建，会被版本隔离隐藏，下载完成弹窗可直接关闭版本隔离并查看，或点模组页“查看不兼容”。
- 模组简介/语言包没有汉化：确认“设置 → 自动汉化 / 英文简介翻译（文/英）”已开启；翻译接口需要联网，首次翻译会稍慢，成功后缓存。
- 诊断页可生成完整报告，包含载体开关状态、实例列表、模组列表、settings、`carrier_error.txt`、`carrier_perf.log`。

---

## 更新记录

完整更新记录见 [`docs/启动器说明.txt`](docs/启动器说明.txt)（从早期版本到 11.0）。当前版本 11.0（versionCode 118）主要包含：

- 10.1–10.9：音乐播放器完善（进入游戏自动暂停、模式与曲目记忆、15 秒快退/快进、暂停游戏自带音乐并支持崩溃恢复、`kf` 目录全实例共享）、内置模组自动安装与头像、512×512 启动器图标、切换实例自动同步内置模组。
- 10.10：修复 146/153 启动闪退（Renderer `VerifyError`），四个版本 Renderer 覆盖包从干净原始 smali 重建；粒子/视觉特效跟随“建筑特效”。
- 10.11：内置模组 `minGameVersion` 自动适配（135.x → 135，146 及以上 → 136 且 `legacyCompatible=true`），消除 146 模组“不兼容”。
- 11.0：10 系列正式版，整合 10.12 的全部修复：146 闪退与内置模组兼容、`pfoptimizer` 1.6 研究页异常卡顿优化（打开研究页跳过世界渲染并清屏，只保留研究界面 UI，退出自动恢复）；PC 版同步 11.0。
- 10.0：新增启动器“音乐”页签与本地 kf 目录背景音乐播放器；游戏主菜单/暂停菜单“音乐”按钮（内置模组实现）。10.0 修订（versionCode 104）：修复启动器音乐页识别 kf 音乐、按键/侧边栏/Logo 缩小以完整显示、粒子特效跟随游戏“建筑特效”设置、游戏内播放器改为原生弹窗（非全屏、游戏风格）、主菜单“载入游戏”右侧加入音乐按钮。
- 模组 Java/代码模组识别修复（`.class` / `classes.dex` / `main`）。
- 模组名称、作者、简介清理 Mindustry 颜色标记，统一纯白显示。
- 自 6.x 起的自研渲染优化、GLES 状态缓存、SpriteBatch 优化、双大核、16:9 画面比例、自定义背景等。
- 8.7 修订：默认模组来源目录为 `/sdcard/像素工厂/启动器/mods`（存在时），不移动/复制/删除该目录里的原始模组。
- 9.1 - 9.9：内置性能优化模组（动态画质降级、MI2 Utilities 库存标签关闭）、粒子特效跳过且保留音效、修复 GLES 缓存返回值反转、覆盖包缓存强制刷新、嵌套 bundles/mod.json 翻译支持。
- 9.0（汇集 8.8 / 8.9 小版本更新）：
  - 实例“编辑详细信息”只保留自定义显示名称与头像，仅保存在启动器内，不改 APK 底层名称/代码/数据。
  - 模组页新增“下载”：游戏内模组浏览器 GitHub 列表（含镜像回退、进度显示、Java Release jar 优先），支持最低版本筛选、模糊搜索、相关度/星标排序；模组简介默认折叠、点按展开。
  - 自动汉化与英文简介翻译（设置页“文/英”开关，默认开启）：下载时生成中文语言包并翻译英文简介；启动器内展开的英文简介按需翻译并缓存。
  - 修复竖屏锁定下游戏画面缩成中间一条：检测游戏“锁定横屏”与系统方向锁定，强制传感器横屏并持续纠正。
  - 修复下载到不兼容当前构建的模组后被版本隔离隐藏而看不到的问题（弹窗说明 + 查看不兼容）。

---

## 免责声明与许可

- 本项目**仅供学习与个人使用**，与 Mindustry 官方（Anuke）及任何游戏发行方无关。
- 本仓库**不包含任何 Mindustry 游戏本体**，也不提供游戏 APK 下载；请使用你自己合法持有的游戏安装包。
- `assets/logo.png`、`assets/fonts/font.woff`、`assets/fonts/tech.ttf` 以及 `assets/carrier/override_*.zip` 源自 Mindustry 游戏（Mindustry 采用 GPLv3 许可），相关版权归原作者所有；如你公开分发或修改这些衍生内容，请遵守 GPLv3 及原项目的许可要求。
- 通过载体注入、覆盖层修改运行游戏可能违反游戏的服务条款或当地法律，使用风险由使用者自行承担。
- 启动器自身源码未附正式开源许可证；转载或二次分发请注明来源并保留本说明。
