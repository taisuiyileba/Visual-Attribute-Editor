package com.vae.network;

import com.google.gson.reflect.TypeToken;
import com.vae.compat.curios.CuriosBridge;
import com.vae.compat.enchantment.EnchantmentBridge;
import com.vae.engine.AttributeEventHandler;
import com.vae.engine.InstanceNbtEditor;
import com.vae.engine.RuleEngine;
import com.vae.engine.RuleStorageManager;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.NbtPropertyRule;
import com.vae.model.SlotTarget;
import com.vae.model.VaeRuleSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Type;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server-authoritative single-instance ItemStack editor packet.
 * Only transmits inventory slot index and edit instructions (NEVER trusts a client-constructed ItemStack!).
 */
public class EditInstanceStackC2SPacket {
    public static final int SLOT_MAINHAND = -1;
    public static final int SLOT_OFFHAND = -2;
    public static final String SAVED = "已成功修改此件物品";
    public static final String RESTORED = "已恢复此件物品的单件修改";
    public static final String RESTORE_PENDING = "已恢复可确认的修改，有 NBT 字段待处理，当前值和快照已保留";
    public static final String NO_SNAPSHOT = "此件物品尚未被单件修改过";
    public static final String TARGET_CHANGED = "物品或附魔已变化，请重新选择要编辑的物品";
    public static final String EDIT_FAILED = "有 NBT 修改未能安全应用，请检查物品当前状态";
    public static final String STACKED_BOOK = "请先把普通书拆成单本，再编辑附魔";

    private static final Type ENTRY_LIST_TYPE = new TypeToken<List<AttributeRuleEntry>>() {}.getType();
    private static final Type NBT_LIST_TYPE = new TypeToken<List<NbtPropertyRule>>() {}.getType();

    private final int inventorySlot;
    private final int mainHandIndex;
    private final String curioSlotId;
    private final int curioSlotIndex;
    private final String slotTargetId;
    private final String entriesJson;
    private final String nbtRulesJson;
    private final boolean restoreOriginal;
    private final CompoundTag expectedTarget;
    private final UUID requestId;

    public EditInstanceStackC2SPacket(UUID requestId, int inventorySlot, int mainHandIndex, ItemStack expectedStack, SlotTarget target,
                                      List<AttributeRuleEntry> entries, List<NbtPropertyRule> nbtRules,
                                      boolean restoreOriginal) {
        this(requestId, inventorySlot, mainHandIndex, "", -1, target != null ? target.getId() : "vanilla:mainhand",
                entries != null ? VaeRuleSet.GSON.toJson(entries) : "[]",
                nbtRules != null ? VaeRuleSet.GSON.toJson(nbtRules) : "[]",
                restoreOriginal, captureTarget(expectedStack));
    }

    public static EditInstanceStackC2SPacket forCurio(UUID requestId, String curioSlotId, int curioSlotIndex,
                                                      ItemStack expectedStack, SlotTarget target,
                                                      List<AttributeRuleEntry> entries, List<NbtPropertyRule> nbtRules,
                                                      boolean restoreOriginal) {
        return new EditInstanceStackC2SPacket(requestId, -999, -1, curioSlotId != null ? curioSlotId : "", curioSlotIndex,
                target != null ? target.getId() : SlotTarget.ofCurio(curioSlotId != null ? curioSlotId : "curio").getId(),
                entries != null ? VaeRuleSet.GSON.toJson(entries) : "[]",
                nbtRules != null ? VaeRuleSet.GSON.toJson(nbtRules) : "[]",
                restoreOriginal, captureTarget(expectedStack));
    }

    private EditInstanceStackC2SPacket(UUID requestId, int inventorySlot, int mainHandIndex, String curioSlotId, int curioSlotIndex,
                                       String slotTargetId, String entriesJson, String nbtRulesJson,
                                       boolean restoreOriginal, CompoundTag expectedTarget) {
        this.requestId = requestId;
        this.inventorySlot = inventorySlot;
        this.mainHandIndex = mainHandIndex;
        this.curioSlotId = curioSlotId;
        this.curioSlotIndex = curioSlotIndex;
        this.slotTargetId = slotTargetId;
        this.entriesJson = entriesJson;
        this.nbtRulesJson = nbtRulesJson;
        this.restoreOriginal = restoreOriginal;
        this.expectedTarget = expectedTarget;
    }

