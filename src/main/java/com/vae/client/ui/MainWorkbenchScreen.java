package com.vae.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.vae.client.ClientRuleState;
import com.vae.compat.CompatManager;
import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.NbtPropertyDef;
import com.vae.compat.curios.CuriosBridge;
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

public class MainWorkbenchScreen extends ScaledVaeScreen {
    private static final int GAP = 8;
    private static final int ITEM_ROW = 30;
    private static final int EDITOR_ROW = 48;
    private static final int ROW_CONTROLS_Y = 23;
    private static final int ROW_CONTROL_H = 17;
    private static final int STEPPER_W = 16;
    private static final long SYNC_TIMEOUT_MS = 5000;
    private static final int MAX_DRAFT_UNDO = 40;
    private static final String[] MULTIPLIERS = {"0.5", "0.8", "1.25", "1.5", "2"};
    private static final String[][] ITEM_CATEGORIES = {
            {ItemClassifier.CAT_ALL, "全部"}, {ItemClassifier.CAT_MELEE_ALL, "近战"},
            {ItemClassifier.CAT_RANGED_MAGIC, "法术"}, {ItemClassifier.CAT_ARMOR_ALL, "护甲"},
            {ItemClassifier.CAT_CURIOS_ALL, "饰品"}, {ItemClassifier.CAT_TOOLS, "工具"},
            {ItemClassifier.CAT_COMPAT_SPECIAL, "特色"}, {ItemClassifier.CAT_MODIFIED, "已改"}
    };

    private boolean compactMode;
    private boolean instanceMode;
    private boolean advancedMode;
    private boolean libraryOpen;
    private boolean analysisOpen = true;
    private View view = View.EDITOR;
    private boolean moreOpen;
    private Confirmation confirmation;
    private boolean itemTooltip;
    private boolean initialized;
    private List<String> lastTooltip = List.of();
    private long tooltipSince;

    private int boundInventorySlot = -999;
    private String boundCurioSlotId = "";
    private int boundCurioSlotIndex = -1;
    private ItemStack selectedStack = new ItemStack(Items.DIAMOND_SWORD);
    private String selectedItemId = "minecraft:diamond_sword";
    private SlotTarget activeSlot = SlotTarget.parse("vanilla:mainhand");
    private List<SlotTarget> availableSlots = List.of();

    // Left browser state
    private VaeEditBox itemSearchBox;
    private String activeCategory = ItemClassifier.CAT_MELEE_ALL;
    private String activeModFilter = "";
    private boolean onlyInventoryFilter = false;
    private final Map<String, Integer> modItemCounts = new LinkedHashMap<>();
    private List<BrowserItem> filteredItems = List.of();
    private int itemScroll = 0;

    // Center editor draft state
    private final List<EditableAttrRow> attrRows = new ArrayList<>();
    private final List<EditableNbtRow> nbtRows = new ArrayList<>();
    @Nullable
    private SpellContainerState origSpellState;
    @Nullable
    private EditableSpellDraft spellDraft;
    private String loadedSpellSig = "";
    private List<NbtPropertyRule> savedRawIronsRules = List.of();
    private boolean spellsCollapsed = false;
    private final Deque<DraftSnapshot> draftUndo = new ArrayDeque<>();
    private final Deque<DraftSnapshot> draftRedo = new ArrayDeque<>();
    private DraftSnapshot baselineDraftSnapshot;

    private int editorScroll = 0;
    private final VaeScrollbar libraryScrollbar = new VaeScrollbar();
    private final VaeScrollbar editorScrollbar = new VaeScrollbar();
    private final VaeScrollbar presetScrollbar = new VaeScrollbar();
    private int draggingRowIndex = -1;
    private int draggingNbtIndex = -1;
    private int draggingSliderX = 0;
    private int draggingSliderW = 80;

    @Nullable
    private EditBox inlineNumberBox;
    private int inlineRowIndex = -1;

    private boolean presetDropdownOpen = false;
    private int presetScroll;
    private int draftChanges;
    private String awaitingSave;
    private long saveStarted;
    private Map<String, RowState> loadedRows = Map.of();
    private final Set<AttributeCategory> collapsedGroups = EnumSet.noneOf(AttributeCategory.class);
    private boolean nbtCollapsed;
    private final List<EditorLine> editorLines = new ArrayList<>();
    private final WorkbenchAnalysis analysis = new WorkbenchAnalysis();
    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();

    private int winX, winY, winW, winH;
    private int leftX, leftW, centerX, centerW, rightX, rightW, bodyY, bodyH;
    private boolean showLibrary;
    private boolean showRightPanel;
    private boolean showEditor;
    private int libraryListY, libraryListH, editorListTop, editorListBottom;
    private ButtonRect modBtnRect;
    private ButtonRect slotBtnRect;

    private final List<ButtonRect> topButtons = new ArrayList<>();
    private final List<ButtonRect> bottomButtons = new ArrayList<>();
    private final List<ButtonRect> headerButtons = new ArrayList<>();
    private final List<ButtonRect> libraryButtons = new ArrayList<>();
    private final List<ButtonRect> analysisButtons = new ArrayList<>();
    private final List<ButtonRect> popupButtons = new ArrayList<>();
    private final List<RowHitZone> activeRowZones = new ArrayList<>();
    private final List<SpellRowHitZone> activeSpellZones = new ArrayList<>();

    private MainWorkbenchScreen(ItemStack initialStack, int invSlot, String curioSlotId, int curioSlotIndex,
                                boolean compact, boolean preferInstance) {
        super(Component.literal("可视化属性编辑器"));
        this.compactMode = compact;
        this.libraryOpen = !compact;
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
        ItemStack held = mc.player != null ? mc.player.getMainHandItem() : ItemStack.EMPTY;
        if (!held.isEmpty()) {
            return new MainWorkbenchScreen(held, EditInstanceStackC2SPacket.SLOT_MAINHAND, "", -1, false, false);
        }
        return new MainWorkbenchScreen(new ItemStack(Items.DIAMOND_SWORD), -999, "", -1, false, false);
    }

    public static MainWorkbenchScreen forInventoryItem(ItemStack stack, int invSlot, boolean quickCompact) {
        boolean preferInst = quickCompact && VaeConfig.CLIENT.preferInstanceModeOnHeldHotkey.get();
        if (InstanceNbtEditor.hasInstanceSnapshot(stack)) {
            preferInst = true;
        }
        return new MainWorkbenchScreen(stack, invSlot, "", -1, quickCompact, preferInst);
    }

    public static MainWorkbenchScreen forCurioItem(ItemStack stack, String curioSlotId, int curioSlotIndex, boolean quickCompact) {
        boolean preferInst = quickCompact && VaeConfig.CLIENT.preferInstanceModeOnHeldHotkey.get();
        if (InstanceNbtEditor.hasInstanceSnapshot(stack)) {
            preferInst = true;
        }
        return new MainWorkbenchScreen(stack, -999, curioSlotId, curioSlotIndex, quickCompact, preferInst);
    }

    public static MainWorkbenchScreen forGlobalItem(ItemStack stack) {
        return new MainWorkbenchScreen(stack, -999, "", -1, false, false);
    }

    private boolean hasBoundLiveStack() {
        return boundInventorySlot != -999 || (!boundCurioSlotId.isEmpty() && boundCurioSlotIndex >= 0);
    }

