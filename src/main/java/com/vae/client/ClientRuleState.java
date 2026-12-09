package com.vae.client;

import com.vae.engine.RuleEngine;
import com.vae.model.VaeRuleSet;
import com.vae.network.SyncRulesS2CPacket.InstanceResult;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Client-side synchronized state mirror, toast banner state, and active UI refresh hook.
 */
public final class ClientRuleState {
    private static List<String> backupNames = new ArrayList<>();
    private static boolean canUndo = false;
    private static boolean canRedo = false;
    private static String toastMessage = "";
    private static long toastUntilMs = 0L;
    private static BiConsumer<String, InstanceResult> onSyncListener = null;

    private ClientRuleState() {
    }

    public static void onRulesSynced(String rulesJson, List<String> backups, boolean undo, boolean redo,
                                     String toast, InstanceResult instanceResult) {
        if (Minecraft.getInstance().getSingleplayerServer() == null) {
            RuleEngine.getInstance().setRuleSet(VaeRuleSet.fromJson(rulesJson));
        }
        backupNames = backups != null ? new ArrayList<>(backups) : new ArrayList<>();
        canUndo = undo;
        canRedo = redo;
        if (toast != null && !toast.isBlank()) {
            showToast(toast);
        }
        if (onSyncListener != null) {
            onSyncListener.accept(toast, instanceResult);
        }
    }

    public static void showToast(String message) {
        toastMessage = message != null ? message : "";
        toastUntilMs = System.currentTimeMillis() + 3500L;
    }

    public static String getActiveToast() {
        if (System.currentTimeMillis() > toastUntilMs) {
            return "";
        }
        return toastMessage;
    }

    public static List<String> getBackupNames() {
        return Collections.unmodifiableList(backupNames);
    }

    public static boolean canUndo() {
        return canUndo;
    }

    public static boolean canRedo() {
        return canRedo;
    }

    public static void setOnSyncListener(BiConsumer<String, InstanceResult> listener) {
        onSyncListener = listener;
    }
}
