package com.vae.network;

import com.vae.config.VaeConfig;
import com.vae.engine.AttributeEventHandler;
import com.vae.engine.RuleEngine;
import com.vae.engine.RuleStorageManager;
import com.vae.engine.UndoHistoryManager;
import com.vae.model.RulePreset;
import com.vae.model.VaeRuleSet;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ResetRulesC2SPacket {
    public enum Action {
        RESET_SINGLE_ITEM,
        RESET_BY_MOD,
        RESET_ALL,
        CREATE_BACKUP,
        RESTORE_BACKUP,
        EXPORT_GLOBAL,
        SAVE_PRESET,
        DELETE_PRESET,
        IMPORT_RULES_JSON
    }

    private final Action action;
    private final String payload;

    public ResetRulesC2SPacket(Action action, String payload) {
        this.action = action;
        this.payload = payload != null ? payload : "";
    }

    public static void encode(ResetRulesC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.action);
        buf.writeUtf(msg.payload, 131072);
    }

    public static ResetRulesC2SPacket decode(FriendlyByteBuf buf) {
        return new ResetRulesC2SPacket(buf.readEnum(Action.class), buf.readUtf(131072));
    }

    public static void handle(ResetRulesC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (!AttributeEventHandler.canPlayerEdit(player)) {
                if (player != null) {
                    player.sendSystemMessage(Component.literal("§c[属性编辑器] 权限不足，需要管理员(OP)权限。"));
                }
                return;
            }
            VaeRuleSet current = RuleEngine.getInstance().getRuleSet();
            VaeRuleSet updated = current.deepCopy();
            String toast = "";

            switch (msg.action) {
                case RESET_SINGLE_ITEM -> {
                    UndoHistoryManager.getInstance().recordBeforeMutation(current);
                    updated.itemRules.remove(msg.payload);
                    toast = "已还原物品默认属性: " + msg.payload;
                }
                case RESET_BY_MOD -> {
                    String prefix = msg.payload + ":";
                    if (VaeConfig.COMMON.autoBackupOnReset.get()) {
                        RuleStorageManager.createBackup(player.getServer(), current, "before_reset_" + msg.payload);
                    }
                    UndoHistoryManager.getInstance().recordBeforeMutation(current);
                    updated.itemRules.entrySet().removeIf(e -> e.getKey().startsWith(prefix));
                    updated.batchRules.removeIf(b -> b.selector != null && b.selector.modIds != null
                            && b.selector.modIds.size() == 1 && b.selector.modIds.contains(msg.payload));
                    toast = "已重置模组 " + msg.payload + " 下的修改（已自动备份）";
                }
                case RESET_ALL -> {
                    if (VaeConfig.COMMON.autoBackupOnReset.get()) {
                        RuleStorageManager.createBackup(player.getServer(), current, "before_full_reset");
                    }
                    UndoHistoryManager.getInstance().recordBeforeMutation(current);
                    updated.itemRules.clear();
                    updated.batchRules.clear();
                    toast = "已恢复出厂设置（重置前已自动创建备份快照）";
                }
                case CREATE_BACKUP -> {
                    String name = RuleStorageManager.createBackup(player.getServer(), current,
                            msg.payload.isBlank() ? "manual" : msg.payload);
                    toast = name != null ? "已创建快照备份: " + name : "备份创建失败";
                    VaeNetwork.broadcastToAll(current, RuleStorageManager.listBackups(player.getServer()), toast);
                    return;
                }
                case RESTORE_BACKUP -> {
                    VaeRuleSet restored = RuleStorageManager.loadBackup(player.getServer(), msg.payload);
                    if (restored == null) {
                        VaeNetwork.sendToPlayer(player, current, RuleStorageManager.listBackups(player.getServer()), "未找到备份文件");
                        return;
                    }
                    UndoHistoryManager.getInstance().recordBeforeMutation(current);
                    updated = restored;
                    toast = "已从备份还原配置: " + msg.payload;
                }
                case EXPORT_GLOBAL -> {
                    RuleStorageManager.exportToGlobal(current);
                    VaeNetwork.sendToPlayer(player, current, RuleStorageManager.listBackups(player.getServer()),
                            "已导出到全局配置 config/vae/rules.json");
                    return;
                }
                case SAVE_PRESET -> {
                    RulePreset preset = VaeRuleSet.GSON.fromJson(msg.payload, RulePreset.class);
                    if (preset == null) return;
                    updated.customPresets.removeIf(p -> p.id.equals(preset.id));
                    updated.customPresets.add(preset);
                    toast = "已保存自定义模板「" + preset.name + "」";
                }
                case DELETE_PRESET -> {
                    updated.customPresets.removeIf(p -> p.id.equals(msg.payload));
                    toast = "已删除自定义模板";
                }
                case IMPORT_RULES_JSON -> {
                    VaeRuleSet imported;
                    try {
                        imported = VaeRuleSet.fromJson(msg.payload);
                    } catch (Exception ex) {
                        VaeNetwork.sendToPlayer(player, current, RuleStorageManager.listBackups(player.getServer()),
                                "导入失败：JSON 格式不正确");
                        return;
                    }
                    if (imported == null || (imported.itemRules.isEmpty() && imported.batchRules.isEmpty() && imported.customPresets.isEmpty())) {
                        VaeNetwork.sendToPlayer(player, current, RuleStorageManager.listBackups(player.getServer()),
                                "导入失败：未检测到有效规则数据");
                        return;
                    }
                    if (VaeConfig.COMMON.autoBackupOnReset.get()) {
                        RuleStorageManager.createBackup(player.getServer(), current, "before_import");
                    }
                    UndoHistoryManager.getInstance().recordBeforeMutation(current);
                    updated = imported;
                    toast = "已导入配置：" + updated.itemRules.size() + " 条单品、" + updated.batchRules.size() + " 条批量（已自动备份）";
                }
            }

            RuleStorageManager.publish(player.getServer(), updated);
            VaeNetwork.broadcastToAll(updated, RuleStorageManager.listBackups(player.getServer()), toast);
        });
        ctx.get().setPacketHandled(true);
    }
}
