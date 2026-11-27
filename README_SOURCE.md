# Adddi 源码工程（1.2.4）

Minecraft **1.21.11** / Fabric Loader **0.20.1** / Fabric API **0.141.6** 的多维度传送门模组源码。

## 目录结构

```
adddi-src-1.2.4\
├─ build.gradle            构建脚本（Fabric Loom 1.19.4 + Yarn 1.21.11）
├─ settings.gradle         仓库配置（Fabric Maven）
├─ gradle.properties       版本号、依赖版本
├─ build_jar.bat           一键构建（调用本机 Gradle 9.8.2）
├─ libs\
│  └─ immersive-portals-6.0.7-mc1.21.11-fabric.jar   编译期依赖（DimLib / IP API）
└─ src\
   ├─ main\java\dev\adddi\
   │  ├─ AdddiMod.java              入口：方块注册、命令注册、传送门 tick、打火石点燃、合金剑选中
   │  ├─ AdddiCommands.java         /adddi /jumpdi /askdi /deldi /sounddi /whitelistdi
   │  │                             /changecodi /changedoorblockdi /randdi
   │  ├─ AdddiNetworking.java       过场预设的 S2C 同步
   │  ├─ DimConfig.java             单个维度的配置（框架方块、预设、白名单、出口坐标、门面、概率…）
   │  ├─ DimensionManager.java      JSON 持久化、DimLib 动态维度创建/删除、随机入口、逐门门面
   │  ├─ DimensionRegistryFixer.java 修复 DimLib 删除维度后注册表里的 null 坑（防自动保存崩溃）
   │  ├─ IpCompat.java              Immersive Portals 兼容（透视传送门、逐门移动/隐藏）
   │  ├─ PortalBlock.java           传送门方块（含隐藏外观状态）
   │  ├─ PortalFrame.java           框架识别（3×3~64×64）、点燃、朝向玩家
   │  ├─ PortalVisuals.java         用 BlockDisplay 显示「改成方块的传送门」
   │  └─ mixin\
   │     ├─ AbstractFireBlockMixin.java  允许在自定义维度点燃下界门
   │     ├─ HelperMixin.java             修复 IP 分层缓存空位（Sodium + 门中门）
   │     └─ AdddiMixinPlugin.java        仅在安装 IP 时应用 HelperMixin
   ├─ client\java\dev\adddi\client\
   │  └─ AdddiClient.java           加载过场（渐暗 + 正在加载世界 / 加载完成）
   └─ main\resources\
      ├─ fabric.mod.json           模组元数据
      ├─ adddi.mixins.json         Mixin 配置
      └─ assets\adddi\             blockstate / model / lang（en_us、zh_cn、zh_tw、lzh）
```

## 构建

方式一（命令行）：

```
build_jar.bat
```

产物位于 `build\libs\adddi-1.2.4.jar`。脚本默认使用 `C:\Users\Lilli\.jdks\openjdk-25.0.1` 作为 `JAVA_HOME`，
Gradle 使用 `D:\Documents\deepseek-harness\default-workspace\adddi\tools\gradle-9.8.2`；换机器时改这两处即可。

方式二（IDEA）：直接用 IntelliJ IDEA 打开本目录，等待 Gradle 同步完成后执行 `build` 任务。

> 注意：`gradle.bat` 在构建成功时也可能返回退出码 1，只要输出中有 `BUILD SUCCESSFUL` 即表示构建成功。

## 依赖说明

- `libs\immersive-portals-6.0.7-mc1.21.11-fabric.jar` 仅用于编译期（`modCompileOnly`），不会打包进 jar；
  运行时若未安装 Immersive Portals，模组自动退化为方块传送门模式。
- Fabric Loom 首次构建需要联网下载 Minecraft、Yarn 映射与 Fabric API。

## 安装使用

把构建出的 `adddi-1.2.4.jar` 放入 `.minecraft\mods`，需要 Fabric Loader 0.20.1+、Fabric API 0.141.6+；
功能说明见桌面的 `README.md`，版本变更见 `UPDATE.md`。
