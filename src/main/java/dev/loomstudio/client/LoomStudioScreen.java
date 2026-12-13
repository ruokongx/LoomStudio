package dev.loomstudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.dictionary.BannerDictionary;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerLibrary;
import dev.loomstudio.core.GiveCommandExport;
import dev.loomstudio.core.BannerProject;
import dev.loomstudio.core.LoomStudioJson;
import dev.loomstudio.core.MappingTable;
import dev.loomstudio.core.MaterialRequirement;
import dev.loomstudio.core.TextFileReader;
import dev.loomstudio.core.PatternLayer;
import dev.loomstudio.core.parser.BannerParser;
import dev.loomstudio.core.parser.NamedDesign;
import dev.loomstudio.core.parser.ParseResult;
import dev.loomstudio.core.projection.LitematicaIO;
import dev.loomstudio.core.projection.ProjectionBackground;
import dev.loomstudio.core.projection.ProjectionBanner;
import dev.loomstudio.core.projection.ProjectionData;
import dev.loomstudio.core.projection.ProjectionOverlayMode;
import dev.loomstudio.mixin.SlotAccessor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.banner.BannerFlagModel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BannerPatternTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

/**
 * 织布工坊自定义织布机界面：完全重绘，替换原版 LoomScreen（对服务器仍是正常打开织布机容器）。
 *
 * <p>三栏式布局：左栏 16 色板（参照原织布机 2×8）+ 收藏库/工程侧栏；中栏 6×7 一屏全部
 * 42 图案（无滚动条）；右栏大预览 + 层列表 + 制作进度/模式按钮。
 */
public class LoomStudioScreen extends AbstractContainerScreen<LoomMenu> {

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("loomstudio");

    // 面板尺寸（260×240，缩到默认 GUI 比例下完整显示）
    private static final int IMAGE_W = 260;
    private static final int IMAGE_H = 240;

    // 底部物品栏整体上移量：缩小主内容区与物品栏之间的垂直空隙。
    // 分界线/物品栏文字/物品栏槽位与背景一起上移，保持「分界线在 Inventory 文字上方」的相对关系。
    private static final int INV_RAISE = 10;

    // 全局配色（规范）
    private static final int PANEL_BG = 0xFFD4D4D4;
    private static final int RAISED_LIGHT = 0xFFFFFFFF;
    private static final int RAISED_DARK = 0xFF555555;
    private static final int RECESSED_BASE = 0xFF8B8B8B;
    private static final int PREVIEW_BG = 0xFFE0E0D8;
    private static final int PATTERN_INK = 0xFF3F3F3F;
    private static final int TEXT_COLOR = 0xFF3F3F3F;

    // 左栏染料面板（4×4）
    private static final int DYE_COLS = 4;
    private static final int DYE_ROWS = 4;
    private static final int DYE_SIZE = 14;
    private static final int DYE_GAP = 2;
    private static final int DYE_X = 6;
    private static final int DYE_Y = 15;
    private static final int DYE_BUTTONS_Y = 81;
    private static final int SETTINGS_BTN_W = 26;
    private static final int FAVORITES_BTN_X = DYE_X + SETTINGS_BTN_W + 2;
    private static final int FAVORITES_BTN_W = 34;

    // 中栏图案网格（6 行 × 8 列）
    private static final int PAT_COLS = 8;
    private static final int PAT_ROWS = 6;
    private static final int PAT_SIZE = 14;
    private static final int PAT_GAP = 1;
    private static final int PAT_X = 70;
    private static final int PAT_Y = 15;

    // 右栏预览操作区
    private static final int RIGHT_X = 192;
    private static final int RIGHT_Y = 15;
    private static final int SLOT_SIZE = 18;
    private static final int SLOT_GAP = 4;
    private static final int PREVIEW_X = RIGHT_X + 4;
    private static final int PREVIEW_Y = RIGHT_Y + 22;
    private static final int PREVIEW_W = 40;
    private static final int PREVIEW_H = 80;
    // 主预览右侧「当前旗帜第 1~6 层」竖列：整体外框与主预览同款，内部每层一个小旗
    private static final int LAYER_FRAME_X = PREVIEW_X + PREVIEW_W + 4;
    private static final int LAYER_FRAME_Y = PREVIEW_Y;
    private static final int LAYER_FRAME_W = 12;
    private static final int LAYER_FRAME_H = PREVIEW_H;
    private static final int LAYER_COL_W = 8;
    private static final int LAYER_COL_H = 13;
    private static final int LAYER_COL_X = LAYER_FRAME_X + 2;
    private static final int LAYER_COL_Y = LAYER_FRAME_Y + 1;
    private static final int LAYER_COL_MAX = 6;

    // 库/工程面板
    private static final int PANEL_X = 6;
    private static final int PANEL_Y = 15;
    private static final int PANEL_RIGHT = 187;
    private static final int PANEL_BOTTOM = 111;

    // 模式按钮行
    private static final int BUTTON_H = 20;
    private static final int BUTTON_Y = 113;

    // 状态提示行（图案选择下方，深灰）
    private static final int STATUS_X = PAT_X;
    private static final int STATUS_Y = PAT_Y + PAT_ROWS * (PAT_SIZE + PAT_GAP) + 2;

    // 收藏库列表 / 右键菜单 / 右侧预览
    private static final int LIB_LIST_X = 8;
    private static final int LIB_LIST_Y = 53;
    private static final int LIB_LIST_RIGHT = 182;
    private static final int LIB_ROW_H = 15;
    private static final int LIB_ROW_THUMB_W = 8;
    private static final int LIB_ROW_THUMB_H = 12;
    private static final int LIB_SCROLLBAR_W = 3;
    private static final int LIB_BOTTOM = 131;

    // 收藏库顶部按钮行（导入 / 导出 / 收藏 / 排序）
    private static final int LIB_BTN_Y = 29;
    private static final int LIB_BTN_W = 32;
    private static final int LIB_BTN_GAP = 4;
    private static final int LIB_BTN_X0 = 10;

    // 右上角关闭小红叉（统一组件）：12×12 带边框+阴影
    private static final int CLOSE_BTN = 12;

    // 工程网格：优先整格适配；放不下时缩到最小可读尺寸并允许滚轮平移
    private static final int PROJECT_AVAIL_W = PANEL_RIGHT - PANEL_X - 4;
    private static final int PROJECT_AVAIL_H = PANEL_BOTTOM - PANEL_Y - 18;
    private static final int PROJECT_MIN_CELL_W = 5;
    // 就地设置面板（界面内区域，SETTINGS 模式）
    private static final int SETTINGS_X = PANEL_X;
    private static final int SETTINGS_Y = PANEL_Y;
    private static final int SETTINGS_W = PANEL_RIGHT - PANEL_X;
    private static final int SETTINGS_H = LIB_BOTTOM - PANEL_Y;
    private static final int SETTINGS_TRACK_W = 160;
    private static final int LIB_PREVIEW_X = 196;
    private static final int LIB_PREVIEW_Y = 37;
    private static final int LIB_PREVIEW_W = 40;
    private static final int LIB_PREVIEW_H = 80;
    private static final int CTX_W = 60;
    private static final int CTX_ROW_H = 16;

    // 原版织布机 GUI 贴图（底部物品栏槽位由它渲染）
    private static final Identifier LOOM_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/container/loom.png");
    private static final Identifier PATTERN_SPRITE = Identifier.withDefaultNamespace("container/loom/pattern");
    private static final Identifier PATTERN_SELECTED_SPRITE = Identifier.withDefaultNamespace("container/loom/pattern_selected");
    private static final Identifier PATTERN_HIGHLIGHTED_SPRITE = Identifier.withDefaultNamespace("container/loom/pattern_highlighted");
    // 原版织布机槽位底图（空槽提示）
    private static final Identifier BANNER_SLOT_SPRITE = Identifier.withDefaultNamespace("container/slot/banner");
    private static final Identifier DYE_SLOT_SPRITE = Identifier.withDefaultNamespace("container/slot/dye");
    private static final Identifier PATTERN_SLOT_SPRITE = Identifier.withDefaultNamespace("container/slot/banner_pattern");

    // 键盘模式（26.3 用 SDL 扫描码，统一用 InputConstants.KEY_* 常量）
    //
    // 染料槽：Ctrl + [1234 / QWER / ASDF / ZXCV]，顺序与色板 4×4 一致。
    private static final int[] COLOR_KEYS = {
        InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_4,
        InputConstants.KEY_Q, InputConstants.KEY_W, InputConstants.KEY_E, InputConstants.KEY_R,
        InputConstants.KEY_A, InputConstants.KEY_S, InputConstants.KEY_D, InputConstants.KEY_F,
        InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V
    };
    private static final String[] COLOR_LABELS = {
        "1", "2", "3", "4", "Q", "W", "E", "R",
        "A", "S", "D", "F", "Z", "X", "C", "V"
    };

    // 图案槽：基础层 32 键覆盖格子 0-31；Shift 层 16 键覆盖格子 32-47（末尾空位也预先绑定，留给以后新增图案）。
    private static final int[] PATTERN_KEYS = {
        InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_4,
        InputConstants.KEY_5, InputConstants.KEY_6, InputConstants.KEY_7, InputConstants.KEY_8,
        InputConstants.KEY_Q, InputConstants.KEY_W, InputConstants.KEY_E, InputConstants.KEY_R,
        InputConstants.KEY_T, InputConstants.KEY_Y, InputConstants.KEY_U, InputConstants.KEY_I,
        InputConstants.KEY_A, InputConstants.KEY_S, InputConstants.KEY_D, InputConstants.KEY_F,
        InputConstants.KEY_G, InputConstants.KEY_H, InputConstants.KEY_J, InputConstants.KEY_K,
        InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V,
        InputConstants.KEY_B, InputConstants.KEY_N, InputConstants.KEY_M, InputConstants.KEY_COMMA
    };
    private static final String[] PATTERN_LABELS = {
        "1", "2", "3", "4", "5", "6", "7", "8",
        "Q", "W", "E", "R", "T", "Y", "U", "I",
        "A", "S", "D", "F", "G", "H", "J", "K",
        "Z", "X", "C", "V", "B", "N", "M", ","
    };

    private static final int PATTERN_SHIFT_BASE = PATTERN_KEYS.length;
    private static final int[] PATTERN_SHIFT_KEYS = {
        InputConstants.KEY_A, InputConstants.KEY_S, InputConstants.KEY_D, InputConstants.KEY_F,
        InputConstants.KEY_G, InputConstants.KEY_H, InputConstants.KEY_J, InputConstants.KEY_K,
        InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V,
        InputConstants.KEY_B, InputConstants.KEY_N, InputConstants.KEY_M, InputConstants.KEY_COMMA
    };
    private static final String[] PATTERN_SHIFT_LABELS = {
        "A", "S", "D", "F", "G", "H", "J", "K",
        "Z", "X", "C", "V", "B", "N", "M", ","
    };

    // 染料面板色序（spec 行优先）与 HEX 填充色
    private static final DyeColor[] DYE_ORDER = {
        DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.LIME,
        DyeColor.GREEN, DyeColor.CYAN, DyeColor.LIGHT_BLUE, DyeColor.BLUE,
        DyeColor.MAGENTA, DyeColor.PURPLE, DyeColor.PINK, DyeColor.BROWN,
        DyeColor.WHITE, DyeColor.LIGHT_GRAY, DyeColor.GRAY, DyeColor.BLACK
    };
    private static final int[] DYE_HEX = {
        0xFFB02E26, 0xFFF9801D, 0xFFFED83D, 0xFF80C71F,
        0xFF5E7C16, 0xFF169C9C, 0xFF3AB3DA, 0xFF3C44AA,
        0xFFC74EBD, 0xFF8932B8, 0xFFF38BAA, 0xFF835432,
        0xFFF9FFFE, 0xFF9D9D97, 0xFF474F52, 0xFF1D1D21
    };

    // 图案行序（6 行 × 8 列，按现代 ID；第 6 行末尾 6 格为空）
    private static final String[][] PATTERN_ORDER = {
        { "square_bottom_left", "square_bottom_right", "square_top_left", "square_top_right", "stripe_bottom", "stripe_top", "stripe_left", "stripe_right" },
        { "stripe_center", "stripe_middle", "stripe_downright", "stripe_downleft", "small_stripes", "cross", "straight_cross", "diagonal_left" },
        { "diagonal_right", "diagonal_up_left", "diagonal_up_right", "half_vertical", "half_vertical_right", "half_horizontal", "half_horizontal_bottom", "border" },
        { "circle", "rhombus", "triangle_bottom", "triangle_top", "triangles_bottom", "triangles_top", "gradient", "gradient_up" },
        { "bricks", "curly_border", "creeper", "skull", "flower", "mojang", "globe", "piglin" },
        { "flow", "guster", null, null, null, null, null, null }
    };

    private BannerFlagModel flag;
    private BannerPatternLayers resultBannerPatterns;
    private List<Holder<BannerPattern>> allPatterns = List.of();
    private List<Holder<BannerPattern>> gridPatterns = new ArrayList<>(PAT_ROWS * PAT_COLS);
    private int bannerAtlasW = 256;
    private int bannerAtlasH = 256;
    private boolean mouseDown;
    /** 26.1/26.2 的鼠标按钮编号是 0=左/1=右，26.3+ 改成 1=左/3=右。 */
    private int mouseLeftButton = 1;
    private int mouseRightButton = 3;
    private DyeColor selectedDye = DyeColor.WHITE;
    private int selectedPatternIndex = -1;
    private boolean hasMaxPatterns;
    private boolean keyboardMode = true;

    // M3：收藏库 + 自动制作引擎
    private enum Mode { LOOM, LIBRARY, PROJECT, SETTINGS }

    private Mode mode = Mode.LOOM;
    private final Deque<Runnable> craftQueue = new ArrayDeque<>();
    private long nextCraftTime;
    /** 染料/图案物品被放进织布槽前所在的背包槽位；制作后优先放回原处。 */
    private int dyeOriginSlot = -1;
    private int patternOriginSlot = -1;
    private static final int CRAFT_INTERVAL_MS = 200;
    private BannerLibrary library;
    private int selectedLibraryIndex = -1;
    private LoomStudioConfig config;
    private boolean suppressCloseForScan;
    private boolean menuListenerRegistered;
    private int[] slotBaseX;
    private int[] slotBaseY;
    private int instantRetry = 0;
    private boolean pendingBaseOk = true;
    private String statusMessage = "";
    private boolean crafting = false;
    private BannerDesign craftTarget = null;
    private boolean libraryCrafting = false;

    // 收藏库多选（贴合 Loombook：单击 / Ctrl+单击 / Shift+单击）
    private final Set<String> selectedLibraryIds = new java.util.LinkedHashSet<>();
    private int lastLibraryIndex = -1;

    // 右键详情覆盖层（左侧可滚动列出工程内全部旗帜，右侧保留预览）
    private BannerLibrary.Entry materialsEntry = null;
    private int detailsScroll = 0;
    private boolean detailsScrollbarDragging = false;

    // M5：工程模式
    private BannerProject currentProject;
    private final Set<BannerProject.Cell> completedCells = new HashSet<>();
    private final Set<BannerProject.Cell> selectedCells = new HashSet<>();
    private boolean selectionExplicit = false;
    private BannerColor craftBaseOverride = null;

    // 收藏库重命名（必须用 EditBox：26.3 只在 EditBox 聚焦时才开启 SDL 文本输入）
    private boolean renaming = false;
    private EditBox renameBox;
    // 旗帜字典（可移除模块）：搜索框、结果与状态
    private EditBox dictSearchBox;
    private BannerDictionary dictionary;
    private boolean dictionaryOpen = false;
    private List<BannerDictionary.Entry> dictResults = new ArrayList<>();
    private int dictSelected = -1;
    private int dictScroll = 0;

    // 导入预览
    private ImportPreview pendingImport = null;

    // 导入：游戏内文件选择器（AWT 文件对话框在游戏里不可靠，改为界面内浏览）
    private boolean filePickerOpen = false;
    private Path pickerDir;
    private final List<Path> pickerEntries = new ArrayList<>();
    private int pickerScroll = 0;
    private int pickerSelected = -1;
    private String pickerLabel = "";
    private String pickerFilter = ".banner";
    private String pickerKind = "";

    // 导出界面
    private boolean exportUiOpen = false;
    private List<BannerLibrary.Entry> exportEntries = List.of();

    // 投影导出
    private boolean projectionExportOpen = false;
    private BannerLibrary.Entry projectionExportEntry = null;

    // 工程模式「更多」折叠菜单 / 删除图层
    private boolean projectMoreOpen = false;
    private boolean allowMenuTooltip = false;
    private boolean layerDeleteOpen = false;
    private BannerProject.Cell layerEditCell;
    private int layerDeleteScroll = 0;
    private int layerDeleteHover = -1;
    // 预览层列右键菜单（上移/下移/删除）
    private boolean layerMenuOpen = false;
    private int layerMenuIndex = -1;
    private int layerMenuX;
    private int layerMenuY;
    // 图层编辑历史（撤回/重做/重置）
    private final Deque<BannerDesign> layerUndo = new ArrayDeque<>();
    private final Deque<BannerDesign> layerRedo = new ArrayDeque<>();
    private Map<BannerProject.Cell, BannerDesign> projectBaseline;
    // 工程网格显示模式：标准（每面旗独占 2 格） / 重叠（行距 1 格，上下行重叠半格）
    private boolean projectCompactRows = false;
    // 工程网格最后选择的旗帜（多选时预览最后点的那面）
    private BannerProject.Cell lastSelectedCell;
    // 通用消息提示框
    private boolean messageOpen = false;
    private String messageTitle = "";
    private String messageText = "";

    // 原生资源管理器对话框（已移除：游戏内无法可靠弹出，改用内置浏览器）

    // 收藏库排序（0=时间新→旧 1=时间旧→新 2=名称A→Z 3=名称Z→A）
    private int librarySortMode = 0;

    // 工程模式颜色替换面板
    private boolean colorReplaceOpen = false;
    private int colorReplaceSource = -1;
    private int colorReplaceTarget = -1;
    private boolean colorReplaceScopeAll = true;

    // 图案悬停预览（鼠标放图案上预览绘制效果，点击才真正绘制）
    private int hoverPatternIndex = -1;

    // 键盘防抖：同一按键短时间内的重复触发视为误触
    private int lastKey = -1;
    private long lastKeyTime;
    private static final int KEY_DEBOUNCE_MS = 150;

    // 就地设置面板（SETTINGS 模式）
    private int settingsIntervalMs;
    private boolean settingsKeyboardMode;
    private boolean settingsDefaultCompactRows;
    private int settingsPage;
    private LoomStudioConfig.ReturnMode settingsReturnMode;
    private LoomStudioConfig.CraftOrder settingsCraftOrder;
    private boolean settingsDraggingSlider;
    private static final int SETTINGS_MIN = 50;
    private static final int SETTINGS_MAX = 1000;

    // 收藏库滚动与右键菜单
    private int libraryScroll = 0;
    private boolean libraryScrollbarDragging = false;
    // 工程网格滚动（仅当网格比面板大时生效）
    private int projectScrollX = 0;
    private int projectScrollY = 0;
    // 工程网格缩放 + 拖动平移（像看图一样）
    private float projectZoom = 1.0F;
    private boolean projectDragging = false;
    private boolean projectDragMoved = false;
    private double projectPressX;
    private double projectPressY;
    private int projectDragOrigScrollX;
    private int projectDragOrigScrollY;
    private BannerProject.Cell projectPendingCell;

    // 工程批量制作：逐面制作 + 材料不足自动暂停 + 进度持久化
    private boolean projectCraftActive;
    private boolean projectCraftPaused;
    private boolean projectPauseRequested;
    private final List<BannerProject.Cell> projectCraftRemaining = new ArrayList<>();
    private String projectCraftHash = "";
    private int projectCraftBaseOverride = -1;
    private int projectCraftTotal;
    private final Set<Integer> reservedBlankBannerSlots = new HashSet<>();
    private BannerProject cachedHashProject;
    private String cachedProjectHash = "";

    private BannerLibrary.Entry contextEntry = null;
    private int contextX;
    private int contextY;

    // 导入类型选择
    private boolean importTypeOpen = false;

    private static final SystemToast.SystemToastId TOAST_ID = new SystemToast.SystemToastId();

    /** 语言文件不可用时（例如没装 Fabric API 的 26.2 实例）从 jar 内直接读取的兜底文案。 */
    private static final Map<String, String> FALLBACK_ZH = loadFallbackLang("zh_cn");
    private static final Map<String, String> FALLBACK_EN = loadFallbackLang("en_us");

    private static Map<String, String> loadFallbackLang(String code) {
        Map<String, String> map = new java.util.HashMap<>();
        try (java.io.InputStream in = LoomStudioScreen.class.getResourceAsStream(
            "/assets/loomstudio/lang/" + code + ".json")) {
            if (in == null) {
                return map;
            }
            com.google.gson.JsonObject object = com.google.gson.JsonParser.parseReader(
                new java.io.InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, com.google.gson.JsonElement> entry : object.entrySet()) {
                map.put(entry.getKey(), entry.getValue().getAsString());
            }
        } catch (Exception ignored) {
            // 兜底失败则继续使用游戏语言系统
        }
        return map;
    }

    private static Map<String, String> fallbackTranslations() {
        Minecraft minecraft = Minecraft.getInstance();
        String code = null;
        if (minecraft != null) {
            try {
                var languageManager = minecraft.getLanguageManager();
                if (languageManager != null) {
                    code = languageManager.getSelected();
                }
            } catch (Throwable ignored) {
            }
            if (code == null && minecraft.options != null) {
                code = minecraft.options.languageCode;
            }
        }
        return code != null && code.toLowerCase(java.util.Locale.ROOT).startsWith("zh")
            ? FALLBACK_ZH : FALLBACK_EN;
    }

    private static Component tr(String key, Object... args) {
        Component translated = Component.translatable(key, args);
        if (translated.getString().equals(key)) {
            String fallback = fallbackTranslations().get(key);
            if (fallback != null) {
                Object[] converted = new Object[args.length];
                for (int i = 0; i < args.length; i++) {
                    converted[i] = args[i] instanceof Component component ? component.getString() : args[i];
                }
                try {
                    return Component.literal(String.format(fallback, converted));
                } catch (Exception ignored) {
                    return Component.literal(fallback);
                }
            }
        }
        return translated;
    }

    static String trs(String key, Object... args) {
        return tr(key, args).getString();
    }

    /** 26.1 的 Screen 在 Minecraft 上；26.2+ 移到了 Gui（反射兼容）。 */
    static net.minecraft.client.gui.screens.Screen currentScreenCompat(Minecraft minecraft) {
        try {
            return (net.minecraft.client.gui.screens.Screen) Minecraft.class.getField("screen").get(minecraft);
        } catch (Throwable ignored) {
        }
        try {
            Object gui = Minecraft.class.getField("gui").get(minecraft);
            return (net.minecraft.client.gui.screens.Screen) gui.getClass().getMethod("screen").invoke(gui);
        } catch (Throwable ignored) {
        }
        return null;
    }

    static void setScreenCompat(Minecraft minecraft, net.minecraft.client.gui.screens.Screen screen) {
        try {
            Minecraft.class.getMethod("setScreen", net.minecraft.client.gui.screens.Screen.class)
                .invoke(minecraft, screen);
            return;
        } catch (Throwable ignored) {
        }
        try {
            Object gui = Minecraft.class.getField("gui").get(minecraft);
            gui.getClass().getMethod("setScreen", net.minecraft.client.gui.screens.Screen.class).invoke(gui, screen);
        } catch (Throwable ignored) {
        }
    }

    private record Btn(int x, int w, String label, String tooltip, Action action) {}

    /** 右预览区当前显示的内容（收藏库模式可能是工程网格）。 */
    private record PreviewTarget(DyeColor base, BannerPatternLayers layers, BannerProject project) {}

    private enum Action {
        OPEN_LIBRARY, BACK_TO_LOOM, BACK_TO_LIBRARY,
        START_PROJECT, RESET_PROJECT, SELECT_ALL, INVERT, COLOR_REPLACE,
        SAVE_PROJECT, MORE_MENU
    }

    private record ImportItem(String name, BannerDesign design) {}

    private record ImportPreview(ParseResult result, List<ImportItem> items) {}

