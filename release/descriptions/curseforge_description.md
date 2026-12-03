# Visual Attribute Editor (VAE)

## Overview

**Visual Attribute Editor (VAE)** is an in-game item attribute editing tool for **Minecraft 1.20.1 (Forge)**. It provides a structured graphical workbench for modifying item attributes, durability, and supported modded item data directly in-game without commands, scripts, or manual NBT editing.

---

## Controls & Commands

| Input | Action |
| :--- | :--- |
| **`K`** (in-game) | Open the editor and select the held item if present |
| **`Alt + E`** (hovering an item) | Edit an item directly from Inventory, Containers, Curios, or JEI |
| **`/vae`** | Open the full attribute workbench |

---

## Features

- **Direct Final-Value Editing**: Displays and edits final in-game tooltip values directly (e.g., editing a Diamond Sword's attack damage from `7` to `15`) and presents percentage-based stats in `%`, removing manual offset calculations and modifier operation jargon.
- **Instance & Global Modes**: Choose between editing only the single held item or creating a global rule that dynamically applies to all items of that type without altering base item NBT.
- **Live Preview & Impact Comparison**: Includes a live in-game tooltip preview alongside estimated combat and stat changes (damage, DPS, health, and movement speed) before saving.
- **Guided Batch Editing**: Filter items by category, source mod, or tag to scale or add attributes in bulk, with a full before/after diff preview and per-item exclusion before applying.
- **Rule Management & Recovery**: Supports Undo/Redo, single-item restoration, per-mod reset, automatic JSON backups before bulk resets, and clipboard JSON import/export for sharing configurations.
- **Durability & Unbreakable**: Adjust maximum item durability or toggle the vanilla Unbreakable state directly in the workbench.

---

## Mod Compatibility

All integrations are optional and require no hard dependencies:

- **JEI**: Hover over any ingredient and press `Alt + E` to edit its global rules.
- **Curios API**: Automatically detects accessory slots and applies attribute modifiers accordingly.
- **Iron's Spells 'n Spellbooks**: Provides a visual spell editor for configuring spell slots and bound spells on weapons, armor, curios, or spellbooks.
- **SlashBlade: Resharped**: Supports editing base attack modifier, blade max durability, Refine, KillCount, ProudSoul, and broken state.

---

## Notes & Permissions

- **Singleplayer**: Enabled by default even when cheats are disabled (configurable in `vae-common.toml`).
- **Multiplayer**: Required on **both client and server**. Editing requires Operator permission (level 2 by default), and saved rules synchronize automatically to all clients.
- **Language**: The in-game UI in `v1.0.0` is currently available in Simplified Chinese.
- **License**: Released under the **MIT License**. Free to include in modpacks.
