package com.vae.network;

import com.vae.VisualAttributeEditor;
import com.vae.engine.UndoHistoryManager;
import com.vae.model.VaeRuleSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.List;
import java.util.Optional;

public final class VaeNetwork {
    private static final String PROTOCOL = "2";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            java.util.Objects.requireNonNull(ResourceLocation.tryBuild(VisualAttributeEditor.MOD_ID, "main")),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals
    );

    private static boolean registered = false;

    private VaeNetwork() {
    }

    public static void register() {
        if (registered) return;
        registered = true;
        int id = 0;
        CHANNEL.registerMessage(id++, SyncRulesS2CPacket.class,
                SyncRulesS2CPacket::encode, SyncRulesS2CPacket::decode, SyncRulesS2CPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, OpenUiS2CPacket.class,
                OpenUiS2CPacket::encode, OpenUiS2CPacket::decode, OpenUiS2CPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, SaveGlobalRuleC2SPacket.class,
                SaveGlobalRuleC2SPacket::encode, SaveGlobalRuleC2SPacket::decode, SaveGlobalRuleC2SPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, ApplyBatchRuleC2SPacket.class,
                ApplyBatchRuleC2SPacket::encode, ApplyBatchRuleC2SPacket::decode, ApplyBatchRuleC2SPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, EditInstanceStackC2SPacket.class,
                EditInstanceStackC2SPacket::encode, EditInstanceStackC2SPacket::decode, EditInstanceStackC2SPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, ResetRulesC2SPacket.class,
                ResetRulesC2SPacket::encode, ResetRulesC2SPacket::decode, ResetRulesC2SPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, UndoRedoC2SPacket.class,
                UndoRedoC2SPacket::encode, UndoRedoC2SPacket::decode, UndoRedoC2SPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendToPlayer(ServerPlayer player, VaeRuleSet rules, List<String> backups) {
        sendToPlayer(player, rules, backups, "");
    }

    public static void sendToPlayer(ServerPlayer player, VaeRuleSet rules, List<String> backups, String toast) {
        sendToPlayer(player, rules, backups, toast, null);
    }

    public static void sendToPlayer(ServerPlayer player, VaeRuleSet rules, List<String> backups, String toast,
                                    SyncRulesS2CPacket.InstanceResult instanceResult) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new SyncRulesS2CPacket(rules.toJson(), backups,
                        UndoHistoryManager.getInstance().canUndo(),
                        UndoHistoryManager.getInstance().canRedo(),
                        toast, instanceResult));
    }

    public static void broadcastToAll(VaeRuleSet rules, List<String> backups) {
        broadcastToAll(rules, backups, "");
    }

    public static void broadcastToAll(VaeRuleSet rules, List<String> backups, String toast) {
        CHANNEL.send(PacketDistributor.ALL.noArg(),
                new SyncRulesS2CPacket(rules.toJson(), backups,
                        UndoHistoryManager.getInstance().canUndo(),
                        UndoHistoryManager.getInstance().canRedo(),
                        toast));
    }

    public static void sendOpenUi(ServerPlayer player, boolean quickMode) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new OpenUiS2CPacket(quickMode));
    }
}
