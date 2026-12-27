# ⚡ TeslaEndRod (Paper 26.x)

专为 **Paper 26.x（Java 25）** 打造的特斯拉电弧插件：通过指令获取带有原版级自定义附魔 `teslaendrod:tesla_arc` 的**特斯拉电弧避雷针（默认）**或**末地烛**，支持准星附近锥形自动索敌、第一人称防遮挡防闪屏渲染、3D 体积电弧，以及潜行放置后**每秒自动攻击范围内敌人**的**特斯拉防御避雷针 / 电塔**。

**默认启用 `eco` 轻量省电档位**，专为 **2 核 2G 内存 / 仅分配 1G 堆内存（`-Xmx1G`）** 的轻量服务器深度优化。

## ✨ v1.3.0 更新亮点

- **插地改为每秒自动防御攻击**：放置后的避雷针 / 末地烛通过时间戳精确每 **20 tick（1.0 秒）** 扫描一次球形范围（默认基础 `14` 格，每级附魔 `+1` 格），同时电击范围内所有敌人（单次上限 `16` 个，`0` 为不限），放置后下一 tick 即可响应附近敌人。
- **完整敌人判定与离线 PvP 安全**：覆盖全部 `Enemy`（含史莱姆、岩浆怪、幻翼、恶魂、潜影贝、疣猪兽、末影龙、监守者、旋风人、嘎枝等）、正在追击玩家的中立生物（狼、蜜蜂、铁傀儡等），以及 `damage.pvp: true` 时的其他非拥有者玩家；修正拥有者离线时不会误伤玩家。
- **反向视线校验防隔墙误劈**：默认开启 `require-line-of-sight: true`，从目标向避雷针尖端外侧做反向射线检测，防止隔着地面误劈地下洞穴生物，也不会误撞避雷针自身方块。
- **清爽无乱射 + 2h2g 性能保护**：默认关闭闲置朝天乱射与双塔电弧桥（可在 `config.yml` 手动开启），待机仅保留轻微尖端静电；每次 1 秒脉冲前 `6` 条启用 3D `BlockDisplay`，全程禁用 `Particle.FLASH` 与群攻爆音。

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
| **右键（空气/方块）** | 释放当前放电模式 / 开关持续电弧（含 6 tick 防抖） |
| **左键（空气/方块/生物）** | 瞬发高压鞭击电弧（自动吸附准星附近目标） |
| **Shift + 左键** | 切换 4 种放电模式 |
| **Shift + 右键空气** | 切换 6 种视觉主题配色 |
| **Shift + 右键方块** | 放置为特斯拉防御避雷针/电塔（每秒自动攻击范围内敌人，破坏原样返还） |

## 🔮 4 种放电模式 & 6 套主题

- **模式**：`continuous`（持续电弧）、`chain_storm`（连锁风暴）、`tesla_nova`（特斯拉新星）、`overcharge_beam`（超导过载三螺旋主束）
- **主题**：`classic_cyan`（经典蓝白，默认）、`tesla_violet`（高压紫电）、`crimson_plasma`（等离子红）、`emerald_ion`（翡翠电磁）、`solar_gold`（鎏金圣雷）、`prismatic`（霓虹极光动态彩虹）

## 📜 指令列表

```text
/tesla give [玩家] [等级1-10] [主题] [模式] [载体]   # 获取特斯拉避雷针（默认）或末地烛
/tesla enchant [等级1-10]                            # 为主手避雷针（任意变体）或末地烛赋予附魔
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

产物位于 `build/libs/TeslaEndRod-1.3.0.jar`。

## 📄 License

MIT License © 2026 lida6666