    @Override
    protected void init() {
        closeInlineBox(true);
        dropdown.close();
        computeUiScale();
        String query = itemSearchBox != null ? itemSearchBox.getValue() : "";
        itemSearchBox = new VaeEditBox(0, 0, 100, 16, Component.literal("搜索物品"));
        itemSearchBox.setFrameVisible(false);
        itemSearchBox.setHint(Component.literal("名称、拼音或 ID")
                .withStyle(style -> style.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
        itemSearchBox.setMaxLength(128);
        itemSearchBox.setValue(query);
        itemSearchBox.setResponder(s -> {
            itemScroll = 0;
            refreshFilteredItems();
        });
        addRenderableWidget(itemSearchBox);
        computeLayout();

        if (!initialized) {
            buildModList();
            initialized = true;
        } else if (draftChanges == 0 && awaitingSave == null) {
            reloadEditorRows();
        }
        refreshFilteredItems();

        ClientRuleState.setOnSyncListener(() -> {
            if (this.minecraft == null || this.minecraft.screen != this) return;
            refreshFilteredItems();
            analysis.invalidate();
            boolean saved = awaitingSave != null && awaitingSave.equals(ClientRuleState.getActiveToast());
            if (saved) awaitingSave = null;
            if (saved || (draftChanges == 0 && inlineNumberBox == null && awaitingSave == null)) {
                ItemStack refreshed = resolveClientBoundStack();
                if (instanceMode && !refreshed.isEmpty() && refreshed.is(selectedStack.getItem())) {
                    selectedStack = refreshed.copy();
                }
                reloadEditorRows();
            }
        });
    }

    private void computeLayout() {
        winW = Math.min(compactMode ? 680 : 1100, vWidth - 2 * GAP);
        winH = Math.min(compactMode ? 400 : 650, vHeight - 2 * GAP);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;
        bodyY = winY + 48;
        bodyH = winH - 86;
        int contentW = winW - 2 * GAP;
        int available = contentW - 310;
        boolean dockLibrary = libraryOpen && available >= 136 + GAP;
        boolean dockAnalysis = analysisOpen && available >= (dockLibrary ? 136 + GAP : 0) + 164 + GAP;
        if ((view == View.LIBRARY && dockLibrary) || (view == View.ANALYSIS && dockAnalysis)) view = View.EDITOR;
        showLibrary = view == View.LIBRARY || (view == View.EDITOR && dockLibrary);
        showRightPanel = view == View.ANALYSIS || (view == View.EDITOR && dockAnalysis);
        showEditor = view == View.EDITOR;
        leftX = winX + GAP;
        leftW = showLibrary ? (showEditor ? Mth.clamp(contentW * 21 / 100, 136,
                available - GAP - (dockAnalysis ? 164 + GAP : 0)) : contentW) : 0;
        rightW = showRightPanel ? (showEditor ? Mth.clamp(contentW * 27 / 100, 164,
                available - (showLibrary ? leftW + GAP : 0) - GAP) : contentW) : 0;
        centerX = leftX + (showLibrary && showEditor ? leftW + GAP : 0);
        centerW = contentW - (showLibrary && showEditor ? leftW + GAP : 0)
                - (showRightPanel && showEditor ? rightW + GAP : 0);
        rightX = leftX + contentW - rightW;
        if (itemSearchBox != null) {
            itemSearchBox.visible = showLibrary;
            itemSearchBox.setX(leftX + 28);
            itemSearchBox.setY(bodyY + 32);
            itemSearchBox.setWidth(Math.max(1, leftW - 55));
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
        activeSpellZones.clear();
    }

    private void buildModList() {
        modItemCounts.clear();
        for (ResourceLocation rl : ForgeRegistries.ITEMS.getKeys()) {
            if ("minecraft".equals(rl.getNamespace()) && "air".equals(rl.getPath())) continue;
            modItemCounts.merge(rl.getNamespace(), 1, Integer::sum);
        }
    }

    private void selectItem(ItemStack stack, int invSlot, String curioSlotId, int curioSlotIndex, @Nullable SlotTarget preferredSlot) {
        if (stack == null || stack.isEmpty()) return;
        this.selectedStack = stack.copy();
        this.boundInventorySlot = invSlot;
        this.boundCurioSlotId = curioSlotId != null ? curioSlotId : "";
        this.boundCurioSlotIndex = curioSlotIndex;
        if (!hasBoundLiveStack()) this.instanceMode = false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        this.selectedItemId = id != null ? id.toString() : "minecraft:air";
        this.activeSlot = preferredSlot != null ? preferredSlot : ItemClassifier.resolveDefaultSlot(this.selectedStack);
        this.availableSlots = ItemClassifier.getAvailableSlotsFor(this.selectedStack);
        this.editorScroll = 0;
        closeInlineBox(false);
        reloadEditorRows();
    }

    private ItemStack resolveClientBoundStack() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return ItemStack.EMPTY;
        if (!boundCurioSlotId.isEmpty() && boundCurioSlotIndex >= 0) {
            return CuriosBridge.getEquippedCurioStack(p, boundCurioSlotId, boundCurioSlotIndex);
        }
        if (boundInventorySlot == EditInstanceStackC2SPacket.SLOT_MAINHAND) return p.getMainHandItem();
        if (boundInventorySlot == EditInstanceStackC2SPacket.SLOT_OFFHAND) return p.getOffhandItem();
        if (boundInventorySlot >= 0 && boundInventorySlot < p.getInventory().getContainerSize()) {
            return p.getInventory().getItem(boundInventorySlot);
        }
        return ItemStack.EMPTY;
    }

    private void refreshFilteredItems() {
        String query = itemSearchBox != null ? itemSearchBox.getValue() : "";
        List<BrowserItem> source = new ArrayList<>();
        if (onlyInventoryFilter && Minecraft.getInstance().player != null) {
            LocalPlayer player = Minecraft.getInstance().player;
            for (CuriosBridge.EquippedCurio curio : CuriosBridge.getEquippedCurios(player)) {
                SlotTarget curioSlot = SlotTarget.ofCurio(curio.slotId());
                source.add(new BrowserItem(curio.stack(), -999, curio.slotId(), curio.index(),
                        curioSlot, "饰品栏 · " + curioSlot.getDisplayName()));
            }
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack s = player.getInventory().getItem(i);
                if (!s.isEmpty()) {
                    String tag = i == player.getInventory().selected ? "手持"
                            : i >= 36 && i <= 39 ? "已穿戴"
                            : i == 40 ? "副手" : "";
                    source.add(new BrowserItem(s.copy(), i, "", -1, null, tag));
                }
            }
        } else {
            for (Item item : ForgeRegistries.ITEMS.getValues()) {
                if (item == Items.AIR) continue;
                source.add(new BrowserItem(new ItemStack(item), -999, "", -1, null, ""));
            }
        }

        List<BrowserItem> out = new ArrayList<>();
        RuleEngine engine = RuleEngine.getInstance();
        for (BrowserItem item : source) {
            ItemStack stack = item.stack();
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (id == null) continue;
            if (!activeModFilter.isEmpty() && !activeModFilter.equals(id.getNamespace())) continue;
            if (!ItemClassifier.CAT_ALL.equals(activeCategory)) {
                boolean matches = ItemClassifier.CAT_MODIFIED.equals(activeCategory)
                        ? engine.isItemModified(stack.getItem()) || InstanceNbtEditor.hasInstanceSnapshot(stack)
                        : ItemClassifier.classify(stack).contains(activeCategory);
                if (!matches) continue;
            }
            String hover = stack.getHoverName().getString();
            String modDisplay = VaeModMeta.getModDisplayName(id.getNamespace());
            if (!PinyinSearchHelper.matches(query, List.of(), hover, id.toString(), id.getNamespace(), modDisplay)) {
                continue;
            }
            out.add(item);
        }
        if (!onlyInventoryFilter) {
            out.sort(Comparator
                    .comparing((BrowserItem item) -> !engine.isItemModified(item.stack().getItem()))
                    .thenComparing(item -> item.stack().getHoverName().getString()));
        }
        this.filteredItems = out;
    }

    private void reloadEditorRows() {
        attrRows.clear();
        nbtRows.clear();
        draftUndo.clear();
        draftRedo.clear();
        closeInlineBox(false);

        RuleEngine engine = RuleEngine.getInstance();
        Map<String, List<RuleEngine.ModifierState>> baseline = engine.getBaselineModifiers(selectedStack, activeSlot);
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

        RuleEngine.EvaluationResult currentEval = engine.inspectWithTrace(selectedStack, activeSlot);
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

        // Load Iron's Spells bound-spell state if mod is installed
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

        loadedRows = snapshotRows();
        loadedSpellSig = spellDraft != null ? spellDraft.signature() : "";
        baselineDraftSnapshot = captureDraftSnapshot();
        updateDraft();
    }

    private DraftSnapshot captureDraftSnapshot() {
        List<EditableAttrRow> aCopy = new ArrayList<>(attrRows.size());
        for (EditableAttrRow r : attrRows) aCopy.add(r.copy());
        List<EditableNbtRow> nCopy = new ArrayList<>(nbtRows.size());
        for (EditableNbtRow r : nbtRows) nCopy.add(r.copy());
        return new DraftSnapshot(aCopy, nCopy, spellDraft != null ? spellDraft.copy() : null);
    }

    private void restoreDraftSnapshot(DraftSnapshot snap) {
        if (snap == null) return;
        closeInlineBox(false);
        attrRows.clear();
        for (EditableAttrRow r : snap.attrs()) attrRows.add(r.copy());
        nbtRows.clear();
        for (EditableNbtRow r : snap.nbts()) nbtRows.add(r.copy());
        spellDraft = snap.spells() != null ? snap.spells().copy() : null;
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
        ClientRuleState.showToast("已撤销上一步草稿编辑");
    }

    private void redoDraft() {
        if (draftRedo.isEmpty()) return;
        draftUndo.push(captureDraftSnapshot());
        restoreDraftSnapshot(draftRedo.pop());
        ClientRuleState.showToast("已重做草稿编辑");
    }

    private void discardDraft() {
        if (draftChanges == 0) return;
        pushDraftUndo();
        restoreDraftSnapshot(baselineDraftSnapshot);
        ClientRuleState.showToast("已放弃未保存的草稿修改");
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
        draftChanges = (int) keys.stream().filter(key -> !Objects.equals(loadedRows.get(key), current.get(key))).count() + spellDiff;
        analysis.invalidate();
        rebuildEditorLines();
    }

    private void rebuildEditorLines() {
        editorLines.clear();
        for (AttributeCategory group : AttributeCategory.values()) {
            int start = editorLines.size();
            for (int i = 0; i < attrRows.size(); i++) {
                if (attrRows.get(i).semantic.category() == group) {
                    editorLines.add(new EditorLine(LineType.ATTR_ROW, null, i, 0));
                }
            }
            int count = editorLines.size() - start;
            if (count == 0) continue;
            if (collapsedGroups.contains(group)) editorLines.subList(start, editorLines.size()).clear();
            editorLines.add(start, new EditorLine(LineType.ATTR_GROUP, group, -1, count));
        }
        if (spellDraft != null) {
            editorLines.add(new EditorLine(LineType.SPELL_HEADER, null, -1, spellDraft.spells.size()));
            if (!spellsCollapsed) {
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
        if (!nbtRows.isEmpty()) {
            editorLines.add(new EditorLine(LineType.NBT_GROUP, null, -1, nbtRows.size()));
            if (!nbtCollapsed) {
                for (int i = 0; i < nbtRows.size(); i++) {
                    editorLines.add(new EditorLine(LineType.NBT_ROW, null, i, 0));
                }
            }
        }
    }

    @Override
    public void tick() {
        if (awaitingSave != null && System.currentTimeMillis() - saveStarted >= SYNC_TIMEOUT_MS) {
            awaitingSave = null;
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
        if (spellDraft != null && spellDraft.modified) {
            boolean unchangedFromSaved = !instanceMode && !savedRawIronsRules.isEmpty()
                    && Objects.equals(loadedSpellSig, spellDraft.signature());
            if (unchangedFromSaved) {
                for (NbtPropertyRule r : savedRawIronsRules) list.add(r.copy());
            } else {
                list.add(spellDraft.toRule(IronsSpellbooksBridge.isInnateSpellItem(selectedStack.getItem())));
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
            awaitingSave = "已成功修改此件物品的属性";
            if (!boundCurioSlotId.isEmpty() && boundCurioSlotIndex >= 0) {
                VaeNetwork.sendToServer(EditInstanceStackC2SPacket.forCurio(boundCurioSlotId, boundCurioSlotIndex, activeSlot, entries, nbtRules, false));
            } else {
                VaeNetwork.sendToServer(new EditInstanceStackC2SPacket(boundInventorySlot, activeSlot, entries, nbtRules, false));
            }
        } else {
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
            next.nbtProperties.addAll(nbtRules);
            VaeNetwork.sendToServer(new SaveGlobalRuleC2SPacket(selectedItemId, next.isEmpty() ? null : next));
        }
        saveStarted = System.currentTimeMillis();
    }

    private void resetCurrentItem() {
        closeInlineBox(false);
        reloadEditorRows();
        if (instanceMode && hasBoundLiveStack()) {
            if (!boundCurioSlotId.isEmpty() && boundCurioSlotIndex >= 0) {
                VaeNetwork.sendToServer(EditInstanceStackC2SPacket.forCurio(boundCurioSlotId, boundCurioSlotIndex, activeSlot, List.of(), List.of(), true));
            } else {
                VaeNetwork.sendToServer(new EditInstanceStackC2SPacket(boundInventorySlot, activeSlot, List.of(), List.of(), true));
            }
        } else {
            VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESET_SINGLE_ITEM, selectedItemId));
        }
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
            ClientRuleState.showToast("已将当前物品整体缩放 ×" + AttributeSemantic.formatCompact(mult) + "（点右下角保存生效）");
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
        ClientRuleState.showToast("已套用方案「" + preset.name + "」（点右下角保存生效）");
    }

    private void saveCurrentAsPreset() {
        List<AttributeRuleEntry> entries = collectCandidateAttrEntries();
        List<NbtPropertyRule> nbtEntries = collectCandidateNbtRules();
        if (entries.isEmpty() && nbtEntries.isEmpty()) {
            ClientRuleState.showToast("请先修改或添加至少一项属性再保存模板");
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
        VaeDrawHelper.drawBox(gg, winX, winY, winW, winH, VaeTheme.BG_WINDOW, VaeTheme.BORDER_DEFAULT);
        invalidateHitRegions();
        itemTooltip = false;
        List<String> tip = new ArrayList<>();
        boolean popup = moreOpen || presetDropdownOpen || confirmation != null || dropdown.isOpen();
        int bodyMx = popup ? -1 : mx;
        int bodyMy = popup ? -1 : my;
        renderTopBar(gg, bodyMx, bodyMy, tip);
        if (showLibrary) renderLibrary(gg, bodyMx, bodyMy, partialTick, tip);
        if (showEditor) renderEditor(gg, bodyMx, bodyMy, partialTick, tip);
        if (showRightPanel) renderAnalysis(gg, bodyMx, bodyMy, tip);
        renderBottomBar(gg, bodyMx, bodyMy, tip);

        if (moreOpen) renderMoreMenu(gg, mx, my, tip);
        if (presetDropdownOpen) renderPresets(gg, mx, my, tip);
        if (dropdown.isOpen()) dropdown.render(this, gg, mx, my, partialTick);
        if (confirmation != null) renderConfirmation(gg, mx, my, tip);
        else VaeDrawHelper.drawToast(gg, vWidth, winY + winH - 34, ClientRuleState.getActiveToast());

        long now = System.currentTimeMillis();
        if (!lastTooltip.equals(tip)) {
            lastTooltip = List.copyOf(tip);
            tooltipSince = now;
        }
        if (itemTooltip) {
            VaeDrawHelper.drawSmoothTooltip(gg, getTooltipFromItem(minecraft, selectedStack).stream()
                    .map(Component::getString).toList(), mx, my, vWidth, vHeight);
        } else if (!tip.isEmpty() && !dropdown.isOpen() && now - tooltipSince >= 180) {
            VaeDrawHelper.drawSmoothTooltip(gg, tip, mx, my, vWidth, vHeight);
        }
    }

    private void renderTopBar(GuiGraphics gg, int mx, int my, List<String> tip) {
        gg.fill(winX + 1, winY + 1, winX + winW - 1, winY + 38, VaeTheme.BG_HEADER);
        gg.fill(winX + 1, winY + 38, winX + winW - 1, winY + 39, VaeTheme.BORDER_SUBTLE);
        VaeDrawHelper.drawBox(gg, winX + 8, winY + 8, 23, 23,
                VaeTheme.BG_CARD_SELECTED, VaeTheme.BORDER_ACCENT);
        VaeIcon.EDIT.draw(gg, winX + 12, winY + 12, 15, VaeTheme.ACCENT_BLUE);
        VaeDrawHelper.drawHeading(gg, "属性工作台", winX + 39, winY + 8, 110, VaeTheme.TEXT_PRIMARY);
        VaeDrawHelper.drawText(gg, compactMode ? "快速编辑模式" : "可视化属性编辑器", winX + 39, winY + 23, VaeTheme.TEXT_MUTED);

        int x = winX + winW - GAP;
        x = toolbar(gg, x, "close", "", VaeIcon.CLOSE, false, mx, my, tip, "关闭（Esc）");
        x = toolbar(gg, x, "more", "", VaeIcon.MORE, false, mx, my, tip, "更多设置（缩放、视图、高级模式）");
        x = toolbar(gg, x, "preview", "预览", VaeIcon.CHART, showRightPanel, mx, my, tip, "开关右侧实时预览面板");
        x = toolbar(gg, x, "library", "物品库", VaeIcon.LIBRARY, showLibrary, mx, my, tip, "开关左侧物品资源库");
        if (winW >= 460) {
            x = toolbar(gg, x, "manager", "规则", VaeIcon.DATA, false, mx, my, tip, "管理批量规则、备份快照与模板");
            x = toolbar(gg, x, "batch", "批量", VaeIcon.LAYERS, false, mx, my, tip, "批量修改一类武器/护甲/饰品");
        }
        if (winW >= 560) {
            String redoHelp = !draftRedo.isEmpty() ? "重做草稿编辑（Ctrl+Y）" : "重做已保存操作（Ctrl+Y）";
            String undoHelp = !draftUndo.isEmpty() ? "撤销上一步草稿（Ctrl+Z）" : "撤销上次已保存操作（Ctrl+Z）";
            x = toolbar(gg, x, "redo", "", VaeIcon.REDO, false, mx, my, tip, redoHelp);
            toolbar(gg, x, "undo", "", VaeIcon.UNDO, false, mx, my, tip, undoHelp);
        }
    }

    private int toolbar(GuiGraphics gg, int right, String id, String label, VaeIcon icon,
                        boolean selected, int mx, int my, List<String> tip, String help) {
        int w = label.isEmpty() ? 21 : VaeDrawHelper.textWidth(label) + 29;
        int x = right - w;
        boolean enabled = switch (id) {
            case "undo" -> awaitingSave == null && (!draftUndo.isEmpty() || (ClientRuleState.canUndo() && draftChanges == 0));
            case "redo" -> awaitingSave == null && (!draftRedo.isEmpty() || (ClientRuleState.canRedo() && draftChanges == 0));
            default -> true;
        };
        action(gg, topButtons, id, x, winY + 9, w, 21, label, icon,
                selected ? VaeTheme.BG_CARD_SELECTED : VaeTheme.BG_CONTROL,
                selected ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, enabled,
                mx, my, tip, help);
        return x - 4;
    }

    private void renderLibrary(GuiGraphics gg, int mx, int my, float partialTick, List<String> tip) {
        VaeDrawHelper.drawBox(gg, leftX, bodyY, leftW, bodyH, VaeTheme.BG_PANEL, VaeTheme.BORDER_SUBTLE);
        int x = leftX + GAP;
        int w = leftW - 2 * GAP;
        panelTitle(gg, VaeIcon.LIBRARY, "物品资源库", x, bodyY + 8, w);
        VaeDrawHelper.drawBox(gg, x, bodyY + 28, w, 20, VaeTheme.BG_INPUT,
                itemSearchBox.isFocused() ? VaeTheme.BORDER_ACCENT : VaeTheme.BORDER_DEFAULT);
        VaeIcon.SEARCH.draw(gg, x + 5, bodyY + 33, 10, VaeTheme.TEXT_MUTED);
        itemSearchBox.render(gg, mx, my, partialTick);
        if (!itemSearchBox.getValue().isEmpty()) {
            action(gg, libraryButtons, "clear", x + w - 20, bodyY + 30, 18, 16, "", VaeIcon.CLOSE,
                    VaeTheme.BG_INPUT, VaeTheme.TEXT_SECONDARY, true, mx, my, tip, "清空搜索");
        }
        int fy = bodyY + 53;
        int inventoryW = 36;
        int modW = w - inventoryW - 4;
        String modLabel = (activeModFilter.isEmpty() ? "全部模组" : VaeModMeta.getModDisplayName(activeModFilter)) + " ▾";
        modBtnRect = new ButtonRect("mod", x, fy, modW, 18);
        action(gg, libraryButtons, "mod", x, fy, modW, 18,
                modLabel, null,
                activeModFilter.isEmpty() ? VaeTheme.BG_CONTROL : VaeTheme.BG_CARD_SELECTED,
                activeModFilter.isEmpty() ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_PRIMARY, true, mx, my, tip,
                "打开可搜索模组列表（右键一键重置为全部）");
        action(gg, libraryButtons, "inventory", x + w - inventoryW, fy, inventoryW, 18, "背包", null,
                onlyInventoryFilter ? VaeTheme.BG_CARD_SELECTED : VaeTheme.BG_CONTROL,
                onlyInventoryFilter ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, true, mx, my, tip,
                "仅查看当前背包、身上装备与 Curios 饰品");
        int chipW = (w - 9) / 4;
        for (int i = 0; i < ITEM_CATEGORIES.length; i++) {
            String[] category = ITEM_CATEGORIES[i];
            String catTip = switch (category[0]) {
                case ItemClassifier.CAT_COMPAT_SPECIAL -> "特色模组专属装备（铁魔法法术书、拔刀剑等）";
                case ItemClassifier.CAT_MODIFIED -> "快速定位已修改过的物品（共 " + RuleEngine.getInstance().getRuleSet().itemRules.size() + " 条单品规则）";
                default -> null;
            };
            boolean sel = activeCategory.equals(category[0]);
            action(gg, libraryButtons, "category:" + category[0],
                    x + i % 4 * (chipW + 3), bodyY + 76 + i / 4 * 18, chipW, 16, category[1], null,
                    sel ? VaeTheme.BG_CARD_SELECTED : VaeTheme.BG_CARD,
                    sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, true, mx, my, tip, catTip);
        }
        VaeDrawHelper.drawText(gg, filteredItems.size() + " 件物品", x, bodyY + 116, VaeTheme.TEXT_MUTED);
        libraryListY = bodyY + 130;
        libraryListH = Math.max(0, bodyY + bodyH - libraryListY - GAP);
        int visible = Math.max(1, libraryListH / ITEM_ROW);
        itemScroll = Mth.clamp(itemScroll, 0, Math.max(0, filteredItems.size() - visible));
        if (libraryListH <= 0) return;
        if (filteredItems.isEmpty()) {
            VaeDrawHelper.drawText(gg, "没有匹配的物品", x, libraryListY + 5, VaeTheme.TEXT_MUTED);
            return;
        }
        enableScaledScissor(gg, x, libraryListY, x + w, libraryListY + libraryListH);
        RuleEngine engine = RuleEngine.getInstance();
        for (int i = itemScroll; i < filteredItems.size(); i++) {
            int y = libraryListY + (i - itemScroll) * ITEM_ROW;
            if (y >= libraryListY + libraryListH) break;
            BrowserItem item = filteredItems.get(i);
            ItemStack stack = item.stack();
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (key == null) continue;
            boolean sameInventoryBinding = !onlyInventoryFilter
                    || (!item.curioSlotId().isEmpty()
                    ? item.curioSlotId().equals(boundCurioSlotId) && item.curioSlotIndex() == boundCurioSlotIndex
                    : (boundCurioSlotId.isEmpty() && (item.slot() == boundInventorySlot
                    || (minecraft.player != null && boundInventorySlot == EditInstanceStackC2SPacket.SLOT_MAINHAND
                    && item.slot() == minecraft.player.getInventory().selected))));
            boolean selected = selectedItemId.equals(key.toString()) && sameInventoryBinding;
            int itemW = w - VaeScrollbar.BAR_WIDTH - 4;
            int hitH = Math.min(ITEM_ROW - 2, libraryListY + libraryListH - y);
            ButtonRect hit = new ButtonRect("item:" + i, x, y, itemW, hitH);
            boolean hovered = hit.hit(mx, my);
            libraryButtons.add(hit);
            VaeDrawHelper.drawBox(gg, x, y, itemW, ITEM_ROW - 2,
                    selected ? (hovered ? VaeTheme.BG_CARD_SELECTED_HOVER : VaeTheme.BG_CARD_SELECTED)
                            : (hovered ? VaeTheme.BG_CARD_HOVER : VaeTheme.BG_CARD),
                    selected ? VaeTheme.BORDER_ACCENT : (hovered ? VaeTheme.BORDER_HOVER : VaeTheme.BORDER_SUBTLE));
            if (selected) {
                gg.fill(x + 1, y + 2, x + 3, y + ITEM_ROW - 4, VaeTheme.BORDER_ACCENT);
            }
            gg.renderItem(stack, x + 5, y + 6);
            boolean changed = engine.isItemModified(stack.getItem()) || InstanceNbtEditor.hasInstanceSnapshot(stack);
            String name = stack.getHoverName().getString();
            String modDisplay = VaeModMeta.getModDisplayName(key.getNamespace());
            String source = !item.badge().isEmpty()
                    ? item.badge() + (changed ? " · 已改" : "")
                    : (changed ? modDisplay + " · 已修改" : modDisplay);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(name, itemW - 29), x + 26, y + 4, VaeTheme.TEXT_PRIMARY);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(source, itemW - 29), x + 26, y + 16,
                    changed ? VaeTheme.ACCENT_GOLD : (!item.badge().isEmpty() ? VaeTheme.ACCENT_CYAN : VaeTheme.TEXT_MUTED));
            if (hovered) tip.addAll(List.of(name, modDisplay + " (" + key + ")"));
        }
        disableScaledScissor(gg);
        libraryScrollbar.draw(gg, x + w - VaeScrollbar.BAR_WIDTH, libraryListY, libraryListH,
                itemScroll, visible, filteredItems.size(), mx, my);
    }

    private void renderEditor(GuiGraphics gg, int mx, int my, float partialTick, List<String> tip) {
        VaeDrawHelper.drawBox(gg, centerX, bodyY, centerW, bodyH, VaeTheme.BG_PANEL, VaeTheme.BORDER_SUBTLE);
        int x = centerX + GAP;
        int w = centerW - 2 * GAP;
        int heroY = bodyY + GAP;
        VaeDrawHelper.drawBox(gg, x, heroY, w, 43, VaeTheme.BG_CARD, VaeTheme.BORDER_DEFAULT);
        gg.fill(x + 1, heroY + 2, x + 3, heroY + 41, instanceMode ? VaeTheme.ACCENT_PURPLE : VaeTheme.ACCENT_BLUE);
        VaeDrawHelper.drawBox(gg, x + 10, heroY + 7, 29, 29, VaeTheme.BG_INPUT, VaeTheme.BORDER_SUBTLE);
        gg.pose().pushPose();
        gg.pose().translate(x + 13, heroY + 10, 0);
        gg.pose().scale(1.4f, 1.4f, 1);
        gg.renderItem(selectedStack, 0, 0);
        gg.pose().popPose();
        int copyX = x + w - 28;
        String name = selectedStack.getHoverName().getString();
        String ns = selectedItemId.contains(":") ? selectedItemId.substring(0, selectedItemId.indexOf(':')) : "";
        String subtitle = advancedMode ? selectedItemId : VaeModMeta.getModDisplayName(ns) + " · " + (instanceMode ? "单件独立定制" : "全服同类规则");
        VaeDrawHelper.drawHeading(gg, name, x + 48, heroY + 8, w - 84, VaeTheme.TEXT_PRIMARY);
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(subtitle, w - 84), x + 48, heroY + 25,
                instanceMode ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_MUTED);
        action(gg, headerButtons, "copy_id", copyX, heroY + 13, 20, 18, "", VaeIcon.COPY,
                VaeTheme.BG_CONTROL, VaeTheme.TEXT_SECONDARY, true, mx, my, tip, "复制物品 ID：" + selectedItemId);
        if (VaeDrawHelper.hit(mx, my, x + 10, heroY + 7, 29, 29)) itemTooltip = true;

        int scopeY = heroY + 49;
        VaeDrawHelper.drawText(gg, "作用范围", x, scopeY + 4, VaeTheme.TEXT_MUTED);
        int gX = x + 46;
        int gW = 64;
        int iX = gX + gW + 3;
        int iW = 64;
        action(gg, headerButtons, "scope_global", gX, scopeY, gW, 18, "改所有同类", null,
                !instanceMode ? VaeTheme.BG_CARD_SELECTED : VaeTheme.BG_CONTROL,
                !instanceMode ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY,
                true, mx, my, tip, "保存为全局规则：世界里所有同种物品（含新合成）全部生效，100%无损可撤销");
        boolean canInstance = hasBoundLiveStack();
        action(gg, headerButtons, "scope_inst", iX, scopeY, iW, 18, "仅改手中这件", null,
                instanceMode ? VaeTheme.BG_SELECTED_PURPLE : VaeTheme.BG_CONTROL,
                instanceMode ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY,
                canInstance, mx, my, tip,
                canInstance ? "只修改背包/手中/饰品栏这一件物品，不影响其他同类装备"
                        : "当前是图鉴物品；手持/悬停装备按 Alt+E 或在左侧点「背包」选择，即可单件修改");

        boolean validSlot = ItemClassifier.isSlotNaturallyValid(selectedStack, activeSlot);
        int slotX = iX + iW + 6;
        int slotW = Math.max(68, w - (slotX - x));
        slotBtnRect = new ButtonRect("slot_switch", slotX, scopeY, slotW, 18);
        action(gg, headerButtons, "slot_switch", slotX, scopeY, slotW, 18,
                "位置: " + activeSlot.getDisplayName() + " ▾", null,
                validSlot ? VaeTheme.BG_CONTROL : VaeTheme.BG_WARNING,
                validSlot ? VaeTheme.TEXT_PRIMARY : VaeTheme.ACCENT_GOLD, availableSlots.size() > 1, mx, my, tip,
                "点击选择生效装备槽位（默认只展示合法槽位）" + (validSlot ? "" : " · 警告：物品通常无法装备至此槽"));

        int barY = scopeY + 23;
        int addW = 76;
        action(gg, headerButtons, "add_attr", x + w - addW, barY, addW, 19, "添加属性", VaeIcon.ADD,
                awaitingSave == null ? VaeTheme.ACCENT_BLUE : VaeTheme.BG_CONTROL,
                awaitingSave == null ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_MUTED, awaitingSave == null,
                mx, my, tip, "打开属性选择器（支持连续多选、拼音与黑话搜索）");
        action(gg, headerButtons, "preset_menu", x, barY, 50, 19, "模板 ▾", null,
                VaeTheme.BG_CONTROL, VaeTheme.TEXT_SECONDARY, awaitingSave == null, mx, my, tip, "一键套用预设或自定义配装方案");

        int multiplierX = x + 55;
        int rightLimit = x + w - addW - 6;
        if (rightLimit - multiplierX > 195) {
            VaeDrawHelper.drawText(gg, "整件缩放:", multiplierX, barY + 5, VaeTheme.TEXT_MUTED);
            multiplierX += VaeDrawHelper.textWidth("整件缩放:") + 4;
        }
        for (String multiplier : MULTIPLIERS) {
            int multiplierW = VaeDrawHelper.textWidth("×" + multiplier) + 8;
            if (multiplierX + multiplierW > rightLimit) break;
            action(gg, headerButtons, "mult:" + multiplier, multiplierX, barY, multiplierW, 19,
                    "×" + multiplier, null, VaeTheme.BG_CONTROL, VaeTheme.ACCENT_CYAN, awaitingSave == null,
                    mx, my, tip, "将当前物品所有可缩放属性统一 ×" + multiplier);
            multiplierX += multiplierW + 3;
        }

        editorListTop = barY + 24;
        editorListBottom = bodyY + bodyH - 5;
        renderEditorRows(gg, x, w, mx, my, partialTick, tip);
    }

    private void renderEditorRows(GuiGraphics gg, int x, int w, int mx, int my, float partialTick, List<String> tip) {
        int listH = editorListBottom - editorListTop;
        if (listH <= 0) return;
        if (editorLines.isEmpty()) {
            editorScrollbar.reset();
            VaeDrawHelper.drawText(gg, "此槽位暂无属性。点击右上角「+ 添加属性」即可添加任意词条。", x + 4, editorListTop + 8, VaeTheme.TEXT_MUTED);
            return;
        }
        int visible = 0;
        int remaining = listH;
        for (int i = editorLines.size() - 1; i >= 0 && remaining > 0; i--) {
            int rowH = editorLines.get(i).height();
            if (remaining < rowH) break;
            remaining -= rowH;
            visible++;
        }
        editorScroll = Mth.clamp(editorScroll, 0, Math.max(0, editorLines.size() - Math.max(1, visible)));
        enableScaledScissor(gg, x, editorListTop, x + w, editorListBottom);
        int rowY = editorListTop;
        for (int i = editorScroll; i < editorLines.size() && rowY < editorListBottom; i++) {
            EditorLine line = editorLines.get(i);
            int clippedY = Math.min(rowY + line.height(), editorListBottom);
            int localMy = my >= editorListTop && my < clippedY ? my : -1;
            int rowW = w - VaeScrollbar.BAR_WIDTH - 4;
            switch (line.type()) {
                case ATTR_GROUP, NBT_GROUP -> {
                    boolean isNbt = line.type() == LineType.NBT_GROUP;
                    int col = isNbt ? VaeTheme.ACCENT_PURPLE : line.group().getAccentColor();
                    boolean collapsed = isNbt ? nbtCollapsed : collapsedGroups.contains(line.group());
                    String label = isNbt ? "耐久与特色模组属性" : line.group().getDisplayName();
                    int rowHeight = line.height() - 2;
                    boolean hovered = VaeDrawHelper.hit(mx, localMy, x, rowY, rowW, rowHeight);
                    gg.fill(x, rowY + rowHeight - 1, x + rowW, rowY + rowHeight,
                            hovered ? VaeTheme.BORDER_HOVER : VaeTheme.BORDER_SUBTLE);
                    VaeDrawHelper.drawText(gg, collapsed ? "▸" : "▾", x + 6, rowY + 5, col);
                    VaeDrawHelper.drawText(gg, label, x + 17, rowY + 5, VaeTheme.TEXT_SECONDARY);
                    String count = line.count() + " 项";
                    VaeDrawHelper.drawText(gg, count, x + rowW - VaeDrawHelper.textWidth(count) - 8, rowY + 5, VaeTheme.TEXT_MUTED);
                    headerButtons.add(new ButtonRect(isNbt ? "group:nbt" : "group:" + line.group().name(),
                            x, rowY, rowW, Math.min(rowHeight, clippedY - rowY)));
                }
                case ATTR_ROW -> renderAttributeRow(gg, attrRows.get(line.index()), line.index(), x, rowY, rowW, mx, localMy, tip);
                case NBT_ROW -> renderNbtRow(gg, nbtRows.get(line.index()), line.index(), x, rowY, rowW, mx, localMy, tip);
                case SPELL_HEADER -> renderSpellHeader(gg, x, rowY, rowW, clippedY, mx, localMy, tip);
                case SPELL_CONTROLS -> renderSpellControls(gg, x, rowY, rowW, clippedY, mx, localMy, tip);
                case SPELL_ROW -> renderSpellRow(gg, spellDraft.spells.get(line.index()), line.index(), x, rowY, rowW, clippedY, mx, localMy, tip);
                case SPELL_EMPTY -> renderSpellEmpty(gg, x, rowY, rowW);
            }
            rowY += line.height();
        }
        if (inlineNumberBox != null) inlineNumberBox.render(gg, mx, my, partialTick);
        disableScaledScissor(gg);
        editorScrollbar.draw(gg, x + w - VaeScrollbar.BAR_WIDTH, editorListTop, listH,
                editorScroll, visible, editorLines.size(), mx, my);
    }

    private void renderSpellHeader(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (spellDraft == null) return;
        int rowHeight = 22;
        int addBtnW = 70;
        int addBtnX = x + w - addBtnW - 2;
        int collapseW = addBtnX - x - 6;
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, collapseW, rowHeight);
        gg.fill(x, y + rowHeight - 1, x + w, y + rowHeight,
                hovered ? VaeTheme.BORDER_HOVER : VaeTheme.BORDER_SUBTLE);
        VaeDrawHelper.drawText(gg, spellsCollapsed ? "▸" : "▾", x + 6, y + 6, VaeTheme.ACCENT_PURPLE);
        String title = "铁魔法 · 绑定法术";
        VaeDrawHelper.drawText(gg, title, x + 17, y + 6, VaeTheme.TEXT_PRIMARY);

        int infoX = x + 17 + VaeDrawHelper.textWidth(title) + 6;
        String statusStr = spellDraft.present || !spellDraft.spells.isEmpty()
                ? spellDraft.spells.size() + "/" + spellDraft.maxSpells + " 槽"
                : "未绑定";
        int statusColor = spellDraft.modified ? VaeTheme.ACCENT_GOLD
                : (!spellDraft.spells.isEmpty() ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_MUTED);
        if (infoX + VaeDrawHelper.textWidth(statusStr) < addBtnX - 4) {
            VaeDrawHelper.drawText(gg, statusStr + (spellDraft.modified ? " • 已改" : ""), infoX, y + 6, statusColor);
        }
        if (hovered && tip.isEmpty()) {
            tip.add("铁魔法绑定法术：可为法术书、卷轴、法杖以及任意武器/护甲/饰品添加、修改或移除法术");
        }
        int hitH = Math.min(rowHeight, clippedY - y);
        if (hitH > 0) {
            headerButtons.add(new ButtonRect("group:spells", x, y, Math.max(20, collapseW), hitH));
        }

        boolean isScroll = IronsSpellbooksBridge.isScrollItem(selectedStack);
        String addLabel = isScroll && !spellDraft.spells.isEmpty() ? "更换法术" : "绑定法术";
        if (y + 20 <= clippedY) {
            action(gg, headerButtons, "spell:add", addBtnX, y + 2, addBtnW, 17, addLabel, VaeIcon.ADD,
                    VaeTheme.BG_CONTROL,
                    awaitingSave == null ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_MUTED,
                    awaitingSave == null, mx, my, tip,
                    isScroll ? "选择卷轴绑定的铁魔法法术" : "打开铁魔法法术库，为当前物品绑定一个或多个法术");
        }
    }

