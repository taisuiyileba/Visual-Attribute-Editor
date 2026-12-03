package com.vae.network;

import com.vae.engine.AttributeEventHandler;
import com.vae.engine.RuleEngine;
import com.vae.engine.RuleStorageManager;
import com.vae.engine.UndoHistoryManager;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.VaeRuleSet;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ApplyBatchRuleC2SPacket {
    public enum Op {
        UPSERT, TOGGLE, DELETE, MOVE_UP, MOVE_DOWN
    }

    private final Op op;
    private final String ruleId;
    private final String ruleJson;

    public ApplyBatchRuleC2SPacket(Op op, String ruleId, BatchRule rule) {
        this.op = op;
        this.ruleId = ruleId != null ? ruleId : (rule != null ? rule.id : "");
        this.ruleJson = rule != null ? VaeRuleSet.GSON.toJson(rule) : "";
    }

    private ApplyBatchRuleC2SPacket(Op op, String ruleId, String ruleJson) {
        this.op = op;
        this.ruleId = ruleId;
        this.ruleJson = ruleJson;
    }

    public static void encode(ApplyBatchRuleC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.op);
        buf.writeUtf(msg.ruleId, 128);
        buf.writeUtf(msg.ruleJson, 262144);
    }

    public static ApplyBatchRuleC2SPacket decode(FriendlyByteBuf buf) {
        return new ApplyBatchRuleC2SPacket(buf.readEnum(Op.class), buf.readUtf(128), buf.readUtf(262144));
    }

    public static void handle(ApplyBatchRuleC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (!AttributeEventHandler.canPlayerEdit(player)) {
                if (player != null) {
                    player.sendSystemMessage(Component.literal("§c[属性编辑器] 权限不足，需要管理员(OP)权限。"));
                }
                return;
            }

            VaeRuleSet current = RuleEngine.getInstance().getRuleSet();
            UndoHistoryManager.getInstance().recordBeforeMutation(current);
            VaeRuleSet updated = current.deepCopy();
            String toast = "已更新批量规则";

            switch (msg.op) {
                case UPSERT -> {
                    BatchRule parsed = VaeRuleSet.GSON.fromJson(msg.ruleJson, BatchRule.class);
                    if (parsed == null || parsed.actions == null || parsed.actions.isEmpty()) return;
                    parsed.actions.removeIf(a -> a == null || !Double.isFinite(a.value));
                    if (parsed.actions.isEmpty()) return;
                    updated.batchRules.removeIf(r -> r.id.equals(parsed.id));
                    updated.batchRules.add(parsed);
                    toast = "已应用批量规则「" + parsed.name + "」";
                }
                case TOGGLE -> {
                    for (BatchRule r : updated.batchRules) {
                        if (r.id.equals(msg.ruleId)) {
                            r.enabled = !r.enabled;
                            toast = (r.enabled ? "已启用" : "已暂停") + "批量规则「" + r.name + "」";
                            break;
                        }
                    }
                }
                case DELETE -> {
                    updated.batchRules.removeIf(r -> r.id.equals(msg.ruleId));
                    toast = "已删除并撤销批量规则";
                }
                case MOVE_UP, MOVE_DOWN -> {
                    updated.sortBatchRules();
                    int idx = -1;
                    for (int i = 0; i < updated.batchRules.size(); i++) {
                        if (updated.batchRules.get(i).id.equals(msg.ruleId)) {
                            idx = i;
                            break;
                        }
                    }
                    int swap = msg.op == Op.MOVE_UP ? idx - 1 : idx + 1;
                    if (idx >= 0 && swap >= 0 && swap < updated.batchRules.size()) {
                        BatchRule a = updated.batchRules.get(idx);
                        BatchRule b = updated.batchRules.get(swap);
                        updated.batchRules.set(idx, b);
                        updated.batchRules.set(swap, a);
                        for (int i = 0; i < updated.batchRules.size(); i++) {
                            updated.batchRules.get(i).priority = (i + 1) * 10;
                        }
                        toast = "已调整批量规则优先级";
                    }
                }
            }

            updated.sortBatchRules();
            RuleStorageManager.publish(player.getServer(), updated);
            VaeNetwork.broadcastToAll(updated, RuleStorageManager.listBackups(player.getServer()), toast);
        });
        ctx.get().setPacketHandled(true);
    }
}
