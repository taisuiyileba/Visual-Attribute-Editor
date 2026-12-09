package com.vae.network;

import com.vae.client.ClientRuleState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public class SyncRulesS2CPacket {
    private final String rulesJson;
    private final List<String> backups;
    private final boolean canUndo;
    private final boolean canRedo;
    private final String toastMessage;
    private final InstanceResult instanceResult;

    public record InstanceResult(UUID requestId, ItemStack stack) {}

    public SyncRulesS2CPacket(String rulesJson, List<String> backups, boolean canUndo, boolean canRedo, String toastMessage) {
        this(rulesJson, backups, canUndo, canRedo, toastMessage, null);
    }

    public SyncRulesS2CPacket(String rulesJson, List<String> backups, boolean canUndo, boolean canRedo,
                             String toastMessage, InstanceResult instanceResult) {
        this.rulesJson = rulesJson != null ? rulesJson : "{}";
        this.backups = backups != null ? backups : List.of();
        this.canUndo = canUndo;
        this.canRedo = canRedo;
        this.toastMessage = toastMessage != null ? toastMessage : "";
        this.instanceResult = instanceResult;
    }

    public static void encode(SyncRulesS2CPacket msg, FriendlyByteBuf buf) {
        byte[] compressed = gzip(msg.rulesJson);
        buf.writeByteArray(compressed);
        buf.writeVarInt(msg.backups.size());
        for (String b : msg.backups) {
            buf.writeUtf(b, 128);
        }
        buf.writeBoolean(msg.canUndo);
        buf.writeBoolean(msg.canRedo);
        buf.writeUtf(msg.toastMessage, 256);
        buf.writeBoolean(msg.instanceResult != null);
        if (msg.instanceResult != null) {
            buf.writeUUID(msg.instanceResult.requestId());
            buf.writeItem(msg.instanceResult.stack());
        }
    }

    public static SyncRulesS2CPacket decode(FriendlyByteBuf buf) {
        byte[] compressed = buf.readByteArray(2 * 1024 * 1024);
        String json = gunzip(compressed);
        int count = buf.readVarInt();
        List<String> backups = new ArrayList<>(Math.min(count, 200));
        for (int i = 0; i < count; i++) {
            backups.add(buf.readUtf(128));
        }
        boolean canUndo = buf.readBoolean();
        boolean canRedo = buf.readBoolean();
        String toast = buf.readUtf(256);
        InstanceResult result = buf.readBoolean() ? new InstanceResult(buf.readUUID(), buf.readItem()) : null;
        return new SyncRulesS2CPacket(json, backups, canUndo, canRedo, toast, result);
    }

    public static void handle(SyncRulesS2CPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientRuleState.onRulesSynced(msg.rulesJson, msg.backups, msg.canUndo, msg.canRedo, msg.toastMessage, msg.instanceResult)
        ));
        ctx.get().setPacketHandled(true);
    }

    private static byte[] gzip(String str) {
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             GZIPOutputStream gos = new GZIPOutputStream(bos)) {
            gos.write(str.getBytes(StandardCharsets.UTF_8));
            gos.finish();
            return bos.toByteArray();
        } catch (Exception e) {
            return str.getBytes(StandardCharsets.UTF_8);
        }
    }

    private static String gunzip(byte[] bytes) {
        try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            return new String(gis.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }
}
