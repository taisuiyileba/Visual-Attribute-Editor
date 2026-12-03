package com.vae.engine;

import com.vae.VisualAttributeEditor;
import com.vae.compat.curios.CuriosBridge;
import com.vae.config.VaeConfig;
import com.vae.model.VaeRuleSet;
import com.vae.network.VaeNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = VisualAttributeEditor.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AttributeEventHandler {
    private static MinecraftServer currentServer;

    private AttributeEventHandler() {
    }

    public static MinecraftServer getCurrentServer() {
        return currentServer;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onItemAttributeModifiers(ItemAttributeModifierEvent event) {
        RuleEngine.getInstance().applyToVanillaEvent(event.getItemStack(), event.getSlotType(), event);
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        currentServer = event.getServer();
        VaeRuleSet loaded = RuleStorageManager.load(currentServer);
        RuleEngine.getInstance().setRuleSet(loaded);
        InstanceNbtEditor.invalidateGlobalNbtSync();
        UndoHistoryManager.getInstance().clear();
        VisualAttributeEditor.LOGGER.info("Loaded Visual Attribute Editor rules: {} item rules, {} batch rules.",
                loaded.itemRules.size(), loaded.batchRules.size());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        if (currentServer != null) {
            RuleStorageManager.save(currentServer, RuleEngine.getInstance().getRuleSet());
        }
        EquipmentAttributeState.clearRefreshBudget();
        currentServer = null;
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncRulesToPlayer(player);
        }
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null || currentServer == null) return;
        RuleEngine.getInstance().rebuildCaches();
        InstanceNbtEditor.invalidateGlobalNbtSync();
        broadcastRules(currentServer);
    }

    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        if (!VaeConfig.COMMON.enableLazyNbtRuleSync.get()) return;
        InstanceNbtEditor.syncGlobalNbtRulesToStack(event.getCrafting(), RuleEngine.getInstance().getRuleSet().revision);
    }

    @SubscribeEvent
    public static void onItemPickup(EntityItemPickupEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        if (!VaeConfig.COMMON.enableLazyNbtRuleSync.get()) return;
        InstanceNbtEditor.syncGlobalNbtRulesToStack(event.getItem().getItem(), RuleEngine.getInstance().getRuleSet().revision);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()) return;
        if (!VaeConfig.COMMON.enableLazyNbtRuleSync.get()) return;
        // Run lazily once per second (20 ticks)
        if ((event.player.tickCount & 15) != 0) return;

        long rev = RuleEngine.getInstance().getRuleSet().revision;
        boolean hasGlobalNbt = RuleEngine.getInstance().hasGlobalNbtRules();
        Inventory inv = event.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            if (hasGlobalNbt || InstanceNbtEditor.hasGlobalNbtHistory(stack)) {
                InstanceNbtEditor.syncGlobalNbtRulesToStack(stack, rev);
            }
        }
        CuriosBridge.forEachEquippedCurio(event.player, (ref, stack) -> {
            if (hasGlobalNbt || InstanceNbtEditor.hasGlobalNbtHistory(stack)) {
                var beforeTag = stack.hasTag() ? stack.getTag().copy() : null;
                InstanceNbtEditor.syncGlobalNbtRulesToStack(stack, rev);
                var afterTag = stack.getTag();
                if (!java.util.Objects.equals(beforeTag, afterTag)) {
                    CuriosBridge.setEquippedCurioStack(event.player, ref.slotId(), ref.index(), stack);
                }
            }
        });
    }

    public static void syncRulesToPlayer(ServerPlayer player) {
        List<String> backups = RuleStorageManager.listBackups(player.getServer());
        VaeNetwork.sendToPlayer(player, RuleEngine.getInstance().getRuleSet(), backups);
    }

    public static void broadcastRules(MinecraftServer server) {
        if (server == null) return;
        VaeRuleSet rules = RuleEngine.getInstance().getRuleSet();
        List<String> backups = RuleStorageManager.listBackups(server);
        VaeNetwork.broadcastToAll(rules, backups);
    }

    public static boolean canPlayerEdit(ServerPlayer player) {
        if (player == null) return false;
        MinecraftServer server = player.getServer();
        if (server == null) return false;
        if (server.isSingleplayer() && VaeConfig.COMMON.allowSingleplayerWithoutCheats.get()) {
            return true;
        }
        return player.hasPermissions(VaeConfig.COMMON.serverRequiredPermissionLevel.get());
    }
}
