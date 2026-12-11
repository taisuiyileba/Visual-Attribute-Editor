package com.vae.engine;

import com.vae.VisualAttributeEditor;
import com.vae.config.VaeConfig;
import com.vae.model.VaeRuleSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.fml.loading.FMLPaths;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Handles JSON persistence (per-world serverconfig OR global config/vae),
 * automatic timestamped backups before destructive resets, and backup restoration.
 */
public final class RuleStorageManager {
    private static final DateTimeFormatter BACKUP_FMT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final LevelResource SERVER_CONFIG = new LevelResource("serverconfig");
    private static final String DIR_NAME = "vae";
    private static final String RULES_FILE = "rules.json";
    private static final String BACKUPS_DIR = "backups";

    private RuleStorageManager() {
    }

    public static Path getGlobalDir() {
        return FMLPaths.CONFIGDIR.get().resolve(DIR_NAME);
    }

    public static Path getActiveDir(@Nullable MinecraftServer server) {
        if (server == null || VaeConfig.COMMON.useGlobalConfigStorage.get()) {
            return getGlobalDir();
        }
        return getWorldDir(server);
    }

    private static Path getWorldDir(MinecraftServer server) {
        return server.getWorldPath(SERVER_CONFIG).resolve(DIR_NAME);
    }

    public static VaeRuleSet load(@Nullable MinecraftServer server) {
        // Only initial server load checks for inactive world data; reloads and writes honor the selected scope.
        if (server != null && VaeConfig.COMMON.useGlobalConfigStorage.get()) {
            Path worldDir = getWorldDir(server);
            if (Files.isRegularFile(worldDir.resolve(RULES_FILE)) || Files.isDirectory(worldDir.resolve(BACKUPS_DIR))) {
                VisualAttributeEditor.LOGGER.info(
                        "VAE is using global rule storage. Existing per-world rules or backups at {} are left untouched. "
                                + "To use per-world storage again, set general.useGlobalConfigStorage=false and restart the server.",
                        worldDir);
            }
        }
        VaeRuleSet loaded = tryLoad(server);
        return loaded != null ? loaded : new VaeRuleSet();
    }

    @Nullable
    public static VaeRuleSet tryLoad(@Nullable MinecraftServer server) {
        Path dir = getActiveDir(server);
        Path file = dir.resolve(RULES_FILE);
        // If per-world file doesn't exist yet, try seeding from global default config (great for modpacks!)
        if (!Files.exists(file) && server != null) {
            Path globalFile = getGlobalDir().resolve(RULES_FILE);
            if (Files.exists(globalFile)) {
                file = globalFile;
            }
        }
        if (!Files.exists(file)) {
            return new VaeRuleSet();
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            return VaeRuleSet.fromJson(json);
        } catch (Exception e) {
            VisualAttributeEditor.LOGGER.error("Failed to load VAE rules from {}: {}", file, e.getMessage());
            return null;
        }
    }

    public static void publish(MinecraftServer server, VaeRuleSet rules) {
        RuleEngine.getInstance().publishRuleSet(rules);
        save(server, rules);
    }

    public static void save(@Nullable MinecraftServer server, VaeRuleSet rules) {
        Path dir = getActiveDir(server);
        saveToDir(dir, rules);
    }

    public static void exportToGlobal(VaeRuleSet rules) {
        saveToDir(getGlobalDir(), rules);
    }

    private static void saveToDir(Path dir, VaeRuleSet rules) {
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve(RULES_FILE);
            Files.writeString(file, rules.toJson(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            VisualAttributeEditor.LOGGER.error("Failed to save VAE rules to {}: {}", dir, e.getMessage());
        }
    }

    @Nullable
    public static String createBackup(@Nullable MinecraftServer server, VaeRuleSet rules, String tag) {
        Path backupDir = getActiveDir(server).resolve(BACKUPS_DIR);
        try {
            Files.createDirectories(backupDir);
            String stamp = LocalDateTime.now().format(BACKUP_FMT);
            String safeTag = (tag == null || tag.isBlank()) ? "manual" : tag.replaceAll("[^a-zA-Z0-9_-]", "_");
            String fileName = safeTag + "_" + stamp + ".json";
            Files.writeString(backupDir.resolve(fileName), rules.toJson(), StandardCharsets.UTF_8);
            pruneOldBackups(backupDir, VaeConfig.COMMON.maxBackupsKept.get());
            return fileName;
        } catch (IOException e) {
            VisualAttributeEditor.LOGGER.error("Failed to create VAE backup: {}", e.getMessage());
            return null;
        }
    }

    public static List<String> listBackups(@Nullable MinecraftServer server) {
        Path backupDir = getActiveDir(server).resolve(BACKUPS_DIR);
        if (!Files.exists(backupDir)) return List.of();
        try (Stream<Path> stream = Files.list(backupDir)) {
            return stream
                    .filter(p -> p.getFileName().toString().endsWith(".json"))
                    .map(p -> p.getFileName().toString())
                    .sorted(Comparator.reverseOrder())
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    @Nullable
    public static VaeRuleSet loadBackup(@Nullable MinecraftServer server, String fileName) {
        if (fileName == null || fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            return null;
        }
        Path file = getActiveDir(server).resolve(BACKUPS_DIR).resolve(fileName);
        if (!Files.exists(file)) return null;
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            return VaeRuleSet.fromJson(json);
        } catch (Exception e) {
            VisualAttributeEditor.LOGGER.error("Failed to restore backup {}: {}", fileName, e.getMessage());
            return null;
        }
    }

    private static void pruneOldBackups(Path backupDir, int maxKeep) {
        try (Stream<Path> stream = Files.list(backupDir)) {
            List<Path> files = new ArrayList<>(stream
                    .filter(p -> p.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList());
            for (int i = maxKeep; i < files.size(); i++) {
                Files.deleteIfExists(files.get(i));
            }
        } catch (IOException ignored) {
        }
    }
}