    public LoomStudioScreen(LoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, IMAGE_W, IMAGE_H);
        String mcVersion = FabricLoader.getInstance()
            .getModContainer("minecraft")
            .map(container -> container.getMetadata().getVersion().getFriendlyString())
            .orElse("");
        if (mcVersion.startsWith("26.1") || mcVersion.startsWith("26.2")) {
            this.mouseLeftButton = 0;
            this.mouseRightButton = 1;
        }
        if (!this.menuListenerRegistered) {
            this.menuListenerRegistered = true;
            menu.registerUpdateListener(this::containerChanged);
        }
    }

    @Override
    public void removed() {
        // 进入世界扫描时保留织布机容器，扫描结束后恢复到同一个界面
        if (this.suppressCloseForScan) {
            this.suppressCloseForScan = false;
            return;
        }
        super.removed();
    }

    @Override
    protected void init() {
        super.init();
        // 父类构造器把 inventoryLabelY 固定为 imageHeight - 94；这里按空隙缩小量整体上移。
        this.inventoryLabelY = IMAGE_H - 94 - INV_RAISE;
        this.relocateSlots();
        this.applyLoomSlotVisibility();

        this.allPatterns = new ArrayList<>();
        this.minecraft.player.registryAccess()
            .lookupOrThrow(Registries.BANNER_PATTERN)
            .listElements()
            .forEach(h -> this.allPatterns.add(h));
        this.buildGridPatterns();

        this.bannerAtlasW = 256;
        this.bannerAtlasH = 256;
        try {
            AbstractTexture tex = this.minecraft.getTextureManager().getTexture(Sheets.BANNER_SHEET);
            // 26.1/26.2 的 GpuTextureView 在 blaze3d 包，26.3 移到了 renderpearl API；
            // 用反射读取尺寸，保证同一个 jar 能跨 26.1~26.3 使用。
            int[] size = this.readTextureViewSize(tex);
            if (size != null) {
                this.bannerAtlasW = size[0];
                this.bannerAtlasH = size[1];
            }
        } catch (Throwable ignored) {
        }

        ModelPart modelPart = this.minecraft.getEntityModels().bakeLayer(ModelLayers.STANDING_BANNER_FLAG);
        this.flag = new BannerFlagModel(modelPart);

        this.library = new BannerLibrary(FabricLoader.getInstance().getConfigDir().resolve("loomstudio/library.json"));
        try {
            this.library.load();
        } catch (Exception e) {
            this.library = new BannerLibrary(FabricLoader.getInstance().getConfigDir().resolve("loomstudio/library.json"));
        }

        this.config = new LoomStudioConfig(FabricLoader.getInstance().getConfigDir().resolve("loomstudio/config.json"));
        this.config.load();
        this.keyboardMode = this.config.keyboardMode;
        if (this.config.projectProgress != null && !this.config.projectProgress.remaining.isEmpty()) {
            this.showToast(true, trs("gui.loomstudio.project_progress_found"),
                trs("gui.loomstudio.project_progress_found_detail",
                    this.config.projectProgress.projectName,
                    this.config.projectProgress.remaining.size()));
        }

        // 重命名用真正的 EditBox（只有聚焦的 EditBox 才会让 26.3 开启 SDL 文本输入）
        this.renameBox = new EditBox(this.font, 0, 0, IMAGE_W - 40, 12, Component.empty());
        this.renameBox.setBordered(false);
        this.renameBox.setTextColor(0xFF3F3F3F);
        this.renameBox.setMaxLength(32);
        this.renameBox.setVisible(false);
        this.addRenderableWidget(this.renameBox);

        // 字典搜索框（同样需要聚焦的 EditBox 才能输入）
        this.dictSearchBox = new EditBox(this.font, 0, 0, 160, 12, Component.empty());
        this.dictSearchBox.setBordered(false);
        this.dictSearchBox.setTextColor(0xFF3F3F3F);
        this.dictSearchBox.setMaxLength(16);
        this.dictSearchBox.setVisible(false);
        this.dictSearchBox.setResponder(this::onDictionarySearch);
        this.addRenderableWidget(this.dictSearchBox);

        // 织布机容器在扫描途中被服务器关闭时，扫描结果会缓存到这里，下次打开织布机自动载入
        WorldBannerScanner.PendingScan pending = WorldBannerScanner.takePendingScan();
        if (pending != null) {
            this.onScanFinished(pending.project(), pending.unloaded(), pending.warnings());
        }
    }

    /**
     * 背包槽位按「原始坐标 + 固定偏移」设置。旧实现直接在当前 slot.x 上继续加偏移，
     * 返回界面/调整窗口触发第二次 init 时就会再偏移一次，导致物品栏越走越歪。
     */
    private void relocateSlots() {
        int invShiftX = (IMAGE_W - 162) / 2 - 8;
        int invShiftY = IMAGE_H - 160 - 4 - INV_RAISE;
        if (this.slotBaseX == null) {
            int maxIndex = 0;
            for (Slot slot : this.menu.slots) {
                maxIndex = Math.max(maxIndex, slot.index);
            }
            this.slotBaseX = new int[maxIndex + 1];
            this.slotBaseY = new int[maxIndex + 1];
            for (Slot slot : this.menu.slots) {
                if (slot.index >= 0) {
                    this.slotBaseX[slot.index] = slot.x;
                    this.slotBaseY[slot.index] = slot.y;
                }
            }
        }
        for (Slot slot : this.menu.slots) {
            SlotAccessor acc = (SlotAccessor) slot;
            switch (slot.index) {
                case 0 -> { acc.loomstudio$setX(RIGHT_X + (SLOT_SIZE + SLOT_GAP) * 2 + 1); acc.loomstudio$setY(RIGHT_Y + 1); } // 旗帜
                case 1 -> { acc.loomstudio$setX(RIGHT_X + 1); acc.loomstudio$setY(RIGHT_Y + 1); }                              // 染料
                case 2 -> { acc.loomstudio$setX(RIGHT_X + SLOT_SIZE + SLOT_GAP + 1); acc.loomstudio$setY(RIGHT_Y + 1); }       // 图案物品
                case 3 -> { acc.loomstudio$setX(-1000); acc.loomstudio$setY(-1000); }                                         // 产出（隐藏）
                default -> {
                    int idx = slot.index;
                    if (idx >= 0 && idx < this.slotBaseX.length) {
                        acc.loomstudio$setX(this.slotBaseX[idx] + invShiftX);
                        acc.loomstudio$setY(this.slotBaseY[idx] + invShiftY);
                    }
                }
            }
        }
    }

    private void buildGridPatterns() {
        this.gridPatterns = new ArrayList<>(PAT_ROWS * PAT_COLS);
        for (String[] row : PATTERN_ORDER) {
            for (String id : row) {
                this.gridPatterns.add(id == null ? null : this.holderByModernId(id));
            }
        }
    }

    /** 把 core 模型的设计转成 Minecraft 的 BannerPatternLayers（用于预览渲染）。 */
    private BannerPatternLayers designToLayers(BannerDesign design) {
        List<BannerPatternLayers.Layer> layers = new ArrayList<>();
        for (PatternLayer layer : design.layers()) {
            Holder<BannerPattern> holder = this.holderByModernId(MappingTable.PATTERN_MODERN_ID[layer.patternId()]);
            if (holder != null) {
                layers.add(new BannerPatternLayers.Layer(holder, DyeColor.byId(layer.colorId())));
            }
        }
        return new BannerPatternLayers(layers);
    }

    // ------------------------------------------------------------------
    // 渲染
    // ------------------------------------------------------------------

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        int xo = this.leftPos;
        int yo = this.topPos;
        this.updateHoverPattern(mouseX, mouseY);

        this.applyLoomSlotVisibility();
        this.drawPanelBackground(graphics, xo, yo);
        this.drawInventoryBackground(graphics, xo, yo);
        this.drawToolbarDivider(graphics, xo, yo);
        this.drawRightPanel(graphics, xo, yo, mouseX, mouseY);

        if (this.crafting) {
            this.drawCraftingPanel(graphics, xo, yo, mouseX, mouseY);
        } else if (this.renaming) {
            this.drawRenameOverlay(graphics, xo, yo, mouseX, mouseY);
        } else if (this.filePickerOpen) {
            this.drawFilePicker(graphics, xo, yo, mouseX, mouseY);
        } else if (this.layerDeleteOpen) {
            this.drawLayerDeleteOverlay(graphics, xo, yo, mouseX, mouseY);
        } else if (this.importTypeOpen) {
            this.drawImportTypeChooser(graphics, xo, yo, mouseX, mouseY);
        } else if (this.projectionExportOpen) {
            this.drawProjectionExportUi(graphics, xo, yo, mouseX, mouseY);
        } else if (this.exportUiOpen) {
            this.drawExportUi(graphics, xo, yo, mouseX, mouseY);
        } else if (this.pendingImport != null) {
            this.drawImportPreview(graphics, xo, yo, mouseX, mouseY);
        } else if (this.dictionaryOpen) {
            this.drawDictionaryOverlay(graphics, xo, yo, mouseX, mouseY);
        } else if (this.colorReplaceOpen) {
            this.drawColorReplace(graphics, xo, yo, mouseX, mouseY);
        } else if (this.materialsEntry != null) {
            this.drawDetailsOverlay(graphics, xo, yo, mouseX, mouseY);
        } else if (this.mode == Mode.LOOM) {
            this.drawDyePanel(graphics, xo, yo, mouseX, mouseY);
            this.drawPatternPanel(graphics, xo, yo, mouseX, mouseY);
        } else if (this.mode == Mode.LIBRARY) {
            this.drawLibraryPanel(graphics, xo, yo, mouseX, mouseY);
        } else if (this.mode == Mode.PROJECT) {
            this.drawProjectPanel(graphics, xo, yo, mouseX, mouseY);
        } else {
            this.drawSettingsPanel(graphics, xo, yo, mouseX, mouseY);
        }

        if (!this.crafting && !this.renaming && !this.importTypeOpen && !this.filePickerOpen
            && !this.exportUiOpen && !this.layerDeleteOpen && this.pendingImport == null
            && !this.colorReplaceOpen && this.materialsEntry == null && this.mode == Mode.PROJECT) {
            this.drawModeButtons(graphics, xo, yo, mouseX, mouseY);
            if (this.projectMoreOpen) {
                this.drawProjectMoreMenu(graphics, xo, yo, mouseX, mouseY);
            }
        }

        if (this.mode == Mode.PROJECT && !this.crafting && !this.renaming && !this.filePickerOpen
            && !this.importTypeOpen && !this.exportUiOpen && !this.layerDeleteOpen && this.pendingImport == null
            && !this.colorReplaceOpen && this.materialsEntry == null && !this.messageOpen) {
            this.drawLayerHistoryButtons(graphics, xo, yo, mouseX, mouseY);
        }
        if (this.layerMenuOpen) {
            this.drawLayerMenu(graphics, xo, yo, mouseX, mouseY);
        }

        // 状态/错误提示（图案选择下方，深灰）：仅 LOOM 模式且没有覆盖层时绘制，避免叠在其它界面上层。
        if (this.mode == Mode.LOOM && !this.statusMessage.isEmpty() && !this.overlayCoversRightPanel()) {
            String s = this.statusMessage;
            int maxW = PANEL_RIGHT - STATUS_X;
            if (this.font.width(s) > maxW) {
                s = this.font.plainSubstrByWidth(s, maxW);
            }
            graphics.text(this.font, Component.literal(s), xo + STATUS_X, yo + STATUS_Y, TEXT_COLOR, false);
        }
    }

    /**
     * 右键菜单在物品/标签之后绘制，避免被背包里的物品图标遮挡。
     * （物品与标签由 {@link AbstractContainerScreen#extractContents} 在 extractBackground 之后绘制。）
     */
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        // 消息提示框最后绘制：盖住物品图标与重命名输入框等控件
        if (this.messageOpen) {
            this.drawMessageOverlay(graphics, this.leftPos, this.topPos, mouseX, mouseY);
            return;
        }
        if (this.mode == Mode.LIBRARY && this.contextEntry != null && !this.crafting && !this.renaming
            && !this.importTypeOpen && !this.filePickerOpen && !this.exportUiOpen
            && this.pendingImport == null && !this.colorReplaceOpen && this.materialsEntry == null) {
            this.drawContextMenu(graphics, this.leftPos, this.topPos, mouseX, mouseY);
        }
    }

    private void drawPanelBackground(GuiGraphicsExtractor graphics, int xo, int yo) {
        graphics.fill(xo, yo, xo + IMAGE_W, yo + IMAGE_H, PANEL_BG);
        graphics.fill(xo, yo, xo + IMAGE_W, yo + 1, RAISED_LIGHT);
        graphics.fill(xo, yo + 1, xo + 1, yo + IMAGE_H - 1, RAISED_LIGHT);
        graphics.fill(xo, yo + IMAGE_H - 1, xo + IMAGE_W, yo + IMAGE_H, RAISED_DARK);
        graphics.fill(xo + IMAGE_W - 1, yo + 1, xo + IMAGE_W, yo + IMAGE_H - 1, RAISED_DARK);
    }

    private void drawInventoryBackground(GuiGraphicsExtractor graphics, int xo, int yo) {
        int invShiftX = (IMAGE_W - 162) / 2 - 8;
        int invShiftY = IMAGE_H - 160 - 4 - INV_RAISE;
        graphics.blit(RenderPipelines.GUI_TEXTURED, LOOM_BACKGROUND,
            xo + 7 + invShiftX, yo + 83 + invShiftY, 7.0F, 83.0F, 162, 76, 256, 256);
    }

    /** 主内容区与底部物品栏之间的「两块拼接」凸起缝：上块底边阴影 + 下块顶边高光。 */
    private void drawToolbarDivider(GuiGraphicsExtractor graphics, int xo, int yo) {
        // 物品栏文字（Inventory）绘制在 yo + inventoryLabelY；缝就在其上方，形成上下两块贴合的区域。
        int y = yo + this.inventoryLabelY - 4;
        graphics.fill(xo + 4, y, xo + IMAGE_W - 4, y + 1, RAISED_DARK);
        graphics.fill(xo + 4, y + 1, xo + IMAGE_W - 4, y + 2, RAISED_LIGHT);
    }

    private void drawRaisedFrame(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + 1, RAISED_LIGHT);
        graphics.fill(x, y + 1, x + 1, y + h - 1, RAISED_LIGHT);
        graphics.fill(x, y + h - 1, x + w, y + h, RAISED_DARK);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, RAISED_DARK);
    }

    private void drawRecessedSlot(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + h, RECESSED_BASE);
        graphics.fill(x, y, x + w, y + 1, RAISED_DARK);
        graphics.fill(x, y + 1, x + 1, y + h - 1, RAISED_DARK);
        graphics.fill(x, y + h - 1, x + w, y + h, RAISED_LIGHT);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, RAISED_LIGHT);
    }

    private void drawButton(GuiGraphicsExtractor graphics, int x, int y, int w, String label, int mouseX, int mouseY) {
        this.drawButton(graphics, x, y, w, label, null, mouseX, mouseY);
    }

    /** 带悬停提示的按钮。 */
    private void drawButton(GuiGraphicsExtractor graphics, int x, int y, int w, String label, String tooltip,
                            int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + BUTTON_H;
        boolean pressed = hovered && this.mouseDown;
        int base = pressed ? 0xFFBDBDBD : (hovered ? 0xFFE5E5E5 : PANEL_BG);
        int light = pressed ? RAISED_DARK : RAISED_LIGHT;
        int dark = pressed ? RAISED_LIGHT : RAISED_DARK;
        graphics.fill(x, y, x + w, y + BUTTON_H, base);
        graphics.fill(x, y, x + w, y + 1, light);
        graphics.fill(x, y + 1, x + 1, y + BUTTON_H - 1, light);
        graphics.fill(x, y + BUTTON_H - 1, x + w, y + BUTTON_H, dark);
        graphics.fill(x + w - 1, y + 1, x + w, y + BUTTON_H - 1, dark);
        int tw = this.font.width(label);
        graphics.text(this.font, Component.literal(label),
            x + Math.max(1, (w - tw) / 2),
            y + (BUTTON_H - this.font.lineHeight) / 2,
            TEXT_COLOR, false);
        if (hovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
            if (tooltip != null && !tooltip.isEmpty()) {
                this.setHoverTooltip(graphics, Component.literal(tooltip), mouseX, mouseY);
            }
        }
    }

    /** 小号按钮（设置页开关用，高度 16）。 */
    private void drawSmallButton(GuiGraphicsExtractor graphics, int x, int y, int w, int h, String label,
                                 String tooltip, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
        boolean pressed = hovered && this.mouseDown;
        int base = pressed ? 0xFFBDBDBD : (hovered ? 0xFFE5E5E5 : PANEL_BG);
        int light = pressed ? RAISED_DARK : RAISED_LIGHT;
        int dark = pressed ? RAISED_LIGHT : RAISED_DARK;
        graphics.fill(x, y, x + w, y + h, base);
        graphics.fill(x, y, x + w, y + 1, light);
        graphics.fill(x, y + 1, x + 1, y + h - 1, light);
        graphics.fill(x, y + h - 1, x + w, y + h, dark);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, dark);
        int tw = this.font.width(label);
        graphics.text(this.font, Component.literal(label), x + Math.max(3, (w - tw) / 2),
            y + (h - 8) / 2, TEXT_COLOR, false);
        if (hovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
            if (tooltip != null && !tooltip.isEmpty()) {
                this.setHoverTooltip(graphics, Component.literal(tooltip), mouseX, mouseY);
            }
        }
    }

    /** 标题下方分隔线（与设置/制作面板一致）。 */
    private void drawSectionDivider(GuiGraphicsExtractor graphics, int x, int y, int w) {
        graphics.fill(x, y, x + w, y + 1, RECESSED_BASE);
    }

    /** 红色小叉（关闭/返回按钮）。 */
    private void drawCloseCross(GuiGraphicsExtractor graphics, int x, int y, int size, int color) {
        for (int i = 0; i < size; i++) {
            graphics.fill(x + i, y + i, x + i + 1, y + i + 1, color);
            graphics.fill(x + size - 1 - i, y + i, x + size - i, y + i + 1, color);
        }
    }

    /** 统一的小红叉关闭按钮：带阴影 + 凸起边框，右上角使用。 */
    private void drawCloseButton(GuiGraphicsExtractor graphics, int x, int y, int mouseX, int mouseY, String tooltip) {
        boolean hovered = this.hitCloseButton(x, y, mouseX, mouseY);
        // 阴影
        graphics.fill(x + 1, y + CLOSE_BTN, x + CLOSE_BTN + 1, y + CLOSE_BTN + 1, 0x55000000);
        graphics.fill(x + CLOSE_BTN, y + 1, x + CLOSE_BTN + 1, y + CLOSE_BTN + 1, 0x55000000);
        // 凸起小按钮
        graphics.fill(x, y, x + CLOSE_BTN, y + CLOSE_BTN, hovered ? 0xFFFFFFFF : 0xFFE8E8E8);
        graphics.fill(x, y, x + CLOSE_BTN, y + 1, RAISED_LIGHT);
        graphics.fill(x, y + 1, x + 1, y + CLOSE_BTN - 1, RAISED_LIGHT);
        graphics.fill(x, y + CLOSE_BTN - 1, x + CLOSE_BTN, y + CLOSE_BTN, RAISED_DARK);
        graphics.fill(x + CLOSE_BTN - 1, y + 1, x + CLOSE_BTN, y + CLOSE_BTN - 1, RAISED_DARK);
        // 红叉
        int s = 6;
        this.drawCloseCross(graphics, x + 3, y + 3, s, hovered ? 0xFFFF2222 : 0xFFC00000);
        if (hovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
            this.setHoverTooltip(graphics, Component.literal(tooltip), mouseX, mouseY);
        }
    }

    private boolean hitCloseButton(int x, int y, double mouseX, double mouseY) {
        return mouseX >= x - 1 && mouseX < x + CLOSE_BTN + 2 && mouseY >= y - 1 && mouseY < y + CLOSE_BTN + 2;
    }

    /** 多行悬停提示（用于列表行的旗帜外观/材料信息）。 */
    private void setHoverTooltipLines(GuiGraphicsExtractor graphics, List<Component> lines, int mouseX, int mouseY) {
        // 右键菜单/图层菜单打开时不要让预览/列表的悬停提示盖住菜单
        if (this.contextEntry != null || this.layerMenuOpen
            || (this.projectMoreOpen && !this.allowMenuTooltip)) {
            return;
        }
        if (lines == null || lines.isEmpty()) {
            return;
        }
        int tw = 0;
        for (Component c : lines) {
            tw = Math.max(tw, this.font.width(c));
        }
        int th = lines.size() * 10 + 2;
        int tx = mouseX + 12;
        int ty = mouseY - 12;
        if (tx + tw > this.leftPos + IMAGE_W - 4) {
            tx = Math.max(this.leftPos + 4, mouseX - tw - 16);
        }
        if (ty > this.topPos + this.inventoryLabelY - th - 2) {
            ty = this.topPos + this.inventoryLabelY - th - 2;
        }
        if (ty < this.topPos + 4) {
            ty = this.topPos + 4;
        }
        graphics.setComponentTooltipForNextFrame(this.font, lines, tx - 12, ty + 12);
    }

    // ------------------------------------------------------------------
    // 输入槽遮挡：覆盖到右栏的界面打开时，把右栏 3 个输入槽临时移出屏幕，
    // 避免槽内物品图标画在覆盖层上面。
    // ------------------------------------------------------------------

    private boolean overlayCoversRightPanel() {
        return this.messageOpen || this.crafting || this.renaming || this.projectionExportOpen;
    }

    private void applyLoomSlotVisibility() {
        boolean hide = this.overlayCoversRightPanel();
        SlotAccessor dye = (SlotAccessor) this.menu.getDyeSlot();
        SlotAccessor pattern = (SlotAccessor) this.menu.getPatternSlot();
        SlotAccessor banner = (SlotAccessor) this.menu.getBannerSlot();
        if (hide) {
            dye.loomstudio$setX(-1000);
            dye.loomstudio$setY(-1000);
            pattern.loomstudio$setX(-1000);
            pattern.loomstudio$setY(-1000);
            banner.loomstudio$setX(-1000);
            banner.loomstudio$setY(-1000);
        } else {
            dye.loomstudio$setX(RIGHT_X + 1);
            dye.loomstudio$setY(RIGHT_Y + 1);
            pattern.loomstudio$setX(RIGHT_X + SLOT_SIZE + SLOT_GAP + 1);
            pattern.loomstudio$setY(RIGHT_Y + 1);
            banner.loomstudio$setX(RIGHT_X + (SLOT_SIZE + SLOT_GAP) * 2 + 1);
            banner.loomstudio$setY(RIGHT_Y + 1);
        }
    }

    /** 悬停提示：定位到鼠标旁，并夹紧在面板内、不压到底部物品栏标题。 */
    private void setHoverTooltip(GuiGraphicsExtractor graphics, Component text, int mouseX, int mouseY) {
        if (this.contextEntry != null || this.layerMenuOpen
            || (this.projectMoreOpen && !this.allowMenuTooltip)) {
            return;
        }
        int tw = this.font.width(text);
        int th = 12;
        int tx = mouseX + 12;
        int ty = mouseY - 12;
        if (tx + tw > this.leftPos + IMAGE_W - 4) {
            tx = Math.max(this.leftPos + 4, mouseX - tw - 16);
        }
        if (ty > this.topPos + this.inventoryLabelY - th - 2) {
            ty = this.topPos + this.inventoryLabelY - th - 2;
        }
        if (ty < this.topPos + 4) {
            ty = this.topPos + 4;
        }
        graphics.setTooltipForNextFrame(text, tx - 12, ty + 12);
    }

    private void drawDyePanel(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        for (int i = 0; i < DYE_ORDER.length; i++) {
            int x = xo + DYE_X + (i % DYE_COLS) * (DYE_SIZE + DYE_GAP);
            int y = yo + DYE_Y + (i / DYE_COLS) * (DYE_SIZE + DYE_GAP);
            DyeColor dye = DYE_ORDER[i];
            boolean selected = this.selectedDye == dye;
            boolean missing = !this.hasDyeColor(dye);
            graphics.fill(x, y, x + DYE_SIZE, y + DYE_SIZE, selected ? this.brighten(DYE_HEX[i], 0.10F) : DYE_HEX[i]);
            if (selected) {
                graphics.fill(x, y, x + DYE_SIZE, y + 1, RAISED_DARK);
                graphics.fill(x, y + DYE_SIZE - 1, x + DYE_SIZE, y + DYE_SIZE, RAISED_LIGHT);
                graphics.fill(x, y + 1, x + 1, y + DYE_SIZE - 1, RAISED_DARK);
                graphics.fill(x + DYE_SIZE - 1, y + 1, x + DYE_SIZE, y + DYE_SIZE - 1, RAISED_LIGHT);
            } else {
                graphics.fill(x, y, x + DYE_SIZE, y + 1, RAISED_LIGHT);
                graphics.fill(x, y + DYE_SIZE - 1, x + DYE_SIZE, y + DYE_SIZE, RAISED_DARK);
                graphics.fill(x, y + 1, x + 1, y + DYE_SIZE - 1, RAISED_LIGHT);
                graphics.fill(x + DYE_SIZE - 1, y + 1, x + DYE_SIZE, y + DYE_SIZE - 1, RAISED_DARK);
            }
            if (this.keyboardMode) {
                this.drawKeyLabel(graphics, COLOR_LABELS[i], x + 1, y + DYE_SIZE - 7);
                // Ctrl 修饰键记号：右上角小三角，按染料明暗自动切换黑白以保证可见
                int marker = this.isBrightColor(DYE_HEX[i]) ? 0xFF3F3F3F : 0xFFFFFFFF;
                int mx = x + DYE_SIZE - 4;
                int my = y + 1;
                graphics.fill(mx + 1, my, mx + 2, my + 1, marker);
                graphics.fill(mx, my + 1, mx + 1, my + 2, marker);
                graphics.fill(mx + 2, my + 1, mx + 3, my + 2, marker);
            }
            if (missing) {
                graphics.fill(x, y, x + DYE_SIZE, y + DYE_SIZE, 0x88000000);
            }
            boolean hovered = mouseX >= x && mouseY >= y && mouseX < x + DYE_SIZE && mouseY < y + DYE_SIZE;
            if (hovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
                if (missing) {
                    this.setHoverTooltip(graphics, tr("gui.loomstudio.missing_dye", this.colorName(dye)), mouseX, mouseY);
                } else {
                    Component tip = Component.translatable("color.minecraft." + dye.getName());
                    if (this.keyboardMode) {
                        tip = tip.copy().append(Component.literal(" · Ctrl+" + COLOR_LABELS[i]));
                    }
                    this.setHoverTooltip(graphics, tip, mouseX, mouseY);
                }
            }
        }

        this.drawButton(graphics, xo + DYE_X, yo + DYE_BUTTONS_Y, SETTINGS_BTN_W, trs("gui.loomstudio.settings_btn"),
            trs("gui.loomstudio.tooltip_loom_settings"), mouseX, mouseY);
        this.drawButton(graphics, xo + FAVORITES_BTN_X, yo + DYE_BUTTONS_Y, FAVORITES_BTN_W, trs("gui.loomstudio.favorites_btn"),
            trs("gui.loomstudio.tooltip_loom_library"), mouseX, mouseY);
    }

    private void drawPatternPanel(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int gx = xo + PAT_X;
        int gy = yo + PAT_Y;
        for (int i = 0; i < PAT_ROWS * PAT_COLS; i++) {
            int x = gx + (i % PAT_COLS) * (PAT_SIZE + PAT_GAP);
            int y = gy + (i / PAT_COLS) * (PAT_SIZE + PAT_GAP);
            Holder<BannerPattern> pattern = this.gridPatterns.get(i);
            if (pattern == null) {
                this.drawRecessedSlot(graphics, x, y, PAT_SIZE, PAT_SIZE);
                if (this.keyboardMode) {
                    this.drawPatternKeyLabel(graphics, i, x, y);
                }
            } else {
                this.drawPatternCell(graphics, x, y, i, pattern, mouseX, mouseY);
            }
        }
    }

    /** 在绘制右预览前先按鼠标位置算出悬停图案（悬停预览需要在图案面板之前确定）。 */
    private void updateHoverPattern(int mouseX, int mouseY) {
        this.hoverPatternIndex = -1;
        if (this.mode != Mode.LOOM) {
            return;
        }
        int gx = this.leftPos + PAT_X;
        int gy = this.topPos + PAT_Y;
        for (int i = 0; i < PAT_ROWS * PAT_COLS; i++) {
            int x = gx + (i % PAT_COLS) * (PAT_SIZE + PAT_GAP);
            int y = gy + (i / PAT_COLS) * (PAT_SIZE + PAT_GAP);
            if (mouseX >= x && mouseY >= y && mouseX < x + PAT_SIZE && mouseY < y + PAT_SIZE) {
                Holder<BannerPattern> pattern = this.gridPatterns.get(i);
                if (pattern != null && this.isPatternUsable(pattern)) {
                    this.hoverPatternIndex = i;
                }
                break;
            }
        }
    }

    private void drawPatternCell(GuiGraphicsExtractor graphics, int x, int y, int index, Holder<BannerPattern> pattern, int mouseX, int mouseY) {
        boolean needsItem = !pattern.is(BannerPatternTags.NO_ITEM_REQUIRED);
        boolean usable = !needsItem || this.hasPatternItemForHolder(pattern);
        boolean selected = index == this.selectedPatternIndex;
        boolean hovered = mouseX >= x && mouseY >= y && mouseX < x + PAT_SIZE && mouseY < y + PAT_SIZE;

        Identifier bg = selected ? PATTERN_SELECTED_SPRITE : (hovered ? PATTERN_HIGHLIGHTED_SPRITE : PATTERN_SPRITE);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, bg, x, y, PAT_SIZE, PAT_SIZE);

        TextureAtlasSprite sprite = graphics.getSprite(Sheets.getBannerSprite(pattern));
        this.drawPatternIcon(graphics, x, y, sprite, usable);

        if (needsItem && usable) {
            graphics.fill(x + 1, y + 1, x + 3, y + 3, 0xFFD9C49A);
        } else if (!usable) {
            graphics.fill(x, y, x + PAT_SIZE, y + PAT_SIZE, 0x88000000);
        }

        if (this.keyboardMode) {
            this.drawPatternKeyLabel(graphics, index, x, y);
        }

        if (hovered) {
            if (usable) {
                this.hoverPatternIndex = index;
                Component tip = Component.translatable(pattern.value().translationKey() + "." + this.selectedDye.getName());
                String hint = this.patternKeyHint(index);
                if (!hint.isEmpty()) {
                    tip = tip.copy().append(Component.literal(" · " + hint));
                }
                this.setHoverTooltip(graphics, tip, mouseX, mouseY);
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            } else {
                this.setHoverTooltip(graphics, tr("gui.loomstudio.missing_pattern_item", this.patternName(pattern)), mouseX, mouseY);
            }
        }
    }

    /** 图案格对应的键位提示文本（基础层单键 / Shift 层）。 */
    private String patternKeyHint(int index) {
        if (!this.keyboardMode) {
            return "";
        }
        if (index >= 0 && index < PATTERN_KEYS.length) {
            return PATTERN_LABELS[index];
        }
        int si = index - PATTERN_SHIFT_BASE;
        if (si >= 0 && si < PATTERN_SHIFT_LABELS.length) {
            return "Shift+" + PATTERN_SHIFT_LABELS[si];
        }
        return "";
    }

    private void drawPatternIcon(GuiGraphicsExtractor graphics, int x, int y, TextureAtlasSprite sprite, boolean usable) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 4, y + 2);
        int flagColor = usable ? DyeColor.GRAY.getTextureDiffuseColor() : 0xFF6E6E6E;
        int ink = usable ? 0xFFFFFFFF : 0xFF9A9A9A;
        graphics.fill(0, 0, 5, 10, flagColor);
        this.drawFlagSprite(graphics, 0, 0, 5, 10, sprite, ink);
        graphics.pose().popMatrix();
    }

    /** 把旗帜图集里 21×40 的旗面区域按给定尺寸绘制（可用于图案图标与预览填充）。 */
    private void drawFlagSprite(GuiGraphicsExtractor graphics, int x, int y, int w, int h, TextureAtlasSprite sprite, int color) {
        float u = sprite.getU0() * this.bannerAtlasW;
        float vSpan = sprite.getV1() - sprite.getV0();
        float v = (sprite.getV0() + vSpan / 64.0F) * this.bannerAtlasH;
        // 原版旗帜贴图是 64x64，实际绘制区域为左上 21x40；32x 等高清资源包会把
        // 贴图放大到 128x128，如果仍按 21x40 采样就会只显示左上 1/4 再放大。
        int texW = Math.max(1, sprite.contents().width());
        int texH = Math.max(1, sprite.contents().height());
        int srcW = Math.max(1, Math.round(21.0F * texW / 64.0F));
        int srcH = Math.max(1, Math.round(40.0F * texH / 64.0F));
        graphics.blit(RenderPipelines.GUI_TEXTURED, sprite.atlasLocation(), x, y, u, v, w, h,
            srcW, srcH, this.bannerAtlasW, this.bannerAtlasH, color);
    }

    /** 键盘键码提示：透明背景 + 深灰小字 + 白色细描边（不遮挡图案/颜色观察）。 */
    private void drawKeyLabel(GuiGraphicsExtractor graphics, String label, int x, int y) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(0.75F, 0.75F);
        graphics.text(this.font, Component.literal(label), -1, 0, 0xFFFFFFFF, false);
        graphics.text(this.font, Component.literal(label), 1, 0, 0xFFFFFFFF, false);
        graphics.text(this.font, Component.literal(label), 0, -1, 0xFFFFFFFF, false);
        graphics.text(this.font, Component.literal(label), 0, 1, 0xFFFFFFFF, false);
        graphics.text(this.font, Component.literal(label), 0, 0, 0xFF3F3F3F, false);
        graphics.pose().popMatrix();
    }

    /** 图案格键位标签：基础层单键；Shift 层键 + 右上角小三角表示需要 Shift。 */
    private void drawPatternKeyLabel(GuiGraphicsExtractor graphics, int index, int x, int y) {
        if (index < PATTERN_KEYS.length) {
            this.drawKeyLabel(graphics, PATTERN_LABELS[index], x + 1, y + PAT_SIZE - 7);
            return;
        }
        int si = index - PATTERN_SHIFT_BASE;
        if (si < 0 || si >= PATTERN_SHIFT_LABELS.length) {
            return;
        }
        this.drawKeyLabel(graphics, PATTERN_SHIFT_LABELS[si], x + 3, y + PAT_SIZE - 7);
        int mx = x + PAT_SIZE - 4;
        int my = y + 1;
        graphics.fill(mx + 1, my, mx + 2, my + 1, PATTERN_INK);
        graphics.fill(mx, my + 1, mx + 1, my + 2, PATTERN_INK);
        graphics.fill(mx + 2, my + 1, mx + 3, my + 2, PATTERN_INK);
    }

    private void drawRightPanel(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int slotY = yo + RIGHT_Y;
        int dyeX = xo + RIGHT_X;
        int patternX = xo + RIGHT_X + SLOT_SIZE + SLOT_GAP;
        int bannerX = xo + RIGHT_X + (SLOT_SIZE + SLOT_GAP) * 2;
        this.drawRecessedSlot(graphics, dyeX, slotY, SLOT_SIZE, SLOT_SIZE);
        this.drawRecessedSlot(graphics, patternX, slotY, SLOT_SIZE, SLOT_SIZE);
        this.drawRecessedSlot(graphics, bannerX, slotY, SLOT_SIZE, SLOT_SIZE);
        // 空槽时显示原版织布机的槽位底图，提示这里放什么
        if (this.menu.getDyeSlot().getItem().isEmpty()) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, DYE_SLOT_SPRITE, dyeX + 1, slotY + 1, 16, 16);
        }
        if (this.menu.getPatternSlot().getItem().isEmpty()) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, PATTERN_SLOT_SPRITE, patternX + 1, slotY + 1, 16, 16);
        }
        if (this.menu.getBannerSlot().getItem().isEmpty()) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BANNER_SLOT_SPRITE, bannerX + 1, slotY + 1, 16, 16);
        }
        // 槽位悬停提示（覆盖层盖住右栏时不显示，避免提示浮在覆盖层上）
        boolean interactive = !this.overlayCoversRightPanel() && this.materialsEntry == null;
        if (interactive
            && mouseX >= dyeX && mouseX < dyeX + SLOT_SIZE && mouseY >= slotY && mouseY < slotY + SLOT_SIZE) {
            this.setHoverTooltip(graphics, tr("gui.loomstudio.slot_dye_tooltip"), mouseX, mouseY);
        } else if (interactive
            && mouseX >= patternX && mouseX < patternX + SLOT_SIZE && mouseY >= slotY && mouseY < slotY + SLOT_SIZE) {
            this.setHoverTooltip(graphics, tr("gui.loomstudio.slot_pattern_tooltip"), mouseX, mouseY);
        } else if (interactive
            && mouseX >= bannerX && mouseX < bannerX + SLOT_SIZE && mouseY >= slotY && mouseY < slotY + SLOT_SIZE) {
            this.setHoverTooltip(graphics, tr("gui.loomstudio.slot_banner_tooltip"), mouseX, mouseY);
        }

        int fx = xo + PREVIEW_X;
        int fy = yo + PREVIEW_Y;
        this.drawRaisedFrame(graphics, fx, fy, PREVIEW_W, PREVIEW_H);
        this.drawLayerColumnFrame(graphics, xo, yo);

        PreviewTarget target = this.resolvePreviewTarget();
        if (target != null) {
            if (target.project() != null) {
                // 字典条目用重叠排列预览（行距 1 格），与字典的半格布局一致
                if (this.dictionaryOpen) {
                    this.drawProjectGridPreviewCompact(graphics, fx, fy, target.project());
                } else {
                    this.drawProjectGridPreview(graphics, fx, fy, target.project());
                }
            } else if (target.base() != null) {
                BannerPatternLayers frameLayers = target.layers();
                if (this.mode == Mode.LOOM) {
                    Holder<BannerPattern> hovered = this.hoverPatternIndex >= 0 && this.hoverPatternIndex < this.gridPatterns.size()
                        ? this.gridPatterns.get(this.hoverPatternIndex) : null;
                    if (hovered != null && !this.hasMaxPatterns) {
                        frameLayers = this.appendPattern(frameLayers, hovered, this.selectedDye);
                    }
                }
                this.drawBannerPreview(graphics, fx, fy, target.base(), frameLayers);
                this.drawLayerColumn(graphics, xo, yo, target.base(), target.layers(), mouseX, mouseY);
            }
        }

        // 大预览悬停信息：只对单面旗帜生效；工程多旗帜预览不显示，避免误把网格当成一面旗
        if (interactive && target != null && target.project() == null && target.base() != null
            && mouseX >= fx && mouseX < fx + PREVIEW_W && mouseY >= fy && mouseY < fy + PREVIEW_H) {
            this.setHoverTooltipLines(graphics, this.previewInfoTooltip(target), mouseX, mouseY);
        }

        if (this.mode == Mode.LIBRARY && this.materialsEntry == null) {
            this.drawLibraryPreviewExtras(graphics, fx, fy, mouseX, mouseY);
        }
    }

    /** 大预览悬停提示：底色 + 每层图案/颜色。 */
    private List<Component> previewInfoTooltip(PreviewTarget target) {
        List<Component> lines = new ArrayList<>();
        lines.add(tr("gui.loomstudio.preview_info_title"));
        lines.add(tr("gui.loomstudio.details_base",
            this.colorName(DyeColor.byId(target.base().getId()))));
        int index = 1;
        for (BannerPatternLayers.Layer layer : target.layers().layers()) {
            lines.add(Component.literal(index++ + ". " + this.patternName(layer.pattern())
                + " / " + this.colorName(layer.color())));
        }
        if (target.layers().layers().isEmpty()) {
            lines.add(tr("gui.loomstudio.details_no_layers"));
        }
        return lines;
    }

    /** 解析右预览区当前显示内容：收藏库模式看选中条目；无选中时看右栏旗帜槽实时内容。 */
    private PreviewTarget resolvePreviewTarget() {
        if (this.materialsEntry != null && this.materialsEntry.project() != null) {
            return new PreviewTarget(null, BannerPatternLayers.EMPTY, this.materialsEntry.project());
        }
        if (this.mode == Mode.PROJECT && this.colorReplaceOpen && this.currentProject != null) {
            boolean hasColors = this.colorReplaceSource >= 0 && this.colorReplaceTarget >= 0;
            if (this.currentProject.cellCount() > 1) {
                // 多旗帜工程：与收藏库一样显示工程网格预览（替换后的结果）
                BannerProject previewProject = hasColors
                    ? this.currentProject.recolored(
                        this.colorReplaceScopeAll ? null : (this.selectionExplicit ? this.selectedCells : null),
                        this.colorReplaceSource, this.colorReplaceTarget)
                    : this.currentProject;
                return new PreviewTarget(null, BannerPatternLayers.EMPTY, previewProject);
            }
            BannerDesign d = this.colorReplacePreviewDesign();
            if (d != null) {
                if (hasColors) {
                    d = this.recolorDesignPreview(d, this.colorReplaceSource, this.colorReplaceTarget);
                }
                return new PreviewTarget(DyeColor.byId(d.baseColor().getId()), this.designToLayers(d), null);
            }
        }
        if (this.mode == Mode.PROJECT && this.layerDeleteOpen && this.layerEditCell != null && this.currentProject != null) {
            BannerDesign layerPreview = this.currentProject.designAt(this.layerEditCell.row(), this.layerEditCell.col());
            if (layerPreview != null) {
                if (this.layerDeleteHover >= 0 && this.layerDeleteHover < layerPreview.layers().size()) {
                    List<PatternLayer> layers = new ArrayList<>(layerPreview.layers());
                    layers.remove(this.layerDeleteHover);
                    layerPreview = new BannerDesign(layerPreview.baseColor(), layers);
                }
                return new PreviewTarget(DyeColor.byId(layerPreview.baseColor().getId()),
                    this.designToLayers(layerPreview), null);
            }
        }
        if (this.mode == Mode.PROJECT && this.currentProject != null) {
            BannerDesign selectedDesign = this.projectPreviewDesign();
            if (selectedDesign != null) {
                return new PreviewTarget(DyeColor.byId(selectedDesign.baseColor().getId()),
                    this.designToLayers(selectedDesign), null);
            }
            // 没有选中单面旗帜时回落到右栏旗帜槽
        }
        if (this.pendingImport != null) {
            // 导入预览时右侧显示导入内容的预览
            ParseResult result = this.pendingImport.result();
            if (!result.projects().isEmpty()) {
                return new PreviewTarget(null, BannerPatternLayers.EMPTY, result.projects().get(0));
            }
            if (!result.designs().isEmpty()) {
                BannerDesign d = result.designs().get(0);
                return new PreviewTarget(DyeColor.byId(d.baseColor().getId()), this.designToLayers(d), null);
            }
            if (!result.namedDesigns().isEmpty()) {
                BannerDesign d = result.namedDesigns().get(0).design();
                return new PreviewTarget(DyeColor.byId(d.baseColor().getId()), this.designToLayers(d), null);
            }
        }
        if (this.dictionaryOpen) {
            BannerDictionary.Entry dictEntry = this.selectedDictEntry();
            if (dictEntry != null) {
                return new PreviewTarget(null, BannerPatternLayers.EMPTY, dictEntry.project());
            }
        }
        if (this.mode == Mode.LIBRARY) {
            List<BannerLibrary.Entry> entries = this.library.entries();
            boolean hasSelection = this.selectedLibraryIndex >= 0 && this.selectedLibraryIndex < entries.size();
            BannerLibrary.Entry e = hasSelection ? entries.get(this.selectedLibraryIndex) : null;
            if (e != null) {
                if (e.design() != null) {
                    BannerColor base = this.craftBaseOverride != null ? this.craftBaseOverride : e.design().baseColor();
                    return new PreviewTarget(DyeColor.byId(base.getId()), this.designToLayers(e.design()), null);
                }
                return new PreviewTarget(null, BannerPatternLayers.EMPTY, e.project());
            }
            // 没有选中条目时回落到右栏旗帜槽的实时内容（放入旗帜即同步更新预览）
        }

        ItemStack banner = this.menu.getBannerSlot().getItem();
        if (banner.isEmpty() || !(banner.getItem() instanceof BannerItem bi)) {
            return null;
        }
        BannerPatternLayers layers = banner.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);
        return new PreviewTarget(bi.getColor(), layers, null);
    }

    /** 用 21×40 旗面 UV 逐层 blit 填满预览框（与主预览一致）。 */
    private void drawBannerPreview(GuiGraphicsExtractor graphics, int fx, int fy, DyeColor base, BannerPatternLayers layers) {
        int px = fx + 1;
        int py = fy + 1;
        int pw = PREVIEW_W - 2;
        int ph = PREVIEW_H - 2;
        TextureAtlasSprite baseSprite = graphics.getSprite(Sheets.BANNER_PATTERN_BASE);
        this.drawFlagSprite(graphics, px, py, pw, ph, baseSprite, base.getTextureDiffuseColor());
        for (BannerPatternLayers.Layer layer : layers.layers()) {
            TextureAtlasSprite layerSprite = graphics.getSprite(Sheets.getBannerSprite(layer.pattern()));
            this.drawFlagSprite(graphics, px, py, pw, ph, layerSprite, layer.color().getTextureDiffuseColor());
        }
    }

    /** 层列外框：与主预览框同款的凸起边框，平时也常驻显示。 */
    private void drawLayerColumnFrame(GuiGraphicsExtractor graphics, int xo, int yo) {
        int fx = xo + LAYER_FRAME_X;
        int fy = yo + LAYER_FRAME_Y;
        this.drawRaisedFrame(graphics, fx, fy, LAYER_FRAME_W, LAYER_FRAME_H);
        graphics.fill(fx + 1, fy + 1, fx + LAYER_FRAME_W - 1, fy + LAYER_FRAME_H - 1, PREVIEW_BG);
    }

    /** 主预览右侧「当前旗帜第 1~6 层」竖列，自上而下紧密排列；悬停显示该层的颜色与图案名。 */
    private void drawLayerColumn(GuiGraphicsExtractor graphics, int xo, int yo, DyeColor base,
                                 BannerPatternLayers layers, int mouseX, int mouseY) {
        List<BannerPatternLayers.Layer> list = layers.layers();
        int count = Math.min(list.size(), LAYER_COL_MAX);
        boolean interactive = !this.overlayCoversRightPanel() && this.materialsEntry == null;
        int cx = xo + LAYER_COL_X;
        int cy = yo + LAYER_COL_Y;
        TextureAtlasSprite baseSprite = graphics.getSprite(Sheets.BANNER_PATTERN_BASE);
        for (int i = 0; i < count; i++) {
            int y = cy + i * LAYER_COL_H;
            boolean hovered = interactive && mouseX >= cx && mouseX < cx + LAYER_COL_W
                && mouseY >= y && mouseY < y + LAYER_COL_H;
            this.drawRaisedFrame(graphics, cx, y, LAYER_COL_W, LAYER_COL_H);
            BannerPatternLayers.Layer layer = list.get(i);
            this.drawFlagSprite(graphics, cx + 1, y + 1, LAYER_COL_W - 2, LAYER_COL_H - 2, baseSprite, base.getTextureDiffuseColor());
            TextureAtlasSprite layerSprite = graphics.getSprite(Sheets.getBannerSprite(layer.pattern()));
            this.drawFlagSprite(graphics, cx + 1, y + 1, LAYER_COL_W - 2, LAYER_COL_H - 2, layerSprite, layer.color().getTextureDiffuseColor());
            if (hovered) {
                graphics.outline(cx, y, LAYER_COL_W, LAYER_COL_H, 0xFF3F3F3F);
                List<Component> lines = new ArrayList<>();
                lines.add(tr("gui.loomstudio.layer_tooltip_index", i + 1));
                lines.add(Component.translatable(layer.pattern().value().translationKey() + "." + layer.color().getName())
                    .withStyle(style -> style.withColor(layer.color().getTextColor())));
                this.setHoverTooltipLines(graphics, lines, mouseX, mouseY);
            }
        }
    }

    /** 收藏库预览下方额外 UI：无选中时的说明 / 选中设计时的底色切换按钮。 */
    private void drawLibraryPreviewExtras(GuiGraphicsExtractor graphics, int fx, int fy, int mouseX, int mouseY) {
        List<BannerLibrary.Entry> entries = this.library.entries();
        boolean hasSelection = this.selectedLibraryIndex >= 0 && this.selectedLibraryIndex < entries.size();
        if (!hasSelection) {
            ItemStack banner = this.menu.getBannerSlot().getItem();
            if (!banner.isEmpty() && banner.getItem() instanceof BannerItem) {
                graphics.text(this.font, tr("gui.loomstudio.preview_main_banner"), fx, fy + PREVIEW_H + 3, TEXT_COLOR, false);
            }
            return;
        }
        BannerLibrary.Entry e = entries.get(this.selectedLibraryIndex);
        if (e.design() == null) {
            if (e.project() != null) {
                graphics.text(this.font, tr("gui.loomstudio.project_right_edit"), fx, fy + PREVIEW_H + 3, TEXT_COLOR, false);
            }
            return;
        }
        int hy = fy + PREVIEW_H + 2;
        BannerColor base = this.craftBaseOverride != null ? this.craftBaseOverride : e.design().baseColor();
        boolean interactive = !this.overlayCoversRightPanel() && this.materialsEntry == null;
        boolean hb = interactive && mouseX >= fx && mouseY >= hy && mouseX < fx + PREVIEW_W && mouseY < hy + 12;
        this.drawRaisedFrame(graphics, fx, hy, PREVIEW_W, 12);
        if (hb) {
            graphics.fill(fx + 1, hy + 1, fx + PREVIEW_W - 1, hy + 11, 0xFFF2F2F2);
        }
        String baseText = trs("gui.loomstudio.base_color",
            this.shortColorName(DyeColor.byId(base.getId())));
        // 固定 0.75 缩放（与之前文本大小一致，不再按宽度自动缩放）
        graphics.pose().pushMatrix();
        graphics.pose().translate(fx + 2, hy + 2);
        graphics.pose().scale(0.75F, 0.75F);
        graphics.text(this.font, Component.literal(baseText), 0, 0, TEXT_COLOR, false);
        graphics.pose().popMatrix();
        if (hb) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
            this.setHoverTooltip(graphics, tr("gui.loomstudio.tooltip_base_color_cycle", this.colorName(DyeColor.byId(base.getId()))),
                mouseX, mouseY);
        }
    }

    /** 工程网格预览（收藏库工程条目），用 UV 逐层 blit 填满每一格。 */
    private void drawProjectGridPreview(GuiGraphicsExtractor graphics, int fx, int fy, BannerProject p) {
        int rows = p.rows();
        int cols = p.cols();
        int availW = PREVIEW_W - 2;
        int availH = PREVIEW_H - 2;
        int cellW = Math.max(3, Math.min(availW / Math.max(1, cols), availH / Math.max(1, 2 * rows)));
        int cellH = cellW * 2;
        if (cols * cellW <= availW && rows * cellH <= availH) {
            int gx = fx + 1 + (availW - cols * cellW) / 2;
            int gy = fy + 1 + (availH - rows * cellH) / 2;
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    BannerDesign d = p.designAt(r, c);
                    if (d != null) {
                        int x = gx + c * cellW;
                        int y = gy + (rows - 1 - r) * cellH;
                        this.drawBannerDesignPreview(graphics, x, y, cellW, cellH, d, null);
                    }
                }
            }
        } else if (!p.designs().isEmpty()) {
            BannerDesign d = p.designs().values().iterator().next();
            this.drawBannerDesignPreview(graphics, fx + 1, fy + 1, PREVIEW_W - 2, PREVIEW_H - 2, d, null);
        }
    }

    /** 字典条目预览：按重叠排列（行距 1 格）绘制多旗帜，匹配字典的半格行布局。 */
    private void drawProjectGridPreviewCompact(GuiGraphicsExtractor graphics, int fx, int fy, BannerProject p) {
        int rows = Math.max(1, p.rows());
        int cols = Math.max(1, p.cols());
        int availW = PREVIEW_W - 2;
        int availH = PREVIEW_H - 2;
        int cellW = Math.max(3, Math.min(availW / cols, availH / (rows + 1)));
        int cellH = cellW * 2;
        int gridW = cols * cellW;
        int gridH = (rows - 1) * cellW + cellH;
        if (gridW > availW || gridH > availH) {
            this.drawProjectGridPreview(graphics, fx, fy, p);
            return;
        }
        int gx = fx + 1 + (availW - gridW) / 2;
        int gy = fy + 1 + (availH - gridH) / 2;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                BannerDesign d = p.designAt(r, c);
                if (d == null) {
                    continue;
                }
                int x = gx + c * cellW;
                int y = gy + (rows - 1 - r) * cellW;
                this.drawBannerDesignPreview(graphics, x, y, cellW, cellH, d, null);
            }
        }
    }

    /** 把一个 BannerDesign 按给定尺寸逐层 blit 填满。 */
    private void drawBannerDesignPreview(GuiGraphicsExtractor graphics, int x, int y, int w, int h, BannerDesign d, DyeColor baseOverride) {
        DyeColor base = baseOverride != null ? baseOverride : DyeColor.byId(d.baseColor().getId());
        TextureAtlasSprite baseSprite = graphics.getSprite(Sheets.BANNER_PATTERN_BASE);
        this.drawFlagSprite(graphics, x, y, w, h, baseSprite, base.getTextureDiffuseColor());
        for (BannerPatternLayers.Layer layer : this.designToLayers(d).layers()) {
            TextureAtlasSprite layerSprite = graphics.getSprite(Sheets.getBannerSprite(layer.pattern()));
            this.drawFlagSprite(graphics, x, y, w, h, layerSprite, layer.color().getTextureDiffuseColor());
        }
    }

    /** 颜色是否偏亮（用于选择对比色记号）。 */
    private boolean isBrightColor(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 140;
    }

    /** 在当前图层上追加一个图案层（用于图案悬停预览）。 */
    private BannerPatternLayers appendPattern(BannerPatternLayers current, Holder<BannerPattern> pattern, DyeColor dye) {
        List<BannerPatternLayers.Layer> layers = new ArrayList<>(current.layers());
        layers.add(new BannerPatternLayers.Layer(pattern, dye));
        return new BannerPatternLayers(layers);
    }

    /** 就地设置面板（与主界面同款浅色面板，编辑点击间隔 + 键盘模式，保存写回 config.json）。 */
    private void drawSettingsPanel(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int px = xo + SETTINGS_X;
        int py = yo + SETTINGS_Y;
        int w = SETTINGS_W;
        int h = SETTINGS_H;
        graphics.fill(px, py, px + w, py + h, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, w, h);
        this.drawCloseButton(graphics, px + w - CLOSE_BTN - 4, py + 4, mouseX, mouseY,
            trs("gui.loomstudio.tooltip_settings_close"));
        graphics.text(this.font, tr("gui.loomstudio.settings_title"), px + 8, py + 6, TEXT_COLOR, false);
        graphics.fill(px + 4, py + 17, px + w - 4, py + 18, RECESSED_BASE);

        this.drawSettingsTab(graphics, px + 8, py + 21, 44,
            trs("gui.loomstudio.settings_tab_general"), 0, mouseX, mouseY);
        this.drawSettingsTab(graphics, px + 56, py + 21, 44,
            trs("gui.loomstudio.settings_tab_batch"), 1, mouseX, mouseY);

        if (this.settingsPage == 0) {
            this.drawGeneralSettings(graphics, px, py, mouseX, mouseY);
        } else {
            this.drawBatchSettings(graphics, px, py, mouseX, mouseY);
        }
        this.drawButton(graphics, px + 68, py + 96, 44, trs("gui.loomstudio.save"),
            trs("gui.loomstudio.tooltip_settings_save"), mouseX, mouseY);
    }

    private void drawSettingsTab(GuiGraphicsExtractor graphics, int x, int y, int w, String label,
                                 int page, int mouseX, int mouseY) {
        this.drawSmallButton(graphics, x, y, w, 14, label, null, mouseX, mouseY);
        if (this.settingsPage == page) {
            graphics.fill(x + 2, y + 12, x + w - 2, y + 13, 0xFF3F3F3F);
        }
    }

    private void drawGeneralSettings(GuiGraphicsExtractor graphics, int px, int py, int mouseX, int mouseY) {
        graphics.text(this.font, tr("gui.loomstudio.click_interval"), px + 10, py + 42, TEXT_COLOR, false);
        boolean tooFast = this.settingsIntervalMs < 150;
        graphics.text(this.font, Component.literal(this.settingsIntervalMs + " ms"), px + 86, py + 42,
            tooFast ? 0xFFB00020 : TEXT_COLOR, false);
        if (tooFast) {
            graphics.text(this.font, Component.literal("!"), px + 128, py + 42, 0xFFB00020, false);
        }
        boolean intervalHover = mouseX >= px + 8 && mouseX < px + 8 + this.font.width(tr("gui.loomstudio.click_interval")) + 6
            && mouseY >= py + 38 && mouseY < py + 52;
        if (intervalHover) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
            this.setHoverTooltip(graphics, tr("gui.loomstudio.tooltip_click_interval"), mouseX, mouseY);
        }

        int trackX = px + 10;
        int trackY = py + 54;
        int trackW = SETTINGS_TRACK_W;
        this.drawRecessedSlot(graphics, trackX, trackY, trackW, 8);
        int handleX = trackX + (int) ((float) (this.settingsIntervalMs - SETTINGS_MIN)
            / (SETTINGS_MAX - SETTINGS_MIN) * (trackW - 6));
        this.drawRaisedFrame(graphics, handleX, trackY - 1, 6, 10);

        graphics.text(this.font, tr("gui.loomstudio.keyboard_mode"), px + 10, py + 70, TEXT_COLOR, false);
        boolean keyboardHover = mouseX >= px + 8
            && mouseX < px + 10 + this.font.width(tr("gui.loomstudio.keyboard_mode"))
            && mouseY >= py + 66 && mouseY < py + 80;
        if (keyboardHover) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
            this.setHoverTooltip(graphics, tr("gui.loomstudio.tooltip_keyboard_toggle"), mouseX, mouseY);
        }
        this.drawSmallButton(graphics, px + 90, py + 66, 44, 16,
            this.settingsKeyboardMode ? trs("gui.loomstudio.on") : trs("gui.loomstudio.off"),
            trs("gui.loomstudio.tooltip_keyboard_toggle"), mouseX, mouseY);
    }

    private void drawBatchSettings(GuiGraphicsExtractor graphics, int px, int py, int mouseX, int mouseY) {
        graphics.text(this.font, tr("gui.loomstudio.return_mode"), px + 10, py + 44, TEXT_COLOR, false);
        boolean returnHover = mouseX >= px + 8
            && mouseX < px + 10 + this.font.width(tr("gui.loomstudio.return_mode"))
            && mouseY >= py + 40 && mouseY < py + 52;
        if (returnHover) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
            this.setHoverTooltip(graphics, tr("gui.loomstudio.tooltip_return_mode"), mouseX, mouseY);
        }
        this.drawSmallButton(graphics, px + 88, py + 40, 64, 16,
            this.returnModeLabel(this.settingsReturnMode),
            this.returnModeTooltip(this.settingsReturnMode), mouseX, mouseY);

        graphics.text(this.font, tr("gui.loomstudio.craft_order"), px + 10, py + 62, TEXT_COLOR, false);
        boolean orderHover = mouseX >= px + 8
            && mouseX < px + 10 + this.font.width(tr("gui.loomstudio.craft_order"))
            && mouseY >= py + 58 && mouseY < py + 70;
        if (orderHover) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
            this.setHoverTooltip(graphics, tr("gui.loomstudio.tooltip_craft_order"), mouseX, mouseY);
        }
        this.drawSmallButton(graphics, px + 88, py + 58, 64, 16,
            this.settingsCraftOrder == LoomStudioConfig.CraftOrder.COLUMN
                ? trs("gui.loomstudio.craft_order_column")
                : trs("gui.loomstudio.craft_order_row"),
            this.settingsCraftOrder == LoomStudioConfig.CraftOrder.COLUMN
                ? trs("gui.loomstudio.tooltip_craft_order_column")
                : trs("gui.loomstudio.tooltip_craft_order_row"),
            mouseX, mouseY);

        graphics.text(this.font, tr("gui.loomstudio.default_overlap"), px + 10, py + 80, TEXT_COLOR, false);
        boolean displayHover = mouseX >= px + 8
            && mouseX < px + 10 + this.font.width(tr("gui.loomstudio.default_overlap"))
            && mouseY >= py + 76 && mouseY < py + 88;
        if (displayHover) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
            this.setHoverTooltip(graphics, tr("gui.loomstudio.tooltip_default_overlap"), mouseX, mouseY);
        }
        this.drawSmallButton(graphics, px + 88, py + 76, 64, 16,
            this.settingsDefaultCompactRows
                ? trs("gui.loomstudio.display_compact_short")
                : trs("gui.loomstudio.display_normal_short"),
            trs("gui.loomstudio.tooltip_default_overlap"), mouseX, mouseY);
    }

    private String returnModeLabel(LoomStudioConfig.ReturnMode mode) {
        return switch (mode) {
            case STACK -> trs("gui.loomstudio.return_mode_stack");
            case ORDER -> trs("gui.loomstudio.return_mode_order");
            case FORCED_ORDER -> trs("gui.loomstudio.return_mode_forced");
        };
    }

    private String returnModeTooltip(LoomStudioConfig.ReturnMode mode) {
        return switch (mode) {
            case STACK -> trs("gui.loomstudio.tooltip_return_mode_stack");
            case ORDER -> trs("gui.loomstudio.tooltip_return_mode_order");
            case FORCED_ORDER -> trs("gui.loomstudio.tooltip_return_mode_forced");
        };
    }

        /** 导入类型选择覆盖层（.banner / JSON 文件 / 剪贴板），与主界面同款浅色面板。 */
    private void drawImportTypeChooser(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        // 左侧窄面板，露出右侧预览（与收藏栏布局一致）
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int w = SETTINGS_W;
        int h = SETTINGS_H;
        graphics.fill(px, py, px + w, py + h, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, w, h);
        this.drawCloseButton(graphics, px + w - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.close"));
        graphics.text(this.font, tr("gui.loomstudio.import_type_title"), px + 8, py + 6, TEXT_COLOR, false);
        this.drawSectionDivider(graphics, px + 4, py + 17, w - 8);
        this.drawButton(graphics, px + 8, py + 26, 76, ".banner", trs("gui.loomstudio.tooltip_import_banner"), mouseX, mouseY);
        this.drawButton(graphics, px + 88, py + 26, 80, trs("gui.loomstudio.import_loomstudio"), trs("gui.loomstudio.tooltip_import_loomstudio"), mouseX, mouseY);
        this.drawButton(graphics, px + 8, py + 48, 76, "Loombook", trs("gui.loomstudio.tooltip_import_loombook"), mouseX, mouseY);
        this.drawButton(graphics, px + 88, py + 48, 80, trs("gui.loomstudio.clipboard"), trs("gui.loomstudio.tooltip_clipboard"), mouseX, mouseY);
        this.drawButton(graphics, px + 8, py + 70, 76, trs("gui.loomstudio.import_dict"), trs("gui.loomstudio.tooltip_import_dict"), mouseX, mouseY);
        this.drawButton(graphics, px + 88, py + 70, 80, trs("gui.loomstudio.scan_from_world"), trs("gui.loomstudio.tooltip_scan_from_world"), mouseX, mouseY);
        this.drawButton(graphics, px + 8, py + 88, 160, trs("gui.loomstudio.import_litematic"), trs("gui.loomstudio.tooltip_import_litematic"), mouseX, mouseY);
        graphics.text(this.font, tr("gui.loomstudio.import_format_hint"), px + 8, py + 110, 0xFF6E6E6E, false);
    }

    /** 收藏库条目右键菜单（重命名 / 删除 / 详情 / 导出 / 编辑）。 */
    private void drawContextMenu(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        if (this.contextEntry == null) {
            return;
        }
        String[] items = {trs("gui.loomstudio.craft"), trs("gui.loomstudio.ctx_edit"),
            trs("gui.loomstudio.ctx_export"), trs("gui.loomstudio.ctx_details"),
            trs("gui.loomstudio.ctx_rename"), trs("gui.loomstudio.ctx_delete")};
        int w = CTX_W;
        int h = items.length * CTX_ROW_H + 4;
        int x = Math.min(Math.max(this.contextX, xo + 4), xo + IMAGE_W - w - 4);
        int y = Math.min(Math.max(this.contextY, yo + 4), yo + IMAGE_H - h - 4);
        graphics.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x55000000);
        graphics.fill(x, y, x + w, y + h, 0xFFE8E8E8);
        this.drawRaisedFrame(graphics, x, y, w, h);
        for (int i = 0; i < items.length; i++) {
            int iy = y + 2 + i * CTX_ROW_H;
            boolean hov = mouseX >= x && mouseX < x + w && mouseY >= iy && mouseY < iy + CTX_ROW_H - 1;
            if (hov) {
                graphics.fill(x + 1, iy, x + w - 1, iy + CTX_ROW_H - 1, 0xFFCFCFCF);
            }
            graphics.text(this.font, Component.literal(items[i]), x + 6, iy + 4, TEXT_COLOR, false);
            if (hov) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }
        }
    }

    /** 自动制作中的进度面板：浅色风格，只占左侧内容区，右侧大预览保持可见。 */
    /** 当前制作到的工程格子：界面显示用 1 起始的行列（行从上往下数）。 */
    private String currentProjectCellInfo() {
        if (this.currentProject == null || this.projectCraftRemaining.isEmpty()) {
            return "";
        }
        BannerProject.Cell cell = this.projectCraftRemaining.get(0);
        int displayRow = this.currentProject.rows() - cell.row();
        int displayCol = cell.col() + 1;
        int index = this.projectCraftTotal - this.projectCraftRemaining.size() + 1;
        return trs("gui.loomstudio.crafting_cell_line",
            displayRow, this.currentProject.rows(), displayCol, this.currentProject.cols(),
            index, this.projectCraftTotal);
    }

    private void drawCraftingPanel(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int pw = PANEL_RIGHT - PANEL_X;
        int ph = SETTINGS_H;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        graphics.text(this.font, tr("gui.loomstudio.crafting_title"), px + 8, py + 6, TEXT_COLOR, false);
        graphics.fill(px + 4, py + 17, px + pw - 4, py + 18, RECESSED_BASE);

        int cur = this.menu.getBannerSlot().getItem()
            .getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY).layers().size();
        int total;
        int done;
        if (this.projectCraftActive || this.projectCraftPaused) {
            total = Math.max(1, this.projectCraftTotal);
            done = Math.max(0, this.projectCraftTotal - this.projectCraftRemaining.size());
            graphics.text(this.font, tr("gui.loomstudio.project_crafting", done),
                px + 10, py + 30, TEXT_COLOR, false);
            String cellInfo = this.currentProjectCellInfo();
            graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(
                    cellInfo.isEmpty() ? trs("gui.loomstudio.current_layers", cur) : cellInfo, pw - 20)),
                px + 10, py + 44, 0xFF6E6E6E, false);
        } else if (this.craftTarget != null) {
            BannerPatternLayers bpl = this.designToLayers(this.craftTarget);
            graphics.bannerPattern(this.flag, DyeColor.byId(this.craftTarget.baseColor().getId()), bpl,
                px + 12, py + 22, px + 30, py + 58);
            total = Math.max(1, this.craftTarget.layerCount());
            done = Math.min(cur, total);
            graphics.text(this.font, tr("gui.loomstudio.auto_crafting", done, total),
                px + 46, py + 30, TEXT_COLOR, false);
            graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(
                    this.craftTarget.toBannerCode(), pw - 54)), px + 46, py + 42, 0xFF6E6E6E, false);
        } else if (this.libraryCrafting) {
            total = LAYER_COL_MAX;
            done = Math.min(cur, total);
            graphics.text(this.font, tr("gui.loomstudio.library_crafting", cur),
                px + 10, py + 30, TEXT_COLOR, false);
        } else {
            int totalCells = this.currentProject == null ? 0 : this.currentProject.cellCount();
            if (this.selectionExplicit && !this.selectedCells.isEmpty()) {
                totalCells = this.selectedCells.size();
            }
            total = Math.max(1, totalCells);
            done = this.completedCells.size();
            graphics.text(this.font, tr("gui.loomstudio.project_crafting", done),
                px + 10, py + 30, TEXT_COLOR, false);
            graphics.text(this.font, tr("gui.loomstudio.current_layers", cur),
                px + 10, py + 44, 0xFF6E6E6E, false);
        }
        // 进度条
        int barX = px + 10;
        int barY = py + 60;
        int barW = pw - 20;
        int barH = 8;
        this.drawRecessedSlot(graphics, barX, barY, barW, barH);
        int fillW = (int) ((barW - 2) * Math.min(1.0F, done / (float) Math.max(1, total)));
        if (fillW > 0) {
            graphics.fill(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1, 0xFF5E8C3A);
        }
        graphics.text(this.font, tr("gui.loomstudio.crafting_progress", done, total),
            px + 10, py + 72, 0xFF6E6E6E, false);
        String modeLine = trs("gui.loomstudio.crafting_mode_line",
            this.returnModeLabel(this.config.returnMode),
            this.settingsCraftOrderName(this.config.craftOrder));
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(modeLine, pw - 20)),
            px + 10, py + 84, 0xFF6E6E6E, false);

        this.drawButton(graphics, px + 8, py + 96, 56,
            trs(this.projectCraftActive ? "gui.loomstudio.project_pause" : "gui.loomstudio.cancel"),
            trs(this.projectCraftActive
                ? "gui.loomstudio.tooltip_project_pause" : "gui.loomstudio.tooltip_stop_craft"),
            mouseX, mouseY);
    }

    // ------------------------------------------------------------------
    // 模式按钮
    // ------------------------------------------------------------------

    private List<Btn> modeButtons() {
        return switch (this.mode) {
            case LOOM -> List.of();
            case LIBRARY -> List.of();
            case SETTINGS -> List.of();
            case PROJECT -> List.of(
                new Btn(6, 26,
                    trs(this.projectHasSavedProgress() ? "gui.loomstudio.project_resume" : "gui.loomstudio.start"),
                    trs(this.projectHasSavedProgress()
                        ? "gui.loomstudio.tooltip_project_resume" : "gui.loomstudio.tooltip_start"),
                    Action.START_PROJECT),
                new Btn(34, 26, trs("gui.loomstudio.reset"),
                    trs(this.projectCraftPaused || this.projectHasSavedProgress()
                        ? "gui.loomstudio.tooltip_reset_progress" : "gui.loomstudio.tooltip_reset_all"),
                    Action.RESET_PROJECT),
                new Btn(62, 24, trs("gui.loomstudio.select_all_short"), trs("gui.loomstudio.tooltip_select_all"), Action.SELECT_ALL),
                new Btn(88, 24, trs("gui.loomstudio.invert_short"), trs("gui.loomstudio.tooltip_invert"), Action.INVERT),
                new Btn(114, 26, trs("gui.loomstudio.project_save"), trs("gui.loomstudio.tooltip_save_project"), Action.SAVE_PROJECT),
                new Btn(142, 24, trs("gui.loomstudio.more"), trs("gui.loomstudio.tooltip_more"), Action.MORE_MENU)
            );
        };
    }

    private void drawModeButtons(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        for (Btn b : this.modeButtons()) {
            this.drawButton(graphics, xo + b.x(), yo + BUTTON_Y, b.w(), b.label(), b.tooltip(), mouseX, mouseY);
        }
    }

    private void drawLibraryPanel(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int pw = PANEL_RIGHT - PANEL_X;
        int ph = LIB_BOTTOM - PANEL_Y;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        List<BannerLibrary.Entry> entries = this.library.entries();
        graphics.text(this.font, tr("gui.loomstudio.library_title", entries.size()), px + 5, py + 2, TEXT_COLOR, false);

        // 右上角红色小叉：返回织布（LOOM 模式入口）
        int closeX = xo + PANEL_RIGHT - CLOSE_BTN - 4;
        int closeY = yo + PANEL_Y + 4;
        this.drawCloseButton(graphics, closeX, closeY, mouseX, mouseY, trs("gui.loomstudio.tooltip_back_loom"));

        // 按钮行：工程 / 导入 / 导出 / 收藏 / 排序（与 LOOM 模式按钮同款样式）
        int by = yo + LIB_BTN_Y;
        int bx = xo + LIB_BTN_X0;
        this.drawButton(graphics, bx, by, LIB_BTN_W, trs("gui.loomstudio.project_mode"),
            trs("gui.loomstudio.tooltip_library_project"), mouseX, mouseY);
        this.drawButton(graphics, bx + (LIB_BTN_W + LIB_BTN_GAP), by, LIB_BTN_W, trs("gui.loomstudio.import"),
            trs("gui.loomstudio.tooltip_import"), mouseX, mouseY);
        this.drawButton(graphics, bx + 2 * (LIB_BTN_W + LIB_BTN_GAP), by, LIB_BTN_W, trs("gui.loomstudio.export"),
            trs("gui.loomstudio.tooltip_export"), mouseX, mouseY);
        this.drawButton(graphics, bx + 3 * (LIB_BTN_W + LIB_BTN_GAP), by, LIB_BTN_W, trs("gui.loomstudio.favorite"),
            trs("gui.loomstudio.tooltip_save"), mouseX, mouseY);
        this.drawButton(graphics, bx + 4 * (LIB_BTN_W + LIB_BTN_GAP), by, LIB_BTN_W, trs("gui.loomstudio.sort"),
            trs("gui.loomstudio.tooltip_sort", this.sortModeName()), mouseX, mouseY);

        int listX = xo + LIB_LIST_X;
        int listRight = xo + LIB_LIST_RIGHT;
        int maxRows = this.libraryMaxRows();

        if (entries.isEmpty()) {
            graphics.text(this.font, tr("gui.loomstudio.library_empty"),
                xo + 10, yo + LIB_LIST_Y, 0xFF6E6E6E, false);
        } else {
            for (int i = 0; i < maxRows; i++) {
                int idx = this.libraryScroll + i;
                if (idx >= entries.size()) {
                    break;
                }
                BannerLibrary.Entry e = entries.get(idx);
                int y = yo + LIB_LIST_Y + i * LIB_ROW_H;
                boolean selected = this.selectedLibraryIds.contains(e.id());
                boolean hovered = mouseX >= listX && mouseY >= y && mouseX < listRight && mouseY < y + LIB_ROW_H - 1;
                int bg = selected ? 0xFFB8C8E8 : (hovered ? 0xFFEDEDED : 0xFFE2E2E2);
                graphics.fill(listX, y, listRight, y + LIB_ROW_H - 1, bg);
                if (selected) {
                    graphics.outline(listX, y, listRight - listX, LIB_ROW_H - 1, 0xFF7FA3FF);
                }
                // 列表缩略图用旗面 UV 平铺（与右侧大预览同一套绘制）
                if (e.design() != null) {
                    this.drawBannerDesignPreview(graphics, listX + 1, y + 1, LIB_ROW_THUMB_W, LIB_ROW_THUMB_H, e.design(), null);
                } else {
                    graphics.fill(listX + 1, y + 1, listX + 1 + LIB_ROW_THUMB_W, y + 1 + LIB_ROW_THUMB_H, 0xFF8B8B8B);
                }
                String name = this.font.plainSubstrByWidth(e.name(), listRight - listX - 14);
                graphics.text(this.font, Component.literal(name), listX + 12, y + 3, TEXT_COLOR, false);
                if (hovered && this.contextEntry == null) {
                    graphics.requestCursor(CursorTypes.POINTING_HAND);
                    // 材料行已移除：悬停时显示材料清单
                    this.setHoverTooltipLines(graphics, this.libraryEntryTooltip(e), mouseX, mouseY);
                }
            }
        }

        if (entries.size() > maxRows) {
            int trackX = xo + LIB_LIST_RIGHT + 1;
            int trackY = yo + LIB_LIST_Y;
            int trackH = maxRows * LIB_ROW_H - 1;
            graphics.fill(trackX, trackY, trackX + LIB_SCROLLBAR_W, trackY + trackH, 0xFF555555);
            int thumbH = Math.max(10, (int) ((long) maxRows * trackH / entries.size()));
            int thumbY = trackY + (int) ((long) this.libraryScroll * (trackH - thumbH) / Math.max(1, entries.size() - maxRows));
            graphics.fill(trackX, thumbY, trackX + LIB_SCROLLBAR_W, thumbY + thumbH, 0xFFBBBBBB);
        }
    }

    /** 收藏条目悬停提示：单旗显示旗帜/染料/图案（数量 1 省略；过长省略号），工程显示简版尺寸信息。 */
    private List<Component> libraryEntryTooltip(BannerLibrary.Entry e) {
        List<Component> lines = new ArrayList<>();
        if (e.project() != null) {
            lines.add(tr("gui.loomstudio.tooltip_project_size", e.project().rows(), e.project().cols()));
            lines.add(tr("gui.loomstudio.tooltip_project_count", e.project().cellCount()));
            return lines;
        }
        if (e.designs().isEmpty()) {
            lines.add(tr("gui.loomstudio.materials_empty"));
            return lines;
        }
        Map<BannerColor, Integer> banners = new java.util.LinkedHashMap<>();
        Map<BannerColor, Integer> dyes = new java.util.LinkedHashMap<>();
        Map<Integer, Integer> patternItems = new java.util.LinkedHashMap<>();
        for (BannerDesign d : e.designs()) {
            banners.merge(d.baseColor(), 1, Integer::sum);
            MaterialRequirement req = MaterialRequirement.of(d);
            for (var de : req.dyeCounts().entrySet()) {
                dyes.merge(de.getKey(), de.getValue(), Integer::sum);
            }
            for (Integer pid : req.requiredPatternItems()) {
                patternItems.merge(pid, 1, Integer::sum);
            }
        }
        int maxW = IMAGE_W - 56;
        lines.add(Component.literal(this.ellipsizeLine(trs("gui.loomstudio.materials_banner_label")
            + this.joinMaterials(banners, false), maxW)));
        lines.add(Component.literal(this.ellipsizeLine(trs("gui.loomstudio.materials_dye_label")
            + this.joinMaterials(dyes, false), maxW)));
        StringBuilder pa = new StringBuilder();
        for (var it : patternItems.entrySet()) {
            if (pa.length() > 0) {
                pa.append(' ');
            }
            pa.append(this.patternNameById(it.getKey()));
            if (it.getValue() > 1) {
                pa.append('x').append(it.getValue());
            }
        }
        lines.add(Component.literal(this.ellipsizeLine(trs("gui.loomstudio.materials_pattern_label")
            + (pa.length() == 0 ? trs("gui.loomstudio.materials_none") : pa.toString()), maxW)));
        return lines;
    }

    private String joinMaterials(Map<BannerColor, Integer> counts, boolean withCountOne) {
        StringBuilder sb = new StringBuilder();
        for (var entry : counts.entrySet()) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(this.colorName(DyeColor.byId(entry.getKey().getId())));
            if (entry.getValue() > 1 || withCountOne) {
                sb.append('x').append(entry.getValue());
            }
        }
        return sb.length() == 0 ? trs("gui.loomstudio.materials_none") : sb.toString();
    }

    private String ellipsizeLine(String s, int maxWidth) {
        if (this.font.width(s) <= maxWidth) {
            return s;
        }
        return this.font.plainSubstrByWidth(s, maxWidth - 6) + "…";
    }

    /** 材料三行（悬停与详情共用）：旗帜：… / 染料：… / 图案：…，每行保持单行不换行。 */
    private List<Component> materialLines(BannerLibrary.Entry e) {
        Map<BannerColor, Integer> banners = new java.util.LinkedHashMap<>();
        Map<BannerColor, Integer> dyes = new java.util.LinkedHashMap<>();
        Map<Integer, Integer> patternItems = new java.util.LinkedHashMap<>();
        int total = 0;
        for (BannerDesign d : e.designs()) {
            total++;
            banners.merge(d.baseColor(), 1, Integer::sum);
            MaterialRequirement req = MaterialRequirement.of(d);
            for (var de : req.dyeCounts().entrySet()) {
                dyes.merge(de.getKey(), de.getValue(), Integer::sum);
            }
            for (Integer pid : req.requiredPatternItems()) {
                patternItems.merge(pid, 1, Integer::sum);
            }
        }
        List<Component> lines = new ArrayList<>();
        if (total == 0) {
            lines.add(tr("gui.loomstudio.materials_empty"));
            return lines;
        }
        StringBuilder b = new StringBuilder();
        for (var be : banners.entrySet()) {
            if (b.length() > 0) {
                b.append(' ');
            }
            b.append(this.colorName(DyeColor.byId(be.getKey().getId()))).append('x').append(be.getValue());
        }
        lines.add(Component.literal(trs("gui.loomstudio.materials_banner_label") + b));
        StringBuilder dy = new StringBuilder();
        for (var de : dyes.entrySet()) {
            if (dy.length() > 0) {
                dy.append(' ');
            }
            dy.append(this.colorName(DyeColor.byId(de.getKey().getId()))).append('x').append(de.getValue());
        }
        lines.add(Component.literal(trs("gui.loomstudio.materials_dye_label")
            + (dy.length() == 0 ? trs("gui.loomstudio.materials_none") : dy.toString())));
        StringBuilder pa = new StringBuilder();
        for (var it : patternItems.entrySet()) {
            if (pa.length() > 0) {
                pa.append(' ');
            }
            pa.append(this.patternNameById(it.getKey())).append('x').append(it.getValue());
        }
        lines.add(Component.literal(trs("gui.loomstudio.materials_pattern_label")
            + (pa.length() == 0 ? trs("gui.loomstudio.materials_none") : pa.toString())));
        return lines;
    }

    // ------------------------------------------------------------------
    // 收藏库排序 / 滚动条
    // ------------------------------------------------------------------

    private String sortModeName() {
        return switch (this.librarySortMode) {
            case 1 -> trs("gui.loomstudio.sort_time_asc");
            case 2 -> trs("gui.loomstudio.sort_name_asc");
            case 3 -> trs("gui.loomstudio.sort_name_desc");
            default -> trs("gui.loomstudio.sort_time_desc");
        };
    }

    private void cycleLibrarySort() {
        this.librarySortMode = (this.librarySortMode + 1) % 4;
        this.sortLibrary();
    }

    /** 按当前排序模式重排收藏库并保存；尽量保持当前选中项。 */
    private void sortLibrary() {
        String selectedId = null;
        if (this.selectedLibraryIndex >= 0 && this.selectedLibraryIndex < this.library.entries().size()) {
            selectedId = this.library.entries().get(this.selectedLibraryIndex).id();
        }
        Comparator<BannerLibrary.Entry> byTime = Comparator.comparingLong(BannerLibrary.Entry::createdAt);
        Comparator<BannerLibrary.Entry> byName = Comparator.comparing(e -> e.name().toLowerCase(java.util.Locale.ROOT));
        Comparator<BannerLibrary.Entry> cmp = switch (this.librarySortMode) {
            case 1 -> byTime;
            case 2 -> byName;
            case 3 -> byName.reversed();
            default -> byTime.reversed();
        };
        this.library.sortEntries(cmp);
        try {
            this.library.save();
        } catch (Exception ignored) {
        }
        if (selectedId != null) {
            BannerLibrary.Entry found = this.library.find(selectedId);
            this.selectedLibraryIndex = found == null ? -1 : this.library.entries().indexOf(found);
        }
        this.libraryScroll = Math.max(0, Math.min(this.libraryScroll, this.libraryMaxScroll()));
    }

    private int libraryScrollbarTrackX() {
        return this.leftPos + LIB_LIST_RIGHT + 1;
    }

    private int libraryScrollbarTrackH() {
        return this.libraryMaxRows() * LIB_ROW_H - 1;
    }

    /** 把滚动条拖到鼠标位置对应的滚动量。 */
    private void scrollLibraryFromMouse(double mouseY) {
        int maxScroll = this.libraryMaxScroll();
        if (maxScroll <= 0) {
            this.libraryScroll = 0;
            return;
        }
        int trackY = this.topPos + LIB_LIST_Y;
        int trackH = this.libraryScrollbarTrackH();
        int rows = this.libraryMaxRows();
        int thumbH = Math.max(10, (int) ((long) rows * trackH / Math.max(1, this.library.entries().size())));
        int span = Math.max(1, trackH - thumbH);
        double t = (mouseY - trackY - thumbH / 2.0) / span;
        t = Math.max(0.0, Math.min(1.0, t));
        this.libraryScroll = (int) Math.round(t * maxScroll);
    }

    private boolean hitLibraryScrollbar(double mouseX, double mouseY) {
        int x = this.libraryScrollbarTrackX();
        int y = this.topPos + LIB_LIST_Y;
        return mouseX >= x - 1 && mouseX < this.leftPos + PANEL_RIGHT
            && mouseY >= y && mouseY < y + this.libraryScrollbarTrackH();
    }

    /** 工程网格基础单元（整格适配、最小可读）；实际显示尺寸还要乘缩放系数。 */
    private record ProjectLayout(int cellW, int cellH) {}

    private ProjectLayout projectLayout(BannerProject p) {
        int cols = Math.max(1, p.cols());
        int rows = Math.max(1, p.rows());
        int fitW = Math.max(3, PROJECT_AVAIL_W / cols);
        int fitH = Math.max(3, PROJECT_AVAIL_H / (2 * rows));
        int cellW = Math.max(PROJECT_MIN_CELL_W, Math.min(fitW, fitH));
        return new ProjectLayout(cellW, cellW * 2);
    }

    /** 当前缩放下的实际格宽（projectZoom = 1 时为整格适配）。 */
    private int projectRenderCellW(BannerProject p) {
        return Math.max(2, Math.round(this.projectLayout(p).cellW() * this.projectZoom));
    }

    private int projectViewX(int xo) {
        return xo + PANEL_X + 2;
    }

    private int projectViewY(int yo) {
        return yo + PANEL_Y + 4;
    }

    private boolean projectViewContains(double mouseX, double mouseY) {
        if (this.currentProject == null) {
            return false;
        }
        int viewX = this.projectViewX(this.leftPos);
        int viewY = this.projectViewY(this.topPos);
        return mouseX >= viewX && mouseX < viewX + PROJECT_AVAIL_W
            && mouseY >= viewY && mouseY < viewY + PROJECT_AVAIL_H;
    }

    /** 工程网格行距：标准=每面旗独占 2 格；重叠=行距 1 格（上下行旗面重叠半格）。 */
    private int projectRowStep(int cellW) {
        return this.projectCompactRows ? cellW : cellW * 2;
    }

    /** 工程网格总高度（考虑重叠显示模式）。 */
    private int projectGridHeight(BannerProject p, int cellW) {
        if (p.rows() <= 0) {
            return 0;
        }
        return (p.rows() - 1) * this.projectRowStep(cellW) + cellW * 2;
    }

    /** 平移量按缩放后尺寸夹紧；网格比可视区小时保持 0（默认左上角对齐）。 */
    private void clampProjectScroll() {
        if (this.currentProject == null) {
            this.projectScrollX = 0;
            this.projectScrollY = 0;
            return;
        }
        int cellW = this.projectRenderCellW(this.currentProject);
        int maxX = Math.max(0, this.currentProject.cols() * cellW - PROJECT_AVAIL_W);
        int maxY = Math.max(0, this.projectGridHeight(this.currentProject, cellW) - PROJECT_AVAIL_H);
        this.projectScrollX = Math.max(0, Math.min(maxX, this.projectScrollX));
        this.projectScrollY = Math.max(0, Math.min(maxY, this.projectScrollY));
    }

    /** 缩放时保持鼠标下方的网格点不动（像看图一样）。 */
    private void zoomProjectAround(double mouseX, double mouseY, float targetZoom) {
        if (this.currentProject == null) {
            return;
        }
        float clamped = Math.max(0.5F, Math.min(5.0F, targetZoom));
        if (Math.abs(clamped - this.projectZoom) < 0.001F) {
            return;
        }
        int viewX = this.projectViewX(this.leftPos);
        int viewY = this.projectViewY(this.topPos);
        int oldCellW = Math.max(1, this.projectRenderCellW(this.currentProject));
        double gx = (mouseX - viewX + this.projectScrollX) / oldCellW;
        double gy = (mouseY - viewY + this.projectScrollY) / (oldCellW * 2.0);
        this.projectZoom = clamped;
        int newCellW = this.projectRenderCellW(this.currentProject);
        this.projectScrollX = (int) Math.round(gx * newCellW - (mouseX - viewX));
        this.projectScrollY = (int) Math.round(gy * newCellW * 2 - (mouseY - viewY));
        this.clampProjectScroll();
    }

    /** 鼠标位置对应的工程格子（考虑缩放、平移与重叠显示模式）；不在网格可视区内返回 null。 */
    private BannerProject.Cell projectCellAt(double mouseX, double mouseY) {
        if (this.currentProject == null) {
            return null;
        }
        int viewX = this.projectViewX(this.leftPos);
        int viewY = this.projectViewY(this.topPos);
        if (mouseX < viewX || mouseX >= viewX + PROJECT_AVAIL_W
            || mouseY < viewY || mouseY >= viewY + PROJECT_AVAIL_H) {
            return null;
        }
        int cellW = this.projectRenderCellW(this.currentProject);
        int cellH = cellW * 2;
        int col = (int) ((mouseX - viewX + this.projectScrollX) / cellW);
        if (col < 0 || col >= this.currentProject.cols()) {
            return null;
        }
        int rowStep = this.projectRowStep(cellW);
        int originY = viewY - this.projectScrollY;
        int hitRow = -1;
        // 重叠模式下多行会覆盖同一像素，取最后绘制（更靠上）的那行
        for (int r = 0; r < this.currentProject.rows(); r++) {
            int y = originY + (this.currentProject.rows() - 1 - r) * rowStep;
            if (mouseY >= y && mouseY < y + cellH) {
                hitRow = r;
            }
        }
        if (hitRow < 0) {
            return null;
        }
        return new BannerProject.Cell(hitRow, col);
    }

    private void drawProjectPanel(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int pw = PANEL_RIGHT - PANEL_X;
        int ph = PANEL_BOTTOM - PANEL_Y;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        if (this.currentProject == null) {
            graphics.text(this.font, tr("gui.loomstudio.project_empty"),
                px + 10, py + 4, 0xFF6E6E6E, false);
            this.drawCloseButton(graphics, xo + PANEL_RIGHT - CLOSE_BTN - 4, yo + PANEL_Y + 4,
                mouseX, mouseY, trs("gui.loomstudio.tooltip_back_loom"));
            return;
        }
        BannerProject p = this.currentProject;
        this.clampProjectScroll();
        int cellW = this.projectRenderCellW(p);
        int cellH = cellW * 2;
        int rowStep = this.projectRowStep(cellW);
        int viewX = this.projectViewX(xo);
        int viewY = this.projectViewY(yo);
        int gridW = p.cols() * cellW;
        int gridH = this.projectGridHeight(p, cellW);
        int originX = viewX - this.projectScrollX;
        int originY = viewY - this.projectScrollY;

        graphics.enableScissor(viewX, viewY, viewX + PROJECT_AVAIL_W, viewY + PROJECT_AVAIL_H);
        for (int r = 0; r < p.rows(); r++) {
            for (int c = 0; c < p.cols(); c++) {
                BannerDesign d = p.designAt(r, c);
                if (d == null) {
                    continue;
                }
                BannerProject.Cell cell = new BannerProject.Cell(r, c);
                boolean done = this.completedCells.contains(cell);
                boolean selected = this.selectedCells.contains(cell);
                int x = originX + c * cellW;
                int y = originY + (p.rows() - 1 - r) * rowStep;
                graphics.fill(x, y, x + cellW - 1, y + cellH - 1,
                    done ? 0xFF2A4A2A : (selected ? 0xFF3A4A3A : 0xFF202020));
                this.drawBannerDesignPreview(graphics, x, y, cellW, cellH, d, null);
                if (done) {
                    // 已完成：绿色半透明覆盖 + 边框，和未完成形成明显区别
                    graphics.fill(x, y, x + cellW - 1, y + cellH - 1, 0x332E8B2E);
                    graphics.fill(x, y, x + cellW - 1, y + 1, 0xFF5FBF5F);
                    graphics.fill(x, y + cellH - 2, x + cellW - 1, y + cellH - 1, 0xFF5FBF5F);
                    graphics.fill(x, y, x + 1, y + cellH - 1, 0xFF5FBF5F);
                    graphics.fill(x + cellW - 2, y, x + cellW - 1, y + cellH - 1, 0xFF5FBF5F);
                }
                if (selected) {
                    graphics.fill(x, y, x + cellW, y + 1, 0xFFFFE066);
                    graphics.fill(x, y + cellH - 1, x + cellW, y + cellH, 0xFFFFE066);
                    graphics.fill(x, y, x + 1, y + cellH, 0xFFFFE066);
                    graphics.fill(x + cellW - 1, y, x + cellW, y + cellH, 0xFFFFE066);
                }
            }
        }
        graphics.disableScissor();

        // 网格超出可视区时，在网格边缘画滚动提示条
        if (gridW > PROJECT_AVAIL_W) {
            int barY = viewY + PROJECT_AVAIL_H - 2;
            graphics.fill(viewX, barY, viewX + PROJECT_AVAIL_W, barY + 2, 0xFF3A3A3A);
            int thumbW = Math.max(12, PROJECT_AVAIL_W * PROJECT_AVAIL_W / gridW);
            int thumbX = viewX + this.projectScrollX * (PROJECT_AVAIL_W - thumbW) / Math.max(1, gridW - PROJECT_AVAIL_W);
            graphics.fill(thumbX, barY, thumbX + thumbW, barY + 2, 0xFFBFBFBF);
        }
        if (gridH > PROJECT_AVAIL_H) {
            int barX = viewX + PROJECT_AVAIL_W - 2;
            graphics.fill(barX, viewY, barX + 2, viewY + PROJECT_AVAIL_H, 0xFF3A3A3A);
            int thumbH = Math.max(12, PROJECT_AVAIL_H * PROJECT_AVAIL_H / gridH);
            int thumbY = viewY + this.projectScrollY * (PROJECT_AVAIL_H - thumbH) / Math.max(1, gridH - PROJECT_AVAIL_H);
            graphics.fill(barX, thumbY, barX + 2, thumbY + thumbH, 0xFFBFBFBF);
        }

        int total = 0;
        for (int r = 0; r < p.rows(); r++) {
            for (int c = 0; c < p.cols(); c++) {
                if (p.designAt(r, c) != null) {
                    total++;
                }
            }
        }
        int sel = this.selectionExplicit ? this.selectedCells.size() : total;
        String status = trs("gui.loomstudio.project_status", sel, total);
        if (this.projectHasSavedProgress() && this.config.projectProgress != null) {
            LoomStudioConfig.ProjectProgress progress = this.config.projectProgress;
            int done = Math.max(0, progress.total - progress.remaining.size());
            status = trs("gui.loomstudio.project_progress_prefix", done, progress.total) + status;
        }
        String zoomLabel = trs("gui.loomstudio.project_zoom_label", Math.round(this.projectZoom * 100));
        int zoomW = this.font.width(zoomLabel);
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(status, pw - zoomW - 16)),
            xo + PANEL_X + 2, yo + PANEL_BOTTOM - 10, TEXT_COLOR, false);
        graphics.text(this.font, Component.literal(zoomLabel), xo + PANEL_RIGHT - zoomW - 6,
            yo + PANEL_BOTTOM - 10, 0xFF6E6E6E, false);

        // 悬停提示只在下方状态文字框上显示，避免鼠标扫过网格时提示乱飞
        int hintX = xo + PANEL_X + 2;
        int hintY = yo + PANEL_BOTTOM - 10;
        int hintW = PANEL_RIGHT - PANEL_X - 4;
        if (!this.projectDragging && !this.projectMoreOpen
            && mouseX >= hintX && mouseX < hintX + hintW
            && mouseY >= hintY - 2 && mouseY < hintY + 10) {
            this.setHoverTooltip(graphics, tr("gui.loomstudio.tooltip_project_grid"), mouseX, mouseY);
        }
        // 小红叉最后画，保证在放大后的旗帜预览之上
        this.drawCloseButton(graphics, xo + PANEL_RIGHT - CLOSE_BTN - 4, yo + PANEL_Y + 4,
            mouseX, mouseY, trs("gui.loomstudio.tooltip_back_loom"));
    }

    // ------------------------------------------------------------------
    // 通用消息提示框（缺料等提示，风格与主界面一致）
    // ------------------------------------------------------------------

    /** 弹出一个提示框；用户点确定/关闭或按 ESC 后消失。 */
    private void showMessage(String title, String text) {
        this.messageOpen = true;
        this.messageTitle = title == null ? "" : title;
        this.messageText = text == null ? "" : text;
    }

    private void drawMessageOverlay(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int px = xo + 30;
        int py = yo + 40;
        int pw = 200;
        int ph = 70;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        this.drawCloseButton(graphics, px + pw - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.close"));
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(this.messageTitle, pw - 20)),
            px + 8, py + 6, 0xFFB00020, false);
        int maxW = pw - 16;
        String rest = this.messageText;
        int y = py + 22;
        for (int line = 0; line < 2 && !rest.isEmpty(); line++) {
            String cut = this.font.plainSubstrByWidth(rest, maxW);
            if (cut.isEmpty()) {
                break;
            }
            graphics.text(this.font, Component.literal(cut), px + 8, y, TEXT_COLOR, false);
            rest = rest.substring(cut.length());
            y += 11;
        }
        this.drawButton(graphics, px + 78, py + 44, 44, trs("gui.loomstudio.confirm"), mouseX, mouseY);
    }

    private boolean clickMessage(double mx, double my) {
        int px = this.leftPos + 30;
        int py = this.topPos + 40;
        if (this.hitCloseButton(px + 200 - CLOSE_BTN - 4, py + 4, mx, my)
            || (this.inButton(mx, my, px + 78, py + 44, 44))) {
            this.messageOpen = false;
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 工程模式：预览层列右键菜单（上移 / 下移 / 删除）与撤回/重做/重置按钮
    // ------------------------------------------------------------------

    private static final int LAYER_MENU_W = 76;
    private static final int LAYER_MENU_ROW = 16;

    private List<String> layerMenuItems() {
        return List.of(
            trs("gui.loomstudio.layer_menu_up"),
            trs("gui.loomstudio.layer_menu_down"),
            trs("gui.loomstudio.layer_menu_delete")
        );
    }

    private int layerMenuX() {
        return Math.min(Math.max(this.layerMenuX, this.leftPos + 4), this.leftPos + IMAGE_W - LAYER_MENU_W - 4);
    }

    private int layerMenuY() {
        int h = this.layerMenuItems().size() * LAYER_MENU_ROW + 4;
        return Math.min(Math.max(this.layerMenuY, this.topPos + 4), this.topPos + IMAGE_H - h - 4);
    }

    private boolean rightClickLayerColumn(double mx, double my) {
        if (this.mode != Mode.PROJECT || this.currentProject == null) {
            return false;
        }
        BannerProject.Cell cell = this.targetCellForLayerEdit();
        if (cell == null) {
            this.showToast(false, trs("gui.loomstudio.layer_delete_failed"), trs("gui.loomstudio.layer_cannot_edit"));
            return false;
        }
        BannerDesign d = this.currentProject.designAt(cell.row(), cell.col());
        if (d == null) {
            return false;
        }
        int cx = this.leftPos + LAYER_COL_X;
        int cy = this.topPos + LAYER_COL_Y;
        if (mx < cx || mx >= cx + LAYER_COL_W) {
            return false;
        }
        int row = (int) ((my - cy) / LAYER_COL_H);
        if (row < 0 || row >= Math.min(d.layers().size(), LAYER_COL_MAX)) {
            return false;
        }
        this.layerMenuOpen = true;
        this.layerMenuIndex = row;
        this.layerMenuX = (int) mx;
        this.layerMenuY = (int) my;
        return true;
    }

    private void drawLayerMenu(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        List<String> items = this.layerMenuItems();
        int x = this.layerMenuX();
        int y = this.layerMenuY();
        int h = items.size() * LAYER_MENU_ROW + 4;
        graphics.fill(x + 2, y + 2, x + LAYER_MENU_W + 2, y + h + 2, 0x55000000);
        graphics.fill(x, y, x + LAYER_MENU_W, y + h, 0xFFE8E8E8);
        this.drawRaisedFrame(graphics, x, y, LAYER_MENU_W, h);
        for (int i = 0; i < items.size(); i++) {
            int iy = y + 2 + i * LAYER_MENU_ROW;
            boolean hov = mouseX >= x && mouseX < x + LAYER_MENU_W && mouseY >= iy && mouseY < iy + LAYER_MENU_ROW - 1;
            if (hov) {
                graphics.fill(x + 1, iy, x + LAYER_MENU_W - 1, iy + LAYER_MENU_ROW - 1, 0xFFCFCFCF);
            }
            graphics.text(this.font, Component.literal(items.get(i)), x + 6, iy + 4, TEXT_COLOR, false);
            if (hov) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }
        }
    }

    private boolean clickLayerMenu(double mx, double my) {
        List<String> items = this.layerMenuItems();
        int x = this.layerMenuX();
        int y = this.layerMenuY();
        int h = items.size() * LAYER_MENU_ROW + 4;
        int index = this.layerMenuIndex;
        this.layerMenuOpen = false;
        if (mx >= x && mx < x + LAYER_MENU_W && my >= y && my < y + h) {
            int hit = (int) ((my - y - 2) / LAYER_MENU_ROW);
            if (hit == 0) {
                this.moveLayer(index, 1);
            } else if (hit == 1) {
                this.moveLayer(index, -1);
            } else if (hit == 2) {
                this.deleteLayerFromPreview(index);
            }
        }
        return true;
    }

    /** 删除当前预览旗帜的第 index 层（层列右键用）。 */
    private void deleteLayerFromPreview(int index) {
        BannerProject.Cell cell = this.targetCellForLayerEdit();
        if (cell == null || this.currentProject == null) {
            return;
        }
        BannerDesign d = this.currentProject.designAt(cell.row(), cell.col());
        if (d == null || index < 0 || index >= d.layers().size()) {
            return;
        }
        this.pushLayerHistory(d);
        List<PatternLayer> layers = new ArrayList<>(d.layers());
        PatternLayer removed = layers.remove(index);
        this.applyCellDesign(cell, new BannerDesign(d.baseColor(), layers));
        this.showToast(true, trs("gui.loomstudio.layer_deleted"),
            this.colorName(DyeColor.byId(removed.colorId())) + " " + this.patternNameById(removed.patternId()));
    }

    /** 层列下方的小按钮：撤回 / 重做 / 重置。 */
    private void drawLayerHistoryButtons(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int by = yo + PREVIEW_Y + PREVIEW_H + 2;
        int[] xs = {xo + 192, xo + 212, xo + 232};
        String[] labels = {"<", ">", "R"};
        String[] tips = {trs("gui.loomstudio.tooltip_undo"), trs("gui.loomstudio.tooltip_redo"),
            trs("gui.loomstudio.tooltip_reset_layers")};
        for (int i = 0; i < 3; i++) {
            int bx = xs[i];
            boolean hovered = mouseX >= bx && mouseX < bx + 18 && mouseY >= by && mouseY < by + 12;
            graphics.fill(bx, by, bx + 18, by + 12, hovered ? 0xFFF2F2F2 : PANEL_BG);
            this.drawRaisedFrame(graphics, bx, by, 18, 12);
            graphics.pose().pushMatrix();
            graphics.pose().translate(bx + 5, by + 2);
            graphics.pose().scale(0.75F, 0.75F);
            graphics.text(this.font, Component.literal(labels[i]), 0, 0, TEXT_COLOR, false);
            graphics.pose().popMatrix();
            if (hovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
                this.setHoverTooltip(graphics, Component.literal(tips[i]), mouseX, mouseY);
            }
        }
    }

    private boolean clickLayerHistoryButtons(double mx, double my) {
        int by = this.topPos + PREVIEW_Y + PREVIEW_H + 2;
        if (my < by || my >= by + 12) {
            return false;
        }
        int[] xs = {this.leftPos + 192, this.leftPos + 212, this.leftPos + 232};
        for (int i = 0; i < 3; i++) {
            if (mx >= xs[i] && mx < xs[i] + 18) {
                if (i == 0) {
                    this.undoLayerEdit();
                } else if (i == 1) {
                    this.redoLayerEdit();
                } else {
                    this.resetLayerEdit();
                }
                return true;
            }
        }
        return false;
    }

    /** 工程模式：在右栏预览下方画撤回/重做/重置按钮。 */
    private void drawLayerHistoryButtonsIfProject(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        if (this.mode == Mode.PROJECT) {
            this.drawLayerHistoryButtons(graphics, xo, yo, mouseX, mouseY);
        }
    }

    // ------------------------------------------------------------------
    // 工程模式：更多折叠菜单 / 保存工程 / 删除图层
    // ------------------------------------------------------------------

    private static final int MORE_W = 96;
    private static final int MORE_ITEM_H = 10;

    /** 工程模式「更多」→「详情」：查看当前工程需要的底色旗/染料/图案物品数量。 */
    private void openProjectDetails() {
        if (this.currentProject == null) {
            return;
        }
        this.materialsEntry = BannerLibrary.transientProject(this.currentProject.name(), this.currentProject);
        this.detailsScroll = 0;
        this.detailsScrollbarDragging = false;
    }

    private List<String> projectMoreItems() {
        return List.of(
            trs("gui.loomstudio.ctx_details"),
            trs("gui.loomstudio.color_replace"),
            trs("gui.loomstudio.delete_layer"),
            trs(this.projectCompactRows ? "gui.loomstudio.display_compact" : "gui.loomstudio.display_standard"),
            trs("gui.loomstudio.project_return_prefix", this.returnModeLabel(this.config.returnMode)),
            trs("gui.loomstudio.project_craft_order_prefix", this.settingsCraftOrderName(this.config.craftOrder)),
            PlacementAssistHud.isActive() ? trs("gui.loomstudio.assist_hud_on")
                : trs("gui.loomstudio.assist_hud_off")
        );
    }

    private String settingsCraftOrderName(LoomStudioConfig.CraftOrder order) {
        return order == LoomStudioConfig.CraftOrder.COLUMN
            ? trs("gui.loomstudio.craft_order_column")
            : trs("gui.loomstudio.craft_order_row");
    }

    /** 切换工程网格显示模式：常规（每行占 2 格）/ 叠加（行距 1 格，上下行重叠半格）；同步写回设置默认值。 */
    private void toggleProjectDisplayMode() {
        this.projectCompactRows = !this.projectCompactRows;
        // 与设置页「默认显示」联动：外面切换后设置里也要同步
        this.config.defaultCompactRows = this.projectCompactRows;
        this.settingsDefaultCompactRows = this.projectCompactRows;
        this.config.save();
        this.clampProjectScroll();
        this.setStatus(trs(this.projectCompactRows
            ? "gui.loomstudio.display_compact_toast" : "gui.loomstudio.display_standard_toast"));
    }

    private void toggleProjectReturnMode() {
        this.config.returnMode = switch (this.config.returnMode) {
            case STACK -> LoomStudioConfig.ReturnMode.ORDER;
            case ORDER -> LoomStudioConfig.ReturnMode.FORCED_ORDER;
            case FORCED_ORDER -> LoomStudioConfig.ReturnMode.STACK;
        };
        this.settingsReturnMode = this.config.returnMode;
        this.config.save();
        this.setStatus(trs("gui.loomstudio.project_return_changed",
            this.returnModeLabel(this.config.returnMode)));
    }

    private void toggleProjectCraftOrder() {
        this.config.craftOrder = this.config.craftOrder == LoomStudioConfig.CraftOrder.ROW
            ? LoomStudioConfig.CraftOrder.COLUMN
            : LoomStudioConfig.CraftOrder.ROW;
        this.settingsCraftOrder = this.config.craftOrder;
        this.config.save();
        this.setStatus(trs("gui.loomstudio.project_craft_order_changed",
            this.settingsCraftOrderName(this.config.craftOrder)));
    }

    /** 更多菜单：开关轻量摆放辅助 HUD。 */
    private void togglePlacementAssist() {
        if (PlacementAssistHud.isActive()) {
            PlacementAssistHud.disable();
            this.setStatus(trs("gui.loomstudio.assist_hud_disabled"));
            return;
        }
        this.enablePlacementAssistAtTarget();
    }

    /** 按当前选中/制作目标开启或刷新摆放辅助。 */
    private void enablePlacementAssistAtTarget() {
        if (this.currentProject == null) {
            return;
        }
        List<BannerProject.Cell> cells = new ArrayList<>();
        for (BannerProject.Cell cell : this.buildProjectCraftOrder(this.currentProject)) {
            if (this.currentProject.designAt(cell.row(), cell.col()) != null) {
                cells.add(cell);
            }
        }
        if (cells.isEmpty()) {
            PlacementAssistHud.disable();
            this.showToast(false, trs("gui.loomstudio.assist_hud_failed"),
                trs("gui.loomstudio.project_empty"));
            return;
        }
        List<PlacementAssistHud.Target> targets = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            BannerProject.Cell cell = cells.get(i);
            int displayRow = this.currentProject.rows() - cell.row();
            int displayCol = cell.col() + 1;
            targets.add(new PlacementAssistHud.Target(
                this.currentProject.designAt(cell.row(), cell.col()), i + 1, cells.size(),
                displayRow, this.currentProject.rows(), displayCol, this.currentProject.cols()));
        }
        int start = 0;
        if (this.projectCraftActive || this.projectCraftPaused) {
            if (!this.projectCraftRemaining.isEmpty()) {
                int remainingIndex = cells.indexOf(this.projectCraftRemaining.get(0));
                if (remainingIndex >= 0) {
                    start = remainingIndex;
                }
            }
        }
        PlacementAssistHud.Target currentTarget = targets.get(start);
        PlacementAssistHud.enable(this.minecraft, this.currentProject.name(), targets, start,
            this.config.craftOrder == LoomStudioConfig.CraftOrder.COLUMN);
        this.setStatus(trs("gui.loomstudio.assist_hud_enabled",
            currentTarget.index(), currentTarget.total(), currentTarget.row(), currentTarget.rows(),
            currentTarget.col(), currentTarget.cols()));
    }
    private int projectMoreX(int xo) {
        return xo + 88;
    }

    private int projectMoreY(int yo) {
        return yo + BUTTON_Y - 6 - this.projectMoreItems().size() * MORE_ITEM_H;
    }

    private void drawProjectMoreMenu(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        List<String> items = this.projectMoreItems();
        String[] tips = {
            trs("gui.loomstudio.tooltip_more_details"),
            trs("gui.loomstudio.tooltip_color_replace"),
            trs("gui.loomstudio.tooltip_more_delete_layer"),
            trs("gui.loomstudio.tooltip_more_display"),
            trs("gui.loomstudio.tooltip_return_mode"),
            trs("gui.loomstudio.tooltip_craft_order"),
            trs("gui.loomstudio.tooltip_assist_hud")
        };
        int x = this.projectMoreX(xo);
        int y = this.projectMoreY(yo);
        int h = items.size() * MORE_ITEM_H + 4;
        graphics.fill(x + 2, y + 2, x + MORE_W + 2, y + h + 2, 0x55000000);
        graphics.fill(x, y, x + MORE_W, y + h, 0xFFE4E4E4);
        this.drawRaisedFrame(graphics, x, y, MORE_W, h);
        this.allowMenuTooltip = true;
        for (int i = 0; i < items.size(); i++) {
            int iy = y + 2 + i * MORE_ITEM_H;
            boolean hov = mouseX >= x && mouseX < x + MORE_W && mouseY >= iy && mouseY < iy + MORE_ITEM_H - 1;
            if (hov) {
                graphics.fill(x + 1, iy, x + MORE_W - 1, iy + MORE_ITEM_H - 1, 0xFFCFCFCF);
            }
            graphics.text(this.font, Component.literal(items.get(i)), x + 6, iy + 1, TEXT_COLOR, false);
            if (hov) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
                if (i < tips.length) {
                    this.setHoverTooltip(graphics, Component.literal(tips[i]), mouseX, mouseY);
                }
            }
        }
        this.allowMenuTooltip = false;
    }

    /** 返回 true 表示点击已被菜单消费。 */
    private boolean clickProjectMoreMenu(double mouseX, double mouseY) {
        List<String> items = this.projectMoreItems();
        int x = this.projectMoreX(this.leftPos);
        int y = this.projectMoreY(this.topPos);
        int h = items.size() * MORE_ITEM_H + 4;
        if (mouseX >= x && mouseX < x + MORE_W && mouseY >= y && mouseY < y + h) {
            int hit = (int) ((mouseY - y - 2) / MORE_ITEM_H);
            this.projectMoreOpen = false;
            if (hit >= 0 && hit < items.size()) {
                switch (hit) {
                    case 0 -> this.openProjectDetails();
                    case 1 -> this.runAction(Action.COLOR_REPLACE);
                    case 2 -> this.openLayerDelete();
                    case 3 -> this.toggleProjectDisplayMode();
                    case 4 -> this.toggleProjectReturnMode();
                    case 5 -> this.toggleProjectCraftOrder();
                    case 6 -> this.togglePlacementAssist();
                    default -> { }
                }
            }
            return true;
        }
        this.projectMoreOpen = false;
        return false;
    }

    /** 把当前工程保存进收藏库（工程条目）。 */
    private void saveProjectToLibrary() {
        if (this.currentProject == null) {
            return;
        }
        String savedName = this.uniqueLibraryName(this.currentProject.name());
        BannerProject project = this.currentProject;
        if (!savedName.equals(project.name())) {
            project = new BannerProject(savedName, project.rows(), project.cols(), project.designs());
            this.currentProject = project;
        }
        this.library.addProject(savedName, project);
        try {
            this.library.save();
            this.showToast(true, trs("gui.loomstudio.saved"), trs("gui.loomstudio.project_saved", savedName));
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.save_failed"), e.getMessage());
        }
    }

    private BannerProject.Cell targetCellForLayerEdit() {
        if (this.currentProject == null) {
            return null;
        }
        if (this.lastSelectedCell != null && this.selectedCells.contains(this.lastSelectedCell)) {
            return this.lastSelectedCell;
        }
        if (this.selectionExplicit && this.selectedCells.size() == 1) {
            return this.selectedCells.iterator().next();
        }
        if (this.currentProject.cellCount() == 1) {
            return this.currentProject.designs().keySet().iterator().next();
        }
        return null;
    }

    private void openLayerDelete() {
        BannerProject.Cell cell = this.targetCellForLayerEdit();
        if (cell == null) {
            this.showToast(false, trs("gui.loomstudio.layer_delete_failed"),
                trs("gui.loomstudio.layer_delete_need_selection"));
            return;
        }
        this.layerEditCell = cell;
        this.layerDeleteOpen = true;
        this.layerDeleteScroll = 0;
        this.layerDeleteHover = -1;
    }

    /** 记录一次图层编辑前的状态（用于撤回）。 */
    private void pushLayerHistory(BannerDesign before) {
        if (before == null) {
            return;
        }
        this.layerUndo.push(before);
        while (this.layerUndo.size() > 64) {
            this.layerUndo.removeLast();
        }
        this.layerRedo.clear();
    }

    /** 把某个格子的设计替换成新设计（保留工程其余格子）。 */
    private void applyCellDesign(BannerProject.Cell cell, BannerDesign design) {
        if (this.currentProject == null || cell == null || design == null) {
            return;
        }
        Map<BannerProject.Cell, BannerDesign> map = new java.util.LinkedHashMap<>(this.currentProject.designs());
        map.put(cell, design);
        this.currentProject = new BannerProject(this.currentProject.name(),
            this.currentProject.rows(), this.currentProject.cols(), map);
    }

    private BannerDesign editableCellDesign() {
        BannerProject.Cell cell = this.targetCellForLayerEdit();
        if (cell == null || this.currentProject == null) {
            return null;
        }
        return this.currentProject.designAt(cell.row(), cell.col());
    }

    /** 撤回上一次图层编辑。 */
    private void undoLayerEdit() {
        BannerProject.Cell cell = this.targetCellForLayerEdit();
        BannerDesign current = this.editableCellDesign();
        if (cell == null || current == null) {
            this.showToast(false, trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.layer_cannot_edit"));
            return;
        }
        if (this.layerUndo.isEmpty()) {
            this.showToast(false, trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.undo_empty"));
            return;
        }
        this.layerRedo.push(current);
        this.applyCellDesign(cell, this.layerUndo.pop());
    }

    /** 重做被撤回的图层编辑。 */
    private void redoLayerEdit() {
        BannerProject.Cell cell = this.targetCellForLayerEdit();
        BannerDesign current = this.editableCellDesign();
        if (cell == null || current == null) {
            this.showToast(false, trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.layer_cannot_edit"));
            return;
        }
        if (this.layerRedo.isEmpty()) {
            this.showToast(false, trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.redo_empty"));
            return;
        }
        this.layerUndo.push(current);
        this.applyCellDesign(cell, this.layerRedo.pop());
    }

    /** 重置为载入工程时的图层。 */
    private void resetLayerEdit() {
        BannerProject.Cell cell = this.targetCellForLayerEdit();
        BannerDesign current = this.editableCellDesign();
        if (cell == null || current == null) {
            this.showToast(false, trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.layer_cannot_edit"));
            return;
        }
        BannerDesign baseline = this.projectBaseline == null ? null : this.projectBaseline.get(cell);
        this.pushLayerHistory(current);
        this.applyCellDesign(cell, baseline != null ? baseline : current);
        this.showToast(true, trs("gui.loomstudio.reset_done"), "");
    }

    /** 移动图层：delta=+1 向更上层，-1 向更底层。 */
    private void moveLayer(int index, int delta) {
        BannerProject.Cell cell = this.targetCellForLayerEdit();
        BannerDesign d = this.editableCellDesign();
        if (cell == null || d == null || index < 0 || index >= d.layers().size()) {
            return;
        }
        int to = index + delta;
        if (to < 0 || to >= d.layers().size()) {
            return;
        }
        this.pushLayerHistory(d);
        List<PatternLayer> layers = new ArrayList<>(d.layers());
        PatternLayer tmp = layers.get(index);
        layers.set(index, layers.get(to));
        layers.set(to, tmp);
        this.applyCellDesign(cell, new BannerDesign(d.baseColor(), layers));
        this.showToast(true, trs(delta > 0 ? "gui.loomstudio.layer_up_done" : "gui.loomstudio.layer_down_done"), "");
    }

    /** 删除指定图层：保留该旗帜其余层，删除第 index 层（界面保持打开）。 */
    private void deleteLayerAt(int index) {
        if (this.currentProject == null || this.layerEditCell == null) {
            return;
        }
        BannerDesign d = this.currentProject.designAt(this.layerEditCell.row(), this.layerEditCell.col());
        if (d == null || index < 0 || index >= d.layers().size()) {
            return;
        }
        this.pushLayerHistory(d);
        List<PatternLayer> layers = new ArrayList<>(d.layers());
        PatternLayer removed = layers.remove(index);
        this.applyCellDesign(this.layerEditCell, new BannerDesign(d.baseColor(), layers));
        this.layerDeleteHover = -1;
        this.layerDeleteScroll = Math.max(0, Math.min(this.layerDeleteMaxScroll(), this.layerDeleteScroll));
        this.showToast(true, trs("gui.loomstudio.layer_deleted"),
            this.colorName(DyeColor.byId(removed.colorId())) + " " + this.patternNameById(removed.patternId()));
    }

    private int layerDeleteMaxRows() {
        return 4;
    }

    private int layerDeleteMaxScroll() {
        BannerDesign d = this.editableCellDesign();
        int n = d == null ? 0 : d.layers().size();
        return Math.max(0, n - this.layerDeleteMaxRows());
    }

    private void drawLayerDeleteOverlay(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int px = xo + 6;
        int py = yo + 15;
        int pw = 181;
        int ph = 116;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        this.drawCloseButton(graphics, px + pw - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.cancel"));
        graphics.text(this.font, tr("gui.loomstudio.layer_delete_title"), px + 8, py + 6, TEXT_COLOR, false);
        if (this.currentProject == null || this.layerEditCell == null) {
            graphics.text(this.font, tr("gui.loomstudio.layer_delete_need_selection"), px + 8, py + 26, TEXT_COLOR, false);
            return;
        }
        BannerDesign d = this.currentProject.designAt(this.layerEditCell.row(), this.layerEditCell.col());
        if (d == null) {
            return;
        }
        graphics.text(this.font, tr("gui.loomstudio.layer_delete_cell",
            this.layerEditCell.row() + 1, this.layerEditCell.col() + 1, d.layerCount()),
            px + 8, py + 20, 0xFF6E6E6E, false);
        List<PatternLayer> layers = d.layers();
        int listX = px + 8;
        int listW = pw - 30;
        int listY = py + 34;
        int rows = this.layerDeleteMaxRows();
        this.layerDeleteScroll = Math.max(0, Math.min(this.layerDeleteMaxScroll(), this.layerDeleteScroll));
        this.layerDeleteHover = -1;
        for (int i = 0; i < rows; i++) {
            int idx = this.layerDeleteScroll + i;
            if (idx >= layers.size()) {
                break;
            }
            PatternLayer layer = layers.get(idx);
            int ry = listY + i * 15;
            boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + 14;
            if (hov) {
                this.layerDeleteHover = idx;
                graphics.fill(listX, ry, listX + listW, ry + 14, 0xFFEDEDED);
            }
            String pattern = this.patternNameById(layer.patternId());
            String label = trs("gui.loomstudio.layer_row", idx + 1,
                this.colorName(DyeColor.byId(layer.colorId())), pattern);
            graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(label, listW - 6)),
                listX + 3, ry + 3, hov ? 0xFFAA2222 : TEXT_COLOR, false);
            if (hov) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }
        }
        if (layers.isEmpty()) {
            graphics.text(this.font, tr("gui.loomstudio.layer_delete_empty"), listX, listY, 0xFF6E6E6E, false);
        }
        // 滚动条
        if (layers.size() > rows) {
            int trackX = px + pw - 10;
            int trackY = listY;
            int trackH = rows * 15 - 1;
            graphics.fill(trackX, trackY, trackX + 3, trackY + trackH, 0xFF555555);
            int thumbH = Math.max(10, (int) ((long) rows * trackH / layers.size()));
            int thumbY = trackY + (int) ((long) this.layerDeleteScroll * (trackH - thumbH)
                / Math.max(1, layers.size() - rows));
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFFBBBBBB);
        }
        this.drawButton(graphics, px + 64, py + 92, 52, trs("gui.loomstudio.back"), mouseX, mouseY);
    }

    private boolean clickLayerDelete(double mx, double my) {
        int px = this.leftPos + 6;
        int py = this.topPos + 15;
        if (this.hitCloseButton(px + 181 - CLOSE_BTN - 4, py + 4, mx, my)
            || this.inButton(mx, my, px + 64, py + 92, 52)) {
            this.layerDeleteOpen = false;
            this.layerEditCell = null;
            this.layerDeleteHover = -1;
            return true;
        }
        if (this.currentProject == null || this.layerEditCell == null) {
            return true;
        }
        BannerDesign d = this.currentProject.designAt(this.layerEditCell.row(), this.layerEditCell.col());
        if (d == null) {
            return true;
        }
        int listX = px + 8;
        int listW = 181 - 30;
        int listY = py + 34;
        if (mx >= listX && mx < listX + listW && my >= listY) {
            int row = (int) ((my - listY) / 15);
            if (row >= 0 && row < this.layerDeleteMaxRows()) {
                int idx = this.layerDeleteScroll + row;
                if (idx >= 0 && idx < d.layers().size()) {
                    this.deleteLayerAt(idx);
                }
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 覆盖层（重命名 / 导入预览 / 颜色替换）
    // ------------------------------------------------------------------

    private void drawRenameOverlay(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int px = xo + 40;
        int py = yo + 36;
        int pw = 180;
        int ph = 72;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        this.drawCloseButton(graphics, px + pw - CLOSE_BTN - 4, py + 4, mouseX, mouseY,
            trs("gui.loomstudio.tooltip_rename_cancel"));
        graphics.text(this.font, tr("gui.loomstudio.rename_title"), px + 8, py + 6, TEXT_COLOR, false);
        this.drawRecessedSlot(graphics, px + 8, py + 16, pw - 16, 16);
        // 输入框位置每帧同步；文字与光标由 EditBox 自己绘制
        this.renameBox.setX(px + 12);
        this.renameBox.setY(py + 20);
        this.renameBox.setWidth(pw - 24);
        this.drawButton(graphics, px + 40, py + 42, 44, trs("gui.loomstudio.confirm"),
            trs("gui.loomstudio.tooltip_rename_confirm"), mouseX, mouseY);
        this.drawButton(graphics, px + 92, py + 42, 44, trs("gui.loomstudio.cancel"),
            trs("gui.loomstudio.tooltip_rename_cancel"), mouseX, mouseY);
    }

    // ------------------------------------------------------------------
    // 旗帜字典（可搜索；数据源可替换，模块可整体移除）
    // ------------------------------------------------------------------

    private static final int DICT_ROWS = 3;

    /** 打开字典：每次打开都重新读取外部文件，方便用户直接替换 dictionary.txt 后生效。 */
    private void openDictionary() {
        this.importTypeOpen = false;
        this.dictionaryOpen = true;
        try {
            Path file = FabricLoader.getInstance().getConfigDir()
                .resolve("loomstudio").resolve("dictionary.txt");
            this.dictionary = BannerDictionary.load(file);
        } catch (Exception e) {
            this.dictionary = null;
            this.showMessage(trs("gui.loomstudio.dict_title"),
                trs("gui.loomstudio.dict_load_failed", String.valueOf(e.getMessage())));
        }
        this.dictSearchBox.setValue("");
        this.onDictionarySearch("");
        this.dictSelected = -1;
        this.dictScroll = 0;
        this.dictSearchBox.setVisible(true);
        this.setFocused(this.dictSearchBox);
    }

    private void closeDictionary() {
        this.dictionaryOpen = false;
        this.dictSearchBox.setVisible(false);
        if (this.getFocused() == this.dictSearchBox) {
            this.setFocused(null);
        }
    }

    private void onDictionarySearch(String value) {
        if (this.dictionary == null) {
            this.dictResults = new ArrayList<>();
        } else {
            this.dictResults = new ArrayList<>(this.dictionary.search(value));
        }
        this.dictSelected = this.dictResults.isEmpty() ? -1 : 0;
        this.dictScroll = 0;
    }

    private BannerDictionary.Entry selectedDictEntry() {
        if (this.dictSelected < 0 || this.dictSelected >= this.dictResults.size()) {
            return null;
        }
        return this.dictResults.get(this.dictSelected);
    }

    private void dictImportToLibrary() {
        BannerDictionary.Entry entry = this.selectedDictEntry();
        if (entry == null) {
            this.showToast(false, trs("gui.loomstudio.dict_import_failed"), trs("gui.loomstudio.dict_not_selected"));
            return;
        }
        String name = this.uniqueLibraryName(entry.key());
        this.library.addProject(name, entry.project());
        try {
            this.library.save();
            this.showToast(true, trs("gui.loomstudio.dict_imported", name), trs("gui.loomstudio.imported_count", 1));
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.dict_import_failed"), e.getMessage());
        }
    }

    private void dictLoadToProject() {
        BannerDictionary.Entry entry = this.selectedDictEntry();
        if (entry == null) {
            this.showToast(false, trs("gui.loomstudio.dict_import_failed"), trs("gui.loomstudio.dict_not_selected"));
            return;
        }
        this.currentProject = entry.project();
        this.completedCells.clear();
        this.selectedCells.clear();
        this.selectionExplicit = false;
        this.craftBaseOverride = null;
        this.projectScrollX = 0;
        this.projectScrollY = 0;
        this.projectZoom = 1.0F;
        this.projectMoreOpen = false;
        this.layerDeleteOpen = false;
        this.initProjectEditingState();
        // 字典条目按重叠显示载入，保持半格行布局
        this.projectCompactRows = true;
        this.clampProjectScroll();
        this.closeDictionary();
        this.mode = Mode.PROJECT;
        this.showToast(true, trs("gui.loomstudio.project_loaded"),
            trs("gui.loomstudio.project_loaded_detail", entry.project().name(), entry.project().cellCount()));
    }

    private void drawDictionaryOverlay(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int pw = SETTINGS_W;
        int ph = SETTINGS_H;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        this.drawCloseButton(graphics, px + pw - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.close"));
        String title = this.dictionary == null
            ? trs("gui.loomstudio.dict_title")
            : trs("gui.loomstudio.dict_title_count", this.dictionary.size());
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(title, pw - 24)),
            px + 8, py + 6, TEXT_COLOR, false);
        this.drawSectionDivider(graphics, px + 4, py + 17, pw - 8);

        // 搜索框
        this.drawRecessedSlot(graphics, px + 8, py + 22, pw - 16, 16);
        this.dictSearchBox.setX(px + 12);
        this.dictSearchBox.setY(py + 26);
        this.dictSearchBox.setWidth(pw - 24);

        // 结果列表：与收藏栏同款行样式（不使用内凹框，避免和搜索框看起来一样）
        int listX = px + 6;
        int listRight = px + pw - 12;
        if (this.dictionary == null) {
            graphics.text(this.font, tr("gui.loomstudio.dict_load_failed_short"), listX + 4, py + 50, 0xFFB00020, false);
        } else if (this.dictSearchBox.getValue().trim().isEmpty()) {
            graphics.text(this.font, tr("gui.loomstudio.dict_search_hint"), listX + 4, py + 50, 0xFF6E6E6E, false);
        } else if (this.dictResults.isEmpty()) {
            graphics.text(this.font, tr("gui.loomstudio.dict_not_found"), listX + 4, py + 50, 0xFFB00020, false);
        }
        for (int i = 0; i < DICT_ROWS && i < this.dictResults.size(); i++) {
            int idx = this.dictScroll + i;
            if (idx >= this.dictResults.size()) {
                break;
            }
            BannerDictionary.Entry entry = this.dictResults.get(idx);
            int ry = py + 46 + i * 14;
            boolean sel = idx == this.dictSelected;
            boolean hovered = mouseX >= listX && mouseX < listRight && mouseY >= ry && mouseY < ry + 13;
            int bg = sel ? 0xFFB8C8E8 : (hovered ? 0xFFEDEDED : 0xFFE2E2E2);
            graphics.fill(listX, ry, listRight, ry + 13, bg);
            String label = trs("gui.loomstudio.dict_row", entry.key(),
                entry.project().rows(), entry.project().cols());
            graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(label, listRight - listX - 8)),
                listX + 3, ry + 3, TEXT_COLOR, false);
            if (hovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
            }
        }
        if (this.dictResults.size() > DICT_ROWS) {
            int trackX = px + pw - 9;
            int trackY = py + 46;
            int trackH = DICT_ROWS * 14 - 1;
            graphics.fill(trackX, trackY, trackX + 3, trackY + trackH, 0xFF555555);
            int thumbH = Math.max(10, (int) ((long) DICT_ROWS * trackH / this.dictResults.size()));
            int thumbY = trackY + (int) ((long) this.dictScroll * (trackH - thumbH)
                / Math.max(1, this.dictResults.size() - DICT_ROWS));
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFFBBBBBB);
        }

        this.drawButton(graphics, px + 10, py + 92, 88, trs("gui.loomstudio.dict_import"),
            trs("gui.loomstudio.tooltip_dict_import"), mouseX, mouseY);
        this.drawButton(graphics, px + 104, py + 92, 64, trs("gui.loomstudio.dict_load_project"),
            trs("gui.loomstudio.tooltip_dict_load"), mouseX, mouseY);
    }

    private boolean clickDictionary(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int px = this.leftPos + PANEL_X;
        int py = this.topPos + PANEL_Y;
        if (this.hitCloseButton(px + SETTINGS_W - CLOSE_BTN - 4, py + 4, mx, my)) {
            this.closeDictionary();
            return true;
        }
        int boxX = px + 12;
        int boxY = py + 26;
        if (mx >= boxX && mx < boxX + SETTINGS_W - 24 && my >= boxY && my < boxY + 12) {
            return this.dictSearchBox.mouseClicked(event, doubleClick);
        }
        int listX = px + 6;
        int listRight = px + SETTINGS_W - 12;
        if (mx >= listX && mx < listRight && my >= py + 46) {
            int row = (int) ((my - (py + 46)) / 14);
            int idx = this.dictScroll + row;
            if (row >= 0 && row < DICT_ROWS && idx >= 0 && idx < this.dictResults.size()) {
                if (doubleClick) {
                    this.dictSelected = idx;
                    this.dictLoadToProject();
                } else {
                    this.dictSelected = idx;
                }
                return true;
            }
        }
        int sbX = px + SETTINGS_W - 9;
        int sbY = py + 46;
        int sbH = DICT_ROWS * 14 - 1;
        if (this.dictResults.size() > DICT_ROWS
            && mx >= sbX - 2 && mx < sbX + 5 && my >= sbY && my < sbY + sbH) {
            int max = this.dictResults.size() - DICT_ROWS;
            double t = (my - sbY) / (double) Math.max(1, sbH);
            this.dictScroll = (int) Math.round(Math.max(0, Math.min(1, t)) * max);
            return true;
        }
        if (this.inButton(mx, my, px + 10, py + 92, 88)) {
            this.dictImportToLibrary();
            return true;
        }
        if (this.inButton(mx, my, px + 104, py + 92, 64)) {
            this.dictLoadToProject();
            return true;
        }
        return true;
    }

    private void drawImportPreview(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        // 左侧窄面板，右侧显示导入内容的实时预览
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int pw = SETTINGS_W;
        int ph = SETTINGS_H;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        this.drawCloseButton(graphics, px + pw - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.close"));
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(
                trs("gui.loomstudio.import_preview", this.pendingImport.items().size()), pw - 24)),
            px + 8, py + 6, TEXT_COLOR, false);
        this.drawSectionDivider(graphics, px + 4, py + 17, pw - 8);
        this.drawRecessedSlot(graphics, px + 4, py + 20, pw - 8, 62);
        int y = py + 23;
        int shown = 0;
        for (ImportItem item : this.pendingImport.items()) {
            if (shown >= 5) {
                break;
            }
            String name = this.font.plainSubstrByWidth(item.name(), pw - 24);
            graphics.text(this.font, Component.literal(name), px + 10, y, TEXT_COLOR, false);
            y += 12;
            shown++;
        }
        for (String w : this.pendingImport.result().warnings()) {
            String line = this.font.plainSubstrByWidth("⚠ " + w, pw - 24);
            graphics.text(this.font, Component.literal(line), px + 10, y, 0xFFB06A00, false);
            y += 12;
            if (y > py + 78) {
                break;
            }
        }
        this.drawButton(graphics, px + 10, py + 92, 88, trs("gui.loomstudio.save_to_library"),
            trs("gui.loomstudio.tooltip_save_import"), mouseX, mouseY);
        this.drawButton(graphics, px + 104, py + 92, 64, trs("gui.loomstudio.craft_direct"),
            trs("gui.loomstudio.tooltip_craft_import"), mouseX, mouseY);
    }

    /** 导出预览覆盖层：参照导入预览，列出待导出内容并选择格式。 */
    private void drawExportUi(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        if (this.exportEntries.isEmpty()) {
            return;
        }
        // 左侧窄面板，右侧保持收藏栏预览
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int pw = SETTINGS_W;
        int ph = SETTINGS_H + 26;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        this.drawCloseButton(graphics, px + pw - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.close"));
        int designs = 0;
        for (BannerLibrary.Entry e : this.exportEntries) {
            designs += e.designs().size();
        }
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(
                trs("gui.loomstudio.export_title", designs), pw - 24)),
            px + 8, py + 6, TEXT_COLOR, false);
        this.drawSectionDivider(graphics, px + 4, py + 17, pw - 8);
        this.drawRecessedSlot(graphics, px + 4, py + 20, pw - 8, 26);
        int y = py + 23;
        int shown = 0;
        for (BannerLibrary.Entry e : this.exportEntries) {
            if (shown >= 2) {
                break;
            }
            String label = e.isProject() ? trs("gui.loomstudio.export_project_tag", e.name()) : e.name();
            graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(label, pw - 26)), px + 10, y, TEXT_COLOR, false);
            y += 11;
            shown++;
        }
        this.drawButton(graphics, px + 8, py + 50, 76, ".banner",
            trs("gui.loomstudio.tooltip_export_banner"), mouseX, mouseY);
        this.drawButton(graphics, px + 88, py + 50, 80, trs("gui.loomstudio.export_loomstudio_json"),
            trs("gui.loomstudio.tooltip_export_loomstudio_json"), mouseX, mouseY);
        this.drawButton(graphics, px + 8, py + 72, 76, "Loombook",
            trs("gui.loomstudio.tooltip_export_loombook"), mouseX, mouseY);
        this.drawButton(graphics, px + 88, py + 72, 80, trs("gui.loomstudio.copy_banner"),
            trs("gui.loomstudio.tooltip_export_copy"), mouseX, mouseY);
        this.drawButton(graphics, px + 8, py + 94, 76, trs("gui.loomstudio.copy_code"),
            trs("gui.loomstudio.tooltip_export_copy_code"), mouseX, mouseY);
        this.drawButton(graphics, px + 88, py + 94, 80, trs("gui.loomstudio.copy_give"),
            trs("gui.loomstudio.tooltip_export_copy_give"), mouseX, mouseY);
        this.drawButton(graphics, px + 8, py + 116, 160, trs("gui.loomstudio.export_litematic"),
            trs("gui.loomstudio.tooltip_export_litematic"), mouseX, mouseY);
    }

    /** 投影导出设置：背景方块 + 叠加模式。 */
    private void drawProjectionExportUi(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        BannerLibrary.Entry entry = this.projectionExportEntry;
        if (entry == null || entry.project() == null) {
            return;
        }
        BannerProject project = entry.project();
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int pw = SETTINGS_W;
        int ph = SETTINGS_H;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        this.drawCloseButton(graphics, px + pw - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.close"));
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(
                trs("gui.loomstudio.projection_export_title"), pw - 24)),
            px + 8, py + 6, TEXT_COLOR, false);
        this.drawSectionDivider(graphics, px + 4, py + 17, pw - 8);
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(
                trs("gui.loomstudio.projection_export_project", project.name(), project.cellCount()), pw - 20)),
            px + 8, py + 22, 0xFF6E6E6E, false);

        this.drawButton(graphics, px + 8, py + 48, 160,
            trs("gui.loomstudio.projection_background", trs(this.config.projectionBackground.translationKey())),
            trs("gui.loomstudio.tooltip_projection_background"), mouseX, mouseY);
        this.drawButton(graphics, px + 8, py + 70, 160,
            trs("gui.loomstudio.projection_overlay", trs(this.config.projectionOverlayMode.translationKey())),
            trs("gui.loomstudio.tooltip_projection_overlay"), mouseX, mouseY);
        this.drawButton(graphics, px + 8, py + 94, 76,
            trs("gui.loomstudio.projection_export_button"), trs("gui.loomstudio.tooltip_projection_export"), mouseX, mouseY);
        this.drawButton(graphics, px + 88, py + 94, 80,
            trs("gui.loomstudio.cancel"), trs("gui.loomstudio.close"), mouseX, mouseY);
    }

    private boolean clickProjectionExport(double mx, double my) {
        int px = this.leftPos + PANEL_X;
        int py = this.topPos + PANEL_Y;
        if (this.hitCloseButton(px + SETTINGS_W - CLOSE_BTN - 4, py + 4, mx, my)) {
            this.projectionExportOpen = false;
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 48, 160)) {
            this.config.projectionBackground = this.config.projectionBackground.next();
            this.config.save();
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 70, 160)) {
            this.config.projectionOverlayMode = this.config.projectionOverlayMode.next();
            this.config.save();
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 94, 76)) {
            this.exportProjectionNow();
            return true;
        }
        if (this.inButton(mx, my, px + 88, py + 94, 80)) {
            this.projectionExportOpen = false;
            return true;
        }
        return true;
    }

    private void openProjectionExport() {
        if (this.exportEntries.size() != 1 || this.exportEntries.get(0).project() == null) {
            this.showToast(false, trs("gui.loomstudio.export_failed"),
                trs("gui.loomstudio.projection_export_single_project"));
            return;
        }
        this.projectionExportEntry = this.exportEntries.get(0);
        this.exportUiOpen = false;
        this.projectionExportOpen = true;
    }

    private void exportProjectionNow() {
        BannerLibrary.Entry entry = this.projectionExportEntry;
        if (entry == null || entry.project() == null) {
            return;
        }
        BannerProject project = entry.project();
        try {
            ProjectionData data = ProjectionData.fromProject(project, this.config.projectionOverlayMode);
            if (data.isEmpty()) {
                this.showToast(false, trs("gui.loomstudio.projection_export_failed"),
                    trs("gui.loomstudio.projection_no_banners"));
                return;
            }
            Path dir = this.minecraft.gameDirectory.toPath().resolve("loomstudio").resolve("export");
            Files.createDirectories(dir);
            String base = this.sanitizeFileBase(project.name());
            Path file = this.uniqueProjectionFile(dir, base);
            LitematicaIO.write(file, data, this.config.projectionBackground);
            this.showToast(true, trs("gui.loomstudio.projection_export_done"),
                trs("gui.loomstudio.exported_file", file.toString()));
            this.projectionExportOpen = false;
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.projection_export_failed"), e.getMessage());
        }
    }
    private Path uniqueProjectionFile(Path dir, String base) {
        Path file = dir.resolve(base + ".litematic");
        int suffix = 2;
        while (Files.exists(file)) {
            file = dir.resolve(base + " (" + suffix + ").litematic");
            suffix++;
        }
        return file;
    }

    /** 游戏内文件选择器（导入用）。 */
    private void drawFilePicker(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        // 左侧窄面板，右侧露出预览
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int pw = SETTINGS_W;
        int ph = SETTINGS_H;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        this.drawCloseButton(graphics, px + pw - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.close"));
        String pickerTitle = trs("gui.loomstudio.file_picker_title");
        if (!this.pickerLabel.isEmpty()) {
            pickerTitle += " · " + this.pickerLabel;
        }
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(pickerTitle, pw - 24)),
            px + 8, py + 6, TEXT_COLOR, false);
        this.drawSectionDivider(graphics, px + 4, py + 17, pw - 8);
        String dirText = this.pickerDir == null
            ? trs("gui.loomstudio.picker_computer") : this.pickerDir.toString();
        graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(dirText, pw - 16)),
            px + 8, py + 20, 0xFF6E6E6E, false);

        this.drawRecessedSlot(graphics, px + 4, py + 32, pw - 8, 60);
        int listX = px + 6;
        int listRight = px + pw - 12;
        int rows = this.pickerMaxRows();
        if (this.pickerEntries.isEmpty()) {
            graphics.text(this.font, tr("gui.loomstudio.file_picker_empty"), listX + 4, py + 38, 0xFF6E6E6E, false);
        } else {
            for (int i = 0; i < rows; i++) {
                int idx = this.pickerScroll + i;
                if (idx >= this.pickerEntries.size()) {
                    break;
                }
                Path p = this.pickerEntries.get(idx);
                int ry = py + 34 + i * 14;
                boolean sel = idx == this.pickerSelected;
                boolean hovered = mouseX >= listX && mouseX < listRight && mouseY >= ry && mouseY < ry + 13;
                int bg = sel ? 0xFFB8C8E8 : (hovered ? 0xFFEDEDED : 0xFFE2E2E2);
                graphics.fill(listX, ry, listRight, ry + 13, bg);
                boolean isDir = Files.isDirectory(p);
                String label = (isDir ? "▶ " : "  ") + (p.getFileName() == null ? p.toString() : p.getFileName().toString());
                graphics.text(this.font, Component.literal(this.font.plainSubstrByWidth(label, listRight - listX - 8)),
                    listX + 3, ry + 3, TEXT_COLOR, false);
            }
        }
        if (this.pickerEntries.size() > rows) {
            int trackX = px + pw - 9;
            int trackY = py + 34;
            int trackH = rows * 14 - 1;
            graphics.fill(trackX, trackY, trackX + 3, trackY + trackH, 0xFF555555);
            int thumbH = Math.max(10, (int) ((long) rows * trackH / this.pickerEntries.size()));
            int thumbY = trackY + (int) ((long) this.pickerScroll * (trackH - thumbH) / Math.max(1, this.pickerEntries.size() - rows));
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFFBBBBBB);
        }

        this.drawButton(graphics, px + 26, py + 92, 52, trs("gui.loomstudio.picker_open"),
            trs("gui.loomstudio.tooltip_picker_open"), mouseX, mouseY);
        this.drawButton(graphics, px + 86, py + 92, 52, trs("gui.loomstudio.picker_up"),
            trs("gui.loomstudio.tooltip_picker_up"), mouseX, mouseY);
    }

    private void drawColorReplace(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        int px = xo + SETTINGS_X;
        int py = yo + SETTINGS_Y;
        int w = SETTINGS_W;
        int h = SETTINGS_H;
        graphics.fill(px, py, px + w, py + h, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, w, h);
        this.drawCloseButton(graphics, px + w - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.cancel"));
        graphics.text(this.font, tr("gui.loomstudio.color_replace_title"), px + 8, py + 6, TEXT_COLOR, false);
        graphics.fill(px + 4, py + 17, px + w - 4, py + 18, RECESSED_BASE);

        this.drawButton(graphics, px + 8, py + 15, 84,
            (this.colorReplaceScopeAll ? "■ " : "□ ") + trs("gui.loomstudio.scope_all_cells"),
            trs("gui.loomstudio.tooltip_scope_all"), mouseX, mouseY);
        this.drawButton(graphics, px + 96, py + 15, 80,
            (!this.colorReplaceScopeAll ? "■ " : "□ ") + trs("gui.loomstudio.scope_selected"),
            trs("gui.loomstudio.tooltip_scope_selected"), mouseX, mouseY);

        String srcName = this.colorReplaceSource >= 0
            ? this.colorName(DyeColor.byId(this.colorReplaceSource)) : trs("gui.loomstudio.color_unset");
        String dstName = this.colorReplaceTarget >= 0
            ? this.colorName(DyeColor.byId(this.colorReplaceTarget)) : trs("gui.loomstudio.color_unset");
        graphics.text(this.font, Component.literal(trs("gui.loomstudio.source_color") + ": " + srcName),
            px + 8, py + 39, TEXT_COLOR, false);
        this.drawSwatchesCompact(graphics, px + 8, py + 49, this.colorReplaceSource, mouseX, mouseY);
        graphics.text(this.font, Component.literal(trs("gui.loomstudio.target_color") + ": " + dstName),
            px + 8, py + 61, TEXT_COLOR, false);
        this.drawSwatchesCompact(graphics, px + 8, py + 71, this.colorReplaceTarget, mouseX, mouseY);

        graphics.text(this.font, tr("gui.loomstudio.recolor_affected", this.countRecolorAffected()),
            px + 8, py + 82, 0xFF6E6E6E, false);

        this.drawButton(graphics, px + 8, py + 93, 52, trs("gui.loomstudio.apply"),
            trs("gui.loomstudio.tooltip_recolor_apply"), mouseX, mouseY);
        this.drawButton(graphics, px + 66, py + 93, 52, trs("gui.loomstudio.back"), mouseX, mouseY);
        graphics.text(this.font, tr("gui.loomstudio.recolor_preview_hint"), px + 124, py + 97, 0xFF6E6E6E, false);
    }

    /** 颜色替换的紧凑色板（8×8，一行 16 个）。 */
    private void drawSwatchesCompact(GuiGraphicsExtractor graphics, int x, int y, int selected, int mouseX, int mouseY) {
        for (int i = 0; i < 16; i++) {
            int sx = x + i * 10;
            boolean hovered = mouseX >= sx && mouseY >= y && mouseX < sx + 8 && mouseY < y + 8;
            graphics.fill(sx, y, sx + 8, y + 8, DyeColor.byId(i).getTextureDiffuseColor());
            if (i == selected) {
                graphics.outline(sx - 1, y - 1, 10, 10, 0xFF3F3F3F);
            }
            if (hovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND);
                this.setHoverTooltip(graphics, tr("gui.loomstudio.recolor_swatch_tooltip",
                    this.colorName(DyeColor.byId(i))), mouseX, mouseY);
            }
        }
    }

    private int clickSwatchesCompact(int x, int y, double mouseX, double mouseY) {
        for (int i = 0; i < 16; i++) {
            int sx = x + i * 10;
            if (mouseX >= sx && mouseY >= y && mouseX < sx + 8 && mouseY < y + 8) {
                return i;
            }
        }
        return -1;
    }

    /** 当前颜色替换范围下会被影响的旗帜数。 */
    private int countRecolorAffected() {
        if (this.currentProject == null || this.colorReplaceSource < 0) {
            return 0;
        }
        int count = 0;
        boolean onlySelected = !this.colorReplaceScopeAll && this.selectionExplicit;
        for (var entry : this.currentProject.designs().entrySet()) {
            if (onlySelected && !this.selectedCells.contains(entry.getKey())) {
                continue;
            }
            BannerDesign d = entry.getValue();
            boolean hit = d.baseColor().getId() == this.colorReplaceSource;
            if (!hit) {
                for (PatternLayer layer : d.layers()) {
                    if (layer.colorId() == this.colorReplaceSource) {
                        hit = true;
                        break;
                    }
                }
            }
            if (hit) {
                count++;
            }
        }
        return count;
    }

    /** 工程模式右预览：优先显示最后选择的那面旗；单旗工程直接显示它。 */
    private BannerDesign projectPreviewDesign() {
        if (this.currentProject == null) {
            return null;
        }
        if (this.lastSelectedCell != null && this.selectedCells.contains(this.lastSelectedCell)) {
            BannerDesign d = this.currentProject.designAt(this.lastSelectedCell.row(), this.lastSelectedCell.col());
            if (d != null) {
                return d;
            }
        }
        if (this.selectionExplicit && this.selectedCells.size() == 1) {
            BannerProject.Cell cell = this.selectedCells.iterator().next();
            BannerDesign d = this.currentProject.designAt(cell.row(), cell.col());
            if (d != null) {
                return d;
            }
        }
        if (this.currentProject.cellCount() == 1) {
            for (BannerDesign d : this.currentProject.designs().values()) {
                return d;
            }
        }
        return null;
    }

    /** 颜色替换预览用：优先取选中的单面旗帜，否则取工程第一面旗。 */
    private BannerDesign colorReplacePreviewDesign() {
        if (this.currentProject == null) {
            return null;
        }
        if (this.selectionExplicit && this.selectedCells.size() == 1) {
            BannerProject.Cell cell = this.selectedCells.iterator().next();
            BannerDesign d = this.currentProject.designAt(cell.row(), cell.col());
            if (d != null) {
                return d;
            }
        }
        for (int r = 0; r < this.currentProject.rows(); r++) {
            for (int c = 0; c < this.currentProject.cols(); c++) {
                BannerDesign d = this.currentProject.designAt(r, c);
                if (d != null) {
                    return d;
                }
            }
        }
        return null;
    }

    /** 单个设计的颜色替换（预览用，不修改工程）。 */
    private BannerDesign recolorDesignPreview(BannerDesign d, int sourceId, int targetId) {
        BannerColor base = d.baseColor().getId() == sourceId ? BannerColor.fromId(targetId) : d.baseColor();
        List<PatternLayer> layers = new ArrayList<>();
        for (PatternLayer layer : d.layers()) {
            layers.add(new PatternLayer(layer.patternId(),
                BannerColor.fromId(layer.colorId() == sourceId ? targetId : layer.colorId())));
        }
        return new BannerDesign(base, layers);
    }

    private void drawDetailsOverlay(GuiGraphicsExtractor graphics, int xo, int yo, int mouseX, int mouseY) {
        BannerLibrary.Entry e = this.materialsEntry;
        if (e == null) {
            return;
        }
        int px = xo + PANEL_X;
        int py = yo + PANEL_Y;
        int pw = PANEL_RIGHT - PANEL_X;
        int ph = LIB_BOTTOM - PANEL_Y;
        graphics.fill(px, py, px + pw, py + ph, PANEL_BG);
        this.drawRaisedFrame(graphics, px, py, pw, ph);
        this.drawCloseButton(graphics, px + pw - CLOSE_BTN - 4, py + 4, mouseX, mouseY, trs("gui.loomstudio.close"));
        graphics.text(this.font, tr("gui.loomstudio.details_title", e.name()), px + 6, py + 5, TEXT_COLOR, false);
        graphics.fill(px + 4, py + 19, px + pw - 4, py + 20, RECESSED_BASE);

        List<String> content = this.detailsContentLines(e);
        int listX = px + 6;
        int listY = py + 24;
        int listRight = px + pw - 10;
        int hudButtonY = py + ph - 21;
        int listBottom = hudButtonY - 4;
        int lineH = 11;
        int visible = Math.max(1, (listBottom - listY) / lineH);
        int maxScroll = Math.max(0, content.size() - visible);
        this.detailsScroll = Math.max(0, Math.min(maxScroll, this.detailsScroll));
        for (int i = 0; i < visible; i++) {
            int idx = this.detailsScroll + i;
            if (idx >= content.size()) {
                break;
            }
            graphics.text(this.font, Component.literal(content.get(idx)),
                listX, listY + i * lineH, TEXT_COLOR, false);
        }
        if (content.isEmpty()) {
            graphics.text(this.font, tr("gui.loomstudio.details_empty"), listX, listY, 0xFF6E6E6E, false);
        }

        this.drawSmallButton(graphics, px + 6, hudButtonY, 72, 16,
            MaterialHud.isShowing() ? trs("gui.loomstudio.hud_hide") : trs("gui.loomstudio.hud_show"),
            trs("gui.loomstudio.tooltip_hud_material"), mouseX, mouseY);

        if (maxScroll > 0) {
            int trackX = px + pw - 6;
            int trackY = listY;
            int trackH = listBottom - listY;
            graphics.fill(trackX, trackY, trackX + 3, trackY + trackH, 0xFF555555);
            int thumbH = Math.max(12, trackH * visible / Math.max(1, content.size()));
            int thumbY = trackY + (int) ((long) this.detailsScroll * (trackH - thumbH) / maxScroll);
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFFBBBBBB);
        }
    }

    /** 材料 HUD 只显示三行材料摘要；关闭界面后自动显示，超时/开界面/换世界都会消失。 */
    private void toggleMaterialHud(BannerLibrary.Entry e) {
        if (MaterialHud.isShowing()) {
            MaterialHud.hide();
        PlacementAssistHud.disable();
            this.showToast(false, trs("gui.loomstudio.hud_hidden"), trs("gui.loomstudio.hud_hidden_detail"));
            return;
        }
        List<String> source = new ArrayList<>();
        for (Component line : this.materialLines(e)) {
            source.add(line.getString());
        }
        String title = this.font.plainSubstrByWidth(
            trs("gui.loomstudio.hud_title", e.name()), 170);
        List<String> wrapped = MaterialHud.wrap(this.minecraft, source, 168);
        MaterialHud.show(this.minecraft, title, wrapped);
        this.showToast(true, trs("gui.loomstudio.hud_shown"), trs("gui.loomstudio.hud_shown_detail"));
    }

    /** 详情面板正文：只显示文字数量（总览 + 底色旗 / 染料 / 图案物品汇总）。 */
    private List<String> detailsContentLines(BannerLibrary.Entry e) {
        List<String> lines = new ArrayList<>();
        List<BannerDesign> designs = e.designs();
        int totalLayers = 0;
        for (BannerDesign design : designs) {
            totalLayers += design.layerCount();
        }
        lines.add(trs("gui.loomstudio.details_summary", designs.size(), totalLayers));
        int wrapWidth = PANEL_RIGHT - PANEL_X - 24;
        for (Component line : this.materialLines(e)) {
            this.wrapDetailLine(line.getString(), wrapWidth, lines);
        }
        return lines;
    }

    private void wrapDetailLine(String text, int maxWidth, List<String> out) {
        String rest = text == null ? "" : text;
        while (!rest.isEmpty()) {
            String piece = this.font.plainSubstrByWidth(rest, maxWidth);
            if (piece.isEmpty()) {
                break;
            }
            out.add(piece.trim());
            rest = rest.substring(piece.length());
        }
    }

    private int detailsVisibleRows() {
        int listY = this.topPos + PANEL_Y + 24;
        int listBottom = this.topPos + LIB_BOTTOM - 25;
        return Math.max(1, (listBottom - listY) / 11);
    }

    private int detailsMaxScroll() {
        if (this.materialsEntry == null) {
            return 0;
        }
        return Math.max(0, this.detailsContentLines(this.materialsEntry).size() - this.detailsVisibleRows());
    }

    private boolean hitDetailsScrollbar(double mouseX, double mouseY) {
        if (this.materialsEntry == null || this.detailsMaxScroll() <= 0) {
            return false;
        }
        int trackX = this.leftPos + PANEL_RIGHT - 6;
        int listY = this.topPos + PANEL_Y + 24;
        int listBottom = this.topPos + LIB_BOTTOM - 25;
        return mouseX >= trackX && mouseX < trackX + 3 && mouseY >= listY && mouseY < listBottom;
    }

    private void scrollDetailsFromMouse(double mouseY) {
        int listY = this.topPos + PANEL_Y + 24;
        int listBottom = this.topPos + LIB_BOTTOM - 25;
        int trackH = Math.max(1, listBottom - listY);
        double t = (mouseY - listY) / (double) trackH;
        this.detailsScroll = (int) Math.round(Math.max(0, Math.min(1, t)) * this.detailsMaxScroll());
    }

    // ------------------------------------------------------------------
    // 鼠标
    // ------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        this.mouseDown = this.isLeftClick(event);
        if (this.messageOpen) {
            return this.isLeftClick(event) ? this.clickMessage(event.x(), event.y()) : true;
        }
        if (this.layerMenuOpen) {
            return this.clickLayerMenu(event.x(), event.y());
        }
        if (this.crafting) {
            if (this.isLeftClick(event) && this.inButton(event.x(), event.y(), this.leftPos + 14, this.topPos + 111, 56)) {
                if (this.projectCraftActive) {
                    this.requestProjectPause();
                } else {
                    this.stopCraft();
                }
                return true;
            }
            return true;
        }
        if (this.renaming) {
            if (!this.isLeftClick(event)) {
                return true;
            }
            int px = this.leftPos + 40;
            int py = this.topPos + 36;
            if (this.hitCloseButton(px + 180 - CLOSE_BTN - 4, py + 4, event.x(), event.y())) {
                this.cancelRename();
                return true;
            }
            int boxX = px + 12;
            int boxY = py + 20;
            if (event.x() >= boxX && event.x() < boxX + 156 && event.y() >= boxY && event.y() < boxY + 12) {
                return this.renameBox.mouseClicked(event, doubleClick);
            }
            if (this.inButton(event.x(), event.y(), px + 40, py + 42, 44)) {
                this.confirmRename();
                return true;
            }
            if (this.inButton(event.x(), event.y(), px + 92, py + 42, 44)) {
                this.cancelRename();
                return true;
            }
            return true;
        }
        if (this.filePickerOpen) {
            return this.isLeftClick(event) ? this.clickFilePicker(event) : true;
        }
        if (this.projectionExportOpen) {
            return this.isLeftClick(event) ? this.clickProjectionExport(event.x(), event.y()) : true;
        }
        if (this.exportUiOpen) {
            return this.isLeftClick(event) ? this.clickExportUi(event.x(), event.y()) : true;
        }
        if (this.layerDeleteOpen) {
            return this.isLeftClick(event) ? this.clickLayerDelete(event.x(), event.y()) : true;
        }
        if (this.mode == Mode.SETTINGS) {
            // 设置页用浅色面板；未命中控件时把点击交回原版槽位处理，背包/右栏仍可正常操作。
            if (this.isLeftClick(event) && this.clickSettings(event.x(), event.y())) {
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }
        if (this.dictionaryOpen) {
            return this.isLeftClick(event) ? this.clickDictionary(event, doubleClick) : true;
        }
        if (this.importTypeOpen) {
            return this.isLeftClick(event) ? this.clickImportType(event.x(), event.y()) : true;
        }
        if (this.pendingImport != null) {
            return this.isLeftClick(event) ? this.clickImportPreview(event.x(), event.y()) : true;
        }
        if (this.colorReplaceOpen) {
            return this.isLeftClick(event) ? this.clickColorReplace(event.x(), event.y()) : true;
        }
        if (this.materialsEntry != null) {
            int px = this.leftPos + PANEL_X;
            int py = this.topPos + PANEL_Y;
            int pw = PANEL_RIGHT - PANEL_X;
            int ph = LIB_BOTTOM - PANEL_Y;
            if (this.isLeftClick(event) && this.hitCloseButton(px + pw - CLOSE_BTN - 4, py + 4, event.x(), event.y())) {
                this.materialsEntry = null;
                this.detailsScrollbarDragging = false;
                return true;
            }
            if (this.isLeftClick(event) && this.inButton(event.x(), event.y(), px + 6, py + ph - 21, 72, 16)) {
                this.toggleMaterialHud(this.materialsEntry);
                return true;
            }
            if (this.isLeftClick(event) && this.hitDetailsScrollbar(event.x(), event.y())) {
                this.detailsScrollbarDragging = true;
                this.scrollDetailsFromMouse(event.y());
                return true;
            }
            return true;
        }
        if (!this.isLeftClick(event)) {
            // 右键：层列弹出图层菜单（上移/下移/删除）；LIBRARY 模式下列表条目弹出右键菜单
            if (this.isRightClick(event) && this.mode == Mode.PROJECT && this.rightClickLayerColumn(event.x(), event.y())) {
                return true;
            }
            if (this.isRightClick(event) && this.mode == Mode.LIBRARY && this.rightClickLibrary(event.x(), event.y())) {
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        if (this.mode == Mode.LIBRARY && this.contextEntry != null) {
            return this.clickContextMenu(event.x(), event.y());
        }
        if (this.mode == Mode.LIBRARY) {
            if (this.isLeftClick(event) && this.hitLibraryScrollbar(event.x(), event.y())) {
                this.libraryScrollbarDragging = true;
                this.scrollLibraryFromMouse(event.y());
                return true;
            }
            if (this.clickLibrary(event, doubleClick)) {
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }
        if (this.mode == Mode.LOOM) {
            if (this.clickDyePanelButtons(event.x(), event.y())) {
                return true;
            }
            if (this.clickPalette(event.x(), event.y())) {
                return true;
            }
            if (this.clickPattern(event.x(), event.y())) {
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }
        if (this.mode == Mode.PROJECT) {
            if (this.projectMoreOpen && this.clickProjectMoreMenu(event.x(), event.y())) {
                return true;
            }
            int projectCloseX = this.leftPos + PANEL_RIGHT - CLOSE_BTN - 4;
            int projectCloseY = this.topPos + PANEL_Y + 4;
            if (this.isLeftClick(event) && this.hitCloseButton(projectCloseX, projectCloseY, event.x(), event.y())) {
                this.runAction(Action.BACK_TO_LOOM);
                return true;
            }
            if (this.isLeftClick(event) && this.clickLayerHistoryButtons(event.x(), event.y())) {
                return true;
            }
            if (this.isLeftClick(event) && this.projectViewContains(event.x(), event.y())) {
                // 左键拖拽平移；未拖动则松手时视为点选格子
                this.projectDragging = true;
                this.projectDragMoved = false;
                this.projectPressX = event.x();
                this.projectPressY = event.y();
                this.projectDragOrigScrollX = this.projectScrollX;
                this.projectDragOrigScrollY = this.projectScrollY;
                this.projectPendingCell = this.projectCellAt(event.x(), event.y());
                return true;
            }
            if (this.clickModeButton(event.x(), event.y())) {
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean isLeftClick(MouseButtonEvent event) {
        return event.button() == this.mouseLeftButton;
    }

    private boolean isRightClick(MouseButtonEvent event) {
        return event.button() == this.mouseRightButton;
    }

    private boolean clickDyePanelButtons(double mouseX, double mouseY) {
        if (this.inButton(mouseX, mouseY, this.leftPos + DYE_X, this.topPos + DYE_BUTTONS_Y, SETTINGS_BTN_W)) {
            this.openSettings();
            return true;
        }
        if (this.inButton(mouseX, mouseY, this.leftPos + FAVORITES_BTN_X, this.topPos + DYE_BUTTONS_Y, FAVORITES_BTN_W)) {
            this.runAction(Action.OPEN_LIBRARY);
            return true;
        }
        return false;
    }

    private boolean clickSettings(double mx, double my) {
        int px = this.leftPos + SETTINGS_X;
        int py = this.topPos + SETTINGS_Y;
        if (this.hitCloseButton(px + SETTINGS_W - CLOSE_BTN - 4, py + 4, mx, my)) {
            this.mode = Mode.LOOM;
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 21, 44, 14)) {
            this.settingsPage = 0;
            return true;
        }
        if (this.inButton(mx, my, px + 56, py + 21, 44, 14)) {
            this.settingsPage = 1;
            return true;
        }
        if (this.settingsPage == 0) {
            if (this.inButton(mx, my, px + 90, py + 66, 44, 16)) {
                this.settingsKeyboardMode = !this.settingsKeyboardMode;
                return true;
            }
            int trackX = px + 10;
            int trackY = py + 54;
            if (mx >= trackX && mx < trackX + SETTINGS_TRACK_W && my >= trackY - 2 && my < trackY + 10) {
                this.settingsDraggingSlider = true;
                this.setSettingsIntervalFromMouse(mx);
                return true;
            }
        } else {
            if (this.inButton(mx, my, px + 88, py + 40, 64, 16)) {
                this.settingsReturnMode = switch (this.settingsReturnMode) {
                    case STACK -> LoomStudioConfig.ReturnMode.ORDER;
                    case ORDER -> LoomStudioConfig.ReturnMode.FORCED_ORDER;
                    case FORCED_ORDER -> LoomStudioConfig.ReturnMode.STACK;
                };
                return true;
            }
            if (this.inButton(mx, my, px + 88, py + 58, 64, 16)) {
                this.settingsCraftOrder = this.settingsCraftOrder == LoomStudioConfig.CraftOrder.ROW
                    ? LoomStudioConfig.CraftOrder.COLUMN
                    : LoomStudioConfig.CraftOrder.ROW;
                return true;
            }
            if (this.inButton(mx, my, px + 88, py + 76, 64, 16)) {
                this.settingsDefaultCompactRows = !this.settingsDefaultCompactRows;
                return true;
            }
        }
        if (this.inButton(mx, my, px + 68, py + 96, 44)) {
            this.saveSettings();
            return true;
        }
        return false;
    }

    private boolean clickImportType(double mx, double my) {
        int px = this.leftPos + PANEL_X;
        int py = this.topPos + PANEL_Y;
        if (this.hitCloseButton(px + SETTINGS_W - CLOSE_BTN - 4, py + 4, mx, my)) {
            this.importTypeOpen = false;
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 26, 76)) {
            this.importTypeOpen = false;
            this.openFilePicker("banner");
            return true;
        }
        if (this.inButton(mx, my, px + 88, py + 26, 80)) {
            this.importTypeOpen = false;
            this.openFilePicker("loomstudio");
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 48, 76)) {
            this.importTypeOpen = false;
            this.openFilePicker("loombook");
            return true;
        }
        if (this.inButton(mx, my, px + 88, py + 48, 80)) {
            this.importTypeOpen = false;
            this.importClipboard();
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 70, 76)) {
            this.openDictionary();
            return true;
        }
        if (this.inButton(mx, my, px + 88, py + 70, 80)) {
            this.startWorldScan();
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 88, 160)) {
            this.importTypeOpen = false;
            this.openFilePicker("litematic");
            return true;
        }
        return true;
    }

    /** 关闭织布机界面进入世界选区扫描；织布机容器保留，扫描完成后回到本界面。 */
    private void startWorldScan() {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        this.importTypeOpen = false;
        this.suppressCloseForScan = true;
        WorldBannerScanner.start(this);
        setScreenCompat(this.minecraft, null);
        if (currentScreenCompat(this.minecraft) == this) {
            // 反射切换失败时不要留下“幽灵选区模式”
            this.suppressCloseForScan = false;
            WorldBannerScanner.cancel();
        }
    }

    boolean isLoomMenuActive() {
        return this.minecraft != null && this.minecraft.player != null
            && this.minecraft.player.containerMenu == this.menu;
    }

    void onScanFinished(BannerProject project, int unloaded, List<String> warnings) {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        this.suppressCloseForScan = false;
        this.currentProject = project;
        this.completedCells.clear();
        this.selectedCells.clear();
        this.selectionExplicit = false;
        this.craftBaseOverride = null;
        this.projectScrollX = 0;
        this.projectScrollY = 0;
        this.projectZoom = 1.0F;
        this.projectMoreOpen = false;
        this.layerDeleteOpen = false;
        this.initProjectEditingState();
        this.mode = Mode.PROJECT;
        this.setStatus(trs("gui.loomstudio.scan_done", project.cellCount()));
        this.showToast(true, trs("gui.loomstudio.scan_done_title"),
            trs("gui.loomstudio.scan_done", project.cellCount()));
        if (unloaded > 0) {
            this.showToast(false, trs("gui.loomstudio.scan_done_title"),
                trs("gui.loomstudio.scan_unloaded"));
        }
        if (!warnings.isEmpty()) {
            this.showToast(false, trs("gui.loomstudio.scan_done_title"),
                trs("gui.loomstudio.scan_layer_warning", warnings.size()));
        }
    }

    void onScanFailed(String message) {
        this.suppressCloseForScan = false;
        this.setStatus(message);
        this.showToast(false, trs("gui.loomstudio.scan_failed_title"), message);
    }

    void onScanCancelled() {
        this.suppressCloseForScan = false;
        this.setStatus(trs("gui.loomstudio.scan_cancelled"));
    }

    private boolean clickImportPreview(double mx, double my) {
        int px = this.leftPos + PANEL_X;
        int py = this.topPos + PANEL_Y;
        if (this.hitCloseButton(px + SETTINGS_W - CLOSE_BTN - 4, py + 4, mx, my)) {
            this.pendingImport = null;
            return true;
        }
        if (this.inButton(mx, my, px + 10, py + 92, 88)) {
            this.saveImportToLibrary();
            return true;
        }
        if (this.inButton(mx, my, px + 104, py + 92, 64)) {
            this.craftImport();
            return true;
        }
        return true;
    }

    private boolean clickExportUi(double mx, double my) {
        int px = this.leftPos + PANEL_X;
        int py = this.topPos + PANEL_Y;
        if (this.hitCloseButton(px + SETTINGS_W - CLOSE_BTN - 4, py + 4, mx, my)) {
            this.exportUiOpen = false;
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 50, 76)) {
            this.exportAsBanner();
            return true;
        }
        if (this.inButton(mx, my, px + 88, py + 50, 80)) {
            this.exportAsLoomStudioJson();
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 72, 76)) {
            this.exportAsLoombookJson();
            return true;
        }
        if (this.inButton(mx, my, px + 88, py + 72, 80)) {
            this.exportCopyBanner();
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 94, 76)) {
            this.exportCopyCode();
            return true;
        }
        if (this.inButton(mx, my, px + 88, py + 94, 80)) {
            this.exportCopyGive();
            return true;
        }
        if (this.inButton(mx, my, px + 8, py + 116, 160)) {
            this.openProjectionExport();
            return true;
        }
        return true;
    }

    private boolean clickFilePicker(MouseButtonEvent event) {
        double mx = event.x();
        double my = event.y();
        int px = this.leftPos + PANEL_X;
        int py = this.topPos + PANEL_Y;
        if (this.hitCloseButton(px + SETTINGS_W - CLOSE_BTN - 4, py + 4, mx, my)) {
            this.filePickerOpen = false;
            return true;
        }
        if (this.inButton(mx, my, px + 26, py + 92, 52)) {
            this.importSelectedFile();
            return true;
        }
        if (this.inButton(mx, my, px + 86, py + 92, 52)) {
            this.filePickerUp();
            return true;
        }
        int listX = px + 6;
        int listRight = px + SETTINGS_W - 12;
        if (mx >= listX && mx < listRight && my >= py + 34) {
            int row = (int) ((my - (py + 34)) / 14);
            int idx = this.pickerScroll + row;
            if (row >= 0 && row < this.pickerMaxRows() && idx >= 0 && idx < this.pickerEntries.size()) {
                Path p = this.pickerEntries.get(idx);
                if (Files.isDirectory(p)) {
                    this.loadPickerDir(p);
                } else {
                    this.pickerSelected = idx;
                }
                return true;
            }
        }
        // 滚动条：点击跳转
        int sbX = px + SETTINGS_W - 9;
        int sbY = py + 34;
        int sbH = this.pickerMaxRows() * 14 - 1;
        if (this.pickerEntries.size() > this.pickerMaxRows()
            && mx >= sbX - 2 && mx < sbX + 5 && my >= sbY && my < sbY + sbH) {
            double t = (my - sbY) / (double) Math.max(1, sbH);
            this.pickerScroll = (int) Math.round(Math.max(0, Math.min(1, t)) * this.pickerMaxScroll());
            return true;
        }
        return true;
    }

    private boolean clickContextMenu(double mx, double my) {
        BannerLibrary.Entry e = this.contextEntry;
        if (e == null) {
            return true;
        }
        String[] items = {trs("gui.loomstudio.craft"), trs("gui.loomstudio.ctx_edit"),
            trs("gui.loomstudio.ctx_export"), trs("gui.loomstudio.ctx_details"),
            trs("gui.loomstudio.ctx_rename"), trs("gui.loomstudio.ctx_delete")};
        int w = CTX_W;
        int h = items.length * CTX_ROW_H + 4;
        int x = Math.min(Math.max(this.contextX, this.leftPos + 4), this.leftPos + IMAGE_W - w - 4);
        int y = Math.min(Math.max(this.contextY, this.topPos + 4), this.topPos + IMAGE_H - h - 4);
        int hit = -1;
        if (mx >= x && mx < x + w && my >= y && my < y + h) {
            int rel = (int) (my - y - 2);
            if (rel >= 0) {
                hit = rel / CTX_ROW_H;
            }
        }
        this.contextEntry = null;
        if (hit >= 0 && hit < items.length) {
            this.runContextAction(e, hit);
        }
        return true;
    }

    private void runContextAction(BannerLibrary.Entry e, int item) {
        this.selectEntry(e);
        switch (item) {
            case 0 -> this.craftEntryDirect(e);
            case 1 -> this.editEntry(e);
            case 2 -> this.beginExportEntry(e);
            case 3 -> {
                this.materialsEntry = e;
                this.detailsScroll = 0;
                this.detailsScrollbarDragging = false;
            }
            case 4 -> this.beginRename();
            case 5 -> this.deleteSelected();
            default -> { }
        }
    }

    private void selectEntry(BannerLibrary.Entry e) {
        int idx = this.library.entries().indexOf(e);
        if (idx >= 0) {
            this.selectedLibraryIndex = idx;
            this.selectedLibraryIds.clear();
            this.selectedLibraryIds.add(e.id());
            this.lastLibraryIndex = idx;
        }
    }

    /** 收藏库「工程」按钮：把当前选中条目作为工程打开；没有选中时回到内存中的工程或第一个工程。 */
    private void openProjectFromLibrary() {
        if (this.selectedLibraryIndex >= 0 && this.selectedLibraryIndex < this.library.entries().size()) {
            this.editEntry(this.library.entries().get(this.selectedLibraryIndex));
            return;
        }
        if (this.currentProject != null) {
            this.restoreSavedCompletedCells();
            this.mode = Mode.PROJECT;
            return;
        }
        for (BannerLibrary.Entry entry : this.library.entries()) {
            if (entry.isProject() && entry.project() != null) {
                this.editEntry(entry);
                return;
            }
        }
        for (BannerLibrary.Entry entry : this.library.entries()) {
            if (entry.design() != null) {
                this.editEntry(entry);
                return;
            }
        }
        this.showToast(false, trs("gui.loomstudio.project_open_failed"),
            trs("gui.loomstudio.no_selection"));
    }

    private void editEntry(BannerLibrary.Entry e) {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        if (e.isProject() && e.project() != null) {
            this.currentProject = e.project();
        } else if (e.design() != null) {
            this.currentProject = new BannerProject(e.name(), 1, 1,
                Map.of(new BannerProject.Cell(0, 0), e.design()));
        } else {
            return;
        }
        this.completedCells.clear();
        this.selectedCells.clear();
        this.selectionExplicit = false;
        this.craftBaseOverride = null;
        this.projectScrollX = 0;
        this.projectScrollY = 0;
        this.projectZoom = 1.0F;
        this.projectMoreOpen = false;
        this.layerDeleteOpen = false;
        this.initProjectEditingState();
        this.restoreSavedCompletedCells();
        this.mode = Mode.PROJECT;
    }

    /** 重新打开工程时，把已保存的完成格子恢复成绿色进度。 */
    private void restoreSavedCompletedCells() {
        if (this.currentProject == null) {
            return;
        }
        LoomStudioConfig.ProjectProgress saved = this.config.projectProgress;
        if (saved == null || !this.currentProjectHash().equals(saved.projectHash)
            || !this.currentProject.name().equals(saved.projectName)) {
            return;
        }
        this.completedCells.clear();
        for (int[] rowCol : saved.completed) {
            BannerProject.Cell cell = new BannerProject.Cell(rowCol[0], rowCol[1]);
            if (this.currentProject.designAt(cell.row(), cell.col()) != null) {
                this.completedCells.add(cell);
            }
        }
    }

    /** 载入工程后重置编辑态：基线图层、撤回/重做、最后选择。 */
    private void initProjectEditingState() {
        this.projectBaseline = this.currentProject == null ? null
            : new java.util.LinkedHashMap<>(this.currentProject.designs());
        this.layerUndo.clear();
        this.layerRedo.clear();
        this.lastSelectedCell = null;
        this.layerMenuOpen = false;
        this.layerDeleteHover = -1;
        this.layerDeleteScroll = 0;
        this.projectCompactRows = this.config.defaultCompactRows;
        // 重新载入/编辑工程时清空运行中的批量制作状态；持久化进度仍在 config 里，可继续
        this.projectCraftActive = false;
        this.projectCraftPaused = false;
        this.projectPauseRequested = false;
        this.projectCraftRemaining.clear();
        this.projectCraftTotal = 0;
        this.projectCraftHash = "";
        this.cachedHashProject = null;
        this.cachedProjectHash = "";
    }

    /** 右键「制作」：单面旗帜直接开始制作；多旗工程按多旗批量制作；缺料弹提示框。 */
    private void craftEntryDirect(BannerLibrary.Entry e) {
        List<BannerDesign> designs = e.designs();
        if (designs.isEmpty()) {
            this.showMessage(trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.entry_empty"));
            return;
        }
        int overSix = countUncraftable(designs);
        if (overSix > 0) {
            this.showMessage(trs("gui.loomstudio.craft_failed"),
                trs("gui.loomstudio.too_many_layers_craft_blocked", overSix));
            return;
        }
        if (!this.checkMaterials(designs)) {
            this.showMessage(trs("gui.loomstudio.craft_failed"), this.statusMessage);
            return;
        }
        if (designs.size() == 1) {
            this.startCraft(designs.get(0));
        } else {
            this.startLibraryCraft(designs);
        }
    }

    /** 收藏库「制作」/右键「制作」：把选中条目载入工程模式（编辑器），在工程里再点「制作」开始。 */
    private void openSelectedInProject() {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        List<BannerLibrary.Entry> entries = this.selectedEntriesInOrder();
        if (entries.isEmpty()) {
            this.showToast(false, trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.no_selection"));
            return;
        }
        BannerProject project;
        if (entries.size() == 1 && entries.get(0).isProject() && entries.get(0).project() != null) {
            project = entries.get(0).project();
        } else {
            List<BannerDesign> designs = new ArrayList<>();
            for (BannerLibrary.Entry e : entries) {
                designs.addAll(e.designs());
            }
            if (designs.isEmpty()) {
                this.showToast(false, trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.entry_empty"));
                return;
            }
            Map<BannerProject.Cell, BannerDesign> map = new java.util.LinkedHashMap<>();
            for (int i = 0; i < designs.size(); i++) {
                map.put(new BannerProject.Cell(0, i), designs.get(i));
            }
            String name = entries.size() == 1 ? entries.get(0).name()
                : trs("gui.loomstudio.imported_project_name", designs.size());
            project = new BannerProject(name, 1, designs.size(), map);
        }
        this.currentProject = project;
        this.completedCells.clear();
        this.selectedCells.clear();
        this.selectionExplicit = false;
        this.craftBaseOverride = null;
        this.projectScrollX = 0;
        this.projectScrollY = 0;
        this.projectZoom = 1.0F;
        this.projectMoreOpen = false;
        this.layerDeleteOpen = false;
        this.mode = Mode.PROJECT;
        this.showToast(true, trs("gui.loomstudio.project_loaded"),
            trs("gui.loomstudio.project_loaded_detail", project.name(), project.cellCount()));
    }

    /** 按收藏库顺序返回选中的条目；未多选时回退到当前聚焦条目。 */
    private List<BannerLibrary.Entry> selectedEntriesInOrder() {
        List<BannerLibrary.Entry> out = new ArrayList<>();
        for (BannerLibrary.Entry e : this.library.entries()) {
            if (this.selectedLibraryIds.contains(e.id())) {
                out.add(e);
            }
        }
        if (out.isEmpty() && this.selectedLibraryIndex >= 0 && this.selectedLibraryIndex < this.library.entries().size()) {
            out.add(this.library.entries().get(this.selectedLibraryIndex));
        }
        return out;
    }

    private void openSettings() {
        this.settingsIntervalMs = this.config.clickIntervalMs;
        this.settingsKeyboardMode = this.config.keyboardMode;
        this.settingsDefaultCompactRows = this.config.defaultCompactRows;
        this.settingsReturnMode = this.config.returnMode;
        this.settingsCraftOrder = this.config.craftOrder;
        this.settingsPage = 0;
        this.mode = Mode.SETTINGS;
    }

    private void saveSettings() {
        this.config.clickIntervalMs = this.settingsIntervalMs;
        this.config.keyboardMode = this.settingsKeyboardMode;
        this.config.defaultCompactRows = this.settingsDefaultCompactRows;
        this.config.returnMode = this.settingsReturnMode;
        this.config.craftOrder = this.settingsCraftOrder;
        this.config.save();
        this.keyboardMode = this.config.keyboardMode;
        // 与工程「更多」里的显示模式保持同一份配置
        this.projectCompactRows = this.config.defaultCompactRows;
        this.mode = Mode.LOOM;
        this.showToast(true, trs("gui.loomstudio.settings_saved"), trs("gui.loomstudio.click_interval_saved", this.settingsIntervalMs));
    }

    private void setSettingsIntervalFromMouse(double mx) {
        int trackX = this.leftPos + SETTINGS_X + 10;
        double t = (mx - trackX) / (SETTINGS_TRACK_W - 6.0);
        t = Math.max(0.0, Math.min(1.0, t));
        this.settingsIntervalMs = SETTINGS_MIN + (int) Math.round(t * (SETTINGS_MAX - SETTINGS_MIN));
        this.settingsIntervalMs = Math.max(SETTINGS_MIN, Math.min(SETTINGS_MAX, this.settingsIntervalMs));
    }

    private boolean clickColorReplace(double mouseX, double mouseY) {
        int px = this.leftPos + SETTINGS_X;
        int py = this.topPos + SETTINGS_Y;
        if (this.hitCloseButton(px + SETTINGS_W - CLOSE_BTN - 4, py + 4, mouseX, mouseY)) {
            this.colorReplaceOpen = false;
            return true;
        }
        if (this.inButton(mouseX, mouseY, px + 8, py + 15, 84)) {
            this.colorReplaceScopeAll = true;
            return true;
        }
        if (this.inButton(mouseX, mouseY, px + 96, py + 15, 80)) {
            this.colorReplaceScopeAll = false;
            return true;
        }
        int src = this.clickSwatchesCompact(px + 8, py + 49, mouseX, mouseY);
        if (src >= 0) {
            this.colorReplaceSource = src;
            return true;
        }
        int dst = this.clickSwatchesCompact(px + 8, py + 71, mouseX, mouseY);
        if (dst >= 0) {
            this.colorReplaceTarget = dst;
            return true;
        }
        if (this.inButton(mouseX, mouseY, px + 8, py + 93, 52)) {
            this.applyColorReplace();
            return true;
        }
        if (this.inButton(mouseX, mouseY, px + 66, py + 93, 52)) {
            this.colorReplaceOpen = false;
            return true;
        }
        return true;
    }

    private boolean clickModeButton(double mouseX, double mouseY) {
        int y = this.topPos + BUTTON_Y;
        if (mouseY < y || mouseY >= y + BUTTON_H) {
            return false;
        }
        for (Btn b : this.modeButtons()) {
            if (this.inButton(mouseX, mouseY, this.leftPos + b.x(), y, b.w())) {
                this.runAction(b.action());
                return true;
            }
        }
        return false;
    }

    private void runAction(Action action) {
        this.projectMoreOpen = false;
        this.colorReplaceOpen = false;
        this.layerDeleteOpen = false;
        this.layerEditCell = null;
        this.projectDragging = false;
        this.projectDragMoved = false;
        this.projectPendingCell = null;
        this.layerMenuOpen = false;
        switch (action) {
            case OPEN_LIBRARY -> {
                this.mode = Mode.LIBRARY;
                this.selectedLibraryIndex = -1;
                this.selectedLibraryIds.clear();
                this.lastLibraryIndex = -1;
                this.materialsEntry = null;
                this.craftBaseOverride = null;
                this.contextEntry = null;
                this.importTypeOpen = false;
                this.libraryScroll = 0;
            }
            case BACK_TO_LOOM -> {
                this.mode = Mode.LOOM;
                this.stopCraft();
                this.craftBaseOverride = null;
                this.materialsEntry = null;
                this.contextEntry = null;
            }
            case BACK_TO_LIBRARY -> {
                this.mode = Mode.LIBRARY;
                this.craftBaseOverride = null;
            }
            case START_PROJECT -> this.startProjectCraft();
            case SAVE_PROJECT -> this.saveProjectToLibrary();
            case MORE_MENU -> this.projectMoreOpen = !this.projectMoreOpen;
            case RESET_PROJECT -> this.resetProjectAction();
            case SELECT_ALL -> this.selectAllCells();
            case INVERT -> this.invertSelection();
            case COLOR_REPLACE -> {
                this.colorReplaceOpen = true;
                this.colorReplaceSource = -1;
                this.colorReplaceTarget = -1;
                this.colorReplaceScopeAll = true;
            }
        }
    }

    /** 重置：有暂停进度时只清制作进度并保留选中；没有进度时才清完成/选中状态。 */
    private void resetProjectAction() {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        boolean hasProgress = this.projectCraftPaused || this.projectHasSavedProgress();
        this.craftBaseOverride = null;
        this.projectCraftActive = false;
        this.projectCraftPaused = false;
        this.projectPauseRequested = false;
        this.projectCraftRemaining.clear();
        this.projectCraftTotal = 0;
        this.projectCraftHash = "";
        this.clearProjectCraftProgress();
        if (hasProgress) {
            // 只重置制作进度，保留当前选中/反选状态
            this.completedCells.clear();
            this.setStatus(trs("gui.loomstudio.reset_progress_only"));
            return;
        }
        this.completedCells.clear();
        this.selectedCells.clear();
        // 重置后明确“一个都没选”，这样底部选中计数会从 N/N 变为 0/N
        this.selectionExplicit = true;
    }
    /** 全选工程中所有有设计的格子。 */
    private void selectAllCells() {
        if (this.currentProject == null) {
            return;
        }
        this.selectionExplicit = true;
        for (BannerProject.Cell cell : this.currentProject.designs().keySet()) {
            this.selectedCells.add(cell);
        }
    }

    /** 反选工程中所有有设计的格子（已选取消、未选选中）。 */
    private void invertSelection() {
        if (this.currentProject == null) {
            return;
        }
        this.selectionExplicit = true;
        for (BannerProject.Cell cell : this.currentProject.designs().keySet()) {
            if (!this.selectedCells.remove(cell)) {
                this.selectedCells.add(cell);
            }
        }
    }

    /** 停止当前自动制作队列。 */
    private void stopCraft() {
        if (this.projectCraftActive) {
            // 工程制作中按取消/回溯：先暂停并保存进度，避免整批白做
            this.pauseProjectCraft(false);
            return;
        }
        this.craftQueue.clear();
        this.instantRetry = 0;
        this.crafting = false;
        this.craftTarget = null;
        this.libraryCrafting = false;
    }

    /** 在织布界面底部显示状态/错误提示（深灰字），便于识别。 */
    private void setStatus(String msg) {
        this.statusMessage = msg;
        LOGGER.info("[LoomStudio] {}", msg);
    }

    private boolean inButton(double mx, double my, int x, int y, int w) {
        return this.inButton(mx, my, x, y, w, BUTTON_H);
    }

    private boolean inButton(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int libraryMaxRows() {
        return Math.max(1, (LIB_BOTTOM - LIB_LIST_Y) / LIB_ROW_H);
    }

    private int libraryMaxScroll() {
        return Math.max(0, this.library.entries().size() - this.libraryMaxRows());
    }

    private int libraryIndexAt(double mouseX, double mouseY) {
        if (mouseX < this.leftPos + LIB_LIST_X || mouseX >= this.leftPos + LIB_LIST_RIGHT) {
            return -1;
        }
        int relY = (int) (mouseY - (this.topPos + LIB_LIST_Y));
        if (relY < 0) {
            return -1;
        }
        int row = relY / LIB_ROW_H;
        if (row >= this.libraryMaxRows()) {
            return -1;
        }
        int idx = this.libraryScroll + row;
        if (idx < 0 || idx >= this.library.entries().size()) {
            return -1;
        }
        return idx;
    }

    private boolean clickLibrary(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        List<BannerLibrary.Entry> entries = this.library.entries();

        // 右上角红色小叉：返回织布
        int closeX = this.leftPos + PANEL_RIGHT - CLOSE_BTN - 4;
        int closeY = this.topPos + PANEL_Y + 4;
        if (this.hitCloseButton(closeX, closeY, mouseX, mouseY)) {
            this.runAction(Action.BACK_TO_LOOM);
            return true;
        }

        // 顶部按钮行
        int by = this.topPos + LIB_BTN_Y;
        int bx = this.leftPos + LIB_BTN_X0;
        if (this.inButton(mouseX, mouseY, bx, by, LIB_BTN_W)) {
            this.openProjectFromLibrary();
            return true;
        }
        if (this.inButton(mouseX, mouseY, bx + (LIB_BTN_W + LIB_BTN_GAP), by, LIB_BTN_W)) {
            MaterialHud.hide();
        PlacementAssistHud.disable();
            this.importTypeOpen = true;
            return true;
        }
        if (this.inButton(mouseX, mouseY, bx + 2 * (LIB_BTN_W + LIB_BTN_GAP), by, LIB_BTN_W)) {
            this.beginExportSelection();
            return true;
        }
        if (this.inButton(mouseX, mouseY, bx + 3 * (LIB_BTN_W + LIB_BTN_GAP), by, LIB_BTN_W)) {
            this.saveCurrentBanner();
            return true;
        }
        if (this.inButton(mouseX, mouseY, bx + 4 * (LIB_BTN_W + LIB_BTN_GAP), by, LIB_BTN_W)) {
            this.cycleLibrarySort();
            return true;
        }

        int px = this.leftPos + LIB_PREVIEW_X;
        int hy = this.topPos + LIB_PREVIEW_Y + LIB_PREVIEW_H + 2;
        if (this.selectedLibraryIndex >= 0 && this.selectedLibraryIndex < entries.size()
            && entries.get(this.selectedLibraryIndex).design() != null
            && mouseX >= px && mouseX < px + LIB_PREVIEW_W && mouseY >= hy && mouseY < hy + 12) {
            this.cycleBaseOverride();
            return true;
        }

        int idx = this.libraryIndexAt(mouseX, mouseY);
        if (idx >= 0) {
            if (doubleClick) {
                // 双击打开制作界面（工程编辑器）
                this.selectEntry(entries.get(idx));
                this.editEntry(entries.get(idx));
                return true;
            }
            this.selectLibraryEntry(idx, entries.get(idx).id(), event.hasControlDown(), event.hasShiftDown());
            return true;
        }
        return false;
    }

    /** 右键收藏条目弹出右键菜单。 */
    private boolean rightClickLibrary(double mouseX, double mouseY) {
        int idx = this.libraryIndexAt(mouseX, mouseY);
        if (idx >= 0) {
            this.contextEntry = this.library.entries().get(idx);
            this.contextX = (int) mouseX;
            this.contextY = (int) mouseY;
            return true;
        }
        return false;
    }

    /** 收藏库多选：单击选中、Ctrl+单击切换、Shift+单击范围选择。 */
    private void selectLibraryEntry(int index, String id, boolean ctrl, boolean shift) {
        if (index != this.selectedLibraryIndex) {
            this.craftBaseOverride = null;
        }
        if (ctrl) {
            if (!this.selectedLibraryIds.remove(id)) {
                this.selectedLibraryIds.add(id);
            }
            this.lastLibraryIndex = index;
        } else if (shift && this.lastLibraryIndex >= 0) {
            this.selectedLibraryIds.clear();
            int start = Math.min(this.lastLibraryIndex, index);
            int end = Math.max(this.lastLibraryIndex, index);
            List<BannerLibrary.Entry> entries = this.library.entries();
            for (int j = start; j <= end && j < entries.size(); j++) {
                this.selectedLibraryIds.add(entries.get(j).id());
            }
        } else {
            this.selectedLibraryIds.clear();
            this.selectedLibraryIds.add(id);
            this.lastLibraryIndex = index;
        }
        this.selectedLibraryIndex = index;
    }

    /** 循环切换起始底色覆盖（默认 → 白 → … → 黑 → 默认）。 */
    private void cycleBaseOverride() {
        if (this.craftBaseOverride == null) {
            this.craftBaseOverride = BannerColor.WHITE;
        } else if (this.craftBaseOverride.getId() >= 15) {
            this.craftBaseOverride = null;
        } else {
            this.craftBaseOverride = BannerColor.fromId(this.craftBaseOverride.getId() + 1);
        }
    }

    /** 点击工程网格格子切换选中（用于选择性制作）。 */
    private void startLibraryCraft(List<BannerDesign> designs) {
        int overSix = countUncraftable(designs);
        if (overSix > 0) {
            this.showMessage(trs("gui.loomstudio.craft_failed"),
                trs("gui.loomstudio.too_many_layers_craft_blocked", overSix));
            return;
        }
        this.dyeOriginSlot = -1;
        this.patternOriginSlot = -1;
        this.craftQueue.clear();
        this.instantRetry = 0;
        this.pendingBaseOk = true;
        this.crafting = true;
        this.libraryCrafting = true;
        this.craftTarget = null;
        for (BannerDesign d : designs) {
            BannerColor base = this.craftBaseOverride != null ? this.craftBaseOverride : d.baseColor();
            this.craftQueue.add(() -> this.ensureBaseBanner(base));
            for (PatternLayer layer : d.layers()) {
                int idx = this.gridIndexByModernId(MappingTable.PATTERN_MODERN_ID[layer.patternId()]);
                if (idx >= 0) {
                    DyeColor dye = DyeColor.byId(layer.colorId());
                    this.craftQueue.add(() -> this.selectPatternByIndex(idx, dye));
                }
            }
        }
        this.craftQueue.add(this::collectBanner);
        this.craftQueue.add(this::finalizeCraft);
        this.mode = Mode.LOOM;
        this.nextCraftTime = System.currentTimeMillis();
    }

    private void deleteSelected() {
        if (this.selectedLibraryIndex < 0 || this.selectedLibraryIndex >= this.library.entries().size()) {
            return;
        }
        BannerLibrary.Entry entry = this.library.entries().get(this.selectedLibraryIndex);
        String name = entry.name();
        this.library.remove(entry.id());
        this.selectedLibraryIds.remove(entry.id());
        try {
            this.library.save();
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.delete_failed"), e.getMessage());
        }
        this.selectedLibraryIndex = -1;
        this.lastLibraryIndex = -1;
        this.libraryScroll = Math.max(0, Math.min(this.libraryScroll, this.libraryMaxScroll()));
        this.showToast(true, trs("gui.loomstudio.deleted"), name);
    }

    private boolean clickPalette(double mouseX, double mouseY) {
        for (int i = 0; i < DYE_ORDER.length; i++) {
            int x = this.leftPos + DYE_X + (i % DYE_COLS) * (DYE_SIZE + DYE_GAP);
            int y = this.topPos + DYE_Y + (i / DYE_COLS) * (DYE_SIZE + DYE_GAP);
            if (mouseX >= x && mouseY >= y && mouseX < x + DYE_SIZE && mouseY < y + DYE_SIZE) {
                LOGGER.info("[LoomStudio] palette hit color={}", DYE_ORDER[i]);
                return this.selectDye(DYE_ORDER[i]);
            }
        }
        return false;
    }

    private boolean clickPattern(double mouseX, double mouseY) {
        int x = this.leftPos + PAT_X;
        int y = this.topPos + PAT_Y;
        for (int i = 0; i < PAT_ROWS * PAT_COLS; i++) {
            int cx = x + (i % PAT_COLS) * (PAT_SIZE + PAT_GAP);
            int cy = y + (i / PAT_COLS) * (PAT_SIZE + PAT_GAP);
            if (mouseX >= cx && mouseY >= cy && mouseX < cx + PAT_SIZE && mouseY < cy + PAT_SIZE) {
                Holder<BannerPattern> pattern = this.gridPatterns.get(i);
                if (pattern == null || !this.isPatternUsable(pattern)) {
                    return false;
                }
                return this.selectPatternByIndex(i);
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.detailsScrollbarDragging) {
            this.scrollDetailsFromMouse(event.y());
            return true;
        }
        if (this.dictionaryOpen) {
            return this.dictSearchBox.mouseDragged(event, dx, dy);
        }
        if (this.renaming) {
            return this.renameBox.mouseDragged(event, dx, dy);
        }
        if (this.projectDragging && this.mode == Mode.PROJECT) {
            double moveX = event.x() - this.projectPressX;
            double moveY = event.y() - this.projectPressY;
            if (Math.abs(moveX) > 2 || Math.abs(moveY) > 2) {
                this.projectDragMoved = true;
            }
            if (this.projectDragMoved) {
                this.projectScrollX = this.projectDragOrigScrollX - (int) Math.round(moveX);
                this.projectScrollY = this.projectDragOrigScrollY - (int) Math.round(moveY);
                this.clampProjectScroll();
            }
            return true;
        }
        if (this.settingsDraggingSlider) {
            this.setSettingsIntervalFromMouse(event.x());
            return true;
        }
        if (this.libraryScrollbarDragging) {
            this.scrollLibraryFromMouse(event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.mouseDown = false;
        this.settingsDraggingSlider = false;
        this.libraryScrollbarDragging = false;
        this.detailsScrollbarDragging = false;
        if (this.projectDragging) {
            boolean moved = this.projectDragMoved;
            BannerProject.Cell cell = this.projectPendingCell;
            this.projectDragging = false;
            this.projectDragMoved = false;
            this.projectPendingCell = null;
            if (!moved && cell != null && this.mode == Mode.PROJECT && this.currentProject != null
                && this.currentProject.designAt(cell.row(), cell.col()) != null) {
                this.selectionExplicit = true;
                if (event.hasShiftDown() && this.lastSelectedCell != null) {
                    // Shift+单击：从上次点击的格子到当前格子做矩形区间选择
                    this.selectedCells.clear();
                    int r0 = Math.min(this.lastSelectedCell.row(), cell.row());
                    int r1 = Math.max(this.lastSelectedCell.row(), cell.row());
                    int c0 = Math.min(this.lastSelectedCell.col(), cell.col());
                    int c1 = Math.max(this.lastSelectedCell.col(), cell.col());
                    for (int r = r0; r <= r1; r++) {
                        for (int c = c0; c <= c1; c++) {
                            BannerProject.Cell inRange = new BannerProject.Cell(r, c);
                            if (this.currentProject.designAt(r, c) != null) {
                                this.selectedCells.add(inRange);
                            }
                        }
                    }
                    this.lastSelectedCell = cell;
                } else if (!this.selectedCells.remove(cell)) {
                    this.selectedCells.add(cell);
                    this.lastSelectedCell = cell;
                } else if (cell.equals(this.lastSelectedCell)) {
                    this.lastSelectedCell = this.selectedCells.isEmpty()
                        ? null : this.selectedCells.iterator().next();
                }
                if (PlacementAssistHud.isActive()) {
                    this.enablePlacementAssistAtTarget();
                }
            }
            return true;
        }
        if (this.dictionaryOpen) {
            return this.dictSearchBox.mouseReleased(event);
        }
        if (this.renaming) {
            return this.renameBox.mouseReleased(event);
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.materialsEntry != null) {
            int max = this.detailsMaxScroll();
            this.detailsScroll = Math.max(0, Math.min(max, this.detailsScroll - (int) scrollY));
            return true;
        }
        if (this.layerDeleteOpen) {
            this.layerDeleteScroll = Math.max(0,
                Math.min(this.layerDeleteMaxScroll(), this.layerDeleteScroll - (int) scrollY));
            return true;
        }
        if (this.filePickerOpen) {
            this.pickerScroll = Math.max(0, Math.min(this.pickerMaxScroll(), this.pickerScroll - (int) scrollY));
            return true;
        }
        if (this.mode == Mode.LIBRARY && this.contextEntry == null
            && mouseX >= this.leftPos + LIB_LIST_X && mouseX < this.leftPos + LIB_LIST_RIGHT + 4) {
            this.libraryScroll = Math.max(0, Math.min(this.libraryMaxScroll(), this.libraryScroll - (int) scrollY));
            return true;
        }
        if (this.mode == Mode.PROJECT && this.currentProject != null
            && mouseX >= this.leftPos + PANEL_X && mouseX < this.leftPos + PANEL_RIGHT
            && mouseY >= this.topPos + PANEL_Y && mouseY < this.topPos + PANEL_BOTTOM) {
            // 滚轮缩放（以鼠标位置为中心），像看图一样
            float factor = scrollY > 0 ? 1.15F : (scrollY < 0 ? 1.0F / 1.15F : 1.0F);
            this.zoomProjectAround(mouseX, mouseY, this.projectZoom * factor);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ------------------------------------------------------------------
    // 键盘模式 / 文本输入
    // ------------------------------------------------------------------

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.renaming) {
            if (event.key() == InputConstants.KEY_RETURN) {
                this.confirmRename();
                return true;
            }
            if (event.key() == InputConstants.KEY_ESCAPE) {
                this.cancelRename();
                return true;
            }
            // 其余按键（字符输入、Backspace、方向键、Ctrl+A 等）交给聚焦的 EditBox
            return super.keyPressed(event);
        }
        if (event.isEscape()) {
            if (this.messageOpen) {
                this.messageOpen = false;
                return true;
            }
            if (this.layerMenuOpen) {
                this.layerMenuOpen = false;
                return true;
            }
            if (this.dictionaryOpen) {
                this.closeDictionary();
                return true;
            }
            if (this.projectCraftActive) {
                this.requestProjectPause();
                return true;
            }
            if (this.crafting) {
                this.stopCraft();
                return true;
            }
            if (this.projectMoreOpen) {
                this.projectMoreOpen = false;
                return true;
            }
            if (this.layerDeleteOpen) {
                this.layerDeleteOpen = false;
                this.layerEditCell = null;
                return true;
            }
            if (this.filePickerOpen) {
                this.filePickerOpen = false;
                return true;
            }
            if (this.projectionExportOpen) {
                this.projectionExportOpen = false;
                return true;
            }
            if (this.exportUiOpen) {
                this.exportUiOpen = false;
                return true;
            }
            if (this.contextEntry != null) {
                this.contextEntry = null;
                return true;
            }
            if (this.mode == Mode.SETTINGS) {
                this.mode = Mode.LOOM;
                return true;
            }
            if (this.importTypeOpen) {
                this.importTypeOpen = false;
                return true;
            }
            if (this.materialsEntry != null) {
                this.materialsEntry = null;
                this.detailsScrollbarDragging = false;
                return true;
            }
            if (this.colorReplaceOpen) {
                this.colorReplaceOpen = false;
                return true;
            }
            if (this.pendingImport != null) {
                this.pendingImport = null;
                return true;
            }
        }
        if (this.mode == Mode.PROJECT && this.currentProject != null) {
            if (event.key() == InputConstants.KEY_A && event.hasControlDown()) {
                this.selectAllCells();
                return true;
            }
            if (event.key() == InputConstants.KEY_I && event.hasControlDown()) {
                this.invertSelection();
                return true;
            }
        }
        if (this.keyboardMode && this.mode == Mode.LOOM && !this.crafting) {
            int key = event.key();
            long now = System.currentTimeMillis();
            // 染料键：Ctrl + 单键（16 键对应色板顺序）
            if (event.hasControlDown()) {
                for (int i = 0; i < COLOR_KEYS.length; i++) {
                    if (key == COLOR_KEYS[i]) {
                        int debounceKey = key | 0x20000;
                        if (this.isDebounced(debounceKey, now)) {
                            return true;
                        }
                        this.markKey(debounceKey, now);
                        return this.selectDye(DYE_ORDER[i]);
                    }
                }
            }
            // 图案键：Shift 层优先（格子 32-47；末尾空位也预先绑定，等以后新增图案）
            if (event.hasShiftDown()) {
                for (int i = 0; i < PATTERN_SHIFT_KEYS.length; i++) {
                    if (key == PATTERN_SHIFT_KEYS[i]) {
                        int debounceKey = key | 0x10000;
                        if (this.isDebounced(debounceKey, now)) {
                            return true;
                        }
                        this.markKey(debounceKey, now);
                        int index = PATTERN_SHIFT_BASE + i;
                        if (index < this.gridPatterns.size() && this.gridPatterns.get(index) != null) {
                            return this.selectPatternByIndex(index);
                        }
                        return true;
                    }
                }
            }
            // 图案键：基础层（格子 0-31）
            for (int i = 0; i < PATTERN_KEYS.length; i++) {
                if (key == PATTERN_KEYS[i]) {
                    if (this.isDebounced(key, now)) {
                        return true;
                    }
                    this.markKey(key, now);
                    return this.selectPatternByIndex(i);
                }
            }
        }
        return super.keyPressed(event);
    }

    private boolean isDebounced(int key, long now) {
        return key == this.lastKey && now - this.lastKeyTime < KEY_DEBOUNCE_MS;
    }

    private void markKey(int key, long now) {
        this.lastKey = key;
        this.lastKeyTime = now;
    }

    // ------------------------------------------------------------------
    // 交互逻辑（自动制作引擎，保持不变）
    // ------------------------------------------------------------------

    private boolean selectDye(DyeColor dyeColor) {
        this.selectedDye = dyeColor;
        Slot dyeSlot = this.menu.getDyeSlot();
        ItemStack dyeStack = dyeSlot.getItem();
        if (!dyeStack.isEmpty() && dyeStack.get(DataComponents.DYE) == dyeColor) {
            return true;
        }
        int invSlot = this.findDyeSlot(dyeColor);
        // 先把染料槽里的旧染料放回它原来的背包位置，再放入新染料
        if (!dyeStack.isEmpty()) {
            this.returnSlotToOrigin(dyeSlot.index, this.dyeOriginSlot);
            this.dyeOriginSlot = -1;
        }
        if (invSlot >= 0) {
            this.dyeOriginSlot = invSlot;
            this.minecraft.gameMode.handleContainerInput(
                this.menu.containerId, invSlot, 0, ContainerInput.PICKUP, this.minecraft.player);
            this.minecraft.gameMode.handleContainerInput(
                this.menu.containerId, dyeSlot.index, 0, ContainerInput.PICKUP, this.minecraft.player);
        }
        return true;
    }

    private boolean selectPatternByIndex(int index) {
        this.pendingBaseOk = true;
        return this.selectPatternByIndex(index, this.selectedDye);
    }

    private boolean selectPatternByIndex(int index, DyeColor dyeColor) {
        if (index < 0 || index >= this.gridPatterns.size() || this.gridPatterns.get(index) == null || this.hasMaxPatterns) {
            return false;
        }
        if (!this.pendingBaseOk) {
            return false;
        }
        Holder<BannerPattern> target = this.gridPatterns.get(index);
        this.selectedDye = dyeColor;
        this.selectedPatternIndex = index;

        // 1. 确保染料槽有 1 个目标色染料：异色先移回背包，再拆 1 个放入，避免残留整叠
        Slot dyeSlot = this.menu.getDyeSlot();
        ItemStack curDye = dyeSlot.getItem();
        if (!curDye.isEmpty() && curDye.get(DataComponents.DYE) == dyeColor) {
            // 已是目标色染料，无需处理
        } else {
            int invDye = this.findDyeSlot(dyeColor);
            if (invDye < 0) {
                this.setStatus(trs("gui.loomstudio.missing_dye_status", this.colorName(dyeColor)));
                return false;
            }
            if (!curDye.isEmpty()) {
                this.returnSlotToOrigin(dyeSlot.index, this.dyeOriginSlot);
                this.dyeOriginSlot = -1;
            }
            this.splitOneDyeIntoSlot(invDye, dyeSlot.index);
        }

        // 2. 图案物品槽：需要物品则放入；不需要物品但槽里有物品则移出
        Slot patternSlot = this.menu.getPatternSlot();
        if (target.is(net.minecraft.tags.BannerPatternTags.NO_ITEM_REQUIRED)) {
            if (patternSlot.hasItem()) {
                this.returnSlotToOrigin(patternSlot.index, this.patternOriginSlot);
                this.patternOriginSlot = -1;
            }
        } else {
            int invPattern = this.findPatternSlot(target);
            if (invPattern < 0) {
                this.setStatus(trs("gui.loomstudio.missing_pattern_status", this.patternName(target)));
                return false;
            }
            if (invPattern != patternSlot.index) {
                // 旧图案物品先回原槽，再放入新图案物品；不再用交换，避免旧物品被换到新物品的位置
                if (patternSlot.hasItem()) {
                    this.returnSlotToOrigin(patternSlot.index, this.patternOriginSlot);
                    this.patternOriginSlot = -1;
                }
                this.patternOriginSlot = invPattern;
                this.minecraft.gameMode.handleContainerInput(
                    this.menu.containerId, invPattern, 0, ContainerInput.PICKUP, this.minecraft.player);
                this.minecraft.gameMode.handleContainerInput(
                    this.menu.containerId, patternSlot.index, 0, ContainerInput.PICKUP, this.minecraft.player);
            }
        }

        // 3. 选图案（延后一个间隔，等槽位状态同步后再算可选列表下标）
        this.craftQueue.addFirst(() -> this.doSelectPattern(index, target));
        long t = System.currentTimeMillis() + this.config.clickIntervalMs;
        if (t > this.nextCraftTime) {
            this.nextCraftTime = t;
        }
        return true;
    }

    private void doSelectPattern(int index, Holder<BannerPattern> target) {
        List<Holder<BannerPattern>> selectable = this.menu.getSelectablePatterns();
        int handlerIndex = -1;
        for (int i = 0; i < selectable.size(); i++) {
            if (selectable.get(i).equals(target)) {
                handlerIndex = i;
                break;
            }
        }
        if (handlerIndex < 0) {
            return;
        }
        this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_LOOM_SELECT_PATTERN, 1.0F));
        this.menu.clickMenuButton(this.minecraft.player, handlerIndex);
        this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, handlerIndex);
        this.enqueueInstantComplete();
    }

    private void enqueueInstantComplete() {
        this.craftQueue.addFirst(this::takeResult);
        long t = System.currentTimeMillis() + this.config.clickIntervalMs;
        if (t > this.nextCraftTime) {
            this.nextCraftTime = t;
        }
    }

    private void takeResult() {
        if (!this.menu.getResultSlot().hasItem()) {
            if (this.instantRetry++ < 12) {
                this.craftQueue.addFirst(this::takeResult);
            } else {
                this.instantRetry = 0;
            }
            return;
        }
        this.instantRetry = 0;
        LOGGER.info("[LoomStudio] takeResult ok");
        this.minecraft.gameMode.handleContainerInput(
            this.menu.containerId, this.menu.getResultSlot().index, 0, ContainerInput.PICKUP, this.minecraft.player);
        this.craftQueue.addFirst(this::putBackResult);
    }

    private void putBackResult() {
        if (this.menu.getCarried().isEmpty()) {
            if (this.instantRetry++ < 12) {
                this.craftQueue.addFirst(
                    this.menu.getResultSlot().hasItem() ? this::takeResult : this::putBackResult);
            } else {
                this.instantRetry = 0;
            }
            return;
        }
        Slot bannerSlot = this.menu.getBannerSlot();
        if (bannerSlot.hasItem()) {
            // 旗帜槽里的旧旗帜先 QUICK_MOVE 回背包，避免 PICKUP 交换后旧旗帜留在光标、绘制下一层时又被放回
            this.minecraft.gameMode.handleContainerInput(
                this.menu.containerId, bannerSlot.index, 0, ContainerInput.QUICK_MOVE, this.minecraft.player);
            if (this.instantRetry++ < 12) {
                this.craftQueue.addFirst(this::putBackResult);
            } else {
                this.instantRetry = 0;
            }
            return;
        }
        this.instantRetry = 0;
        LOGGER.info("[LoomStudio] putBackResult ok");
        this.minecraft.gameMode.handleContainerInput(
            this.menu.containerId, bannerSlot.index, 0, ContainerInput.PICKUP, this.minecraft.player);
    }

    private int findDyeSlot(DyeColor dyeColor) {
        for (Slot slot : this.menu.slots) {
            if (slot.container == this.minecraft.player.getInventory() || slot == this.menu.getDyeSlot()) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && stack.get(DataComponents.DYE) == dyeColor) {
                    return slot.index;
                }
            }
        }
        return -1;
    }

    private int findPatternSlot(Holder<BannerPattern> pattern) {
        for (Slot slot : this.menu.slots) {
            if (slot.container == this.minecraft.player.getInventory() || slot == this.menu.getPatternSlot()) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && stack.get(DataComponents.PROVIDES_BANNER_PATTERNS) != null) {
                    for (Holder<BannerPattern> provided : stack.get(DataComponents.PROVIDES_BANNER_PATTERNS)) {
                        if (provided.equals(pattern)) {
                            return slot.index;
                        }
                    }
                }
            }
        }
        return -1;
    }

    private void swapSlots(int origin, int target) {
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, origin, 0, ContainerInput.PICKUP, this.minecraft.player);
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, target, 0, ContainerInput.PICKUP, this.minecraft.player);
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, origin, 0, ContainerInput.PICKUP, this.minecraft.player);
    }

    /** 从背包堆叠里拆 1 个染料放进染料槽（保证槽里只有 1 个，避免残留整叠）。 */
    private void splitOneDyeIntoSlot(int invSlot, int dyeSlotIndex) {
        this.dyeOriginSlot = invSlot;
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, invSlot, 0, ContainerInput.PICKUP, this.minecraft.player);
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, dyeSlotIndex, 1, ContainerInput.PICKUP, this.minecraft.player);
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, invSlot, 0, ContainerInput.PICKUP, this.minecraft.player);
    }

    // ------------------------------------------------------------------
    // 收藏库 / 自动制作（M3）
    // ------------------------------------------------------------------

    @Override
    protected void containerTick() {
        super.containerTick();
        if (!this.craftQueue.isEmpty() && System.currentTimeMillis() >= this.nextCraftTime) {
            Runnable action = this.craftQueue.poll();
            action.run();
            this.nextCraftTime = System.currentTimeMillis() + this.config.clickIntervalMs;
        } else if (this.projectCraftActive && this.craftQueue.isEmpty()) {
            // 队列异常中断（例如槽位被占/材料被移走）：暂停并保存进度，而不是悄悄结束
            this.pauseProjectCraft(false);
        } else if (this.crafting && this.craftQueue.isEmpty()) {
            this.crafting = false;
            this.craftTarget = null;
            this.libraryCrafting = false;
            this.setStatus(trs("gui.loomstudio.craft_done"));
        }
    }

    private void saveCurrentBanner() {
        ItemStack banner = this.menu.getBannerSlot().getItem();
        BannerDesign design = this.bannerStackToDesign(banner);
        if (design == null) {
            this.showToast(false, trs("gui.loomstudio.save_failed"), trs("gui.loomstudio.banner_slot_empty"));
            return;
        }
        String name = this.uniqueLibraryName(trs("gui.loomstudio.default_banner_name", this.library.entries().size() + 1));
        this.library.add(name, design);
        try {
            this.library.save();
            this.showToast(true, trs("gui.loomstudio.saved"), name);
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.save_failed"), e.getMessage());
        }
    }

    /** 生成不重复的收藏名称：重名时按电脑文件夹方式追加 " (2)"、"(3)"… */
    private String uniqueLibraryName(String base) {
        String name = base == null ? "" : base.trim();
        if (name.isEmpty()) {
            name = trs("gui.loomstudio.unnamed_entry");
        }
        if (!this.libraryNameExists(name, null)) {
            return name;
        }
        int i = 2;
        while (this.libraryNameExists(name + " (" + i + ")", null)) {
            i++;
        }
        return name + " (" + i + ")";
    }

    /** 收藏库是否已有同名条目（大小写不敏感；exceptId 用于重命名时排除自身）。 */
    private boolean libraryNameExists(String name, String exceptId) {
        for (BannerLibrary.Entry e : this.library.entries()) {
            if (exceptId != null && exceptId.equals(e.id())) {
                continue;
            }
            if (e.name().equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // 导出：界面 + 写文件 / 复制代码
    // ------------------------------------------------------------------

    /** 打开导出界面：优先用多选条目，其次当前聚焦条目。 */
    private void beginExportSelection() {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        List<BannerLibrary.Entry> sel = new ArrayList<>();
        for (BannerLibrary.Entry e : this.library.entries()) {
            if (this.selectedLibraryIds.contains(e.id())) {
                sel.add(e);
            }
        }
        if (sel.isEmpty() && this.selectedLibraryIndex >= 0 && this.selectedLibraryIndex < this.library.entries().size()) {
            sel.add(this.library.entries().get(this.selectedLibraryIndex));
        }
        if (sel.isEmpty()) {
            this.showToast(false, trs("gui.loomstudio.export_failed"), trs("gui.loomstudio.no_selection"));
            return;
        }
        this.exportEntries = sel;
        this.exportUiOpen = true;
    }

    /** 右键「导出」：直接针对该条目打开导出界面。 */
    private void beginExportEntry(BannerLibrary.Entry e) {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        this.exportEntries = List.of(e);
        this.exportUiOpen = true;
    }

    private String buildBannerExportText() {
        StringBuilder sb = new StringBuilder();
        for (BannerLibrary.Entry e : this.exportEntries) {
            if (e.isProject() && e.project() != null) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(this.projectToBannerLine(e.project()));
            } else {
                for (BannerDesign d : e.designs()) {
                    if (sb.length() > 0) {
                        sb.append('\n');
                    }
                    sb.append(this.toBannerLine(e.name(), d));
                }
            }
        }
        return sb.toString();
    }

    private void exportAsBanner() {
        this.writeExportFile(this.buildBannerExportText(), ".banner");
    }

    /** Loombook 单旗帜 JSON（工程会被拍平成逐面旗帜，不保留网格）。 */
    private void exportAsLoombookJson() {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (BannerLibrary.Entry e : this.exportEntries) {
            for (BannerDesign d : e.designs()) {
                if (!first) {
                    sb.append(',');
                }
                sb.append(this.toLoombookJson(d));
                first = false;
            }
        }
        sb.append(']');
        this.writeExportFile(sb.toString(), ".loombook.json");
    }

    /** LoomStudio 无损工程 JSON：保留单旗/工程类型、名称、行列与空位。 */
    private void exportAsLoomStudioJson() {
        this.writeExportFile(LoomStudioJson.write(this.exportEntries), ".loomstudio.json");
    }

    /** 复制 .banner 编码（与文件导出同格式，多旗帜工程的网格不会丢失）。 */
    private void exportCopyBanner() {
        String text = this.buildBannerExportText();
        this.minecraft.keyboardHandler.setClipboard(text);
        this.showToast(true, trs("gui.loomstudio.copied_banner"),
            trs("gui.loomstudio.banners_total", this.exportEntries.size()));
        this.exportUiOpen = false;
    }

    /** 复制 Banner Writer code（逐面旗帜；工程网格不保留）。 */
    private void exportCopyCode() {
        StringBuilder sb = new StringBuilder();
        for (BannerLibrary.Entry e : this.exportEntries) {
            for (BannerDesign d : e.designs()) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(d.toBannerCode());
            }
        }
        this.minecraft.keyboardHandler.setClipboard(sb.toString());
        this.showToast(true, trs("gui.loomstudio.copied_code"),
            trs("gui.loomstudio.banners_total", this.exportEntries.size()));
        this.exportUiOpen = false;
    }

    /** 复制 /give 命令：MBD 风格，每 27 面旗帜装一箱，位置写入 custom_name（行_列）。 */
    private void exportCopyGive() {
        GiveCommandExport.Result result = GiveCommandExport.generate(this.exportEntries);
        if (result.text().isEmpty()) {
            this.showToast(false, trs("gui.loomstudio.export_failed"), trs("gui.loomstudio.entry_empty"));
            return;
        }
        this.minecraft.keyboardHandler.setClipboard(result.text());
        int maxLength = 0;
        for (String command : result.text().split("\\n_{10,}\\n")) {
            maxLength = Math.max(maxLength, command.length());
        }
        String detail = maxLength > 256
            ? trs("gui.loomstudio.give_too_long", result.commands(), result.banners(), maxLength)
            : trs("gui.loomstudio.give_command_count", result.commands(), result.banners());
        this.showToast(true, trs("gui.loomstudio.copied_give"), detail);
        this.exportUiOpen = false;
    }

    /** 写到「游戏目录/loomstudio/export/」下，文件名自动生成，完整路径在 toast 里显示。 */
    private void writeExportFile(String content, String ext) {
        try {
            Path dir = this.minecraft.gameDirectory.toPath().resolve("loomstudio").resolve("export");
            Files.createDirectories(dir);
            String base = this.sanitizeFileBase(this.exportEntries.get(0).name());
            Path file = dir.resolve(base + ext);
            int suffix = 2;
            while (Files.exists(file)) {
                file = dir.resolve(base + " (" + suffix + ")" + ext);
                suffix++;
            }
            Files.writeString(file, content, StandardCharsets.UTF_8);
            this.showToast(true, trs("gui.loomstudio.export_success"), trs("gui.loomstudio.exported_file", file.toString()));
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.export_failed"), e.getMessage());
        }
        this.exportUiOpen = false;
    }

    private String sanitizeFileBase(String name) {
        String s = name == null ? "" : name.trim().replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
        if (s.isEmpty()) {
            s = "loomstudio";
        }
        return s.length() > 40 ? s.substring(0, 40) : s;
    }

    private String projectToBannerLine(BannerProject p) {
        StringBuilder sb = new StringBuilder();
        sb.append(safeBannerName(p.name()))
            .append(',').append(p.rows()).append(',').append(p.cols());
        for (var e : p.designs().entrySet()) {
            BannerProject.Cell cell = e.getKey();
            BannerDesign d = e.getValue();
            sb.append(',').append(cell.row()).append(':').append(cell.col()).append(':').append(d.baseColor().getId());
            for (PatternLayer layer : d.layers()) {
                sb.append(':').append(layer.patternId()).append(':').append(layer.colorId());
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // 导入：游戏内文件选择器 + 剪贴板
    // ------------------------------------------------------------------

    private void openFilePicker(String kind) {
        this.pickerKind = kind == null ? "" : kind;
        this.pickerFilter = switch (this.pickerKind) {
            case "banner" -> ".banner";
            case "litematic" -> ".litematic";
            default -> ".json";
        };
        this.pickerLabel = switch (this.pickerKind) {
            case "banner" -> ".banner";
            case "loombook" -> "Loombook JSON";
            case "loomstudio" -> trs("gui.loomstudio.import_loomstudio");
            case "litematic" -> "Litematica";
            default -> "";
        };
        this.filePickerOpen = true;
        this.importTypeOpen = false;
        this.pendingImport = null;
        Path home = Path.of(System.getProperty("user.home", "."));
        Path downloads = home.resolve("Downloads");
        this.loadPickerDir(Files.isDirectory(downloads) ? downloads : home);
    }

    private void loadPickerDir(Path dir) {
        this.pickerDir = dir.toAbsolutePath().normalize();
        this.pickerEntries.clear();
        this.pickerScroll = 0;
        this.pickerSelected = -1;
        try (var stream = Files.list(this.pickerDir)) {
            List<Path> dirs = new ArrayList<>();
            List<Path> files = new ArrayList<>();
            stream.forEach(p -> {
                if (Files.isDirectory(p)) {
                    dirs.add(p);
                } else if (this.pickerFilter == null
                    || p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(this.pickerFilter)) {
                    files.add(p);
                }
            });
            dirs.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT)));
            files.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT)));
            this.pickerEntries.addAll(dirs);
            this.pickerEntries.addAll(files);
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.import_failed"), e.getMessage());
        }
    }

    private int pickerMaxRows() {
        return 4;
    }

    private int pickerMaxScroll() {
        return Math.max(0, this.pickerEntries.size() - this.pickerMaxRows());
    }

    private void filePickerUp() {
        if (this.pickerDir == null) {
            return;
        }
        if (this.pickerDir.getParent() != null) {
            this.loadPickerDir(this.pickerDir.getParent());
        } else {
            // 盘符根目录再往上 → 回到「此电脑（盘符列表）」
            this.loadPickerRoots();
        }
    }

    /** 「此电脑」视图：列出所有盘符；进入某个盘后不再混入其他盘符。 */
    private void loadPickerRoots() {
        this.pickerDir = null;
        this.pickerEntries.clear();
        this.pickerScroll = 0;
        this.pickerSelected = -1;
        for (java.io.File root : java.io.File.listRoots()) {
            Path path = root.toPath().toAbsolutePath().normalize();
            if (Files.isDirectory(path)) {
                this.pickerEntries.add(path);
            }
        }
        this.pickerEntries.sort(Comparator.comparing(Path::toString));
    }

    /** 尝试用系统资源管理器（AWT 文件对话框）选文件；失败/取消时保留内置浏览器。 */
    private void importSelectedFile() {
        if (this.pickerSelected < 0 || this.pickerSelected >= this.pickerEntries.size()) {
            return;
        }
        Path file = this.pickerEntries.get(this.pickerSelected);
        if (Files.isDirectory(file)) {
            this.loadPickerDir(file);
            return;
        }
        try {
            String lowerName = file.getFileName() == null
                ? "" : file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            this.filePickerOpen = false;
            if ("litematic".equals(this.pickerKind) || lowerName.endsWith(".litematic")) {
                this.beginProjectionImport(file);
            } else {
                String text = TextFileReader.read(file);
                this.beginImport(text, fileNameStem(file));
            }
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.import_failed"), e.getMessage());
        }
    }

    /** 从剪贴板导入（自动嗅探 .banner / JSON / banner code / give 命令）。 */
    private void importClipboard() {
        String text = this.minecraft.keyboardHandler.getClipboard();
        if (text == null || text.isBlank()) {
            this.showToast(false, trs("gui.loomstudio.import_failed"), trs("gui.loomstudio.clipboard_empty"));
            return;
        }
        this.beginImport(text, null);
    }

    private void beginImport(String text, String fallbackName) {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        try {
            ParseResult result = this.repairImportedNames(new BannerParser().parse(text), fallbackName);
            List<ImportItem> items = this.buildImportItems(result);
            if (items.isEmpty()) {
                this.showToast(false, trs("gui.loomstudio.import_failed"), trs("gui.loomstudio.no_banner_parsed"));
                return;
            }
            this.pendingImport = new ImportPreview(result, items);
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.import_failed"), e.getMessage());
        }
    }

    private void beginProjectionImport(Path file) {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        try {
            String fallbackName = fileNameStem(file);
            ProjectionData projection = LitematicaIO.read(file, fallbackName);
            if (projection.isEmpty()) {
                this.showToast(false, trs("gui.loomstudio.import_failed"),
                    trs("gui.loomstudio.projection_no_banners"));
                return;
            }
            ProjectionData.ProjectConversion conversion = projection.toProject(fallbackName);
            List<String> warnings = new ArrayList<>(projection.warnings());
            warnings.addAll(conversion.warnings());
            int layers = projection.overlayLayers().size();
            if (layers > 1) {
                warnings.add(trs("gui.loomstudio.projection_duplicate_import_warning", layers));
            }
            ParseResult result = new ParseResult(
                List.of(conversion.project()), List.of(), warnings, List.of());
            List<ImportItem> items = this.buildImportItems(result);
            if (items.isEmpty()) {
                this.showToast(false, trs("gui.loomstudio.import_failed"),
                    trs("gui.loomstudio.projection_no_banners"));
                return;
            }
            this.pendingImport = new ImportPreview(result, items);
            this.mode = Mode.LIBRARY;
            this.setStatus(trs("gui.loomstudio.projection_imported",
                projection.banners().size(), conversion.project().cellCount()));
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.import_failed"), e.getMessage());
        }
    }

    /**
     * 中文名称在错误编码/某些剪贴板来源中会变成 ??? 或 U+FFFD。
     * 新导入时用来源文件名/本地化默认名兜底；已保存到收藏库的旧条目不会自动改写。
     */
    private ParseResult repairImportedNames(ParseResult result, String fileFallback) {
        String fallbackProject = readableName(fileFallback)
            ? fileFallback.trim() : trs("gui.loomstudio.import_fallback_name");
        String fallbackBanner = trs("gui.loomstudio.import_fallback_banner");

        List<BannerProject> projects = new ArrayList<>();
        Map<String, String> repairedWarnings = new java.util.LinkedHashMap<>();
        int projectIndex = 0;
        for (BannerProject p : result.projects()) {
            if (unreadableImportedName(p.name())) {
                String name = projects.isEmpty() ? fallbackProject : fallbackProject + " " + (projectIndex + 1);
                projects.add(new BannerProject(name, p.rows(), p.cols(), p.designs()));
                repairedWarnings.put(p.name(), name);
                projectIndex++;
            } else {
                projects.add(p);
            }
        }

        List<NamedDesign> namedDesigns = new ArrayList<>();
        int bannerIndex = 0;
        for (NamedDesign nd : result.namedDesigns()) {
            if (unreadableImportedName(nd.name())) {
                String name = bannerIndex == 0 ? fallbackBanner : fallbackBanner + " " + (bannerIndex + 1);
                namedDesigns.add(new NamedDesign(name, nd.design()));
                bannerIndex++;
            } else {
                namedDesigns.add(nd);
            }
        }

        List<String> warnings = new ArrayList<>();
        for (String warning : result.warnings()) {
            String fixed = warning;
            for (var e : repairedWarnings.entrySet()) {
                if (warning.startsWith(e.getKey() + "：")) {
                    fixed = e.getValue() + warning.substring(e.getKey().length());
                    break;
                }
            }
            warnings.add(fixed);
        }
        return new ParseResult(projects, result.designs(), warnings, namedDesigns);
    }

    private static boolean readableName(String name) {
        return name != null && !name.isBlank() && !unreadableImportedName(name);
    }

    private static boolean unreadableImportedName(String name) {
        if (name == null || name.isBlank()) {
            return true;
        }
        int bad = 0;
        int good = 0;
        boolean replacement = false;
        for (int i = 0; i < name.length(); ) {
            int cp = name.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\uFFFD') {
                replacement = true;
                bad++;
            } else if (cp == '?' || cp == '\uFF1F') {
                bad++;
            } else if (!Character.isWhitespace(cp)) {
                good++;
            }
        }
        if (replacement) {
            return true;
        }
        // “??”/“??1”/“？？？”这类名字基本不可能是有意义的名字；保留 “What?” 这种正常拼写
        return bad > 0 && bad >= good;
    }

    private static String fileNameStem(Path file) {
        String name = file.getFileName() == null ? "" : file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private List<ImportItem> buildImportItems(ParseResult result) {
        List<ImportItem> items = new ArrayList<>();
        for (BannerDesign d : result.designs()) {
            items.add(new ImportItem(d.toBannerCode(), d));
        }
        for (var named : result.namedDesigns()) {
            items.add(new ImportItem(named.name(), named.design()));
        }
        for (BannerProject p : result.projects()) {
            boolean single = p.cellCount() == 1;
            for (var e : p.designs().entrySet()) {
                String name = single ? p.name() : p.name() + " " + e.getKey().row() + "," + e.getKey().col();
                items.add(new ImportItem(name, e.getValue()));
            }
        }
        return items;
    }

    /** 导入预览里的「保存进收藏库」：工程整份存为一个条目，设计逐条存为旗帜条目。 */
    private void saveImportToLibrary() {
        if (this.pendingImport == null) {
            return;
        }
        ParseResult result = this.pendingImport.result();
        int n = 0;
        for (BannerProject p : result.projects()) {
            this.library.addProject(this.uniqueLibraryName(p.name()), p);
            n++;
        }
        for (var named : result.namedDesigns()) {
            this.library.add(this.uniqueLibraryName(named.name().isBlank()
                ? trs("gui.loomstudio.default_banner_name", this.library.entries().size() + 1)
                : named.name()), named.design());
            n++;
        }
        for (BannerDesign d : result.designs()) {
            this.library.add(this.uniqueLibraryName(trs("gui.loomstudio.default_banner_name",
                this.library.entries().size() + 1)), d);
            n++;
        }
        try {
            this.library.save();
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.import_failed"), e.getMessage());
            this.pendingImport = null;
            return;
        }
        this.pendingImport = null;
        this.mode = Mode.LIBRARY;
        this.selectedLibraryIndex = this.library.entries().size() - 1;
        this.selectedLibraryIds.clear();
        this.lastLibraryIndex = this.selectedLibraryIndex;
        if (this.selectedLibraryIndex >= 0) {
            this.selectedLibraryIds.add(this.library.entries().get(this.selectedLibraryIndex).id());
        }
        this.libraryScroll = Math.max(0, this.library.entries().size() - this.libraryMaxRows());
            this.showToast(true, trs("gui.loomstudio.saved"), trs("gui.loomstudio.imported_count", n));
    }

    /** 导入预览里的「直接制作」：不存库，直接进入自动制作。 */
    /** 导入预览的「载入工程」：把导入内容放进工程模式（编辑器），而不是立刻开始制作。 */
    private void craftImport() {
        if (this.pendingImport == null) {
            return;
        }
        ParseResult result = this.pendingImport.result();
        this.pendingImport = null;

        BannerProject project;
        if (result.projects().size() == 1 && result.designs().isEmpty() && result.namedDesigns().isEmpty()) {
            project = result.projects().get(0);
        } else {
            List<BannerDesign> designs = new ArrayList<>();
            for (BannerProject p : result.projects()) {
                for (int r = 0; r < p.rows(); r++) {
                    for (int c = 0; c < p.cols(); c++) {
                        BannerDesign d = p.designAt(r, c);
                        if (d != null) {
                            designs.add(d);
                        }
                    }
                }
            }
            designs.addAll(result.designs());
            for (var named : result.namedDesigns()) {
                designs.add(named.design());
            }
            if (designs.isEmpty()) {
                this.showToast(false, trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.no_banner_parsed"));
                return;
            }
            Map<BannerProject.Cell, BannerDesign> map = new java.util.LinkedHashMap<>();
            for (int i = 0; i < designs.size(); i++) {
                map.put(new BannerProject.Cell(0, i), designs.get(i));
            }
            String name = result.projects().isEmpty()
                ? (result.namedDesigns().isEmpty() || result.namedDesigns().get(0).name().isBlank()
                    ? trs("gui.loomstudio.imported_project_name", designs.size())
                    : result.namedDesigns().get(0).name())
                : result.projects().get(0).name();
            project = new BannerProject(name, 1, designs.size(), map);
        }

        this.currentProject = project;
        this.completedCells.clear();
        this.selectedCells.clear();
        this.selectionExplicit = false;
        this.craftBaseOverride = null;
        this.projectScrollX = 0;
        this.projectScrollY = 0;
        this.projectZoom = 1.0F;
        this.projectMoreOpen = false;
        this.layerDeleteOpen = false;
        this.initProjectEditingState();
        this.mode = Mode.PROJECT;
        this.showToast(true, trs("gui.loomstudio.project_loaded"),
            trs("gui.loomstudio.project_loaded_detail", project.name(), project.cellCount()));
    }

    private void beginRename() {
        if (this.selectedLibraryIndex < 0 || this.selectedLibraryIndex >= this.library.entries().size()) {
            this.showToast(false, trs("gui.loomstudio.rename_failed"), trs("gui.loomstudio.no_selection"));
            return;
        }
        this.renaming = true;
        this.renameBox.setValue(this.library.entries().get(this.selectedLibraryIndex).name());
        this.renameBox.setVisible(true);
        this.renameBox.setCursorPosition(this.renameBox.getValue().length());
        this.renameBox.setHighlightPos(this.renameBox.getValue().length());
        this.setFocused(this.renameBox);
    }

    /** 退出重命名输入状态（取消或完成后都调用）。 */
    private void cancelRename() {
        this.renaming = false;
        this.renameBox.setVisible(false);
        if (this.getFocused() == this.renameBox) {
            this.setFocused(null);
        }
    }

    private void confirmRename() {
        String name = this.renameBox.getValue().trim();
        if (name.isEmpty()) {
            this.showToast(false, trs("gui.loomstudio.rename_failed"), trs("gui.loomstudio.name_empty"));
            return;
        }
        BannerLibrary.Entry entry = this.library.entries().get(this.selectedLibraryIndex);
        if (this.libraryNameExists(name, entry.id())) {
            // 重名直接阻止，保持重命名界面打开
            this.showMessage(trs("gui.loomstudio.rename_failed"), trs("gui.loomstudio.name_exists"));
            return;
        }
        this.library.rename(entry.id(), name);
        try {
            this.library.save();
            this.showToast(true, trs("gui.loomstudio.renamed"), name);
        } catch (Exception e) {
            this.showToast(false, trs("gui.loomstudio.rename_failed"), e.getMessage());
        }
        this.cancelRename();
    }

    /** 工程模式颜色替换：把源色替换为目标色（整体或选中旗帜）。 */
    private void applyColorReplace() {
        if (this.currentProject == null) {
            this.colorReplaceOpen = false;
            return;
        }
        if (this.colorReplaceSource < 0 || this.colorReplaceTarget < 0) {
            this.showToast(false, trs("gui.loomstudio.recolor_failed"), trs("gui.loomstudio.pick_two_colors"));
            return;
        }
        Set<BannerProject.Cell> scope = this.colorReplaceScopeAll
            ? null
            : (this.selectionExplicit ? this.selectedCells : null);
        this.currentProject = this.currentProject.recolored(scope, this.colorReplaceSource, this.colorReplaceTarget);
        this.showToast(true, trs("gui.loomstudio.recolor_done"),
            trs("gui.loomstudio.recolor_detail",
                this.colorName(DyeColor.byId(this.colorReplaceSource)),
                this.colorName(DyeColor.byId(this.colorReplaceTarget))));
    }

    // ------------------------------------------------------------------
    // 文件选择器 / 序列化 / toast
    // ------------------------------------------------------------------

    private static String safeBannerName(String name) {
        return name == null ? "" : name.replaceAll("[,\\r\\n:]", "_");
    }

    private String toBannerLine(String name, BannerDesign d) {
        StringBuilder sb = new StringBuilder();
        String safeName = safeBannerName(name);
        sb.append(safeName).append(",1,1,0:0:").append(d.baseColor().getId());
        for (PatternLayer layer : d.layers()) {
            sb.append(':').append(layer.patternId()).append(':').append(layer.colorId());
        }
        return sb.toString();
    }

    private String toLoombookJson(BannerDesign d) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"baseColor\":\"").append(d.baseColor().mcName()).append("\",\"layers\":[");
        List<PatternLayer> layers = d.layers();
        for (int i = 0; i < layers.size(); i++) {
            PatternLayer layer = layers.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"patternId\":\"").append(layer.modernId())
                .append("\",\"dyeColor\":\"").append(layer.color().mcName()).append("\"}");
        }
        sb.append("]}");
        return sb.toString();
    }

    private void showToast(boolean ok, String title, String message) {
        ToastManager manager = this.toastManagerCompat();
        if (manager == null) {
            return;
        }
        SystemToast.addOrUpdate(manager, TOAST_ID,
            Component.literal((ok ? "✓ " : "✗ ") + title), Component.literal(message));
    }

    /** 26.1 的 ToastManager 在 Minecraft 上，26.2+ 移到 Gui 上；反射兼容两个版本。 */
    private ToastManager toastManagerCompat() {
        try {
            Object gui = Minecraft.class.getField("gui").get(Minecraft.getInstance());
            if (gui != null) {
                Object manager = gui.getClass().getMethod("toastManager").invoke(gui);
                if (manager instanceof ToastManager tm) {
                    return tm;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Object manager = Minecraft.class.getMethod("getToastManager").invoke(Minecraft.getInstance());
            if (manager instanceof ToastManager tm) {
                return tm;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 反射读取纹理视图尺寸（GpuTextureView 在不同版本包名/实现不同）。 */
    private int[] readTextureViewSize(AbstractTexture texture) {
        try {
            Object view;
            try {
                view = texture.getClass().getMethod("getTextureView").invoke(texture);
            } catch (NoSuchMethodException e) {
                view = AbstractTexture.class.getMethod("getTextureView").invoke(texture);
            }
            if (view == null) {
                return null;
            }
            java.lang.reflect.Method width = findMethodRecursive(view.getClass(), "getWidth", int.class);
            java.lang.reflect.Method height = findMethodRecursive(view.getClass(), "getHeight", int.class);
            if (width == null || height == null) {
                return null;
            }
            Object w = width.invoke(view, 0);
            Object h = height.invoke(view, 0);
            if (w instanceof Integer wi && h instanceof Integer hi) {
                return new int[] {wi, hi};
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static java.lang.reflect.Method findMethodRecursive(Class<?> type, String name, Class<?>... params) {
        java.util.ArrayDeque<Class<?>> queue = new java.util.ArrayDeque<>();
        queue.add(type);
        while (!queue.isEmpty()) {
            Class<?> current = queue.poll();
            try {
                java.lang.reflect.Method method = current.getMethod(name, params);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
            }
            if (current.getSuperclass() != null) {
                queue.add(current.getSuperclass());
            }
            java.util.Collections.addAll(queue, current.getInterfaces());
        }
        return null;
    }

    private BannerDesign bannerStackToDesign(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof BannerItem bannerItem)) {
            return null;
        }
        BannerColor base = BannerColor.fromId(bannerItem.getColor().getId());
        List<PatternLayer> layers = new ArrayList<>();
        BannerPatternLayers bpl = stack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);
        for (BannerPatternLayers.Layer layer : bpl.layers()) {
            String modernId = layer.pattern().unwrapKey().map(k -> k.identifier().getPath()).orElse(null);
            if (modernId == null) {
                continue;
            }
            Integer pid = MappingTable.patternIdFromModernId(modernId);
            if (pid == null) {
                continue;
            }
            layers.add(new PatternLayer(pid, BannerColor.fromId(layer.color().getId())));
        }
        return new BannerDesign(base, layers);
    }

    private Holder<BannerPattern> holderByModernId(String modernId) {
        if (modernId == null) {
            return null;
        }
        for (Holder<BannerPattern> holder : this.allPatterns) {
            if (holder.unwrapKey().map(k -> k.identifier().getPath()).orElse("").equals(modernId)) {
                return holder;
            }
        }
        return null;
    }

    private int gridIndexByModernId(String modernId) {
        for (int i = 0; i < this.gridPatterns.size(); i++) {
            Holder<BannerPattern> holder = this.gridPatterns.get(i);
            if (holder != null && holder.unwrapKey().map(k -> k.identifier().getPath()).orElse("").equals(modernId)) {
                return i;
            }
        }
        return -1;
    }

    private boolean hasPatternItemForHolder(Holder<BannerPattern> target) {
        for (Slot slot : this.menu.slots) {
            if (slot.container == this.minecraft.player.getInventory() || slot == this.menu.getPatternSlot()) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && stack.get(DataComponents.PROVIDES_BANNER_PATTERNS) != null) {
                    for (Holder<BannerPattern> provided : stack.get(DataComponents.PROVIDES_BANNER_PATTERNS)) {
                        if (provided.equals(target)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private boolean isPatternUsable(Holder<BannerPattern> pattern) {
        return pattern.is(BannerPatternTags.NO_ITEM_REQUIRED) || this.hasPatternItemForHolder(pattern);
    }

    private int brighten(int argb, float factor) {
        int a = (argb >> 24) & 0xFF;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        r = Math.min(255, (int) (r * (1.0F + factor)));
        g = Math.min(255, (int) (g * (1.0F + factor)));
        b = Math.min(255, (int) (b * (1.0F + factor)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private String colorName(DyeColor color) {
        return trs("color.minecraft." + color.getName());
    }

    /** 短颜色名：去掉中文名末尾的「色」，例如 白色→白、淡蓝色→淡蓝。 */
    private String shortColorName(DyeColor color) {
        String name = this.colorName(color);
        if (name.length() > 1 && name.endsWith("色")) {
            return name.substring(0, name.length() - 1);
        }
        return name;
    }

    /** 图案名（不带颜色）：图案物品和材料清单本身不区分颜色，层信息里再单独拼颜色。 */
    private String patternName(Holder<BannerPattern> pattern) {
        String colored = trs(pattern.value().translationKey() + ".white");
        String white = this.colorName(DyeColor.WHITE);
        if (white != null && !white.isEmpty() && colored.startsWith(white)) {
            String stripped = colored.substring(white.length()).trim();
            if (!stripped.isEmpty()) {
                return stripped;
            }
        }
        return colored;
    }

    /** numeric 图案 ID → 当前语言下的图案名（找不到注册项时返回 ?）。 */
    private String patternNameById(int patternId) {
        String modernId = patternId >= 0 && patternId < MappingTable.PATTERN_MODERN_ID.length
            ? MappingTable.PATTERN_MODERN_ID[patternId] : null;
        Holder<BannerPattern> holder = modernId == null ? null : this.holderByModernId(modernId);
        return holder == null ? "?" : this.patternName(holder);
    }

    private void ensureBaseBanner(BannerColor baseColor) {
        Slot bannerSlot = this.menu.getBannerSlot();
        ItemStack cur = bannerSlot.getItem();
        DyeColor dc = DyeColor.byId(baseColor.getId());
        boolean correct = !cur.isEmpty() && cur.getItem() instanceof BannerItem bi && bi.getColor() == dc
            && cur.getCount() == 1
            && cur.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY).layers().isEmpty();
        if (correct) {
            this.pendingBaseOk = true;
            this.instantRetry = 0;
            return;
        }
        if (!cur.isEmpty()) {
            this.minecraft.gameMode.handleContainerInput(
                this.menu.containerId, bannerSlot.index, 0, ContainerInput.QUICK_MOVE, this.minecraft.player);
            if (this.instantRetry++ < 12) {
                this.craftQueue.addFirst(() -> this.ensureBaseBanner(baseColor));
            } else {
                this.instantRetry = 0;
                this.pendingBaseOk = false;
                this.setStatus(trs("gui.loomstudio.cannot_clear_banner"));
            }
            return;
        }
        this.instantRetry = 0;
        this.splitOneBannerIntoSlot(baseColor);
    }

    /** 从背包里的空白旗帜堆叠中拆 1 面放进旗帜槽（保证槽里只有 1 面）。 */
    private void splitOneBannerIntoSlot(BannerColor baseColor) {
        int invSlot = this.findBlankBannerSlot(baseColor);
        if (invSlot < 0) {
            if (this.instantRetry++ < 12) {
                this.craftQueue.addFirst(() -> this.splitOneBannerIntoSlot(baseColor));
            } else {
                this.instantRetry = 0;
                this.pendingBaseOk = false;
                this.setStatus(trs("gui.loomstudio.missing_blank_banner", this.colorName(DyeColor.byId(baseColor.getId()))));
            }
            return;
        }
        this.instantRetry = 0;
        this.pendingBaseOk = true;
        int bannerSlot = this.menu.getBannerSlot().index;
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, invSlot, 0, ContainerInput.PICKUP, this.minecraft.player);
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, bannerSlot, 1, ContainerInput.PICKUP, this.minecraft.player);
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, invSlot, 0, ContainerInput.PICKUP, this.minecraft.player);
    }

    private int findBlankBannerSlot(BannerColor baseColor) {
        DyeColor dc = DyeColor.byId(baseColor.getId());
        for (Slot slot : this.menu.slots) {
            if (this.reservedBlankBannerSlots.contains(slot.index)) {
                continue;
            }
            if (slot.container == this.minecraft.player.getInventory() || slot == this.menu.getBannerSlot()) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && stack.getItem() instanceof BannerItem bi && bi.getColor() == dc
                    && stack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY).layers().isEmpty()) {
                    return slot.index;
                }
            }
        }
        return -1;
    }

    private int countBlankBanners(BannerColor baseColor) {
        int n = 0;
        DyeColor dc = DyeColor.byId(baseColor.getId());
        for (Slot slot : this.menu.slots) {
            if (this.reservedBlankBannerSlots.contains(slot.index)) {
                continue;
            }
            if (slot.container == this.minecraft.player.getInventory() || slot == this.menu.getBannerSlot()) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && stack.getItem() instanceof BannerItem bi && bi.getColor() == dc
                    && stack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY).layers().isEmpty()) {
                    n += stack.getCount();
                }
            }
        }
        return n;
    }

    private int countDyes(BannerColor color) {
        int n = 0;
        for (Slot slot : this.menu.slots) {
            if (slot.container == this.minecraft.player.getInventory() || slot == this.menu.getDyeSlot()) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && stack.get(DataComponents.DYE) != null
                    && stack.get(DataComponents.DYE).getId() == color.getId()) {
                    n += stack.getCount();
                }
            }
        }
        return n;
    }

    private boolean hasDyeColor(DyeColor color) {
        for (Slot slot : this.menu.slots) {
            if (slot.container == this.minecraft.player.getInventory() || slot == this.menu.getDyeSlot()) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && stack.get(DataComponents.DYE) != null
                    && stack.get(DataComponents.DYE).getId() == color.getId()) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasPatternItem(int patternId) {
        String modernId = MappingTable.PATTERN_MODERN_ID[patternId];
        for (Slot slot : this.menu.slots) {
            if (slot.container == this.minecraft.player.getInventory() || slot == this.menu.getPatternSlot()) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && stack.get(DataComponents.PROVIDES_BANNER_PATTERNS) != null) {
                    for (Holder<BannerPattern> p : stack.get(DataComponents.PROVIDES_BANNER_PATTERNS)) {
                        String m = p.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
                        if (m.equals(modernId)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** 材料预检：统计一组设计所需的底色旗/染料/图案物品，不齐则提示并返回 false。 */
    private static int countUncraftable(List<BannerDesign> designs) {
        int count = 0;
        for (BannerDesign design : designs) {
            if (!design.isSurvivalCraftable()) {
                count++;
            }
        }
        return count;
    }

    private int countUncraftableProjectCells(BannerProject project) {
        int count = 0;
        for (int row = 0; row < project.rows(); row++) {
            for (int col = 0; col < project.cols(); col++) {
                BannerDesign design = project.designAt(row, col);
                if (design == null || design.isSurvivalCraftable()) {
                    continue;
                }
                if (!this.selectionExplicit || this.selectedCells.contains(new BannerProject.Cell(row, col))) {
                    count++;
                }
            }
        }
        return count;
    }

    private boolean checkMaterials(List<BannerDesign> designs) {
        Map<BannerColor, Integer> bannerNeed = new java.util.LinkedHashMap<>();
        Map<BannerColor, Integer> dyeNeed = new java.util.LinkedHashMap<>();
        Set<Integer> patternNeed = new HashSet<>();
        for (BannerDesign d : designs) {
            BannerColor base = this.craftBaseOverride != null ? this.craftBaseOverride : d.baseColor();
            bannerNeed.merge(base, 1, Integer::sum);
            MaterialRequirement req = MaterialRequirement.of(d);
            for (var e : req.dyeCounts().entrySet()) {
                dyeNeed.merge(e.getKey(), e.getValue(), Integer::sum);
            }
            patternNeed.addAll(req.requiredPatternItems());
        }
        for (var e : bannerNeed.entrySet()) {
            int have = this.countBlankBanners(e.getKey());
            if (have < e.getValue()) {
                this.setStatus(trs("gui.loomstudio.missing_blank_banner_x",
                this.colorName(DyeColor.byId(e.getKey().getId())), e.getValue() - have));
                return false;
            }
        }
        for (var e : dyeNeed.entrySet()) {
            int have = this.countDyes(e.getKey());
            if (have < e.getValue()) {
                this.setStatus(trs("gui.loomstudio.missing_dye_x",
                this.colorName(DyeColor.byId(e.getKey().getId())), e.getValue() - have));
                return false;
            }
        }
        for (int pid : patternNeed) {
            if (!this.hasPatternItem(pid)) {
                this.setStatus(trs("gui.loomstudio.missing_pattern_status", this.patternNameById(pid)));
                return false;
            }
        }
        return true;
    }

    private void startCraft(BannerDesign design) {
        if (!design.isSurvivalCraftable()) {
            this.showMessage(trs("gui.loomstudio.craft_failed"),
                trs("gui.loomstudio.too_many_layers_craft_blocked", 1));
            return;
        }
        this.dyeOriginSlot = -1;
        this.patternOriginSlot = -1;
        this.craftQueue.clear();
        this.instantRetry = 0;
        this.pendingBaseOk = true;
        this.crafting = true;
        this.libraryCrafting = false;
        this.craftTarget = design;
        BannerColor base = this.craftBaseOverride != null ? this.craftBaseOverride : design.baseColor();
        this.craftQueue.add(() -> this.ensureBaseBanner(base));
        for (PatternLayer layer : design.layers()) {
            int idx = this.gridIndexByModernId(MappingTable.PATTERN_MODERN_ID[layer.patternId()]);
            if (idx >= 0) {
                DyeColor dye = DyeColor.byId(layer.colorId());
                this.craftQueue.add(() -> this.selectPatternByIndex(idx, dye));
            }
        }
        this.craftQueue.add(this::collectBanner);
        this.craftQueue.add(this::finalizeCraft);
        this.mode = Mode.LOOM;
        this.nextCraftTime = System.currentTimeMillis();
    }

    /** 把旗帜槽里的成品旗移入背包（制作结束的最后一击）。 */
    private void collectBanner() {
        // 先归还染料/图案物品，避免成品 QUICK_MOVE 先占了它们的原槽位
        Slot dyeSlot = this.menu.getDyeSlot();
        if (dyeSlot.hasItem()) {
            if (this.dyeOriginSlot >= 0) {
                this.returnSlotToOrigin(dyeSlot.index, this.dyeOriginSlot);
                this.dyeOriginSlot = -1;
            } else {
                this.minecraft.gameMode.handleContainerInput(
                    this.menu.containerId, dyeSlot.index, 0, ContainerInput.QUICK_MOVE, this.minecraft.player);
            }
        }
        Slot patternSlot = this.menu.getPatternSlot();
        if (patternSlot.hasItem()) {
            if (this.patternOriginSlot >= 0) {
                this.returnSlotToOrigin(patternSlot.index, this.patternOriginSlot);
                this.patternOriginSlot = -1;
            } else {
                this.minecraft.gameMode.handleContainerInput(
                    this.menu.containerId, patternSlot.index, 0, ContainerInput.QUICK_MOVE, this.minecraft.player);
            }
        }
        Slot bannerSlot = this.menu.getBannerSlot();
        if (bannerSlot.hasItem()) {
            this.placeBannerResult(bannerSlot);
        }
    }

    /**
     * 把织布槽里的成品按当前「成品返回」设置放进背包。
     *
     * <p>顺序模式选择主背包（9~35）优先、快捷栏最后的空槽，不合并相同旗帜；
     * 强制顺序模式会先把挡路物品移到空槽；叠加模式优先合并相同物品。
     */
    private void placeBannerResult(Slot bannerSlot) {
        ItemStack output = bannerSlot.getItem();
        if (output.isEmpty()) {
            return;
        }
        LoomStudioConfig.ReturnMode mode = this.config.returnMode;
        boolean merge = mode == LoomStudioConfig.ReturnMode.STACK;
        boolean force = mode == LoomStudioConfig.ReturnMode.FORCED_ORDER;
        int target = this.findReturnTarget(output, merge, force);
        if (target < 0) {
            if (this.projectCraftActive) {
                this.setStatus(trs("gui.loomstudio.project_pause_no_output_space"));
                this.pauseProjectCraft(true);
            } else {
                this.minecraft.gameMode.handleContainerInput(this.menu.containerId, bannerSlot.index, 0,
                    ContainerInput.QUICK_MOVE, this.minecraft.player);
            }
            return;
        }
        if (force && !this.menu.getSlot(target).getItem().isEmpty() && !this.evictSlot(target)) {
            if (this.projectCraftActive) {
                this.setStatus(trs("gui.loomstudio.project_pause_no_output_space"));
                this.pauseProjectCraft(true);
            }
            return;
        }
        // 从结果/旗帜槽拿起成品，放进指定槽；顺序模式的目标必须为空，叠加模式允许合并
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, bannerSlot.index, 0,
            ContainerInput.PICKUP, this.minecraft.player);
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, target, 0,
            ContainerInput.PICKUP, this.minecraft.player);
        if (!merge) {
            this.reservedBlankBannerSlots.add(target);
        }
    }

    /** 玩家背包槽位：主背包 9~35 在前，快捷栏 0~8 在后（按界面从上到下）。 */
    private List<Slot> orderedInventorySlots() {
        List<Slot> slots = new ArrayList<>();
        for (Slot slot : this.menu.slots) {
            if (slot.container == this.minecraft.player.getInventory()) {
                slots.add(slot);
            }
        }
        slots.sort((a, b) -> Integer.compare(this.inventoryOrderKey(a), this.inventoryOrderKey(b)));
        return slots;
    }

    private int inventoryOrderKey(Slot slot) {
        int containerSlot = slot.getContainerSlot();
        return containerSlot >= 9 ? containerSlot - 9 : 27 + containerSlot;
    }

    /**
     * 找成品放回目标。merge=true 优先合并相同物品；force=true 时取顺序上的第一个槽，
     * 即使被占用也返回（由调用方先移走挡路物品）。
     */
    private int findReturnTarget(ItemStack stack, boolean merge, boolean force) {
        List<Slot> slots = this.orderedInventorySlots();
        if (merge) {
            for (Slot slot : slots) {
                if (this.reservedBlankBannerSlots.contains(slot.index)) {
                    continue;
                }
                ItemStack current = slot.getItem();
                if (!current.isEmpty() && ItemStack.isSameItemSameComponents(current, stack)
                    && current.getCount() < current.getMaxStackSize()) {
                    return slot.index;
                }
            }
        }
        if (force) {
            for (Slot slot : slots) {
                if (!this.reservedBlankBannerSlots.contains(slot.index)) {
                    return slot.index;
                }
            }
            return -1;
        }
        for (Slot slot : slots) {
            if (this.reservedBlankBannerSlots.contains(slot.index)) {
                continue;
            }
            if (slot.getItem().isEmpty()) {
                return slot.index;
            }
        }
        return -1;
    }

    /** 强制顺序模式：把目标槽里的物品移到较靠后的空槽。 */
    private boolean evictSlot(int target) {
        int free = -1;
        List<Slot> slots = this.orderedInventorySlots();
        for (int i = slots.size() - 1; i >= 0; i--) {
            Slot slot = slots.get(i);
            if (slot.index != target && !this.reservedBlankBannerSlots.contains(slot.index)
                && slot.getItem().isEmpty()) {
                free = slot.index;
                break;
            }
        }
        if (free < 0) {
            return false;
        }
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, target, 0,
            ContainerInput.PICKUP, this.minecraft.player);
        this.minecraft.gameMode.handleContainerInput(this.menu.containerId, free, 0,
            ContainerInput.PICKUP, this.minecraft.player);
        return true;
    }

    /** 把织布槽里的材料放回制作前所在的背包槽；原格放不下时退回普通 QUICK_MOVE。 */
    private void returnSlotToOrigin(int fromSlot, int originSlot) {
        ItemStack stack = this.menu.getSlot(fromSlot).getItem();
        if (stack.isEmpty()) {
            return;
        }
        if (this.canAcceptIntoSlot(originSlot, stack)) {
            this.minecraft.gameMode.handleContainerInput(
                this.menu.containerId, fromSlot, 0, ContainerInput.PICKUP, this.minecraft.player);
            this.minecraft.gameMode.handleContainerInput(
                this.menu.containerId, originSlot, 0, ContainerInput.PICKUP, this.minecraft.player);
        } else {
            this.minecraft.gameMode.handleContainerInput(
                this.menu.containerId, fromSlot, 0, ContainerInput.QUICK_MOVE, this.minecraft.player);
        }
    }

    private boolean canAcceptIntoSlot(int slotIndex, ItemStack stack) {
        if (slotIndex < 0 || slotIndex >= this.menu.slots.size()) {
            return false;
        }
        Slot slot = this.menu.getSlot(slotIndex);
        if (slot.container != this.minecraft.player.getInventory()) {
            return false;
        }
        ItemStack current = slot.getItem();
        if (current.isEmpty()) {
            return true;
        }
        return ItemStack.isSameItemSameComponents(current, stack)
            && current.getCount() + stack.getCount() <= current.getMaxStackSize();
    }

    /** 制作收尾：检查成品是否成功放入背包。 */
    private void finalizeCraft() {
        MaterialHud.hide();
        PlacementAssistHud.disable();
        this.crafting = false;
        this.craftTarget = null;
        this.libraryCrafting = false;
        if (this.menu.getBannerSlot().hasItem()) {
            // 背包已满：把成品直接丢到脚下，避免卡在旗帜槽
            this.minecraft.gameMode.handleContainerInput(this.menu.containerId,
                this.menu.getBannerSlot().index, 1, ContainerInput.THROW, this.minecraft.player);
            this.setStatus(trs("gui.loomstudio.craft_bag_full_dropped"));
        } else {
            this.setStatus(trs("gui.loomstudio.craft_done"));
        }
    }

    /**
     * 工程「开始/继续」：逐面制作。每面开始前只预检这一面需要的材料；
     * 材料不足或背包已满时自动暂停并保存进度，补齐后回到工程模式点「继续」。
     */
    private void startProjectCraft() {
        if (this.currentProject == null) {
            return;
        }
        BannerProject p = this.currentProject;
        PlacementAssistHud.disable();
        int overSix = this.countUncraftableProjectCells(p);
        if (overSix > 0) {
            this.showMessage(trs("gui.loomstudio.craft_failed"),
                trs("gui.loomstudio.too_many_layers_craft_blocked", overSix));
            return;
        }
        String hash = this.currentProjectHash();
        List<BannerProject.Cell> remaining = new ArrayList<>();
        BannerColor baseOverride = null;
        int total;
        LoomStudioConfig.ProjectProgress saved = this.config.projectProgress;
        boolean resumed = saved != null && this.config.hasProjectProgress(hash, p.name());
        this.reservedBlankBannerSlots.clear();
        if (resumed) {
            // 恢复上次进度：沿用保存的格子顺序与底色覆盖，不要求现在材料齐全
            this.completedCells.clear();
            if (saved != null) {
                this.reservedBlankBannerSlots.addAll(saved.reservedSlots);
                for (int[] rowCol : saved.completed) {
                    BannerProject.Cell doneCell = new BannerProject.Cell(rowCol[0], rowCol[1]);
                    if (p.designAt(doneCell.row(), doneCell.col()) != null) {
                        this.completedCells.add(doneCell);
                    }
                }
            }
            for (int[] rowCol : saved.remaining) {
                BannerProject.Cell cell = new BannerProject.Cell(rowCol[0], rowCol[1]);
                BannerDesign savedDesign = p.designAt(cell.row(), cell.col());
                if (savedDesign != null) {
                    remaining.add(cell);
                }
            }
            total = Math.max(Math.max(saved.total, remaining.size()), 1);
            if (saved.baseOverride >= 0 && saved.baseOverride <= 15) {
                baseOverride = BannerColor.fromId(saved.baseOverride);
            }
        } else {
            this.completedCells.clear();
            // 工程坐标 row 0 在底部、row rows-1 在顶部；顺序由设置决定
            for (BannerProject.Cell cell : this.buildProjectCraftOrder(p)) {
                BannerDesign design = p.designAt(cell.row(), cell.col());
                if (design == null) {
                    continue;
                }
                if (!this.selectionExplicit || this.selectedCells.contains(cell)) {
                    remaining.add(cell);
                }
            }
            total = remaining.size();
        }
        if (remaining.isEmpty()) {
            this.showMessage(trs("gui.loomstudio.craft_failed"), trs("gui.loomstudio.no_cells_selected"));
            return;
        }

        this.projectCraftHash = hash;
        this.projectCraftTotal = total;
        this.projectCraftRemaining.clear();
        this.projectCraftRemaining.addAll(remaining);
        this.projectCraftBaseOverride = baseOverride == null ? -1 : baseOverride.getId();
        this.craftBaseOverride = baseOverride;
        this.projectCraftActive = true;
        this.projectCraftPaused = false;
        this.projectPauseRequested = false;
        this.dyeOriginSlot = -1;
        this.patternOriginSlot = -1;
        this.craftQueue.clear();
        this.instantRetry = 0;
        this.pendingBaseOk = true;
        this.crafting = true;
        this.libraryCrafting = false;
        this.craftTarget = null;
        this.craftQueue.add(this::beginNextProjectCell);
        this.mode = Mode.LOOM;
        this.nextCraftTime = System.currentTimeMillis();
        this.saveProjectCraftProgress();
    }

    /** 当前设置下的工程制作顺序：先行后列，或先列后行。 */
    private List<BannerProject.Cell> buildProjectCraftOrder(BannerProject p) {
        List<BannerProject.Cell> order = new ArrayList<>();
        if (this.config.craftOrder == LoomStudioConfig.CraftOrder.COLUMN) {
            for (int c = 0; c < p.cols(); c++) {
                for (int r = p.rows() - 1; r >= 0; r--) {
                    order.add(new BannerProject.Cell(r, c));
                }
            }
        } else {
            for (int r = p.rows() - 1; r >= 0; r--) {
                for (int c = 0; c < p.cols(); c++) {
                    order.add(new BannerProject.Cell(r, c));
                }
            }
        }
        return order;
    }

    /** 制作下一面旗帜前预检：暂停请求、背包空位、单面材料。 */
    private void beginNextProjectCell() {
        if (!this.projectCraftActive || !this.crafting) {
            return;
        }
        if (this.projectPauseRequested) {
            this.pauseProjectCraft(false);
            return;
        }
        if (this.projectCraftRemaining.isEmpty()) {
            this.finishProjectCraft();
            return;
        }
        BannerProject p = this.currentProject;
        if (p == null) {
            this.pauseProjectCraft(false);
            return;
        }
        BannerProject.Cell cell = this.projectCraftRemaining.get(0);
        BannerDesign design = p.designAt(cell.row(), cell.col());
        if (design == null) {
            this.projectCraftRemaining.remove(0);
            this.projectCraftRemaining.removeIf(c -> p.designAt(c.row(), c.col()) == null);
            this.saveProjectCraftProgress();
            this.craftQueue.add(this::beginNextProjectCell);
            return;
        }
        if (design.layers().isEmpty()) {
            // 空白旗也按顺序占一个成品槽；不再提供「跳过空白旗」选项
            BannerColor blankBase = this.craftBaseOverride != null ? this.craftBaseOverride : design.baseColor();
            if (!this.checkMaterials(List.of(design))) {
                this.pauseProjectCraft(true);
                return;
            }
            this.craftQueue.add(() -> this.outputOneBlankBanner(blankBase));
            this.craftQueue.add(() -> this.finishProjectCell(cell));
            return;
        }
        if (!this.canCraftWithoutClogging(design)) {
            this.setStatus(trs("gui.loomstudio.project_pause_inventory_full"));
            this.pauseProjectCraft(true);
            return;
        }
        if (!this.checkMaterials(List.of(design))) {
            this.pauseProjectCraft(true);
            return;
        }

        BannerColor base = this.craftBaseOverride != null ? this.craftBaseOverride : design.baseColor();
        this.craftQueue.add(() -> this.ensureBaseBanner(base));
        for (PatternLayer layer : design.layers()) {
            int idx = this.gridIndexByModernId(MappingTable.PATTERN_MODERN_ID[layer.patternId()]);
            if (idx >= 0) {
                DyeColor dye = DyeColor.byId(layer.colorId());
                this.craftQueue.add(() -> this.selectPatternByIndex(idx, dye));
            }
        }
        this.craftQueue.add(this::collectBanner);
        this.craftQueue.add(() -> this.finishProjectCell(cell));
    }

    /** 空白旗帜（只有底色、没有图案层）在批量制作中的输出：按当前返回模式放进背包。 */
    /** 空白旗输出的目标槽：叠加模式可并入已有空白成品堆，顺序/强制模式占据新的空槽。 */
    private int findBlankOutputTarget(ItemStack blankStack, LoomStudioConfig.ReturnMode mode) {
        List<Slot> slots = this.orderedInventorySlots();
        if (mode == LoomStudioConfig.ReturnMode.STACK) {
            for (Slot slot : slots) {
                if (!this.reservedBlankBannerSlots.contains(slot.index)) {
                    continue;
                }
                ItemStack current = slot.getItem();
                if (!current.isEmpty() && ItemStack.isSameItemSameComponents(current, blankStack)
                    && current.getCount() < current.getMaxStackSize()) {
                    return slot.index;
                }
            }
            for (Slot slot : slots) {
                if (!this.reservedBlankBannerSlots.contains(slot.index) && slot.getItem().isEmpty()) {
                    return slot.index;
                }
            }
            return -1;
        }
        if (mode == LoomStudioConfig.ReturnMode.ORDER) {
            for (Slot slot : slots) {
                if (!this.reservedBlankBannerSlots.contains(slot.index) && slot.getItem().isEmpty()) {
                    return slot.index;
                }
            }
            return -1;
        }
        for (Slot slot : slots) {
            if (!this.reservedBlankBannerSlots.contains(slot.index)) {
                return slot.index;
            }
        }
        return -1;
    }

    private void outputOneBlankBanner(BannerColor baseColor) {
        int source = this.findBlankBannerSlot(baseColor);
        if (source < 0) {
            this.setStatus(trs("gui.loomstudio.missing_blank_banner", this.colorName(DyeColor.byId(baseColor.getId()))));
            this.pauseProjectCraft(true);
            return;
        }
        ItemStack sourceStack = this.menu.getSlot(source).getItem();
        LoomStudioConfig.ReturnMode mode = this.config.returnMode;
        int target = this.findBlankOutputTarget(sourceStack, mode);
        if (target < 0) {
            this.setStatus(trs("gui.loomstudio.project_pause_inventory_full"));
            this.pauseProjectCraft(true);
            return;
        }
        if (target == source) {
            // 强制顺序下目标正好是空白旗来源堆；先把来源堆移到空槽，再拆一面到目标
            int free = -1;
            for (Slot slot : this.orderedInventorySlots()) {
                if (slot.index != target && !this.reservedBlankBannerSlots.contains(slot.index)
                    && slot.getItem().isEmpty()) {
                    free = slot.index;
                    break;
                }
            }
            if (free < 0) {
                this.setStatus(trs("gui.loomstudio.project_pause_inventory_full"));
                this.pauseProjectCraft(true);
                return;
            }
            this.minecraft.gameMode.handleContainerInput(this.menu.containerId, source, 0, ContainerInput.PICKUP, this.minecraft.player);
            this.minecraft.gameMode.handleContainerInput(this.menu.containerId, free, 0, ContainerInput.PICKUP, this.minecraft.player);
            source = free;
            sourceStack = this.menu.getSlot(source).getItem();
        }
        if (mode == LoomStudioConfig.ReturnMode.FORCED_ORDER
            && !this.menu.getSlot(target).getItem().isEmpty() && !this.evictSlot(target)) {
            this.setStatus(trs("gui.loomstudio.project_pause_inventory_full"));
            this.pauseProjectCraft(true);
            return;
        }
        this.reservedBlankBannerSlots.add(target);
        if (sourceStack.getCount() <= 1) {
            this.minecraft.gameMode.handleContainerInput(this.menu.containerId, source, 0, ContainerInput.PICKUP, this.minecraft.player);
            this.minecraft.gameMode.handleContainerInput(this.menu.containerId, target, 0, ContainerInput.PICKUP, this.minecraft.player);
        } else {
            // 整叠拿起 → 右键目标槽只放 1 面 → 剩余放回原槽
            this.minecraft.gameMode.handleContainerInput(this.menu.containerId, source, 0, ContainerInput.PICKUP, this.minecraft.player);
            this.minecraft.gameMode.handleContainerInput(this.menu.containerId, target, 1, ContainerInput.PICKUP, this.minecraft.player);
            this.minecraft.gameMode.handleContainerInput(this.menu.containerId, source, 0, ContainerInput.PICKUP, this.minecraft.player);
        }
    }

    private void finishProjectCell(BannerProject.Cell cell) {
        if (this.menu.getBannerSlot().hasItem()) {
            // collectBanner 没把成品放进背包（背包满）：丢到脚下，避免卡住后续制作
            this.minecraft.gameMode.handleContainerInput(this.menu.containerId,
                this.menu.getBannerSlot().index, 1, ContainerInput.THROW, this.minecraft.player);
        }
        this.completedCells.add(cell);
        this.projectCraftRemaining.remove(cell);
        this.saveProjectCraftProgress();
        if (this.projectCraftRemaining.isEmpty()) {
            this.finishProjectCraft();
        } else {
            if (PlacementAssistHud.isActive()) {
                this.enablePlacementAssistAtTarget();
            }
            this.craftQueue.add(this::beginNextProjectCell);
        }
    }

    private void finishProjectCraft() {
        MaterialHud.hide();
        this.projectCraftActive = false;
        this.projectCraftPaused = false;
        this.projectPauseRequested = false;
        this.crafting = false;
        this.craftTarget = null;
        this.libraryCrafting = false;
        this.projectCraftRemaining.clear();
        this.clearProjectCraftProgress();
        this.mode = Mode.PROJECT;
        this.setStatus(trs("gui.loomstudio.project_done_status"));
        this.showToast(true, trs("gui.loomstudio.craft_done"), trs("gui.loomstudio.project_done_status"));
    }

    /** 暂停工程制作：保存剩余格子与底色覆盖，界面回到工程模式。 */
    private void pauseProjectCraft(boolean keepStatus) {
        this.projectCraftActive = false;
        this.projectCraftPaused = true;
        this.projectPauseRequested = false;
        this.craftQueue.clear();
        this.crafting = false;
        this.craftTarget = null;
        this.libraryCrafting = false;
        this.mode = Mode.PROJECT;
        this.saveProjectCraftProgress();
        if (!keepStatus) {
            int done = Math.max(0, this.projectCraftTotal - this.projectCraftRemaining.size());
            this.setStatus(trs("gui.loomstudio.project_paused_status", done, this.projectCraftTotal));
        }
        this.showToast(false, trs("gui.loomstudio.project_paused_title"), this.statusMessage);
    }

    private void requestProjectPause() {
        if (!this.projectCraftActive) {
            return;
        }
        this.projectPauseRequested = true;
        this.setStatus(trs("gui.loomstudio.project_pause_pending"));
    }

    private boolean hasFreeInventorySlot() {
        return this.minecraft.player != null && this.minecraft.player.getInventory().getFreeSlot() >= 0;
    }

    /**
     * 这一面做完后成品能否放进背包：有空格，或本面会消耗掉某叠材料的最后一个（腾出格子）。
     * 避免背包满时把整批成品丢地上。
     */
    private boolean canCraftWithoutClogging(BannerDesign design) {
        if (this.config.returnMode == LoomStudioConfig.ReturnMode.ORDER
            && this.findReturnTarget(ItemStack.EMPTY, false, false) < 0) {
            return false;
        }
        if (this.config.returnMode == LoomStudioConfig.ReturnMode.FORCED_ORDER
            && this.findReturnTarget(ItemStack.EMPTY, false, true) < 0) {
            return false;
        }
        if (this.config.returnMode == LoomStudioConfig.ReturnMode.FORCED_ORDER) {
            int forcedTarget = this.findReturnTarget(ItemStack.EMPTY, false, true);
            if (forcedTarget >= 0 && !this.menu.getSlot(forcedTarget).getItem().isEmpty()
                && this.findReturnTarget(ItemStack.EMPTY, false, false) < 0) {
                return false;
            }
        }
        if (this.hasFreeInventorySlot()) {
            return true;
        }
        BannerColor base = this.craftBaseOverride != null ? this.craftBaseOverride : design.baseColor();
        if (this.countBlankBanners(base) == 1) {
            return true;
        }
        MaterialRequirement req = MaterialRequirement.of(design);
        for (var e : req.dyeCounts().entrySet()) {
            if (this.countDyes(e.getKey()) == e.getValue()) {
                return true;
            }
        }
        return false;
    }

    private void saveProjectCraftProgress() {
        if (this.projectCraftRemaining.isEmpty()) {
            return;
        }
        List<int[]> cells = new ArrayList<>();
        for (BannerProject.Cell cell : this.projectCraftRemaining) {
            cells.add(new int[] {cell.row(), cell.col()});
        }
        List<int[]> completed = new ArrayList<>();
        for (BannerProject.Cell cell : this.completedCells) {
            completed.add(new int[] {cell.row(), cell.col()});
        }
        this.config.setProjectProgress(this.projectCraftHash,
            this.currentProject == null ? "" : this.currentProject.name(),
            this.projectCraftBaseOverride, this.projectCraftTotal, cells, completed,
            new ArrayList<>(this.reservedBlankBannerSlots));
        this.config.save();
    }

    private void clearProjectCraftProgress() {
        this.reservedBlankBannerSlots.clear();
        this.config.clearProjectProgress();
        this.config.save();
    }

    /** 工程内容指纹：用于识别存档里的未完成进度是否还是同一份工程。 */
    private String currentProjectHash() {
        if (this.currentProject == null) {
            return "";
        }
        if (this.cachedHashProject == this.currentProject) {
            return this.cachedProjectHash;
        }
        StringBuilder sb = new StringBuilder();
        BannerProject p = this.currentProject;
        sb.append(p.name()).append('|').append(p.rows()).append('x').append(p.cols()).append('|');
        for (Map.Entry<BannerProject.Cell, BannerDesign> e : p.designs().entrySet()) {
            sb.append(e.getKey().row()).append(',').append(e.getKey().col()).append(':')
                .append(e.getValue().baseColor().getId());
            for (PatternLayer layer : e.getValue().layers()) {
                sb.append(';').append(layer.patternId()).append(',').append(layer.colorId());
            }
            sb.append('|');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            this.cachedProjectHash = HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            this.cachedProjectHash = Integer.toHexString(sb.toString().hashCode());
        }
        this.cachedHashProject = this.currentProject;
        return this.cachedProjectHash;
    }

    private boolean projectHasSavedProgress() {
        return this.currentProject != null
            && this.config.hasProjectProgress(this.currentProjectHash(), this.currentProject.name());
    }

    // ------------------------------------------------------------------
    // 状态同步
    // ------------------------------------------------------------------

    private void containerChanged() {
        ItemStack resultStack = this.menu.getResultSlot().getItem();
        this.resultBannerPatterns = resultStack.isEmpty()
            ? null
            : resultStack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);

        ItemStack bannerStack = this.menu.getBannerSlot().getItem();
        BannerPatternLayers layers = bannerStack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);
        this.hasMaxPatterns = layers.layers().size() >= 6;
        if (this.hasMaxPatterns) {
            this.resultBannerPatterns = null;
        }

        ItemStack dyeStack = this.menu.getDyeSlot().getItem();
        if (!dyeStack.isEmpty() && dyeStack.get(DataComponents.DYE) != null) {
            this.selectedDye = dyeStack.get(DataComponents.DYE);
        }
    }
}
