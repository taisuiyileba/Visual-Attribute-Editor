# Visual Attribute Editor (可视化属性编辑器)

<p align="center">
  <img src="docs/images/icon.png" width="160" alt="Visual Attribute Editor Icon">
</p>

> **Minecraft 1.20.1 · Forge** | **MIT License**

一款适用于 Minecraft 1.20.1（Forge）的游戏内物品属性可视化编辑工具，无需编写指令、脚本或手动编辑 NBT，即可调整物品属性、耐久及兼容模组的专属数值，并支持实时预览与安全回滚。

An in-game visual item attribute editor for Minecraft 1.20.1 Forge, featuring direct final-value editing, live previews, batch rules, and safe rollback.

---

## 打开方式 / Controls

- 游戏内按 **`K`**：打开编辑器（手持物品时自动定位至该物品）
- 界面中悬停物品按 **`Alt + E`**：在背包、容器、饰品栏或 JEI 中直接编辑
- 指令 **`/vae`**：打开完整工作台

## 主要功能 / Features

- **直接按最终数值编辑**：按游戏内面板显示值直接调整攻击伤害、攻击速度与百分比属性，无需换算底层偏移与修饰器运算类型。
- **单件定制与全局规则**：支持 **「单件」** 仅修改当前物品实例，或通过 **「同类」** 全局规则动态作用于同类物品且不修改原始 NBT。
- **批量修改与差异预览**：按分类、来源模组、属性区间或标签筛选目标，支持倍率缩放、批量法术绑定与生效前逐件对比排除。
- **实时预览与规则管理**：内置 1:1 游戏内提示框预览、穿戴前后数值对比、撤销/重做、按模组重置、自动备份、模板复用与剪贴板 JSON 导入导出。
- **可选模组联动**：独立运行，同时兼容 **JEI**、**Curios API**、**Iron's Spells 'n Spellbooks（可视化法术编辑）** 与 **SlashBlade: Resharped**。

## 界面截图 / Screenshots

| 装备编辑工作区（三栏校调台与实感检视） | 属性选择器（分类筛选与拼音检索） |
| :---: | :---: |
| ![Equipment Editor](docs/images/01_workbench_edit.png) | ![Attribute Picker](docs/images/02_attribute_picker.png) |

| 批量调校工作区（左栏筛选配置 + 右栏实时预览） | 规则账本工作区（批量 / 单品 / 模板 / 备份） |
| :---: | :---: |
| ![Batch Studio](docs/images/03_batch_studio.png) | ![Rule Ledger](docs/images/04_rule_ledger.png) |

## 构建与测试 / Build & Test

```bash
./gradlew test
./gradlew build
```

## CurseForge 发布 / CurseForge Release

先运行 `./gradlew test` 与 `./gradlew build` 生成正式 jar，再运行 `python publish.py --check` 预览本版本的发布元数据与 jar 校验结果，确认无误后加 `python publish.py --upload` 执行上传。

在 `publish.py` 的 `RELEASE_NOTES` 中填写与 `gradle.properties` 版本号对应的更新公告。运行 `python publish.py --sync-updates` 可用同一份公告刷新 Forge 的 `updates.json`。

通过 `CURSEFORGE_API_TOKEN` 环境变量提供令牌，或使用 `--tokens <path>` 指定与 BossesRiseDelight 发布脚本相同格式的 `api_tokens.json`。令牌、发布回执和构建产物均保存在本地。

## 项目结构 / Project Layout

- `src/main/` 存放模组源码和游戏资源，`src/test/` 存放单元测试。
- `gradle/wrapper/` 存放 Gradle Wrapper 配置和启动组件，根目录的 `gradlew` 与 `gradlew.bat` 分别用于 macOS / Linux 和 Windows。
- 根目录的 `publish.py` 包含 CurseForge 发布流程和更新公告，`curseforge.json` 保存发布配置。
- [`docs/设计报告.md`](docs/设计报告.md) 记录架构、交互设计和开发路线。
- `docs/images/` 存放 README 展示图片，`release/` 和 `tools/` 用于本地发布资料和辅助工具。

## 界面字体 / UI Font

编辑器优先使用本机已安装的微软雅黑。未安装时，或微软雅黑缺少某个字形时，界面会使用 Minecraft 自带的字体渲染对应文字。

## 开源许可 / License

本项目源代码及自制资源基于 **[MIT License](LICENSE)** 开源。

## 配置与升级 / Configuration

- 通用配置：`config/vae/vae-common.toml`；客户端配置：`config/vae/vae-client.toml`。首次使用新路径时会复制旧版 `config/` 根目录下的同名文件，保留原件；新旧同时存在时以新文件为准。
- `[general].useGlobalConfigStorage` 默认 `true`，同一游戏实例的各世界共享 `config/vae/rules.json`。已明确设置的 `false` 不变。想继续使用各世界原有的规则和备份，请将此项设为 `false` 并重启；规则和备份不会因 TOML 迁移而移动或合并。
- COMMON and CLIENT settings now live under `config/vae/`. A root-level legacy file is copied only if its new counterpart is missing. Global rule storage is the default; set `useGlobalConfigStorage = false` to use each world's `serverconfig/vae/` rules and backups.
