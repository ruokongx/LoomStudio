> 本项目处于不稳定维护状态。欢迎 Fork 后自行修改和发布。

# LoomStudio（织布工坊）

<img src="src/main/resources/assets/loomstudio/icon.png" width="96" align="right" alt="LoomStudio 图标">

面向《我的世界》Java 版 **26.1 ~ 26.3 / Fabric / 纯客户端** 的整合型旗帜织布模组。

在第三方服务器纯生存环境下，用多面旗帜拼成大型图案（旗帜画）。融合了多款旗帜工具的思路与格式：

- **Better Looms**：自定义织布机界面、全图案平铺、点击直接完成操作
- **Loombook**：收藏库、材料清单、批量自动制作
- **MinecraftBannerDesigner**：`.banner` 大型旗帜画工程格式与颜色/图案映射
- **Banner Writer**：旗帜代码（banner code）文本格式兼容

对服务器只发送正常的「打开织布机 + 槽位点击」包；无命令、无联网、无欺骗。

## 预览

<img src="docs/screenshots/loom-main.png" width="640" alt="织布机主界面：色板、图案网格、大预览与图层列">

<img src="docs/screenshots/library.png" width="640" alt="收藏库：多选、条目列表与右侧预览">

<img src="docs/screenshots/project.png" width="640" alt="工程模式：多旗帜网格、缩放显示与选中制作">

## 支持版本

**支持 Minecraft Java 版 26.1 / 26.1.1 / 26.1.2 / 26.2 / 26.3**（26.1 / 26.2 / 26.3 的主要 API 有二进制差异，因此按大版本分别构建；26.1.x 补丁版共用 26.1 构建）。

- 运行环境：Fabric Loader ≥ 0.20.1、Java ≥ 25；**不需要 Fabric API**（其他模组需要时可自行安装）
- Release 里会提供三个 jar：
  - `loomstudio-0.4.5+26.1.jar` → 用于 26.1 / 26.1.1 / 26.1.2
  - `loomstudio-0.4.5+26.2.jar` → 用于 26.2
  - `loomstudio-0.4.5+26.3.jar` → 用于 26.3
- **不要混用**：26.3 构建的 jar 放到 26.1 会因渲染管线类差异崩溃（`NoSuchFieldError`）
- 不支持 1.21.x、1.20.x 或更早版本；源码/文档里出现的「1.20.5+」「1.13–1.20.4」等字样只是旗帜组件/命令文本格式的版本说明。

## 下载与安装

