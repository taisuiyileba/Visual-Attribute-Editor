package com.vae.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.vae.VisualAttributeEditor;
import com.vae.config.VaeConfig;
import com.vae.engine.AttributeEventHandler;
import com.vae.engine.InstanceNbtEditor;
import com.vae.engine.RuleEngine;
import com.vae.engine.RuleStorageManager;
import com.vae.engine.UndoHistoryManager;
import com.vae.model.VaeRuleSet;
import com.vae.network.VaeNetwork;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

@Mod.EventBusSubscriber(modid = VisualAttributeEditor.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class VaeCommand {

    private VaeCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("vae")
                .executes(ctx -> openGui(ctx.getSource(), false))
                .then(Commands.literal("open").executes(ctx -> openGui(ctx.getSource(), false)))
                .then(Commands.literal("quick").executes(ctx -> openGui(ctx.getSource(), true)))
                .then(Commands.literal("reload")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            VaeRuleSet reloaded = RuleStorageManager.tryLoad(ctx.getSource().getServer());
                            if (reloaded == null) {
                                ctx.getSource().sendFailure(Component.literal("§c[属性编辑器] 规则文件读取失败。"));
                                return 0;
                            }
                            RuleEngine.getInstance().publishRuleSet(reloaded);
                            AttributeEventHandler.broadcastRules(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> Component.literal("§a[属性编辑器] 已重新加载配置文件。"), true);
                            return 1;
                        }))
                .then(Commands.literal("export-global")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            RuleStorageManager.exportToGlobal(RuleEngine.getInstance().getRuleSet());
                            ctx.getSource().sendSuccess(() -> Component.literal("§a[属性编辑器] 已导出至 config/vae/rules.json。"), true);
                            return 1;
                        }))
                .then(Commands.literal("reset")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("all").executes(ctx -> {
                            VaeRuleSet cur = RuleEngine.getInstance().getRuleSet();
                            RuleStorageManager.createBackup(ctx.getSource().getServer(), cur, "cmd_full_reset");
                            UndoHistoryManager.getInstance().recordBeforeMutation(cur);
                            VaeRuleSet empty = cur.deepCopy();
                            empty.itemRules.clear();
                            empty.batchRules.clear();
                            RuleStorageManager.publish(ctx.getSource().getServer(), empty);
                            AttributeEventHandler.broadcastRules(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> Component.literal("§e[属性编辑器] 已清空所有自定义属性规则（已自动备份）。"), true);
                            return 1;
                        }))
                        .then(Commands.literal("mod")
                                .then(Commands.argument("modid", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String modid = StringArgumentType.getString(ctx, "modid");
                                            VaeRuleSet cur = RuleEngine.getInstance().getRuleSet();
                                            RuleStorageManager.createBackup(ctx.getSource().getServer(), cur, "cmd_reset_" + modid);
                                            UndoHistoryManager.getInstance().recordBeforeMutation(cur);
                                            VaeRuleSet next = cur.deepCopy();
                                            next.itemRules.entrySet().removeIf(e -> e.getKey().startsWith(modid + ":"));
                                            RuleStorageManager.publish(ctx.getSource().getServer(), next);
                                            AttributeEventHandler.broadcastRules(ctx.getSource().getServer());
                                            ctx.getSource().sendSuccess(() -> Component.literal("§e[属性编辑器] 已重置模组 " + modid + " 的修改。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("held").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            ItemStack held = player.getMainHandItem();
                            if (held.isEmpty()) {
                                ctx.getSource().sendFailure(Component.literal("请先手持一件物品。"));
                                return 0;
                            }
                            ResourceLocation id = ForgeRegistries.ITEMS.getKey(held.getItem());
                            var restored = InstanceNbtEditor.restoreInstanceSnapshot(held);
                            if (restored.stack() != held) {
                                held = restored.stack();
                                player.setItemSlot(EquipmentSlot.MAINHAND, held);
                            }
                            if (id != null) {
                                VaeRuleSet cur = RuleEngine.getInstance().getRuleSet();
                                if (cur.itemRules.containsKey(id.toString())) {
                                    UndoHistoryManager.getInstance().recordBeforeMutation(cur);
                                    VaeRuleSet next = cur.deepCopy();
                                    next.itemRules.remove(id.toString());
                                    RuleStorageManager.publish(player.getServer(), next);
                                    AttributeEventHandler.broadcastRules(player.getServer());
                                }
                            }
                            if (VaeConfig.COMMON.enableLazyNbtRuleSync.get()) {
                                InstanceNbtEditor.syncGlobalNbtRulesToStack(held, RuleEngine.getInstance().getRuleSet().revision);
                            }
                            String message = InstanceNbtEditor.hasPendingNbtRollback(held)
                                    ? "§e[属性编辑器] 已还原可确认的修改。有 NBT 字段待处理，当前值和快照已保留。"
                                    : "§a[属性编辑器] 已还原手持物品" + (restored.restored() ? "（含单件修改）" : "") + "。";
                            ctx.getSource().sendSuccess(() -> Component.literal(message), true);
                            return 1;
                        })))
                .then(Commands.literal("backup")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("list").executes(ctx -> {
                            List<String> list = RuleStorageManager.listBackups(ctx.getSource().getServer());
                            if (list.isEmpty()) {
                                ctx.getSource().sendSuccess(() -> Component.literal("§7[属性编辑器] 暂无备份快照。"), false);
                            } else {
                                ctx.getSource().sendSuccess(() -> Component.literal("§b[属性编辑器] 可用备份快照:\n§f" + String.join("\n", list)), false);
                            }
                            return 1;
                        }))
                        .then(Commands.literal("create").executes(ctx -> {
                            String name = RuleStorageManager.createBackup(ctx.getSource().getServer(),
                                    RuleEngine.getInstance().getRuleSet(), "manual");
                            ctx.getSource().sendSuccess(() -> Component.literal("§a[属性编辑器] 已创建备份: " + name), true);
                            return 1;
                        }))
                        .then(Commands.literal("restore")
                                .then(Commands.argument("filename", StringArgumentType.string())
                                        .executes(ctx -> {
                                            String fn = StringArgumentType.getString(ctx, "filename");
                                            VaeRuleSet restored = RuleStorageManager.loadBackup(ctx.getSource().getServer(), fn);
                                            if (restored == null) {
                                                ctx.getSource().sendFailure(Component.literal("未找到备份文件: " + fn));
                                                return 0;
                                            }
                                            RuleStorageManager.publish(ctx.getSource().getServer(), restored);
                                            AttributeEventHandler.broadcastRules(ctx.getSource().getServer());
                                            ctx.getSource().sendSuccess(() -> Component.literal("§a[属性编辑器] 已从备份还原: " + fn), true);
                                            return 1;
                                        }))))
        );
    }

    private static int openGui(CommandSourceStack src, boolean quick) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            VaeNetwork.sendOpenUi(player, quick);
            return 1;
        } catch (Exception e) {
            src.sendFailure(Component.literal("此指令仅玩家可用。"));
            return 0;
        }
    }
}
