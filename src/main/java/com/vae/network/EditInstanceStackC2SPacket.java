package com.vae.network;

import com.google.gson.reflect.TypeToken;
import com.vae.compat.curios.CuriosBridge;
import com.vae.engine.AttributeEventHandler;
import com.vae.engine.InstanceNbtEditor;
import com.vae.engine.RuleEngine;
import com.vae.engine.RuleStorageManager;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.NbtPropertyRule;
import com.vae.model.SlotTarget;
import com.vae.model.VaeRuleSet;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.lang.reflect.Type;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server-authoritative single-instance ItemStack editor packet.
 * Only transmits inventory slot index and edit instructions (NEVER trusts a client-constructed ItemStack!).
 */
public class EditInstanceStackC2SPacket {
    public static final int SLOT_MAINHAND = -1;
    public static final int SLOT_OFFHAND = -2;

    private static final Type ENTRY_LIST_TYPE = new TypeToken<List<AttributeRuleEntry>>() {}.getType();
    private static final Type NBT_LIST_TYPE = new TypeToken<List<NbtPropertyRule>>() {}.getType();

    private final int inventorySlot;
    private final String curioSlotId;
    private final int curioSlotIndex;
    private final String slotTargetId;
    private final String entriesJson;
    private final String nbtRulesJson;
    private final boolean restoreOriginal;

    public EditInstanceStackC2SPacket(int inventorySlot, SlotTarget target,
                                      List<AttributeRuleEntry> entries, List<NbtPropertyRule> nbtRules,
                                      boolean restoreOriginal) {
        this(inventorySlot, "", -1, target != null ? target.getId() : "vanilla:mainhand",
                entries != null ? VaeRuleSet.GSON.toJson(entries) : "[]",
                nbtRules != null ? VaeRuleSet.GSON.toJson(nbtRules) : "[]",
                restoreOriginal);
    }

    public static EditInstanceStackC2SPacket forCurio(String curioSlotId, int curioSlotIndex, SlotTarget target,
                                                      List<AttributeRuleEntry> entries, List<NbtPropertyRule> nbtRules,
                                                      boolean restoreOriginal) {
        return new EditInstanceStackC2SPacket(-999, curioSlotId != null ? curioSlotId : "", curioSlotIndex,
                target != null ? target.getId() : SlotTarget.ofCurio(curioSlotId != null ? curioSlotId : "curio").getId(),
                entries != null ? VaeRuleSet.GSON.toJson(entries) : "[]",
                nbtRules != null ? VaeRuleSet.GSON.toJson(nbtRules) : "[]",
                restoreOriginal);
    }

    private EditInstanceStackC2SPacket(int inventorySlot, String curioSlotId, int curioSlotIndex,
                                       String slotTargetId, String entriesJson, String nbtRulesJson, boolean restoreOriginal) {
        this.inventorySlot = inventorySlot;
        this.curioSlotId = curioSlotId;
        this.curioSlotIndex = curioSlotIndex;
        this.slotTargetId = slotTargetId;
        this.entriesJson = entriesJson;
        this.nbtRulesJson = nbtRulesJson;
        this.restoreOriginal = restoreOriginal;
    }

    public static void encode(EditInstanceStackC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.inventorySlot);
        buf.writeUtf(msg.curioSlotId, 64);
        buf.writeInt(msg.curioSlotIndex);
        buf.writeUtf(msg.slotTargetId, 128);
        buf.writeUtf(msg.entriesJson, 131072);
        buf.writeUtf(msg.nbtRulesJson, 131072);
        buf.writeBoolean(msg.restoreOriginal);
    }

    public static EditInstanceStackC2SPacket decode(FriendlyByteBuf buf) {
        return new EditInstanceStackC2SPacket(
                buf.readInt(),
                buf.readUtf(64),
                buf.readInt(),
                buf.readUtf(128),
                buf.readUtf(131072),
                buf.readUtf(131072),
                buf.readBoolean()
        );
    }

    public static void handle(EditInstanceStackC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (!AttributeEventHandler.canPlayerEdit(player)) {
                if (player != null) {
                    player.sendSystemMessage(Component.literal("§c[属性编辑器] 权限不足，需要管理员(OP)权限。"));
                }
                return;
            }
            boolean isCurioTarget = msg.curioSlotId != null && !msg.curioSlotId.isEmpty() && msg.curioSlotIndex >= 0;
            ItemStack targetStack = isCurioTarget
                    ? CuriosBridge.getEquippedCurioStack(player, msg.curioSlotId, msg.curioSlotIndex)
                    : resolveInventoryStack(player, msg.inventorySlot);
            if (targetStack.isEmpty()) return;

            String toast;
            if (msg.restoreOriginal) {
                boolean ok = InstanceNbtEditor.restoreInstanceSnapshot(targetStack);
                if (!ok) {
                    toast = "此件物品尚未被单件修改过";
                } else if (InstanceNbtEditor.hasPendingNbtRollback(targetStack)) {
                    toast = "已恢复可确认的修改，有 NBT 字段待处理，当前值和快照已保留";
                } else {
                    toast = "已恢复此件物品的单件修改";
                }
            } else {
                List<AttributeRuleEntry> entries = VaeRuleSet.GSON.fromJson(msg.entriesJson, ENTRY_LIST_TYPE);
                List<NbtPropertyRule> nbts = VaeRuleSet.GSON.fromJson(msg.nbtRulesJson, NBT_LIST_TYPE);
                if (entries != null) {
                    entries.removeIf(e -> e == null || e.attributeId == null || !Double.isFinite(e.value));
                }
                boolean applied = InstanceNbtEditor.applyInstanceEdits(targetStack, SlotTarget.parse(msg.slotTargetId), entries, nbts);
                toast = applied ? "已成功修改此件物品的属性" : "有 NBT 修改未能安全应用，请检查物品当前状态";
            }
            if (isCurioTarget) {
                CuriosBridge.setEquippedCurioStack(player, msg.curioSlotId, msg.curioSlotIndex, targetStack);
            }
            player.inventoryMenu.broadcastChanges();
            VaeNetwork.sendToPlayer(player, RuleEngine.getInstance().getRuleSet(),
                    RuleStorageManager.listBackups(player.getServer()), toast);
        });
        ctx.get().setPacketHandled(true);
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
