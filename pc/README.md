# 像素工厂启动器 · PC 版 10.12

专门用于在电脑上玩 Mindustry 的配套启动器（Windows / Linux / macOS，Java 8+）。与 Android 版 10.12 同在 **v10.12 Release** 发布。

- 发布包：`pixel-factory-launcher-pc-10.12.zip`（也在本仓库 `release/` 目录）
- 运行方式：解压后 Windows 双击 `启动器.bat`；Linux/macOS 运行 `./启动器.sh`；或 `java -jar PixelFactoryLauncher-PC-10.12.jar`
- 详细使用说明见 [`使用说明.txt`](使用说明.txt)

![实例页](screenshots/instances.png)

## 功能

- **实例**：导入 Mindustry 桌面版 `Mindustry.jar`（或自动检测 Steam 安装：解析 `steamapps/libraryfolders.vdf`、Windows 注册表与常见路径，支持其他盘符/自定义 Steam 库，自动选取 `Mindustry.jar`），显示包名/JAR/版本/数据目录/运行状态；支持切换、重命名、修改版本号、删除、启动/停止。实例默认共享系统 Mindustry 数据目录，也可切换为实例隔离目录。
- **模组**：读取头像与完整元数据（作者、版本、类型、最低游戏版本、兼容性、入口类、仓库、大小）；卡片默认折叠，点击展开；支持导入（`.zip` / `.jar`，可多选）、启用/禁用、删除、刷新、版本隔离（按实例版本号过滤）。
- **图形**：与游戏“图形”设置对应，读写 `settings.bin`；提供“流畅优先 / 均衡 / 原版默认”预设；首次修改前备份为 `settings.bin.pc.bak`。
- **诊断**：系统/Java/内存信息、实例信息与启动命令、数据占用、`last_log.txt` / `launch.log` / `crashes` 日志查看、一键复制诊断报告。
- **设置**：Java 路径（留空时优先使用游戏目录自带的 `jre`/`runtime`，否则使用当前 Java）、最大内存（`-Xmx`）、JVM / 游戏附加参数、当前实例数据目录模式（系统默认 / 实例隔离）、版本隔离开关、复制系统数据到隔离目录、关于与项目链接。

## 数据目录隔离原理

桌面版 Mindustry 的数据目录由 Arc 的 `OS.getAppDataDirectoryString("Mindustry")` 决定：

| 系统 | 默认数据目录 |
| --- | --- |
| Windows | `%APPDATA%\Mindustry` |
| Linux | `$XDG_DATA_HOME/Mindustry` 或 `~/.local/share/Mindustry` |
| macOS | `~/Library/Application Support/Mindustry` |

启动器对“实例隔离”模式的实例，在启动子进程时设置对应环境变量/参数：

- Windows：`APPDATA` = `<实例目录>/data` → 游戏数据目录为 `<实例目录>/data/Mindustry`
- Linux：`XDG_DATA_HOME` = `<实例目录>/data` → 游戏数据目录为 `<实例目录>/data/Mindustry`
- macOS：`-Duser.home=<实例目录>/data` → 游戏数据目录为 `<实例目录>/data/Library/Application Support/Mindustry`

因此各实例的 `settings.bin`、`mods`、`saves`、`schematics` 互不覆盖，同时不需要修改游戏本体。

## 宣传片

宣传片（64 秒，1080p，原创电子配乐，无配音、中文逐字打字字幕）在 v8.7 Release 资产（v9.0 继续沿用）：
[`pixel-factory-launcher-promo-8.7.mp4`](https://github.com/OKVV-UX/pixel-factory-launcher/releases/download/v8.7/pixel-factory-launcher-promo-8.7.mp4)
PC 版启动器“关于”里也有“观看宣传片”按钮。

## 宣传片

[![宣传片预览](../docs/promo-preview.gif)](https://github.com/OKVV-UX/pixel-factory-launcher/releases/download/v8.7/pixel-factory-launcher-promo-8.7.mp4)

（64 秒 1080p，原创配乐 + 中文逐字字幕，片尾“双端通用”；PC 版“设置 → 关于”里也有“观看宣传片”按钮。）

## 截图

| 模组 | 图形 |
| --- | --- |
| ![模组页](screenshots/mods.png) | ![图形页](screenshots/graphics.png) |

| 诊断 | 设置 |
| --- | --- |
| ![诊断页](screenshots/diag.png) | ![设置页](screenshots/settings.png) |

| 切换实例弹窗 |
| --- |
| ![切换实例](screenshots/switch.png) |

## 目录结构

```text
pc/
├── src/com/dsh/mindustrylauncher/pc/
│   ├── Main.java               # 入口
│   ├── MainFrame.java          # 主窗口与五个页面
│   ├── Ui.java                 # 主题、字体、自定义控件
│   ├── Dialogs.java            # 自定义深色弹窗（确认/输入/选择）
│   ├── LauncherStore.java      # 配置与实例（config.properties）
│   ├── GameLauncher.java       # 启动游戏、环境变量隔离、进程管理
│   ├── GameSettings.java       # 图形设置预设与读写
│   ├── SettingsBin.java        # Arc settings.bin 读写
│   ├── ModManager.java         # 模组解析、导入、启禁用、删除
│   ├── MiniJson.java           # 轻量 JSON 解析
│   └── Util.java               # 工具函数（版本解析等）
├── res/pc_res/                 # logo.png、tech.ttf、icon.png（打入 jar）
├── screenshots/                # 界面截图
├── build.sh                    # Linux/macOS 构建脚本
├── build.bat                   # Windows 构建脚本
└── 使用说明.txt
```

## 构建

需要 JDK 8 或更高版本。在 `pc/` 目录执行：

```bash
./build.sh          # Linux/macOS
build.bat           # Windows
```

脚本会编译 `src/` 并打包为 `build/PixelFactoryLauncher-PC-10.12.jar`（包含 `res/pc_res` 资源）。发布压缩包另包含 `启动器.bat`、`启动器.sh`、`使用说明.txt`（见仓库 `release/` 与 v10.12 Release 资产）。

## 说明与限制

- PC 版不涉及 Android 的 APK 载体注入与覆盖层；面向 PC 玩家提供实例/模组/图形/诊断/设置管理以及数据目录隔离。
- 修改模组或设置后需要重启游戏生效；游戏运行中修改设置可能被游戏内存里的旧值覆盖。
- 图形页面中的“锁定横屏”等移动端专属项已隐藏；其余项目与游戏 `settings.bin` 对应。
- 本工具仅供学习与个人使用，与 Mindustry 官方（Anuke）无关，不包含游戏本体；请使用你合法持有的游戏 JAR。
- Mindustry 采用 GPLv3 许可；本启动器使用的 Logo、字体等资源来自游戏，相关版权归原作者所有。
