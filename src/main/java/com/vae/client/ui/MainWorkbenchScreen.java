package com.vae.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.vae.client.ClientRuleState;
import com.vae.compat.CompatManager;
import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.NbtPropertyDef;
import com.vae.compat.apotheosis.ApotheosisBridge;
import com.vae.compat.apotheosis.ApotheosisBridge.AffixInfo;
import com.vae.compat.apotheosis.ApotheosisBridge.EquipmentState;
import com.vae.compat.apotheosis.ApotheosisBridge.GemInfo;
import com.vae.compat.apotheosis.ApotheosisBridge.RarityInfo;
import com.vae.compat.apotheosis.ApotheosisCompatAdapter;
import com.vae.compat.apotheosis.ApotheosisRuleData;
import com.vae.compat.apotheosis.ApotheosisRuleData.AffixEntry;
import com.vae.compat.apotheosis.ApotheosisRuleData.GemSlotEntry;
import com.vae.compat.curios.CuriosBridge;
import com.vae.compat.enchantment.EnchantmentBridge;
import com.vae.compat.enchantment.EnchantmentBridge.EnchantmentInfo;
import com.vae.compat.enchantment.EnchantmentCompatAdapter;
import com.vae.compat.enchantment.EnchantmentRuleData;
import com.vae.compat.enchantment.EnchantmentRuleData.EnchantmentEntry;
import com.vae.compat.irons.IronsSpellbooksBridge;
import com.vae.compat.irons.IronsSpellbooksBridge.SpellContainerState;
import com.vae.compat.irons.IronsSpellbooksBridge.SpellInfo;
import com.vae.compat.irons.IronsSpellbooksCompatAdapter;
import com.vae.compat.irons.SpellBindingRuleData;
import com.vae.compat.irons.SpellBindingRuleData.SpellEntry;
import com.vae.config.VaeConfig;
import com.vae.engine.AttributeRecommender;
import com.vae.engine.InstanceNbtEditor;
import com.vae.engine.ItemClassifier;
import com.vae.engine.RuleEngine;
import com.vae.model.AttributeOperationMode;
import com.vae.model.AttributeRuleAction;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.ItemGlobalRule;
import com.vae.model.NbtPropertyRule;
import com.vae.model.RulePreset;
import com.vae.model.SlotTarget;
import com.vae.model.VaeRuleSet;
import com.vae.network.EditInstanceStackC2SPacket;
import com.vae.network.ResetRulesC2SPacket;
import com.vae.network.SaveGlobalRuleC2SPacket;
import com.vae.network.UndoRedoC2SPacket;
import com.vae.network.VaeNetwork;
import com.vae.semantics.AttributeCategory;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import com.vae.semantics.PinyinSearchHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Unified 3-Workspace Anvil Calibration Workbench (Dark Deepslate Workshop style):
 * - Top shell bar hosts the 3 primary workspaces cleanly on the left
 *   (装备编辑 | 批量调校 | 规则账本) and global history/preferences on the right.
 * - Workspace 1 (装备编辑): Orthogonal source/status/mod/category browser (我的装备 / 物品库 +
 *   全部 / 已改 / 未改 + 模组与多维分类筛选), focal Anvil Calibration stage with vanilla baseline
 *   anchor ticks & piecewise practical sliders, clickable batch provenance links, Tab-chained inline
 *   numeric input, Unified Live Inspector (Tooltip + Combat Impact side by side), and 3-way Save &
 *   Continue protection.
 * - Workspace 2 (批量调校): Embedded Live Split-Pane Batch Studio (no 4-step blind wizard).
 * - Workspace 3 (规则账本): Embedded Structured Rules, Templates & Safety Ledger.
 */
public class MainWorkbenchScreen extends ScaledVaeScreen implements BatchStudioPanel.Host, RuleLedgerPanel.Host {
    private static final int GAP = 8;
    private static final int TOP_BAR_H = 30;
    private static final int BOTTOM_BAR_H = 33;
    private static final int ITEM_ROW = 28;
    private static final int SECTION_ROW = 18;
    private static final int EDITOR_ROW = 46;
    private static final int ROW_CONTROLS_Y = 22;
    private static final int ROW_CONTROL_H = 17;
    private static final int STEPPER_W = 16;
    private static final long SYNC_TIMEOUT_MS = 5000;
    private static final int MAX_DRAFT_UNDO = 40;

    private static final String[][] SCALE_OPTIONS = {
            {"0.5", "×0.5", "减半削弱"},
            {"0.8", "×0.8", "温和下调"},
            {"1.25", "×1.25", "小幅增强"},
            {"1.5", "×1.5", "显著强化"},
            {"2", "×2", "翻倍强化"}
    };

    private Workspace workspace = Workspace.EDITOR;
    private BrowserFilterLogic.SourceScope sourceScope = BrowserFilterLogic.SourceScope.MY_GEAR;
    private BrowserFilterLogic.ModifyFilter modifyFilter = BrowserFilterLogic.ModifyFilter.ALL;
    private boolean categoryFiltersExpanded = true;
    private boolean instanceMode;
    private boolean advancedMode;
    private boolean libraryOpen = true;
    private boolean inspectorOpen = true;
    private EditorNarrowView narrowView = EditorNarrowView.EDITOR;

    private boolean settingsOpen;
    private boolean presetDropdownOpen;
    private boolean scaleMenuOpen;
    private int presetScroll;
    @Nullable
    private Confirmation confirmation;
    private boolean itemTooltip;
    private boolean initialized;
    private List<String> lastTooltip = List.of();
    private long tooltipSince;

    private int boundInventorySlot = -999;
    private int boundMainHandIndex = -1;
    private String boundCurioSlotId = "";
    private int boundCurioSlotIndex = -1;
    private ItemStack selectedStack = new ItemStack(Items.DIAMOND_SWORD);
    private String selectedItemId = "minecraft:diamond_sword";
    private SlotTarget activeSlot = SlotTarget.parse("vanilla:mainhand");
    private List<SlotTarget> availableSlots = List.of();

    // Left source browser state
    private VaeEditBox itemSearchBox;
    private String activeCategory = ItemClassifier.CAT_ALL;
    private String activeModFilter = "";
    private final Map<Item, Set<String>> catalogCategoryCache = new java.util.IdentityHashMap<>();
    private int statusCountAll = 0;
    private int statusCountModified = 0;
    private int statusCountUnmodified = 0;
    private int statusCountInstanceModified = 0;
    private List<BrowserEntry> browserEntries = List.of();
    private int itemScroll = 0;

    // Center editor draft state
    private final List<EditableAttrRow> attrRows = new ArrayList<>();
    private final List<EditableNbtRow> nbtRows = new ArrayList<>();
    private List<EnchantmentEntry> origEnchants = List.of();
    @Nullable
    private EditableEnchantDraft enchantDraft;
    private boolean enchantsCollapsed = false;
    @Nullable
    private SpellContainerState origSpellState;
    @Nullable
    private EditableSpellDraft spellDraft;
    private String loadedSpellSig = "";
    private List<NbtPropertyRule> savedRawIronsRules = List.of();
    private boolean spellsCollapsed = false;
    @Nullable
    private EditableApothDraft apothDraft;
    private String loadedApothSig = "";
    private boolean apothCollapsed = false;
    private EditorSection activeSection = EditorSection.ALL;
    private final Deque<DraftSnapshot> draftUndo = new ArrayDeque<>();
    private final Deque<DraftSnapshot> draftRedo = new ArrayDeque<>();
    private DraftSnapshot baselineDraftSnapshot;

    private int editorScroll = 0;
    private final VaeScrollbar libraryScrollbar = new VaeScrollbar();
    private final VaeScrollbar editorScrollbar = new VaeScrollbar();
    private final VaeScrollbar presetScrollbar = new VaeScrollbar();
    private int draggingRowIndex = -1;
    private int draggingNbtIndex = -1;
    private int draggingApothAffixIndex = -1;
    private int draggingSliderX = 0;
    private int draggingSliderW = 80;

    @Nullable
    private EditBox inlineNumberBox;
    private InlineTargetKind inlineKind = InlineTargetKind.NONE;
    private int inlineRowIndex = -1;
    private InlineTargetKind pendingInlineKind = InlineTargetKind.NONE;
    private int pendingInlineOpenIdx = -1;

    private int draftChanges;
    private boolean hasPresetEntries;
    private String awaitingSave;
    @Nullable
    private UUID instanceRequestId;
    private long saveStarted;
    @Nullable
    private Runnable pendingAfterSave;
    private Map<String, RowState> loadedRows = Map.of();
    private final Set<AttributeCategory> collapsedGroups = EnumSet.noneOf(AttributeCategory.class);
    private boolean nbtCollapsed;
    private final List<EditorLine> editorLines = new ArrayList<>();
    private final WorkbenchAnalysis analysis = new WorkbenchAnalysis();
    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();
    private final BatchStudioPanel batchStudio = new BatchStudioPanel(this);
    private final RuleLedgerPanel ruleLedger = new RuleLedgerPanel(this);

    private int winX, winY, winW, winH;
    private int leftX, leftW, centerX, centerW, rightX, rightW, bodyY, bodyH;
    private boolean showLibrary;
    private boolean showRightPanel;
    private boolean showEditor;
    private int libraryListY, libraryListH, editorListTop, editorListBottom;
    private ButtonRect modBtnRect;
    private ButtonRect slotBtnRect;
    private ButtonRect presetBtnRect;
    private ButtonRect scaleBtnRect;
    @Nullable
    private ButtonRect apothRarityBtnRect;

    private final List<ButtonRect> topButtons = new ArrayList<>();
    private final List<ButtonRect> bottomButtons = new ArrayList<>();
    private final List<ButtonRect> headerButtons = new ArrayList<>();
    private final List<ButtonRect> libraryButtons = new ArrayList<>();
    private final List<ButtonRect> analysisButtons = new ArrayList<>();
    private final List<ButtonRect> popupButtons = new ArrayList<>();
    private final List<RowHitZone> activeRowZones = new ArrayList<>();
    private final List<EnchantRowHitZone> activeEnchantZones = new ArrayList<>();
    private final List<SpellRowHitZone> activeSpellZones = new ArrayList<>();
    private final List<ApothAffixHitZone> activeApothAffixZones = new ArrayList<>();
    private final List<ApothGemHitZone> activeApothGemZones = new ArrayList<>();

    private MainWorkbenchScreen(ItemStack initialStack, int invSlot, String curioSlotId, int curioSlotIndex,
                                boolean preferInstance, BrowserFilterLogic.SourceScope initialScope) {
        super(Component.literal("可视化属性编辑器"));
        this.libraryOpen = true;
        this.sourceScope = initialScope;
        this.boundInventorySlot = invSlot;
        this.boundCurioSlotId = curioSlotId != null ? curioSlotId : "";
        this.boundCurioSlotIndex = curioSlotIndex;
        this.advancedMode = VaeConfig.CLIENT.defaultAdvancedMode.get();
        this.instanceMode = preferInstance && hasBoundLiveStack();
        SlotTarget preferredSlot = !this.boundCurioSlotId.isEmpty() ? SlotTarget.ofCurio(this.boundCurioSlotId) : null;
        if (initialStack != null && !initialStack.isEmpty()) {
            selectItem(initialStack, invSlot, this.boundCurioSlotId, this.boundCurioSlotIndex, preferredSlot);
        } else {
            selectItem(new ItemStack(Items.DIAMOND_SWORD), -999, "", -1, null);
        }
    }