    private void renderSpellControls(GuiGraphics gg, int x, int y, int w, int clippedY, int mx, int my, List<String> tip) {
        if (spellDraft == null) return;
        int barH = 23;
        VaeDrawHelper.drawBox(gg, x, y, w, barH, VaeTheme.BG_CARD, VaeTheme.BORDER_SUBTLE);
        gg.fill(x + 1, y + 2, x + 3, y + barH - 2, VaeTheme.ACCENT_PURPLE);
        if (y + 20 > clippedY) return;

        int cy = y + 3;
        boolean isScroll = IronsSpellbooksBridge.isScrollItem(selectedStack);
        int cx = x + 9;
        if (isScroll) {
            VaeDrawHelper.drawText(gg, "卷轴固定单法术槽位", cx, cy + 4, VaeTheme.TEXT_MUTED);
        } else {
            VaeDrawHelper.drawText(gg, "槽位", cx, cy + 4, VaeTheme.TEXT_MUTED);
            cx += VaeDrawHelper.textWidth("槽位") + 4;
            boolean canDec = awaitingSave == null && spellDraft.maxSpells > Math.max(1, spellDraft.spells.size());
            boolean canInc = awaitingSave == null && spellDraft.maxSpells < 15;
            action(gg, headerButtons, "spell:max_minus", cx, cy, 16, 17, "−", null,
                    VaeTheme.BG_CONTROL, canDec ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED, canDec,
                    mx, my, tip, "减少最大法术槽位（不可小于已绑定法术数）");
            cx += 18;
            VaeDrawHelper.drawBox(gg, cx, cy, 22, 17, VaeTheme.BG_INPUT, VaeTheme.BORDER_SUBTLE);
            String maxStr = String.valueOf(spellDraft.maxSpells);
            VaeDrawHelper.drawText(gg, maxStr, cx + (22 - VaeDrawHelper.textWidth(maxStr)) / 2f, cy + 4, VaeTheme.TEXT_PRIMARY);
            cx += 24;
            action(gg, headerButtons, "spell:max_plus", cx, cy, 16, 17, "+", null,
                    VaeTheme.BG_CONTROL, canInc ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED, canInc,
                    mx, my, tip, "增加最大法术槽位（上限 15）");
            cx += 22;

            int equipW = 54;
            if (cx + equipW < x + w - 28) {
                action(gg, headerButtons, "spell:must_equip", cx, cy, equipW, 17,
                        spellDraft.mustEquip ? "✓ 需佩戴" : "○ 需佩戴", null,
                        spellDraft.mustEquip ? VaeTheme.BG_SELECTED_PURPLE : VaeTheme.BG_CONTROL,
                        spellDraft.mustEquip ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED,
                        awaitingSave == null, mx, my, tip,
                        "开启：仅穿戴在护甲/饰品栏才可施法；关闭：手持该物品即可直接施法（武器推荐关闭）");
                cx += equipW + 4;
            }
            int wheelW = 48;
            if (cx + wheelW < x + w - 28) {
                action(gg, headerButtons, "spell:wheel", cx, cy, wheelW, 17,
                        spellDraft.spellWheel ? "✓ 轮盘" : "○ 轮盘", null,
                        spellDraft.spellWheel ? VaeTheme.BG_SELECTED_PURPLE : VaeTheme.BG_CONTROL,
                        spellDraft.spellWheel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED,
                        awaitingSave == null, mx, my, tip,
                        "开启后该物品绑定的法术会显示在铁魔法快捷施法轮盘中");
            }
        }

        int revertX = x + w - 24;
        boolean canRevert = awaitingSave == null && spellDraft.modified;
        action(gg, headerButtons, "spell:revert", revertX, cy, 18, 17, "", VaeIcon.RESET,
                VaeTheme.BG_CONTROL, canRevert ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_DISABLED,
                canRevert, mx, my, tip, "还原当前物品的所有铁魔法法术改动");
    }

