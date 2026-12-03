package com.vae.network;

import com.vae.client.ClientEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class OpenUiS2CPacket {
    private final boolean quickMode;

    public OpenUiS2CPacket(boolean quickMode) {
        this.quickMode = quickMode;
    }

    public static void encode(OpenUiS2CPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.quickMode);
    }

    public static OpenUiS2CPacket decode(FriendlyByteBuf buf) {
        return new OpenUiS2CPacket(buf.readBoolean());
    }

    public static void handle(OpenUiS2CPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientEvents.openEditorFromCommand(msg.quickMode)
        ));
        ctx.get().setPacketHandled(true);
    }
}
