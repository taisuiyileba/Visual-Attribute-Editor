package com.vae.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class VaeConfig {
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    static {
        ForgeConfigSpec.Builder commonBuilder = new ForgeConfigSpec.Builder();
        COMMON = new Common(commonBuilder);
        COMMON_SPEC = commonBuilder.build();

        ForgeConfigSpec.Builder clientBuilder = new ForgeConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();
    }

    public static class Common {
        public final ForgeConfigSpec.BooleanValue useGlobalConfigStorage;
        public final ForgeConfigSpec.BooleanValue allowSingleplayerWithoutCheats;
        public final ForgeConfigSpec.IntValue serverRequiredPermissionLevel;
        public final ForgeConfigSpec.BooleanValue autoBackupOnReset;
        public final ForgeConfigSpec.IntValue maxBackupsKept;
        public final ForgeConfigSpec.BooleanValue enableLazyNbtRuleSync;

        Common(ForgeConfigSpec.Builder builder) {
            builder.push("general");
            useGlobalConfigStorage = builder
                    .comment("If true, rules are stored globally in config/vae/rules.json (shared across worlds, ideal for modpacks). If false, stored per-world in <world>/serverconfig/vae/rules.json.")
                    .define("useGlobalConfigStorage", false);
            allowSingleplayerWithoutCheats = builder
                    .comment("Allow editing attributes in singleplayer worlds even when cheats are disabled (true = beginner-friendly default).")
                    .define("allowSingleplayerWithoutCheats", true);
            serverRequiredPermissionLevel = builder
                    .comment("OP permission level required on dedicated multiplayer servers to edit rules (default 2).")
                    .defineInRange("serverRequiredPermissionLevel", 2, 0, 4);
            autoBackupOnReset = builder
                    .comment("Automatically create a timestamped JSON backup before performing a full or mod-level reset.")
                    .define("autoBackupOnReset", true);
            maxBackupsKept = builder
                    .comment("Maximum number of auto-backup files to retain.")
                    .defineInRange("maxBackupsKept", 20, 1, 100);
            enableLazyNbtRuleSync = builder
                    .comment("Automatically apply global NBT compat rules (e.g. Iron's Spellbooks maxSpells, SlashBlade BladeState) to newly obtained/held items.")
                    .define("enableLazyNbtRuleSync", true);
            builder.pop();
        }
    }

    public static class Client {
        public final ForgeConfigSpec.BooleanValue defaultAdvancedMode;
        public final ForgeConfigSpec.BooleanValue preferInstanceModeOnHeldHotkey;
        public final ForgeConfigSpec.BooleanValue showModifiedBadgeInTooltip;
        public final ForgeConfigSpec.BooleanValue useSmoothFont;
        public final ForgeConfigSpec.BooleanValue backgroundBlur;
        public final ForgeConfigSpec.ConfigValue<String> uiScaleMode;

        Client(ForgeConfigSpec.Builder builder) {
            builder.push("ui");
            defaultAdvancedMode = builder
                    .comment("Start editor in Advanced Mode (shows raw Registry IDs, Operation enums, and custom UUIDs). False = Beginner-friendly Simple Mode.")
                    .define("defaultAdvancedMode", false);
            preferInstanceModeOnHeldHotkey = builder
                    .comment("When opening Quick Edit via held-item hotkey (K), default to Single Instance mode instead of Global Rule mode.")
                    .define("preferInstanceModeOnHeldHotkey", false);
            showModifiedBadgeInTooltip = builder
                    .comment("Show a subtle badge line in item tooltips when an item is enhanced by Visual Attribute Editor.")
                    .define("showModifiedBadgeInTooltip", true);
            useSmoothFont = builder
                    .comment("Use linear filtering for glyphs rendered from the installed Microsoft YaHei font.")
                    .define("useSmoothFont", true);
            backgroundBlur = builder
                    .comment("Blur the world behind editor screens. The editor uses a darker overlay when this is disabled.")
                    .define("backgroundBlur", true);
            uiScaleMode = builder
                    .comment("UI density/scaling mode: AUTO (adapts cleanly for high GUI scales), STANDARD (1.0x), or COMPACT (more rows visible).")
                    .define("uiScaleMode", "AUTO");
            builder.pop();
        }
    }
}
