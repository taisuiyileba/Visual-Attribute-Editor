package com.vae.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ForgeConfigPathsTest {
    @TempDir Path root;

    @Test
    void freshConfigUsesNewPathWithoutCreatingPlaceholderToml() throws IOException {
        assertEquals("vae/vae-common.toml", select("vae-common.toml"));
        assertTrue(Files.isDirectory(root.resolve("vae")));
        try (var files = Files.list(root.resolve("vae"))) {
            assertEquals(List.of(), files.toList());
        }
    }

    @Test
    void copiesTheOldFileExactlyAndDoesNotChangeOrDeleteIt() throws IOException {
        Path legacy = root.resolve("vae-client.toml");
        byte[] data = "# custom comment\r\nworkbenchScale = 2.0\r\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(legacy, data);

        assertEquals("vae/vae-client.toml", select("vae-client.toml"));
        Path target = root.resolve("vae/vae-client.toml");
        assertArrayEquals(data, Files.readAllBytes(target));
        // Forge writes the destination later; the backup must not share its inode.
        Files.writeString(target, "workbenchScale = 1.0\n");
        assertArrayEquals(data, Files.readAllBytes(legacy));
        try (var files = Files.list(target.getParent())) {
            assertEquals(List.of(target), files.toList());
        }
    }

    @Test
    void existingNewFileWinsEvenWhenOldFileAlsoExists() throws IOException {
        Files.writeString(root.resolve("vae-common.toml"), "old = true\n");
        Files.createDirectory(root.resolve("vae"));
        Path target = Files.writeString(root.resolve("vae/vae-common.toml"), "new = true\n");

        assertEquals("vae/vae-common.toml", select("vae-common.toml"));
        assertEquals("new = true\n", Files.readString(target));
        assertEquals("old = true\n", Files.readString(root.resolve("vae-common.toml")));
    }

    @Test
    void oneBlockedDestinationDoesNotPreventOtherConfigMigrating() throws IOException {
        Files.createDirectories(root.resolve("vae/vae-common.toml"));
        Path common = Files.writeString(root.resolve("vae-common.toml"), "old = true\n");
        Path client = Files.writeString(root.resolve("vae-client.toml"), "client = true\n");

        assertEquals("vae-common.toml", select("vae-common.toml"));
        assertEquals("vae/vae-client.toml", select("vae-client.toml"));
        assertEquals("old = true\n", Files.readString(common));
        assertEquals("client = true\n", Files.readString(client));
        assertEquals("client = true\n", Files.readString(root.resolve("vae/vae-client.toml")));
        assertTrue(Files.isDirectory(root.resolve("vae/vae-common.toml")));
    }

    @Test
    void blockedConfigDirectoryFallsBackToUnchangedLegacyConfig() throws IOException {
        Path legacy = Files.writeString(root.resolve("vae-common.toml"), "old = true\n");
        Path blocker = Files.writeString(root.resolve("vae"), "do not touch\n");

        assertEquals("vae-common.toml", select("vae-common.toml"));
        assertEquals("old = true\n", Files.readString(legacy));
        assertEquals("do not touch\n", Files.readString(blocker));
    }

    private String select(String filename) {
        return ForgeConfigPaths.select(root, filename, LoggerFactory.getLogger(ForgeConfigPathsTest.class));
    }
}
