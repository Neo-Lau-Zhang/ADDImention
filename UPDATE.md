# Adddi 1.2.4 更新说明

## 本次重点：英文语言支持

1. 所有指令的聊天提示改为 Minecraft 可翻译文本（`adddi.msg.*`）：
   `/adddi`、`/jumpdi`、`/askdi`、`/deldi`、`/sounddi`、`/whitelistdi`、
   `/changecodi`、`/changedoorblockdi`、`/randdi`，以及下界合金剑选中提示。
2. 加载过场文字（正在加载世界 / 加载完成）也改为可翻译文本（`adddi.hud.*`）。
3. 语言规则：
   - 简体中文（`zh_cn`）、繁体中文（`zh_tw`）、文言文（`lzh`）：显示中文。
   - 英文及其他非中文语言：显示英文。
   - 未提供翻译的语言：回退到英文。
4. 语言文件位于 jar 内 `assets/adddi/lang/`：`en_us.json`、`zh_cn.json`、`zh_tw.json`、`lzh.json`
   （`zh_tw` 为繁体文本，`lzh` 复用简体文本）。

## 兼容性

- 功能与 1.2.3 相同：3×3–64×64 框架、逐门 `/changecodi` 与 `/changedoorblockdi`、
  自定义维度可点燃下界门、Sodium + 「门中门」兼容修复等。
- 仅替换 jar 即可，旧存档无需迁移。

## 文件

- `adddi-1.2.4.jar`
