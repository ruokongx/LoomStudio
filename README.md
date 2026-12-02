> **本项目已停止维护，欢迎 Fork 后自行修改和发布。**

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

**支持 Minecraft Java 版 26.1 / 26.2 / 26.3**（26.x 各小版本改动过渲染管线类型，二进制不兼容，因此**按版本分别构建**）。

- 运行环境：Fabric Loader ≥ 0.20.1、Java ≥ 25；**不需要 Fabric API**（其他模组需要时可自行安装）
- Release 里会提供三个 jar：
  - `loomstudio-0.3.3+26.1.jar` → 用于 26.1
  - `loomstudio-0.3.3+26.2.jar` → 用于 26.2
  - `loomstudio-0.3.3+26.3.jar` → 用于 26.3
- **不要混用**：26.3 构建的 jar 放到 26.1 会因渲染管线类差异崩溃（`NoSuchFieldError`）
- 不支持 1.21.x、1.20.x 或更早版本；源码/文档里出现的「1.20.5+」「1.13–1.20.4」等字样只是旗帜组件/命令文本格式的版本说明。

## 下载与安装

编译好的 jar 见 [Releases](https://github.com/ruokongx/LoomStudio/releases)，**请下载与你的 MC 版本对应的那个 jar**。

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
  - 设置：点击间隔、键盘模式、工程网格默认重叠显示
- **收藏库**：保存/删除/重命名/多选/双击编辑；右键菜单（制作/编辑/导出/详情/重命名/删除）；材料清单、排序、导出
- **工程模式**：`.banner` 多旗帜工程网格
  - 网格支持滚轮缩放（以鼠标为中心）与左键拖动平移；标准/重叠两种显示模式
  - 单击选择格子；**Shift+单击矩形区间选择**；全选 / 反选 / 颜色替换
  - **批量制作逐面预检材料**：缺料或背包满时自动暂停并保存进度；关界面补材料后载入工程点「继续」即可接着做
  - 批量制作结束后，染料/图案物品优先放回制作前所在的背包槽；空白旗帜可在设置里选择是否跳过（默认不跳过，按顺序放入背包）
  - 制作顺序为从上到下、每行从左到右；完成格子会标绿
  - 预览层列右键可上移/下移/删除图层，支持撤回/重做/重置
  - 「更多」菜单内可查看当前工程详情（所需底色旗 / 染料 / 图案物品数量），也可重置、删除图层、切换显示模式
  - 工程界面右上角红叉直接返回织布界面
  - 大预览悬停显示单面旗帜信息（底色 + 各层图案/颜色）；工程多旗帜预览不显示
  - 图案材料名称不区分颜色（例如只显示「波纹边」，不显示「白色波纹边」）- **详情面板**：收藏库条目右键「详情」显示文字统计（总旗帜数 / 总层数 / 底色旗帜 / 染料 / 图案物品数量），右侧保留大预览，支持滚轮与拖动滚动条
- **导入/导出**
  - 导入：`.banner`、Banner Writer 代码、Loombook JSON、`/give` 命令（自动嗅探）
  - 导出：`.banner` / JSON 文件，或复制 banner code 到剪贴板
  - 游戏内文件选择器（默认下载目录，可切换盘符）、导入预览、导出面板
- **旗帜字典**：内置可搜索的单字符字典（数据可在 `config/loomstudio/dictionary.txt` 替换），搜索后右侧预览并导入收藏库/载入工程
- **材料预检**：制作前显示所需底色 + 染料数量 + 图案物品；工程批量制作时按面预检，缺料自动暂停

## 配置

`config/loomstudio/config.json`：

```json
{
  "clickIntervalMs": 200,
  "keyboardMode": true,
  "defaultCompactRows": false,
  "skipBlankBanners": false
}
```

- `clickIntervalMs`：自动制作每次槽位点击的间隔（毫秒），默认 200（每秒约 5 次）。
- `keyboardMode`：键盘模式开关，默认开启（也可在界面内「设置」里改，保存即写回本文件）。
- `defaultCompactRows`：工程网格默认是否使用重叠显示，默认关闭（与工程「更多」里的显示模式联动）。
- `skipBlankBanners`：批量制作时是否跳过只有底色、没有图案层的空白旗帜，默认关闭；关闭时会按顺序把这类旗帜各放 1 面进背包，方便按顺序摆放。

`config/loomstudio/dictionary.txt`：旗帜字典数据（首次运行自动释放内置字典），格式为每行
`字符,纵向格数,列数,行:列:底色[:图案:颜色]...`，可直接替换以更新字典。内置字典包含中文字符与 26 个英文字母（大小写各一份，单面旗帜一个字母）。

## 构建

需要 JDK 25。按目标 MC 版本分别构建（在 `loomstudio/` 目录下，**切换版本前先 `clean`**）：

```bash
# 26.3（默认）
gradlew clean build

# 26.1
gradlew clean build -Pminecraft_version=26.1 -Pminecraft_version_range=26.1 -Pfabric_api_version=0.155.3+26.1.2

# 26.2
gradlew clean build -Pminecraft_version=26.2 -Pminecraft_version_range=26.2 -Pfabric_api_version=0.161.0+26.2
```

每次产出 `build/libs/loomstudio-0.3.3+<mc 版本>.jar` 及对应的 sources jar。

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
