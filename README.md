# ⚡ TeslaEndRod (Paper 26.x)

专为 **Paper 26.x（Java 25）** 打造的特斯拉电弧末地烛插件：通过指令获取带有原版级自定义附魔 `teslaendrod:tesla_arc` 的**特斯拉电弧末地烛**，支持准星附近锥形自动索敌、第一人称防遮挡防闪屏渲染、3D 体积电弧，以及潜行放置后**每秒自动攻击射程内敌人（直接复用手持射程）**的**特斯拉防御电塔**。

**默认启用 `eco` 轻量省电档位**，专为 **2 核 2G 内存 / 仅分配 1G 堆内存（`-Xmx1G`）** 的轻量服务器深度优化。

## ✨ v1.4.0 精简亮点

- **仅保留末地烛载体**：移除避雷针载体分支与红石脉冲逻辑，代码与指令更清爽；旧区块 PDC 数据仍可兼容读取并自动清理非末地烛条目（环境中的原版铜块/避雷针依旧保留导电吸附）。
- **移除「特斯拉新星」（`tesla_nova`）**：精简为 3 种右键模式（`continuous`、`chain_storm`、`overcharge_beam`）+ 左键瞬发鞭击；旧物品若存有 `tesla_nova` 会自动回落到 `continuous`。
- **放置电塔射程复用手持射程**：移除重复的 `pylon.attack-range` 与 `pylon.range-per-level`，手持与放置电塔统一使用 `arc.base-range`（默认 `26` 格）+ `arc.range-per-level`（默认每级 `+6` 格，Lv.1=26 / Lv.3=38 / Lv.5=50 / Lv.10=80）。
- **每秒防御脉冲与完整敌人判定**：每 **20 tick（1.0 秒）** 精确调度攻击，覆盖全部 `Enemy`、正在追击玩家的中立生物（狼、蜜蜂、铁傀儡等），以及 `damage.pvp: true` 时的其他非拥有者玩家；默认开启反向视线校验防隔墙误劈。

## 🚀 2h2g / 1G 堆内存性能优化

- **三级性能预设**：`/tesla quality <eco|balanced|ultra>` 实时切换并持久化保存至 `config.yml`
  | 档位 | 适用配置 | Display 上限 | 粒子预算/tick | 余晖上限 | 视距裁剪 | 电塔攻击间隔 |
  | --- | --- | --- | --- | --- | --- | --- |
  | **`eco`（默认）** | 2h2g / 1G 堆 | `80` | `550` | `16` | `48` 格 | `20` tick（1.0s） |
  | `balanced` | 4h4g / 2G+ | `180` | `1200` | `28` | `64` 格 | `20` tick（1.0s） |
  | `ultra` | 高配 / 单机 | `600` | `4000` | `64` | `96` 格 | `20` tick（1.0s） |
- **动态 MSPT / TPS 自动降级保护**：每 20 tick 自动采样，`>= 38ms` / `< 18.5 TPS` 一级限流，`>= 46ms` / `< 16.5 TPS` 应急保护。
- **零分配 & 低 GC**：静态 `Material` 导电查找表 + Paper `World#getType(x,y,z)`、全局缓存 `BlockData` 与固定主题 `DustOptions`/`DustTransition`、O(1) swap-and-pop 回收、`overcharge_beam` 紧凑 `BoundingBox` 区域查询、全距离裁剪与电塔错峰轮询。

### 推荐 2h2g 启动参数（`-Xmx1G`）

```bash
java -Xms1G -Xmx1G -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=100 \
  -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch \
  -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M \
  -XX:G1ReservePercent=20 -XX:InitiatingHeapOccupancyPercent=15 \
  -jar paper.jar --nogui
```

## 🎮 操作指南

| 操作 | 效果 |
| --- | --- |
| **右键（空气/方块）** | 释放当前模式 / 开关持续电弧（含 6 tick 防抖） |
| **左键（空气/方块/生物）** | 瞬发高压鞭击电弧（自动吸附准星附近目标） |
| **Shift + 左键** | 切换 3 种放电模式 |
| **Shift + 右键空气** | 切换 6 种视觉主题配色 |
| **Shift + 右键方块** | 放置为特斯拉末地烛防御电塔（每秒攻击射程内敌人，破坏原样返还） |

## 🔮 3 种放电模式 & 6 套主题

- **模式**：`continuous`（持续电弧）、`chain_storm`（连锁风暴）、`overcharge_beam`（超导过载三螺旋主束）
- **主题**：`classic_cyan`（经典蓝白，默认）、`tesla_violet`（高压紫电）、`crimson_plasma`（等离子红）、`emerald_ion`（翡翠电磁）、`solar_gold`（鎏金圣雷）、`prismatic`（霓虹极光动态彩虹）

## 📜 指令列表

```text
/tesla give [玩家] [等级1-10] [主题] [模式]          # 获取特斯拉电弧末地烛
/tesla enchant [等级1-10]                            # 为主手末地烛赋予附魔
/tesla mode <模式>                                   # 切换放电模式
/tesla theme <主题>                                  # 切换视觉配色
/tesla quality <eco|balanced|ultra>                  # 一键切换性能档位
/tesla autoaim <on|off|angle <5-60>>                 # 开关自动索敌或调整准星半角
/tesla info                                          # 查看 MSPT、TPS 保护、自动索敌、粒子/Display 监控
/tesla clear                                         # 清理活跃电弧与临时 3D Display 实体
/tesla reload                                        # 热重载 config.yml
```

## 🔧 环境要求与构建

- **Paper**：**26.1 / 26.2 / 26.3 / 26.4+**（`api-version: '26.1'`）
- **Java**：**Java 25+**

```bash
./gradlew clean test build
```

产物位于 `build/libs/TeslaEndRod-1.4.0.jar`。

## 📄 License

MIT License © 2026 lida6666