    private void renderSpellEmpty(GuiGraphics gg, int x, int y, int w) {
        VaeDrawHelper.drawBox(gg, x, y, w, 24, VaeTheme.BG_CARD, VaeTheme.BORDER_SUBTLE);
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim("尚未绑定法术，点上方「+ 绑定法术」可为任意物品赋予铁魔法技能", w - 16),
                x + 8, y + 8, VaeTheme.TEXT_MUTED);
    }

    private void renderSpellRow(GuiGraphics gg, SpellEntry entry, int index, int x, int y, int w, int clippedY,
                                int mx, int my, List<String> tip) {
        int cardH = 33;
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, cardH);
        SpellInfo info = IronsSpellbooksBridge.getSpellInfo(entry.spellId);
        int schoolColor = info != null ? info.schoolColor() : VaeTheme.ACCENT_PURPLE;
        String displayName = info != null ? info.displayName() : IronsSpellbooksBridge.getSpellDisplayName(entry.spellId);
        int normalMax = info != null ? info.maxLevel() : 10;
        boolean overMax = info != null && entry.level > normalMax;

        VaeDrawHelper.drawBox(gg, x, y, w, cardH,
                hovered ? VaeTheme.BG_CARD_HOVER : VaeTheme.BG_CARD,
                hovered ? VaeTheme.BORDER_HOVER : VaeTheme.BORDER_SUBTLE);
        gg.fill(x + 1, y + 2, x + 3, y + cardH - 2, schoolColor);

        int textX = x + 9;
        if (info != null && info.iconTexture() != null) {
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            gg.blit(info.iconTexture(), x + 7, y + 9, 14, 14, 0, 0, 16, 16, 16, 16);
            textX = x + 25;
        }

        int cy = y + 8;
        int delX = x + w - 24;
        int replaceW = 30;
        int replaceX = delX - replaceW - 3;
        int plusX = replaceX - STEPPER_W - 4;
        int lvW = 34;
        int lvX = plusX - lvW - 2;
        int minusX = lvX - STEPPER_W - 2;

        if (y + cardH <= clippedY + 4) {
            iconRowButton(gg, delX, cy, 18, VaeIcon.TRASH, VaeTheme.BG_DANGER, VaeTheme.ACCENT_RED, mx, my, tip, "移除此绑定法术");
            boolean repHov = VaeDrawHelper.hit(mx, my, replaceX, cy, replaceW, ROW_CONTROL_H);
            VaeDrawHelper.drawButtonBox(gg, replaceX, cy, replaceW, ROW_CONTROL_H, "替换",
                    VaeTheme.BG_CONTROL, VaeTheme.BORDER_SUBTLE, VaeTheme.ACCENT_CYAN, repHov);
            if (repHov) tip.add("点击替换为其他铁魔法法术");

            rowButton(gg, minusX, cy, STEPPER_W, "−", VaeTheme.TEXT_SECONDARY, mx, my);
            VaeDrawHelper.drawBox(gg, lvX, cy, lvW, ROW_CONTROL_H, VaeTheme.BG_INPUT,
                    overMax ? VaeTheme.ACCENT_GOLD : VaeTheme.BORDER_SUBTLE);
            String lvText = "Lv." + entry.level;
            VaeDrawHelper.drawText(gg, lvText, lvX + (lvW - VaeDrawHelper.textWidth(lvText)) / 2f, cy + 4,
                    overMax ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_PRIMARY);
            if (VaeDrawHelper.hit(mx, my, lvX, cy, lvW, ROW_CONTROL_H)) {
                tip.add("法术等级 Lv." + entry.level + (info != null ? "（常规上限 Lv." + normalMax + "）" : ""));
                tip.add("按住 Shift 点击 +/− 可每次调整 5 级");
            }
            rowButton(gg, plusX, cy, STEPPER_W, "+", VaeTheme.TEXT_SECONDARY, mx, my);
        }

        int textMaxW = Math.max(30, minusX - textX - 6);
        String trimmedName = VaeDrawHelper.trim(displayName, textMaxW);
        VaeDrawHelper.drawText(gg, trimmedName, textX, y + 5, VaeTheme.TEXT_PRIMARY);
        if (info != null) {
            int bx = textX + VaeDrawHelper.textWidth(trimmedName) + 4;
            int badgeW = VaeDrawHelper.textWidth(info.schoolName()) + 8;
            if (bx + badgeW <= minusX - 6) {
                VaeDrawHelper.drawBadge(gg, bx, y + 3, info.schoolName(), schoolColor);
            }
        }
        String subLine = overMax
                ? "超出常规满级 Lv." + normalMax + "（仍可正常生效）"
                : (info != null ? info.castTypeLabel() + " · 常规 Lv." + info.minLevel() + "~" + normalMax : entry.spellId);
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(subLine, textMaxW), textX, y + 19,
                overMax ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_MUTED);

        activeSpellZones.add(new SpellRowHitZone(index, x, y, w, Math.min(cardH, Math.max(0, clippedY - y)),
                minusX, plusX, replaceX, replaceW, delX, 18));

        if (hovered && tip.isEmpty()) {
            tip.add(displayName + (advancedMode ? " (" + entry.spellId + ")" : ""));
            if (info != null) {
                tip.add("学派: " + info.schoolName() + " · 施法: " + info.castTypeLabel());
                tip.add("常规等级: Lv." + info.minLevel() + "~" + info.maxLevel() + " · 基础耗蓝: " + info.baseManaCost());
            }
            tip.add("自带绑定法术（已锁定不可拆卸，可灌注装备可在奥术铁砧替换）");
            tip.add("按住 Shift 点击 +/− 每次增减 5 级");
        }
    }

    private void renderAttributeRow(GuiGraphics gg, EditableAttrRow row, int index, int x, int y, int w,
                                    int mx, int my, List<String> tip) {
        String name = AttributeSemanticRegistry.getInstance().getLocalizedName(row.attributeId);
        String diffText = buildAttrDiffText(row);
        int diffColor = buildAttrDiffColor(row);
        String badge = row.removed ? "已移除" : row.isPureAddition ? "新增" : row.fromBatchOnly && !row.modifiedByUser ? "含批量" : "";
        int badgeColor = row.removed ? VaeTheme.ACCENT_RED : row.isPureAddition ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_CYAN;
        drawRowCardHeader(gg, x, y, w, name, badge, badgeColor, diffText, diffColor,
                row.attributeId, row.semantic.category(), null, null, mx, my);

        int cy = y + ROW_CONTROLS_Y;
        int delX = x + w - 24;
        boolean canRevert = row.isBaseline && (row.modifiedByUser || row.removed);
        int revertX = canRevert ? delX - 21 : -1;
        int rightEdge = canRevert ? revertX - 5 : delX - 5;

        int plusX = rightEdge - STEPPER_W;
        int valW = 56;
        int valX = plusX - valW - 3;
        int minusX = valX - STEPPER_W - 3;
        boolean showOperation = advancedMode || !row.isBaseline || row.operation != AttributeOperationMode.ADDITION;
        int opW = 46;
        int opX = showOperation ? minusX - opW - 5 : -1;
        int slX = x + 9;
        int slW = (showOperation ? opX : minusX) - slX - 8;

        if (canRevert) {
            iconRowButton(gg, revertX, cy, 18, VaeIcon.RESET, VaeTheme.BG_CONTROL, VaeTheme.ACCENT_GOLD, mx, my, tip, "还原此项到原始值");
        }
        if (!row.removed) {
            iconRowButton(gg, delX, cy, 18, VaeIcon.TRASH, VaeTheme.BG_DANGER, VaeTheme.ACCENT_RED, mx, my, tip,
                    row.isBaseline ? "移除/隐藏此固有属性" : "删除此新增属性");
            double ratio = (row.currentValue - row.semantic.softMin()) / Math.max(0.001, row.semantic.softMax() - row.semantic.softMin());
            VaeDrawHelper.drawSlider(gg, slX, cy, slW, ROW_CONTROL_H, ratio, VaeTheme.ACCENT_BLUE, ratio < 0 || ratio > 1);
            if (showOperation) {
                String operation = switch (row.operation) {
                    case ADDITION -> "直接值";
                    case MULTIPLY_BASE -> "百分比%";
                    case MULTIPLY_TOTAL -> "乘区%";
                };
                rowButton(gg, opX, cy, opW, operation, VaeTheme.ACCENT_CYAN, mx, my);
                if (VaeDrawHelper.hit(mx, my, opX, cy, opW, ROW_CONTROL_H)) {
                    tip.add(row.operation.getFriendlyLabel());
                    tip.add(row.operation.getExplanation());
                    if (!advancedMode) tip.add("简易模式仅在「直接值 / 百分比%」间切换");
                }
            }
            rowButton(gg, minusX, cy, STEPPER_W, "−", VaeTheme.TEXT_SECONDARY, mx, my);
            if (inlineRowIndex != index) {
                boolean valHov = VaeDrawHelper.hit(mx, my, valX, cy, valW, ROW_CONTROL_H);
                VaeDrawHelper.drawInputCell(gg, valX, cy, valW, ROW_CONTROL_H, formatRowDisplay(row), VaeTheme.TEXT_PRIMARY, valHov);
                if (valHov) tip.add("点击可直接输入数字或算式（如 7*1.5）");
            }
            rowButton(gg, plusX, cy, STEPPER_W, "+", VaeTheme.TEXT_SECONDARY, mx, my);
        } else {
            VaeDrawHelper.drawText(gg, "已标记移除（点右侧 ↺ 可随时恢复）", x + 10, cy + 4, VaeTheme.TEXT_MUTED);
        }

        activeRowZones.add(new RowHitZone(false, index, x, y, w, EDITOR_ROW - 3,
                revertX, 18, row.removed ? -1 : delX, 18,
                opX, opW, plusX, valX, valW, minusX, slX, slW));
        if (VaeDrawHelper.hit(mx, my, x, y, w, ROW_CONTROLS_Y) && tip.isEmpty()) {
            tip.add(name);
            if (advancedMode) tip.add(row.attributeId);
            if (row.isBaseline) tip.add("原始值: " + formatValueForSemantic(row.semantic, row.baselineDisplayValue, row.operation, false));
            if (!row.semantic.shortDesc().isBlank()) tip.add(row.semantic.shortDesc());
            if (!row.traces.isEmpty()) tip.addAll(row.traces);
            tip.add("点击数值可输入算式 · 按住 Shift 点击 +/− 加速步进 · Ctrl 精细步进");
        }
    }

    private String buildAttrDiffText(EditableAttrRow row) {
        if (row.removed) {
            return "原 " + formatValueForSemantic(row.semantic, row.baselineDisplayValue, row.operation, false);
        }
        if (row.isPureAddition) {
            return formatRowDisplay(row);
        }
        if (!row.isBaseline) {
            return formatRowDisplay(row);
        }
        double diff = row.currentValue - row.baselineDisplayValue;
        if (!row.modifiedByUser && Math.abs(diff) < 0.0001) {
            return "原值 " + formatRowDisplay(row);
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
        if (row.removed) return VaeTheme.ACCENT_RED;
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

    private void renderNbtRow(GuiGraphics gg, EditableNbtRow row, int index, int x, int y, int w,
                              int mx, int my, List<String> tip) {
        String diffText;
        int diffColor;
        if (row.def.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
            diffText = row.modified && row.origBool != row.boolValue
                    ? (row.origBool ? "开启" : "关闭") + " → " + (row.boolValue ? "开启" : "关闭")
                    : (row.boolValue ? "已开启" : "已关闭");
            diffColor = row.modified ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_MUTED;
        } else {
            diffText = row.modified && Math.abs(row.numValue - row.origNum) > 0.0001
                    ? AttributeSemantic.formatCompact(row.origNum) + " → " + AttributeSemantic.formatCompact(row.numValue)
                    : "当前 " + AttributeSemantic.formatCompact(row.numValue);
            diffColor = row.modified ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_MUTED;
        }
        drawRowCardHeader(gg, x, y, w, row.def.zhName(), row.def.badgeLabel(), VaeTheme.ACCENT_PURPLE,
                diffText, diffColor, null, null, row.def.adapterId(), row.def.key(), mx, my);

        int cy = y + ROW_CONTROLS_Y;
        int revertX = x + w - 24;
        int plusX = revertX - STEPPER_W - 5;
        int valW = 56;
        int valX = plusX - valW - 3;
        int minusX = valX - STEPPER_W - 3;
        int slX = x + 9;
        int slW = minusX - slX - 8;

        iconRowButton(gg, revertX, cy, 18, VaeIcon.RESET, VaeTheme.BG_CONTROL,
                row.modified ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_DISABLED, mx, my, tip, "还原此项到原始值");

        if (row.def.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
            valX = revertX - 72;
            valW = 66;
            boolean hov = VaeDrawHelper.hit(mx, my, valX, cy, valW, ROW_CONTROL_H);
            VaeDrawHelper.drawButtonBox(gg, valX, cy, valW, ROW_CONTROL_H,
                    row.boolValue ? "✓ 已开启" : "○ 已关闭",
                    row.boolValue ? VaeTheme.BG_SUCCESS : VaeTheme.BG_CONTROL,
                    row.boolValue ? VaeTheme.ACCENT_GREEN : VaeTheme.BORDER_SUBTLE,
                    row.boolValue ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_SECONDARY, hov);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(row.def.description(), Math.max(20, valX - x - 16)),
                    x + 10, cy + 4, VaeTheme.TEXT_MUTED);
        } else {
            double ratio = (row.numValue - row.def.min()) / Math.max(0.001, row.def.max() - row.def.min());
            VaeDrawHelper.drawSlider(gg, slX, cy, slW, ROW_CONTROL_H, ratio, VaeTheme.ACCENT_PURPLE, false);
            rowButton(gg, minusX, cy, STEPPER_W, "−", VaeTheme.TEXT_SECONDARY, mx, my);
            if (inlineRowIndex != -(index + 2)) {
                boolean valHov = VaeDrawHelper.hit(mx, my, valX, cy, valW, ROW_CONTROL_H);
                VaeDrawHelper.drawInputCell(gg, valX, cy, valW, ROW_CONTROL_H,
                        AttributeSemantic.formatCompact(row.numValue), VaeTheme.TEXT_PRIMARY, valHov);
                if (valHov) tip.add("点击可直接输入数值或算式");
            }
            rowButton(gg, plusX, cy, STEPPER_W, "+", VaeTheme.TEXT_SECONDARY, mx, my);
        }
        activeRowZones.add(new RowHitZone(true, index, x, y, w, EDITOR_ROW - 3,
                revertX, 18, -1, 0, -1, 0, plusX, valX, valW, minusX, slX, slW));
        if (VaeDrawHelper.hit(mx, my, x, y, w, ROW_CONTROLS_Y) && tip.isEmpty()) {
            tip.addAll(List.of(row.def.zhName(), row.def.description()));
        }
    }

    private void drawRowCardHeader(GuiGraphics gg, int x, int y, int w, String name,
                                   String badge, int badgeColor, String rightText, int rightColor,
                                   @Nullable String attrId, @Nullable AttributeCategory category,
                                   @Nullable String nbtAdapterId, @Nullable String nbtKey, int mx, int my) {
        int h = EDITOR_ROW - 3;
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, h);
        VaeDrawHelper.drawBox(gg, x, y, w, h,
                hovered ? VaeTheme.BG_CARD_HOVER : VaeTheme.BG_CARD,
                hovered ? VaeTheme.BORDER_HOVER : VaeTheme.BORDER_SUBTLE);
        boolean hasIcon = false;
        if (attrId != null) {
            hasIcon = VaeAttributeIcons.drawAttributeIcon(gg, attrId, x + 7, y + 5, 12);
        } else if (nbtAdapterId != null) {
            hasIcon = VaeAttributeIcons.drawNbtIcon(gg, nbtAdapterId, nbtKey, x + 7, y + 5, 12);
        }
        int titleX;
        if (hasIcon) {
            titleX = x + 23;
        } else {
            int accent = category != null ? category.getAccentColor() : VaeTheme.ACCENT_PURPLE;
            gg.fill(x + 7, y + 8, x + 10, y + 14, accent);
            titleX = x + 14;
        }
        int rightW = VaeDrawHelper.textWidth(rightText);
        int badgeW = badge.isEmpty() ? 0 : VaeDrawHelper.textWidth(badge) + 12;
        int nameMax = Math.max(30, x + w - rightW - badgeW - titleX - 14);
        String trimmedName = VaeDrawHelper.trim(name, nameMax);
        VaeDrawHelper.drawText(gg, trimmedName, titleX, y + 7, VaeTheme.TEXT_PRIMARY);
        if (!badge.isEmpty()) {
            int bx = titleX + 4 + VaeDrawHelper.textWidth(trimmedName);
            if (bx + badgeW <= x + w - rightW - 10) {
                VaeDrawHelper.drawBadge(gg, bx, y + 5, badge, badgeColor);
            }
        }
        VaeDrawHelper.drawText(gg, rightText, x + w - rightW - 8, y + 7, rightColor);
    }

    private void iconRowButton(GuiGraphics gg, int x, int y, int w, VaeIcon icon, int bg, int fg,
                               int mx, int my, List<String> tip, String help) {
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, ROW_CONTROL_H);
        VaeDrawHelper.drawControl(gg, x, y, w, ROW_CONTROL_H, bg, VaeTheme.BORDER_SUBTLE, hovered);
        icon.draw(gg, x + (w - 11) / 2, y + (ROW_CONTROL_H - 11) / 2, 11, fg);
        if (hovered && help != null && !help.isBlank()) tip.add(help);
    }

    private void rowButton(GuiGraphics gg, int x, int y, int w, String label, int color, int mx, int my) {
        boolean hovered = VaeDrawHelper.hit(mx, my, x, y, w, ROW_CONTROL_H);
        if ("+".equals(label) || "−".equals(label)) {
            VaeDrawHelper.drawControl(gg, x, y, w, ROW_CONTROL_H, VaeTheme.BG_CONTROL, VaeTheme.BORDER_SUBTLE, hovered);
            ("+".equals(label) ? VaeIcon.ADD : VaeIcon.MINUS).draw(gg, x + 3, y + 3, 10, color);
            return;
        }
        VaeDrawHelper.drawButtonBox(gg, x, y, w, ROW_CONTROL_H, label,
                VaeTheme.BG_CONTROL, VaeTheme.BORDER_SUBTLE, color, hovered);
    }

    private void renderAnalysis(GuiGraphics gg, int mx, int my, List<String> tip) {
        analysis.ensureTabForMode(advancedMode);
        VaeDrawHelper.drawBox(gg, rightX, bodyY, rightW, bodyH, VaeTheme.BG_PANEL, VaeTheme.BORDER_SUBTLE);
        int x = rightX + GAP;
        int w = rightW - 2 * GAP;
        panelTitle(gg, VaeIcon.CHART, "实时效果预览", x, bodyY + 8, w);
        String[] tabs = advancedMode ? new String[]{"游戏内预览", "实战提升", "底层数据"} : new String[]{"游戏内预览", "实战提升"};
        int tabW = (w - (tabs.length - 1) * 3) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            boolean act = analysis.tab() == i;
            action(gg, analysisButtons, "analysis:" + i, x + i * (tabW + 3), bodyY + 28, tabW, 18,
                    tabs[i], null, act ? VaeTheme.BG_CARD_SELECTED : VaeTheme.BG_CONTROL,
                    act ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, true, mx, my, tip, null);
        }
        int y = bodyY + 52;
        int h = bodyY + bodyH - y - GAP;
        analysis.render(this, gg, x, y, w, h, mx, my, selectedStack, activeSlot, selectedItemId, instanceMode,
                this::collectCandidateAttrEntries, collectNbtPreviewEntries(),
                origSpellState, spellDraft != null ? spellDraft.toState() : null, draftChanges > 0);
    }

    private void panelTitle(GuiGraphics gg, VaeIcon icon, String title, int x, int y, int w) {
        icon.draw(gg, x, y + 1, 12, VaeTheme.ACCENT_BLUE);
        VaeDrawHelper.drawHeading(gg, title, x + 18, y, w - 18, VaeTheme.TEXT_PRIMARY);
    }

    private void renderBottomBar(GuiGraphics gg, int mx, int my, List<String> tip) {
        int y = winY + winH - 32;
        gg.fill(winX + 1, y, winX + winW - 1, winY + winH - 1, VaeTheme.BG_HEADER);
        gg.fill(winX + 1, y, winX + winW - 1, y + 1, VaeTheme.BORDER_SUBTLE);
        int x = winX + GAP;
        action(gg, bottomButtons, "reset", x, y + 6, 62, 20, "恢复默认", null,
                VaeTheme.BG_DANGER, VaeTheme.ACCENT_RED, awaitingSave == null, mx, my, tip,
                instanceMode ? "还原这件物品的所有单件修改" : "移除此物品 ID 的所有自定义规则");
        int statusX = x + 68;
        if (draftChanges > 0 && awaitingSave == null) {
            action(gg, bottomButtons, "discard", statusX, y + 6, 58, 20, "放弃修改", null,
                    VaeTheme.BG_CONTROL, VaeTheme.TEXT_SECONDARY, true, mx, my, tip, "撤销本次未保存的所有草稿改动");
            statusX += 64;
        }
        int saveW = draftChanges > 0 ? 96 : 86;
        int saveX = winX + winW - saveW - GAP;
        int templateX = saveX - 66;
        action(gg, bottomButtons, "preset", templateX, y + 6, 60, 20, "存为模板", null,
                VaeTheme.BG_CONTROL, VaeTheme.TEXT_SECONDARY, awaitingSave == null, mx, my, tip, "把当前词条保存成可复用模板");
        boolean pending = awaitingSave != null;
        String status = pending ? "等待服务端确认…" : draftChanges > 0 ? draftChanges + " 项未保存" : "已同步生效";
        int color = draftChanges > 0 ? VaeTheme.ACCENT_GOLD : VaeTheme.ACCENT_GREEN;
        if (templateX - statusX > 50) {
            (draftChanges > 0 ? VaeIcon.WARNING : VaeIcon.CHECK).draw(gg, statusX + 2, y + 11, 10, color);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(status, templateX - statusX - 20), statusX + 16, y + 12, color);
        }
        String saveLbl = pending ? "保存中…" : draftChanges > 0 ? "保存生效(" + draftChanges + ")" : "保存并应用";
        action(gg, bottomButtons, "save", saveX, y + 6, saveW, 20, saveLbl, VaeIcon.SAVE,
                draftChanges > 0 && !pending ? VaeTheme.ACCENT_BLUE : VaeTheme.BG_CONTROL,
                draftChanges > 0 && !pending ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_MUTED,
                draftChanges > 0 && !pending, mx, my, tip, "保存并即时生效（Ctrl+S）");
    }

    private void renderMoreMenu(GuiGraphics gg, int mx, int my, List<String> tip) {
        String[][] actions = {
                {"batch", "批量修改向导"}, {"manager", "规则与备份管理"}, {"templates", "套装模板管理"},
                {"undo", !draftUndo.isEmpty() ? "撤销上一步草稿" : "撤销已保存操作"},
                {"redo", !draftRedo.isEmpty() ? "重做草稿编辑" : "重做已保存操作"},
                {"advanced", advancedMode ? "切换回简易视图（推荐）" : "切换至高级视图"},
                {"scale", "界面缩放 · " + getScaleModeLabel()},
                {"compact", compactMode ? "展开完整工作台" : "紧凑快速编辑视图"}
        };
        int w = 138;
        int x = winX + winW - w - 12;
        int y = winY + 36;
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 260);
        VaeDrawHelper.drawBox(gg, x, y, w, 8 + actions.length * 19, VaeTheme.BG_FLOATING, VaeTheme.BORDER_ACCENT);
        for (int i = 0; i < actions.length; i++) {
            String[] item = actions[i];
            action(gg, popupButtons, item[0], x + 4, y + 4 + i * 19, w - 8, 17, item[1], null,
                    VaeTheme.BG_CONTROL, VaeTheme.TEXT_PRIMARY, true, mx, my, tip, null);
        }
        gg.pose().popPose();
    }

    private void renderPresets(GuiGraphics gg, int mx, int my, List<String> tip) {
        List<RulePreset> presets = getAllPresets();
        int x = centerX + GAP;
        int y = Math.min(editorListTop - 3, winY + winH - 118);
        int w = Math.min(238, centerW - 16);
        int visible = Math.min(presets.size(), Math.max(1, (winY + winH - y - 37) / 28));
        int h = visible * 28 + 10;
        presetScroll = Mth.clamp(presetScroll, 0, Math.max(0, presets.size() - visible));
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 260);
        VaeDrawHelper.drawBox(gg, x, y, w, h, VaeTheme.BG_FLOATING, VaeTheme.BORDER_ACCENT);
        for (int i = 0; i < visible; i++) {
            int index = i + presetScroll;
            RulePreset preset = presets.get(index);
            int itemY = y + 5 + i * 28;
            action(gg, popupButtons, "preset:" + index, x + 5, itemY, w - VaeScrollbar.BAR_WIDTH - 12, 25, preset.name, null,
                    VaeTheme.BG_CARD, VaeTheme.TEXT_PRIMARY, true, mx, my, tip, preset.description);
        }
        presetScrollbar.draw(gg, x + w - VaeScrollbar.BAR_WIDTH - 3, y + 5, h - 10,
                presetScroll, visible, presets.size(), mx, my);
        gg.pose().popPose();
    }

    private void renderConfirmation(GuiGraphics gg, int mx, int my, List<String> tip) {
        int w = Math.min(308, winW - 32);
        int x = (vWidth - w) / 2;
        List<String> lines = VaeDrawHelper.wrap(confirmation.message(), w - 24);
        int h = 76 + 12 * (lines.size() - 1);
        int y = (vHeight - h) / 2;
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 300);
        gg.fill(0, 0, vWidth, vHeight, VaeTheme.MODAL_DIM);
        VaeDrawHelper.drawBox(gg, x, y, w, h, VaeTheme.BG_FLOATING, VaeTheme.BORDER_ACCENT);
        VaeIcon.WARNING.draw(gg, x + 12, y + 10, 13, VaeTheme.ACCENT_GOLD);
        VaeDrawHelper.drawHeading(gg, confirmation.title(), x + 33, y + 10, w - 45, VaeTheme.TEXT_PRIMARY);
        for (int i = 0; i < lines.size(); i++) {
            VaeDrawHelper.drawText(gg, lines.get(i), x + 12, y + 32 + i * 12, VaeTheme.TEXT_SECONDARY);
        }
        int buttonY = y + h - 28;
        action(gg, popupButtons, "cancel", x + w - 148, buttonY, 66, 20, confirmation.cancelLabel(), null,
                VaeTheme.BG_CONTROL, VaeTheme.TEXT_PRIMARY, true, mx, my, tip, null);
        action(gg, popupButtons, "confirm", x + w - 76, buttonY, 64, 20, confirmation.acceptLabel(), null,
                VaeTheme.ACCENT_RED, VaeTheme.TEXT_DARK, true, mx, my, tip, null);
        gg.pose().popPose();
    }

    private void action(GuiGraphics gg, List<ButtonRect> hits, String id, int x, int y, int w, int h,
                        String label, @Nullable VaeIcon icon, int background, int color, boolean enabled,
                        int mx, int my, List<String> tip, @Nullable String help) {
        ButtonRect button = new ButtonRect(id, x, y, w, h);
        boolean hovered = button.hit(mx, my);
        if (enabled) hits.add(button);
        if (hovered && help != null && !help.isBlank()) tip.add(help);
        int border = background == VaeTheme.BG_CARD_SELECTED ? VaeTheme.BORDER_ACCENT
                : background == VaeTheme.BG_SELECTED_PURPLE ? VaeTheme.BORDER_MAGIC : VaeTheme.BORDER_SUBTLE;
        if (icon == null) {
            VaeDrawHelper.drawButtonBox(gg, x, y, w, h, label, background, border,
                    enabled ? color : VaeTheme.TEXT_DISABLED, hovered && enabled);
            return;
        }
        boolean solidBright = background == VaeTheme.ACCENT_BLUE || background == VaeTheme.ACCENT_GREEN
                || background == VaeTheme.ACCENT_RED || background == VaeTheme.ACCENT_GOLD;
        int foreground = !enabled ? VaeTheme.TEXT_DISABLED
                : (color == VaeTheme.TEXT_DARK && !solidBright ? VaeTheme.TEXT_PRIMARY : color);
        VaeDrawHelper.drawControl(gg, x, y, w, h, background, border, hovered && enabled);
        int iconSize = 12;
        int labelW = label.isEmpty() ? 0 : VaeDrawHelper.textWidth(label) + 5;
        int iconX = x + Math.max(4, (w - iconSize - labelW) / 2);
        icon.draw(gg, iconX, y + (h - iconSize) / 2, iconSize, foreground);
        if (!label.isEmpty()) {
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(label, x + w - iconX - iconSize - 6),
                    iconX + iconSize + 5, y + (h - 9) / 2, foreground);
        }
    }

    private List<RulePreset> getAllPresets() {
        List<RulePreset> all = new ArrayList<>(VaeRuleSet.getBuiltInPresets());
        all.addAll(RuleEngine.getInstance().getRuleSet().customPresets);
        return all;
    }

    private void openModDropdown() {
        if (modBtnRect == null) return;
        List<SearchableDropdownOverlay.Option> options = VaeModMeta.buildModOptions(modItemCounts, "全部模组", true);
        dropdown.open(modBtnRect.x(), modBtnRect.y(), modBtnRect.w(), modBtnRect.h(), vWidth, vHeight,
                true, "搜索模组名或拼音…", options, List.of(), "", activeModFilter, picked -> {
                    activeModFilter = picked;
                    itemScroll = 0;
                    refreshFilteredItems();
                });
    }

    private void openSlotDropdown() {
        if (slotBtnRect == null) return;
        SlotTarget defaultSlot = ItemClassifier.resolveDefaultSlot(selectedStack);
        List<SearchableDropdownOverlay.Option> primary = new ArrayList<>();
        List<SearchableDropdownOverlay.Option> secondary = new ArrayList<>();
        for (SlotTarget slot : availableSlots) {
            boolean valid = ItemClassifier.isSlotNaturallyValid(selectedStack, slot);
            boolean isDef = slot.equals(defaultSlot);
            String badge = isDef ? "推荐" : (valid ? "可用" : "非常规");
            int accent = isDef ? VaeTheme.ACCENT_GREEN : (valid ? VaeTheme.ACCENT_BLUE : VaeTheme.ACCENT_GOLD);
            var opt = new SearchableDropdownOverlay.Option(
                    slot.getId(), slot.getDisplayName(), "", badge, accent, slot.getId() + " " + slot.getDisplayName());
            if (valid) primary.add(opt);
            else secondary.add(opt);
        }
        dropdown.open(slotBtnRect.x(), slotBtnRect.y(), slotBtnRect.w(), slotBtnRect.h(), vWidth, vHeight,
                false, "", primary, secondary, "其他非常规槽位（高级）", activeSlot.getId(), picked -> {
                    SlotTarget next = SlotTarget.parse(picked);
                    if (next.equals(activeSlot)) return;
                    changeTarget("切换槽位", () -> {
                        activeSlot = next;
                        editorScroll = 0;
                        reloadEditorRows();
                    });
                });
    }

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (confirmation != null) {
            ButtonRect hit = hitButton(popupButtons, mx, my);
            if (hit != null && button == 0) {
                Runnable accepted = confirmation.accepted();
                confirmation = null;
                popupButtons.clear();
                if ("confirm".equals(hit.id())) accepted.run();
            }
            return true;
        }
        if (dropdown.isOpen()) {
            return dropdown.mouseClicked(mx, my, button);
        }
        if (moreOpen || presetDropdownOpen) {
            if (presetDropdownOpen && presetScrollbar.mouseClicked(mx, my, button, s -> presetScroll = s)) {
                return true;
            }
            ButtonRect hit = hitButton(popupButtons, mx, my);
            moreOpen = false;
            presetDropdownOpen = false;
            if (hit != null && button == 0) {
                if (hit.id().startsWith("preset:")) {
                    applyPreset(getAllPresets().get(Integer.parseInt(hit.id().substring(7))));
                } else {
                    handleToolbar(hit.id());
                }
            }
            return true;
        }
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
            activeSpellZones.clear();
        })) {
            return true;
        }
        if (showRightPanel && analysis.mouseClicked(mx, my, button)) {
            return true;
        }

        ButtonRect hit = hitButton(libraryButtons, mx, my);
        if (hit != null && (button == 0 || ("mod".equals(hit.id()) && button == 1))) {
            handleLibrary(hit.id(), button);
            return true;
        }
        if (button != 0) return super.mouseClickedScaled(mx, my, button);
        hit = hitButton(topButtons, mx, my);
        if (hit != null) {
            handleToolbar(hit.id());
            return true;
        }
        hit = hitButton(bottomButtons, mx, my);
        if (hit != null) {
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
            analysis.selectTab(Integer.parseInt(hit.id().substring("analysis:".length())));
            return true;
        }
        hit = hitButton(headerButtons, mx, my);
        if (hit != null) {
            handleEditor(hit.id());
            return true;
        }
        if (awaitingSave == null && showEditor && my >= editorListTop && my < editorListBottom) {
            for (SpellRowHitZone sz : activeSpellZones) {
                if (!VaeDrawHelper.hit(mx, my, sz.x, sz.y, sz.w, sz.h)) continue;
                if (dispatchSpellRowClick(sz, mx, my)) return true;
            }
            for (RowHitZone zone : activeRowZones) {
                if (!VaeDrawHelper.hit(mx, my, zone.x, zone.y, zone.w, zone.h)) continue;
                if (zone.isNbt ? dispatchNbtRowClick(zone, mx, my) : dispatchAttrRowClick(zone, mx, my)) return true;
            }
        }
        return super.mouseClickedScaled(mx, my, button);
    }

    @Nullable
    private ButtonRect hitButton(List<ButtonRect> buttons, double mx, double my) {
        for (ButtonRect button : buttons) {
            if (button.hit(mx, my)) return button;
        }
        return null;
    }

    private void handleToolbar(String id) {
        switch (id) {
            case "close" -> onClose();
            case "more" -> moreOpen = true;
            case "library" -> {
                if (showLibrary) {
                    if (view == View.EDITOR) libraryOpen = false;
                    view = View.EDITOR;
                } else {
                    libraryOpen = true;
                    view = View.LIBRARY;
                }
                computeLayout();
            }
            case "preview" -> {
                if (showRightPanel) {
                    if (view == View.EDITOR) analysisOpen = false;
                    view = View.EDITOR;
                } else {
                    analysisOpen = true;
                    view = View.ANALYSIS;
                }
                computeLayout();
            }
            case "compact" -> {
                compactMode = !compactMode;
                libraryOpen = !compactMode;
                view = View.EDITOR;
                computeLayout();
            }
            case "scale" -> {
                cycleScaleMode();
                computeUiScale();
                computeLayout();
            }
            case "advanced" -> {
                advancedMode = !advancedMode;
                analysis.ensureTabForMode(advancedMode);
            }
            case "manager", "templates", "batch" -> {
                if (awaitingSave != null) return;
                if ("batch".equals(id)) minecraft.setScreen(new BatchWizardScreen(this, null));
                else minecraft.setScreen(new RuleManagerScreen(this).openAtTab("templates".equals(id) ? 3 : 0));
            }
            case "undo" -> requestUndo(false);
            case "redo" -> requestUndo(true);
        }
    }

    private void requestUndo(boolean redo) {
        if (awaitingSave != null) return;
        if (!redo && !draftUndo.isEmpty()) {
            undoDraft();
            return;
        }
        if (redo && !draftRedo.isEmpty()) {
            redoDraft();
            return;
        }
        if (draftChanges > 0) {
            ClientRuleState.showToast("当前还有未保存草稿，可先点底部「放弃修改」");
            return;
        }
        if (redo ? ClientRuleState.canRedo() : ClientRuleState.canUndo()) {
            VaeNetwork.sendToServer(new UndoRedoC2SPacket(redo));
        }
    }

    private void handleLibrary(String id, int button) {
        switch (id) {
            case "clear" -> itemSearchBox.setValue("");
            case "mod" -> {
                if (button == 1) {
                    activeModFilter = "";
                    itemScroll = 0;
                    refreshFilteredItems();
                } else {
                    openModDropdown();
                }
                return;
            }
            case "inventory" -> onlyInventoryFilter = !onlyInventoryFilter;
            default -> {
                if (id.startsWith("category:")) activeCategory = id.substring("category:".length());
                if (id.startsWith("item:")) {
                    BrowserItem item = filteredItems.get(Integer.parseInt(id.substring(5)));
                    if (item.slot() == boundInventorySlot
                            && item.curioSlotId().equals(boundCurioSlotId)
                            && item.curioSlotIndex() == boundCurioSlotIndex
                            && ItemStack.matches(item.stack(), selectedStack)
                            && (item.preferredSlot() == null || item.preferredSlot().equals(activeSlot))) {
                        view = View.EDITOR;
                        computeLayout();
                        return;
                    }
                    changeTarget("切换物品", () -> {
                        selectItem(item.stack(), item.slot(), item.curioSlotId(), item.curioSlotIndex(), item.preferredSlot());
                        view = View.EDITOR;
                        computeLayout();
                    });
                    return;
                }
            }
        }
        itemScroll = 0;
        refreshFilteredItems();
    }

    private void handleEditor(String id) {
        if (awaitingSave != null && !"copy_id".equals(id)) return;
        switch (id) {
            case "copy_id" -> {
                minecraft.keyboardHandler.setClipboard(selectedItemId);
                ClientRuleState.showToast("已复制 " + selectedItemId);
            }
            case "preset_menu" -> {
                presetScroll = 0;
                presetDropdownOpen = true;
            }
            case "slot_switch" -> openSlotDropdown();
            case "scope_global" -> changeScope(false);
            case "scope_inst" -> changeScope(true);
            case "add_attr" -> {
                Set<String> existing = new LinkedHashSet<>();
                for (EditableAttrRow row : attrRows) {
                    if (!row.removed) existing.add(row.attributeId.toLowerCase(Locale.ROOT));
                }
                minecraft.setScreen(new AttributePickerModal(this, selectedStack, false, existing, this::addNewAttributeRow));
            }
            case "group:nbt" -> {
                nbtCollapsed = !nbtCollapsed;
                rebuildEditorLines();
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
                    ClientRuleState.showToast("已还原铁魔法法术改动（保存后生效）");
                }
            }
            default -> {
                if (id.startsWith("mult:")) applyWholeItemMultiplier(Double.parseDouble(id.substring(5)));
                if (id.startsWith("group:")) {
                    AttributeCategory group = AttributeCategory.valueOf(id.substring(6));
                    if (!collapsedGroups.remove(group)) collapsedGroups.add(group);
                    rebuildEditorLines();
                }
            }
        }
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
        minecraft.setScreen(new SpellPickerModal(this, existing, !isScroll, this::addBoundSpell));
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
            for (int i = 0; i < spellDraft.spells.size(); i++) {
                spellDraft.spells.get(i).index = i;
            }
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
        confirmation = new Confirmation(title, "当前有 " + draftChanges + " 项未保存修改。确定放弃草稿？",
                "放弃草稿", "继续编辑", change);
    }

    private void confirmReset() {
        setFocused(null);
        confirmation = new Confirmation("恢复原版默认",
                instanceMode ? "将还原当前这件物品的所有单件修改并清空草稿，确定继续？"
                        : "将移除 " + selectedStack.getHoverName().getString() + " 的单品全局规则并清空草稿（批量规则仍保留），确定继续？",
                "确认还原", "取消", this::resetCurrentItem);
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
            openInlineBox(z.index, z.valX, ctrlY, z.valW, ROW_CONTROL_H, formatRawInputNumber(row));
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
            openInlineBox(-(z.index + 2), z.valX, ctrlY, z.valW, ROW_CONTROL_H, AttributeSemantic.formatCompact(nr.numValue));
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

    private void openInlineBox(int encodedIdx, int x, int y, int w, int h, String initial) {
        if (y + h > editorListBottom) return;
        closeInlineBox(true);
        inlineRowIndex = encodedIdx;
        inlineNumberBox = new VaeEditBox(x, y, w, h, Component.literal("数值"));
        inlineNumberBox.setValue(initial);
        inlineNumberBox.setCursorPosition(initial.length());
        inlineNumberBox.setHighlightPos(0);
        addRenderableWidget(inlineNumberBox);
        setFocused(inlineNumberBox);
    }

    private void closeInlineBox(boolean commit) {
        if (inlineNumberBox == null) return;
        if (commit) {
            String txt = inlineNumberBox.getValue();
            if (inlineRowIndex >= 0 && inlineRowIndex < attrRows.size()) {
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
            } else if (inlineRowIndex <= -2) {
                int nIdx = -(inlineRowIndex + 2);
                if (nIdx >= 0 && nIdx < nbtRows.size()) {
                    EditableNbtRow nr = nbtRows.get(nIdx);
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
        }
        if (getFocused() == inlineNumberBox) setFocused(null);
        removeWidget(inlineNumberBox);
        inlineNumberBox = null;
        inlineRowIndex = -1;
    }

    @Override
    protected boolean mouseDraggedScaled(double mx, double my, int button, double dx, double dy) {
        if (dropdown.isOpen() && dropdown.mouseDragged(my)) return true;
        if (presetDropdownOpen && presetScrollbar.mouseDragged(my, s -> presetScroll = s)) return true;
        if (libraryScrollbar.mouseDragged(my, s -> {
            itemScroll = s;
            libraryButtons.clear();
        })) return true;
        if (editorScrollbar.mouseDragged(my, s -> {
            editorScroll = s;
            activeRowZones.clear();
            activeSpellZones.clear();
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
        return super.mouseDraggedScaled(mx, my, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mx, double my, int button) {
        dropdown.mouseReleased();
        presetScrollbar.mouseReleased();
        libraryScrollbar.mouseReleased();
        editorScrollbar.mouseReleased();
        analysis.mouseReleased();
        draggingRowIndex = -1;
        draggingNbtIndex = -1;
        return super.mouseReleasedScaled(mx, my, button);
    }

    private void updateRowFromSlider(EditableAttrRow row, double mx, int slX, int slW) {
        double ratio = Math.max(0.0, Math.min(1.0, (mx - slX) / Math.max(1.0, slW)));
        double val = row.semantic.softMin() + ratio * (row.semantic.softMax() - row.semantic.softMin());
        double step = Math.max(0.01, row.semantic.defaultStep());
        val = Math.round(val / step) * step;
        row.currentValue = Math.round(val * 1000.0) / 1000.0;
        row.modifiedByUser = true;
        updateDraft();
    }

    private void updateNbtFromSlider(EditableNbtRow nr, double mx, int slX, int slW) {
        double ratio = Math.max(0.0, Math.min(1.0, (mx - slX) / Math.max(1.0, slW)));
        double val = nr.def.min() + ratio * (nr.def.max() - nr.def.min());
        nr.numValue = nr.def.valueType() == NbtPropertyDef.ValueType.INT ? Math.round(val) : Math.round(val * 10.0) / 10.0;
        nr.modified = true;
        updateDraft();
    }

    @Override
    protected boolean mouseScrolledScaled(double mx, double my, double delta) {
        int dir = (int) -Math.signum(delta);
        if (confirmation != null) return true;
        if (dropdown.isOpen()) return dropdown.mouseScrolled(mx, my, delta);
        if (presetDropdownOpen) {
            presetScroll = Math.max(0, presetScroll + dir);
            return true;
        }
        if (moreOpen) return true;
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
            activeSpellZones.clear();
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
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && (moreOpen || presetDropdownOpen || view != View.EDITOR)) {
            moreOpen = false;
            presetDropdownOpen = false;
            if (view != View.EDITOR) {
                view = View.EDITOR;
                computeLayout();
            }
            return true;
        }
        if (inlineNumberBox != null && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            closeInlineBox(true);
            return true;
        }
        if (inlineNumberBox != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            closeInlineBox(false);
            return true;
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
        return confirmation != null || moreOpen || presetDropdownOpen || super.charTyped(codePoint, modifiers);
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

    private record ButtonRect(String id, int x, int y, int w, int h) {
        boolean hit(double mx, double my) {
            return VaeDrawHelper.hit(mx, my, x, y, w, h);
        }
    }

    private record RowHitZone(boolean isNbt, int index, int x, int y, int w, int h,
                              int revertX, int revertW, int delX, int delW,
                              int opX, int opW, int plusX, int valX, int valW, int minusX, int slX, int slW) {
    }

    private record SpellRowHitZone(int index, int x, int y, int w, int h,
                                   int minusX, int plusX,
                                   int replaceX, int replaceW, int delX, int delW) {
    }

    private enum View { EDITOR, LIBRARY, ANALYSIS }

    private enum LineType {
        ATTR_GROUP, ATTR_ROW,
        SPELL_HEADER, SPELL_CONTROLS, SPELL_ROW, SPELL_EMPTY,
        NBT_GROUP, NBT_ROW
    }

    private record BrowserItem(ItemStack stack, int slot, String curioSlotId, int curioSlotIndex,
                               @Nullable SlotTarget preferredSlot, String badge) {}

    private record Confirmation(String title, String message, String acceptLabel, String cancelLabel, Runnable accepted) {}

    private record RowState(double value, AttributeOperationMode operation, boolean modified, boolean flag) {}

    private record DraftSnapshot(List<EditableAttrRow> attrs, List<EditableNbtRow> nbts, @Nullable EditableSpellDraft spells) {}

    private record EditorLine(LineType type, @Nullable AttributeCategory group, int index, int count) {
        int height() {
            return switch (type) {
                case ATTR_GROUP, NBT_GROUP -> 22;
                case SPELL_HEADER -> 24;
                case SPELL_CONTROLS -> 26;
                case SPELL_EMPTY -> 28;
                case SPELL_ROW -> 36;
                case ATTR_ROW, NBT_ROW -> EDITOR_ROW;
            };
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
