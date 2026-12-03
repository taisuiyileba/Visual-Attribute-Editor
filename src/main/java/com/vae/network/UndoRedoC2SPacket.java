package com.vae.network;

import com.vae.engine.AttributeEventHandler;
import com.vae.engine.RuleEngine;
import com.vae.engine.RuleStorageManager;
import com.vae.engine.UndoHistoryManager;
import com.vae.model.VaeRuleSet;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class UndoRedoC2SPacket {
    private final boolean redo;

    public UndoRedoC2SPacket(boolean redo) {
        this.redo = redo;
    }

    public static void encode(UndoRedoC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.redo);
    }

    public static UndoRedoC2SPacket decode(FriendlyByteBuf buf) {
        return new UndoRedoC2SPacket(buf.readBoolean());
    }

    public static void handle(UndoRedoC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (!AttributeEventHandler.canPlayerEdit(player)) return;
            VaeRuleSet current = RuleEngine.getInstance().getRuleSet();
            VaeRuleSet target = msg.redo
                    ? UndoHistoryManager.getInstance().redo(current)
                    : UndoHistoryManager.getInstance().undo(current);
            if (target == null) return;
            RuleStorageManager.publish(player.getServer(), target);
            VaeNetwork.broadcastToAll(target, RuleStorageManager.listBackups(player.getServer()),
                    msg.redo ? "已重做上一步操作" : "已撤销上一步操作");
        });
        ctx.get().setPacketHandled(true);
    }
}
