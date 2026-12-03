package com.vae.network;

import com.vae.engine.AttributeEventHandler;
import com.vae.engine.RuleEngine;
import com.vae.engine.RuleStorageManager;
import com.vae.engine.UndoHistoryManager;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.ItemGlobalRule;
import com.vae.model.VaeRuleSet;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

public class SaveGlobalRuleC2SPacket {
    private final String itemId;
    private final String ruleJson;

    public SaveGlobalRuleC2SPacket(String itemId, ItemGlobalRule rule) {
        this.itemId = itemId;
        this.ruleJson = rule != null ? VaeRuleSet.GSON.toJson(rule) : "";
    }

    private SaveGlobalRuleC2SPacket(String itemId, String ruleJson) {
        this.itemId = itemId;
        this.ruleJson = ruleJson;
    }

    public static void encode(SaveGlobalRuleC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.itemId, 256);
        buf.writeUtf(msg.ruleJson, 262144);
    }

    public static SaveGlobalRuleC2SPacket decode(FriendlyByteBuf buf) {
        return new SaveGlobalRuleC2SPacket(buf.readUtf(256), buf.readUtf(262144));
    }

    public static void handle(SaveGlobalRuleC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (!AttributeEventHandler.canPlayerEdit(player)) {
                if (player != null) {
                    player.sendSystemMessage(Component.literal("§c[属性编辑器] 权限不足，需要管理员(OP)权限。"));
                }
                return;
            }
            if (msg.itemId == null || msg.itemId.isBlank()) return;

            VaeRuleSet current = RuleEngine.getInstance().getRuleSet();
            UndoHistoryManager.getInstance().recordBeforeMutation(current);
            VaeRuleSet updated = current.deepCopy();

            if (msg.ruleJson == null || msg.ruleJson.isBlank()) {
                updated.itemRules.remove(msg.itemId);
            } else {
                ItemGlobalRule parsed = VaeRuleSet.GSON.fromJson(msg.ruleJson, ItemGlobalRule.class);
                if (parsed == null || parsed.isEmpty()) {
                    updated.itemRules.remove(msg.itemId);
                } else {
                    sanitize(parsed);
                    parsed.itemId = msg.itemId;
                    parsed.updatedAt = System.currentTimeMillis();
                    updated.itemRules.put(msg.itemId, parsed);
                }
            }
            RuleStorageManager.publish(player.getServer(), updated);
            VaeNetwork.broadcastToAll(updated, RuleStorageManager.listBackups(player.getServer()),
                    "已保存全局属性规则: " + msg.itemId);
        });
        ctx.get().setPacketHandled(true);
    }

    private static void sanitize(ItemGlobalRule rule) {
        if (rule.slots == null) return;
        for (List<AttributeRuleEntry> entries : rule.slots.values()) {
            if (entries == null) continue;
            entries.removeIf(e -> e == null || e.attributeId == null || e.attributeId.isBlank() || !Double.isFinite(e.value));
        }
    }
}
