# Visual Attribute Editor (可视化属性编辑器)

<p align="center">
  <img src="release/icons/icon.png" width="160" alt="Visual Attribute Editor Icon">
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
- **单件定制与全局规则**：支持仅修改当前物品实例，或通过全局规则动态作用于同类物品且不修改原始 NBT。
- **批量编辑与差异预览**：按分类、来源模组或标签筛选目标，支持倍率缩放与生效前逐件对比。
- **实时预览与恢复中心**：内置游戏内提示框预览、穿戴前后实战对比、撤销/重做、按模组重置、自动备份与剪贴板 JSON 导入导出。
- **可选模组联动**：独立运行，同时兼容 **JEI**、**Curios API**、**Iron's Spells 'n Spellbooks（可视化法术编辑）** 与 **SlashBlade: Resharped**。

## 界面截图 / Screenshots

| 主工作台（属性编辑与提示框预览） | 实战提升对比 |
| :---: | :---: |
| ![Main Workbench](release/screenshots/01_workbench_edit.png) | ![Role Analysis](release/screenshots/02_workbench_role_analysis.png) |

| 属性选择器（分类与拼音检索） | 批量编辑向导（范围筛选） |
| :---: | :---: |
| ![Attribute Picker](release/screenshots/03_attribute_picker.png) | ![Batch Scope](release/screenshots/04_batch_wizard_scope.png) |

| 批量编辑预览（修改前后对比） | 规则、备份与模板管理 |
| :---: | :---: |
| ![Batch Preview](release/screenshots/05_batch_wizard_preview.png) | ![Rule Manager](release/screenshots/06_rule_manager.png) |

## 构建与测试 / Build & Test

```bash
./gradlew test
./gradlew build
```

## 项目结构 / Project Layout

- `src/main/` 存放模组源码和游戏资源，`src/test/` 存放单元测试。
- `gradle/wrapper/` 存放 Gradle Wrapper 配置和启动组件，根目录的 `gradlew` 与 `gradlew.bat` 分别用于 macOS / Linux 和 Windows。
- [`docs/设计报告.md`](docs/设计报告.md) 记录架构、交互设计和开发路线。
- `release/` 下的 `descriptions/`、`icons/`、`screenshots/` 分别存放平台文案、发布图标和界面截图。

## 界面字体 / UI Font

编辑器优先使用本机已安装的微软雅黑。未安装时，或微软雅黑缺少某个字形时，界面会使用 Minecraft 自带的字体渲染对应文字。

## 开源许可 / License

本项目源代码及自制资源基于 **[MIT License](LICENSE)** 开源。
