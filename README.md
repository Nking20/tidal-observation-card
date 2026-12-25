# 潮汐观测卡（TRS）

适用于 Minecraft 1.20.1 + Forge 的日常风险决策模组。

## 主要玩法

- 每日刷新潮汐观测卡：先支付观测成本，再决定兑换或放弃。
- 潮汐轮转：积累潮汐值，通过锁定、刷新与结算调整奖励。
- 可视化奖励池编辑器：在游戏内维护奖励条目，并支持配置检查与重载。

## 安装与升级

- Minecraft：1.20.1
- 模组加载器：Forge 47.4.0（47.4+ / 47.x；实际构建验证见迁移报告）
- Java：17
- 客户端和服务端都必须安装相同 Forge 版 TRS；不能与 NeoForge/1.21.1 版互通。
- 请先备份世界和 `config/trs`；不要将 1.21.1 世界直接降级到 1.20.1。TRS 使用 1.20.1 原生物品 NBT，数量另存，支持本版本存档恢复。

## 管理指令

- `/trs reload`：重载并同步配置。
- `/trs doctor`：检查配置问题。
- `/trs config`：打开可视化奖励池编辑器。

新安装会在 `config/trs` 生成 `trsset.json`、`tidal_levels.json`、`tidal_pools.json` 和 `tidal_spin.json`。
已有的 `.json5` 文件可继续使用。同名文件同时存在时，优先读取 `.json5`，局内编辑也会写回正在使用的文件。

### 界面反馈配置

在 `trsset.json` 或目前使用的 `trsset.json5` 根对象中添加或修改 `feedback`，然后执行 `/trs reload`。

| 字段 | 默认值 | 含义 |
|---|---:|---|
| `sound_volume` | 1.0 | TRS 观测界面音量倍率，范围 0～1，0 为静音 |
| `spin_duration_ms` | 1050 | 轮转符号滚动总时长，范围 0～4000 毫秒，0 为直接显示结果 |
| `draw_result_hold_ms` | 2200 | 开奖滚动结束后展示结果的时长，范围 0～5000 毫秒 |
| `micro_animations` | true | 卡面和按钮缓动、悬停物品缩放、玉环高亮过渡 |

`/trs config` 默认打开可视化奖励池，点击「其他配置」可通过表单调整通用设置、等级费用、轮转规则和放弃补偿。组内较多的选项可滚动查看。保存成功即生效，保存前会检查文件版本。对旧 `.json5` 保存表单时，文件保留原扩展名和数据项，格式会统一成 JSON，注释会移除。刷新时刻请使用 `trsset` 的 `refresh`，`tidal_levels` 中的旧时刻字段仅为兼容保留。

本项目采用 All Rights Reserved 许可。

## 构建

使用 JDK 17 执行 `./gradlew build`；JEI、AE2、RS 为可选依赖，实际兼容性以对应版本验证为准。

### 云端/无 GUI 服务端验证

```sh
./gradlew build
./gradlew runGameTestServer -x downloadAssets -x extractNatives
python3 scripts/prepare-restart-probe.py
./gradlew runGameTestServer -x downloadAssets -x extractNatives -PtrsRestartProbe
```

第一轮生成合成测试玩家的真实 playerdata 文件。第二轮导入该检查点到新的测试服务器进程，验证未领取物品、退款、报价、被动观测进度及背包的持久化。脚本只读取本工程 `run-gametest` 测试世界，不应对实际玩家存档运行。

要让测试进程同时加载可选联动，增加 `-PtrsCompatRuntime`。该配置使用 AE2 Forge 15.4.12、GuideME 20.1.7、RS Forge 1.12.4、JEI Forge 15.75.0.244 及其 Mezz Config 0.7.1。
