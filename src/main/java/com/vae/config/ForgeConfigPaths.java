package com.vae.config;

import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Selects only the two Forge TOMLs; the rule and backup directories are never relocated. */
public final class ForgeConfigPaths {
    private static final String SUBDIRECTORY = "vae";

    private ForgeConfigPaths() {}

    /**
     * Return a path relative to Forge's config root. The original file is retained as the backup
     * and an existing destination always wins. No failing migration writes a partial destination.
     */
    public static String select(Path configRoot, String fileName, Logger logger) {
        String relative = SUBDIRECTORY + "/" + fileName;
        Path folder = configRoot.resolve(SUBDIRECTORY);
        Path target = configRoot.resolve(relative);
        Path source = configRoot.resolve(fileName);
        Path staged = null;
        try {
            if (Files.isRegularFile(target)) return relative;
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Destination exists but is not a regular file");
            }
            Files.createDirectories(folder);
            // Stage next to the target, including on first run to verify the directory can be written.
            staged = Files.createTempFile(folder, "." + fileName + "-", ".tmp");
            if (!Files.notExists(source, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(source)) {
                    throw new IOException("Legacy config is inaccessible or not a regular file");
                }
                Files.copy(source, staged, StandardCopyOption.REPLACE_EXISTING);
                // Atomically publish the already-complete file, without allowing a concurrent
                // writer's target to be replaced (ATOMIC_MOVE can overwrite on some providers).
                Files.createLink(target, staged);
                logger.info("Migrated Forge config {} to {}; retained the original as backup.", source, target);
            }
            return relative;
        } catch (FileAlreadyExistsException e) {
            if (Files.isRegularFile(target)) return relative;
            logger.warn("Cannot prepare Forge config {}; using {} instead.", target, source, e);
            return fileName;
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            logger.warn("Cannot prepare Forge config {}; using {} instead.", target, source, e);
            return fileName;
        } finally {
            if (staged != null) {
                try {
                    Files.deleteIfExists(staged);
                } catch (IOException | SecurityException e) {
                    logger.warn("Cannot remove temporary Forge config copy {}.", staged, e);
                }
            }
        }
    }
}