    public static void encode(EditInstanceStackC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.requestId);
        buf.writeInt(msg.inventorySlot);
        buf.writeInt(msg.mainHandIndex);
        buf.writeUtf(msg.curioSlotId, 64);
        buf.writeInt(msg.curioSlotIndex);
        buf.writeUtf(msg.slotTargetId, 128);
        buf.writeUtf(msg.entriesJson, 131072);
        buf.writeUtf(msg.nbtRulesJson, 131072);
        buf.writeBoolean(msg.restoreOriginal);
        buf.writeNbt(msg.expectedTarget);
    }

    public static EditInstanceStackC2SPacket decode(FriendlyByteBuf buf) {
        return new EditInstanceStackC2SPacket(
                buf.readUUID(),
                buf.readInt(),
                buf.readInt(),
                buf.readUtf(64),
                buf.readInt(),
                buf.readUtf(128),
                buf.readUtf(131072),
                buf.readUtf(131072),
                buf.readBoolean(),
                buf.readNbt()
        );
    }

    public static void handle(EditInstanceStackC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (!AttributeEventHandler.canPlayerEdit(player)) {
                if (player != null) {
                    player.sendSystemMessage(Component.literal("§c[属性编辑器] 权限不足，需要管理员(OP)权限。"));
                    msg.sendResult(player, "权限不足，需要管理员(OP)权限", ItemStack.EMPTY);
                }
                return;
            }
            boolean isCurioTarget = msg.curioSlotId != null && !msg.curioSlotId.isEmpty() && msg.curioSlotIndex >= 0;
            ItemStack targetStack = isCurioTarget
                    ? CuriosBridge.getEquippedCurioStack(player, msg.curioSlotId, msg.curioSlotIndex)
                    : resolveInventoryStack(player, msg.inventorySlot);
            if ((msg.inventorySlot == SLOT_MAINHAND && player.getInventory().selected != msg.mainHandIndex)
                    || !msg.matchesTarget(targetStack)) {
                msg.sendResult(player, TARGET_CHANGED, ItemStack.EMPTY);
                return;
            }

            ItemStack resultStack;
            String toast;
            if (msg.restoreOriginal) {
                var result = InstanceNbtEditor.restoreInstanceSnapshot(targetStack);
                resultStack = result.stack();
                if (!result.restored()) {
                    toast = NO_SNAPSHOT;
                } else if (InstanceNbtEditor.hasPendingNbtRollback(resultStack)) {
                    toast = RESTORE_PENDING;
                } else {
                    toast = RESTORED;
                }
            } else {
                List<AttributeRuleEntry> entries = VaeRuleSet.GSON.fromJson(msg.entriesJson, ENTRY_LIST_TYPE);
                List<NbtPropertyRule> nbts = VaeRuleSet.GSON.fromJson(msg.nbtRulesJson, NBT_LIST_TYPE);
                if (entries != null) {
                    entries.removeIf(e -> e == null || e.attributeId == null || !Double.isFinite(e.value));
                }
                var result = InstanceNbtEditor.applyInstanceEdits(targetStack, SlotTarget.parse(msg.slotTargetId), entries, nbts);
                resultStack = result.stack();
                toast = switch (result.status()) {
                    case APPLIED -> SAVED;
                    case FAILED -> EDIT_FAILED;
                    case STACKED_BOOK -> STACKED_BOOK;
                };
            }
            if (isCurioTarget) {
                if (!CuriosBridge.setEquippedCurioStack(player, msg.curioSlotId, msg.curioSlotIndex, resultStack)) {
                    toast = EDIT_FAILED;
                }
            } else if (resultStack != targetStack) {
                if (msg.inventorySlot == SLOT_MAINHAND) player.setItemSlot(EquipmentSlot.MAINHAND, resultStack);
                else if (msg.inventorySlot == SLOT_OFFHAND) player.setItemSlot(EquipmentSlot.OFFHAND, resultStack);
                else player.getInventory().setItem(msg.inventorySlot, resultStack);
            }
            player.inventoryMenu.broadcastChanges();
            boolean committed = SAVED.equals(toast) || RESTORED.equals(toast) || RESTORE_PENDING.equals(toast);
            msg.sendResult(player, toast, committed ? resultStack.copy() : ItemStack.EMPTY);
        });
        ctx.get().setPacketHandled(true);
    }

    private void sendResult(ServerPlayer player, String toast, ItemStack stack) {
        VaeNetwork.sendToPlayer(player, RuleEngine.getInstance().getRuleSet(),
                RuleStorageManager.listBackups(player.getServer()), toast, new SyncRulesS2CPacket.InstanceResult(requestId, stack));
    }

    public boolean matchesTarget(ItemStack stack) {
        return !stack.isEmpty() && captureTarget(stack).equals(expectedTarget);
    }

    private static CompoundTag captureTarget(ItemStack stack) {
        CompoundTag state = EnchantmentBridge.readRawSnapshot(stack);
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id != null) state.putString("item", id.toString());
        state.putInt("count", stack.getCount());
        CompoundTag shareTag = stack.getShareTag();
        if (shareTag != null && !shareTag.isEmpty()) state.put("tag", shareTag.copy());
        return state;
    }

    private static ItemStack resolveInventoryStack(ServerPlayer player, int slot) {
        if (slot == SLOT_MAINHAND) return player.getMainHandItem();
        if (slot == SLOT_OFFHAND) return player.getOffhandItem();
        if (slot >= 0 && slot < player.getInventory().getContainerSize()) {
            return player.getInventory().getItem(slot);
        }
        return ItemStack.EMPTY;
    }
}