编译好的 jar 见 [Releases](https://github.com/ruokongx/LoomStudio/releases)，**请下载与你的 MC 版本对应的那个 jar；26.1.0～26.1.2 使用同一个 26.1 jar**。

1. 安装 Minecraft Java 版 **26.1 / 26.2 / 26.3** 之一 + Fabric Loader（≥ 0.20.1）
2. 把对应版本的模组 jar 放进 `.minecraft/mods/`（Fabric API 非必需）
3. 启动游戏即可（纯客户端模组，服务器无需安装）

> 仓库内不提交编译产物（`build/` 已被 .gitignore 忽略），需要自行构建见下方「构建」。

## 功能

- **自定义织布机界面**（替换原版 LoomScreen）
  - 左：16 色色板，点击自动把对应染料放进染料槽
  - 中：42 图案 6×8 平铺网格，点击自动完成一层并把产物放回旗帜槽
  - 右：大预览 + 1~6 层竖列（悬停图层可预览叠加/删除效果）
  - 键盘模式：染料 `Ctrl+1234/QWER/ASDF/ZXCV`；图案基础层 `12345678/qwertyui/asdfghjk/zxcvbnm,`，Shift 层承接后 16 格
  - 设置：常规页（点击间隔、键盘模式）与制作页（成品返回、制作顺序、默认显示）
- **收藏库**：顶部第一个「工程」入口可把选中工程/单旗打开为工程；保存/删除/重命名/多选/双击编辑；右键菜单（制作/编辑/导出/详情/重命名/删除）；材料清单、排序、导出
- **工程模式**：`.banner` 多旗帜工程网格
  - 网格支持滚轮缩放（以鼠标为中心）与左键拖动平移；常规/叠加两种显示模式
  - 单击选择格子；**Shift+单击矩形区间选择**；全选 / 反选 / 颜色替换
  - **批量制作逐面预检材料**：缺料或背包满时自动暂停并保存进度；关界面补材料后载入工程点「继续」即可接着做
  - 批量制作结束后，染料/图案物品优先放回制作前所在的背包槽
  - **成品返回模式**：叠加（相同旗帜尽量堆叠、节省空间）/ 顺序（主背包优先、快捷栏最后，相同旗帜不堆叠）/ 强制顺序（把挡路物品移到空槽，强制按顺序摆放；需要空的腾挪槽）
  - **制作顺序**：逐行（从上到下、每行从左到右）或逐列（从左到右、每列从上到下）；成品按同一顺序返回背包
  - 空白旗帜也会按顺序占一个成品槽，不再提供「跳过空白旗帜」选项
  - 制作进度会保存已完成/未完成格子；重新打开工程或暂停后继续时，已完成格子保持绿色进度
  - 底部按钮顺序：制作、重置、全选、反选、保存、更多；颜色替换移入「更多」，更多菜单也可切换显示/返回/制作顺序/摆放辅助
  - 重置：有暂停制作进度时只重置进度、保留选中状态（「继续」恢复为「制作」）；没有制作进度时才清空完成/选中状态
  - 制作进度面板显示当前制作到的行/列/序号，以及成品返回模式和制作顺序
  - 预览层列右键可上移/下移/删除图层，支持撤回/重做/重置
  - 「更多」菜单内可查看当前工程详情（所需底色旗 / 染料 / 图案物品数量），也可颜色替换、删除图层、切换显示模式、成品返回模式和制作顺序
  - **轻量摆放辅助**：更多菜单开启后，HUD 分「当前目标 / 手持旗帜」两块：显示顺序、总面数/行数/列数、当前第 N 面第几行第几列；手持本工程旗帜时显示它对应的面数和行/列；创造模式通过放置事件推进，生存模式通过背包数量变化推进；工程完成后保留为参考图纸，切换工程/导入导出/重置时关闭
  - 工程界面右上角红叉直接返回织布界面
  - 大预览悬停显示单面旗帜信息（底色 + 各层图案/颜色）；工程多旗帜预览不显示
  - 图案材料名称不区分颜色（例如只显示「波纹边」，不显示「白色波纹边」）
- **详情面板**：收藏库条目右键「详情」显示文字统计（总旗帜数 / 总层数 / 底色旗帜 / 染料 / 图案物品数量），右侧保留大预览，支持滚轮与拖动滚动条
- **材料 HUD**：材料详情底部「显示 HUD」会在关闭界面后把材料清单显示在游戏 HUD 右上角；切换项目、工程完成、打开导入/导出流程或再次点击「隐藏 HUD」时关闭
- **导入/导出**
  - 导入按钮：`.banner` 工程文件、Loombook JSON（单旗帜）、LoomStudio 工程 JSON（无损）、**Litematica `.litematic` 投影**、剪贴板（自动识别 `.banner` / 工程 JSON / Loombook JSON / banner code / `/give`；兼容 MBD 停止更新前生成的 1.13 旧 NBT 箱子指令，会自动还原成工程）、字典、世界扫描
  - **从世界扫描**：靠近目标墙后依次点击墙面的两个角（选角时用粒子标记，HUD 提示当前步骤），读取已加载区块内的墙旗/立旗并按「上→下、左→右」生成工程；空位保持空白，选区上限 64×64 / 4096 格；扫描时点击会被拦截，不会破坏方块/打开容器，Esc 取消。织布机容器若在扫描途中被服务器关闭，扫描结果会缓存，重新打开织布机后自动载入
  - 导出按钮：`.banner` 文件（MinecraftBannerDesigner 兼容，保留网格）、**工程 JSON** 文件（LoomStudio 无损：保留单旗/工程类型、名称、行列、空位）、Loombook JSON 文件（单旗帜；工程会拍平）、复制 `.banner`、复制 banner code、复制 `/give`（单面旗帜直接给；多旗帜按 MBD 风格每 27 面装一箱。命令通常超过聊天栏 256 字符，请用命令方块）、**Litematica `.litematic` 投影**（带支撑背景，可选择背景方块与正常/叠加行距）
  - 导入文件自动识别 UTF-8 / UTF-16 / GB18030 编码；无法识别的名称会用文件名/默认名兜底（只影响新导入，旧收藏库条目不自动改名）
  - 超过 6 层的旗帜仍可导入、收藏、预览和导出，但生存织布机自动制作会拒绝并提示改用 `/give`；设计不会被截断或修改
  - 游戏内文件选择器（默认下载目录，可切换盘符）、导入预览、导出面板
  - 投影导入会把所有旗帜汇总成一个二维工程；同一格有重复旗帜时采用第一面并提示
  - 投影导出会自动为每面旗帜铺**两格高**的支撑背景：旗帜上格后方一格，旗帜下半部分对应的下一格也铺背景。默认 **浅灰色混凝土**：完整固体、生存可获得、中性灰色对黑白旗帜都有对比；可选白色/灰色混凝土、石砖、平滑石头
  - 投影行距支持：**正常**（行距 2 格、上下旗帜不重叠）/ **叠加**（行距 1 格、上下旗帜贴图重叠）
- **旗帜字典**：内置可搜索的单字符字典（数据可在 `config/loomstudio/dictionary.txt` 替换），搜索后右侧预览并导入收藏库/载入工程
- **材料预检**：制作前显示所需底色 + 染料数量 + 图案物品；工程批量制作时按面预检，缺料自动暂停

## 配置

`config/loomstudio/config.json`：

```json
{
  "clickIntervalMs": 200,
  "keyboardMode": true,
  "defaultCompactRows": false,
  "returnMode": "STACK",
  "craftOrder": "ROW",
  "projectionBackground": "LIGHT_GRAY_CONCRETE",
  "projectionOverlayMode": "NORMAL"
}
```

- `clickIntervalMs`：自动制作每次槽位点击的间隔（毫秒），默认 200（每秒约 5 次）。
- `keyboardMode`：键盘模式开关，默认开启（也可在界面内「设置」里改，保存即写回本文件）。
- `defaultCompactRows`：工程网格默认显示方式，默认常规（关闭）；「制作」页可切换常规/叠加，与工程「更多」里的显示选项联动。
- `returnMode`：批量制作成品返回方式，`STACK` 叠加 / `ORDER` 顺序 / `FORCED_ORDER` 强制顺序；强制顺序会移动挡路物品，且需要空的腾挪槽。
- `craftOrder`：工程批量制作顺序，`ROW` 逐行 / `COLUMN` 逐列。
- `projectionBackground`：导出 Litematica 投影时的支撑背景方块，默认 `LIGHT_GRAY_CONCRETE`；可选 `WHITE_CONCRETE` / `GRAY_CONCRETE` / `STONE_BRICKS` / `SMOOTH_STONE`。
- `projectionOverlayMode`：投影行距，`NORMAL` 正常（2 格）/ `OVERLAP` 叠加（1 格）。

`config/loomstudio/library.json`：收藏库数据，当前 version 2 JSON；单旗条目为 `kind:"banner"` + `design`，工程条目为 `kind:"project"` + `project`（含 `rows` / `cols` / 稀疏 `cells`），设计字段与工程 JSON 共用同一套编解码。

`config/loomstudio/dictionary.txt`：旗帜字典数据（首次运行自动释放内置字典），格式为每行
`字符,纵向格数,列数,行:列:底色[:图案:颜色]...`，可直接替换以更新字典。内置字典包含中文字符与 26 个英文字母（大小写各一份，单面旗帜一个字母）。

## 数据存储与版本隔离

模组不向系统全局目录写数据，所有数据都在当前游戏实例（`gameDir`）内：

```text
<gameDir>/config/loomstudio/
  config.json       设置
  library.json      收藏库（version 2）
  dictionary.txt    旗帜字典
<gameDir>/loomstudio/export/
  *.banner / *.json / *.litematic 等导出文件
```

本仓库测试环境使用 HMCL 的版本隔离，26.1 / 26.2 / 26.3 各自拥有独立 `gameDir`：

```text
Minecraft/.minecraft/versions/26.1-Fabric/config/loomstudio/
Minecraft/.minecraft/versions/26.2-Fabric/config/loomstudio/
Minecraft/.minecraft/versions/26.3-Fabric/config/loomstudio/
```

因此默认情况下三个版本各有一份收藏库、设置和字典，**不会互相读取，也不会自动迁移**。

- 复制整个 Minecraft 文件夹到另一台电脑：上述数据随文件夹一起复制，仍然存在。
- 只复制 `mods` 或世界存档：不会带走收藏库/设置，需要额外复制 `config/loomstudio/`。
- 如果启动器把多个版本指向同一个 `gameDir`（未开启版本隔离），多个版本会共享同一份配置；这是目录结构/启动器行为，模组不做全局数据合并。
- 跨版本迁移：把 `config/loomstudio/` 目录复制到目标实例即可；`library.json` 读取兼容旧 version 1 的 `code` 条目。

## 构建

需要 JDK 25。按目标 MC 版本分别构建（在 `loomstudio/` 目录下，**切换版本前先 `clean`**）：

```bash
# 26.3（默认）
gradlew clean build

# 26.1
gradlew clean build -Pminecraft_version=26.1.2 -Pminecraft_version_range=26.1 -Pfabric_api_version=0.155.3+26.1.2

# 26.2
gradlew clean build -Pminecraft_version=26.2 -Pminecraft_version_range=26.2 -Pfabric_api_version=0.161.0+26.2
```

每次产出 `build/libs/loomstudio-0.4.5+<mc 版本>.jar` 及对应的 sources jar。

```bash
gradlew test       # 运行单元测试
gradlew runClient  # 开发环境启动游戏（默认 26.3）
```

> 构建需设 `JAVA_HOME` 指向 JDK 25。

## 许可与致谢

本项目以 **MIT** 许可发布，作者 RuoKong，详见 [LICENSE](LICENSE)。

感谢以下项目与创作者（本项目为面向 MC 26.x 的独立实现，参考了它们的设计思路、文件格式或映射数据）：

- [Better Looms](https://github.com/FridayFaerie/better-looms) — FridayFaerie
- [Loombook](https://github.com/dogwhale65/loombook) — dogwhale65 / Nightfall Studios
- [MinecraftBannerDesigner](https://github.com/345ljh/MinecraftBannerDesigner) — 345ljh
- [Creative Crafting Menus](https://codeberg.org/chililisoup/CreativeCraftingMenus) — chililisoup
- [Banner Writer](https://banner-writer.web.app/) — Electra（仅旗帜代码格式兼容）
- [水栖Euphon](https://space.bilibili.com/503514777) — **旗帜字典数据来源**：字典中的大部分旗帜设计整理自其 B 站视频，特此致谢

开发辅助（AI）：DeepSeek V4、Qwen4（代码编写与调试辅助）。

第三方版权与完整许可证文本见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