    public static MainWorkbenchScreen openFullConsole() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ItemStack held = p != null ? p.getMainHandItem() : ItemStack.EMPTY;
        if (!held.isEmpty()) {
            return new MainWorkbenchScreen(held, EditInstanceStackC2SPacket.SLOT_MAINHAND, "", -1, false, BrowserFilterLogic.SourceScope.MY_GEAR);
        }
        boolean hasAnyGear = p != null && (!CuriosBridge.getEquippedCurios(p).isEmpty() || !p.getInventory().isEmpty());
        return new MainWorkbenchScreen(new ItemStack(Items.DIAMOND_SWORD), -999, "", -1, false,
                hasAnyGear ? BrowserFilterLogic.SourceScope.MY_GEAR : BrowserFilterLogic.SourceScope.CATALOG);
    }

    public static MainWorkbenchScreen forInventoryItem(ItemStack stack, int invSlot, boolean fromHeldHotkey) {
        boolean preferInst = fromHeldHotkey && VaeConfig.CLIENT.preferInstanceModeOnHeldHotkey.get();
        if (InstanceNbtEditor.hasInstanceSnapshot(stack)) {
            preferInst = true;
        }
        return new MainWorkbenchScreen(stack, invSlot, "", -1, preferInst, BrowserFilterLogic.SourceScope.MY_GEAR);
    }

    public static MainWorkbenchScreen forCurioItem(ItemStack stack, String curioSlotId, int curioSlotIndex, boolean fromHeldHotkey) {
        boolean preferInst = fromHeldHotkey && VaeConfig.CLIENT.preferInstanceModeOnHeldHotkey.get();
        if (InstanceNbtEditor.hasInstanceSnapshot(stack)) {
            preferInst = true;
        }
        return new MainWorkbenchScreen(stack, -999, curioSlotId, curioSlotIndex, preferInst, BrowserFilterLogic.SourceScope.MY_GEAR);
    }

    public static MainWorkbenchScreen forGlobalItem(ItemStack stack) {
        return new MainWorkbenchScreen(stack, -999, "", -1, false, BrowserFilterLogic.SourceScope.CATALOG);
    }

    private boolean hasBoundLiveStack() {
        return boundInventorySlot != -999 || (!boundCurioSlotId.isEmpty() && boundCurioSlotIndex >= 0);
    }

    @Override
    protected void init() {
        closeInlineBox(true);
        dropdown.close();
        batchStudio.closePopups();
        ruleLedger.closePopups();
        computeUiScale();

        String query = itemSearchBox != null ? itemSearchBox.getValue() : "";
        itemSearchBox = new VaeEditBox(0, 0, 100, 16, Component.literal("搜索物品"));
        itemSearchBox.setFrameVisible(false);
        itemSearchBox.setHint(Component.literal("搜索物品或拼音…")
                .withStyle(style -> style.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
        itemSearchBox.setMaxLength(128);
        itemSearchBox.setValue(query);
        itemSearchBox.setResponder(s -> {
            itemScroll = 0;
            refreshBrowserEntries();
        });
        addRenderableWidget(itemSearchBox);
        computeLayout();

        catalogCategoryCache.clear();
        if (!initialized) {
            initialized = true;
        } else if (draftChanges == 0 && awaitingSave == null) {
            reloadEditorRows();
        }
        refreshBrowserEntries();

        ClientRuleState.setOnSyncListener((toast, instanceResult) -> {
            if (this.minecraft == null || this.minecraft.screen != this) return;
            refreshBrowserEntries();
            analysis.invalidate();
            boolean saved;
            if (instanceResult != null) {
                if (!instanceResult.requestId().equals(instanceRequestId)) return;
                instanceRequestId = null;
                saved = !instanceResult.stack().isEmpty();
                if (!saved) {
                    awaitingSave = null;
                    pendingAfterSave = null;
                    return;
                }
            } else {
                saved = instanceRequestId == null && awaitingSave != null && awaitingSave.equals(toast);
            }
            if (saved) awaitingSave = null;
            if (saved || (draftChanges == 0 && inlineNumberBox == null && awaitingSave == null)) {
                if (instanceResult != null) {
                    setSelectedStack(instanceResult.stack(), activeSlot);
                } else if (instanceMode) {
                    ItemStack refreshed = resolveClientBoundStack();
                    if (!refreshed.isEmpty() && refreshed.is(selectedStack.getItem())) selectedStack = refreshed.copy();
                }
                reloadEditorRows();
            }
            if (saved && pendingAfterSave != null) {
                Runnable next = pendingAfterSave;
                pendingAfterSave = null;
                next.run();
            }
        });
    }

    private void computeLayout() {
        winW = Math.min(1080, vWidth - 2 * GAP);
        winH = Math.min(650, vHeight - 2 * GAP);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;

        bodyY = winY + TOP_BAR_H + 4;
        bodyH = winH - TOP_BAR_H - (workspace == Workspace.EDITOR ? BOTTOM_BAR_H : 4) - 4;

        int contentW = winW - 2 * GAP;
        int available = contentW - 292;
        boolean dockLibrary = workspace == Workspace.EDITOR && libraryOpen && available >= 142 + GAP;
        boolean dockInspector = workspace == Workspace.EDITOR && inspectorOpen
                && available >= (dockLibrary ? 142 + GAP : 0) + 162 + GAP;

        if ((narrowView == EditorNarrowView.LIBRARY && dockLibrary)
                || (narrowView == EditorNarrowView.INSPECTOR && dockInspector)) {
            narrowView = EditorNarrowView.EDITOR;
        }

        showLibrary = workspace == Workspace.EDITOR
                && (narrowView == EditorNarrowView.LIBRARY || (narrowView == EditorNarrowView.EDITOR && dockLibrary));
        showRightPanel = workspace == Workspace.EDITOR
                && (narrowView == EditorNarrowView.INSPECTOR || (narrowView == EditorNarrowView.EDITOR && dockInspector));
        showEditor = workspace == Workspace.EDITOR && narrowView == EditorNarrowView.EDITOR;

        leftX = winX + GAP;
        leftW = showLibrary ? (showEditor ? Mth.clamp(contentW * 23 / 100, 142,
                Math.max(142, available - GAP - (dockInspector ? 162 + GAP : 0))) : contentW) : 0;
        rightW = showRightPanel ? (showEditor ? Mth.clamp(contentW * 28 / 100, 162,
                Math.max(162, available - (showLibrary ? leftW + GAP : 0) - GAP)) : contentW) : 0;
        centerX = leftX + (showLibrary && showEditor ? leftW + GAP : 0);
        centerW = contentW - (showLibrary && showEditor ? leftW + GAP : 0)
                - (showRightPanel && showEditor ? rightW + GAP : 0);
        rightX = leftX + contentW - rightW;

        if (itemSearchBox != null) {
            itemSearchBox.visible = showLibrary;
            itemSearchBox.active = showLibrary;
            itemSearchBox.setX(leftX + 18);
            itemSearchBox.setY(bodyY + 26);
            itemSearchBox.setWidth(Math.max(1, leftW - 38));
            if (!showLibrary && getFocused() == itemSearchBox) setFocused(null);
        }
        invalidateHitRegions();
    }

    private void invalidateHitRegions() {
        topButtons.clear();
        libraryButtons.clear();
        headerButtons.clear();
        analysisButtons.clear();
        bottomButtons.clear();
        popupButtons.clear();
        activeRowZones.clear();
        activeEnchantZones.clear();
        activeSpellZones.clear();
        activeApothAffixZones.clear();
        activeApothGemZones.clear();
        apothRarityBtnRect = null;
    }

    private Set<String> getCatalogCategories(Item item) {
        return catalogCategoryCache.computeIfAbsent(item, i -> ItemClassifier.classifyBase(new ItemStack(i)));
    }

    private void selectItem(ItemStack stack, int invSlot, String curioSlotId, int curioSlotIndex, @Nullable SlotTarget preferredSlot) {
        if (stack == null || stack.isEmpty()) return;
        this.boundInventorySlot = invSlot;
        LocalPlayer player = Minecraft.getInstance().player;
        this.boundMainHandIndex = invSlot == EditInstanceStackC2SPacket.SLOT_MAINHAND && player != null
                ? player.getInventory().selected : -1;
        this.boundCurioSlotId = curioSlotId != null ? curioSlotId : "";
        this.boundCurioSlotIndex = curioSlotIndex;
        if (!hasBoundLiveStack()) this.instanceMode = false;
        setSelectedStack(stack, preferredSlot);
        this.editorScroll = 0;
        closeInlineBox(false);
        reloadEditorRows();
    }

    private void setSelectedStack(ItemStack stack, @Nullable SlotTarget preferredSlot) {
        this.selectedStack = stack.copy();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        this.selectedItemId = id != null ? id.toString() : "minecraft:air";
        this.activeSlot = preferredSlot != null ? preferredSlot : ItemClassifier.resolveDefaultSlot(this.selectedStack);
        this.availableSlots = ItemClassifier.getAvailableSlotsFor(this.selectedStack);
    }

    private ItemStack resolveClientBoundStack() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return ItemStack.EMPTY;
        if (!boundCurioSlotId.isEmpty() && boundCurioSlotIndex >= 0) {
            return CuriosBridge.getEquippedCurioStack(p, boundCurioSlotId, boundCurioSlotIndex);
        }
        if (boundInventorySlot == EditInstanceStackC2SPacket.SLOT_MAINHAND) {
            return p.getInventory().selected == boundMainHandIndex ? p.getMainHandItem() : ItemStack.EMPTY;
        }
        if (boundInventorySlot == EditInstanceStackC2SPacket.SLOT_OFFHAND) return p.getOffhandItem();
        if (boundInventorySlot >= 0 && boundInventorySlot < p.getInventory().getContainerSize()) {
            return p.getInventory().getItem(boundInventorySlot);
        }
        return ItemStack.EMPTY;
    }

    private void refreshBrowserEntries() {
        String query = itemSearchBox != null ? itemSearchBox.getValue() : "";
        boolean hasQuery = query != null && !query.isBlank();
        List<BrowserEntry> entries = new ArrayList<>();
        RuleEngine engine = RuleEngine.getInstance();
        LocalPlayer player = Minecraft.getInstance().player;

        statusCountAll = 0;
        statusCountModified = 0;
        statusCountUnmodified = 0;
        statusCountInstanceModified = 0;

        if (sourceScope == BrowserFilterLogic.SourceScope.MY_GEAR) {
            List<BrowserItem> equipped = new ArrayList<>();
            List<BrowserItem> bag = new ArrayList<>();
            collectPlayerGear(player, equipped, bag);

            List<BrowserItem> eqFiltered = new ArrayList<>();
            for (BrowserItem item : equipped) {
                if (!matchesLiveNonStatusFilters(engine, item.stack(), query, hasQuery, item.badge())) continue;
                boolean modified = isLiveStackModified(engine, item.stack());
                statusCountAll++;
                if (modified) statusCountModified++;
                else statusCountUnmodified++;
                if (BrowserFilterLogic.matchesModifyStatus(modifyFilter, modified)) {
                    eqFiltered.add(item);
                }
            }

            List<BrowserItem> bagFiltered = new ArrayList<>();
            for (BrowserItem item : bag) {
                if (!matchesLiveNonStatusFilters(engine, item.stack(), query, hasQuery, item.badge())) continue;
                boolean modified = isLiveStackModified(engine, item.stack());
                statusCountAll++;
                if (modified) statusCountModified++;
                else statusCountUnmodified++;
                if (BrowserFilterLogic.matchesModifyStatus(modifyFilter, modified)) {
                    bagFiltered.add(item);
                }
            }

            if (!eqFiltered.isEmpty()) {
                entries.add(BrowserEntry.header("手持与穿戴 (" + eqFiltered.size() + ")"));
                for (BrowserItem item : eqFiltered) entries.add(BrowserEntry.item(item));
            }
            if (!bagFiltered.isEmpty()) {
                entries.add(BrowserEntry.header("背包 (" + bagFiltered.size() + ")"));
                for (BrowserItem item : bagFiltered) entries.add(BrowserEntry.item(item));
            }
        } else {
            List<BrowserItem> instFiltered = new ArrayList<>();
            for (BrowserItem item : collectPlayerInstanceModified(player)) {
                if (matchesLiveNonStatusFilters(engine, item.stack(), query, hasQuery, item.badge())) {
                    instFiltered.add(item);
                }
            }
            statusCountInstanceModified = instFiltered.size();

            List<BrowserItem> catalogMatched = new ArrayList<>();
            for (Item item : ForgeRegistries.ITEMS.getValues()) {
                if (item == Items.AIR) continue;
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                if (id == null) continue;
                if (!BrowserFilterLogic.matchesMod(activeModFilter, id.getNamespace())) continue;
                if (!BrowserFilterLogic.matchesCategory(activeCategory, getCatalogCategories(item))) continue;

                ItemStack stack = new ItemStack(item);
                int ruleMask = engine.getItemModificationMask(item);
                boolean modified = ruleMask != RuleEngine.MOD_NONE;
                if (hasQuery) {
                    String hover = stack.getHoverName().getString();
                    String modDisplay = VaeModMeta.getModDisplayName(id.getNamespace());
                    String ruleTerms = BrowserFilterLogic.ruleSearchTerms(ruleMask, false);
                    if (!PinyinSearchHelper.matches(query, List.of(), hover, id.toString(), id.getNamespace(), modDisplay, ruleTerms)) {
                        continue;
                    }
                }
                statusCountAll++;
                if (modified) statusCountModified++;
                else statusCountUnmodified++;
                if (BrowserFilterLogic.matchesModifyStatus(modifyFilter, modified)) {
                    catalogMatched.add(new BrowserItem(stack, -999, "", -1, null, ""));
                }
            }

            if (modifyFilter == BrowserFilterLogic.ModifyFilter.MODIFIED) {
                catalogMatched.sort(Comparator
                        .comparing((BrowserItem item) -> !engine.hasSingleItemRule(item.stack().getItem()))
                        .thenComparing(item -> item.stack().getHoverName().getString()));
                if (!instFiltered.isEmpty()) {
                    entries.add(BrowserEntry.header("单件铭刻 (" + instFiltered.size() + ")"));
                    for (BrowserItem item : instFiltered) entries.add(BrowserEntry.item(item));
                }
                if (!catalogMatched.isEmpty()) {
                    entries.add(BrowserEntry.header("规则已改 (" + catalogMatched.size() + ")"));
                    for (BrowserItem item : catalogMatched) entries.add(BrowserEntry.item(item));
                }
            } else if (modifyFilter == BrowserFilterLogic.ModifyFilter.UNMODIFIED) {
                catalogMatched.sort(Comparator.comparing(item -> item.stack().getHoverName().getString()));
                if (!catalogMatched.isEmpty()) {
                    entries.add(BrowserEntry.header("未改物品 (" + catalogMatched.size() + ")"));
                    for (BrowserItem item : catalogMatched) entries.add(BrowserEntry.item(item));
                }
            } else {
                catalogMatched.sort(Comparator
                        .comparing((BrowserItem item) -> !engine.isItemModified(item.stack().getItem()))
                        .thenComparing(item -> item.stack().getHoverName().getString()));
                if (!catalogMatched.isEmpty()) {
                    boolean hasSub = BrowserFilterLogic.hasSubFilters(query, activeModFilter, activeCategory);
                    entries.add(BrowserEntry.header((hasSub ? "匹配物品 (" : "全部物品 (") + catalogMatched.size() + ")"));
                    for (BrowserItem item : catalogMatched) entries.add(BrowserEntry.item(item));
                }
            }
        }

        this.browserEntries = entries;
    }

    private void collectPlayerGear(@Nullable LocalPlayer player, List<BrowserItem> equipped, List<BrowserItem> bag) {
        if (player == null) return;
        ItemStack main = player.getMainHandItem();
        if (!main.isEmpty()) {
            equipped.add(new BrowserItem(main.copy(), EditInstanceStackC2SPacket.SLOT_MAINHAND, "", -1, null, "主手"));
        }
        ItemStack off = player.getOffhandItem();
        if (!off.isEmpty()) {
            equipped.add(new BrowserItem(off.copy(), EditInstanceStackC2SPacket.SLOT_OFFHAND, "", -1,
                    SlotTarget.parse("vanilla:offhand"), "副手"));
        }
        String[] armorLabels = {"靴子", "护腿", "胸甲", "头盔"};
        for (int i = 39; i >= 36; i--) {
            ItemStack armor = player.getInventory().getItem(i);
            if (!armor.isEmpty()) {
                equipped.add(new BrowserItem(armor.copy(), i, "", -1, null, armorLabels[i - 36]));
            }
        }
        for (CuriosBridge.EquippedCurio curio : CuriosBridge.getEquippedCurios(player)) {
            SlotTarget curioSlot = SlotTarget.ofCurio(curio.slotId());
            equipped.add(new BrowserItem(curio.stack().copy(), -999, curio.slotId(), curio.index(),
                    curioSlot, curioSlot.getDisplayName()));
        }
        int selectedHotbar = player.getInventory().selected;
        for (int i = 0; i < 36; i++) {
            if (i == selectedHotbar) continue;
            ItemStack s = player.getInventory().getItem(i);
            if (!s.isEmpty()) {
                bag.add(new BrowserItem(s.copy(), i, "", -1, null, i < 9 ? "快捷栏" : "背包"));
            }
        }
    }

    private List<BrowserItem> collectPlayerInstanceModified(@Nullable LocalPlayer player) {
        List<BrowserItem> instModified = new ArrayList<>();
        if (player == null) return instModified;
        for (CuriosBridge.EquippedCurio curio : CuriosBridge.getEquippedCurios(player)) {
            if (InstanceNbtEditor.hasInstanceSnapshot(curio.stack())) {
                SlotTarget cs = SlotTarget.ofCurio(curio.slotId());
                instModified.add(new BrowserItem(curio.stack().copy(), -999, curio.slotId(), curio.index(),
                        cs, "单件 · " + cs.getDisplayName()));
            }
        }
        String[] armorLabels = {"靴子", "护腿", "胸甲", "头盔"};
        int selectedHotbar = player.getInventory().selected;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.isEmpty() || !InstanceNbtEditor.hasInstanceSnapshot(s)) continue;
            if (i == selectedHotbar) {
                instModified.add(new BrowserItem(s.copy(), EditInstanceStackC2SPacket.SLOT_MAINHAND, "", -1, null, "单件 · 主手"));
            } else if (i == 40) {
                instModified.add(new BrowserItem(s.copy(), EditInstanceStackC2SPacket.SLOT_OFFHAND, "", -1,
                        SlotTarget.parse("vanilla:offhand"), "单件 · 副手"));
            } else if (i >= 36 && i <= 39) {
                instModified.add(new BrowserItem(s.copy(), i, "", -1, null, "单件 · " + armorLabels[i - 36]));
            } else {
                instModified.add(new BrowserItem(s.copy(), i, "", -1, null, i < 9 ? "单件 · 快捷栏" : "单件 · 背包"));
            }
        }
        return instModified;
    }

    private boolean isLiveStackModified(RuleEngine engine, ItemStack stack) {
        return engine.isItemModified(stack.getItem()) || InstanceNbtEditor.hasInstanceSnapshot(stack);
    }

    private boolean matchesLiveNonStatusFilters(RuleEngine engine, ItemStack stack, String query, boolean hasQuery, String badge) {
        if (stack.isEmpty()) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return false;
        if (!BrowserFilterLogic.matchesMod(activeModFilter, id.getNamespace())) return false;
        if (!BrowserFilterLogic.matchesCategory(activeCategory, ItemClassifier.classifyBase(stack))) return false;
        if (!hasQuery) return true;
        String modDisplay = VaeModMeta.getModDisplayName(id.getNamespace());
        int ruleMask = engine.getItemModificationMask(stack.getItem());
        String ruleTerms = BrowserFilterLogic.ruleSearchTerms(ruleMask, InstanceNbtEditor.hasInstanceSnapshot(stack));
        return PinyinSearchHelper.matches(query, List.of(), stack.getHoverName().getString(),
                id.toString(), id.getNamespace(), modDisplay, badge, ruleTerms);
    }

    private void reloadEditorRows() {
        attrRows.clear();
        nbtRows.clear();
        draftUndo.clear();
        draftRedo.clear();
        closeInlineBox(false);

        RuleEngine engine = RuleEngine.getInstance();
        // Vanilla instance rows author the persistent layer. The inspector shows the
        // effective result, including Forge contributions such as affixes and gems.
        boolean editsStaticModifiers = instanceMode && activeSlot.isVanilla();
        Map<String, List<RuleEngine.ModifierState>> baseline = editsStaticModifiers
                ? engine.getStaticVanillaModifiers(selectedStack, activeSlot.toEquipmentSlot())
                : engine.getBaselineModifiers(selectedStack, activeSlot);
        ItemGlobalRule existingGlobal = engine.getRuleSet().itemRules.get(selectedItemId);

        Map<String, AttributeRuleEntry> savedByAttr = new LinkedHashMap<>();
        if (!instanceMode && existingGlobal != null && existingGlobal.slots != null) {
            List<AttributeRuleEntry> slotEntries = existingGlobal.slots.get(activeSlot.getId());
            if (slotEntries != null) {
                for (AttributeRuleEntry e : slotEntries) {
                    if (e != null && e.attributeId != null) {
                        savedByAttr.put(e.attributeId.toLowerCase(Locale.ROOT), e.copy());
                    }
                }
            }
        }

        RuleEngine.EvaluationResult currentEval = editsStaticModifiers
                ? new RuleEngine.EvaluationResult(baseline, Set.of(), Map.of())
                : engine.inspectWithTrace(selectedStack, activeSlot);
        Set<String> allAttrIds = new LinkedHashSet<>();
        allAttrIds.addAll(baseline.keySet());
        allAttrIds.addAll(currentEval.finalModifiers.keySet());
        allAttrIds.addAll(savedByAttr.keySet());

        for (String attrId : allAttrIds) {
            AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(attrId);
            List<RuleEngine.ModifierState> baseMods = baseline.get(attrId);
            boolean isBaseline = baseMods != null && !baseMods.isEmpty();
            double baseDisplay = isBaseline ? RuleEngine.computeDisplayFinalValue(attrId, baseMods) : 0.0;
            AttributeOperationMode baseOp = isBaseline ? RuleEngine.dominantOperation(baseMods) : sem.recommendedOperation();

            EditableAttrRow row = new EditableAttrRow();
            row.attributeId = attrId;
            row.semantic = sem;
            row.isBaseline = isBaseline;
            row.baselineDisplayValue = baseDisplay;
            row.operation = baseOp;
            row.traces = currentEval.traces.getOrDefault(attrId, List.of());
            row.governingBatchId = editsStaticModifiers ? null : findGoverningBatchRuleId(selectedStack, attrId);

            AttributeRuleEntry saved = savedByAttr.get(attrId);
            if (saved != null) {
                if (saved.action == AttributeRuleAction.REMOVE) {
                    row.removed = true;
                    row.currentValue = baseDisplay;
                    row.modifiedByUser = true;
                } else if (saved.action == AttributeRuleAction.SET_FINAL_VALUE) {
                    row.operation = saved.operation != null ? saved.operation : baseOp;
                    row.currentValue = saved.value;
                    row.modifiedByUser = true;
                } else if (saved.action == AttributeRuleAction.ADD) {
                    row.operation = saved.operation != null ? saved.operation : sem.recommendedOperation();
                    row.currentValue = saved.value;
                    row.modifiedByUser = true;
                    row.isPureAddition = !isBaseline;
                } else if (saved.action == AttributeRuleAction.SCALE) {
                    row.currentValue = currentEval.finalModifiers.containsKey(attrId)
                            ? RuleEngine.computeDisplayFinalValue(attrId, currentEval.finalModifiers.get(attrId))
                            : baseDisplay * saved.value;
                    row.modifiedByUser = true;
                }
            } else if (currentEval.finalModifiers.containsKey(attrId)) {
                List<RuleEngine.ModifierState> evalMods = currentEval.finalModifiers.get(attrId);
                row.operation = RuleEngine.dominantOperation(evalMods);
                row.currentValue = RuleEngine.computeDisplayFinalValue(attrId, evalMods);
                row.fromBatchOnly = currentEval.touchedAttributes.contains(attrId);
            } else {
                row.currentValue = baseDisplay;
            }
            attrRows.add(row);
        }

        Map<String, NbtPropertyRule> savedNbtMap = new LinkedHashMap<>();
        if (!instanceMode && existingGlobal != null && existingGlobal.nbtProperties != null) {
            for (NbtPropertyRule nr : existingGlobal.nbtProperties) {
                savedNbtMap.put(nr.adapterId + ":" + nr.propertyKey, nr);
            }
        }

        for (INbtCompatAdapter adapter : CompatManager.getInstance().getAdaptersForStack(selectedStack)) {
            for (NbtPropertyDef def : adapter.getPropertiesFor(selectedStack)) {
                if (!instanceMode && adapter.isInstanceOnly(def.key())) continue;
                EditableNbtRow nRow = new EditableNbtRow();
                nRow.def = def;
                if (def.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
                    nRow.origBool = adapter.readBoolean(selectedStack, def.key());
                    nRow.boolValue = nRow.origBool;
                } else {
                    nRow.origNum = adapter.readNumeric(selectedStack, def.key());
                    nRow.numValue = nRow.origNum;
                }
                NbtPropertyRule saved = savedNbtMap.get(def.adapterId() + ":" + def.key());
                if (saved != null) {
                    nRow.savedRule = saved;
                    nRow.modified = true;
                    if (def.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
                        nRow.boolValue = saved.boolValue;
                    } else if ("SCALE".equals(saved.mode)) {
                        nRow.numValue = nRow.origNum * saved.numericValue;
                    } else if ("ADD".equals(saved.mode)) {
                        nRow.numValue = nRow.origNum + saved.numericValue;
                    } else {
                        nRow.numValue = saved.numericValue;
                    }
                }
                nbtRows.add(nRow);
            }
        }

        if (instanceMode) {
            origEnchants = EnchantmentBridge.readEnchantments(selectedStack);
            enchantDraft = EditableEnchantDraft.fromEntries(origEnchants);
            enchantsCollapsed = origEnchants.isEmpty() && attrRows.size() >= 4;
        } else {
            origEnchants = List.of();
            enchantDraft = null;
            enchantsCollapsed = true;
        }

        savedRawIronsRules = List.of();
        if (IronsSpellbooksBridge.isLoaded()) {
            ItemStack baseProbe = instanceMode ? selectedStack.copy() : new ItemStack(selectedStack.getItem());
            origSpellState = IronsSpellbooksBridge.readContainer(baseProbe);
            List<NbtPropertyRule> rawIrons = new ArrayList<>();
            ItemStack currentProbe = baseProbe.copy();
            if (!instanceMode && existingGlobal != null && existingGlobal.nbtProperties != null) {
                IronsSpellbooksCompatAdapter ironsAdapter = new IronsSpellbooksCompatAdapter();
                for (NbtPropertyRule nr : existingGlobal.nbtProperties) {
                    if (IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(nr.adapterId)) {
                        rawIrons.add(nr.copy());
                        ironsAdapter.applyRule(currentProbe, nr);
                    }
                }
            }
            savedRawIronsRules = rawIrons;
            SpellContainerState effectiveSpells = !rawIrons.isEmpty()
                    ? IronsSpellbooksBridge.readContainer(currentProbe)
                    : origSpellState;
            spellDraft = EditableSpellDraft.fromState(effectiveSpells, !rawIrons.isEmpty());
            spellsCollapsed = !spellDraft.present && spellDraft.spells.isEmpty()
                    && !IronsSpellbooksBridge.isInnateSpellItem(selectedStack.getItem());
        } else {
            origSpellState = null;
            spellDraft = null;
            spellsCollapsed = true;
        }

        if (ApotheosisBridge.isLoaded() && ApotheosisBridge.supportsStack(selectedStack)) {
            ItemStack apothProbe = instanceMode ? selectedStack.copy() : new ItemStack(selectedStack.getItem());
            EquipmentState apothState = ApotheosisBridge.readState(apothProbe);
            NbtPropertyRule savedSock = !instanceMode ? savedNbtMap.get(ApotheosisCompatAdapter.ADAPTER_ID + ":" + ApotheosisCompatAdapter.PROP_SOCKETS) : null;
            apothDraft = EditableApothDraft.fromState(apothState, savedSock);
            apothCollapsed = !apothState.hasAnyData() && savedSock == null && !apothState.gemItem();
        } else {
            apothDraft = null;
            apothCollapsed = true;
        }

        // Auto-focus Apotheosis section when editing a standalone Apotheosis Gem; otherwise clamp unavailable sections
        if (apothDraft != null && apothDraft.gemItem) {
            activeSection = EditorSection.APOTHEOSIS;
        } else {
            ensureActiveSectionValid();
        }

        loadedRows = snapshotRows();
        loadedSpellSig = spellDraft != null ? spellDraft.signature() : "";
        loadedApothSig = apothDraft != null ? apothDraft.signature(instanceMode) : "";
        baselineDraftSnapshot = captureDraftSnapshot();
        updateDraft();
    }

    private void ensureActiveSectionValid() {
        if (activeSection == EditorSection.APOTHEOSIS && apothDraft == null) {
            activeSection = EditorSection.ALL;
        } else if (activeSection == EditorSection.SPELLS && spellDraft == null) {
            activeSection = EditorSection.ALL;
        } else if (activeSection == EditorSection.NBT && nbtRows.isEmpty()) {
            activeSection = EditorSection.ALL;
        }
    }

    @Nullable
    private String findGoverningBatchRuleId(ItemStack stack, String attrId) {
        RuleEngine engine = RuleEngine.getInstance();
        VaeRuleSet rs = engine.getRuleSet();
        if (rs.batchRules == null) return null;
        for (BatchRule br : rs.batchRules) {
            if (br == null || !br.enabled || br.actions == null) continue;
            if (!engine.matchesSelector(stack, br.selector)) continue;
            for (BatchAction a : br.actions) {
                if (a == null || a.isNbtAction()) continue;
                if ("*".equals(a.attributeId) || (a.attributeId != null && a.attributeId.equalsIgnoreCase(attrId))) {
                    return br.id;
                }
            }
        }
        return null;
    }

    private DraftSnapshot captureDraftSnapshot() {
        List<EditableAttrRow> aCopy = new ArrayList<>(attrRows.size());
        for (EditableAttrRow r : attrRows) aCopy.add(r.copy());
        List<EditableNbtRow> nCopy = new ArrayList<>(nbtRows.size());
        for (EditableNbtRow r : nbtRows) nCopy.add(r.copy());
        return new DraftSnapshot(aCopy, nCopy, spellDraft != null ? spellDraft.copy() : null,
                enchantDraft != null ? enchantDraft.copy() : null,
                apothDraft != null ? apothDraft.copy() : null);
    }

    private void restoreDraftSnapshot(DraftSnapshot snap) {
        if (snap == null) return;
        closeInlineBox(false);
        attrRows.clear();
        for (EditableAttrRow r : snap.attrs()) attrRows.add(r.copy());
        nbtRows.clear();
        for (EditableNbtRow r : snap.nbts()) nbtRows.add(r.copy());
        spellDraft = snap.spells() != null ? snap.spells().copy() : null;
        enchantDraft = snap.enchants() != null ? snap.enchants().copy() : null;
        apothDraft = snap.apoth() != null ? snap.apoth().copy() : null;
        updateDraft();
    }

    private void pushDraftUndo() {
        draftUndo.push(captureDraftSnapshot());
        while (draftUndo.size() > MAX_DRAFT_UNDO) {
            draftUndo.removeLast();
        }
        draftRedo.clear();
    }

    private void undoDraft() {
        if (draftUndo.isEmpty()) return;
        draftRedo.push(captureDraftSnapshot());
        restoreDraftSnapshot(draftUndo.pop());
        ClientRuleState.showToast("已撤销上一步改动");
    }

    private void redoDraft() {
        if (draftRedo.isEmpty()) return;
        draftUndo.push(captureDraftSnapshot());
        restoreDraftSnapshot(draftRedo.pop());
        ClientRuleState.showToast("已重做上一步改动");
    }

    private void discardDraft() {
        if (draftChanges == 0) return;
        pushDraftUndo();
        restoreDraftSnapshot(baselineDraftSnapshot);
        ClientRuleState.showToast("已撤销本次未保存改动");
    }

    private Map<String, RowState> snapshotRows() {
        Map<String, RowState> current = new LinkedHashMap<>();
        for (EditableAttrRow row : attrRows) {
            current.put(row.attributeId, new RowState(row.currentValue, row.operation, row.modifiedByUser, row.removed));
        }
        for (EditableNbtRow row : nbtRows) {
            current.put(row.stateKey(), row.state());
        }
        return current;
    }

    private void updateDraft() {
        Map<String, RowState> current = snapshotRows();
        Set<String> keys = new LinkedHashSet<>(loadedRows.keySet());
        keys.addAll(current.keySet());
        int spellDiff = (spellDraft != null && !Objects.equals(loadedSpellSig, spellDraft.signature())) ? 1 : 0;
        int enchantDiff = (instanceMode && enchantDraft != null)
                ? EnchantmentRuleData.countDiffs(origEnchants, enchantDraft.entries) : 0;
        int apothDiff = apothDraft != null ? apothDraft.countDiffs(instanceMode, loadedApothSig) : 0;
        draftChanges = (int) keys.stream().filter(key -> !Objects.equals(loadedRows.get(key), current.get(key))).count()
                + spellDiff + enchantDiff + apothDiff;
        // Check once per draft change; probing this in render serialized gem profiles every frame.
        hasPresetEntries = !collectCandidateAttrEntries().isEmpty() || !collectCandidateNbtRules().isEmpty();
        analysis.invalidate();
        refreshApothSocketCapacity();
        rebuildEditorLines();
    }

    /**
     * Smart flat-vs-grouped layout respecting the active EditorSection filter:
     * - ALL shows all applicable modules in a clean vertical sequence with collapsible headers.
     * - Clicking any section pill (属性 / 附魔 / 神化 / 法术 / 耐久) focuses solely on that module,
     *   auto-expanded at top with zero hunting or scroll fatigue.
     */
    private void rebuildEditorLines() {
        editorLines.clear();
        ensureActiveSectionValid();
        boolean showAll = activeSection == EditorSection.ALL;

        if (showAll || activeSection == EditorSection.ATTRS) {
            Set<AttributeCategory> usedCategories = EnumSet.noneOf(AttributeCategory.class);
            for (EditableAttrRow row : attrRows) {
                usedCategories.add(row.semantic.category());
            }
            boolean useGroupHeaders = attrRows.size() >= 5 && usedCategories.size() >= 2;
            if (!useGroupHeaders) {
                for (int i = 0; i < attrRows.size(); i++) {
                    editorLines.add(new EditorLine(LineType.ATTR_ROW, null, i, 0));
                }
            } else {
                for (AttributeCategory group : AttributeCategory.values()) {
                    int start = editorLines.size();
                    for (int i = 0; i < attrRows.size(); i++) {
                        if (attrRows.get(i).semantic.category() == group) {
                            editorLines.add(new EditorLine(LineType.ATTR_ROW, null, i, 0));
                        }
                    }
                    int count = editorLines.size() - start;
                    if (count == 0) continue;
                    if (showAll && collapsedGroups.contains(group)) editorLines.subList(start, editorLines.size()).clear();
                    editorLines.add(start, new EditorLine(LineType.ATTR_GROUP, group, -1, count));
                }
            }
        }

        if (showAll || activeSection == EditorSection.ENCHANTS) {
            if (instanceMode && enchantDraft != null) {
                if (showAll) {
                    editorLines.add(new EditorLine(LineType.ENCHANT_HEADER, null, -1, enchantDraft.entries.size()));
                }
                if (!showAll || !enchantsCollapsed) {
                    if (enchantDraft.entries.isEmpty()) {
                        editorLines.add(new EditorLine(LineType.ENCHANT_EMPTY, null, -1, 0));
                    } else {
                        for (int i = 0; i < enchantDraft.entries.size(); i++) {
                            editorLines.add(new EditorLine(LineType.ENCHANT_ROW, null, i, 0));
                        }
                    }
                }
            } else if (activeSection == EditorSection.ENCHANTS) {
                editorLines.add(new EditorLine(LineType.ENCHANT_INSTANCE_HINT, null, -1, 0));
            }
        }

        if ((showAll || activeSection == EditorSection.APOTHEOSIS) && apothDraft != null) {
            if (showAll) {
                editorLines.add(new EditorLine(LineType.APOTH_HEADER, null, -1, apothDraft.profile.affixes.size()));
            }
            if (!showAll || !apothCollapsed) {
                if (apothDraft.gemItem) {
                    if (instanceMode) {
                        editorLines.add(new EditorLine(LineType.APOTH_GEM_ITEM_PANEL, null, -1, 0));
                    } else {
                        editorLines.add(new EditorLine(LineType.APOTH_INSTANCE_HINT, null, -1, 0));
                    }
                } else {
                    editorLines.add(new EditorLine(LineType.APOTH_SOCKET_BAR, null, -1, apothDraft.sockets));
                    if (instanceMode) {
                        editorLines.add(new EditorLine(LineType.APOTH_RARITY_BAR, null, -1, 0));
                        editorLines.add(new EditorLine(LineType.APOTH_AFFIX_SUBHEADER, null, -1, apothDraft.profile.affixes.size()));
                        if (apothDraft.profile.affixes.isEmpty()) {
                            editorLines.add(new EditorLine(LineType.APOTH_AFFIX_EMPTY, null, -1, 0));
                        } else {
                            for (int i = 0; i < apothDraft.profile.affixes.size(); i++) {
                                editorLines.add(new EditorLine(LineType.APOTH_AFFIX_ROW, null, i, 0));
                            }
                        }
                        editorLines.add(new EditorLine(LineType.APOTH_GEM_SUBHEADER, null, -1, apothDraft.profile.gems.size()));
                        if (apothDraft.profile.gems.isEmpty()) {
                            editorLines.add(new EditorLine(LineType.APOTH_GEM_EMPTY, null, -1, 0));
                        } else {
                            for (int i = 0; i < apothDraft.profile.gems.size(); i++) {
                                editorLines.add(new EditorLine(LineType.APOTH_GEM_ROW, null, i, 0));
                            }
                        }
                    } else {
                        editorLines.add(new EditorLine(LineType.APOTH_INSTANCE_HINT, null, -1, 0));
                    }
                }
            }
        }

        if ((showAll || activeSection == EditorSection.SPELLS) && spellDraft != null) {
            if (showAll) {
                editorLines.add(new EditorLine(LineType.SPELL_HEADER, null, -1, spellDraft.spells.size()));
            }
            if (!showAll || !spellsCollapsed) {
                editorLines.add(new EditorLine(LineType.SPELL_CONTROLS, null, -1, 0));
                if (spellDraft.spells.isEmpty()) {
                    editorLines.add(new EditorLine(LineType.SPELL_EMPTY, null, -1, 0));
                } else {
                    for (int i = 0; i < spellDraft.spells.size(); i++) {
                        editorLines.add(new EditorLine(LineType.SPELL_ROW, null, i, 0));
                    }
                }
            }
        }
        if ((showAll || activeSection == EditorSection.NBT) && !nbtRows.isEmpty()) {
            if (showAll) {
                editorLines.add(new EditorLine(LineType.NBT_GROUP, null, -1, nbtRows.size()));
            }
            if (!showAll || !nbtCollapsed) {
                for (int i = 0; i < nbtRows.size(); i++) {
                    editorLines.add(new EditorLine(LineType.NBT_ROW, null, i, 0));
                }
            }
        }
    }

    @Override
    public void tick() {
        if (itemSearchBox != null && itemSearchBox.isFocused()) itemSearchBox.tick();
        if (inlineNumberBox != null && inlineNumberBox.isFocused()) inlineNumberBox.tick();
        if (workspace == Workspace.BATCH) batchStudio.tick();
        else if (workspace == Workspace.LEDGER) ruleLedger.tick();
        if (awaitingSave != null && System.currentTimeMillis() - saveStarted >= SYNC_TIMEOUT_MS) {
            awaitingSave = null;
            instanceRequestId = null;
            pendingAfterSave = null;
            ClientRuleState.showToast("未收到保存确认，草稿仍保留");
        }
    }

    private List<AttributeRuleEntry> collectCandidateAttrEntries() {
        List<AttributeRuleEntry> list = new ArrayList<>();
        for (EditableAttrRow row : attrRows) {
            if (!row.modifiedByUser) continue;
            if (row.removed) {
                list.add(AttributeRuleEntry.remove(row.attributeId));
            } else if (row.isBaseline) {
                AttributeRuleEntry e = AttributeRuleEntry.setFinal(row.attributeId, row.currentValue);
                e.operation = row.operation;
                list.add(e);
            } else {
                list.add(AttributeRuleEntry.add(row.attributeId, row.currentValue, row.operation));
            }
        }
        return list;
    }

    private List<NbtPropertyRule> collectCandidateNbtRules() {
        List<NbtPropertyRule> list = new ArrayList<>();
        for (EditableNbtRow nr : nbtRows) {
            if (!nr.modified) continue;
            if (nr.savedRule != null && nr.state().equals(loadedRows.get(nr.stateKey()))) {
                list.add(nr.savedRule.copy());
            } else if (nr.def.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
                list.add(NbtPropertyRule.setBool(nr.def.adapterId(), nr.def.key(), nr.boolValue));
            } else {
                list.add(NbtPropertyRule.setNumber(nr.def.adapterId(), nr.def.key(), nr.numValue));
            }
        }
        if (instanceMode && enchantDraft != null
                && EnchantmentRuleData.countDiffs(origEnchants, enchantDraft.entries) > 0) {
            list.add(enchantDraft.toRule());
        }
        if (spellDraft != null && spellDraft.modified) {
            boolean unchangedFromSaved = !instanceMode && !savedRawIronsRules.isEmpty()
                    && Objects.equals(loadedSpellSig, spellDraft.signature());
            if (unchangedFromSaved) {
                for (NbtPropertyRule r : savedRawIronsRules) list.add(r.copy());
            } else {
                list.add(spellDraft.toRule(IronsSpellbooksBridge.isInnateSpellItem(selectedStack.getItem())));
            }
        }
        if (apothDraft != null) {
            // Order matters: apply PROP_PROFILE (gems/affixes/rarity) BEFORE PROP_SOCKETS so
            // removing gems and shrinking sockets in the same commit never triggers the gem guard.
            if (instanceMode && apothDraft.hasProfileDiff()) {
                list.add(apothDraft.toProfileRule());
            }
            if (!apothDraft.gemItem && apothDraft.shouldEmitSocketsRule(instanceMode)) {
                list.add(apothDraft.toSocketsRule(instanceMode));
            }
        }
        return list;
    }

    private List<WorkbenchAnalysis.NbtPreviewEntry> collectNbtPreviewEntries() {
        List<WorkbenchAnalysis.NbtPreviewEntry> list = new ArrayList<>(nbtRows.size());
        for (EditableNbtRow nr : nbtRows) {
            list.add(new WorkbenchAnalysis.NbtPreviewEntry(
                    nr.def.adapterId(), nr.def.key(), nr.def.zhName(), nr.def.valueType(),
                    nr.origNum, nr.numValue, nr.origBool, nr.boolValue, nr.modified));
        }
        return list;
    }

    private void saveChanges() {
        closeInlineBox(true);
        if (draftChanges == 0 || awaitingSave != null) return;
        List<AttributeRuleEntry> entries = collectCandidateAttrEntries();
        List<NbtPropertyRule> nbtRules = collectCandidateNbtRules();

        if (instanceMode && hasBoundLiveStack()) {
            sendInstanceEdit(entries, nbtRules, false);
            return;
        }
        awaitingSave = "已保存全局属性规则: " + selectedItemId;
        ItemGlobalRule existing = RuleEngine.getInstance().getRuleSet().itemRules.get(selectedItemId);
        ItemGlobalRule next = existing != null ? existing.copy() : new ItemGlobalRule(selectedItemId);
        if (entries.isEmpty()) next.slots.remove(activeSlot.getId());
        else next.slots.put(activeSlot.getId(), entries);
        next.nbtProperties.removeIf(rule -> nbtRows.stream().anyMatch(row ->
                row.def.adapterId().equals(rule.adapterId) && row.def.key().equals(rule.propertyKey)));
        boolean spellDraftChanged = spellDraft != null && !Objects.equals(loadedSpellSig, spellDraft.signature());
        if (spellDraft != null && (spellDraft.modified || spellDraftChanged)) {
            next.nbtProperties.removeIf(rule -> IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(rule.adapterId));
        }
        if (apothDraft != null && !apothDraft.gemItem) {
            next.nbtProperties.removeIf(ApotheosisCompatAdapter::isSocketsRule);
        }
        next.nbtProperties.addAll(nbtRules);
        VaeNetwork.sendToServer(new SaveGlobalRuleC2SPacket(selectedItemId, next.isEmpty() ? null : next));
        saveStarted = System.currentTimeMillis();
    }

    private void resetCurrentItem() {
        closeInlineBox(false);
        if (instanceMode && hasBoundLiveStack()) {
            sendInstanceEdit(List.of(), List.of(), true);
        } else {
            reloadEditorRows();
            VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESET_SINGLE_ITEM, selectedItemId));
        }
    }

    private void sendInstanceEdit(List<AttributeRuleEntry> entries, List<NbtPropertyRule> nbtRules, boolean restore) {
        instanceRequestId = UUID.randomUUID();
        EditInstanceStackC2SPacket packet = !boundCurioSlotId.isEmpty() && boundCurioSlotIndex >= 0
                ? EditInstanceStackC2SPacket.forCurio(instanceRequestId, boundCurioSlotId, boundCurioSlotIndex,
                        selectedStack, activeSlot, entries, nbtRules, restore)
                : new EditInstanceStackC2SPacket(instanceRequestId, boundInventorySlot, boundMainHandIndex,
                        selectedStack, activeSlot, entries, nbtRules, restore);
        awaitingSave = restore ? EditInstanceStackC2SPacket.RESTORED : EditInstanceStackC2SPacket.SAVED;
        saveStarted = System.currentTimeMillis();
        VaeNetwork.sendToServer(packet);
    }

    private void applyWholeItemMultiplier(double mult) {
        closeInlineBox(true);
        pushDraftUndo();
        boolean changed = false;
        for (EditableAttrRow row : attrRows) {
            if (row.removed) continue;
            double v = row.currentValue * mult;
            if (row.semantic.showsAsPercent(row.operation)) {
                v = Math.round(v * 1000.0) / 1000.0;
            } else {
                v = Math.round(v * 10.0) / 10.0;
                if ("minecraft:generic.attack_speed".equals(row.attributeId)) v = Math.max(0.1, v);
            }
            row.currentValue = v;
            row.modifiedByUser = true;
            changed = true;
        }
        for (EditableNbtRow nr : nbtRows) {
            if (nr.def.supportsBatchScale() && nr.def.valueType() != NbtPropertyDef.ValueType.BOOLEAN) {
                nr.numValue = nr.def.valueType() == NbtPropertyDef.ValueType.INT
                        ? Math.max(nr.def.min(), Math.round(nr.numValue * mult))
                        : Math.max(nr.def.min(), Math.round(nr.numValue * mult * 10.0) / 10.0);
                nr.modified = true;
                changed = true;
            }
        }
        if (changed) {
            updateDraft();
            ClientRuleState.showToast("已整体缩放 ×" + AttributeSemantic.formatCompact(mult));
        } else if (!draftUndo.isEmpty()) {
            draftUndo.pop();
        }
    }

    private void applyPreset(RulePreset preset) {
        if (preset == null) return;
        pushDraftUndo();
        for (AttributeRuleEntry pe : preset.entries) {
            if (pe == null || pe.attributeId == null) continue;
            if (RuleEngine.resolveAttribute(pe.attributeId) == null) continue;

            EditableAttrRow existing = null;
            for (EditableAttrRow r : attrRows) {
                if (r.attributeId.equalsIgnoreCase(pe.attributeId)) {
                    existing = r;
                    break;
                }
            }
            if (pe.action == AttributeRuleAction.SCALE && existing != null) {
                existing.currentValue = Math.round(existing.currentValue * pe.value * 10.0) / 10.0;
                existing.modifiedByUser = true;
                existing.removed = false;
            } else if (existing != null) {
                existing.currentValue = pe.value;
                existing.operation = pe.operation;
                existing.modifiedByUser = true;
                existing.removed = false;
            } else {
                AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(pe.attributeId);
                EditableAttrRow row = new EditableAttrRow();
                row.attributeId = pe.attributeId;
                row.semantic = sem;
                row.isBaseline = false;
                row.isPureAddition = true;
                row.operation = pe.operation != null ? pe.operation : sem.recommendedOperation();
                row.currentValue = pe.value;
                row.modifiedByUser = true;
                attrRows.add(row);
            }
        }
        ItemStack spellProbe = null;
        IronsSpellbooksCompatAdapter ironsAdapter = null;
        boolean spellPresetApplied = false;
        for (NbtPropertyRule rule : preset.nbtEntries) {
            if (rule == null || rule.mode == null) continue;
            if (EnchantmentCompatAdapter.ADAPTER_ID.equals(rule.adapterId)
                    && EnchantmentCompatAdapter.PROP_ENCHANTMENTS.equals(rule.propertyKey)) {
                if (instanceMode && enchantDraft != null) {
                    EnchantmentRuleData data = EnchantmentRuleData.fromJson(rule.stringValue);
                    if (data != null) {
                        enchantDraft.entries.clear();
                        for (EnchantmentEntry e : data.enchantments) {
                            enchantDraft.entries.add(e.copy());
                        }
                        enchantsCollapsed = false;
                    }
                }
                continue;
            }
            if (IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(rule.adapterId) && spellDraft != null) {
                if (spellProbe == null) {
                    spellProbe = new ItemStack(selectedStack.getItem());
                    IronsSpellbooksBridge.writeContainer(spellProbe, spellDraft.toState());
                    ironsAdapter = new IronsSpellbooksCompatAdapter();
                }
                if (ironsAdapter.applyRule(spellProbe, rule)) {
                    spellPresetApplied = true;
                }
                continue;
            }
            if (ApotheosisCompatAdapter.ADAPTER_ID.equals(rule.adapterId) && apothDraft != null) {
                if (ApotheosisCompatAdapter.PROP_SOCKETS.equals(rule.propertyKey) && !apothDraft.gemItem) {

                    int desiredBase = ApotheosisCompatAdapter.evaluateSocketRule(apothDraft.sockets, rule);
                    if (desiredBase < 0) continue;
                    int candidateBase = instanceMode
                            ? findApothBaseWithCapacity(apothDraft.profile, desiredBase) : desiredBase;
                    if (candidateBase < 0) continue;
                    apothDraft.sockets = candidateBase;
                    apothDraft.socketsModified = true;
                    apothDraft.savedSocketRule = null;
                    apothCollapsed = false;
                } else if (ApotheosisCompatAdapter.PROP_PROFILE.equals(rule.propertyKey) && instanceMode) {
                    ApotheosisRuleData parsed = ApotheosisRuleData.fromJson(rule.stringValue);
                    if (parsed != null && parsed.gemItemMode == apothDraft.gemItem) {
                        ApotheosisRuleData portable = ApotheosisBridge.forPortablePreset(parsed);
                        if (!apothDraft.gemItem) {
                            int base = findApothBaseWithCapacity(portable, apothDraft.sockets);
                            if (base < 0) continue;
                            apothDraft.socketsModified |= base != apothDraft.sockets;
                            apothDraft.sockets = base;
                        }
                        apothDraft.profile = portable;
                        apothCollapsed = false;
                    }
                }
                continue;
            }
            if (!Double.isFinite(rule.numericValue)) continue;
            for (EditableNbtRow row : nbtRows) {
                if (!row.def.adapterId().equals(rule.adapterId) || !row.def.key().equals(rule.propertyKey)) continue;
                if (row.def.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
                    row.boolValue = rule.boolValue;
                } else {
                    double value = switch (rule.mode) {
                        case "SCALE" -> row.numValue * rule.numericValue;
                        case "ADD" -> row.numValue + rule.numericValue;
                        default -> rule.numericValue;
                    };
                    row.numValue = Mth.clamp(value, row.def.min(), row.def.max());
                    if (row.def.valueType() == NbtPropertyDef.ValueType.INT) row.numValue = Math.round(row.numValue);
                }
                row.modified = true;
                break;
            }
        }
        if (spellPresetApplied && spellProbe != null) {
            spellDraft = EditableSpellDraft.fromState(IronsSpellbooksBridge.readContainer(spellProbe), true);
            spellsCollapsed = false;
        }
        updateDraft();
        presetDropdownOpen = false;
        ClientRuleState.showToast("已套用「" + preset.name + "」");
    }

    private void saveCurrentAsPreset() {
        List<AttributeRuleEntry> entries = collectCandidateAttrEntries();
        List<NbtPropertyRule> nbtEntries = collectCandidateNbtRules();
        if (entries.isEmpty() && nbtEntries.isEmpty()) {
            ClientRuleState.showToast("请先修改或添加至少一项属性再存为模板");
            return;
        }
        RulePreset preset = new RulePreset(
                UUID.randomUUID().toString(),
                selectedStack.getHoverName().getString() + "方案",
                "保存自 " + selectedStack.getHoverName().getString() + " (" + (entries.size() + nbtEntries.size()) + "项属性)",
                "custom"
        );
        preset.entries.addAll(entries);
        preset.nbtEntries.addAll(nbtEntries);
        VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.SAVE_PRESET, VaeRuleSet.GSON.toJson(preset)));
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mx, int my, float partialTick) {
        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        invalidateHitRegions();
        itemTooltip = false;
        List<String> tip = new ArrayList<>();

        boolean popup = settingsOpen || presetDropdownOpen || scaleMenuOpen
                || confirmation != null || dropdown.isOpen()
                || batchStudio.isDropdownOpen() || ruleLedger.isDropdownOpen();
        int bodyMx = popup ? -1 : mx;
        int bodyMy = popup ? -1 : my;

        renderTopShellBar(gg, bodyMx, bodyMy, tip);

        if (workspace == Workspace.EDITOR) {
            if (showLibrary && showEditor) {
                VaeDrawHelper.drawGrooveV(gg, leftX + leftW + GAP / 2 - 1, bodyY + 2, bodyH - 4);
            }
            if (showRightPanel && showEditor) {
                VaeDrawHelper.drawGrooveV(gg, rightX - GAP / 2 - 1, bodyY + 2, bodyH - 4);
            }
            if (showLibrary) renderLibrary(gg, bodyMx, bodyMy, partialTick, tip);
            if (showEditor) renderEditor(gg, bodyMx, bodyMy, partialTick, tip);
            if (showRightPanel) renderInspector(gg, bodyMx, bodyMy, tip);
            renderBottomBar(gg, bodyMx, bodyMy, tip);
        } else if (workspace == Workspace.BATCH) {
            batchStudio.render(this, gg, winX, winY + TOP_BAR_H, winW, winH - TOP_BAR_H, mx, my, partialTick, tip);
        } else {
            ruleLedger.render(this, gg, winX, winY + TOP_BAR_H, winW, winH - TOP_BAR_H, mx, my, partialTick, tip);
        }

        if (settingsOpen) renderSettingsMenu(gg, mx, my, tip);
        if (presetDropdownOpen) renderPresetsPopover(gg, mx, my, tip);
        if (scaleMenuOpen) renderScalePopover(gg, mx, my, tip);
        if (dropdown.isOpen()) dropdown.render(this, gg, mx, my, partialTick);

        if (confirmation != null) {
            renderConfirmation(gg, mx, my, tip);
        } else {
            int toastY = workspace == Workspace.EDITOR || workspace == Workspace.BATCH
                    ? winY + winH - 36 : winY + winH - 12;
            VaeDrawHelper.drawToast(gg, vWidth, toastY, ClientRuleState.getActiveToast());
        }

        long now = System.currentTimeMillis();
        if (!lastTooltip.equals(tip)) {
            lastTooltip = List.copyOf(tip);
            tooltipSince = now;
        }
        if (itemTooltip) {
            VaeDrawHelper.drawSmoothTooltip(gg, getTooltipFromItem(minecraft, selectedStack).stream()
                    .map(Component::getString).toList(), mx, my, vWidth, vHeight);
        } else if (!tip.isEmpty() && !dropdown.isOpen() && !batchStudio.isDropdownOpen() && !ruleLedger.isDropdownOpen()
                && now - tooltipSince >= 160) {
            VaeDrawHelper.drawSmoothTooltip(gg, tip, mx, my, vWidth, vHeight);
        }
    }

    private void renderTopShellBar(GuiGraphics gg, int mx, int my, List<String> tip) {
        gg.fill(winX + 2, winY + 2, winX + winW - 2, winY + TOP_BAR_H, VaeTheme.BG_HEADER);
        VaeDrawHelper.drawGrooveH(gg, winX + 2, winY + TOP_BAR_H, winW - 4);

        // Left: Clean, unmistakable 3-workspace switcher
        VaeRuleSet rs = RuleEngine.getInstance().getRuleSet();
        int totalRules = rs.batchRules.size() + rs.itemRules.size();
        String ledgerBadge = totalRules > 0 ? String.valueOf(totalRules) : null;
        String batchBadge = batchStudio.isEditingExisting() ? "改" : null;
        String editorBadge = draftChanges > 0 ? String.valueOf(draftChanges) : null;

        int tabX = winX + 6;
        int tabY = winY + 3;
        int tabH = TOP_BAR_H - 1; // Overlaps bottom groove cleanly when active
        boolean tightTabs = winW < 470;
        int wEditor = tightTabs ? 68 : 88;
        int wBatch = tightTabs ? 68 : 88;
        int wLedger = tightTabs ? 76 : (ledgerBadge != null ? 102 : 88);

        renderWorkspaceTabBtn(gg, "ws:EDITOR", tabX, tabY, wEditor, tabH, VaeIcon.EDIT,
                tightTabs ? "编辑" : "装备编辑", editorBadge, workspace == Workspace.EDITOR, mx, my, tip,
                "单件/同类装备属性校调与实时检视");
        tabX += wEditor + 2;
        renderWorkspaceTabBtn(gg, "ws:BATCH", tabX, tabY, wBatch, tabH, VaeIcon.LAYERS,
                tightTabs ? "批量" : "批量调校", batchBadge, workspace == Workspace.BATCH, mx, my, tip,
                "实时双栏批量缩放与修改一整类装备");
        tabX += wBatch + 2;
        renderWorkspaceTabBtn(gg, "ws:LEDGER", tabX, tabY, wLedger, tabH, VaeIcon.DATA,
                tightTabs ? "规则" : "规则账本", ledgerBadge, workspace == Workspace.LEDGER, mx, my, tip,
                "管理已生效批量规则、单品修改、模板与备份");

        // Right: Pure global controls (Undo/Redo, View Preferences, Close)
        int x = winX + winW - GAP;
        x = topIconAction(gg, x, "close", VaeIcon.CLOSE, mx, my, tip, "关闭（Esc）", true);
        x = topIconAction(gg, x, "settings", VaeIcon.SLIDERS, mx, my, tip, "显示偏好（专业视图 / 界面缩放 / 窗口模式）", true);
        if (winW >= 390) {
            boolean canRedo = awaitingSave == null && (!draftRedo.isEmpty() || (ClientRuleState.canRedo() && draftChanges == 0));
            boolean canUndo = awaitingSave == null && (!draftUndo.isEmpty() || (ClientRuleState.canUndo() && draftChanges == 0));
            String redoHelp = !draftRedo.isEmpty() ? "重做草稿改动（Ctrl+Y）" : "重做已保存操作（Ctrl+Y）";
            String undoHelp = !draftUndo.isEmpty() ? "撤销草稿改动（Ctrl+Z）" : "撤销已保存操作（Ctrl+Z）";
            x = topIconAction(gg, x, "redo", VaeIcon.REDO, mx, my, tip, redoHelp, canRedo);
            topIconAction(gg, x, "undo", VaeIcon.UNDO, mx, my, tip, undoHelp, canUndo);
        }
    }

    private void renderWorkspaceTabBtn(GuiGraphics gg, String id, int x, int y, int w, int h,
                                       VaeIcon icon, String label, @Nullable String badge, boolean active,
                                       int mx, int my, List<String> tip, String help) {
        ButtonRect rect = new ButtonRect(id, x, y, w, h);
        boolean hov = rect.hit(mx, my);
        topButtons.add(rect);
        VaeDrawHelper.drawWorkspaceTab(gg, x, y, w, h, icon, label, badge, active, hov);
        if (hov && !active) tip.add(help);
    }

    private int topIconAction(GuiGraphics gg, int right, String id, VaeIcon icon,
                              int mx, int my, List<String> tip, String help, boolean enabled) {
        int w = 20;
        int x = right - w;
        boolean selected = "settings".equals(id) && settingsOpen;
        action(gg, topButtons, id, x, winY + 5, w, 19, "", icon,
                selected ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                selected ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_SECONDARY, enabled, mx, my, tip, help);
        return x - 4;
    }

    // ==================== Workspace 1: Left Item Source Browser ====================

    private void renderLibrary(GuiGraphics gg, int mx, int my, float partialTick, List<String> tip) {
        int x = leftX;
        int w = leftW;

        // Band 1: Source Scope Switch [我的装备 | 物品库] + collapse chevron
        int collapseW = 16;
        int segW = w - collapseW - 3;
        VaeDrawHelper.drawSegmentedWell(gg, x, bodyY + 1, segW, 18);
        int segInnerW = segW - 4;
        int scopeW0 = segInnerW / 2;
        int scopeW1 = segInnerW - scopeW0;
        boolean showScopeIcons = w >= 186;

        ButtonRect gearBtn = new ButtonRect("scope:MY_GEAR", x + 2, bodyY + 3, scopeW0, 14);
        libraryButtons.add(gearBtn);
        boolean gearHov = gearBtn.hit(mx, my);
        VaeDrawHelper.drawSegmentItem(gg, gearBtn.x(), gearBtn.y(), gearBtn.w(), gearBtn.h(),
                showScopeIcons ? VaeIcon.BACKPACK : null, "我的装备",
                sourceScope == BrowserFilterLogic.SourceScope.MY_GEAR, VaeDrawHelper.ButtonTone.SELECTED, gearHov, true);
        if (gearHov) tip.add("查看手持、穿戴护甲、饰品栏与背包（支持「仅此一件」单件修改）");

        ButtonRect catalogBtn = new ButtonRect("scope:CATALOG", x + 2 + scopeW0, bodyY + 3, scopeW1, 14);
        libraryButtons.add(catalogBtn);
        boolean catalogHov = catalogBtn.hit(mx, my);
        VaeDrawHelper.drawSegmentItem(gg, catalogBtn.x(), catalogBtn.y(), catalogBtn.w(), catalogBtn.h(),
                showScopeIcons ? VaeIcon.LIBRARY : null, "物品库",
                sourceScope == BrowserFilterLogic.SourceScope.CATALOG, VaeDrawHelper.ButtonTone.SELECTED, catalogHov, true);
        if (catalogHov) tip.add("浏览原版与所有已安装模组的全部物品");

        action(gg, libraryButtons, "toggle_library", x + w - collapseW, bodyY + 1, collapseW, 18, "", VaeIcon.CHEVRON_LEFT,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_MUTED, true, mx, my, tip, "收起物品栏，扩大校调区");

        // Band 2: Recessed search input
        VaeDrawHelper.drawRecessedWell(gg, x, bodyY + 22, w, 18, VaeTheme.BG_INPUT, itemSearchBox.isFocused());
        VaeIcon.SEARCH.drawCentered(gg, x + 9.5f, bodyY + 31f, 10f, VaeTheme.TEXT_MUTED);
        itemSearchBox.setX(x + 18);
        itemSearchBox.setY(bodyY + 26);
        itemSearchBox.setWidth(Math.max(10, w - (itemSearchBox.getValue().isEmpty() ? 22 : 36)));
        itemSearchBox.render(gg, mx, my, partialTick);
        if (!itemSearchBox.getValue().isEmpty()) {
            action(gg, libraryButtons, "clear", x + w - 18, bodyY + 23, 16, 16, "", VaeIcon.CLOSE,
                    VaeDrawHelper.ButtonTone.SUBTLE, VaeTheme.TEXT_SECONDARY, true, mx, my, tip, "清空搜索");
        }

        // Band 3: Orthogonal Modification Status Switch [全部 | 已改 | 未改]
        int statusY = bodyY + 43;
        VaeDrawHelper.drawSegmentedWell(gg, x, statusY, w, 18);
        BrowserFilterLogic.ModifyFilter[] statuses = {
                BrowserFilterLogic.ModifyFilter.ALL,
                BrowserFilterLogic.ModifyFilter.MODIFIED,
                BrowserFilterLogic.ModifyFilter.UNMODIFIED
        };
        String[] statusLabels = {"全部", "已改", "未改"};
        int stInnerW = w - 4;
        int stW0 = stInnerW / 3;
        int stW1 = stInnerW / 3;
        int stW2 = stInnerW - stW0 - stW1;
        int[] stWidths = {stW0, stW1, stW2};
        int stX = x + 2;
        for (int i = 0; i < statuses.length; i++) {
            BrowserFilterLogic.ModifyFilter st = statuses[i];
            boolean sel = modifyFilter == st;
            ButtonRect btn = new ButtonRect("status:" + st.name(), stX, statusY + 2, stWidths[i], 14);
            libraryButtons.add(btn);
            boolean hov = btn.hit(mx, my);
            VaeDrawHelper.drawSegmentItem(gg, btn.x(), btn.y(), btn.w(), btn.h(), null, statusLabels[i],
                    sel, VaeDrawHelper.ButtonTone.SELECTED, hov, true);
            if (hov) {
                tip.add(switch (st) {
                    case ALL -> "全部物品（当前筛选共 " + statusCountAll + " 件）";
                    case MODIFIED -> {
                        String extra = (sourceScope == BrowserFilterLogic.SourceScope.CATALOG && statusCountInstanceModified > 0)
                                ? " + " + statusCountInstanceModified + " 件单件铭刻" : "";
                        yield "仅显示已修改物品（" + statusCountModified + " 件" + extra + " · 可叠加模组与分类筛选）";
                    }
                    case UNMODIFIED -> "仅显示尚未修改的物品（" + statusCountUnmodified + " 件 · 可叠加模组与分类筛选）";
                });
            }
            stX += stWidths[i];
        }

        // Band 4: Context-aware Mod Filter + Category Drawer Toggle (always composable with ALL/MODIFIED/UNMODIFIED!)
        int modY = bodyY + 64;
        int modH = 17;
        boolean hasModFilter = !activeModFilter.isEmpty();
        boolean hasCatFilter = !ItemClassifier.CAT_ALL.equals(activeCategory);
        int catToggleW = 17;
        int clearModW = hasModFilter ? 17 : 0;
        int modW = w - catToggleW - 2 - (hasModFilter ? clearModW + 2 : 0);
        String modLabel = hasModFilter ? VaeModMeta.getModDisplayName(activeModFilter) : "全部模组";
        modBtnRect = new ButtonRect("mod", x, modY, modW, modH);
        libraryButtons.add(modBtnRect);
        boolean modHov = modBtnRect.hit(mx, my);
        VaeDrawHelper.drawDropdownButton(gg, x, modY, modW, modH, null, modLabel,
                hasModFilter ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                hasModFilter ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, modHov, true);
        if (modHov) tip.add("按来源模组筛选（仅显示当前条件下有物品的模组" + (hasModFilter ? " · 右键清空" : "") + "）");

        int curModRight = x + modW + 2;
        if (hasModFilter) {
            action(gg, libraryButtons, "mod_clear", curModRight, modY, clearModW, modH, "", VaeIcon.CLOSE,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, true, mx, my, tip, "清空模组筛选");
            curModRight += clearModW + 2;
        }
        String catToggleTip = categoryFiltersExpanded
                ? ("收起分类标签，扩大列表视野" + (hasCatFilter ? "（当前：" + BrowserFilterLogic.getCategoryShortLabel(activeCategory) + " · 右键重置）" : ""))
                : ("展开分类标签" + (hasCatFilter ? "（当前：" + BrowserFilterLogic.getCategoryShortLabel(activeCategory) + " · 右键重置）" : ""));
        action(gg, libraryButtons, "toggle_cat", curModRight, modY, catToggleW, modH, "",
                categoryFiltersExpanded ? VaeIcon.CHEVRON_UP : VaeIcon.FILTER,
                (!categoryFiltersExpanded && hasCatFilter) ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                (!categoryFiltersExpanded && hasCatFilter) ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_SECONDARY,
                true, mx, my, tip, catToggleTip);

        // Band 5: Peer Category Grid (3 rows × 4 columns, cleanly aligned to full width)
        int listTop = modY + modH + 3;
        if (categoryFiltersExpanded) {
            BrowserFilterLogic.CategoryOption[] cats = BrowserFilterLogic.PEER_CATEGORIES;
            int cols = 4;
            int gapX = 2;
            int chipW = (w - gapX * (cols - 1)) / cols;
            int chipH = 16;
            int pitchY = 18;
            for (int i = 0; i < cats.length; i++) {
                BrowserFilterLogic.CategoryOption cat = cats[i];
                int col = i % cols;
                int row = i / cols;
                int cx = x + col * (chipW + gapX);
                int cy = listTop + row * pitchY;
                int actualW = (col == cols - 1) ? (x + w - cx) : chipW;
                boolean sel = activeCategory.equals(cat.id());
                action(gg, libraryButtons, "category:" + cat.id(),
                        cx, cy, actualW, chipH, cat.label(), null,
                        sel ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                        sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, true, mx, my, tip, cat.tooltip());
            }
            int rows = (cats.length + cols - 1) / cols;
            listTop += rows * pitchY + 2;
        }

        libraryListY = listTop;
        libraryListH = Math.max(0, bodyY + bodyH - libraryListY - 2);
        if (libraryListH <= 8) return;
        VaeDrawHelper.drawRecessedWell(gg, x, libraryListY, w, libraryListH);

        int innerX = x + 2;
        int innerY = libraryListY + 2;
        int innerW = w - 4;
        int innerH = libraryListH - 4;
        String query = itemSearchBox != null ? itemSearchBox.getValue() : "";
        boolean hasSubFilters = BrowserFilterLogic.hasSubFilters(query, activeModFilter, activeCategory);
        boolean anyFilterActive = BrowserFilterLogic.hasAnyActiveFilter(modifyFilter, query, activeModFilter, activeCategory);

        if (browserEntries.isEmpty()) {
            libraryScrollbar.reset();
            String emptyMsg = BrowserFilterLogic.describeEmptyState(sourceScope, modifyFilter, hasSubFilters);
            List<String> lines = VaeDrawHelper.wrap(emptyMsg, Math.max(40, innerW - 12));
            int ly = innerY + 10;
            for (String line : lines) {
                if (ly + 11 > innerY + innerH) break;
                VaeDrawHelper.drawText(gg, line, innerX + 6, ly, VaeTheme.TEXT_MUTED);
                ly += 12;
            }
            if (hasSubFilters && ly + 22 <= innerY + innerH) {
                int btnW = Math.min(82, innerW - 12);
                action(gg, libraryButtons, "reset_sub_filters", innerX + 6, ly + 4, btnW, 18, "清空筛选", VaeIcon.RESET,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.BRASS_TEXT, true, mx, my, tip, "清空搜索、模组与分类筛选");
            } else if (!hasSubFilters && modifyFilter != BrowserFilterLogic.ModifyFilter.ALL && ly + 22 <= innerY + innerH) {
                int btnW = Math.min(82, innerW - 12);
                action(gg, libraryButtons, "status:ALL", innerX + 6, ly + 4, btnW, 18, "查看全部", VaeIcon.EYE,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.BRASS_TEXT, true, mx, my, tip, "切换回显示全部物品");
            }
            return;
        }

        int visibleCount = computeVisibleBrowserCount(innerH);
        itemScroll = Mth.clamp(itemScroll, 0, Math.max(0, browserEntries.size() - visibleCount));
        boolean hasBar = browserEntries.size() > visibleCount;
        int itemW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);

        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        RuleEngine engine = RuleEngine.getInstance();
        int rowY = innerY;
        boolean inClip = my >= innerY && my < innerY + innerH;
        for (int i = itemScroll; i < browserEntries.size() && rowY < innerY + innerH; i++) {
            BrowserEntry entry = browserEntries.get(i);
            if (entry.headerLabel() != null) {
                gg.fill(innerX, rowY, innerX + itemW, rowY + SECTION_ROW - 1, VaeTheme.BG_HEADER);
                VaeDrawHelper.drawRowSeparator(gg, innerX, rowY + SECTION_ROW - 1, itemW);
                int resetReserve = 0;
                if (i == 0 && anyFilterActive) {
                    String resetTxt = "重置";
                    int rw = VaeDrawHelper.textWidth(resetTxt) + 8;
                    int rx = innerX + itemW - rw - 2;
                    int ry = rowY + 2;
                    int rh = Math.min(SECTION_ROW - 5, Math.max(0, innerY + innerH - ry));
                    if (rh > 4 && rx > innerX + 36) {
                        ButtonRect resetBtn = new ButtonRect("reset_all_filters", rx, ry, rw, rh);
                        libraryButtons.add(resetBtn);
                        boolean rHov = inClip && resetBtn.hit(mx, my);
                        if (rHov) {
                            gg.fill(rx, ry, rx + rw, ry + rh, VaeTheme.BG_CONTROL_HOVER);
                            tip.add("重置全部筛选（状态、搜索、模组与分类）");
                        }
                        VaeDrawHelper.drawText(gg, resetTxt, rx + 4, VaeDrawHelper.centeredTextY(rowY, SECTION_ROW),
                                rHov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
                        resetReserve = rw + 4;
                    }
                }
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(entry.headerLabel(), Math.max(20, itemW - 10 - resetReserve)),
                        innerX + 6, VaeDrawHelper.centeredTextY(rowY, SECTION_ROW), VaeTheme.BRASS_TEXT);
                rowY += SECTION_ROW;
                continue;
            }
            BrowserItem item = entry.item();
            ItemStack stack = item.stack();
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (key == null) {
                rowY += ITEM_ROW;
                continue;
            }
            boolean isBoundSource = item.slot() != -999 || !item.curioSlotId().isEmpty();
            boolean sameBinding = !isBoundSource
                    || (!item.curioSlotId().isEmpty()
                    ? item.curioSlotId().equals(boundCurioSlotId) && item.curioSlotIndex() == boundCurioSlotIndex
                    : (boundCurioSlotId.isEmpty() && (item.slot() == boundInventorySlot
                    || (minecraft.player != null && boundInventorySlot == EditInstanceStackC2SPacket.SLOT_MAINHAND
                    && item.slot() == minecraft.player.getInventory().selected))));
            boolean selected = selectedItemId.equals(key.toString()) && sameBinding;
            int hitH = Math.min(ITEM_ROW - 1, innerY + innerH - rowY);
            ButtonRect hit = new ButtonRect("item:" + i, innerX, rowY, itemW, hitH);
            boolean hovered = inClip && hit.hit(mx, my);
            libraryButtons.add(hit);

            int rowBg = selected ? (hovered ? VaeTheme.BRASS_SEL_HOVER : VaeTheme.BRASS_SELECTED)
                    : (hovered ? VaeTheme.BG_ROW_HOVER : (i % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT));
            gg.fill(innerX, rowY, innerX + itemW, rowY + ITEM_ROW - 1, rowBg);
            if (selected) {
                gg.fill(innerX, rowY, innerX + 2, rowY + ITEM_ROW - 1, VaeTheme.BRASS_FILL);
            }
            VaeDrawHelper.drawRowSeparator(gg, innerX, rowY + ITEM_ROW - 1, itemW);

            gg.renderItem(stack, innerX + 4, rowY + 5);
            boolean hasInstSnap = InstanceNbtEditor.hasInstanceSnapshot(stack);
            int ruleMask = engine.getItemModificationMask(stack.getItem());
            boolean changed = ruleMask != RuleEngine.MOD_NONE || hasInstSnap;
            String name = stack.getHoverName().getString();
            String modDisplay = VaeModMeta.getModDisplayName(key.getNamespace());
            String sub;
            if (!item.badge().isEmpty()) {
                sub = item.badge();
            } else if (modifyFilter == BrowserFilterLogic.ModifyFilter.MODIFIED && ruleMask != RuleEngine.MOD_NONE) {
                String prov = BrowserFilterLogic.shortProvenanceLabel(ruleMask, false);
                sub = prov.isEmpty() ? modDisplay : (modDisplay + " · " + prov);
            } else {
                sub = modDisplay;
            }
            int rightReserve = changed ? 11 : 4;
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(name, Math.max(20, itemW - 24 - rightReserve)),
                    innerX + 24, rowY + 3, VaeTheme.TEXT_PRIMARY);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(sub, Math.max(20, itemW - 26)),
                    innerX + 24, rowY + 15, !item.badge().isEmpty() ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
            if (changed) {
                VaeDrawHelper.drawStatusDot(gg, innerX + itemW - 8, rowY + 6, 4,
                        hasInstSnap ? VaeTheme.ACCENT_PURPLE : VaeTheme.ACCENT_GOLD, true);
            }
            if (hovered) {
                tip.add(name);
                tip.add(modDisplay + (advancedMode ? " (" + key + ")" : ""));
                String provTip = BrowserFilterLogic.tooltipProvenanceLine(ruleMask, hasInstSnap);
                if (!provTip.isEmpty()) tip.add(provTip);
            }
            rowY += ITEM_ROW;
        }
        disableScaledScissor(gg);
        libraryScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH,
                itemScroll, visibleCount, browserEntries.size(), mx, my);
    }

    private int computeVisibleBrowserCount(int innerH) {
        int remaining = innerH;
        int count = 0;
        for (int i = browserEntries.size() - 1; i >= 0 && remaining > 0; i--) {
            int h = browserEntries.get(i).height();
            if (remaining < h) break;
            remaining -= h;
            count++;
        }
        return Math.max(1, count);
    }

    // ==================== Workspace 1: Center Calibration Stage ====================

    private void renderEditor(GuiGraphics gg, int mx, int my, float partialTick, List<String> tip) {
        int x = centerX;
        int w = centerW;
        int heroY = bodyY + 1;

        // Band 1: Target Identity + Slot + Segmented Scope Switch (all in one crisp 36px band!)
        int curX = x;
        if (!showLibrary) {
            action(gg, headerButtons, "toggle_library", curX, heroY + 2, 20, 32, "", VaeIcon.LIBRARY,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.BRASS_TEXT, true, mx, my, tip, "展开物品来源栏（切换装备）");
            curX += 24;
        }

        VaeDrawHelper.drawItemSlot(gg, curX, heroY + 2, 32);
        gg.pose().pushPose();
        gg.pose().translate(curX + 4, heroY + 6, 0);
        gg.pose().scale(1.5f, 1.5f, 1);
        gg.renderItem(selectedStack, 0, 0);
        gg.pose().popPose();
        if (VaeDrawHelper.hit(mx, my, curX, heroY + 2, 32, 32)) itemTooltip = true;
        int titleX = curX + 38;

        // Right side of Band 1: Segmented Scope Switch [所有同类 | 仅此一件] + optional Inspector expand button
        int rightEdge = x + w;
        if (!showRightPanel) {
            rightEdge -= 20;
            action(gg, headerButtons, "toggle_inspector", rightEdge, heroY + 8, 20, 18, "", VaeIcon.EYE,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.BRASS_TEXT, true, mx, my, tip, "展开右侧实感检视");
            rightEdge -= 4;
        }
        boolean canInstance = hasBoundLiveStack();
        boolean compactScope = w < 310;
        int scopeW = compactScope ? 90 : 124;
        int scopeX = rightEdge - scopeW;
        int scopeY = heroY + 8;
        VaeDrawHelper.drawSegmentedWell(gg, scopeX, scopeY, scopeW, 18);
        int gSegW = (scopeW - 4) / 2;
        int iSegW = scopeW - 4 - gSegW;

        ButtonRect globSeg = new ButtonRect("scope_global", scopeX + 2, scopeY + 2, gSegW, 14);
        headerButtons.add(globSeg);
        boolean globHov = globSeg.hit(mx, my);
        VaeDrawHelper.drawSegmentItem(gg, globSeg.x(), globSeg.y(), globSeg.w(), globSeg.h(),
                compactScope ? null : VaeIcon.GLOBE, compactScope ? "同类" : "所有同类",
                !instanceMode, VaeDrawHelper.ButtonTone.SELECTED, globHov, true);
        if (globHov) tip.add("所有同类：修改世界里全部同类物品，随时可无损还原");

        ButtonRect instSeg = new ButtonRect("scope_inst", scopeX + 2 + gSegW, scopeY + 2, iSegW, 14);
        if (canInstance) headerButtons.add(instSeg);
        boolean instHov = instSeg.hit(mx, my);
        VaeDrawHelper.drawSegmentItem(gg, instSeg.x(), instSeg.y(), instSeg.w(), instSeg.h(),
                compactScope ? null : VaeIcon.CUBE, compactScope ? "单件" : "仅此一件",
                instanceMode, VaeDrawHelper.ButtonTone.PURPLE_SELECTED, instHov, canInstance);
        if (instHov) {
            tip.add(canInstance
                    ? "仅此一件：只改背包/手中这一件（支持属性、附魔与单件NBT），不影响其他同类装备"
                    : "需从左侧「我的装备」选择或悬停背包物品按 Alt+E 才可单件修改");
        }

        // Copy ID button quietly tucked left of scope switch in advanced mode or roomy layouts
        int titleRight = scopeX - 6;
        if (advancedMode || titleRight - titleX > 150) {
            int copyX = titleRight - 16;
            action(gg, headerButtons, "copy_id", copyX, heroY + 3, 16, 15, "", VaeIcon.COPY,
                    VaeDrawHelper.ButtonTone.SUBTLE, VaeTheme.TEXT_MUTED, true, mx, my, tip, "复制物品 ID：" + selectedItemId);
            titleRight = copyX - 4;
        }

        String name = selectedStack.getHoverName().getString();
        String ns = selectedItemId.contains(":") ? selectedItemId.substring(0, selectedItemId.indexOf(':')) : "";
        String sourceText = advancedMode ? selectedItemId : VaeModMeta.getModDisplayName(ns);
        VaeDrawHelper.drawHeading(gg, name, titleX, heroY + 2, Math.max(40, titleRight - titleX), VaeTheme.TEXT_PRIMARY);

        // Second line under title: Mod source · Compact inline Slot dropdown!
        int metaY = heroY + 20;
        boolean validSlot = ItemClassifier.isSlotNaturallyValid(selectedStack, activeSlot);
        String slotDisplay = activeSlot.getDisplayName();
        int slotW = Math.min(108, Math.max(58, VaeDrawHelper.textWidth(slotDisplay) + 32));
        int srcMaxW = Math.max(0, titleRight - titleX - slotW - 10);
        int slotX = titleX;
        if (srcMaxW >= 34) {
            String trimmedSrc = VaeDrawHelper.trim(sourceText, srcMaxW);
            VaeDrawHelper.drawText(gg, trimmedSrc, titleX, metaY + 2, VaeTheme.TEXT_MUTED);
            slotX = titleX + VaeDrawHelper.textWidth(trimmedSrc) + 6;
        }
        slotBtnRect = new ButtonRect("slot_switch", slotX, metaY - 1, Math.min(slotW, titleRight - slotX), 16);
        boolean slotEnabled = availableSlots.size() > 1;
        if (slotEnabled) headerButtons.add(slotBtnRect);
        boolean slotHov = slotBtnRect.hit(mx, my);
        VaeDrawHelper.drawDropdownButton(gg, slotBtnRect.x(), slotBtnRect.y(), slotBtnRect.w(), slotBtnRect.h(),
                validSlot ? VaeIcon.EQUIP : VaeIcon.WARNING,
                slotDisplay,
                validSlot ? VaeDrawHelper.ButtonTone.STONE : VaeDrawHelper.ButtonTone.WARNING,
                validSlot ? VaeTheme.TEXT_SECONDARY : VaeTheme.ACCENT_GOLD,
                slotHov && slotEnabled, slotEnabled);
        if (slotHov) {
            tip.add("生效槽位：" + slotDisplay + (validSlot ? "（点击切换）" : "（非常规位置，通常不会生效）"));
        }

        VaeDrawHelper.drawGrooveH(gg, x, heroY + 38, w);

        // Band 2: Context-aware Action Strip — adapts primary CTA to active section, keeping right-side Templates & Scale steady
        int barY = heroY + 43;
        int scaleW = 66;
        int scaleX = x + w - scaleW;
        scaleBtnRect = new ButtonRect("scale_menu", scaleX, barY, scaleW, 19);
        if (awaitingSave == null) headerButtons.add(scaleBtnRect);
        boolean scaleHov = scaleBtnRect.hit(mx, my);
        VaeDrawHelper.drawDropdownButton(gg, scaleX, barY, scaleW, 19, VaeIcon.BOLT, "缩放",
                scaleMenuOpen ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                scaleMenuOpen ? VaeTheme.BRASS_TEXT : VaeTheme.ACCENT_COPPER,
                scaleHov && awaitingSave == null, awaitingSave == null);
        if (scaleHov) tip.add("将当前装备的所有可缩放数值按倍率整体缩放");

        int presetW = 64;
        int presetX = scaleX - presetW - 4;
        presetBtnRect = new ButtonRect("preset_menu", presetX, barY, presetW, 19);
        if (awaitingSave == null) headerButtons.add(presetBtnRect);
        boolean presetHov = presetBtnRect.hit(mx, my);
        VaeDrawHelper.drawDropdownButton(gg, presetX, barY, presetW, 19, VaeIcon.BOOKMARK, "模板",
                presetDropdownOpen ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                presetDropdownOpen ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_SECONDARY,
                presetHov && awaitingSave == null, awaitingSave == null);
        if (presetHov) tip.add("套用内置或自建配装模板");

        int leftActionLimit = presetX - 4;
        boolean canEditNow = awaitingSave == null;
        if (activeSection == EditorSection.ENCHANTS) {
            if (instanceMode && enchantDraft != null) {
                int bw = Math.min(92, Math.max(64, leftActionLimit - x));
                action(gg, headerButtons, "enchant:add", x, barY, bw, 19, "添加附魔", VaeIcon.SPARKLE,
                        canEditNow ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                        canEditNow ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED, canEditNow,
                        mx, my, tip, "为此件物品添加附魔（支持原版与所有模组附魔、自定义等级）");
            } else if (canInstance) {
                int bw = Math.min(116, Math.max(76, leftActionLimit - x));
                action(gg, headerButtons, "scope_inst", x, barY, bw, 19, "切至单件编辑", VaeIcon.CUBE,
                        canEditNow ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                        canEditNow ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED, canEditNow,
                        mx, my, tip, "切换到「仅此一件」模式以编辑附魔");
            } else {
                int bw = Math.min(76, Math.max(54, leftActionLimit - x));
                action(gg, headerButtons, "add_attr", x, barY, bw, 19, "添加属性", VaeIcon.ADD,
                        canEditNow ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                        canEditNow ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_DISABLED, canEditNow,
                        mx, my, tip, "添加新属性");
            }
        } else if (activeSection == EditorSection.APOTHEOSIS && apothDraft != null) {
            if (apothDraft.gemItem) {
                if (instanceMode) {
                    int bw = Math.min(104, Math.max(72, leftActionLimit - x));
                    action(gg, headerButtons, "apoth:gem_item_pick", x, barY, bw, 19, "更换宝石种类", VaeIcon.GEM,
                            canEditNow ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                            canEditNow ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_DISABLED, canEditNow,
                            mx, my, tip, "从已注册的神化宝石中选择新的宝石种类");
                } else if (canInstance) {
                    int bw = Math.min(116, Math.max(76, leftActionLimit - x));
                    action(gg, headerButtons, "scope_inst", x, barY, bw, 19, "切至单件定制", VaeIcon.CUBE,
                            canEditNow ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                            canEditNow ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED, canEditNow,
                            mx, my, tip, "切换到「仅此一件」模式即可定制宝石种类与纯度");
                }
            } else if (instanceMode) {
                int addAffixW = Math.min(78, Math.max(58, leftActionLimit - x));
                action(gg, headerButtons, "apoth:add_affix", x, barY, addAffixW, 19, "添加词条", VaeIcon.ADD,
                        canEditNow ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                        canEditNow ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_DISABLED, canEditNow,
                        mx, my, tip, "为装备添加神化词条（支持效果搜索与满 Roll）");
                int gemBtnX = x + addAffixW + 4;
                int freeW = leftActionLimit - gemBtnX;
                if (freeW >= 24) {
                    int gemBtnW = freeW >= 78 ? 76 : (freeW >= 52 ? 50 : 22);
                    String gemLbl = gemBtnW >= 72 ? "镶嵌宝石" : (gemBtnW >= 46 ? "宝石" : "");
                    action(gg, headerButtons, "apoth:add_gem", gemBtnX, barY, gemBtnW, 19, gemLbl, VaeIcon.GEM,
                            VaeDrawHelper.ButtonTone.STONE,
                            canEditNow ? VaeTheme.ACCENT_COPPER : VaeTheme.TEXT_DISABLED, canEditNow,
                            mx, my, tip, "为装备镶嵌神化宝石（空孔不足时自动扩孔）");
                }
            } else {
                int sockBtnW = Math.min(88, Math.max(60, leftActionLimit - x));
                boolean canAddSock = canEditNow && apothDraft.sockets < ApotheosisRuleData.MAX_SOCKETS;
                action(gg, headerButtons, "apoth:sock_plus", x, barY, sockBtnW, 19, "+1 宝石孔", VaeIcon.GEM,
                        canAddSock ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                        canAddSock ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_DISABLED, canAddSock,
                        mx, my, tip, "为所有同类装备增加 1 个神化宝石插槽");
                int swX = x + sockBtnW + 4;
                int freeW = leftActionLimit - swX;
                if (canInstance && freeW >= 54) {
                    int swW = Math.min(92, freeW);
                    action(gg, headerButtons, "scope_inst", swX, barY, swW, 19,
                            swW >= 80 ? "单件改词条" : "切单件", VaeIcon.CUBE,
                            VaeDrawHelper.ButtonTone.STONE,
                            canEditNow ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_DISABLED, canEditNow,
                            mx, my, tip, "切换到「仅此一件」模式可编辑稀有度、神化词条与镶嵌宝石");
                }
            }
        } else if (activeSection == EditorSection.SPELLS && spellDraft != null) {
            int bw = Math.min(84, Math.max(60, leftActionLimit - x));
            action(gg, headerButtons, "spell:add", x, barY, bw, 19, "绑定法术", VaeIcon.ADD,
                    canEditNow ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    canEditNow ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED, canEditNow,
                    mx, my, tip, "从铁魔法法术库选择要绑定的法术");
        } else {
            int addW = 76;
            action(gg, headerButtons, "add_attr", x, barY, addW, 19, "添加属性", VaeIcon.ADD,
                    canEditNow ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                    canEditNow ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_DISABLED, canEditNow,
                    mx, my, tip, "添加新属性（支持拼音/黑话搜索与键盘连续添加）");
            if (instanceMode && enchantDraft != null) {
                int enchBtnX = x + addW + 4;
                int freeW = leftActionLimit - enchBtnX;
                if (freeW >= 24) {
                    int enchBtnW = freeW >= 74 ? 72 : (freeW >= 50 ? 48 : 22);
                    String enchBtnLbl = enchBtnW >= 70 ? "添加附魔" : (enchBtnW >= 44 ? "附魔" : "");
                    boolean enchHov = VaeDrawHelper.hit(mx, my, enchBtnX, barY, enchBtnW, 19);
                    action(gg, headerButtons, "enchant:add", enchBtnX, barY, enchBtnW, 19, enchBtnLbl, VaeIcon.SPARKLE,
                            canEditNow && enchHov ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                            canEditNow ? (enchHov ? VaeTheme.TEXT_PRIMARY : VaeTheme.ACCENT_PURPLE) : VaeTheme.TEXT_DISABLED,
                            canEditNow, mx, my, tip, "为此件物品添加附魔（支持原版与所有模组附魔、自定义等级）");
                }
            }
        }

        // Band 3: Discoverable Module Jump Bar — every feature (属性 / 附魔 / 神化 / 法术 / 耐久) visible at a glance
        int secY = barY + 23;
        renderSectionNavBar(gg, x, secY, w, mx, my, tip);

        editorListTop = secY + 22;
        editorListBottom = bodyY + bodyH - 2;
        renderEditorRows(gg, x, w, mx, my, partialTick, tip);
    }

    private void renderSectionNavBar(GuiGraphics gg, int x, int y, int w, int mx, int my, List<String> tip) {
        record SecItem(EditorSection sec, String label, String shortLabel, @Nullable VaeIcon icon, boolean modified, String help) {}
        List<SecItem> items = new ArrayList<>();
        boolean attrMod = attrRows.stream().anyMatch(r -> r.modifiedByUser || r.removed);
        boolean enchMod = instanceMode && enchantDraft != null && EnchantmentRuleData.countDiffs(origEnchants, enchantDraft.entries) > 0;
        boolean apothMod = apothDraft != null && apothDraft.countDiffs(instanceMode, loadedApothSig) > 0;
        boolean spellMod = spellDraft != null && !Objects.equals(loadedSpellSig, spellDraft.signature());
        boolean nbtMod = nbtRows.stream().anyMatch(r -> r.modified);

        items.add(new SecItem(EditorSection.ALL, "全部", "全部", null, false, "查看此装备的全部可编辑模块"));
        items.add(new SecItem(EditorSection.ATTRS,
                attrRows.isEmpty() ? "属性" : ("属性 " + attrRows.size()), "属性",
                null, attrMod, "只看装备属性与数值校准"));
        String enchLbl = (instanceMode && enchantDraft != null && !enchantDraft.entries.isEmpty())
                ? ("附魔 " + enchantDraft.entries.size()) : "附魔";
        items.add(new SecItem(EditorSection.ENCHANTS, enchLbl, "附魔",
                null, enchMod, instanceMode ? "编辑单件附魔（支持原版与模组附魔）" : "查看附魔编辑入口（需「仅此一件」模式）"));
        if (apothDraft != null) {
            String apothLbl;
            if (apothDraft.gemItem) {
                apothLbl = "神化";
            } else if (apothDraft.sockets > 0) {
                apothLbl = "神化 " + apothDraft.sockets + "孔";
            } else if (instanceMode && !apothDraft.profile.affixes.isEmpty()) {
                apothLbl = "神化 " + apothDraft.profile.affixes.size() + "词";
            } else {
                apothLbl = "神化";
            }
            items.add(new SecItem(EditorSection.APOTHEOSIS, apothLbl, "神化",
                    VaeIcon.GEM, apothMod,
                    apothDraft.gemItem ? "定制神化宝石种类与纯度" : "调整神化宝石插槽、稀有度、词条与镶嵌宝石"));
        }
        if (spellDraft != null) {
            String spLbl = !spellDraft.spells.isEmpty() ? ("法术 " + spellDraft.spells.size()) : "法术";
            items.add(new SecItem(EditorSection.SPELLS, spLbl, "法术",
                    null, spellMod, "铁魔法 · 绑定法术与槽位设置"));
        }
        if (!nbtRows.isEmpty()) {
            boolean hasModSpecial = nbtRows.stream().anyMatch(r -> !"vanilla_nbt".equals(r.def.adapterId()));
            String nbtLbl = hasModSpecial ? "特色" : "耐久";
            items.add(new SecItem(EditorSection.NBT, nbtLbl, nbtLbl,
                    null, nbtMod, "最大耐久、无法破坏与模组专属数值"));
        }

        int barH = 18;
        VaeDrawHelper.drawSegmentedWell(gg, x, y, w, barH);
        int innerW = w - 4;
        boolean compact = innerW < items.size() * 54;
        int totalPref = 0;
        int[] weights = new int[items.size()];
        for (int i = 0; i < items.size(); i++) {
            SecItem it = items.get(i);
            String txt = compact ? it.shortLabel() : it.label();
            int iconW = (!compact && it.icon() != null) ? 10 : 0;
            weights[i] = Math.max(24, VaeDrawHelper.textWidth(txt) + iconW + (it.modified() ? 12 : 8));
            totalPref += weights[i];
        }

        int cx = x + 2;
        for (int i = 0; i < items.size(); i++) {
            SecItem it = items.get(i);
            int sw = (i == items.size() - 1)
                    ? (x + w - 2 - cx)
                    : Math.max(22, weights[i] * innerW / Math.max(1, totalPref));
            ButtonRect seg = new ButtonRect("section:" + it.sec().name(), cx, y + 2, sw, 14);
            headerButtons.add(seg);
            boolean active = activeSection == it.sec();
            boolean hov = seg.hit(mx, my);
            VaeDrawHelper.ButtonTone tone = it.sec() == EditorSection.ENCHANTS || it.sec() == EditorSection.SPELLS
                    ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED
                    : VaeDrawHelper.ButtonTone.SELECTED;
            String txt = compact ? it.shortLabel() : it.label();
            VaeDrawHelper.drawSegmentItem(gg, seg.x(), seg.y(), seg.w(), seg.h(),
                    (!compact && sw >= 42) ? it.icon() : null, txt, active, tone, hov, true);
            if (it.modified() && sw >= 26) {
                VaeDrawHelper.drawStatusDot(gg, seg.x() + seg.w() - 6, seg.y() + 3, 3, VaeTheme.ACCENT_GOLD, false);
            }
            if (hov) tip.add(it.help());
            cx += sw;
        }
    }

    private void renderEditorRows(GuiGraphics gg, int x, int w, int mx, int my, float partialTick, List<String> tip) {
        int listH = editorListBottom - editorListTop;
        if (listH <= 8) return;
        VaeDrawHelper.drawRecessedWell(gg, x, editorListTop, w, listH);

        int innerX = x + 2;
        int innerY = editorListTop + 2;
        int innerW = w - 4;
        int innerH = listH - 4;
        if (editorLines.isEmpty()) {
            editorScrollbar.reset();
            int cardW = Math.min(116, innerW - 20);
            int cardX = innerX + (innerW - cardW) / 2;
            int cardY = innerY + Math.max(16, (innerH - 36) / 3);
            String emptyHint = "此槽位暂无属性";
            VaeDrawHelper.drawText(gg, emptyHint, innerX + (innerW - VaeDrawHelper.textWidth(emptyHint)) * 0.5f,
                    cardY - 14, VaeTheme.TEXT_MUTED);
            action(gg, headerButtons, "add_attr", cardX, cardY, cardW, 21, "添加第一条属性", VaeIcon.ADD,
                    VaeDrawHelper.ButtonTone.BRASS, VaeTheme.TEXT_DARK, awaitingSave == null, mx, my, tip, "为此槽位添加属性");
            return;
        }
        int visible = 0;
        int remaining = innerH;
        for (int i = editorLines.size() - 1; i >= 0 && remaining > 0; i--) {
            int rowH = editorLines.get(i).height();
            if (remaining < rowH) break;
            remaining -= rowH;
            visible++;
        }
        editorScroll = Mth.clamp(editorScroll, 0, Math.max(0, editorLines.size() - Math.max(1, visible)));
        boolean hasBar = editorLines.size() > visible;
        int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);

        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        int rowY = innerY;
        for (int i = editorScroll; i < editorLines.size() && rowY < innerY + innerH; i++) {
            EditorLine line = editorLines.get(i);
            int clippedY = Math.min(rowY + line.height(), innerY + innerH);
            int localMy = my >= innerY && my < clippedY ? my : -1;
            switch (line.type()) {
                case ATTR_GROUP, NBT_GROUP -> {
                    boolean isNbt = line.type() == LineType.NBT_GROUP;
                    boolean collapsed = isNbt ? nbtCollapsed : collapsedGroups.contains(line.group());
                    String label = isNbt ? "耐久与特色" : line.group().getDisplayName();
                    int rowHeight = line.height() - 1;
                    boolean hovered = VaeDrawHelper.hit(mx, localMy, innerX, rowY, rowW, rowHeight);
                    gg.fill(innerX, rowY, innerX + rowW, rowY + rowHeight,
                            hovered ? VaeTheme.BG_ROW_HOVER : VaeTheme.BG_HEADER);
                    VaeDrawHelper.drawRowSeparator(gg, innerX, rowY + rowHeight, rowW);
                    (collapsed ? VaeIcon.CHEVRON_RIGHT : VaeIcon.CHEVRON_DOWN).drawCentered(gg, innerX + 10f, rowY + rowHeight * 0.5f, 8f, VaeTheme.BRASS_TEXT);
                    VaeDrawHelper.drawText(gg, label, innerX + 18, VaeDrawHelper.centeredTextY(rowY, rowHeight), VaeTheme.TEXT_SECONDARY);
                    String count = String.valueOf(line.count());
                    VaeDrawHelper.drawText(gg, count, innerX + rowW - VaeDrawHelper.textWidth(count) - 7, VaeDrawHelper.centeredTextY(rowY, rowHeight), VaeTheme.TEXT_MUTED);
                    headerButtons.add(new ButtonRect(isNbt ? "group:nbt" : "group:" + line.group().name(),
                            innerX, rowY, rowW, Math.min(rowHeight, clippedY - rowY)));
                }
                case ATTR_ROW -> renderAttributeRow(gg, attrRows.get(line.index()), line.index(), innerX, rowY, rowW, i, mx, localMy, tip);
                case NBT_ROW -> renderNbtRow(gg, nbtRows.get(line.index()), line.index(), innerX, rowY, rowW, i, mx, localMy, tip);
                case ENCHANT_HEADER -> renderEnchantHeader(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case ENCHANT_EMPTY -> renderEnchantEmpty(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case ENCHANT_INSTANCE_HINT -> renderInstanceOnlyGuideCard(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip,
                        "附魔编辑仅作用于单个物品（防止批量覆写背包中各件不同附魔的装备）", "仅此一件");
                case ENCHANT_ROW -> renderEnchantRow(gg, enchantDraft.entries.get(line.index()), line.index(), innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_HEADER -> renderApothHeader(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_GEM_ITEM_PANEL -> renderApothGemItemPanel(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_SOCKET_BAR -> renderApothSocketBar(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_INSTANCE_HINT -> renderInstanceOnlyGuideCard(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip,
                        apothDraft != null && apothDraft.gemItem
                                ? "定制宝石种类与纯度仅限「仅此一件」模式"
                                : "稀有度、神化词条与镶嵌宝石仅限「仅此一件」模式（防覆盖随机掉落与重铸）",
                        "切至单件");
                case APOTH_RARITY_BAR -> renderApothRarityBar(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_AFFIX_SUBHEADER -> renderApothAffixSubheader(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_AFFIX_EMPTY -> renderApothAffixEmpty(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_AFFIX_ROW -> renderApothAffixRow(gg, apothDraft.profile.affixes.get(line.index()), line.index(), innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_GEM_SUBHEADER -> renderApothGemSubheader(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_GEM_EMPTY -> renderApothGemEmpty(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case APOTH_GEM_ROW -> renderApothGemRow(gg, apothDraft.profile.gems.get(line.index()), line.index(), innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case SPELL_HEADER -> renderSpellHeader(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case SPELL_CONTROLS -> renderSpellControls(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case SPELL_ROW -> renderSpellRow(gg, spellDraft.spells.get(line.index()), line.index(), innerX, rowY, rowW, clippedY, mx, localMy, tip);
                case SPELL_EMPTY -> renderSpellEmpty(gg, innerX, rowY, rowW, clippedY, mx, localMy, tip);
            }
            rowY += line.height();
        }
        if (inlineNumberBox != null) inlineNumberBox.render(gg, mx, my, partialTick);
        disableScaledScissor(gg);

        // Process any deferred Tab-jump inline box opening now that row hit zones are freshly laid out
        if (pendingInlineKind != InlineTargetKind.NONE && pendingInlineOpenIdx != -1) {
            InlineTargetKind targetKind = pendingInlineKind;
            int targetIdx = pendingInlineOpenIdx;
            pendingInlineKind = InlineTargetKind.NONE;
            pendingInlineOpenIdx = -1;
            openInlineBoxForTarget(targetKind, targetIdx);
        }

        editorScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH,
                editorScroll, visible, editorLines.size(), mx, my);
    }

    private void renderAttributeRow(GuiGraphics gg, EditableAttrRow row, int index, int x, int y, int w, int visualIdx,
                                    int mx, int my, List<String> tip) {
        String name = AttributeSemanticRegistry.getInstance().getLocalizedName(row.attributeId);
        String diffText = buildAttrDiffText(row);
        int diffColor = buildAttrDiffColor(row);

        boolean hasBatchProvenance = row.governingBatchId != null && (row.fromBatchOnly || !row.traces.isEmpty());
        VaeIcon statusIcon = row.removed ? VaeIcon.CLOSE
                : row.isPureAddition ? VaeIcon.ADD
                : hasBatchProvenance ? VaeIcon.LAYERS : null;
        int statusColor = row.removed ? VaeTheme.ACCENT_RED
                : row.isPureAddition ? VaeTheme.ACCENT_GREEN
                : VaeTheme.ACCENT_COPPER;
        String statusTip = row.removed ? "已标记移除"
                : row.isPureAddition ? "新增属性"
                : hasBatchProvenance ? "受批量规则影响（点击跳转到对应批量规则）" : null;
        boolean showModDot = row.modifiedByUser && row.isBaseline && !row.removed;
        String batchJumpId = (!row.removed && !row.isPureAddition && hasBatchProvenance) ? row.governingBatchId : null;

        drawRowSurfaceHeader(gg, x, y, w, visualIdx, name, statusIcon, statusColor, statusTip, batchJumpId, showModDot,
                diffText, diffColor, row.removed, row.attributeId, null, null, mx, my, tip);

        int cy = y + ROW_CONTROLS_Y;
        int delX = x + w - 22;
        boolean canRevert = row.isBaseline && (row.modifiedByUser || row.removed);
        int revertW = row.removed ? 24 : 18;
        int revertX = row.removed ? (x + w - revertW - 4) : (canRevert ? delX - 21 : -1);
        int rightEdge = canRevert ? revertX - 5 : delX - 5;

        int plusX = rightEdge - STEPPER_W;
        int valW = 54;
        int valX = plusX - valW - 3;
        int minusX = valX - STEPPER_W - 3;
        boolean showOperation = advancedMode || !row.isBaseline || row.operation != AttributeOperationMode.ADDITION;
        int opW = 28;
        int opX = showOperation ? minusX - opW - 5 : -1;
        int slX = x + 8;
        int slW = (showOperation ? opX : minusX) - slX - 8;

        if (!row.removed) {
            if (canRevert) {
                iconRowButton(gg, revertX, cy, 18, VaeIcon.RESET, VaeDrawHelper.ButtonTone.STONE, VaeTheme.ACCENT_GOLD, mx, my, tip, "恢复原版数值");
            }
            // Quiet neutral trash button until hovered -> ember danger red (reduces visual noise)
            boolean delHov = VaeDrawHelper.hit(mx, my, delX, cy, 18, ROW_CONTROL_H);
            iconRowButton(gg, delX, cy, 18, VaeIcon.TRASH,
                    delHov ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                    delHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_MUTED, mx, my, tip,
                    row.isBaseline ? "移除自带属性" : "删除新增属性");

            // Signature: Anvil Calibration Slider with piecewise practical range & vanilla baseline notch
            double min = row.semantic.softMin();
            double max = row.semantic.softMax();
            double step = row.semantic.defaultStep();
            double ratio = CalibrationSliderMath.valueToRatio(row.currentValue, min, max, step,
                    row.baselineDisplayValue, row.isBaseline);
            double anchorRatio = row.isBaseline
                    ? CalibrationSliderMath.valueToRatio(row.baselineDisplayValue, min, max, step, row.baselineDisplayValue, true)
                    : -1.0;
            boolean outOfRange = ratio < 0.0 || ratio > 1.0;
            int sliderFill = VaeTheme.BRASS_FILL;
            if (row.isBaseline && Math.abs(row.currentValue - row.baselineDisplayValue) > 0.0001) {
                boolean good = row.semantic.higherIsBetter()
                        ? (row.currentValue > row.baselineDisplayValue)
                        : (row.currentValue < row.baselineDisplayValue);
                sliderFill = good ? VaeTheme.BRASS_FILL : VaeTheme.ACCENT_RED;
            }
            VaeDrawHelper.drawCalibrationSlider(gg, slX, cy, slW, ROW_CONTROL_H,
                    ratio, anchorRatio, row.isBaseline, sliderFill, outOfRange);

            if (showOperation) {
                String operation = switch (row.operation) {
                    case ADDITION -> "+N";
                    case MULTIPLY_BASE -> "+%";
                    case MULTIPLY_TOTAL -> "×%";
                };
                rowButton(gg, opX, cy, opW, operation, VaeTheme.ACCENT_COPPER, mx, my);
                if (VaeDrawHelper.hit(mx, my, opX, cy, opW, ROW_CONTROL_H)) {
                    tip.add("计算方式：" + row.operation.getFriendlyLabel() + "（点击切换）");
                    tip.add(row.operation.getExplanation());
                }
            }
            rowButton(gg, minusX, cy, STEPPER_W, "−", VaeTheme.TEXT_SECONDARY, mx, my);
            if (!(inlineKind == InlineTargetKind.ATTR && inlineRowIndex == index)) {
                boolean valHov = VaeDrawHelper.hit(mx, my, valX, cy, valW, ROW_CONTROL_H);
                VaeDrawHelper.drawInputCell(gg, valX, cy, valW, ROW_CONTROL_H, formatRowDisplay(row), VaeTheme.TEXT_PRIMARY, valHov);
                if (valHov) tip.add("点击输入数值或算式（如 7*1.5），编辑时可用 Tab 切下一项");
            }
            rowButton(gg, plusX, cy, STEPPER_W, "+", VaeTheme.TEXT_SECONDARY, mx, my);
        } else {
            gg.fill(x + 8, cy + ROW_CONTROL_H / 2, revertX - 8, cy + ROW_CONTROL_H / 2 + 1, VaeTheme.ROW_SEPARATOR);
            boolean revHov = VaeDrawHelper.hit(mx, my, revertX, cy, revertW, ROW_CONTROL_H);
            VaeDrawHelper.drawIconButton(gg, revertX, cy, revertW, ROW_CONTROL_H, VaeIcon.RESET, 10,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.ACCENT_GOLD, revHov, true);
            if (revHov) tip.add("恢复此属性");
        }

        activeRowZones.add(new RowHitZone(false, index, x, y, w, EDITOR_ROW - 1,
                revertX, revertW, row.removed ? -1 : delX, 18,
                opX, opW, plusX, valX, valW, minusX, slX, slW));
        if (VaeDrawHelper.hit(mx, my, x, y, w, ROW_CONTROLS_Y) && tip.isEmpty()) {
            tip.add(name);
            if (advancedMode) tip.add(row.attributeId);
            if (instanceMode && activeSlot.isVanilla()) tip.add("此处编辑装备自身属性；宝石和词缀加成另计，可在右侧查看。");
            if (row.isBaseline) tip.add("原版默认值: " + formatValueForSemantic(row.semantic, row.baselineDisplayValue, row.operation, false));
            if (!row.semantic.shortDesc().isBlank()) tip.add(row.semantic.shortDesc());
            if (!row.traces.isEmpty()) tip.addAll(row.traces);
            tip.add("拖动滑块靠近刻度线自动吸附原版值 · 按住 Shift 步进 ×5");
        }
    }

    private void renderNbtRow(GuiGraphics gg, EditableNbtRow row, int index, int x, int y, int w, int visualIdx,
                              int mx, int my, List<String> tip) {
        String diffText;
        int diffColor;
        if (row.def.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
            diffText = row.boolValue ? "开启" : "关闭";
            diffColor = row.boolValue ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_MUTED;
        } else {
            diffText = row.modified && Math.abs(row.numValue - row.origNum) > 0.0001
                    ? AttributeSemantic.formatCompact(row.origNum) + " → " + AttributeSemantic.formatCompact(row.numValue)
                    : AttributeSemantic.formatCompact(row.numValue);
            diffColor = row.modified ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_MUTED;
        }
        drawRowSurfaceHeader(gg, x, y, w, visualIdx, row.def.zhName(), null, 0, null, null, row.modified,
                diffText, diffColor, false, null, row.def.adapterId(), row.def.key(), mx, my, tip);

        int cy = y + ROW_CONTROLS_Y;
        int revertX = x + w - 22;
        int plusX = revertX - STEPPER_W - 5;
        int valW = 54;
        int valX = plusX - valW - 3;
        int minusX = valX - STEPPER_W - 3;
        int slX = x + 8;
        int slW = minusX - slX - 8;

        iconRowButton(gg, revertX, cy, 18, VaeIcon.RESET, VaeDrawHelper.ButtonTone.STONE,
                row.modified ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_DISABLED, mx, my, tip, "恢复原数值");

        if (row.def.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
            valW = 32;
            valX = revertX - valW - 6;
            boolean hov = VaeDrawHelper.hit(mx, my, valX, cy, valW, ROW_CONTROL_H);
            gg.fill(x + 8, cy + ROW_CONTROL_H / 2, valX - 8, cy + ROW_CONTROL_H / 2 + 1, VaeTheme.ROW_SEPARATOR);
            VaeDrawHelper.drawToggleSwitch(gg, valX + 2, cy + 2, 28, 13, row.boolValue, VaeTheme.ACCENT_GREEN, hov);
            if (hov) tip.add(row.def.zhName() + "：" + (row.boolValue ? "开启" : "关闭"));
        } else {
            double ratio = CalibrationSliderMath.valueToRatio(row.numValue, row.def.min(), row.def.max(), row.def.step(), row.origNum, true);
            double anchorRatio = CalibrationSliderMath.valueToRatio(row.origNum, row.def.min(), row.def.max(), row.def.step(), row.origNum, true);
            VaeDrawHelper.drawCalibrationSlider(gg, slX, cy, slW, ROW_CONTROL_H, ratio, anchorRatio, true, VaeTheme.ACCENT_PURPLE, false);
            rowButton(gg, minusX, cy, STEPPER_W, "−", VaeTheme.TEXT_SECONDARY, mx, my);
            if (!(inlineKind == InlineTargetKind.NBT && inlineRowIndex == index)) {
                boolean valHov = VaeDrawHelper.hit(mx, my, valX, cy, valW, ROW_CONTROL_H);
                VaeDrawHelper.drawInputCell(gg, valX, cy, valW, ROW_CONTROL_H,
                        AttributeSemantic.formatCompact(row.numValue), VaeTheme.TEXT_PRIMARY, valHov);
                if (valHov) tip.add("点击输入数值或算式，编辑时可用 Tab 切下一项");
            }
            rowButton(gg, plusX, cy, STEPPER_W, "+", VaeTheme.TEXT_SECONDARY, mx, my);
        }
        activeRowZones.add(new RowHitZone(true, index, x, y, w, EDITOR_ROW - 1,
                revertX, 18, -1, 0, -1, 0, plusX, valX, valW, minusX, slX, slW));
        if (VaeDrawHelper.hit(mx, my, x, y, w, ROW_CONTROLS_Y) && tip.isEmpty()) {
            tip.addAll(List.of(row.def.zhName(), row.def.description()));
        }
    }

    private void drawRowSurfaceHeader(GuiGraphics gg, int x, int y, int w, int visualIdx, String name,
                                      @Nullable VaeIcon statusIcon, int statusColor, @Nullable String statusTip,
                                      @Nullable String batchJumpId, boolean modifiedDot, String rightText, int rightColor,
                                      boolean strikeout, @Nullable String attrId, @Nullable String nbtAdapterId,
                                      @Nullable String nbtKey, int mx, int my, List<String> tip) {
        int h = EDITOR_ROW - 1;
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, h);
        int bg = hovered ? VaeTheme.BG_ROW_HOVER : (visualIdx % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
        gg.fill(x, y, x + w, y + h, bg);
        VaeDrawHelper.drawRowSeparator(gg, x, y + h, w);

        if (attrId != null) {
            VaeAttributeIcons.drawAttributeIcon(gg, attrId, x + 7, y + 5, 12);
        } else if (nbtAdapterId != null) {
            VaeAttributeIcons.drawNbtIcon(gg, nbtAdapterId, nbtKey, x + 7, y + 5, 12);
        }
        int titleX = x + 23;

        int rightW = VaeDrawHelper.textWidth(rightText);
        int extraW = (statusIcon != null ? 18 : 0) + (modifiedDot ? 10 : 0);
        int nameMax = Math.max(30, x + w - rightW - extraW - titleX - 12);
        String trimmedName = VaeDrawHelper.trim(name, nameMax);
        VaeDrawHelper.drawText(gg, trimmedName, titleX, y + 6, strikeout ? VaeTheme.TEXT_MUTED : VaeTheme.TEXT_PRIMARY);
        int trimmedNameW = VaeDrawHelper.textWidth(trimmedName);
        if (strikeout) {
            VaeDrawHelper.drawStrikethrough(gg, titleX, y + 6, trimmedNameW, VaeTheme.ACCENT_RED);
        }
        int bx = titleX + 5 + trimmedNameW;
        int rightLimit = x + w - rightW - 10;
        if (statusIcon != null && bx + 13 <= rightLimit) {
            int sw = VaeDrawHelper.drawIconChip(gg, bx, y + 5, statusIcon, statusColor);
            if (batchJumpId != null) {
                headerButtons.add(new ButtonRect("jump_batch:" + batchJumpId, bx, y + 5, sw, 11));
            }
            if (statusTip != null && VaeDrawHelper.hit(mx, my, bx, y + 5, sw, 11)) {
                tip.add(statusTip);
            }
        } else if (modifiedDot && bx + 6 <= rightLimit) {
            VaeDrawHelper.drawStatusDot(gg, bx, y + 9, 4, VaeTheme.ACCENT_GOLD, true);
            if (VaeDrawHelper.hit(mx, my, bx - 2, y + 6, 9, 10)) {
                tip.add("已修改");
            }
        }
        if (!rightText.isEmpty()) {
            int rx = x + w - rightW - 7;
            VaeDrawHelper.drawText(gg, rightText, rx, y + 6, rightColor);
            if (strikeout) {
                VaeDrawHelper.drawStrikethrough(gg, rx, y + 6, rightW, VaeTheme.TEXT_MUTED);
            }
        }
    }

    private void renderEnchantHeader(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (enchantDraft == null) return;
        int rowHeight = 23;
        int diffs = EnchantmentRuleData.countDiffs(origEnchants, enchantDraft.entries);
        boolean modified = diffs > 0;

        int addBtnW = 22;
        int addBtnX = x + w - addBtnW - 4;
        int revertW = 18;
        int revertX = modified ? (addBtnX - revertW - 3) : addBtnX;
        int rightLimit = modified ? revertX - 6 : addBtnX - 6;
        int collapseW = Math.max(20, rightLimit - x);

        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, collapseW, rowHeight);
        gg.fill(x, y, x + w, y + rowHeight, hovered ? VaeTheme.BG_ROW_HOVER : VaeTheme.BG_HEADER);
        VaeDrawHelper.drawRowSeparator(gg, x, y + rowHeight, w);
        (enchantsCollapsed ? VaeIcon.CHEVRON_RIGHT : VaeIcon.CHEVRON_DOWN).drawCentered(
                gg, x + 10f, y + rowHeight * 0.5f, 8f, VaeTheme.ACCENT_PURPLE);

        String title = "附魔";
        VaeDrawHelper.drawText(gg, title, x + 18, VaeDrawHelper.centeredTextY(y, rowHeight), VaeTheme.TEXT_PRIMARY);
        int infoX = x + 18 + VaeDrawHelper.textWidth(title) + 7;
        String countText = enchantDraft.entries.size() + " 项";
        int countCol = enchantDraft.entries.isEmpty() ? VaeTheme.TEXT_MUTED : VaeTheme.ACCENT_PURPLE;
        if (infoX + VaeDrawHelper.textWidth(countText) <= rightLimit) {
            VaeDrawHelper.drawText(gg, countText, infoX, VaeDrawHelper.centeredTextY(y, rowHeight), countCol);
            infoX += VaeDrawHelper.textWidth(countText) + 6;
        }
        if (modified && infoX + 6 <= rightLimit) {
            VaeDrawHelper.drawStatusDot(gg, infoX, y + 10, 4, VaeTheme.ACCENT_GOLD, true);
            infoX += 10;
        }

        // Check if any active enchantments have vanilla incompatibilities
        boolean anyConflict = hasAnyEnchantmentConflict();
        if (anyConflict && infoX + 12 <= rightLimit) {
            VaeIcon.WARNING.drawCentered(gg, infoX + 5f, y + rowHeight * 0.5f, 9.5f, VaeTheme.ACCENT_GOLD);
            if (VaeDrawHelper.hit(mx, my, infoX - 1, y + 3, 13, 17)) {
                tip.add("当前附魔列表中存在原版互斥组合（已允许强制共存）");
            }
        }

        if (hovered && tip.isEmpty()) {
            tip.add("单件附魔 (" + enchantDraft.entries.size() + " 项)"
                    + (modified ? " · " + diffs + " 处变动" : "")
                    + (enchantsCollapsed ? " · 点击展开" : " · 点击折叠"));
        }

        int hitH = Math.min(rowHeight, clippedY - y);
        if (hitH > 0) {
            headerButtons.add(new ButtonRect("group:enchants", x, y, collapseW, hitH));
        }

        if (y + 20 <= clippedY) {
            if (modified) {
                action(gg, headerButtons, "enchant:revert", revertX, y + 3, revertW, 17, "", VaeIcon.RESET,
                        VaeDrawHelper.ButtonTone.STONE, awaitingSave == null ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_DISABLED,
                        awaitingSave == null, mx, my, tip, "还原全部附魔改动");
            }
            action(gg, headerButtons, "enchant:add", addBtnX, y + 3, addBtnW, 17, "", VaeIcon.ADD,
                    VaeDrawHelper.ButtonTone.STONE,
                    awaitingSave == null ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_DISABLED,
                    awaitingSave == null, mx, my, tip, "添加附魔（支持原版与所有模组附魔）");
        }
    }

    private void renderEnchantEmpty(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        int h = 28;
        int hitH = Math.min(h, Math.max(0, clippedY - y));
        boolean enabled = awaitingSave == null && hitH > 4;
        ButtonRect btn = new ButtonRect("enchant:add", x + 6, y + 4, w - 12, Math.max(0, hitH - 6));
        boolean hov = enabled && btn.hit(mx, my);
        if (enabled) headerButtons.add(btn);
        gg.fill(x, y, x + w, y + h - 1, VaeTheme.BG_ROW);
        VaeDrawHelper.drawRowSeparator(gg, x, y + h - 1, w);
        VaeDrawHelper.drawIconLabelButton(gg, x + 6, y + 4, w - 12, 19, VaeIcon.SPARKLE, "添加附魔",
                hov ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                hov ? VaeTheme.TEXT_PRIMARY : VaeTheme.ACCENT_PURPLE, hov, enabled);
        if (hov && tip.isEmpty()) tip.add("为此件物品选择并添加附魔（支持拼音搜索、常规满级与自定义等级）");
    }

    private void renderEnchantRow(GuiGraphics gg, EnchantmentEntry entry, int index, int x, int y, int w, int clippedY,
                                  int mx, int my, List<String> tip) {
        int cardH = 36;
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, cardH - 1);
        EnchantmentInfo info = EnchantmentBridge.getInfo(entry.enchantmentId, selectedStack);
        String displayName = info != null ? info.displayName() : EnchantmentBridge.getDisplayName(entry.enchantmentId);
        int normalMax = info != null ? info.maxLevel() : 5;
        boolean curse = info != null && info.curse();
        boolean treasure = info != null && info.treasureOnly();
        boolean overMax = info != null && entry.level > normalMax;
        boolean compat = info == null || info.compatibleWithStack();

        Map<String, Integer> origMap = EnchantmentRuleData.toLevelMap(origEnchants);
        Integer origLv = origMap.get(entry.enchantmentId.toLowerCase(Locale.ROOT));
        boolean isAdded = origLv == null;
        boolean isChanged = origLv != null && origLv != entry.level;

        List<String> otherIds = new ArrayList<>();
        if (enchantDraft != null) {
            for (int i = 0; i < enchantDraft.entries.size(); i++) {
                if (i != index) otherIds.add(enchantDraft.entries.get(i).enchantmentId);
            }
        }
        List<String> conflicts = info != null ? EnchantmentBridge.findConflictNames(info.enchantment(), otherIds) : List.of();
        boolean hasConflict = !conflicts.isEmpty();

        int rowBg = hovered ? VaeTheme.BG_ROW_HOVER : (index % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
        gg.fill(x, y, x + w, y + cardH - 1, rowBg);
        if (isAdded) {
            gg.fill(x, y, x + 2, y + cardH - 1, VaeTheme.ACCENT_GREEN);
        } else if (isChanged) {
            gg.fill(x, y, x + 2, y + cardH - 1, VaeTheme.ACCENT_GOLD);
        } else if (curse) {
            gg.fill(x, y, x + 2, y + cardH - 1, VaeTheme.ACCENT_RED);
        }
        VaeDrawHelper.drawRowSeparator(gg, x, y + cardH - 1, w);

        int iconCol = curse ? VaeTheme.ACCENT_RED : (treasure ? VaeTheme.ACCENT_GOLD : VaeTheme.ACCENT_PURPLE);
        VaeIcon.SPARKLE.drawCentered(gg, x + 11f, y + 17.5f, 10f, iconCol);
        int textX = x + 20;

        int cy = y + 9;
        int delX = x + w - 22;
        int replaceW = 18;
        int replaceX = delX - replaceW - 3;
        int plusX = replaceX - STEPPER_W - 4;
        int lvW = 40;
        int lvX = plusX - lvW - 2;
        int minusX = lvX - STEPPER_W - 2;
        boolean showWarn = overMax || hasConflict || !compat;
        int warnX = minusX - 13;

        boolean controlsVisible = cy + ROW_CONTROL_H <= clippedY + 2;
        if (controlsVisible) {
            boolean delHov = VaeDrawHelper.hit(mx, my, delX, cy, 18, ROW_CONTROL_H);
            iconRowButton(gg, delX, cy, 18, VaeIcon.TRASH,
                    delHov ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                    delHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_MUTED, mx, my, tip, "移除此附魔");
            iconRowButton(gg, replaceX, cy, replaceW, VaeIcon.SWAP, VaeDrawHelper.ButtonTone.STONE,
                    VaeTheme.BRASS_TEXT, mx, my, tip, "替换为其他附魔");

            if (showWarn) {
                VaeIcon.WARNING.drawCentered(gg, warnX + 5f, cy + ROW_CONTROL_H * 0.5f, 10f, VaeTheme.ACCENT_GOLD);
                if (VaeDrawHelper.hit(mx, my, warnX - 2, cy, 14, ROW_CONTROL_H)) {
                    if (overMax) tip.add("超过常规满级 " + EnchantmentRuleData.formatLevel(normalMax) + "（仍可正常生效）");
                    if (hasConflict) tip.add("与「" + String.join("、", conflicts) + "」原版互斥（已允许强制共存）");
                    if (!compat) tip.add("此物品原版不支持该附魔（已强制附魔）");
                }
            }

            boolean canDec = entry.level > EnchantmentRuleData.MIN_LEVEL;
            boolean canInc = entry.level < EnchantmentRuleData.MAX_LEVEL;
            boolean decHov = canDec && VaeDrawHelper.hit(mx, my, minusX, cy, STEPPER_W, ROW_CONTROL_H);
            VaeDrawHelper.drawIconButton(gg, minusX, cy, STEPPER_W, ROW_CONTROL_H, VaeIcon.MINUS, 9,
                    VaeDrawHelper.ButtonTone.STONE, canDec ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_DISABLED, decHov, canDec);

            if (!(inlineKind == InlineTargetKind.ENCHANT && inlineRowIndex == index)) {
                boolean valHov = VaeDrawHelper.hit(mx, my, lvX, cy, lvW, ROW_CONTROL_H);
                int lvCol = overMax ? VaeTheme.ACCENT_GOLD
                        : isChanged ? (entry.level > origLv ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_RED)
                        : VaeTheme.TEXT_PRIMARY;
                VaeDrawHelper.drawInputCell(gg, lvX, cy, lvW, ROW_CONTROL_H, "Lv." + entry.level, lvCol, valHov);
                if (valHov) {
                    tip.add(displayName + " " + EnchantmentRuleData.formatLevel(entry.level)
                            + (info != null ? "（常规满级 " + EnchantmentRuleData.formatLevel(normalMax) + "）" : ""));
                    tip.add("左键输入等级（1~255，支持 Tab 切换）· 右键一键切满级");
                    tip.add("按住 Shift 点击 +/− ±5 级 · 按住 Ctrl ±10 级");
                }
            }

            boolean incHov = canInc && VaeDrawHelper.hit(mx, my, plusX, cy, STEPPER_W, ROW_CONTROL_H);
            VaeDrawHelper.drawIconButton(gg, plusX, cy, STEPPER_W, ROW_CONTROL_H, VaeIcon.ADD, 9,
                    VaeDrawHelper.ButtonTone.STONE, canInc ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_DISABLED, incHov, canInc);
        }

        int textRight = showWarn ? warnX - 4 : minusX - 6;
        int textMaxW = Math.max(30, textRight - textX);
        int nameCol = curse ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_PRIMARY;
        int statusReserve = isAdded ? 18 : 0;
        String trimmedName = VaeDrawHelper.trim(displayName, Math.max(24, textMaxW - statusReserve));
        VaeDrawHelper.drawText(gg, trimmedName, textX, y + 5, nameCol);

        int bx = textX + VaeDrawHelper.textWidth(trimmedName) + 5;
        if (isAdded && bx + 13 <= textRight) {
            bx += VaeDrawHelper.drawIconChip(gg, bx, y + 4, VaeIcon.ADD, VaeTheme.ACCENT_GREEN) + 5;
        } else if (isChanged) {
            String diffTxt = EnchantmentRuleData.formatLevel(origLv) + "→" + EnchantmentRuleData.formatLevel(entry.level);
            int dw = VaeDrawHelper.textWidth(diffTxt);
            if (bx + dw <= textRight) {
                VaeDrawHelper.drawText(gg, diffTxt, bx, y + 5,
                        entry.level > origLv ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_RED);
                bx += dw + 5;
            }
        }
        if (info != null && !"minecraft".equals(info.namespace())) {
            String modTag = "· " + VaeModMeta.getModDisplayName(info.namespace());
            if (bx + 20 < textRight) {
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(modTag, textRight - bx), bx, y + 5, VaeTheme.TEXT_MUTED);
            }
        }

        String subLine;
        int subColor = VaeTheme.TEXT_MUTED;
        if (hasConflict) {
            subLine = "与「" + String.join("、", conflicts) + "」互斥";
            subColor = VaeTheme.ACCENT_GOLD;
        } else if (overMax) {
            subLine = "超限 · 常规上限 " + EnchantmentRuleData.formatLevel(normalMax);
            subColor = VaeTheme.ACCENT_GOLD;
        } else if (!compat) {
            subLine = "非常规适用 · 常规 " + (normalMax <= 1 ? "单级" : "Lv.1~" + normalMax);
        } else if (info != null) {
            subLine = (normalMax <= 1 ? "单级附魔" : "常规上限 " + EnchantmentRuleData.formatLevel(normalMax))
                    + (treasure && !curse ? " · 宝藏" : "")
                    + (curse ? " · 诅咒" : "")
                    + " · " + info.rarityLabel();
        } else {
            subLine = entry.enchantmentId;
        }
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(subLine, textMaxW), textX, y + 19, subColor);

        if (controlsVisible) {
            activeEnchantZones.add(new EnchantRowHitZone(index, x, y, w, Math.min(cardH, Math.max(0, clippedY - y)),
                    minusX, lvX, lvW, plusX, replaceX, replaceW, delX, 18));
        }

        if (hovered && tip.isEmpty()) {
            tip.add(displayName + " " + EnchantmentRuleData.formatLevel(entry.level)
                    + (advancedMode ? " (" + entry.enchantmentId + ")" : ""));
            if (info != null) {
                tip.add(VaeModMeta.getModDisplayName(info.namespace()) + " · " + info.groupLabel()
                        + " · 常规上限 " + EnchantmentRuleData.formatLevel(normalMax));
            }
            if (hasConflict) tip.add("与「" + String.join("、", conflicts) + "」原版互斥（已强制共存）");
            tip.add("点击等级框可直接输入（1~255）· 右键一键切满级");
        }
    }

    private boolean hasAnyEnchantmentConflict() {
        if (enchantDraft == null || enchantDraft.entries.size() < 2) return false;
        List<String> ids = new ArrayList<>(enchantDraft.entries.size());
        for (EnchantmentEntry e : enchantDraft.entries) ids.add(e.enchantmentId);
        for (EnchantmentEntry e : enchantDraft.entries) {
            var ench = EnchantmentBridge.resolve(e.enchantmentId);
            if (!EnchantmentBridge.findConflictNames(ench, ids).isEmpty()) return true;
        }
        return false;
    }

    private void renderSpellHeader(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (spellDraft == null) return;
        int rowHeight = 23;
        int addBtnW = 22;
        int addBtnX = x + w - addBtnW - 4;
        int collapseW = addBtnX - x - 6;
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, collapseW, rowHeight);
        gg.fill(x, y, x + w, y + rowHeight, hovered ? VaeTheme.BG_ROW_HOVER : VaeTheme.BG_HEADER);
        VaeDrawHelper.drawRowSeparator(gg, x, y + rowHeight, w);
        (spellsCollapsed ? VaeIcon.CHEVRON_RIGHT : VaeIcon.CHEVRON_DOWN).drawCentered(gg, x + 10f, y + rowHeight * 0.5f, 8f, VaeTheme.ACCENT_PURPLE);
        String title = "绑定法术";
        VaeDrawHelper.drawText(gg, title, x + 18, VaeDrawHelper.centeredTextY(y, rowHeight), VaeTheme.TEXT_PRIMARY);

        int infoX = x + 18 + VaeDrawHelper.textWidth(title) + 7;
        int pipsW = 0;
        if (infoX + 12 < addBtnX - 4) {
            int maxPips = Math.min(8, Math.max(1, (addBtnX - infoX - 18) / 8));
            int totalSlots = spellDraft.present || !spellDraft.spells.isEmpty() ? spellDraft.maxSpells : 0;
            pipsW = VaeDrawHelper.drawSpellSlotPips(gg, infoX, y + 7, spellDraft.spells.size(), totalSlots, maxPips);
        }
        if (spellDraft.modified && infoX + pipsW + 8 < addBtnX - 2) {
            VaeDrawHelper.drawStatusDot(gg, infoX + pipsW + 4, y + 10, 4, VaeTheme.ACCENT_GOLD, true);
        }
        if (hovered && tip.isEmpty()) {
            String countInfo = spellDraft.present || !spellDraft.spells.isEmpty()
                    ? spellDraft.spells.size() + "/" + spellDraft.maxSpells + " 槽"
                    : "0 槽";
            tip.add("铁魔法 · 绑定法术 (" + countInfo + ")" + (spellDraft.modified ? " · 已修改" : ""));
        }
        int hitH = Math.min(rowHeight, clippedY - y);
        if (hitH > 0) {
            headerButtons.add(new ButtonRect("group:spells", x, y, Math.max(20, collapseW), hitH));
        }

        boolean isScroll = IronsSpellbooksBridge.isScrollItem(selectedStack);
        VaeIcon addIcon = isScroll && !spellDraft.spells.isEmpty() ? VaeIcon.SWAP : VaeIcon.ADD;
        if (y + 20 <= clippedY) {
            action(gg, headerButtons, "spell:add", addBtnX, y + 3, addBtnW, 17, "", addIcon,
                    VaeDrawHelper.ButtonTone.STONE,
                    awaitingSave == null ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_DISABLED,
                    awaitingSave == null, mx, my, tip,
                    isScroll ? "更换卷轴法术" : "给物品绑定铁魔法法术");
        }
    }

    private void renderSpellControls(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (spellDraft == null) return;
        int barH = 25;
        gg.fill(x, y, x + w, y + barH - 1, VaeTheme.BG_ROW_ALT);
        VaeDrawHelper.drawRowSeparator(gg, x, y + barH - 1, w);
        if (y + 20 > clippedY) return;

        int cy = y + 4;
        boolean isScroll = IronsSpellbooksBridge.isScrollItem(selectedStack);
        int cx = x + 7;
        if (isScroll) {
            VaeIcon.LOCK.drawCentered(gg, cx + 5f, cy + 8.5f, 10f, VaeTheme.TEXT_MUTED);
            VaeDrawHelper.drawSpellSlotPips(gg, cx + 15, cy + 5, Math.min(1, spellDraft.spells.size()), 1, 1);
            if (VaeDrawHelper.hit(mx, my, cx - 2, cy, 32, 17) && tip.isEmpty()) {
                tip.add("卷轴固定单法术槽");
            }
        } else {
            VaeIcon.LAYERS.drawCentered(gg, cx + 5f, cy + 8.5f, 10f, VaeTheme.TEXT_MUTED);
            if (VaeDrawHelper.hit(mx, my, cx - 2, cy, 15, 17) && tip.isEmpty()) {
                tip.add("法术槽数量（上限 15）");
            }
            cx += 15;
            boolean canDec = awaitingSave == null && spellDraft.maxSpells > Math.max(1, spellDraft.spells.size());
            boolean canInc = awaitingSave == null && spellDraft.maxSpells < 15;
            action(gg, headerButtons, "spell:max_minus", cx, cy, 16, 17, "", VaeIcon.MINUS,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, canDec, mx, my, tip, "减少法术槽位");
            cx += 18;
            VaeDrawHelper.drawInputCell(gg, cx, cy, 22, 17, String.valueOf(spellDraft.maxSpells), VaeTheme.TEXT_PRIMARY, false);
            cx += 24;
            action(gg, headerButtons, "spell:max_plus", cx, cy, 16, 17, "", VaeIcon.ADD,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, canInc, mx, my, tip, "增加法术槽位（最多 15）");
            cx += 22;

            boolean labeledToggles = cx + 98 < x + w - 28;
            int equipW = labeledToggles ? 44 : 20;
            if (cx + equipW < x + w - 28) {
                action(gg, headerButtons, "spell:must_equip", cx, cy, equipW, 17,
                        labeledToggles ? "佩戴" : "", VaeIcon.EQUIP,
                        spellDraft.mustEquip ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                        spellDraft.mustEquip ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED,
                        awaitingSave == null, mx, my, tip,
                        "需佩戴施法：" + (spellDraft.mustEquip ? "开启（穿戴后生效）" : "关闭（手持就能施法）"));
                cx += equipW + 4;
            }
            int wheelW = labeledToggles ? 44 : 20;
            if (cx + wheelW < x + w - 28) {
                action(gg, headerButtons, "spell:wheel", cx, cy, wheelW, 17,
                        labeledToggles ? "轮盘" : "", VaeIcon.WHEEL,
                        spellDraft.spellWheel ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                        spellDraft.spellWheel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED,
                        awaitingSave == null, mx, my, tip,
                        "在法术轮盘中显示：" + (spellDraft.spellWheel ? "开启" : "关闭"));
            }
        }

        int revertX = x + w - 22;
        boolean canRevert = awaitingSave == null && spellDraft.modified;
        action(gg, headerButtons, "spell:revert", revertX, cy, 18, 17, "", VaeIcon.RESET,
                VaeDrawHelper.ButtonTone.STONE, canRevert ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_DISABLED,
                canRevert, mx, my, tip, "还原法术改动");
    }

    private void renderSpellEmpty(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        int h = 26;
        int hitH = Math.min(h, Math.max(0, clippedY - y));
        boolean enabled = awaitingSave == null && hitH > 4;
        ButtonRect btn = new ButtonRect("spell:add", x + 6, y + 3, w - 12, Math.max(0, hitH - 5));
        boolean hov = enabled && btn.hit(mx, my);
        if (enabled) headerButtons.add(btn);
        gg.fill(x, y, x + w, y + h - 1, VaeTheme.BG_ROW);
        VaeDrawHelper.drawRowSeparator(gg, x, y + h - 1, w);
        VaeDrawHelper.drawIconLabelButton(gg, x + 6, y + 3, w - 12, 19, VaeIcon.ADD, "绑定法术",
                VaeDrawHelper.ButtonTone.STONE, hov ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_SECONDARY, hov, enabled);
        if (hov && tip.isEmpty()) tip.add("从铁魔法法术库选择要绑定的法术");
    }

    private void renderSpellRow(GuiGraphics gg, SpellEntry entry, int index, int x, int y, int w, int clippedY,
                                int mx, int my, List<String> tip) {
        int cardH = 35;
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, cardH);
        SpellInfo info = IronsSpellbooksBridge.getSpellInfo(entry.spellId);
        int schoolColor = info != null ? info.schoolColor() : VaeTheme.ACCENT_PURPLE;
        String displayName = info != null ? info.displayName() : IronsSpellbooksBridge.getSpellDisplayName(entry.spellId);
        int normalMax = info != null ? info.maxLevel() : 10;
        boolean overMax = info != null && entry.level > normalMax;

        int rowBg = hovered ? VaeTheme.BG_ROW_HOVER : (index % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
        gg.fill(x, y, x + w, y + cardH - 1, rowBg);
        VaeDrawHelper.drawRowSeparator(gg, x, y + cardH - 1, w);

        int textX = x + 8;
        if (info != null && info.iconTexture() != null) {
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            gg.blit(info.iconTexture(), x + 6, y + 10, 14, 14, 0, 0, 16, 16, 16, 16);
            textX = x + 24;
        }

        int cy = y + 8;
        int delX = x + w - 22;
        int replaceW = 18;
        int replaceX = delX - replaceW - 3;
        int plusX = replaceX - STEPPER_W - 4;
        int lvW = 34;
        int lvX = plusX - lvW - 2;
        int minusX = lvX - STEPPER_W - 2;
        int warnX = minusX - 13;

        if (y + cardH <= clippedY + 4) {
            boolean delHov = VaeDrawHelper.hit(mx, my, delX, cy, 18, ROW_CONTROL_H);
            iconRowButton(gg, delX, cy, 18, VaeIcon.TRASH,
                    delHov ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                    delHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_MUTED, mx, my, tip, "移除法术");
            iconRowButton(gg, replaceX, cy, replaceW, VaeIcon.SWAP, VaeDrawHelper.ButtonTone.STONE, VaeTheme.BRASS_TEXT, mx, my, tip, "替换为其他法术");

            if (overMax) {
                VaeIcon.WARNING.drawCentered(gg, warnX + 5f, cy + ROW_CONTROL_H * 0.5f, 10f, VaeTheme.ACCENT_GOLD);
                if (VaeDrawHelper.hit(mx, my, warnX - 2, cy, 14, ROW_CONTROL_H)) {
                    tip.add("超过常规满级 Lv." + normalMax + "（仍可正常生效）");
                }
            }

            rowButton(gg, minusX, cy, STEPPER_W, "−", VaeTheme.TEXT_SECONDARY, mx, my);
            VaeDrawHelper.drawInputCell(gg, lvX, cy, lvW, ROW_CONTROL_H, "Lv." + entry.level,
                    overMax ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_PRIMARY, false);
            if (VaeDrawHelper.hit(mx, my, lvX, cy, lvW, ROW_CONTROL_H)) {
                tip.add("Lv." + entry.level + (info != null ? "（常规满级 Lv." + normalMax + "）" : "") + " · 按住 Shift 每次 ±5 级");
            }
            rowButton(gg, plusX, cy, STEPPER_W, "+", VaeTheme.TEXT_SECONDARY, mx, my);
        }

        int textRight = overMax ? warnX - 4 : minusX - 6;
        int textMaxW = Math.max(30, textRight - textX);
        String trimmedName = VaeDrawHelper.trim(displayName, textMaxW);
        VaeDrawHelper.drawText(gg, trimmedName, textX, y + 5, VaeTheme.TEXT_PRIMARY);
        if (info != null) {
            int bx = textX + VaeDrawHelper.textWidth(trimmedName) + 6;
            int schoolW = 6 + VaeDrawHelper.textWidth(info.schoolName());
            if (bx + schoolW <= textRight) {
                gg.fill(bx, y + 7, bx + 4, y + 11, schoolColor);
                VaeDrawHelper.drawText(gg, info.schoolName(), bx + 6, y + 5, VaeTheme.TEXT_MUTED);
            }
        }
        String subLine = info != null
                ? info.castTypeLabel() + " · Lv." + info.minLevel() + "~" + normalMax
                : entry.spellId;
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(subLine, textMaxW), textX, y + 19, VaeTheme.TEXT_MUTED);

        activeSpellZones.add(new SpellRowHitZone(index, x, y, w, Math.min(cardH, Math.max(0, clippedY - y)),
                minusX, plusX, replaceX, replaceW, delX, 18));

        if (hovered && tip.isEmpty()) {
            tip.add(displayName + (advancedMode ? " (" + entry.spellId + ")" : ""));
            if (info != null) {
                tip.add(info.schoolName() + " · " + info.castTypeLabel() + " · 耗蓝 " + info.baseManaCost());
            }
            tip.add("按住 Shift 点击 +/− 每次调整 5 级");
        }
    }

    // ==================== Apotheosis & Section Guide Renderers ====================

    private void renderInstanceOnlyGuideCard(GuiGraphics gg, int x, int y, int w, int clippedY,
                                             int mx, int my, List<String> tip, String desc, String switchLabel) {
        int h = 34;
        gg.fill(x, y, x + w, y + h - 1, VaeTheme.BG_ROW_ALT);
        VaeDrawHelper.drawRowSeparator(gg, x, y + h - 1, w);
        if (y + 18 > clippedY) return;

        boolean canSwitch = hasBoundLiveStack() && awaitingSave == null;
        int btnW = canSwitch ? Math.min(82, Math.max(58, VaeDrawHelper.textWidth(switchLabel) + 22)) : 0;
        int btnX = x + w - btnW - 6;
        int textRight = canSwitch ? (btnX - 8) : (x + w - 8);

        VaeIcon.CUBE.drawCentered(gg, x + 11f, y + h * 0.5f, 10f, VaeTheme.ACCENT_PURPLE);
        int textX = x + 21;
        int maxW = Math.max(30, textRight - textX);
        if (canSwitch) {
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(desc, maxW), textX, y + 6, VaeTheme.TEXT_SECONDARY);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim("点击右侧按钮切换后即可直接修改此件装备", maxW),
                    textX, y + 18, VaeTheme.TEXT_MUTED);
            action(gg, headerButtons, "scope_inst", btnX, y + 8, btnW, 18, switchLabel, VaeIcon.CUBE,
                    VaeDrawHelper.ButtonTone.PURPLE_SELECTED, VaeTheme.TEXT_PRIMARY, true, mx, my, tip,
                    "切换到「仅此一件」模式（不影响世界里其他同类物品）");
        } else {
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(desc, maxW), textX, y + 6, VaeTheme.TEXT_SECONDARY);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim("请从左侧「我的装备」选择背包物品，或在背包悬停按 Alt+E 打开", maxW),
                    textX, y + 18, VaeTheme.TEXT_MUTED);
        }
    }

    private void renderApothHeader(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (apothDraft == null) return;
        int rowHeight = 23;
        int diffs = apothDraft.countDiffs(instanceMode, loadedApothSig);
        boolean modified = diffs > 0;

        int addBtnW = (!apothDraft.gemItem && instanceMode) ? 22 : 0;
        int addBtnX = x + w - addBtnW - 4;
        int revertW = modified ? 18 : 0;
        int revertX = modified ? ((addBtnW > 0 ? addBtnX : x + w - 4) - revertW - (addBtnW > 0 ? 3 : 0)) : addBtnX;
        int rightLimit = (modified ? revertX : (addBtnW > 0 ? addBtnX : x + w - 4)) - 6;
        int collapseW = Math.max(20, rightLimit - x);

        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, collapseW, rowHeight);
        gg.fill(x, y, x + w, y + rowHeight, hovered ? VaeTheme.BG_ROW_HOVER : VaeTheme.BG_HEADER);
        VaeDrawHelper.drawRowSeparator(gg, x, y + rowHeight, w);
        (apothCollapsed ? VaeIcon.CHEVRON_RIGHT : VaeIcon.CHEVRON_DOWN).drawCentered(
                gg, x + 10f, y + rowHeight * 0.5f, 8f, VaeTheme.ACCENT_COPPER);

        String title = apothDraft.gemItem ? "神化 · 宝石定制" : "神化";
        VaeDrawHelper.drawText(gg, title, x + 18, VaeDrawHelper.centeredTextY(y, rowHeight), VaeTheme.TEXT_PRIMARY);
        int infoX = x + 18 + VaeDrawHelper.textWidth(title) + 6;

        if (!apothDraft.profile.rarityId.isEmpty() && infoX + 26 <= rightLimit) {
            String rName = ApotheosisBridge.getRarityDisplayName(apothDraft.profile.rarityId);
            int rCol = ApotheosisBridge.getRarityColor(apothDraft.profile.rarityId);
            infoX += VaeDrawHelper.drawInlineTag(gg, infoX, y + 6, rName, rCol) + 5;
        }
        if (!apothDraft.gemItem && infoX + 12 <= rightLimit) {
            int maxPips = Math.min(6, Math.max(1, (rightLimit - infoX - 18) / 9));
            int filled = instanceMode ? apothDraft.profile.gems.size() : 0;
            int pipCol = !apothDraft.profile.rarityId.isEmpty()
                    ? ApotheosisBridge.getRarityColor(apothDraft.profile.rarityId)
                    : VaeTheme.ACCENT_COPPER;
            infoX += VaeDrawHelper.drawGemSocketPips(gg, infoX, y + 7, filled, apothDraft.effectiveSockets, maxPips, pipCol) + 5;
        }
        if (!apothDraft.gemItem && instanceMode && !apothDraft.profile.affixes.isEmpty() && infoX + 28 <= rightLimit) {
            String cnt = apothDraft.profile.affixes.size() + "词条";
            VaeDrawHelper.drawText(gg, cnt, infoX, VaeDrawHelper.centeredTextY(y, rowHeight), VaeTheme.TEXT_MUTED);
            infoX += VaeDrawHelper.textWidth(cnt) + 5;
        }
        if (modified && infoX + 6 <= rightLimit) {
            VaeDrawHelper.drawStatusDot(gg, infoX, y + 10, 4, VaeTheme.ACCENT_GOLD, true);
        }

        if (hovered && tip.isEmpty()) {
            String summary = apothDraft.gemItem
                    ? "神化宝石定制（种类与纯度）"
                    : ("神化 (" + apothDraft.sockets + " 孔 · "
                    + ApotheosisBridge.getRarityDisplayName(apothDraft.profile.rarityId)
                    + (instanceMode ? " · " + apothDraft.profile.affixes.size() + " 词条" : "") + ")");
            tip.add(summary + (apothCollapsed ? " · 点击展开" : " · 点击折叠"));
        }

        int hitH = Math.min(rowHeight, clippedY - y);
        if (hitH > 0) {
            headerButtons.add(new ButtonRect("group:apoth", x, y, collapseW, hitH));
        }
        if (y + 20 <= clippedY) {
            if (modified) {
                action(gg, headerButtons, "apoth:revert_all", revertX, y + 3, revertW, 17, "", VaeIcon.RESET,
                        VaeDrawHelper.ButtonTone.STONE, awaitingSave == null ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_DISABLED,
                        awaitingSave == null, mx, my, tip, "还原全部神化改动");
            }
            if (addBtnW > 0) {
                action(gg, headerButtons, "apoth:add_affix", addBtnX, y + 3, addBtnW, 17, "", VaeIcon.ADD,
                        VaeDrawHelper.ButtonTone.STONE, awaitingSave == null ? VaeTheme.ACCENT_COPPER : VaeTheme.TEXT_DISABLED,
                        awaitingSave == null, mx, my, tip, "添加神化词条");
            }
        }
    }

    private void renderApothGemItemPanel(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (apothDraft == null) return;
        int h = 56;
        gg.fill(x, y, x + w, y + h - 1, VaeTheme.BG_ROW);
        VaeDrawHelper.drawRowSeparator(gg, x, y + h - 1, w);
        if (y + 22 > clippedY) return;

        // Row 1: Gem icon + localized gem name + [更换种类]
        ItemStack previewGem = ApotheosisBridge.createGemStack(apothDraft.profile.gemItemId, apothDraft.profile.rarityId);
        if (!previewGem.isEmpty()) {
            gg.renderItem(previewGem, x + 7, y + 6);
        } else {
            VaeIcon.GEM.drawCentered(gg, x + 15f, y + 14f, 12f, ApotheosisBridge.getRarityColor(apothDraft.profile.rarityId));
        }
        int changeW = 68;
        int changeX = x + w - changeW - 6;
        String gemName = ApotheosisBridge.getGemDisplayName(apothDraft.profile.gemItemId, apothDraft.profile.rarityId);
        int gemCol = ApotheosisBridge.getRarityColor(apothDraft.profile.rarityId);
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(gemName, Math.max(30, changeX - (x + 28) - 6)),
                x + 28, y + 8, gemCol);
        action(gg, headerButtons, "apoth:gem_item_pick", changeX, y + 5, changeW, 17, "更换种类", VaeIcon.SWAP,
                VaeDrawHelper.ButtonTone.STONE, awaitingSave == null ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_DISABLED,
                awaitingSave == null, mx, my, tip, "切换为其他已注册的神化宝石");

        // Row 2: Purity selector: ◀ [Rarity Dropdown] ▶ [最高] [还原]
        int r2y = y + 30;
        if (r2y + 17 > clippedY) return;
        VaeDrawHelper.drawText(gg, "纯度", x + 8, VaeDrawHelper.centeredTextY(r2y, 17), VaeTheme.TEXT_MUTED);
        int cx = x + 34;

        List<RarityInfo> allowed = ApotheosisBridge.getSupportedRaritiesForGem(apothDraft.profile.gemItemId);
        int curIdx = findRarityIndex(allowed, apothDraft.profile.rarityId);
        boolean canPrev = awaitingSave == null && curIdx > 0;
        boolean canNext = awaitingSave == null && curIdx >= 0 && curIdx < allowed.size() - 1;
        action(gg, headerButtons, "apoth:gem_item_pur_prev", cx, r2y, 16, 17, "", VaeIcon.CHEVRON_LEFT,
                VaeDrawHelper.ButtonTone.STONE, canPrev ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                canPrev, mx, my, tip, "降低一阶纯度");
        cx += 18;

        int revertX = x + w - 24;
        boolean modified = apothDraft.hasProfileDiff();
        int maxW = 44;
        int maxX = revertX - maxW - 4;
        int nextX = maxX - 18 - 4;
        int dropW = Math.max(46, Math.min(110, nextX - cx - 2));

        String rLabel = ApotheosisBridge.getRarityDisplayName(apothDraft.profile.rarityId);
        apothRarityBtnRect = new ButtonRect("apoth:rarity_dropdown", cx, r2y, dropW, 17);
        if (awaitingSave == null) headerButtons.add(apothRarityBtnRect);
        boolean dropHov = apothRarityBtnRect.hit(mx, my);
        VaeDrawHelper.drawDropdownButton(gg, cx, r2y, dropW, 17, null, rLabel,
                VaeDrawHelper.ButtonTone.STONE, gemCol, dropHov && awaitingSave == null, awaitingSave == null);
        if (dropHov) tip.add("点击选择宝石纯度（自动限定在该宝石支持的合法范围内）");

        action(gg, headerButtons, "apoth:gem_item_pur_next", cx + dropW + 2, r2y, 16, 17, "", VaeIcon.CHEVRON_RIGHT,
                VaeDrawHelper.ButtonTone.STONE, canNext ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                canNext, mx, my, tip, "提升一阶纯度");

        boolean isMax = !allowed.isEmpty() && curIdx == allowed.size() - 1;
        action(gg, headerButtons, "apoth:gem_item_pur_max", maxX, r2y, maxW, 17, "最高", VaeIcon.CROWN,
                isMax ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.STONE,
                isMax ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_SECONDARY,
                awaitingSave == null && !isMax, mx, my, tip, "一键提升至该宝石支持的最高纯度");

        action(gg, headerButtons, "apoth:revert_all", revertX, r2y, 18, 17, "", VaeIcon.RESET,
                VaeDrawHelper.ButtonTone.STONE, modified && awaitingSave == null ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_DISABLED,
                modified && awaitingSave == null, mx, my, tip, "还原宝石改动");
    }

    private void renderApothSocketBar(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (apothDraft == null) return;
        int barH = 26;
        gg.fill(x, y, x + w, y + barH - 1, VaeTheme.BG_ROW_ALT);
        VaeDrawHelper.drawRowSeparator(gg, x, y + barH - 1, w);
        if (y + 20 > clippedY) return;

        int cy = y + 4;
        int cx = x + 7;
        VaeIcon.GEM.drawCentered(gg, cx + 5f, cy + 8.5f, 10f, VaeTheme.ACCENT_COPPER);
        cx += 14;
        String lbl = "宝石插槽";
        VaeDrawHelper.drawText(gg, lbl, cx, VaeDrawHelper.centeredTextY(cy, 17), VaeTheme.TEXT_SECONDARY);
        cx += VaeDrawHelper.textWidth(lbl) + 6;

        int minAllowed = ApotheosisRuleData.MIN_SOCKETS;
        boolean canDec = awaitingSave == null && apothDraft.sockets > minAllowed;
        boolean canInc = awaitingSave == null && apothDraft.sockets < ApotheosisRuleData.MAX_SOCKETS;
        action(gg, headerButtons, "apoth:sock_minus", cx, cy, 16, 17, "", VaeIcon.MINUS,
                VaeDrawHelper.ButtonTone.STONE, canDec ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                canDec, mx, my, tip,
                "减少 1 个宝石插槽");
        cx += 18;

        int valCol = apothDraft.sockets != apothDraft.origSockets ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_PRIMARY;
        VaeDrawHelper.drawInputCell(gg, cx, cy, 24, 17, String.valueOf(apothDraft.sockets), valCol, false);
        if (VaeDrawHelper.hit(mx, my, cx, cy, 24, 17) && tip.isEmpty()) {
            int eventDelta = apothDraft.effectiveSockets - apothDraft.sockets;
            String extra = eventDelta != 0
                    ? ("（另有 " + (eventDelta > 0 ? "+" : "") + eventDelta + " 孔来自其他效果）") : "";
            tip.add("基础神化宝石插槽数：" + apothDraft.sockets + " 孔（范围 0~12）" + extra);
            tip.add(instanceMode ? "单件模式：仅修改此件装备的孔数" : "同类全局：作用于世界内所有同类装备");
        }
        cx += 26;

        action(gg, headerButtons, "apoth:sock_plus", cx, cy, 16, 17, "", VaeIcon.ADD,
                VaeDrawHelper.ButtonTone.STONE, canInc ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                canInc, mx, my, tip, "增加 1 个宝石插槽（上限 12）");
        cx += 22;

        int revertX = x + w - 22;
        boolean sockChanged = apothDraft.socketsModified || apothDraft.sockets != apothDraft.origSockets;
        action(gg, headerButtons, "apoth:sock_revert", revertX, cy, 18, 17, "", VaeIcon.RESET,
                VaeDrawHelper.ButtonTone.STONE, sockChanged && awaitingSave == null ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_DISABLED,
                sockChanged && awaitingSave == null, mx, my, tip, "还原插槽数改动");

        // Quick preset buttons 0..4 when space permits, otherwise diamond pips
        int rightSpace = revertX - cx - 6;
        if (rightSpace >= 82) {
            int qW = 15;
            for (int q = 0; q <= 4; q++) {
                boolean enabled = awaitingSave == null && q >= minAllowed;
                boolean sel = apothDraft.sockets == q;
                action(gg, headerButtons, "apoth:sock_set:" + q, cx, cy, qW, 17, String.valueOf(q), null,
                        sel ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                        !enabled ? VaeTheme.TEXT_DISABLED : (sel ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_SECONDARY),
                        enabled, mx, my, tip, "快速设为 " + q + " 个宝石插槽");
                cx += qW + 2;
            }
            if (revertX - cx >= 28) {
                int maxPips = Math.min(4, (revertX - cx - 4) / 9);
                VaeDrawHelper.drawGemSocketPips(gg, cx + 4, cy + 5,
                        instanceMode ? apothDraft.profile.gems.size() : 0, apothDraft.effectiveSockets, maxPips, VaeTheme.ACCENT_COPPER);
            }
        } else if (rightSpace >= 16) {
            int maxPips = Math.min(4, rightSpace / 9);
            VaeDrawHelper.drawGemSocketPips(gg, cx, cy + 5,
                    instanceMode ? apothDraft.profile.gems.size() : 0, apothDraft.effectiveSockets, maxPips, VaeTheme.ACCENT_COPPER);
        }
    }

    private void renderApothRarityBar(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (apothDraft == null) return;
        int barH = 26;
        gg.fill(x, y, x + w, y + barH - 1, VaeTheme.BG_ROW);
        VaeDrawHelper.drawRowSeparator(gg, x, y + barH - 1, w);
        if (y + 20 > clippedY) return;

        int cy = y + 4;
        int cx = x + 7;
        VaeIcon.CROWN.drawCentered(gg, cx + 5f, cy + 8.5f, 10f,
                apothDraft.profile.rarityId.isEmpty() ? VaeTheme.TEXT_MUTED : ApotheosisBridge.getRarityColor(apothDraft.profile.rarityId));
        cx += 14;
        String lbl = "装备稀有度";
        VaeDrawHelper.drawText(gg, lbl, cx, VaeDrawHelper.centeredTextY(cy, 17), VaeTheme.TEXT_SECONDARY);
        cx += VaeDrawHelper.textWidth(lbl) + 6;

        List<RarityInfo> allRarities = ApotheosisBridge.getAllRarities();
        int curIdx = findRarityIndex(allRarities, apothDraft.profile.rarityId);
        boolean canPrev = awaitingSave == null && !allRarities.isEmpty() && curIdx > 0;
        boolean canNext = awaitingSave == null && !allRarities.isEmpty() && (curIdx < 0 || curIdx < allRarities.size() - 1);

        action(gg, headerButtons, "apoth:rarity_prev", cx, cy, 16, 17, "", VaeIcon.CHEVRON_LEFT,
                VaeDrawHelper.ButtonTone.STONE, canPrev ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                canPrev, mx, my, tip, "降一阶稀有度");
        cx += 18;

        int clearBtnX = x + w - 22;
        boolean hasRarity = !apothDraft.profile.rarityId.isEmpty();
        int nextBtnW = 16;
        int dropW = Math.max(54, Math.min(118, clearBtnX - cx - nextBtnW - 10));

        String rLabel = ApotheosisBridge.getRarityDisplayName(apothDraft.profile.rarityId);
        int rCol = hasRarity ? ApotheosisBridge.getRarityColor(apothDraft.profile.rarityId) : VaeTheme.TEXT_MUTED;
        apothRarityBtnRect = new ButtonRect("apoth:rarity_dropdown", cx, cy, dropW, 17);
        if (awaitingSave == null) headerButtons.add(apothRarityBtnRect);
        boolean dropHov = apothRarityBtnRect.hit(mx, my);
        VaeDrawHelper.drawDropdownButton(gg, cx, cy, dropW, 17, null, rLabel,
                hasRarity ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                rCol, dropHov && awaitingSave == null, awaitingSave == null);
        if (dropHov) {
            tip.add("装备稀有度决定名称颜色与全部词条的数值上限区间");
            tip.add("点击下拉选择任意稀有度（包括整合包自定义稀有度）");
        }
        cx += dropW + 2;

        action(gg, headerButtons, "apoth:rarity_next", cx, cy, nextBtnW, 17, "", VaeIcon.CHEVRON_RIGHT,
                VaeDrawHelper.ButtonTone.STONE, canNext ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                canNext, mx, my, tip, "升一阶稀有度");

        action(gg, headerButtons, "apoth:rarity_clear", clearBtnX, cy, 18, 17, "", VaeIcon.CLOSE,
                VaeDrawHelper.ButtonTone.STONE, hasRarity && awaitingSave == null ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_DISABLED,
                hasRarity && awaitingSave == null, mx, my, tip, "清除神化稀有度标签");
    }

    private void renderApothAffixSubheader(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (apothDraft == null) return;
        int h = 21;
        gg.fill(x, y, x + w, y + h, VaeTheme.BG_HEADER);
        VaeDrawHelper.drawRowSeparator(gg, x, y + h, w);
        if (y + 16 > clippedY) return;

        int cnt = apothDraft.profile.affixes.size();
        VaeDrawHelper.drawText(gg, "神化词条 (" + cnt + ")", x + 8, VaeDrawHelper.centeredTextY(y, h), VaeTheme.TEXT_SECONDARY);

        int addW = 48;
        int addX = x + w - addW - 4;
        action(gg, headerButtons, "apoth:add_affix", addX, y + 2, addW, 17, "词条", VaeIcon.ADD,
                VaeDrawHelper.ButtonTone.STONE, awaitingSave == null ? VaeTheme.ACCENT_COPPER : VaeTheme.TEXT_DISABLED,
                awaitingSave == null, mx, my, tip, "从神化词条库添加新词条");

        boolean anyBelowMax = apothDraft.profile.affixes.stream()
                .anyMatch(e -> ApotheosisRuleData.levelToPercent(e.level) < 100);
        if (cnt > 0) {
            int maxW = 52;
            int maxX = addX - maxW - 4;
            action(gg, headerButtons, "apoth:max_all_rolls", maxX, y + 2, maxW, 17, "满Roll", VaeIcon.CROWN,
                    anyBelowMax ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.STONE,
                    anyBelowMax && awaitingSave == null ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_DISABLED,
                    anyBelowMax && awaitingSave == null, mx, my, tip, "一键将全部已有词条品质拉满至 100%");
        }
    }

    private void renderApothAffixEmpty(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        int h = 26;
        int hitH = Math.min(h, Math.max(0, clippedY - y));
        boolean enabled = awaitingSave == null && hitH > 4;
        ButtonRect btn = new ButtonRect("apoth:add_affix", x + 6, y + 3, w - 12, Math.max(0, hitH - 5));
        boolean hov = enabled && btn.hit(mx, my);
        if (enabled) headerButtons.add(btn);
        gg.fill(x, y, x + w, y + h - 1, VaeTheme.BG_ROW);
        VaeDrawHelper.drawRowSeparator(gg, x, y + h - 1, w);
        VaeDrawHelper.drawIconLabelButton(gg, x + 6, y + 3, w - 12, 19, VaeIcon.ADD, "添加神化词条",
                VaeDrawHelper.ButtonTone.STONE, hov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_SECONDARY, hov, enabled);
        if (hov && tip.isEmpty()) tip.add("从神化词条库选择属性/能力/药水词条（添加时若需要更高稀有度将自动升级）");
    }

    private void renderApothAffixRow(GuiGraphics gg, AffixEntry entry, int index, int x, int y, int w, int clippedY,
                                     int mx, int my, List<String> tip) {
        if (apothDraft == null) return;
        int cardH = 44;
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, cardH - 1);
        int pct = ApotheosisRuleData.levelToPercent(entry.level);
        Map<String, Float> origMap = ApotheosisRuleData.toAffixMap(apothDraft.origProfile.affixes);
        Float origLv = origMap.get(entry.affixId.toLowerCase(Locale.ROOT));
        boolean isAdded = origLv == null;
        int origPct = origLv != null ? ApotheosisRuleData.levelToPercent(origLv) : pct;
        boolean isChanged = !isAdded && origPct != pct;
        boolean activeAtRarity = ApotheosisBridge.isAffixActiveAtRarity(selectedStack, apothDraft.profile.rarityId, entry.affixId);

        int rowBg = hovered ? VaeTheme.BG_ROW_HOVER : (index % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
        gg.fill(x, y, x + w, y + cardH - 1, rowBg);
        if (isAdded) {
            gg.fill(x, y, x + 2, y + cardH - 1, VaeTheme.ACCENT_GREEN);
        } else if (isChanged) {
            gg.fill(x, y, x + 2, y + cardH - 1, VaeTheme.ACCENT_GOLD);
        } else if (!activeAtRarity) {
            gg.fill(x, y, x + 2, y + cardH - 1, VaeTheme.ACCENT_RED);
        }
        VaeDrawHelper.drawRowSeparator(gg, x, y + cardH - 1, w);

        // Top half: live localized effect description + type badge + right diff text
        String effectText = ApotheosisBridge.getAffixEffectDescription(selectedStack, apothDraft.profile.rarityId, entry.affixId, entry.level);
        String affixName = ApotheosisBridge.getAffixDisplayName(entry.affixId);
        String typeLabel = ApotheosisBridge.affixTypeLabel(ApotheosisBridge.getAffixType(entry.affixId));
        String rightText = isAdded ? ("新增 " + pct + "%")
                : isChanged ? (origPct + "% → " + pct + "%")
                : (pct + "%");
        int rightCol = isAdded ? VaeTheme.ACCENT_GREEN
                : isChanged ? (pct > origPct ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_RED)
                : (pct >= 100 ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_MUTED);
        int rightW = VaeDrawHelper.textWidth(rightText);
        VaeDrawHelper.drawText(gg, rightText, x + w - rightW - 7, y + 5, rightCol);

        int textX = x + 8;
        int textRight = x + w - rightW - 14;
        if (!activeAtRarity) {
            VaeIcon.WARNING.drawCentered(gg, textX + 4.5f, y + 9.5f, 9f, VaeTheme.ACCENT_GOLD);
            textX += 13;
        }
        String displayLine = effectText.isBlank() ? affixName : effectText;
        String trimmedEffect = VaeDrawHelper.trim(displayLine, Math.max(40, textRight - textX - 28));
        VaeDrawHelper.drawText(gg, trimmedEffect, textX, y + 5, activeAtRarity ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
        int tagX = textX + VaeDrawHelper.textWidth(trimmedEffect) + 5;
        if (tagX + 24 <= textRight) {
            VaeDrawHelper.drawInlineTag(gg, tagX, y + 4, typeLabel, VaeTheme.ACCENT_COPPER);
        }

        // Bottom half: 0~100% Roll calibration slider + − [85%] + [替换] [删除]
        int cy = y + 21;
        int delX = x + w - 22;
        int replaceW = 18;
        int replaceX = delX - replaceW - 3;
        int plusX = replaceX - STEPPER_W - 4;
        int valW = 42;
        int valX = plusX - valW - 2;
        int minusX = valX - STEPPER_W - 2;
        int slX = x + 8;
        int slW = minusX - slX - 8;

        boolean controlsVisible = cy + ROW_CONTROL_H <= clippedY + 2;
        if (controlsVisible) {
            boolean delHov = VaeDrawHelper.hit(mx, my, delX, cy, 18, ROW_CONTROL_H);
            iconRowButton(gg, delX, cy, 18, VaeIcon.TRASH,
                    delHov ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                    delHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_MUTED, mx, my, tip, "移除此神化词条");
            iconRowButton(gg, replaceX, cy, replaceW, VaeIcon.SWAP, VaeDrawHelper.ButtonTone.STONE,
                    VaeTheme.BRASS_TEXT, mx, my, tip, "替换为其他神化词条");

            if (slW >= 24) {
                double ratio = pct / 100.0;
                double anchor = !isAdded ? (origPct / 100.0) : -1.0;
                int fillCol = pct >= 100 ? VaeTheme.ACCENT_GOLD : VaeTheme.BRASS_FILL;
                VaeDrawHelper.drawCalibrationSlider(gg, slX, cy, slW, ROW_CONTROL_H, ratio, anchor, !isAdded, fillCol, false);
            }

            rowButton(gg, minusX, cy, STEPPER_W, "−", VaeTheme.TEXT_SECONDARY, mx, my);
            if (!(inlineKind == InlineTargetKind.APOTH_AFFIX && inlineRowIndex == index)) {
                boolean valHov = VaeDrawHelper.hit(mx, my, valX, cy, valW, ROW_CONTROL_H);
                int pctCol = pct >= 100 ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_PRIMARY;
                VaeDrawHelper.drawInputCell(gg, valX, cy, valW, ROW_CONTROL_H, pct + "%", pctCol, valHov);
                if (valHov) {
                    tip.add("词条品质 Roll：" + pct + "%（左键输入 0~100 · 右键一键拉满 100%）");
                    tip.add("拖动滑块直接调整 · 按住 Shift 点击 +/− ±10%");
                }
            }
            rowButton(gg, plusX, cy, STEPPER_W, "+", VaeTheme.TEXT_SECONDARY, mx, my);

            activeApothAffixZones.add(new ApothAffixHitZone(index, x, y, w, Math.min(cardH, Math.max(0, clippedY - y)),
                    slX, slW, minusX, valX, valW, plusX, replaceX, replaceW, delX, 18));
        }

        if (VaeDrawHelper.hit(mx, my, x, y, w, 20) && tip.isEmpty()) {
            tip.add(displayLine);
            tip.add("词条: " + affixName + " · " + typeLabel + (advancedMode ? " (" + entry.affixId + ")" : ""));
            if (!activeAtRarity) {
                String req = ApotheosisBridge.findMinSupportedRarityForAffix(selectedStack, entry.affixId);
                tip.add(req != null
                        ? "⚠ 当前稀有度下此词条不生效，需要「" + ApotheosisBridge.getRarityDisplayName(req) + "」或更高稀有度"
                        : "⚠ 此词条在当前装备/稀有度下可能不生效");
            }
            tip.add("当前品质 Roll: " + pct + "%（右键百分比框可一键拉满 100%）");
        }
    }

    private void renderApothGemSubheader(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (apothDraft == null) return;
        int h = 21;
        gg.fill(x, y, x + w, y + h, VaeTheme.BG_HEADER);
        VaeDrawHelper.drawRowSeparator(gg, x, y + h, w);
        if (y + 16 > clippedY) return;

        int filled = apothDraft.profile.gems.size();
        VaeDrawHelper.drawText(gg, "镶嵌宝石 (" + filled + "/" + apothDraft.effectiveSockets + ")",
                x + 8, VaeDrawHelper.centeredTextY(y, h), VaeTheme.TEXT_SECONDARY);

        int addW = 64;
        int addX = x + w - addW - 4;
        boolean canAdd = awaitingSave == null && filled < ApotheosisRuleData.MAX_SOCKETS;
        action(gg, headerButtons, "apoth:add_gem", addX, y + 2, addW, 17, "镶嵌宝石", VaeIcon.ADD,
                VaeDrawHelper.ButtonTone.STONE, canAdd ? VaeTheme.ACCENT_COPPER : VaeTheme.TEXT_DISABLED,
                canAdd, mx, my, tip,
                filled >= apothDraft.effectiveSockets
                        ? "选择神化宝石镶嵌（空孔不足时自动扩充 1 个插槽）"
                        : "从神化宝石库选择宝石镶嵌至空插槽");
    }

    private void renderApothGemEmpty(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        int h = 26;
        int hitH = Math.min(h, Math.max(0, clippedY - y));
        boolean enabled = awaitingSave == null && hitH > 4;
        ButtonRect btn = new ButtonRect("apoth:add_gem", x + 6, y + 3, w - 12, Math.max(0, hitH - 5));
        boolean hov = enabled && btn.hit(mx, my);
        if (enabled) headerButtons.add(btn);
        gg.fill(x, y, x + w, y + h - 1, VaeTheme.BG_ROW);
        VaeDrawHelper.drawRowSeparator(gg, x, y + h - 1, w);
        VaeDrawHelper.drawIconLabelButton(gg, x + 6, y + 3, w - 12, 19, VaeIcon.GEM, "镶嵌神化宝石",
                VaeDrawHelper.ButtonTone.STONE, hov ? VaeTheme.ACCENT_COPPER : VaeTheme.TEXT_SECONDARY, hov, enabled);
        if (hov && tip.isEmpty()) tip.add("从神化宝石库选择适合此装备的宝石镶嵌（空孔不足时自动扩孔）");
    }

    private void renderApothGemRow(GuiGraphics gg, GemSlotEntry entry, int index, int x, int y, int w, int clippedY,
                                   int mx, int my, List<String> tip) {
        if (apothDraft == null) return;
        int cardH = 38;
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, cardH - 1);
        ItemStack gemStack = ApotheosisBridge.materializeGemStack(entry);
        String gemName = ApotheosisBridge.getGemDisplayName(entry.gemId, entry.rarityId);
        int gemCol = ApotheosisBridge.getRarityColor(entry.rarityId);
        String bonus = ApotheosisBridge.getGemBonusDescription(selectedStack, gemStack);

        List<RarityInfo> allowed = ApotheosisBridge.getSupportedRaritiesForGem(entry.gemId);
        int rIdx = findRarityIndex(allowed, entry.rarityId);
        boolean canPrev = rIdx > 0;
        boolean canNext = rIdx >= 0 && rIdx < allowed.size() - 1;

        int rowBg = hovered ? VaeTheme.BG_ROW_HOVER : (index % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
        gg.fill(x, y, x + w, y + cardH - 1, rowBg);
        VaeDrawHelper.drawRowSeparator(gg, x, y + cardH - 1, w);

        if (!gemStack.isEmpty()) {
            gg.renderItem(gemStack, x + 6, y + 10);
        } else {
            VaeIcon.GEM.drawCentered(gg, x + 14f, y + 18.5f, 11f, gemCol);
        }
        int textX = x + 26;

        int cy = y + 10;
        int delX = x + w - 22;
        int replaceW = 18;
        int replaceX = delX - replaceW - 3;
        int nextX = replaceX - STEPPER_W - 4;
        int purW = 42;
        int purX = nextX - purW - 2;
        int prevX = purX - STEPPER_W - 2;

        boolean controlsVisible = cy + ROW_CONTROL_H <= clippedY + 2;
        if (controlsVisible) {
            boolean delHov = VaeDrawHelper.hit(mx, my, delX, cy, 18, ROW_CONTROL_H);
            iconRowButton(gg, delX, cy, 18, VaeIcon.TRASH,
                    delHov ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                    delHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_MUTED, mx, my, tip, "取下/移除此宝石");
            iconRowButton(gg, replaceX, cy, replaceW, VaeIcon.SWAP, VaeDrawHelper.ButtonTone.STONE,
                    VaeTheme.BRASS_TEXT, mx, my, tip, "替换为其他宝石");

            boolean prevHov = canPrev && VaeDrawHelper.hit(mx, my, prevX, cy, STEPPER_W, ROW_CONTROL_H);
            VaeDrawHelper.drawIconButton(gg, prevX, cy, STEPPER_W, ROW_CONTROL_H, VaeIcon.CHEVRON_LEFT, 8,
                    VaeDrawHelper.ButtonTone.STONE, canPrev ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_DISABLED, prevHov, canPrev);

            String purLbl = ApotheosisBridge.getRarityDisplayName(entry.rarityId);
            boolean purHov = VaeDrawHelper.hit(mx, my, purX, cy, purW, ROW_CONTROL_H);
            VaeDrawHelper.drawInputCell(gg, purX, cy, purW, ROW_CONTROL_H, VaeDrawHelper.trim(purLbl, purW - 6), gemCol, purHov);
            if (purHov) {
                tip.add("宝石纯度：" + purLbl + "（左键升阶 · 右键一键最高纯度）");
            }

            boolean nextHov = canNext && VaeDrawHelper.hit(mx, my, nextX, cy, STEPPER_W, ROW_CONTROL_H);
            VaeDrawHelper.drawIconButton(gg, nextX, cy, STEPPER_W, ROW_CONTROL_H, VaeIcon.CHEVRON_RIGHT, 8,
                    VaeDrawHelper.ButtonTone.STONE, canNext ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_DISABLED, nextHov, canNext);

            activeApothGemZones.add(new ApothGemHitZone(index, x, y, w, Math.min(cardH, Math.max(0, clippedY - y)),
                    prevX, purX, purW, nextX, replaceX, replaceW, delX, 18));
        }

        int textMaxW = Math.max(30, prevX - textX - 6);
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(gemName, textMaxW), textX, y + 5, gemCol);
        String sub = !bonus.isEmpty() ? bonus : (entry.gemId.isEmpty() ? "神化宝石" : entry.gemId);
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(sub, textMaxW), textX, y + 20,
                !bonus.isEmpty() ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_MUTED);

        if (hovered && tip.isEmpty()) {
            tip.add(gemName + (advancedMode && !entry.gemId.isEmpty() ? " (" + entry.gemId + ")" : ""));
            if (!bonus.isEmpty()) tip.add("效果: " + bonus);
            tip.add("右键纯度框一键升至最高纯度");
        }
    }

    private static int findRarityIndex(List<RarityInfo> list, @Nullable String rarityId) {
        if (rarityId == null || rarityId.isBlank() || list.isEmpty()) return -1;
        String norm = ApotheosisBridge.normalizeRarityId(rarityId);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equalsIgnoreCase(norm)) return i;
        }
        return -1;
    }

    // ==================== Workspace 1: Right Unified Live Inspector ====================

    private void renderInspector(GuiGraphics gg, int mx, int my, List<String> tip) {
        analysis.ensureTabForMode(advancedMode);
        int x = rightX;
        int w = rightW;

        int collapseW = 16;
        int headerRight = x + w - collapseW - 3;
        VaeIcon.EYE.drawCentered(gg, x + 5.5f, bodyY + 10f, 10f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "实感检视", x + 14, bodyY + 5, VaeTheme.TEXT_PRIMARY);

        // Only show [实感 | 数据] segmented switch when Advanced Mode is active!
        if (advancedMode) {
            int segW = Math.min(76, Math.max(54, headerRight - (x + 62)));
            if (segW >= 54) {
                int segX = headerRight - segW;
                VaeDrawHelper.drawSegmentedWell(gg, segX, bodyY + 1, segW, 18);
                int half = (segW - 4) / 2;
                ButtonRect t0 = new ButtonRect("analysis:0", segX + 2, bodyY + 3, half, 14);
                analysisButtons.add(t0);
                VaeDrawHelper.drawSegmentItem(gg, t0.x(), t0.y(), t0.w(), t0.h(), null, "实感",
                        analysis.tab() == 0, VaeDrawHelper.ButtonTone.SELECTED, t0.hit(mx, my), true);
                ButtonRect t1 = new ButtonRect("analysis:1", segX + 2 + half, bodyY + 3, segW - 4 - half, 14);
                analysisButtons.add(t1);
                VaeDrawHelper.drawSegmentItem(gg, t1.x(), t1.y(), t1.w(), t1.h(), null, "数据",
                        analysis.tab() == 1, VaeDrawHelper.ButtonTone.SELECTED, t1.hit(mx, my), true);
            }
        }

        action(gg, analysisButtons, "toggle_inspector", x + w - collapseW, bodyY + 1, collapseW, 18, "", VaeIcon.CHEVRON_RIGHT,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_MUTED, true, mx, my, tip, "收起右侧检视面板");

        int y = bodyY + 23;
        int h = bodyY + bodyH - y - 2;
        analysis.render(this, gg, x, y, w, h, mx, my, selectedStack, activeSlot, selectedItemId, instanceMode,
                this::collectCandidateAttrEntries, this::collectCandidateNbtRules, collectNbtPreviewEntries(),
                origEnchants, instanceMode && enchantDraft != null ? enchantDraft.entries : null,
                origSpellState, spellDraft != null ? spellDraft.toState() : null,
                buildApothPreview(), draftChanges > 0, tip);
    }

    @Nullable
    private WorkbenchAnalysis.ApotheosisPreview buildApothPreview() {
        if (apothDraft == null) return null;
        return new WorkbenchAnalysis.ApotheosisPreview(
                true,
                apothDraft.gemItem,
                apothDraft.origSockets,
                apothDraft.sockets,
                apothDraft.origEffectiveSockets,
                apothDraft.effectiveSockets,
                apothDraft.socketsModified || apothDraft.sockets != apothDraft.origSockets,
                apothDraft.origProfile,
                instanceMode ? apothDraft.profile : null
        );
    }

    // ==================== Workspace 1: Bottom Action Bar ====================

    private void renderBottomBar(GuiGraphics gg, int mx, int my, List<String> tip) {
        int y = winY + winH - BOTTOM_BAR_H;
        VaeDrawHelper.drawGrooveH(gg, winX + 2, y, winW - 4);
        gg.fill(winX + 2, y + 2, winX + winW - 2, winY + winH - 2, VaeTheme.BG_HEADER);

        int by = y + 7;
        int x = winX + GAP;

        // Left: Persistent item-level actions (clearly separated from draft actions on the right!)
        boolean hasSavedOrInst = instanceMode
                ? InstanceNbtEditor.hasInstanceSnapshot(selectedStack)
                : RuleEngine.getInstance().getRuleSet().itemRules.containsKey(selectedItemId);
        boolean canReset = awaitingSave == null && hasSavedOrInst;
        int resetW = 66;
        ButtonRect resetBtn = new ButtonRect("reset", x, by, resetW, 20);
        boolean resetHov = resetBtn.hit(mx, my);
        action(gg, bottomButtons, "reset", x, by, resetW, 20, "恢复原版", VaeIcon.RESET,
                (canReset && resetHov) ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                !canReset ? VaeTheme.TEXT_DISABLED : (resetHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_SECONDARY),
                canReset, mx, my, tip,
                instanceMode ? "清除此件物品的所有单件修改并恢复原貌" : "清除该物品的单品全局规则并恢复原版默认数值");

        int tplX = x + resetW + 5;
        int tplW = winW >= 540 ? 66 : 22;
        action(gg, bottomButtons, "preset", tplX, by, tplW, 20, winW >= 540 ? "存为模板" : "", VaeIcon.BOOKMARK,
                VaeDrawHelper.ButtonTone.STONE, hasPresetEntries ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_DISABLED,
                awaitingSave == null && hasPresetEntries, mx, my, tip, "把当前属性配置另存为可复用模板");

        // Right: Draft Staging & Save CTA
        boolean pending = awaitingSave != null;
        String saveLbl = pending ? "保存中…" : (draftChanges > 0 ? "保存并生效(" + draftChanges + ")" : "已生效");
        int saveW = Math.max(76, VaeDrawHelper.textWidth(saveLbl) + 26);
        int saveX = winX + winW - saveW - GAP;
        boolean canSave = draftChanges > 0 && !pending;
        action(gg, bottomButtons, "save", saveX, by, saveW, 20, saveLbl,
                canSave ? VaeIcon.SAVE : VaeIcon.CHECK,
                canSave ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                canSave ? VaeTheme.TEXT_DARK : (pending ? VaeTheme.ACCENT_GOLD : VaeTheme.ACCENT_GREEN),
                canSave, mx, my, tip, canSave ? "保存修改并立即生效（Ctrl+S）" : "所有改动已保存并生效");

        int rightCursor = saveX - 6;
        if (draftChanges > 0 && !pending) {
            int discW = 64;
            int discX = rightCursor - discW;
            action(gg, bottomButtons, "discard", discX, by, discW, 20, "撤销改动", VaeIcon.CLOSE,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, true, mx, my, tip, "仅放弃本次未保存草稿，保留已保存规则");
            rightCursor = discX - 8;

            String dirtyTxt = draftChanges + " 项未保存";
            int dw = VaeDrawHelper.textWidth(dirtyTxt) + 10;
            if (rightCursor - dw > tplX + tplW + 6) {
                VaeDrawHelper.drawStatusDot(gg, rightCursor - dw, y + 15, 4, VaeTheme.ACCENT_GOLD, true);
                VaeDrawHelper.drawText(gg, dirtyTxt, rightCursor - dw + 8, VaeDrawHelper.centeredTextY(by, 20), VaeTheme.ACCENT_GOLD);
            }
        }
    }

    // ==================== Popovers & 3-Way Confirmation ====================

    private void renderSettingsMenu(GuiGraphics gg, int mx, int my, List<String> tip) {
        record SettingItem(String id, String label, VaeIcon icon, @Nullable Boolean toggleState) {}
        List<SettingItem> items = List.of(
                new SettingItem("advanced", "专业视图（ID/SNBT）", VaeIcon.DATA, advancedMode),
                new SettingItem("scale", "界面缩放 · " + getScaleModeLabel(), VaeIcon.EYE, null)
        );
        int w = 152;
        int x = winX + winW - w - 10;
        int y = winY + TOP_BAR_H + 2;
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 260);
        VaeDrawHelper.drawFloatingFrame(gg, x, y, w, 8 + items.size() * 20);
        for (int i = 0; i < items.size(); i++) {
            SettingItem item = items.get(i);
            int iy = y + 4 + i * 20;
            ButtonRect btn = new ButtonRect(item.id(), x + 4, iy, w - 8, 18);
            popupButtons.add(btn);
            boolean hov = btn.hit(mx, my);
            if (hov) {
                gg.fill(btn.x(), btn.y(), btn.x() + btn.w(), btn.y() + btn.h(), VaeTheme.BG_ROW_HOVER);
            }
            item.icon().drawCentered(gg, btn.x() + 10f, iy + 9f, 10f, hov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_SECONDARY);
            int rightReserve = item.toggleState() != null ? 26 : 6;
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(item.label(), btn.w() - 20 - rightReserve),
                    btn.x() + 19, VaeDrawHelper.centeredTextY(iy, 18), VaeTheme.TEXT_PRIMARY);
            if (item.toggleState() != null) {
                VaeDrawHelper.drawToggleSwitch(gg, btn.x() + btn.w() - 25, iy + 3, 20, 12,
                        item.toggleState(), VaeTheme.BRASS_FILL, hov);
            }
        }
        gg.pose().popPose();
    }

    private void renderScalePopover(GuiGraphics gg, int mx, int my, List<String> tip) {
        if (scaleBtnRect == null) return;
        int w = 128;
        int h = 8 + SCALE_OPTIONS.length * 20;
        int x = Mth.clamp(scaleBtnRect.x() + scaleBtnRect.w() - w, winX + 6, winX + winW - w - 6);
        int y = Math.min(scaleBtnRect.y() + scaleBtnRect.h() + 2, winY + winH - h - 6);
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 260);
        VaeDrawHelper.drawFloatingFrame(gg, x, y, w, h);
        for (int i = 0; i < SCALE_OPTIONS.length; i++) {
            String[] opt = SCALE_OPTIONS[i];
            int iy = y + 4 + i * 20;
            ButtonRect btn = new ButtonRect("mult:" + opt[0], x + 4, iy, w - 8, 18);
            popupButtons.add(btn);
            boolean hov = btn.hit(mx, my);
            if (hov) gg.fill(btn.x(), btn.y(), btn.x() + btn.w(), btn.y() + btn.h(), VaeTheme.BG_ROW_HOVER);
            VaeDrawHelper.drawText(gg, opt[1], btn.x() + 6, VaeDrawHelper.centeredTextY(iy, 18), VaeTheme.ACCENT_COPPER);
            VaeDrawHelper.drawText(gg, opt[2], btn.x() + 44, VaeDrawHelper.centeredTextY(iy, 18), VaeTheme.TEXT_SECONDARY);
        }
        gg.pose().popPose();
    }

    private void renderPresetsPopover(GuiGraphics gg, int mx, int my, List<String> tip) {
        List<RulePreset> presets = getAllPresets();
        int w = Math.min(238, Math.max(176, centerW));
        int anchorX = presetBtnRect != null ? presetBtnRect.x() + presetBtnRect.w() - w : centerX;
        int x = Mth.clamp(anchorX, winX + 6, winX + winW - w - 6);
        int y = Math.min(editorListTop - 2, winY + winH - 122);
        int visible = Math.min(presets.size(), Math.max(1, (winY + winH - y - 38) / 26));
        int h = visible * 26 + 10;
        presetScroll = Mth.clamp(presetScroll, 0, Math.max(0, presets.size() - visible));
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 260);
        VaeDrawHelper.drawFloatingFrame(gg, x, y, w, h);
        boolean hasBar = presets.size() > visible;
        for (int i = 0; i < visible; i++) {
            int index = i + presetScroll;
            RulePreset preset = presets.get(index);
            int itemY = y + 5 + i * 26;
            int itemW = w - (hasBar ? VaeScrollbar.BAR_WIDTH + 12 : 10);
            ButtonRect btn = new ButtonRect("preset:" + index, x + 5, itemY, itemW, 24);
            popupButtons.add(btn);
            boolean hov = btn.hit(mx, my);
            gg.fill(btn.x(), btn.y(), btn.x() + btn.w(), btn.y() + btn.h(),
                    hov ? VaeTheme.BG_ROW_HOVER : (i % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT));
            VaeDrawHelper.drawRowSeparator(gg, btn.x(), btn.y() + btn.h(), btn.w());
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(preset.name, itemW - 10), btn.x() + 5, itemY + 3, VaeTheme.TEXT_PRIMARY);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(preset.description, itemW - 10), btn.x() + 5, itemY + 13, VaeTheme.TEXT_MUTED);
            if (hov && preset.description != null && !preset.description.isBlank()) tip.add(preset.description);
        }
        presetScrollbar.draw(gg, x + w - VaeScrollbar.BAR_WIDTH - 3, y + 5, h - 10,
                presetScroll, visible, presets.size(), mx, my);
        gg.pose().popPose();
    }

    private void renderConfirmation(GuiGraphics gg, int mx, int my, List<String> tip) {
        int w = Math.min(340, winW - 24);
        int x = (vWidth - w) / 2;
        List<String> lines = VaeDrawHelper.wrap(confirmation.message(), w - 24);
        int h = 84 + 12 * Math.max(0, lines.size() - 1);
        int y = (vHeight - h) / 2;
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 300);
        gg.fill(0, 0, vWidth, vHeight, VaeTheme.MODAL_DIM);
        VaeDrawHelper.drawFloatingFrame(gg, x, y, w, h);
        VaeIcon.WARNING.drawCentered(gg, x + 18.5f, y + 17f, 13f, VaeTheme.ACCENT_GOLD);
        VaeDrawHelper.drawHeading(gg, confirmation.title(), x + 31, y + 11, w - 45, VaeTheme.TEXT_PRIMARY);
        VaeDrawHelper.drawGrooveH(gg, x + 8, y + 29, w - 16);
        for (int i = 0; i < lines.size(); i++) {
            VaeDrawHelper.drawText(gg, lines.get(i), x + 12, y + 36 + i * 12, VaeTheme.TEXT_SECONDARY);
        }
        int buttonY = y + h - 28;
        int rx = x + w - 12;
        if (confirmation.saveAndContinue() != null) {
            // 3-way Save & Continue | Discard | Stay dialog
            int saveW = 78;
            rx -= saveW;
            action(gg, popupButtons, "save_continue", rx, buttonY, saveW, 20, "保存并继续", VaeIcon.SAVE,
                    VaeDrawHelper.ButtonTone.BRASS, VaeTheme.TEXT_DARK, true, mx, my, tip, "保存当前修改后再继续切换");
            rx -= 6;
            int discW = 64;
            rx -= discW;
            action(gg, popupButtons, "confirm", rx, buttonY, discW, 20, confirmation.acceptLabel(), null,
                    VaeDrawHelper.ButtonTone.DANGER, VaeTheme.ACCENT_RED, true, mx, my, tip, "不保存草稿直接切换");
            rx -= 6;
            int cancelW = 64;
            rx -= cancelW;
            action(gg, popupButtons, "cancel", rx, buttonY, cancelW, 20, confirmation.cancelLabel(), null,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, true, mx, my, tip, null);
        } else {
            int okW = 68;
            rx -= okW;
            action(gg, popupButtons, "confirm", rx, buttonY, okW, 20, confirmation.acceptLabel(), null,
                    VaeDrawHelper.ButtonTone.DANGER_SOLID, VaeTheme.TEXT_DARK, true, mx, my, tip, null);
            rx -= 6;
            int cancelW = 64;
            rx -= cancelW;
            action(gg, popupButtons, "cancel", rx, buttonY, cancelW, 20, confirmation.cancelLabel(), null,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, true, mx, my, tip, null);
        }
        gg.pose().popPose();
    }

    // ==================== Event Dispatch ====================

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (confirmation != null) {
            ButtonRect hit = hitButton(popupButtons, mx, my);
            if (hit != null && button == 0) {
                Confirmation activeConf = confirmation;
                confirmation = null;
                popupButtons.clear();
                if ("save_continue".equals(hit.id()) && activeConf.saveAndContinue() != null) {
                    activeConf.saveAndContinue().run();
                } else if ("confirm".equals(hit.id())) {
                    activeConf.accepted().run();
                }
            }
            return true;
        }
        if (dropdown.isOpen()) {
            return dropdown.mouseClicked(mx, my, button);
        }
        if (settingsOpen || presetDropdownOpen || scaleMenuOpen) {
            if (presetDropdownOpen && presetScrollbar.mouseClicked(mx, my, button, s -> presetScroll = s)) {
                return true;
            }
            ButtonRect hit = hitButton(popupButtons, mx, my);
            settingsOpen = false;
            presetDropdownOpen = false;
            scaleMenuOpen = false;
            if (hit != null && button == 0) {
                if (hit.id().startsWith("preset:")) {
                    applyPreset(getAllPresets().get(Integer.parseInt(hit.id().substring(7))));
                } else if (hit.id().startsWith("mult:")) {
                    applyWholeItemMultiplier(Double.parseDouble(hit.id().substring(5)));
                } else {
                    handleTopAction(hit.id());
                }
            }
            return true;
        }

        // Top shell bar always handles clicks first (unless an inner dropdown is open)
        if (!batchStudio.isDropdownOpen() && !ruleLedger.isDropdownOpen() && button == 0) {
            ButtonRect topHit = hitButton(topButtons, mx, my);
            if (topHit != null) {
                if (getFocused() == itemSearchBox) setFocused(null);
                handleTopAction(topHit.id());
                return true;
            }
        }

        if (workspace == Workspace.BATCH) {
            return batchStudio.mouseClicked(mx, my, button) || super.mouseClickedScaled(mx, my, button);
        }
        if (workspace == Workspace.LEDGER) {
            return ruleLedger.mouseClicked(mx, my, button) || super.mouseClickedScaled(mx, my, button);
        }

        // Workspace 1 (Editor)
        if (inlineNumberBox != null) {
            if (inlineNumberBox.isMouseOver(mx, my)) return super.mouseClickedScaled(mx, my, button);
            closeInlineBox(true);
        }
        if (showLibrary && libraryScrollbar.mouseClicked(mx, my, button, s -> {
            itemScroll = s;
            libraryButtons.clear();
        })) {
            return true;
        }
        if (showEditor && editorScrollbar.mouseClicked(mx, my, button, s -> {
            closeInlineBox(true);
            editorScroll = s;
            activeRowZones.clear();
            activeEnchantZones.clear();
            activeSpellZones.clear();
            activeApothAffixZones.clear();
            activeApothGemZones.clear();
        })) {
            return true;
        }
        if (showRightPanel && analysis.mouseClicked(mx, my, button)) {
            return true;
        }

        ButtonRect hit = hitButton(libraryButtons, mx, my);
        if (hit != null && (button == 0 || (("mod".equals(hit.id()) || "toggle_cat".equals(hit.id())) && button == 1))) {
            handleLibrary(hit.id(), button);
            return true;
        }
        if (button == 1 && awaitingSave == null && showEditor && my >= editorListTop && my < editorListBottom) {
            for (EnchantRowHitZone ez : activeEnchantZones) {
                if (!VaeDrawHelper.hit(mx, my, ez.x, ez.y, ez.w, ez.h)) continue;
                if (dispatchEnchantRowRightClick(ez, mx, my)) return true;
            }
            for (ApothAffixHitZone az : activeApothAffixZones) {
                if (!VaeDrawHelper.hit(mx, my, az.x, az.y, az.w, az.h)) continue;
                if (dispatchApothAffixRightClick(az, mx, my)) return true;
            }
            for (ApothGemHitZone gz : activeApothGemZones) {
                if (!VaeDrawHelper.hit(mx, my, gz.x, gz.y, gz.w, gz.h)) continue;
                if (dispatchApothGemRightClick(gz, mx, my)) return true;
            }
        }
        if (button != 0) return super.mouseClickedScaled(mx, my, button);

        hit = hitButton(bottomButtons, mx, my);
        if (hit != null) {
            if (getFocused() == itemSearchBox) setFocused(null);
            switch (hit.id()) {
                case "reset" -> confirmReset();
                case "discard" -> discardDraft();
                case "preset" -> saveCurrentAsPreset();
                case "save" -> saveChanges();
            }
            return true;
        }
        hit = hitButton(analysisButtons, mx, my);
        if (hit != null) {
            if (getFocused() == itemSearchBox) setFocused(null);
            if ("toggle_inspector".equals(hit.id())) {
                toggleInspectorPanel();
            } else if (hit.id().startsWith("analysis:")) {
                analysis.selectTab(Integer.parseInt(hit.id().substring("analysis:".length())));
            }
            return true;
        }
        hit = hitButton(headerButtons, mx, my);
        if (hit != null) {
            if (getFocused() == itemSearchBox) setFocused(null);
            handleEditor(hit.id());
            return true;
        }
        if (awaitingSave == null && showEditor && my >= editorListTop && my < editorListBottom) {
            if (getFocused() == itemSearchBox) setFocused(null);
            for (EnchantRowHitZone ez : activeEnchantZones) {
                if (!VaeDrawHelper.hit(mx, my, ez.x, ez.y, ez.w, ez.h)) continue;
                if (dispatchEnchantRowClick(ez, mx, my)) return true;
            }
            for (SpellRowHitZone sz : activeSpellZones) {
                if (!VaeDrawHelper.hit(mx, my, sz.x, sz.y, sz.w, sz.h)) continue;
                if (dispatchSpellRowClick(sz, mx, my)) return true;
            }
            for (ApothAffixHitZone az : activeApothAffixZones) {
                if (!VaeDrawHelper.hit(mx, my, az.x, az.y, az.w, az.h)) continue;
                if (dispatchApothAffixClick(az, mx, my)) return true;
            }
            for (ApothGemHitZone gz : activeApothGemZones) {
                if (!VaeDrawHelper.hit(mx, my, gz.x, gz.y, gz.w, gz.h)) continue;
                if (dispatchApothGemClick(gz, mx, my)) return true;
            }
            for (RowHitZone zone : activeRowZones) {
                if (!VaeDrawHelper.hit(mx, my, zone.x, zone.y, zone.w, zone.h)) continue;
                if (zone.isNbt ? dispatchNbtRowClick(zone, mx, my) : dispatchAttrRowClick(zone, mx, my)) return true;
            }
        }
        return super.mouseClickedScaled(mx, my, button);
    }

    private void handleTopAction(String id) {
        if (id.startsWith("ws:")) {
            Workspace target = Workspace.valueOf(id.substring(3));
            switchWorkspace(target);
            return;
        }
        switch (id) {
            case "close" -> onClose();
            case "settings" -> settingsOpen = !settingsOpen;
            case "scale" -> {
                cycleScaleMode();
                computeUiScale();
                computeLayout();
            }
            case "advanced" -> {
                advancedMode = !advancedMode;
                analysis.ensureTabForMode(advancedMode);
            }
            case "undo" -> requestUndo(false);
            case "redo" -> requestUndo(true);
        }
    }

    private void switchWorkspace(Workspace target) {
        if (workspace == target) return;
        closeInlineBox(true);
        dropdown.close();
        batchStudio.closePopups();
        ruleLedger.closePopups();
        workspace = target;
        if (workspace == Workspace.BATCH) {
            batchStudio.onActivated();
        } else if (workspace == Workspace.LEDGER) {
            ruleLedger.onActivated();
        }
        computeLayout();
    }

    private void toggleLibraryPanel() {
        if (showLibrary) {
            if (narrowView == EditorNarrowView.EDITOR) libraryOpen = false;
            narrowView = EditorNarrowView.EDITOR;
        } else {
            libraryOpen = true;
            narrowView = EditorNarrowView.LIBRARY;
        }
        computeLayout();
    }

    private void toggleInspectorPanel() {
        if (showRightPanel) {
            if (narrowView == EditorNarrowView.EDITOR) inspectorOpen = false;
            narrowView = EditorNarrowView.EDITOR;
        } else {
            inspectorOpen = true;
            narrowView = EditorNarrowView.INSPECTOR;
        }
        computeLayout();
    }

    private void requestUndo(boolean redo) {
        if (awaitingSave != null) return;
        if (workspace == Workspace.EDITOR) {
            if (!redo && !draftUndo.isEmpty()) {
                undoDraft();
                return;
            }
            if (redo && !draftRedo.isEmpty()) {
                redoDraft();
                return;
            }
            if (draftChanges > 0) {
                ClientRuleState.showToast("还有未保存草稿，可先点右下角「撤销改动」");
                return;
            }
        }
        if (redo ? ClientRuleState.canRedo() : ClientRuleState.canUndo()) {
            VaeNetwork.sendToServer(new UndoRedoC2SPacket(redo));
        }
    }

    private void handleLibrary(String id, int button) {
        if ("toggle_library".equals(id)) {
            toggleLibraryPanel();
            return;
        }
        if (id.startsWith("scope:")) {
            sourceScope = BrowserFilterLogic.SourceScope.valueOf(id.substring("scope:".length()));
            itemScroll = 0;
            refreshBrowserEntries();
            return;
        }
        if (id.startsWith("status:")) {
            modifyFilter = BrowserFilterLogic.ModifyFilter.valueOf(id.substring("status:".length()));
            itemScroll = 0;
            refreshBrowserEntries();
            return;
        }
        switch (id) {
            case "clear" -> {
                itemSearchBox.setValue("");
                return;
            }
            case "mod_clear" -> activeModFilter = "";
            case "toggle_cat" -> {
                if (button == 1) {
                    activeCategory = ItemClassifier.CAT_ALL;
                } else {
                    categoryFiltersExpanded = !categoryFiltersExpanded;
                    return;
                }
            }
            case "reset_sub_filters" -> {
                activeModFilter = "";
                activeCategory = ItemClassifier.CAT_ALL;
                if (itemSearchBox != null && !itemSearchBox.getValue().isEmpty()) {
                    itemSearchBox.setValue("");
                    return;
                }
            }
            case "reset_all_filters" -> {
                modifyFilter = BrowserFilterLogic.ModifyFilter.ALL;
                activeModFilter = "";
                activeCategory = ItemClassifier.CAT_ALL;
                if (itemSearchBox != null && !itemSearchBox.getValue().isEmpty()) {
                    itemSearchBox.setValue("");
                    return;
                }
            }
            case "mod" -> {
                if (button == 1) {
                    activeModFilter = "";
                    itemScroll = 0;
                    refreshBrowserEntries();
                } else {
                    openModDropdown();
                }
                return;
            }
            default -> {
                if (id.startsWith("category:")) activeCategory = id.substring("category:".length());
                if (id.startsWith("item:")) {
                    int idx = Integer.parseInt(id.substring(5));
                    if (idx < 0 || idx >= browserEntries.size() || browserEntries.get(idx).item() == null) return;
                    BrowserItem item = browserEntries.get(idx).item();
                    if (item.slot() == boundInventorySlot
                            && item.curioSlotId().equals(boundCurioSlotId)
                            && item.curioSlotIndex() == boundCurioSlotIndex
                            && (boundInventorySlot != EditInstanceStackC2SPacket.SLOT_MAINHAND
                            || !resolveClientBoundStack().isEmpty())
                            && ItemStack.matches(item.stack(), selectedStack)
                            && (item.preferredSlot() == null || item.preferredSlot().equals(activeSlot))) {
                        narrowView = EditorNarrowView.EDITOR;
                        computeLayout();
                        return;
                    }
                    changeTarget("切换装备", () -> {
                        selectItem(item.stack(), item.slot(), item.curioSlotId(), item.curioSlotIndex(), item.preferredSlot());
                        narrowView = EditorNarrowView.EDITOR;
                        computeLayout();
                    });
                    return;
                }
            }
        }
        itemScroll = 0;
        refreshBrowserEntries();
    }

    private void handleEditor(String id) {
        if (awaitingSave != null && !"copy_id".equals(id) && !"toggle_library".equals(id) && !"toggle_inspector".equals(id)) return;
        if (id.startsWith("jump_batch:")) {
            String batchId = id.substring("jump_batch:".length());
            ruleLedger.focusBatchRule(batchId);
            switchWorkspace(Workspace.LEDGER);
            return;
        }
        switch (id) {
            case "toggle_library" -> toggleLibraryPanel();
            case "toggle_inspector" -> toggleInspectorPanel();
            case "copy_id" -> {
                minecraft.keyboardHandler.setClipboard(selectedItemId);
                ClientRuleState.showToast("已复制 " + selectedItemId);
            }
            case "preset_menu" -> {
                presetScroll = 0;
                presetDropdownOpen = !presetDropdownOpen;
                scaleMenuOpen = false;
            }
            case "scale_menu" -> {
                scaleMenuOpen = !scaleMenuOpen;
                presetDropdownOpen = false;
            }
            case "slot_switch" -> openSlotDropdown();
            case "scope_global" -> changeScope(false);
            case "scope_inst" -> changeScope(true);
            case "add_attr" -> {
                Set<String> existing = new LinkedHashSet<>();
                for (EditableAttrRow row : attrRows) {
                    if (!row.removed) existing.add(row.attributeId.toLowerCase(Locale.ROOT));
                }
                minecraft.setScreen(new AttributePickerModal(this, selectedStack, false, existing,
                        this::addNewAttributeRow, this::removeSessionAddedAttributeRow));
            }
            case "group:nbt" -> {
                nbtCollapsed = !nbtCollapsed;
                rebuildEditorLines();
            }
            case "group:enchants" -> {
                enchantsCollapsed = !enchantsCollapsed;
                rebuildEditorLines();
            }
            case "enchant:add" -> openEnchantPickerForAdd();
            case "enchant:revert" -> {
                if (instanceMode && enchantDraft != null
                        && EnchantmentRuleData.countDiffs(origEnchants, enchantDraft.entries) > 0) {
                    pushDraftUndo();
                    enchantDraft = EditableEnchantDraft.fromEntries(origEnchants);
                    updateDraft();
                    ClientRuleState.showToast("已还原附魔改动");
                }
            }
            case "group:spells" -> {
                spellsCollapsed = !spellsCollapsed;
                rebuildEditorLines();
            }
            case "spell:add" -> openSpellPickerForAdd();
            case "spell:max_minus" -> {
                if (spellDraft != null && spellDraft.maxSpells > Math.max(1, spellDraft.spells.size())) {
                    pushDraftUndo();
                    spellDraft.maxSpells--;
                    spellDraft.present = true;
                    spellDraft.modified = true;
                    updateDraft();
                }
            }
            case "spell:max_plus" -> {
                if (spellDraft != null && spellDraft.maxSpells < 15) {
                    pushDraftUndo();
                    spellDraft.maxSpells++;
                    spellDraft.present = true;
                    spellDraft.modified = true;
                    updateDraft();
                }
            }
            case "spell:must_equip" -> {
                if (spellDraft != null) {
                    pushDraftUndo();
                    spellDraft.mustEquip = !spellDraft.mustEquip;
                    spellDraft.present = true;
                    spellDraft.modified = true;
                    updateDraft();
                }
            }
            case "spell:wheel" -> {
                if (spellDraft != null) {
                    pushDraftUndo();
                    spellDraft.spellWheel = !spellDraft.spellWheel;
                    spellDraft.present = true;
                    spellDraft.modified = true;
                    updateDraft();
                }
            }
            case "spell:revert" -> {
                if (spellDraft != null && origSpellState != null && spellDraft.modified) {
                    pushDraftUndo();
                    spellDraft = EditableSpellDraft.fromState(origSpellState, false);
                    updateDraft();
                    ClientRuleState.showToast("已还原法术改动");
                }
            }
            case "group:apoth" -> {
                apothCollapsed = !apothCollapsed;
                rebuildEditorLines();
            }
            case "apoth:sock_minus" -> adjustApothSockets(-1);
            case "apoth:sock_plus" -> adjustApothSockets(1);
            case "apoth:sock_revert" -> revertApothSockets();
            case "apoth:rarity_prev" -> stepApothRarity(-1);
            case "apoth:rarity_next" -> stepApothRarity(1);
            case "apoth:rarity_clear" -> clearApothRarity();
            case "apoth:rarity_dropdown" -> openApothRarityDropdown();
            case "apoth:add_affix" -> openApothAffixPickerForAdd();
            case "apoth:max_all_rolls" -> maxAllApothAffixRolls();
            case "apoth:add_gem" -> openApothGemPickerForAdd();
            case "apoth:gem_item_pick" -> openApothGemPickerForGemItem();
            case "apoth:gem_item_pur_prev" -> stepGemItemPurity(-1);
            case "apoth:gem_item_pur_next" -> stepGemItemPurity(1);
            case "apoth:gem_item_pur_max" -> maxGemItemPurity();
            case "apoth:revert_all" -> revertAllApoth();
            default -> {
                if (id.startsWith("section:")) {
                    EditorSection target = EditorSection.valueOf(id.substring("section:".length()));
                    activeSection = (activeSection == target && target != EditorSection.ALL)
                            ? EditorSection.ALL : target;
                    editorScroll = 0;
                    closeInlineBox(true);
                    if (activeSection == EditorSection.ENCHANTS) enchantsCollapsed = false;
                    else if (activeSection == EditorSection.APOTHEOSIS) apothCollapsed = false;
                    else if (activeSection == EditorSection.SPELLS) spellsCollapsed = false;
                    else if (activeSection == EditorSection.NBT) nbtCollapsed = false;
                    rebuildEditorLines();
                } else if (id.startsWith("apoth:sock_set:")) {
                    setApothSockets(Integer.parseInt(id.substring("apoth:sock_set:".length())));
                } else if (id.startsWith("group:")) {
                    AttributeCategory group = AttributeCategory.valueOf(id.substring(6));
                    if (!collapsedGroups.remove(group)) collapsedGroups.add(group);
                    rebuildEditorLines();
                }
            }
        }
    }

    private void openEnchantPickerForAdd() {
        if (!instanceMode || enchantDraft == null) return;
        closeInlineBox(true);
        Set<String> existing = new LinkedHashSet<>();
        for (EnchantmentEntry e : enchantDraft.entries) {
            if (e.enchantmentId != null) existing.add(e.enchantmentId.toLowerCase(Locale.ROOT));
        }
        minecraft.setScreen(new EnchantmentPickerModal(this, selectedStack, existing,
                this::addDraftEnchantment, this::removeSessionAddedEnchantment));
    }

    private void addDraftEnchantment(EnchantmentInfo info, int level) {
        if (!instanceMode || enchantDraft == null || info == null) return;
        pushDraftUndo();
        int lv = EnchantmentRuleData.clampLevel(level);
        boolean updated = false;
        for (EnchantmentEntry e : enchantDraft.entries) {
            if (e.enchantmentId.equalsIgnoreCase(info.id())) {
                e.level = lv;
                updated = true;
                break;
            }
        }
        if (!updated) {
            enchantDraft.entries.add(new EnchantmentEntry(info.id(), lv));
        }
        enchantsCollapsed = false;
        updateDraft();
        for (int i = 0; i < editorLines.size(); i++) {
            EditorLine line = editorLines.get(i);
            if (line.type() == LineType.ENCHANT_ROW && line.index() == enchantDraft.entries.size() - 1) {
                editorScroll = Math.max(0, i - 1);
                break;
            }
        }
    }

    private void removeSessionAddedEnchantment(String enchantmentId) {
        if (!instanceMode || enchantDraft == null || enchantmentId == null) return;
        for (int i = 0; i < enchantDraft.entries.size(); i++) {
            if (enchantmentId.equalsIgnoreCase(enchantDraft.entries.get(i).enchantmentId)) {
                pushDraftUndo();
                enchantDraft.entries.remove(i);
                updateDraft();
                return;
            }
        }
    }

    private void replaceDraftEnchantment(int index, EnchantmentInfo info, int level) {
        if (!instanceMode || enchantDraft == null || info == null
                || index < 0 || index >= enchantDraft.entries.size()) return;
        pushDraftUndo();
        int lv = EnchantmentRuleData.clampLevel(level);
        enchantDraft.entries.set(index, new EnchantmentEntry(info.id(), lv));
        updateDraft();
    }

    private boolean dispatchEnchantRowClick(EnchantRowHitZone z, double mx, double my) {
        if (!instanceMode || enchantDraft == null || z.index < 0 || z.index >= enchantDraft.entries.size()) return false;
        EnchantmentEntry entry = enchantDraft.entries.get(z.index);
        int cy = z.y + 9;
        int step = hasControlDown() ? 10 : hasShiftDown() ? 5 : 1;

        if (VaeDrawHelper.hit(mx, my, z.delX, cy, z.delW, ROW_CONTROL_H)) {
            pushDraftUndo();
            enchantDraft.entries.remove(z.index);
            updateDraft();
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.replaceX, cy, z.replaceW, ROW_CONTROL_H)) {
            Set<String> others = new LinkedHashSet<>();
            for (int i = 0; i < enchantDraft.entries.size(); i++) {
                if (i != z.index && enchantDraft.entries.get(i).enchantmentId != null) {
                    others.add(enchantDraft.entries.get(i).enchantmentId.toLowerCase(Locale.ROOT));
                }
            }
            EnchantmentInfo curInfo = EnchantmentBridge.getInfo(entry.enchantmentId, selectedStack);
            boolean curIsMax = curInfo != null && entry.level == curInfo.maxLevel();
            final int replaceIdx = z.index;
            minecraft.setScreen(new EnchantmentPickerModal(this, selectedStack, others, false,
                    entry.level, curIsMax, (info, lv) -> replaceDraftEnchantment(replaceIdx, info, lv), null));
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.lvX, cy, z.lvW, ROW_CONTROL_H)) {
            openInlineBox(InlineTargetKind.ENCHANT, z.index, z.lvX, cy, z.lvW, ROW_CONTROL_H, String.valueOf(entry.level));
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.minusX, cy, STEPPER_W, ROW_CONTROL_H)) {
            if (entry.level > EnchantmentRuleData.MIN_LEVEL) {
                pushDraftUndo();
                entry.level = EnchantmentRuleData.clampLevel(entry.level - step);
                updateDraft();
            }
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.plusX, cy, STEPPER_W, ROW_CONTROL_H)) {
            if (entry.level < EnchantmentRuleData.MAX_LEVEL) {
                pushDraftUndo();
                int next = (step > 1 && entry.level == 1) ? step : (entry.level + step);
                entry.level = EnchantmentRuleData.clampLevel(next);
                updateDraft();
            }
            return true;
        }
        return false;
    }

    private boolean dispatchEnchantRowRightClick(EnchantRowHitZone z, double mx, double my) {
        if (!instanceMode || enchantDraft == null || z.index < 0 || z.index >= enchantDraft.entries.size()) return false;
        int cy = z.y + 9;
        if (!VaeDrawHelper.hit(mx, my, z.lvX, cy, z.lvW, ROW_CONTROL_H)) return false;
        EnchantmentEntry entry = enchantDraft.entries.get(z.index);
        EnchantmentInfo info = EnchantmentBridge.getInfo(entry.enchantmentId, selectedStack);
        int normalMax = info != null ? Math.max(1, info.maxLevel()) : 5;
        int target = (entry.level == normalMax && normalMax > 1) ? 1 : normalMax;
        if (target != entry.level) {
            pushDraftUndo();
            entry.level = target;
            updateDraft();
            String label = info != null ? info.formatNameWithLevel(target) : ("Lv." + target);
            ClientRuleState.showToast("已设为 " + label);
        }
        return true;
    }

    private void openSpellPickerForAdd() {
        if (spellDraft == null) return;
        boolean isScroll = IronsSpellbooksBridge.isScrollItem(selectedStack);
        Set<String> existing = new LinkedHashSet<>();
        if (!isScroll) {
            for (SpellEntry e : spellDraft.spells) {
                if (e.spellId != null) existing.add(e.spellId.toLowerCase(Locale.ROOT));
            }
        }
        minecraft.setScreen(new SpellPickerModal(this, existing, !isScroll, this::addBoundSpell, this::removeSessionAddedSpell));
    }

    private void addBoundSpell(SpellInfo sp, int level) {
        if (spellDraft == null || sp == null) return;
        pushDraftUndo();
        boolean isScroll = IronsSpellbooksBridge.isScrollItem(selectedStack);
        int lv = Math.max(1, Math.min(50, level));
        if (isScroll) {
            spellDraft.spells.clear();
            spellDraft.spells.add(new SpellEntry(0, sp.id(), lv, true));
            spellDraft.maxSpells = 1;
            spellDraft.spellWheel = false;
            spellDraft.mustEquip = false;
        } else {
            boolean found = false;
            for (SpellEntry e : spellDraft.spells) {
                if (e.spellId.equalsIgnoreCase(sp.id())) {
                    e.level = lv;
                    e.locked = true;
                    found = true;
                    break;
                }
            }
            if (!found) {
                if (spellDraft.spells.size() >= 15) {
                    ClientRuleState.showToast("最多可绑定 15 个法术");
                    if (!draftUndo.isEmpty()) draftUndo.pop();
                    return;
                }
                spellDraft.spells.add(new SpellEntry(spellDraft.spells.size(), sp.id(), lv, true));
                if (spellDraft.maxSpells < spellDraft.spells.size()) {
                    spellDraft.maxSpells = spellDraft.spells.size();
                }
            }
        }
        spellDraft.present = true;
        spellDraft.modified = true;
        spellsCollapsed = false;
        updateDraft();
    }

    private void removeSessionAddedSpell(String spellId) {
        if (spellDraft == null || spellId == null) return;
        for (int i = 0; i < spellDraft.spells.size(); i++) {
            if (spellId.equalsIgnoreCase(spellDraft.spells.get(i).spellId)) {
                pushDraftUndo();
                spellDraft.spells.remove(i);
                for (int j = 0; j < spellDraft.spells.size(); j++) spellDraft.spells.get(j).index = j;
                if (spellDraft.spells.isEmpty() && !IronsSpellbooksBridge.isInnateSpellItem(selectedStack.getItem())) {
                    spellDraft.present = false;
                }
                spellDraft.modified = true;
                updateDraft();
                return;
            }
        }
    }

    private void replaceBoundSpell(int index, SpellInfo sp, int level) {
        if (spellDraft == null || sp == null || index < 0 || index >= spellDraft.spells.size()) return;
        pushDraftUndo();
        spellDraft.spells.set(index, new SpellEntry(index, sp.id(), Math.max(1, Math.min(50, level)), true));
        spellDraft.present = true;
        spellDraft.modified = true;
        updateDraft();
    }

    private boolean dispatchSpellRowClick(SpellRowHitZone z, double mx, double my) {
        if (spellDraft == null || z.index < 0 || z.index >= spellDraft.spells.size()) return false;
        SpellEntry entry = spellDraft.spells.get(z.index);
        int cy = z.y + 8;
        int step = hasShiftDown() ? 5 : 1;

        if (VaeDrawHelper.hit(mx, my, z.delX, cy, z.delW, ROW_CONTROL_H)) {
            pushDraftUndo();
            spellDraft.spells.remove(z.index);
            for (int i = 0; i < spellDraft.spells.size(); i++) spellDraft.spells.get(i).index = i;
            if (spellDraft.spells.isEmpty() && !IronsSpellbooksBridge.isInnateSpellItem(selectedStack.getItem())) {
                spellDraft.present = false;
            }
            spellDraft.modified = true;
            updateDraft();
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.replaceX, cy, z.replaceW, ROW_CONTROL_H)) {
            Set<String> others = new LinkedHashSet<>();
            for (int i = 0; i < spellDraft.spells.size(); i++) {
                if (i != z.index && spellDraft.spells.get(i).spellId != null) {
                    others.add(spellDraft.spells.get(i).spellId.toLowerCase(Locale.ROOT));
                }
            }
            final int replaceIdx = z.index;
            minecraft.setScreen(new SpellPickerModal(this, others, false, (sp, lv) -> replaceBoundSpell(replaceIdx, sp, lv)));
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.minusX, cy, STEPPER_W, ROW_CONTROL_H)) {
            if (entry.level > 1) {
                pushDraftUndo();
                entry.level = Math.max(1, entry.level - step);
                spellDraft.present = true;
                spellDraft.modified = true;
                updateDraft();
            }
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.plusX, cy, STEPPER_W, ROW_CONTROL_H)) {
            if (entry.level < 50) {
                pushDraftUndo();
                entry.level = Math.min(50, entry.level + step);
                spellDraft.present = true;
                spellDraft.modified = true;
                updateDraft();
            }
            return true;
        }
        return false;
    }

    private void changeScope(boolean newInstanceMode) {
        if (newInstanceMode == instanceMode) return;
        changeTarget("切换作用范围", () -> {
            instanceMode = newInstanceMode;
            if (instanceMode) {
                ItemStack current = resolveClientBoundStack();
                if (!current.isEmpty() && current.is(selectedStack.getItem())) selectedStack = current.copy();
            }
            editorScroll = 0;
            reloadEditorRows();
        });
    }

    private void changeTarget(String title, Runnable change) {
        if (awaitingSave != null) return;
        if (draftChanges == 0) {
            change.run();
            return;
        }
        setFocused(null);
        confirmation = new Confirmation(
                title,
                "当前装备还有 " + draftChanges + " 项未保存修改，要先保存再继续吗？",
                "放弃改动",
                "留在当前",
                change,
                () -> {
                    pendingAfterSave = change;
                    saveChanges();
                }
        );
    }

    private void confirmReset() {
        setFocused(null);
        confirmation = new Confirmation(
                "恢复原版默认属性",
                instanceMode ? "将清除手中这件物品的所有单件修改并恢复原貌，确定继续吗？"
                        : "将清除 " + selectedStack.getHoverName().getString() + " 的单品规则并恢复原版数值（批量规则不受影响），确定继续吗？",
                "确认恢复",
                "取消",
                this::resetCurrentItem,
                null
        );
    }

    private boolean dispatchAttrRowClick(RowHitZone z, double mx, double my) {
        if (z.index < 0 || z.index >= attrRows.size()) return false;
        EditableAttrRow row = attrRows.get(z.index);
        int ctrlY = z.y + ROW_CONTROLS_Y;

        if (z.revertX >= 0 && VaeDrawHelper.hit(mx, my, z.revertX, ctrlY, z.revertW, ROW_CONTROL_H)) {
            pushDraftUndo();
            row.currentValue = row.baselineDisplayValue;
            row.removed = false;
            row.modifiedByUser = false;
            updateDraft();
            return true;
        }
        if (z.delX >= 0 && VaeDrawHelper.hit(mx, my, z.delX, ctrlY, z.delW, ROW_CONTROL_H)) {
            pushDraftUndo();
            if (row.isBaseline) {
                row.removed = true;
                row.modifiedByUser = true;
            } else {
                attrRows.remove(z.index);
            }
            updateDraft();
            return true;
        }
        if (row.removed) return true;

        if (z.opX >= 0 && VaeDrawHelper.hit(mx, my, z.opX, ctrlY, z.opW, ROW_CONTROL_H)) {
            pushDraftUndo();
            if (advancedMode) {
                row.operation = row.operation.next();
            } else {
                row.operation = (row.operation == AttributeOperationMode.ADDITION)
                        ? AttributeOperationMode.MULTIPLY_BASE : AttributeOperationMode.ADDITION;
            }
            row.modifiedByUser = true;
            updateDraft();
            return true;
        }
        double step = row.semantic.defaultStep() * (hasShiftDown() ? 5 : hasControlDown() ? 0.2 : 1);
        if (VaeDrawHelper.hit(mx, my, z.plusX, ctrlY, STEPPER_W, ROW_CONTROL_H)) {
            pushDraftUndo();
            row.currentValue = Math.round((row.currentValue + step) * 1000.0) / 1000.0;
            row.modifiedByUser = true;
            updateDraft();
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.valX, ctrlY, z.valW, ROW_CONTROL_H)) {
            openInlineBox(InlineTargetKind.ATTR, z.index, z.valX, ctrlY, z.valW, ROW_CONTROL_H, formatRawInputNumber(row));
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.minusX, ctrlY, STEPPER_W, ROW_CONTROL_H)) {
            pushDraftUndo();
            row.currentValue = Math.round((row.currentValue - step) * 1000.0) / 1000.0;
            row.modifiedByUser = true;
            updateDraft();
            return true;
        }
        if (z.slW >= 24 && VaeDrawHelper.hit(mx, my, z.slX, ctrlY, z.slW, ROW_CONTROL_H)) {
            pushDraftUndo();
            draggingRowIndex = z.index;
            draggingSliderX = z.slX;
            draggingSliderW = z.slW;
            updateRowFromSlider(row, mx, z.slX, z.slW);
            return true;
        }
        return false;
    }

    private boolean dispatchNbtRowClick(RowHitZone z, double mx, double my) {
        if (z.index < 0 || z.index >= nbtRows.size()) return false;
        EditableNbtRow nr = nbtRows.get(z.index);
        int ctrlY = z.y + ROW_CONTROLS_Y;

        if (z.revertX >= 0 && VaeDrawHelper.hit(mx, my, z.revertX, ctrlY, z.revertW, ROW_CONTROL_H)) {
            if (nr.modified) {
                pushDraftUndo();
                nr.numValue = nr.origNum;
                nr.boolValue = nr.origBool;
                nr.modified = false;
                updateDraft();
            }
            return true;
        }
        if (nr.def.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
            if (VaeDrawHelper.hit(mx, my, z.valX, ctrlY, z.valW, ROW_CONTROL_H)) {
                pushDraftUndo();
                nr.boolValue = !nr.boolValue;
                nr.modified = true;
                updateDraft();
                return true;
            }
            return true;
        }
        double step = nr.def.step() * (hasShiftDown() ? 5 : hasControlDown() && nr.def.valueType() != NbtPropertyDef.ValueType.INT ? 0.2 : 1);
        if (VaeDrawHelper.hit(mx, my, z.plusX, ctrlY, STEPPER_W, ROW_CONTROL_H)) {
            pushDraftUndo();
            nr.numValue = Math.min(nr.def.max(), nr.numValue + step);
            nr.modified = true;
            updateDraft();
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.valX, ctrlY, z.valW, ROW_CONTROL_H)) {
            openInlineBox(InlineTargetKind.NBT, z.index, z.valX, ctrlY, z.valW, ROW_CONTROL_H, AttributeSemantic.formatCompact(nr.numValue));
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.minusX, ctrlY, STEPPER_W, ROW_CONTROL_H)) {
            pushDraftUndo();
            nr.numValue = Math.max(nr.def.min(), nr.numValue - step);
            nr.modified = true;
            updateDraft();
            return true;
        }
        if (z.slW >= 24 && VaeDrawHelper.hit(mx, my, z.slX, ctrlY, z.slW, ROW_CONTROL_H)) {
            pushDraftUndo();
            draggingNbtIndex = z.index;
            draggingSliderX = z.slX;
            draggingSliderW = z.slW;
            updateNbtFromSlider(nr, mx, z.slX, z.slW);
            return true;
        }
        return false;
    }

    private void addNewAttributeRow(AttributeSemantic sem) {
        if (sem == null) return;
        for (EditableAttrRow existing : attrRows) {
            if (existing.attributeId.equalsIgnoreCase(sem.attributeId())) {
                if (existing.removed) {
                    pushDraftUndo();
                    existing.removed = false;
                    existing.modifiedByUser = true;
                    updateDraft();
                }
                return;
            }
        }
        pushDraftUndo();
        EditableAttrRow row = new EditableAttrRow();
        row.attributeId = sem.attributeId();
        row.semantic = sem;
        row.isBaseline = false;
        row.isPureAddition = true;
        row.operation = sem.recommendedOperation();
        if ("irons_spellbooks:max_mana".equals(sem.attributeId())) row.currentValue = 100.0;
        else if (sem.showsAsPercent(row.operation)) row.currentValue = 0.20;
        else row.currentValue = Math.max(1.0, sem.defaultStep() * 2.0);
        row.modifiedByUser = true;
        attrRows.add(row);
        collapsedGroups.remove(sem.category());
        updateDraft();
        for (int i = 0; i < editorLines.size(); i++) {
            EditorLine line = editorLines.get(i);
            if (line.type() == LineType.ATTR_ROW && line.index() == attrRows.size() - 1) {
                editorScroll = Math.max(0, i - 1);
                break;
            }
        }
        AttributeRecommender.recordRecent(sem.attributeId());
    }

    private void removeSessionAddedAttributeRow(AttributeSemantic sem) {
        if (sem == null) return;
        for (int i = 0; i < attrRows.size(); i++) {
            EditableAttrRow r = attrRows.get(i);
            if (!r.isBaseline && r.attributeId.equalsIgnoreCase(sem.attributeId())) {
                pushDraftUndo();
                attrRows.remove(i);
                updateDraft();
                return;
            }
        }
    }

    private void openInlineBox(InlineTargetKind kind, int idx, int x, int y, int w, int h, String initial) {
        if (y + h > editorListBottom) return;
        closeInlineBox(true);
        inlineKind = kind;
        inlineRowIndex = idx;
        inlineNumberBox = new VaeEditBox(x, y, w, h, Component.literal("数值"));
        inlineNumberBox.setValue(initial);
        inlineNumberBox.setCursorPosition(initial.length());
        inlineNumberBox.setHighlightPos(0);
        addRenderableWidget(inlineNumberBox);
        setFocused(inlineNumberBox);
    }

    private void openInlineBoxForTarget(InlineTargetKind kind, int idx) {
        if (kind == InlineTargetKind.ENCHANT) {
            if (enchantDraft == null || idx < 0 || idx >= enchantDraft.entries.size()) return;
            for (EnchantRowHitZone ez : activeEnchantZones) {
                if (ez.index != idx) continue;
                openInlineBox(InlineTargetKind.ENCHANT, idx, ez.lvX, ez.y + 9, ez.lvW, ROW_CONTROL_H,
                        String.valueOf(enchantDraft.entries.get(idx).level));
                return;
            }
            return;
        }
        if (kind == InlineTargetKind.APOTH_AFFIX) {
            if (apothDraft == null || idx < 0 || idx >= apothDraft.profile.affixes.size()) return;
            for (ApothAffixHitZone az : activeApothAffixZones) {
                if (az.index != idx) continue;
                openInlineBox(InlineTargetKind.APOTH_AFFIX, idx, az.valX, az.y + 21, az.valW, ROW_CONTROL_H,
                        String.valueOf(ApotheosisRuleData.levelToPercent(apothDraft.profile.affixes.get(idx).level)));
                return;
            }
            return;
        }
        boolean expectNbt = kind == InlineTargetKind.NBT;
        for (RowHitZone z : activeRowZones) {
            if (z.isNbt != expectNbt || z.index != idx) continue;
            int ctrlY = z.y + ROW_CONTROLS_Y;
            if (z.isNbt) {
                EditableNbtRow nr = nbtRows.get(z.index);
                if (nr.def.valueType() != NbtPropertyDef.ValueType.BOOLEAN) {
                    openInlineBox(InlineTargetKind.NBT, idx, z.valX, ctrlY, z.valW, ROW_CONTROL_H,
                            AttributeSemantic.formatCompact(nr.numValue));
                }
            } else {
                EditableAttrRow row = attrRows.get(z.index);
                if (!row.removed) {
                    openInlineBox(InlineTargetKind.ATTR, idx, z.valX, ctrlY, z.valW, ROW_CONTROL_H, formatRawInputNumber(row));
                }
            }
            return;
        }
    }

    private void jumpInlineBox(int direction) {
        record Target(InlineTargetKind kind, int index, int lineIdx) {}
        List<Target> editable = new ArrayList<>();
        for (int i = 0; i < editorLines.size(); i++) {
            EditorLine line = editorLines.get(i);
            if (line.type() == LineType.ATTR_ROW && !attrRows.get(line.index()).removed) {
                editable.add(new Target(InlineTargetKind.ATTR, line.index(), i));
            } else if (line.type() == LineType.ENCHANT_ROW && enchantDraft != null && line.index() < enchantDraft.entries.size()) {
                editable.add(new Target(InlineTargetKind.ENCHANT, line.index(), i));
            } else if (line.type() == LineType.APOTH_AFFIX_ROW && apothDraft != null && line.index() < apothDraft.profile.affixes.size()) {
                editable.add(new Target(InlineTargetKind.APOTH_AFFIX, line.index(), i));
            } else if (line.type() == LineType.NBT_ROW && nbtRows.get(line.index()).def.valueType() != NbtPropertyDef.ValueType.BOOLEAN) {
                editable.add(new Target(InlineTargetKind.NBT, line.index(), i));
            }
        }
        if (editable.isEmpty()) return;
        int curPos = -1;
        for (int i = 0; i < editable.size(); i++) {
            if (editable.get(i).kind() == inlineKind && editable.get(i).index() == inlineRowIndex) {
                curPos = i;
                break;
            }
        }
        closeInlineBox(true);
        if (curPos < 0) return;
        Target next = editable.get((curPos + direction + editable.size()) % editable.size());
        if (next.lineIdx() < editorScroll) editorScroll = next.lineIdx();
        else if (next.lineIdx() > editorScroll + 3) editorScroll = Math.max(0, next.lineIdx() - 2);
        pendingInlineKind = next.kind();
        pendingInlineOpenIdx = next.index();
    }

    private void stepInlineBoxValue(int dir) {
        if (inlineNumberBox == null) return;
        if (inlineKind == InlineTargetKind.ENCHANT) {
            if (enchantDraft == null || inlineRowIndex < 0 || inlineRowIndex >= enchantDraft.entries.size()) return;
            double parsed = VaeDrawHelper.parseNumericExpression(inlineNumberBox.getValue(), Double.NaN);
            if (!Double.isFinite(parsed)) return;
            int step = hasControlDown() ? 10 : hasShiftDown() ? 5 : 1;
            int next = EnchantmentRuleData.adjustLevel(parsed, dir * step);
            inlineNumberBox.setValue(String.valueOf(next));
            return;
        }
        if (inlineKind == InlineTargetKind.APOTH_AFFIX) {
            if (apothDraft == null || inlineRowIndex < 0 || inlineRowIndex >= apothDraft.profile.affixes.size()) return;
            double parsed = VaeDrawHelper.parseNumericExpression(inlineNumberBox.getValue(), Double.NaN);
            if (!Double.isFinite(parsed)) return;
            int step = hasShiftDown() ? 10 : 5;
            int next = Math.max(0, Math.min(100, (int) Math.round(parsed) + dir * step));
            inlineNumberBox.setValue(String.valueOf(next));
            return;
        }
        double mult = hasShiftDown() ? 5.0 : hasControlDown() ? 0.2 : 1.0;
        if (inlineKind == InlineTargetKind.ATTR && inlineRowIndex >= 0 && inlineRowIndex < attrRows.size()) {
            EditableAttrRow row = attrRows.get(inlineRowIndex);
            double parsed = VaeDrawHelper.parseNumericExpression(inlineNumberBox.getValue(), Double.NaN);
            if (!Double.isFinite(parsed)) return;
            boolean pct = row.semantic.showsAsPercent(row.operation)
                    && !(row.semantic.playerBaseOffset() != 0.0 && row.operation == AttributeOperationMode.ADDITION);
            double stepDisp = pct ? row.semantic.toDisplayValue(row.semantic.defaultStep(), row.operation) * mult
                    : row.semantic.defaultStep() * mult;
            double nextDisp = Math.round((parsed + dir * stepDisp) * 1000.0) / 1000.0;
            inlineNumberBox.setValue(AttributeSemantic.formatCompact(nextDisp));
        } else if (inlineKind == InlineTargetKind.NBT && inlineRowIndex >= 0 && inlineRowIndex < nbtRows.size()) {
            EditableNbtRow nr = nbtRows.get(inlineRowIndex);
            double parsed = VaeDrawHelper.parseNumericExpression(inlineNumberBox.getValue(), Double.NaN);
            if (!Double.isFinite(parsed)) return;
            double step = nr.def.step() * mult;
            double next = Mth.clamp(parsed + dir * step, nr.def.min(), nr.def.max());
            if (nr.def.valueType() == NbtPropertyDef.ValueType.INT) next = Math.round(next);
            inlineNumberBox.setValue(AttributeSemantic.formatCompact(next));
        }
    }

    private void closeInlineBox(boolean commit) {
        if (inlineNumberBox == null) return;
        if (commit) {
            String txt = inlineNumberBox.getValue();
            if (inlineKind == InlineTargetKind.ENCHANT) {
                if (enchantDraft != null && inlineRowIndex >= 0 && inlineRowIndex < enchantDraft.entries.size()) {
                    EnchantmentEntry entry = enchantDraft.entries.get(inlineRowIndex);
                    double parsed = VaeDrawHelper.parseNumericExpression(txt, Double.NaN);
                    if (Double.isFinite(parsed)) {
                        long rounded = Math.round(parsed);
                        int next = EnchantmentRuleData.clampLevel(rounded);
                        if (rounded > EnchantmentRuleData.MAX_LEVEL) {
                            ClientRuleState.showToast("原版附魔最高生效等级为 255，已自动调整为 255");
                        } else if (rounded < EnchantmentRuleData.MIN_LEVEL) {
                            ClientRuleState.showToast("附魔等级最低为 1（如需删除请点击右侧删除按钮）");
                        }
                        if (next != entry.level) {
                            pushDraftUndo();
                            entry.level = next;
                            updateDraft();
                        }
                    } else {
                        ClientRuleState.showToast("等级格式无效（需输入 1~255 整数）");
                    }
                }
            } else if (inlineKind == InlineTargetKind.APOTH_AFFIX) {
                if (apothDraft != null && inlineRowIndex >= 0 && inlineRowIndex < apothDraft.profile.affixes.size()) {
                    AffixEntry entry = apothDraft.profile.affixes.get(inlineRowIndex);
                    double parsed = VaeDrawHelper.parseNumericExpression(txt.replace("%", ""), Double.NaN);
                    if (Double.isFinite(parsed)) {
                        int nextPct = Math.max(0, Math.min(100, (int) Math.round(parsed)));
                        float nextLv = ApotheosisRuleData.percentToLevel(nextPct);
                        if (Math.abs(nextLv - entry.level) > 0.0005f) {
                            pushDraftUndo();
                            entry.level = nextLv;
                            updateDraft();
                        }
                    } else {
                        ClientRuleState.showToast("品质格式无效（需输入 0~100 整数）");
                    }
                }
            } else if (inlineKind == InlineTargetKind.ATTR && inlineRowIndex >= 0 && inlineRowIndex < attrRows.size()) {
                EditableAttrRow row = attrRows.get(inlineRowIndex);
                double parsed = VaeDrawHelper.parseNumericExpression(txt, Double.NaN);
                if (Double.isFinite(parsed)) {
                    double next = row.semantic.showsAsPercent(row.operation)
                            && !(row.semantic.playerBaseOffset() != 0.0 && row.operation == AttributeOperationMode.ADDITION)
                            ? row.semantic.fromDisplayValue(parsed, row.operation) : parsed;
                    if (Double.compare(next, row.currentValue) != 0) {
                        pushDraftUndo();
                        row.currentValue = next;
                        row.modifiedByUser = true;
                        updateDraft();
                    }
                } else {
                    ClientRuleState.showToast("数值格式无效，保留原值");
                }
            } else if (inlineKind == InlineTargetKind.NBT && inlineRowIndex >= 0 && inlineRowIndex < nbtRows.size()) {
                EditableNbtRow nr = nbtRows.get(inlineRowIndex);
                double parsed = VaeDrawHelper.parseNumericExpression(txt, Double.NaN);
                if (Double.isFinite(parsed)) {
                    double next = Math.max(nr.def.min(), Math.min(nr.def.max(),
                            nr.def.valueType() == NbtPropertyDef.ValueType.INT ? Math.round(parsed) : parsed));
                    if (Double.compare(next, nr.numValue) != 0) {
                        pushDraftUndo();
                        nr.numValue = next;
                        nr.modified = true;
                        updateDraft();
                    }
                } else {
                    ClientRuleState.showToast("数值格式无效，保留原值");
                }
            }
        }
        if (getFocused() == inlineNumberBox) setFocused(null);
        removeWidget(inlineNumberBox);
        inlineNumberBox = null;
        inlineKind = InlineTargetKind.NONE;
        inlineRowIndex = -1;
    }

    @Override
    protected boolean mouseDraggedScaled(double mx, double my, int button, double dx, double dy) {
        if (dropdown.isOpen() && dropdown.mouseDragged(my)) return true;
        if (workspace == Workspace.BATCH) return batchStudio.mouseDragged(mx, my, button, dx, dy) || super.mouseDraggedScaled(mx, my, button, dx, dy);
        if (workspace == Workspace.LEDGER) return ruleLedger.mouseDragged(mx, my, button, dx, dy) || super.mouseDraggedScaled(mx, my, button, dx, dy);

        if (presetDropdownOpen && presetScrollbar.mouseDragged(my, s -> presetScroll = s)) return true;
        if (libraryScrollbar.mouseDragged(my, s -> {
            itemScroll = s;
            libraryButtons.clear();
        })) return true;
        if (editorScrollbar.mouseDragged(my, s -> {
            editorScroll = s;
            activeRowZones.clear();
            activeEnchantZones.clear();
            activeSpellZones.clear();
            activeApothAffixZones.clear();
            activeApothGemZones.clear();
        })) return true;
        if (analysis.mouseDragged(my)) return true;
        if (draggingRowIndex >= 0 && draggingRowIndex < attrRows.size()) {
            updateRowFromSlider(attrRows.get(draggingRowIndex), mx, draggingSliderX, draggingSliderW);
            return true;
        }
        if (draggingNbtIndex >= 0 && draggingNbtIndex < nbtRows.size()) {
            updateNbtFromSlider(nbtRows.get(draggingNbtIndex), mx, draggingSliderX, draggingSliderW);
            return true;
        }
        if (draggingApothAffixIndex >= 0 && apothDraft != null && draggingApothAffixIndex < apothDraft.profile.affixes.size()) {
            updateApothAffixFromSlider(apothDraft.profile.affixes.get(draggingApothAffixIndex), mx, draggingSliderX, draggingSliderW);
            return true;
        }
        return super.mouseDraggedScaled(mx, my, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mx, double my, int button) {
        dropdown.mouseReleased();
        batchStudio.mouseReleased();
        ruleLedger.mouseReleased();
        presetScrollbar.mouseReleased();
        libraryScrollbar.mouseReleased();
        editorScrollbar.mouseReleased();
        analysis.mouseReleased();
        draggingRowIndex = -1;
        draggingNbtIndex = -1;
        draggingApothAffixIndex = -1;
        return super.mouseReleasedScaled(mx, my, button);
    }

    private void updateRowFromSlider(EditableAttrRow row, double mx, int slX, int slW) {
        double ratio = Math.max(0.0, Math.min(1.0, (mx - slX) / Math.max(1.0, slW)));
        double val = CalibrationSliderMath.ratioToValue(ratio, row.semantic.softMin(), row.semantic.softMax(),
                row.semantic.defaultStep(), row.baselineDisplayValue, row.isBaseline);
        row.currentValue = val;
        row.modifiedByUser = !row.isBaseline || Math.abs(val - row.baselineDisplayValue) > 0.0001 || row.fromBatchOnly;
        updateDraft();
    }

    private void updateNbtFromSlider(EditableNbtRow nr, double mx, int slX, int slW) {
        double ratio = Math.max(0.0, Math.min(1.0, (mx - slX) / Math.max(1.0, slW)));
        double val = CalibrationSliderMath.ratioToValue(ratio, nr.def.min(), nr.def.max(),
                nr.def.step(), nr.origNum, true);
        nr.numValue = nr.def.valueType() == NbtPropertyDef.ValueType.INT ? Math.round(val) : Math.round(val * 10.0) / 10.0;
        nr.modified = Math.abs(nr.numValue - nr.origNum) > 0.0001;
        updateDraft();
    }

    // ==================== Apotheosis Interaction Handlers ====================

    private ItemStack apothSocketProbe(ApotheosisRuleData profile) {
        ItemStack probe = instanceMode ? selectedStack : new ItemStack(selectedStack.getItem());
        if (instanceMode && ApotheosisRuleData.countProfileDiffs(apothDraft.origProfile, profile) > 0) {
            probe = probe.copy();
            ApotheosisBridge.writeProfile(probe, profile);
        }
        return probe;
    }

    private int findApothBaseWithCapacity(ApotheosisRuleData profile, int startingBase) {
        if (profile.gems.isEmpty()) return startingBase;
        ItemStack probe = apothSocketProbe(profile);
        return ApotheosisRuleData.findBaseWithCapacity(startingBase, profile.gems.size(),
                base -> ApotheosisBridge.previewEffectiveSockets(probe, base));
    }

    private void refreshApothSocketCapacity() {
        if (apothDraft == null || apothDraft.gemItem) return;
        String key = apothDraft.sockets + ":" + apothDraft.profile.signature();
        if (key.equals(apothDraft.capacityKey)) return;
        apothDraft.capacityKey = key;
        apothDraft.effectiveSockets = ApotheosisBridge.previewEffectiveSockets(apothSocketProbe(apothDraft.profile), apothDraft.sockets);
    }

    private void adjustApothSockets(int delta) {
        if (apothDraft == null || apothDraft.gemItem) return;
        setApothSockets(apothDraft.sockets + delta);
    }

    private void setApothSockets(int target) {
        if (apothDraft == null || apothDraft.gemItem) return;
        int clamped = ApotheosisRuleData.clampSockets(target);
        if (clamped == apothDraft.sockets && (instanceMode || apothDraft.hasExplicitSet(clamped))) return;
        if (instanceMode && !apothDraft.profile.gems.isEmpty()
                && ApotheosisBridge.previewEffectiveSockets(apothSocketProbe(apothDraft.profile), clamped)
                < apothDraft.profile.gems.size()) {
            ClientRuleState.showToast("所选孔位无法容纳已镶嵌的宝石");
            return;
        }
        pushDraftUndo();
        apothDraft.setSocketTarget(clamped, instanceMode);
        updateDraft();
    }

    private void revertApothSockets() {
        if (apothDraft == null || apothDraft.gemItem) return;
        int target = instanceMode ? findApothBaseWithCapacity(apothDraft.profile, apothDraft.origSockets)
                : apothDraft.origSockets;
        if (target < 0) return;
        if (target == apothDraft.sockets && !apothDraft.socketsModified) return;
        pushDraftUndo();
        apothDraft.sockets = target;
        apothDraft.socketsModified = false;
        apothDraft.savedSocketRule = null;
        updateDraft();
        ClientRuleState.showToast("已还原插槽数");
    }

    private void stepApothRarity(int delta) {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem) return;
        List<RarityInfo> all = ApotheosisBridge.getAllRarities();
        if (all.isEmpty()) return;
        int cur = findRarityIndex(all, apothDraft.profile.rarityId);
        int nextIdx = cur < 0 ? (delta > 0 ? 0 : all.size() - 1) : Math.max(0, Math.min(all.size() - 1, cur + delta));
        String nextId = all.get(nextIdx).id();
        if (nextId.equalsIgnoreCase(apothDraft.profile.rarityId)) return;
        pushDraftUndo();
        apothDraft.profile.rarityId = nextId;
        updateDraft();
    }

    private void clearApothRarity() {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem || apothDraft.profile.rarityId.isEmpty()) return;
        pushDraftUndo();
        apothDraft.profile.rarityId = "";
        updateDraft();
        ClientRuleState.showToast("已清除稀有度");
    }

    private void openApothRarityDropdown() {
        if (!instanceMode || apothDraft == null || apothRarityBtnRect == null) return;
        List<RarityInfo> list = apothDraft.gemItem
                ? ApotheosisBridge.getSupportedRaritiesForGem(apothDraft.profile.gemItemId)
                : ApotheosisBridge.getAllRarities();
        List<SearchableDropdownOverlay.Option> opts = new ArrayList<>();
        if (!apothDraft.gemItem) {
            opts.add(new SearchableDropdownOverlay.Option("", "无稀有度", "", "", VaeTheme.TEXT_MUTED, "无 清除 clear none"));
        }
        for (RarityInfo r : list) {
            opts.add(new SearchableDropdownOverlay.Option(r.id(), r.displayName(), "", "", r.argb(), r.id() + " " + r.displayName()));
        }
        dropdown.open(apothRarityBtnRect.x(), apothRarityBtnRect.y(), apothRarityBtnRect.w(), apothRarityBtnRect.h(),
                vWidth, vHeight, false, "", opts, List.of(), "", apothDraft.profile.rarityId, picked -> {
                    if (apothDraft == null) return;
                    if (ApotheosisRuleData.normalizeKey(picked).equals(ApotheosisRuleData.normalizeKey(apothDraft.profile.rarityId))) return;
                    pushDraftUndo();
                    apothDraft.profile.rarityId = picked;
                    updateDraft();
                });
    }

    private void openApothAffixPickerForAdd() {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem) return;
        closeInlineBox(true);
        Set<String> existing = new LinkedHashSet<>();
        for (AffixEntry e : apothDraft.profile.affixes) {
            if (e.affixId != null) existing.add(e.affixId.toLowerCase(Locale.ROOT));
        }
        minecraft.setScreen(new ApotheosisAffixPickerModal(this, selectedStack, apothDraft.profile.rarityId,
                existing, true, 100, this::addDraftApothAffix, this::removeSessionAddedApothAffix));
    }

    private void addDraftApothAffix(AffixInfo info, float level) {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem || info == null) return;
        pushDraftUndo();
        float lv = ApotheosisRuleData.clampLevel(level);
        boolean updated = false;
        for (AffixEntry e : apothDraft.profile.affixes) {
            if (e.affixId.equalsIgnoreCase(info.id())) {
                e.level = lv;
                updated = true;
                break;
            }
        }
        if (!updated) {
            apothDraft.profile.affixes.add(new AffixEntry(info.id(), lv));
        }
        maybeUpgradeRarityForAffix(info.id());
        apothCollapsed = false;
        updateDraft();
    }

    private void removeSessionAddedApothAffix(String affixId) {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem || affixId == null) return;
        for (int i = 0; i < apothDraft.profile.affixes.size(); i++) {
            if (affixId.equalsIgnoreCase(apothDraft.profile.affixes.get(i).affixId)) {
                pushDraftUndo();
                apothDraft.profile.affixes.remove(i);
                updateDraft();
                return;
            }
        }
    }

    private void replaceDraftApothAffix(int index, AffixInfo info, float level) {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem || info == null
                || index < 0 || index >= apothDraft.profile.affixes.size()) return;
        pushDraftUndo();
        apothDraft.profile.affixes.set(index, new AffixEntry(info.id(), ApotheosisRuleData.clampLevel(level)));
        maybeUpgradeRarityForAffix(info.id());
        updateDraft();
    }

    private void maybeUpgradeRarityForAffix(String affixId) {
        if (apothDraft == null || apothDraft.gemItem) return;
        if (apothDraft.profile.rarityId.isEmpty()
                || !ApotheosisBridge.isAffixActiveAtRarity(selectedStack, apothDraft.profile.rarityId, affixId)) {
            String minReq = ApotheosisBridge.findMinSupportedRarityForAffix(selectedStack, affixId);
            if (minReq != null && !minReq.equalsIgnoreCase(apothDraft.profile.rarityId)) {
                apothDraft.profile.rarityId = minReq;
                ClientRuleState.showToast("已自动将装备稀有度提升至「" + ApotheosisBridge.getRarityDisplayName(minReq) + "」以使词条生效");
            }
        }
    }

    private void maxAllApothAffixRolls() {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem || apothDraft.profile.affixes.isEmpty()) return;
        boolean changed = false;
        for (AffixEntry e : apothDraft.profile.affixes) {
            if (ApotheosisRuleData.levelToPercent(e.level) < 100) {
                changed = true;
                break;
            }
        }
        if (!changed) return;
        pushDraftUndo();
        for (AffixEntry e : apothDraft.profile.affixes) {
            e.level = 1.0f;
        }
        updateDraft();
        ClientRuleState.showToast("已将全部神化词条品质拉满至 100%");
    }

    private void openApothGemPickerForAdd() {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem) return;
        if (apothDraft.profile.gems.size() >= ApotheosisRuleData.MAX_SOCKETS) {
            ClientRuleState.showToast("最多可镶嵌 " + ApotheosisRuleData.MAX_SOCKETS + " 颗宝石");
            return;
        }
        closeInlineBox(true);
        Set<String> uniqueInstalled = collectInstalledUniqueGemIds(-1);
        minecraft.setScreen(new ApotheosisGemPickerModal(this, selectedStack, true, true,
                uniqueInstalled, null, this::addDraftApothGem));
    }

    private void openApothGemPickerForGemItem() {
        if (!instanceMode || apothDraft == null || !apothDraft.gemItem) return;
        closeInlineBox(true);
        minecraft.setScreen(new ApotheosisGemPickerModal(this, selectedStack, false, false,
                Set.of(), apothDraft.profile.rarityId, (gemInfo, rarityId) -> {
            if (apothDraft == null) return false;
            pushDraftUndo();
            apothDraft.profile.gemItemId = gemInfo.id();
            apothDraft.profile.rarityId = ApotheosisBridge.clampGemRarityId(gemInfo.id(), rarityId);
            updateDraft();
            ClientRuleState.showToast("已更换为「" + ApotheosisBridge.getGemDisplayName(gemInfo.id(), apothDraft.profile.rarityId) + "」");
            return true;
        }));
    }

    private boolean addDraftApothGem(GemInfo info, String rarityId) {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem || info == null) return false;
        if (apothDraft.profile.gems.size() >= ApotheosisRuleData.MAX_SOCKETS) {
            ClientRuleState.showToast("最多可镶嵌 " + ApotheosisRuleData.MAX_SOCKETS + " 颗宝石");
            return false;
        }
        String clampedRarity = ApotheosisBridge.clampGemRarityId(info.id(), rarityId);
        ApotheosisRuleData candidate = apothDraft.profile.copy();
        candidate.gems.add(new GemSlotEntry(info.id(), clampedRarity, null));
        int base = findApothBaseWithCapacity(candidate, apothDraft.sockets);
        if (base < 0) {
            ClientRuleState.showToast("没有足够的有效孔位");
            return false;
        }
        pushDraftUndo();
        apothDraft.profile = candidate;
        boolean expanded = false;
        if (base != apothDraft.sockets) {
            apothDraft.sockets = base;
            apothDraft.socketsModified = true;
            apothDraft.savedSocketRule = null;
            expanded = true;
        }
        apothCollapsed = false;
        updateDraft();
        ClientRuleState.showToast("已镶嵌「" + ApotheosisBridge.getGemDisplayName(info.id(), clampedRarity) + "」"
                + (expanded ? "（已自动扩充至 " + apothDraft.sockets + " 孔）" : ""));
        return true;
    }

    private boolean replaceDraftApothGem(int index, GemInfo info, String rarityId) {
        if (!instanceMode || apothDraft == null || apothDraft.gemItem || info == null
                || index < 0 || index >= apothDraft.profile.gems.size()) return false;
        pushDraftUndo();
        String clampedRarity = ApotheosisBridge.clampGemRarityId(info.id(), rarityId);
        apothDraft.profile.gems.set(index, new GemSlotEntry(info.id(), clampedRarity, null));
        updateDraft();
        return true;
    }

    private Set<String> collectInstalledUniqueGemIds(int ignoreIndex) {
        Set<String> ids = new LinkedHashSet<>();
        if (apothDraft == null) return ids;
        for (int i = 0; i < apothDraft.profile.gems.size(); i++) {
            if (i == ignoreIndex) continue;
            GemSlotEntry g = apothDraft.profile.gems.get(i);
            if (g != null && g.gemId != null && !g.gemId.isBlank() && ApotheosisBridge.isGemUnique(g.gemId)) {
                ids.add(g.gemId.toLowerCase(Locale.ROOT));
            }
        }
        return ids;
    }

    private void stepGemItemPurity(int delta) {
        if (!instanceMode || apothDraft == null || !apothDraft.gemItem) return;
        List<RarityInfo> allowed = ApotheosisBridge.getSupportedRaritiesForGem(apothDraft.profile.gemItemId);
        if (allowed.isEmpty()) return;
        int cur = findRarityIndex(allowed, apothDraft.profile.rarityId);
        int next = cur < 0 ? (delta > 0 ? allowed.size() - 1 : 0) : Math.max(0, Math.min(allowed.size() - 1, cur + delta));
        String nextId = allowed.get(next).id();
        if (nextId.equalsIgnoreCase(apothDraft.profile.rarityId)) return;
        pushDraftUndo();
        apothDraft.profile.rarityId = nextId;
        updateDraft();
    }

    private void maxGemItemPurity() {
        if (!instanceMode || apothDraft == null || !apothDraft.gemItem) return;
        List<RarityInfo> allowed = ApotheosisBridge.getSupportedRaritiesForGem(apothDraft.profile.gemItemId);
        if (allowed.isEmpty()) return;
        String maxId = allowed.get(allowed.size() - 1).id();
        if (maxId.equalsIgnoreCase(apothDraft.profile.rarityId)) return;
        pushDraftUndo();
        apothDraft.profile.rarityId = maxId;
        updateDraft();
        ClientRuleState.showToast("已提升至最高纯度「" + ApotheosisBridge.getRarityDisplayName(maxId) + "」");
    }

    private void revertAllApoth() {
        if (apothDraft == null) return;
        if (apothDraft.countDiffs(instanceMode, loadedApothSig) == 0) return;
        pushDraftUndo();
        apothDraft.sockets = apothDraft.origSockets;
        apothDraft.socketsModified = false;
        apothDraft.savedSocketRule = null;
        if (instanceMode) {
            apothDraft.profile = apothDraft.origProfile.copy();
        }
        updateDraft();
        ClientRuleState.showToast("已还原全部神化改动");
    }

    private boolean dispatchApothAffixClick(ApothAffixHitZone z, double mx, double my) {
        if (!instanceMode || apothDraft == null || z.index < 0 || z.index >= apothDraft.profile.affixes.size()) return false;
        AffixEntry entry = apothDraft.profile.affixes.get(z.index);
        int cy = z.y + 21;
        int step = hasShiftDown() ? 10 : 5;

        if (VaeDrawHelper.hit(mx, my, z.delX, cy, z.delW, ROW_CONTROL_H)) {
            pushDraftUndo();
            apothDraft.profile.affixes.remove(z.index);
            updateDraft();
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.replaceX, cy, z.replaceW, ROW_CONTROL_H)) {
            Set<String> others = new LinkedHashSet<>();
            for (int i = 0; i < apothDraft.profile.affixes.size(); i++) {
                if (i != z.index && apothDraft.profile.affixes.get(i).affixId != null) {
                    others.add(apothDraft.profile.affixes.get(i).affixId.toLowerCase(Locale.ROOT));
                }
            }
            final int replaceIdx = z.index;
            int curPct = ApotheosisRuleData.levelToPercent(entry.level);
            minecraft.setScreen(new ApotheosisAffixPickerModal(this, selectedStack, apothDraft.profile.rarityId,
                    others, false, curPct, (info, lv) -> replaceDraftApothAffix(replaceIdx, info, lv), null));
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.valX, cy, z.valW, ROW_CONTROL_H)) {
            openInlineBox(InlineTargetKind.APOTH_AFFIX, z.index, z.valX, cy, z.valW, ROW_CONTROL_H,
                    String.valueOf(ApotheosisRuleData.levelToPercent(entry.level)));
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.minusX, cy, STEPPER_W, ROW_CONTROL_H)) {
            int nextPct = Math.max(0, ApotheosisRuleData.levelToPercent(entry.level) - step);
            if (nextPct != ApotheosisRuleData.levelToPercent(entry.level)) {
                pushDraftUndo();
                entry.level = ApotheosisRuleData.percentToLevel(nextPct);
                updateDraft();
            }
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.plusX, cy, STEPPER_W, ROW_CONTROL_H)) {
            int nextPct = Math.min(100, ApotheosisRuleData.levelToPercent(entry.level) + step);
            if (nextPct != ApotheosisRuleData.levelToPercent(entry.level)) {
                pushDraftUndo();
                entry.level = ApotheosisRuleData.percentToLevel(nextPct);
                updateDraft();
            }
            return true;
        }
        if (z.slW >= 24 && VaeDrawHelper.hit(mx, my, z.slX, cy, z.slW, ROW_CONTROL_H)) {
            pushDraftUndo();
            draggingApothAffixIndex = z.index;
            draggingSliderX = z.slX;
            draggingSliderW = z.slW;
            updateApothAffixFromSlider(entry, mx, z.slX, z.slW);
            return true;
        }
        return false;
    }

    private boolean dispatchApothAffixRightClick(ApothAffixHitZone z, double mx, double my) {
        if (!instanceMode || apothDraft == null || z.index < 0 || z.index >= apothDraft.profile.affixes.size()) return false;
        int cy = z.y + 21;
        if (!VaeDrawHelper.hit(mx, my, z.valX, cy, z.valW, ROW_CONTROL_H)) return false;
        AffixEntry entry = apothDraft.profile.affixes.get(z.index);
        int curPct = ApotheosisRuleData.levelToPercent(entry.level);
        if (curPct != 100) {
            pushDraftUndo();
            entry.level = 1.0f;
            updateDraft();
            ClientRuleState.showToast("已将词条品质拉满至 100%");
        }
        return true;
    }

    private void updateApothAffixFromSlider(AffixEntry entry, double mx, int slX, int slW) {
        double ratio = Math.max(0.0, Math.min(1.0, (mx - slX) / Math.max(1.0, slW)));
        int pct = (int) Math.round(ratio * 100.0);
        if (pct >= 98) pct = 100; // Gentle snap to 100% max roll
        else if (pct <= 2) pct = 0;
        entry.level = ApotheosisRuleData.percentToLevel(pct);
        updateDraft();
    }

    private boolean dispatchApothGemClick(ApothGemHitZone z, double mx, double my) {
        if (!instanceMode || apothDraft == null || z.index < 0 || z.index >= apothDraft.profile.gems.size()) return false;
        GemSlotEntry entry = apothDraft.profile.gems.get(z.index);
        int cy = z.y + 10;

        if (VaeDrawHelper.hit(mx, my, z.delX, cy, z.delW, ROW_CONTROL_H)) {
            pushDraftUndo();
            apothDraft.profile.gems.remove(z.index);
            updateDraft();
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, z.replaceX, cy, z.replaceW, ROW_CONTROL_H)) {
            final int replaceIdx = z.index;
            Set<String> uniques = collectInstalledUniqueGemIds(z.index);
            minecraft.setScreen(new ApotheosisGemPickerModal(this, selectedStack, true, false,
                    uniques, entry.rarityId, (info, rarityId) -> replaceDraftApothGem(replaceIdx, info, rarityId)));
            return true;
        }
        List<RarityInfo> allowed = ApotheosisBridge.getSupportedRaritiesForGem(entry.gemId);
        int curIdx = findRarityIndex(allowed, entry.rarityId);
        if (VaeDrawHelper.hit(mx, my, z.prevX, cy, STEPPER_W, ROW_CONTROL_H) && curIdx > 0) {
            pushDraftUndo();
            entry.rarityId = allowed.get(curIdx - 1).id();
            updateDraft();
            return true;
        }
        if ((VaeDrawHelper.hit(mx, my, z.nextX, cy, STEPPER_W, ROW_CONTROL_H)
                || VaeDrawHelper.hit(mx, my, z.purX, cy, z.purW, ROW_CONTROL_H))
                && !allowed.isEmpty()) {
            int nextIdx = curIdx < 0 ? allowed.size() - 1
                    : (curIdx < allowed.size() - 1 ? curIdx + 1 : 0);
            if (VaeDrawHelper.hit(mx, my, z.nextX, cy, STEPPER_W, ROW_CONTROL_H) && curIdx >= allowed.size() - 1) {
                return true;
            }
            pushDraftUndo();
            entry.rarityId = allowed.get(nextIdx).id();
            updateDraft();
            return true;
        }
        return false;
    }

    private boolean dispatchApothGemRightClick(ApothGemHitZone z, double mx, double my) {
        if (!instanceMode || apothDraft == null || z.index < 0 || z.index >= apothDraft.profile.gems.size()) return false;
        int cy = z.y + 10;
        if (!VaeDrawHelper.hit(mx, my, z.purX, cy, z.purW, ROW_CONTROL_H)) return false;
        GemSlotEntry entry = apothDraft.profile.gems.get(z.index);
        List<RarityInfo> allowed = ApotheosisBridge.getSupportedRaritiesForGem(entry.gemId);
        if (allowed.isEmpty()) return false;
        String maxId = allowed.get(allowed.size() - 1).id();
        if (!maxId.equalsIgnoreCase(entry.rarityId)) {
            pushDraftUndo();
            entry.rarityId = maxId;
            updateDraft();
            ClientRuleState.showToast("已将宝石纯度升至最高「" + ApotheosisBridge.getRarityDisplayName(maxId) + "」");
        }
        return true;
    }

    @Override
    protected boolean mouseScrolledScaled(double mx, double my, double delta) {
        int dir = (int) -Math.signum(delta);
        if (confirmation != null) return true;
        if (dropdown.isOpen()) return dropdown.mouseScrolled(mx, my, delta);
        if (workspace == Workspace.BATCH) return batchStudio.mouseScrolled(mx, my, delta) || super.mouseScrolledScaled(mx, my, delta);
        if (workspace == Workspace.LEDGER) return ruleLedger.mouseScrolled(mx, my, delta) || super.mouseScrolledScaled(mx, my, delta);

        if (presetDropdownOpen) {
            presetScroll = Math.max(0, presetScroll + dir);
            return true;
        }
        if (settingsOpen || scaleMenuOpen) return true;
        if (showLibrary && VaeDrawHelper.hit(mx, my, leftX, bodyY, leftW, bodyH)) {
            itemScroll = Math.max(0, itemScroll + dir * 2);
            libraryButtons.clear();
            return true;
        }
        if (showRightPanel && VaeDrawHelper.hit(mx, my, rightX, bodyY, rightW, bodyH)) {
            analysis.scroll(dir * 2);
            return true;
        }
        if (showEditor && VaeDrawHelper.hit(mx, my, centerX, bodyY, centerW, bodyH)) {
            closeInlineBox(true);
            editorScroll = Math.max(0, editorScroll + dir);
            activeRowZones.clear();
            activeEnchantZones.clear();
            activeSpellZones.clear();
            activeApothAffixZones.clear();
            activeApothGemZones.clear();
            headerButtons.clear();
            return true;
        }
        return super.mouseScrolledScaled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (confirmation != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) confirmation = null;
            return true;
        }
        if (dropdown.isOpen()) {
            return dropdown.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && (settingsOpen || presetDropdownOpen || scaleMenuOpen)) {
            settingsOpen = false;
            presetDropdownOpen = false;
            scaleMenuOpen = false;
            return true;
        }
        if (workspace == Workspace.BATCH) {
            if (batchStudio.keyPressed(keyCode, scanCode, modifiers)) return true;
            if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Z) {
                requestUndo(false);
                return true;
            }
            if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Y) {
                requestUndo(true);
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (workspace == Workspace.LEDGER) {
            if (ruleLedger.keyPressed(keyCode, scanCode, modifiers)) return true;
            if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Z) {
                requestUndo(false);
                return true;
            }
            if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Y) {
                requestUndo(true);
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        if (keyCode == GLFW.GLFW_KEY_ESCAPE && narrowView != EditorNarrowView.EDITOR) {
            narrowView = EditorNarrowView.EDITOR;
            computeLayout();
            return true;
        }
        if (inlineNumberBox != null) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                closeInlineBox(true);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closeInlineBox(false);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_TAB) {
                jumpInlineBox(hasShiftDown() ? -1 : 1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP) {
                stepInlineBoxValue(1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                stepInlineBoxValue(-1);
                return true;
            }
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Z && inlineNumberBox == null && getFocused() != itemSearchBox) {
            requestUndo(false);
            return true;
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Y && inlineNumberBox == null && getFocused() != itemSearchBox) {
            requestUndo(true);
            return true;
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_S) {
            saveChanges();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (dropdown.isOpen()) return dropdown.charTyped(codePoint, modifiers);
        if (confirmation != null || settingsOpen || presetDropdownOpen || scaleMenuOpen) return true;
        if (workspace == Workspace.BATCH) return batchStudio.charTyped(codePoint, modifiers) || super.charTyped(codePoint, modifiers);
        if (workspace == Workspace.LEDGER) return ruleLedger.charTyped(codePoint, modifiers) || super.charTyped(codePoint, modifiers);
        return super.charTyped(codePoint, modifiers);
    }

    // ==================== Embedded Host Callbacks ====================

    @Override
    public Screen asScreen() {
        return this;
    }

    @Override
    public int screenWidth() {
        return vWidth;
    }

    @Override
    public int screenHeight() {
        return vHeight;
    }

    @Override
    public void onBatchSubmitted(String ruleId, boolean wasEditing) {
        ruleLedger.focusBatchRule(ruleId);
        switchWorkspace(Workspace.LEDGER);
    }

    @Override
    public void onCancelEdit() {
        switchWorkspace(Workspace.LEDGER);
    }

    @Override
    public void openBatchForNew() {
        batchStudio.resetDraft(null);
        switchWorkspace(Workspace.BATCH);
    }

    @Override
    public void openBatchForEdit(BatchRule rule) {
        batchStudio.resetDraft(rule);
        switchWorkspace(Workspace.BATCH);
    }

    @Override
    public void openItemInEditor(Item item) {
        if (item == null) return;
        if (item == selectedStack.getItem() && !instanceMode) {
            switchWorkspace(Workspace.EDITOR);
            return;
        }
        ItemStack stack = new ItemStack(item);
        changeTarget("切换编辑物品", () -> {
            selectItem(stack, -999, "", -1, null);
            switchWorkspace(Workspace.EDITOR);
        });
    }

    @Override
    @Nullable
    public String currentEditorItemName() {
        return selectedStack.isEmpty() ? null : selectedStack.getHoverName().getString();
    }

    @Override
    public void applyPresetToCurrentItem(RulePreset preset) {
        switchWorkspace(Workspace.EDITOR);
        applyPreset(preset);
    }

    // ==================== Formatting & Helpers ====================

    private String buildAttrDiffText(EditableAttrRow row) {
        if (row.removed) {
            return formatValueForSemantic(row.semantic, row.baselineDisplayValue, row.operation, false);
        }
        if (row.isPureAddition || !row.isBaseline) {
            return formatRowDisplay(row);
        }
        double diff = row.currentValue - row.baselineDisplayValue;
        if (!row.modifiedByUser && Math.abs(diff) < 0.0001) {
            return formatRowDisplay(row);
        }
        String baseStr = formatValueForSemantic(row.semantic, row.baselineDisplayValue, row.operation, false);
        String curStr = formatRowDisplay(row);
        if (Math.abs(diff) < 0.0001) return curStr;
        String deltaStr;
        if (row.semantic.playerBaseOffset() != 0.0 && row.operation == AttributeOperationMode.ADDITION) {
            deltaStr = (diff > 0 ? "+" : "") + AttributeSemantic.formatCompact(diff);
        } else {
            deltaStr = row.semantic.formatValue(diff, row.operation, true);
        }
        return baseStr + " → " + curStr + " (" + deltaStr + ")";
    }

    private int buildAttrDiffColor(EditableAttrRow row) {
        if (row.removed) return VaeTheme.TEXT_MUTED;
        if (row.isPureAddition) {
            boolean good = row.semantic.higherIsBetter() ? row.currentValue >= 0 : row.currentValue <= 0;
            return good ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_RED;
        }
        double diff = row.currentValue - row.baselineDisplayValue;
        if (Math.abs(diff) < 0.0001) return VaeTheme.TEXT_MUTED;
        boolean good = row.semantic.higherIsBetter() ? diff > 0 : diff < 0;
        return good ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_RED;
    }

    private static String formatValueForSemantic(AttributeSemantic sem, double value, AttributeOperationMode op, boolean signed) {
        if (sem.playerBaseOffset() != 0.0 && op == AttributeOperationMode.ADDITION) {
            return AttributeSemantic.formatCompact(value);
        }
        return sem.formatValue(value, op, signed);
    }

    private String formatRowDisplay(EditableAttrRow row) {
        if (row.semantic.playerBaseOffset() != 0.0 && row.operation == AttributeOperationMode.ADDITION) {
            return AttributeSemantic.formatCompact(row.currentValue);
        }
        return row.semantic.formatValue(row.currentValue, row.operation, !row.isBaseline);
    }

    private String formatRawInputNumber(EditableAttrRow row) {
        if (row.semantic.playerBaseOffset() != 0.0 && row.operation == AttributeOperationMode.ADDITION) {
            return AttributeSemantic.formatCompact(row.currentValue);
        }
        if (row.semantic.showsAsPercent(row.operation)) {
            return AttributeSemantic.formatCompact(row.semantic.toDisplayValue(row.currentValue, row.operation));
        }
        return AttributeSemantic.formatCompact(row.currentValue);
    }

    private void iconRowButton(GuiGraphics gg, int x, int y, int w, VaeIcon icon, VaeDrawHelper.ButtonTone tone, int fg,
                               int mx, int my, List<String> tip, String help) {
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, ROW_CONTROL_H);
        boolean enabled = fg != VaeTheme.TEXT_DISABLED;
        VaeDrawHelper.drawIconButton(gg, x, y, w, ROW_CONTROL_H, icon, 10, tone, fg, hovered, enabled);
        if (hovered && help != null && !help.isBlank()) tip.add(help);
    }

    private void rowButton(GuiGraphics gg, int x, int y, int w, String label, int color, int mx, int my) {
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, ROW_CONTROL_H);
        if ("+".equals(label) || "−".equals(label)) {
            VaeDrawHelper.drawIconButton(gg, x, y, w, ROW_CONTROL_H,
                    "+".equals(label) ? VaeIcon.ADD : VaeIcon.MINUS, 9,
                    VaeDrawHelper.ButtonTone.STONE, color, hovered, true);
            return;
        }
        VaeDrawHelper.drawButton(gg, x, y, w, ROW_CONTROL_H, label,
                VaeDrawHelper.ButtonTone.STONE, color, hovered, true);
    }

    private void action(GuiGraphics gg, List<ButtonRect> hits, String id, int x, int y, int w, int h,
                        String label, @Nullable VaeIcon icon, VaeDrawHelper.ButtonTone tone, int color, boolean enabled,
                        int mx, int my, List<String> tip, @Nullable String help) {
        ButtonRect button = new ButtonRect(id, x, y, w, h);
        boolean hovered = button.hit(mx, my);
        if (enabled) hits.add(button);
        if (hovered && help != null && !help.isBlank()) tip.add(help);
        if (icon == null) {
            VaeDrawHelper.drawButton(gg, x, y, w, h, label, tone, color, hovered, enabled);
        } else if (label.isEmpty()) {
            VaeDrawHelper.drawIconButton(gg, x, y, w, h, icon, 11, tone, color, hovered, enabled);
        } else {
            VaeDrawHelper.drawIconLabelButton(gg, x, y, w, h, icon, label, tone, color, hovered, enabled);
        }
    }

    @Nullable
    private ButtonRect hitButton(List<ButtonRect> buttons, double mx, double my) {
        for (ButtonRect button : buttons) {
            if (button.hit(mx, my)) return button;
        }
        return null;
    }

    private List<RulePreset> getAllPresets() {
        List<RulePreset> all = new ArrayList<>(VaeRuleSet.getBuiltInPresets());
        all.addAll(RuleEngine.getInstance().getRuleSet().customPresets);
        return all;
    }

    private void openModDropdown() {
        if (modBtnRect == null) return;
        Map<String, Integer> contextualCounts = computeContextualModCounts();
        List<SearchableDropdownOverlay.Option> options = VaeModMeta.buildModOptions(contextualCounts, "全部模组", true);
        dropdown.open(modBtnRect.x(), modBtnRect.y(), modBtnRect.w(), modBtnRect.h(), vWidth, vHeight,
                true, "搜索模组…", options, List.of(), "", activeModFilter, picked -> {
                    activeModFilter = picked;
                    itemScroll = 0;
                    refreshBrowserEntries();
                });
    }

    private Map<String, Integer> computeContextualModCounts() {
        RuleEngine engine = RuleEngine.getInstance();
        LocalPlayer player = Minecraft.getInstance().player;
        List<BrowserFilterLogic.FilterableMeta> candidates = new ArrayList<>();

        if (sourceScope == BrowserFilterLogic.SourceScope.MY_GEAR) {
            List<BrowserItem> equipped = new ArrayList<>();
            List<BrowserItem> bag = new ArrayList<>();
            collectPlayerGear(player, equipped, bag);
            for (BrowserItem item : equipped) {
                addLiveMeta(engine, candidates, item.stack());
            }
            for (BrowserItem item : bag) {
                addLiveMeta(engine, candidates, item.stack());
            }
        } else {
            if (modifyFilter == BrowserFilterLogic.ModifyFilter.MODIFIED) {
                for (BrowserItem item : collectPlayerInstanceModified(player)) {
                    addLiveMeta(engine, candidates, item.stack());
                }
            }
            for (Item item : ForgeRegistries.ITEMS.getValues()) {
                if (item == Items.AIR) continue;
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                if (id == null) continue;
                boolean modified = engine.isItemModified(item);
                if (!BrowserFilterLogic.matchesModifyStatus(modifyFilter, modified)) continue;
                Set<String> cats = getCatalogCategories(item);
                candidates.add(new BrowserFilterLogic.FilterableMeta(id.getNamespace(), cats, modified));
            }
        }

        return BrowserFilterLogic.buildContextualModCounts(candidates, modifyFilter, activeCategory, activeModFilter);
    }

    private void addLiveMeta(RuleEngine engine, List<BrowserFilterLogic.FilterableMeta> out, ItemStack stack) {
        if (stack.isEmpty()) return;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return;
        out.add(new BrowserFilterLogic.FilterableMeta(
                id.getNamespace(),
                ItemClassifier.classifyBase(stack),
                isLiveStackModified(engine, stack)));
    }

    private void openSlotDropdown() {
        if (slotBtnRect == null) return;
        SlotTarget defaultSlot = ItemClassifier.resolveDefaultSlot(selectedStack);
        List<SearchableDropdownOverlay.Option> primary = new ArrayList<>();
        List<SearchableDropdownOverlay.Option> secondary = new ArrayList<>();
        for (SlotTarget slot : availableSlots) {
            boolean valid = ItemClassifier.isSlotNaturallyValid(selectedStack, slot);
            boolean isDef = slot.equals(defaultSlot);
            String badge = isDef ? "默认" : (valid ? "" : "非常规");
            int accent = isDef ? VaeTheme.ACCENT_GREEN : (valid ? VaeTheme.BRASS_TEXT : VaeTheme.ACCENT_GOLD);
            var opt = new SearchableDropdownOverlay.Option(
                    slot.getId(), slot.getDisplayName(), "", badge, accent, slot.getId() + " " + slot.getDisplayName());
            if (valid) primary.add(opt);
            else secondary.add(opt);
        }
        dropdown.open(slotBtnRect.x(), slotBtnRect.y(), slotBtnRect.w(), slotBtnRect.h(), vWidth, vHeight,
                false, "", primary, secondary, "其他非常规位置", activeSlot.getId(), picked -> {
                    SlotTarget next = SlotTarget.parse(picked);
                    if (next.equals(activeSlot)) return;
                    changeTarget("切换生效槽位", () -> {
                        activeSlot = next;
                        editorScroll = 0;
                        reloadEditorRows();
                    });
                });
    }

    @Override
    public void onClose() {
        closeInlineBox(true);
        changeTarget("关闭属性工作台", () -> {
            ClientRuleState.setOnSyncListener(null);
            super.onClose();
        });
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private enum Workspace { EDITOR, BATCH, LEDGER }

    private enum EditorNarrowView { EDITOR, LIBRARY, INSPECTOR }

    private enum EditorSection { ALL, ATTRS, ENCHANTS, APOTHEOSIS, SPELLS, NBT }

    private enum InlineTargetKind { NONE, ATTR, ENCHANT, APOTH_AFFIX, NBT }

    private enum LineType {
        ATTR_GROUP, ATTR_ROW,
        ENCHANT_HEADER, ENCHANT_EMPTY, ENCHANT_INSTANCE_HINT, ENCHANT_ROW,
        APOTH_HEADER, APOTH_GEM_ITEM_PANEL, APOTH_SOCKET_BAR, APOTH_INSTANCE_HINT, APOTH_RARITY_BAR,
        APOTH_AFFIX_SUBHEADER, APOTH_AFFIX_EMPTY, APOTH_AFFIX_ROW,
        APOTH_GEM_SUBHEADER, APOTH_GEM_EMPTY, APOTH_GEM_ROW,
        SPELL_HEADER, SPELL_CONTROLS, SPELL_ROW, SPELL_EMPTY,
        NBT_GROUP, NBT_ROW
    }

    private record ButtonRect(String id, int x, int y, int w, int h) {
        boolean hit(double mx, double my) {
            return VaeDrawHelper.hit(mx, my, x, y, w, h);
        }
    }

    private record RowHitZone(boolean isNbt, int index, int x, int y, int w, int h,
                              int revertX, int revertW, int delX, int delW,
                              int opX, int opW, int plusX, int valX, int valW, int minusX, int slX, int slW) {
    }

    private record EnchantRowHitZone(int index, int x, int y, int w, int h,
                                     int minusX, int lvX, int lvW, int plusX,
                                     int replaceX, int replaceW, int delX, int delW) {
    }

    private record SpellRowHitZone(int index, int x, int y, int w, int h,
                                   int minusX, int plusX,
                                   int replaceX, int replaceW, int delX, int delW) {
    }

    private record ApothAffixHitZone(int index, int x, int y, int w, int h,
                                     int slX, int slW, int minusX, int valX, int valW, int plusX,
                                     int replaceX, int replaceW, int delX, int delW) {
    }

    private record ApothGemHitZone(int index, int x, int y, int w, int h,
                                   int prevX, int purX, int purW, int nextX,
                                   int replaceX, int replaceW, int delX, int delW) {
    }

    private record BrowserItem(ItemStack stack, int slot, String curioSlotId, int curioSlotIndex,
                               @Nullable SlotTarget preferredSlot, String badge) {}

    private record BrowserEntry(@Nullable String headerLabel, @Nullable BrowserItem item) {
        static BrowserEntry header(String label) {
            return new BrowserEntry(label, null);
        }

        static BrowserEntry item(BrowserItem item) {
            return new BrowserEntry(null, item);
        }

        int height() {
            return headerLabel != null ? SECTION_ROW : ITEM_ROW;
        }
    }

    private record Confirmation(String title, String message, String acceptLabel, String cancelLabel,
                                Runnable accepted, @Nullable Runnable saveAndContinue) {}

    private record RowState(double value, AttributeOperationMode operation, boolean modified, boolean flag) {}

    private record DraftSnapshot(List<EditableAttrRow> attrs, List<EditableNbtRow> nbts,
                                 @Nullable EditableSpellDraft spells, @Nullable EditableEnchantDraft enchants,
                                 @Nullable EditableApothDraft apoth) {}

    private record EditorLine(LineType type, @Nullable AttributeCategory group, int index, int count) {
        int height() {
            return switch (type) {
                case ATTR_GROUP, NBT_GROUP, APOTH_AFFIX_SUBHEADER, APOTH_GEM_SUBHEADER -> 22;
                case ENCHANT_HEADER, APOTH_HEADER, SPELL_HEADER -> 24;
                case SPELL_CONTROLS, APOTH_SOCKET_BAR, APOTH_RARITY_BAR, APOTH_AFFIX_EMPTY, APOTH_GEM_EMPTY -> 26;
                case ENCHANT_EMPTY, SPELL_EMPTY -> 28;
                case ENCHANT_INSTANCE_HINT, APOTH_INSTANCE_HINT -> 34;
                case ENCHANT_ROW, SPELL_ROW -> 36;
                case APOTH_GEM_ROW -> 38;
                case APOTH_AFFIX_ROW -> 44;
                case ATTR_ROW, NBT_ROW -> EDITOR_ROW;
                case APOTH_GEM_ITEM_PANEL -> 56;
            };
        }
    }

    static class EditableApothDraft {
        boolean gemItem;
        String lootCategoryName = "";
        int origSockets;
        int sockets;

        int origEffectiveSockets;
        int effectiveSockets;
        String capacityKey = "";
        boolean socketsModified;
        @Nullable NbtPropertyRule savedSocketRule;
        ApotheosisRuleData origProfile = new ApotheosisRuleData();
        ApotheosisRuleData profile = new ApotheosisRuleData();

        static EditableApothDraft fromState(EquipmentState state, @Nullable NbtPropertyRule savedSocketRule) {
            EditableApothDraft d = new EditableApothDraft();
            d.gemItem = state.gemItem();
            d.lootCategoryName = state.lootCategoryName();
            d.origSockets = state.baseSockets();

            d.origEffectiveSockets = state.effectiveSockets();
            d.effectiveSockets = d.origEffectiveSockets;
            d.origProfile = state.profile().copy();
            d.profile = state.profile().copy();
            if (savedSocketRule != null && !d.gemItem) {
                d.savedSocketRule = savedSocketRule.copy();
                d.socketsModified = true;
                double computed = switch (savedSocketRule.mode) {
                    case "ADD" -> d.origSockets + savedSocketRule.numericValue;
                    case "SCALE" -> d.origSockets * savedSocketRule.numericValue;
                    default -> savedSocketRule.numericValue;
                };
                d.sockets = ApotheosisRuleData.clampSockets((int) Math.round(computed));
            } else {
                d.sockets = d.origSockets;
                d.socketsModified = false;
            }
            return d;
        }

        boolean hasProfileDiff() {
            return ApotheosisRuleData.countProfileDiffs(origProfile, profile) > 0;
        }

        // In global mode socketsModified is explicit rule intent, independent of the probe value.
        void setSocketTarget(int value, boolean instanceMode) {
            sockets = value;
            socketsModified = !instanceMode || value != origSockets;
            savedSocketRule = null;
        }

        boolean hasExplicitSet(int value) {
            return socketsModified && (savedSocketRule == null
                    || ("SET".equals(savedSocketRule.mode) && savedSocketRule.numericValue == value));
        }

        boolean shouldEmitSocketsRule(boolean instanceMode) {
            if (gemItem) return false;
            return instanceMode ? (sockets != origSockets) : (socketsModified || sockets != origSockets);
        }

        NbtPropertyRule toSocketsRule(boolean instanceMode) {
            if (!instanceMode && savedSocketRule != null) {
                return savedSocketRule.copy();
            }
            return NbtPropertyRule.setNumber(ApotheosisCompatAdapter.ADAPTER_ID, ApotheosisCompatAdapter.PROP_SOCKETS, sockets);
        }

        NbtPropertyRule toProfileRule() {
            return NbtPropertyRule.setString(ApotheosisCompatAdapter.ADAPTER_ID, ApotheosisCompatAdapter.PROP_PROFILE, profile.toJson());
        }

        String signature(boolean instanceMode) {
            StringBuilder sb = new StringBuilder();
            sb.append(gemItem ? "G" : "E").append('|').append(sockets).append('|').append(socketsModified);
            if (!instanceMode && savedSocketRule != null && !"SET".equals(savedSocketRule.mode)) {
                sb.append('|').append(savedSocketRule.mode).append(':').append(savedSocketRule.numericValue);
            }
            if (instanceMode) {
                sb.append('|').append(profile.signature());
            }
            return sb.toString();
        }

        int countDiffs(boolean instanceMode, String loadedSig) {
            if (Objects.equals(loadedSig, signature(instanceMode))) return 0;
            int diffs = 0;
            if (!gemItem && (sockets != origSockets || (!instanceMode && socketsModified))) diffs++;
            if (instanceMode) diffs += ApotheosisRuleData.countProfileDiffs(origProfile, profile);
            return Math.max(1, diffs);
        }

        EditableApothDraft copy() {
            EditableApothDraft c = new EditableApothDraft();
            c.gemItem = gemItem;
            c.lootCategoryName = lootCategoryName;
            c.origSockets = origSockets;
            c.sockets = sockets;

            c.origEffectiveSockets = origEffectiveSockets;
            c.effectiveSockets = effectiveSockets;
            c.capacityKey = capacityKey;
            c.socketsModified = socketsModified;
            c.savedSocketRule = savedSocketRule != null ? savedSocketRule.copy() : null;
            c.origProfile = origProfile.copy();
            c.profile = profile.copy();
            return c;
        }
    }

    private static class EditableEnchantDraft {
        final List<EnchantmentEntry> entries = new ArrayList<>();

        static EditableEnchantDraft fromEntries(List<EnchantmentEntry> source) {
            EditableEnchantDraft d = new EditableEnchantDraft();
            if (source != null) {
                for (EnchantmentEntry e : source) {
                    if (e != null && e.enchantmentId != null && !e.enchantmentId.isBlank()) {
                        d.entries.add(e.copy());
                    }
                }
            }
            return d;
        }

        NbtPropertyRule toRule() {
            EnchantmentRuleData data = EnchantmentRuleData.of(entries);
            return NbtPropertyRule.setString(
                    EnchantmentCompatAdapter.ADAPTER_ID,
                    EnchantmentCompatAdapter.PROP_ENCHANTMENTS,
                    data.toJson());
        }

        EditableEnchantDraft copy() {
            return fromEntries(entries);
        }
    }

    private static class EditableSpellDraft {
        boolean present;
        int maxSpells = 1;
        boolean spellWheel = true;
        boolean mustEquip = false;
        boolean improved = false;
        boolean modified = false;
        final List<SpellEntry> spells = new ArrayList<>();

        static EditableSpellDraft fromState(SpellContainerState state, boolean modified) {
            EditableSpellDraft d = new EditableSpellDraft();
            d.present = state.present();
            d.maxSpells = Math.max(1, state.maxSpells());
            d.spellWheel = state.spellWheel();
            d.mustEquip = state.mustEquip();
            d.improved = state.improved();
            d.modified = modified;
            for (SpellEntry e : state.spells()) d.spells.add(e.copy());
            return d;
        }

        SpellContainerState toState() {
            List<SpellEntry> copy = new ArrayList<>(spells.size());
            for (SpellEntry e : spells) copy.add(e.copy());
            return new SpellContainerState(present, maxSpells, spellWheel, mustEquip, improved, copy);
        }

        NbtPropertyRule toRule(boolean innate) {
            boolean clear = !present || (!innate && spells.isEmpty());
            List<SpellEntry> lockedSpells = new ArrayList<>(spells.size());
            if (!clear) {
                for (int i = 0; i < spells.size(); i++) {
                    SpellEntry e = spells.get(i);
                    lockedSpells.add(new SpellEntry(i, e.spellId, e.level, true));
                }
            }
            SpellBindingRuleData data = SpellBindingRuleData.setContainer(
                    maxSpells, spellWheel, mustEquip, improved, clear, lockedSpells);
            return NbtPropertyRule.setString(
                    IronsSpellbooksCompatAdapter.ADAPTER_ID,
                    IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS,
                    data.toJson());
        }

        String signature() {
            StringBuilder sb = new StringBuilder();
            sb.append(modified).append('|').append(present).append('|')
                    .append(maxSpells).append('|').append(spellWheel).append('|')
                    .append(mustEquip).append('|').append(improved);
            for (SpellEntry e : spells) {
                sb.append(';').append(e.spellId).append(':').append(e.level).append(':').append(e.locked);
            }
            return sb.toString();
        }

        EditableSpellDraft copy() {
            EditableSpellDraft c = new EditableSpellDraft();
            c.present = present;
            c.maxSpells = maxSpells;
            c.spellWheel = spellWheel;
            c.mustEquip = mustEquip;
            c.improved = improved;
            c.modified = modified;
            for (SpellEntry e : spells) c.spells.add(e.copy());
            return c;
        }
    }

    private static class EditableAttrRow {
        String attributeId;
        AttributeSemantic semantic;
        boolean isBaseline;
        boolean isPureAddition;
        boolean modifiedByUser;
        boolean fromBatchOnly;
        boolean removed;
        double baselineDisplayValue;
        double currentValue;
        AttributeOperationMode operation = AttributeOperationMode.ADDITION;
        List<String> traces = List.of();
        @Nullable
        String governingBatchId;

        EditableAttrRow copy() {
            EditableAttrRow c = new EditableAttrRow();
            c.attributeId = attributeId;
            c.semantic = semantic;
            c.isBaseline = isBaseline;
            c.isPureAddition = isPureAddition;
            c.modifiedByUser = modifiedByUser;
            c.fromBatchOnly = fromBatchOnly;
            c.removed = removed;
            c.baselineDisplayValue = baselineDisplayValue;
            c.currentValue = currentValue;
            c.operation = operation;
            c.traces = traces;
            c.governingBatchId = governingBatchId;
            return c;
        }
    }

    private static class EditableNbtRow {
        NbtPropertyDef def;
        @Nullable NbtPropertyRule savedRule;
        double origNum;
        double numValue;
        boolean origBool;
        boolean boolValue;
        boolean modified;

        String stateKey() {
            return "nbt/" + def.adapterId() + "/" + def.key();
        }

        RowState state() {
            return new RowState(numValue, null, modified, boolValue);
        }

        EditableNbtRow copy() {
            EditableNbtRow c = new EditableNbtRow();
            c.def = def;
            c.savedRule = savedRule != null ? savedRule.copy() : null;
            c.origNum = origNum;
            c.numValue = numValue;
            c.origBool = origBool;
            c.boolValue = boolValue;
            c.modified = modified;
            return c;
        }
    }
}
