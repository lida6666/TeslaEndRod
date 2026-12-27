# ⚡ TeslaEndRod (Paper 26.x)

专为 **Paper 26.x（Java 25）** 打造的极致特斯拉电弧插件：通过指令获取带有原版级自定义附魔 `teslaendrod:tesla_arc` 与完整属性系统的**特斯拉电弧避雷针（默认）**或**末地烛**，释放多层 3D 体积特斯拉电弧，也可潜行部署为会彼此拉起“雅各布天梯”共振电弧桥、放电时触发原版避雷针白光与红石脉冲的**特斯拉电塔**。

**v1.1.0 起默认启用 `eco` 轻量省电档位**，专为 **2 核 2G 内存 / 仅分配 1G 堆内存（`-Xmx1G`）** 的轻量服务器深度优化，同时保留 `balanced` 与 `ultra` 档位供高配服一键切换。

## 🚀 2h2g / 1G 堆内存性能优化（v1.1.0）

- **三级性能预设**：`/tesla quality <eco|balanced|ultra>` 实时切换并持久化保存至 `config.yml`
  | 档位 | 适用配置 | Display 上限 | 粒子预算/tick | 余晖上限 | 视距裁剪 | 粒子步长 | 3D 外鞘 / 分叉实体 |
  | --- | --- | --- | --- | --- | --- | --- | --- |
  | **`eco`（默认）** | 2h2g / 1G 堆 | `80` | `550` | `16` | `48` 格 | `0.24` | 关闭（主干抽稀 2x） |
  | `balanced` | 4h4g / 2G+ | `180` | `1200` | `28` | `64` 格 | `0.16` | 开启外鞘（抽稀 2x） |
  | `ultra` | 高配 / 单机 | `600` | `4000` | `64` | `96` 格 | `0.09` | 全开（原始密度） |
- **动态 MSPT / TPS 自动降级保护**：每 20 tick 采样一次服务端 MSPT 与 TPS；`>= 38ms` / `< 18.5 TPS` 进入**一级限流**（粒子预算减半、暂停新 Display），`>= 46ms` / `< 16.5 TPS` 进入**应急保护**（粒子压至 1/4、暂停所有装饰电晕与余晖）。
- **零分配 & 低 GC 调优**：
  - `ConductiveBlockFinder` 使用静态 `Material` 布尔查找表 + 区块已加载校验 + Paper 零分配 `World#getType(x,y,z)`（彻底消除 `CraftBlock` 堆垃圾与同步区块加载）。
  - 固定主题 `DustOptions` / `DustTransition` 与 `BlockData` 全局缓存；`DisplayEntityManager` 与 `TeslaArcRenderer` 改用 O(1) swap-and-pop 回收。
  - `overcharge_beam` 伤害判定由全图遍历替换为紧凑 `BoundingBox` 区域查询。
  - 所有粒子与电塔均按 `viewDistance` 精确裁剪（无附近玩家时零发包、零实体生成）；电塔支持错峰轮询、每 tick 处理上限与 5 秒导电目标缓存。

### 推荐 2h2g 服务器启动参数（`-Xmx1G`）

```bash
java -Xms1G -Xmx1G -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=100 \
  -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch \
  -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M \
  -XX:G1ReservePercent=20 -XX:InitiatingHeapOccupancyPercent=15 \
  -jar paper.jar --nogui
```

> 建议配合 `server.properties`：`view-distance=6`、`simulation-distance=4`，以及在 `plugins/TeslaEndRod/config.yml` 中保持 `performance.profile: eco`。

## ✨ 核心特性

- **原版级自定义附魔 & 双载体支持**：在 Paper `PluginBootstrap` 阶段通过 `RegistryEvents.ENCHANTMENT` 正式注册 `teslaendrod:tesla_arc`（附魔台最高 V，指令最高 Lv.10 / 10,000 kV），**默认载体为避雷针**，同时完整支持 **Paper 26.x 全部 8 种铜质氧化/涂蜡避雷针变体** 与 **末地烛（`end_rod`）**。
- **7 层视觉特效管线**：3D 体积 `BlockDisplay`（`WHITE_CONCRETE` 发光核心 + 可选染色玻璃外鞘，带 60FPS 缩细插值淡出）、两级利希滕贝格分叉、雅各布天梯热浮力上拱、`DUST` / `DUST_COLOR_TRANSITION`、`ELECTRIC_SPARK`、`END_ROD`、Paper 26.x 原生 `Particle.TRAIL` 流光拖尾与主题色 `Particle.FLASH` 爆闪。
- **物理与红石联动**：真实导电方块吸附（避雷针/末地烛/铜/铁/铁链/金/水）、圣艾尔摩之火窜动电弧、避雷针电塔放电触发 **4 tick 通电白光与红石脉冲**、分层音效合成。
- **零泄漏安全保障**：所有临时 `BlockDisplay` 实体均设为 `persistent=false` 并带有专属 PDC 标记，关服或执行 `/tesla clear` 时自动彻底清理。

