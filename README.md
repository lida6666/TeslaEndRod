# ⚡ TeslaEndRod (Paper 26.x)

专为 **Paper 26.x（Java 25）** 打造的特斯拉电弧末地烛插件：通过指令获取带有原版级自定义附魔 `teslaendrod:tesla_arc` 的**特斯拉电弧末地烛**，支持准星附近锥形自动索敌、第一人称防遮挡防闪屏渲染、3D 体积电弧、可按百分比调节带宽的**粒子特效率**，以及潜行放置后**每秒自动攻击射程内敌人（直接复用手持射程）**的**特斯拉防御电塔**。

**默认启用 `eco` 轻量省电档位 + `50%` 粒子特效率**，专为 **2 核 2G 内存 / 1G 堆内存（`-Xmx1G`）/ 小带宽**服务器深度优化。

## ✨ v1.5.0 更新亮点

- **新增粒子特效率（百分比，省带宽利器）**：在 `config.yml` 中新增 `performance.particle-rate-percent`（范围 `0 ~ 200`，默认 `50`，支持写成 `50` 或 `50%`），协同缩放采样步长、外晕抽稀、毛细分枝、尾迹流光、余晖帧数、冲击波环、装饰频率与每 tick 预算，在**保持电弧全长不断裂**的前提下成比例减少发包带宽：
  - `0`：关闭全部粒子发包（仅保留 3D `BlockDisplay` 光束与伤害，带宽极低）
  - `30 ~ 50`：小带宽 2h2g 推荐
  - `100`：标准全量
  - `150 ~ 200`：加浓视觉特效
- **实时指令调节**：新增 `/tesla particle <0-200>`，无需重启即可保存并生效；`/tesla info` 同步显示当前粒子特效率百分比。

## 🚀 2h2g / 1G 堆内存 / 小带宽性能优化

- **三级性能预设**：`/tesla quality <eco|balanced|ultra>` 实时切换并持久化保存至 `config.yml`
  | 档位 | 适用配置 | Display 上限 | 粒子预算/tick（100% 基准） | 余晖上限 | 视距裁剪 | 电塔攻击间隔 |
  | --- | --- | --- | --- | --- | --- | --- |
  | **`eco`（默认）** | 2h2g / 1G 堆 | `80` | `550`（默认 50% → `275`） | `16` | `48` 格 | `20` tick（1.0s） |
  | `balanced` | 4h4g / 2G+ | `180` | `1200` | `28` | `64` 格 | `20` tick（1.0s） |
  | `ultra` | 高配 / 单机 | `600` | `4000` | `64` | `96` 格 | `20` tick（1.0s） |
- **动态 MSPT / TPS 自动降级保护**：每 20 tick 自动采样，`>= 38ms` / `< 18.5 TPS` 一级限流，`>= 46ms` / `< 16.5 TPS` 应急保护（先过 TPS 保护再乘粒子特效率百分比）。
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
| **Shift + 右键方块** | 放置为特斯拉末地烛防御电塔（每秒攻击射程内敌人，复用手持射程，破坏原样返还） |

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
/tesla particle <0-200>                              # 按百分比调整粒子特效率（省带宽）
/tesla autoaim <on|off|angle <5-60>>                 # 开关自动索敌或调整准星半角
/tesla info                                          # 查看 MSPT、TPS 保护、粒子特效率与 Display 监控
/tesla clear                                         # 清理活跃电弧与临时 3D Display 实体
/tesla reload                                        # 热重载 config.yml
```

## 🔧 环境要求与构建

- **Paper**：**26.1 / 26.2 / 26.3 / 26.4+**（`api-version: '26.1'`）
- **Java**：**Java 25+**

```bash
./gradlew clean test build
```

产物位于 `build/libs/TeslaEndRod-1.5.0.jar`。

## 📄 License

MIT License © 2026 lida6666
