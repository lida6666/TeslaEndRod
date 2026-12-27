# ⚡ TeslaEndRod (Paper 26.x)

专为 **Paper 26.x（Java 25）** 打造的特斯拉电弧插件：通过指令获取带有原版级自定义附魔 `teslaendrod:tesla_arc` 的**特斯拉电弧避雷针（默认）**或**末地烛**，支持准星附近锥形自动索敌、第一人称防遮挡防闪屏渲染、3D 体积电弧，以及潜行部署后持续冲天放电的**特斯拉避雷针电塔**。

**默认启用 `eco` 轻量省电档位**，专为 **2 核 2G 内存 / 仅分配 1G 堆内存（`-Xmx1G`）** 的轻量服务器深度优化。

## ✨ v1.2.0 体验升级

- **彻底告别闪屏**：移除施法者手部近距、主题切换、持续电弧开关与新星自身的 `Particle.FLASH`，落点爆闪仅发送给眼睛距离 `>= 5.0` 格的玩家。
- **第一人称视线清爽**：基于真实正交相机基向量将手持尖端偏移至右下角；施法者眼前 `2.8` 格内自动淡化厚重电晕云/火花/尾迹（旁观者仍可见完整特效），并压低持续电弧上拱幅度避免挡住准星。
- **准星附近自动索敌**：按准星 `24°` 半角锥形（总范围 `48°`）+ `3.0` 格近距圆柱自动锁定，优先敌对生物、支持黏性防抖与视线遮挡检测（不穿墙锁怪）；持续放电期间 ActionBar 实时显示 `[锁定: 目标名 ❤ HP/MAX]`，可通过 `/tesla autoaim <on|off|angle>` 随时调节。
- **避雷针插地电弧全面回归**：电塔拥有独立的粒子保留预算且在 `eco` 档位下依旧启用 3D `BlockDisplay` 电弧；环境电弧严格朝向避雷针尖端的开放半球（不会钻进地下泥土），放置瞬间立刻释放 3 道冲天电弧 + 红石脉冲！

## 🚀 2h2g / 1G 堆内存性能优化

- **三级性能预设**：`/tesla quality <eco|balanced|ultra>` 实时切换并持久化保存至 `config.yml`
  | 档位 | 适用配置 | Display 上限 | 粒子预算/tick | 余晖上限 | 视距裁剪 | 电塔放电间隔 |
  | --- | --- | --- | --- | --- | --- | --- |
  | **`eco`（默认）** | 2h2g / 1G 堆 | `80` | `550` | `16` | `48` 格 | `6` tick |
  | `balanced` | 4h4g / 2G+ | `180` | `1200` | `28` | `64` 格 | `5` tick |
  | `ultra` | 高配 / 单机 | `600` | `4000` | `64` | `96` 格 | `3` tick |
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
| **Shift + 右键方块** | 放置为特斯拉避雷针/线圈电塔（破坏原样返还载体） |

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

产物位于 `build/libs/TeslaEndRod-1.2.0.jar`。

## 📄 License

MIT License © 2026 lida6666