## 🎮 操作指南

| 操作 | 效果 |
| --- | --- |
| **右键（空气/方块）** | 释放当前放电模式 / 开关持续电弧（含 6 tick 防抖） |
| **左键（空气/方块/生物）** | 瞬发高压鞭击电弧 |
| **Shift + 左键** | 切换 4 种放电模式 |
| **Shift + 右键空气** | 切换 6 种视觉主题配色 |
| **Shift + 右键方块** | 放置为特斯拉避雷针/线圈电塔（支持任意朝向，破坏后原样返还载体） |

## 🔮 4 种放电模式

| ID | 名称 | 说明 |
| --- | --- | --- |
| `continuous` | 持续电弧 | 可开关的持续等离子束 + 伴随细丝 + 自动连锁导电（ActionBar 常驻显示） |
| `chain_storm` | 连锁风暴 | 多股编织主束齐射，随后逐 tick 向大范围目标级联扩散形成闪电蛛网 |
| `tesla_nova` | 特斯拉新星 | 0.4s 双层旋转 3D 电磁环 + `ENCHANT` / `PORTAL` 向心内爆蓄力后，引爆 360° 球形特斯拉电牢 |
| `overcharge_beam` | 超导过载 | 三螺旋超导主束 + 径向撕裂分叉 + 垂直激波环 + 终点等离子喷泉 |

## 🎨 6 套视觉主题

`classic_cyan`（经典蓝白，默认）、`tesla_violet`（高压紫电）、`crimson_plasma`（等离子红）、`emerald_ion`（翡翠电磁）、`solar_gold`（鎏金圣雷）、`prismatic`（霓虹极光动态彩虹）。

## 📜 指令列表

根指令 `/tesla`（别名：`/teslarod`、`/ter`）：

```text
/tesla give [玩家] [等级1-10] [主题] [模式] [载体]   # 获取特斯拉避雷针（默认）或末地烛
/tesla enchant [等级1-10]                            # 为主手避雷针（任意变体）或末地烛赋予特斯拉附魔
/tesla mode <模式>                                   # 切换手持武器的放电模式
/tesla theme <主题>                                  # 切换手持武器的视觉主题
/tesla quality <eco|balanced|ultra>                  # 一键切换服务端性能档位并保存到 config.yml
/tesla info                                          # 查看 MSPT、TPS 自动保护、粒子与 Display 实时监控
/tesla clear                                         # 清空所有活跃电弧与临时 3D Display 实体
/tesla reload                                        # 热重载 config.yml
```

可选 `[载体]` 参数：`lightning_rod`（默认）、`exposed_lightning_rod`、`weathered_lightning_rod`、`oxidized_lightning_rod`、`waxed_lightning_rod`、`waxed_exposed_lightning_rod`、`waxed_weathered_lightning_rod`、`waxed_oxidized_lightning_rod`、`end_rod`。

## 🔧 环境要求与构建

- **服务端**：Paper **26.1 / 26.2 / 26.3 / 26.4+**（基于 `api-version: '26.1'`）
- **Java 版本**：**Java 25+**

```bash
./gradlew clean test build
```

构建产物位于 `build/libs/TeslaEndRod-1.1.0.jar`。

## 权限节点

- `teslaendrod.use`（默认 `true`）：使用避雷针/末地烛、切换模式与主题
- `teslaendrod.place`（默认 `true`）：潜行部署特斯拉避雷针/线圈电塔
- `teslaendrod.admin`（默认 `op`）：执行 `give`、`enchant`、`quality`、`clear`、`reload`

## 📄 License

MIT License © 2026 lida6666
