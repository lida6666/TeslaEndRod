# ⚡ TeslaEndRod (Paper 26.x)

专为 **Paper 26.x（Java 25）** 打造的极致视觉特效插件：通过指令获取带有原版级自定义附魔 `teslaendrod:tesla_arc` 与完整属性系统的**特斯拉电弧避雷针（默认）**或**末地烛**，释放不妥协性能的多层 3D 体积特斯拉电弧，也可潜行部署为会彼此拉起“雅各布天梯”共振电弧桥、放电时触发原版避雷针白光与红石脉冲的**特斯拉电塔**。

## ✨ 核心特性

- **原版级自定义附魔 & 双载体支持**：在 Paper `PluginBootstrap` 阶段通过 `RegistryEvents.ENCHANTMENT` 正式注册 `teslaendrod:tesla_arc`（附魔台最高 V，指令最高 Lv.10 / 10,000 kV），**默认载体为避雷针**，同时完整支持 **Paper 26.x 全部 8 种铜质氧化/涂蜡避雷针变体** 与 **末地烛（`end_rod`）**。
- **7 层不妥协视觉特效管线**：
  1. **3D 体积 `BlockDisplay` 光柱**：炽白高亮度核心（`WHITE_CONCRETE` + `glowColorOverride`）+ 半透明染色玻璃外鞘（`STAINED_GLASS`），支持 60FPS 缩细插值淡出。
  2. **致密炽白核心粒子**：沿主干与两级利希滕贝格分叉以 `0.09` 格超密步长采样 `Particle.DUST`。
  3. **电离冷却过渡电晕**：`Particle.DUST_COLOR_TRANSITION` 呈现中层电弧色向外层深色电晕的柔和过渡。
  4. **拐点与落点溅射火花**：`Particle.ELECTRIC_SPARK` 沿闪电拐点及起止端点爆裂飞溅。
  5. **游离等离子微光**：`Particle.END_ROD` 与落点 `SOUL_FIRE_FLAME` / `ENCHANTED_HIT` 冲击波环。
  6. **Paper 26.x 原生流光拖尾**：`Particle.TRAIL` 在 20TPS 服务端 tick 之间提供丝滑客户端插值流光。
  7. **主题染色高压爆闪**：`Particle.FLASH`（传入主题 RGB `Color`），配合 `SONIC_BOOM` 音爆环。
- **物理细节**：
  - **两级利希滕贝格分叉**（主干 → 1 级侧支 → 2 级毛细末梢）
  - **雅各布天梯热浮力上拱**与跨 tick 平滑扭动余晖
  - **真实导电方块吸附**：自动优先吸附附近的避雷针、末地烛、铜系、铁块、铁链、金块、水源等
  - **圣艾尔摩之火**：受击生物体表持续窜动细小电弧，落点保留电离余烬
  - **原版避雷针通电白光 & 红石脉冲**：放置为电塔的避雷针在激活或索敌放电时自动触发 4 tick 的 `powered=true` 白光闪烁与真实红石信号输出（可在 `config.yml` 中开关）
  - **分层音效合成**：组合雷电、守卫者激光、信标低鸣、紫水晶与三叉戟音色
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
| `continuous` | 持续电弧 | 可开关的 20TPS 持续等离子束 + 双伴随细丝 + 自动连锁导电（ActionBar 常驻显示） |
| `chain_storm` | 连锁风暴 | 三股编织主束齐射，随后逐 tick 向大范围目标级联扩散形成闪电蛛网 |
| `tesla_nova` | 特斯拉新星 | 0.4s 双层旋转 3D 电磁环 + `ENCHANT` / `PORTAL` 向心内爆蓄力后，引爆 360° 球形特斯拉电牢 |
| `overcharge_beam` | 超导过载 | 三螺旋超导主束 + 20~45 条径向撕裂分叉 + 垂直激波环 + 终点等离子喷泉 |

## 🎨 6 套视觉主题

- `classic_cyan`：**经典蓝白**（默认）
- `tesla_violet`：**高压紫电**
- `crimson_plasma`：**等离子红**
- `emerald_ion`：**翡翠电磁**
- `solar_gold`：**鎏金圣雷**
- `prismatic`：**霓虹极光**（动态 HSV 彩虹渐变）

## 🗼 特斯拉避雷针 / 线圈电塔

潜行右键方块即可将特斯拉避雷针或末地烛部署为电塔（数据持久化保存在区块 PDC 中，重启不丢失）：
- 支持全部 8 种铜质氧化/涂蜡避雷针及末地烛，任意朝向（地面/墙面/天花板）均可从物理尖端发射电弧
- 避雷针载体激活或攻击怪物时触发 4 tick 通电白光与红石脉冲（`pylon.redstone-pulse-on-zap`）
- 两座电塔距离在 `bridge-range`（默认 18 格）内时，自动拉起**雅各布天梯共振等离子电弧桥**
- 周期性向附近避雷针/金属方块释放环境电晕放电
- 自动索敌并发射高压雷击攻击周围敌对怪物

## 📜 指令列表

根指令 `/tesla`（别名：`/teslarod`、`/ter`）：

```text
/tesla give [玩家] [等级1-10] [主题] [模式] [载体]   # 获取特斯拉避雷针（默认）或末地烛
/tesla enchant [等级1-10]                            # 为主手避雷针（任意变体）或末地烛赋予特斯拉附魔
/tesla mode <模式>                                   # 切换手持武器的放电模式
/tesla theme <主题>                                  # 切换手持武器的视觉主题
/tesla info                                          # 查看插件状态与手持武器属性
/tesla clear                                         # 清空所有活跃电弧与临时 3D Display 实体
/tesla reload                                        # 热重载 config.yml
```

可选 `[载体]` 参数（支持 Tab 补全）：
`lightning_rod`（默认）、`exposed_lightning_rod`、`weathered_lightning_rod`、`oxidized_lightning_rod`、`waxed_lightning_rod`、`waxed_exposed_lightning_rod`、`waxed_weathered_lightning_rod`、`waxed_oxidized_lightning_rod`、`end_rod`。

## 🔧 环境要求与安装

- **服务端**：Paper **26.1 / 26.2 / 26.3 / 26.4+**（基于 `api-version: '26.1'`）
- **Java 版本**：**Java 25+**
- 安装步骤：下载或构建 `TeslaEndRod-1.0.0.jar`，放入服务器 `plugins/` 目录并重启服务器即可。

## 🛠️ 从源码构建

```bash
./gradlew clean test build
```

构建产物位于 `build/libs/TeslaEndRod-1.0.0.jar`。

验证跨版本编译兼容性：

```bash
./gradlew compileJava -PpaperApiVersion=26.3.build.278-stable --rerun-tasks
./gradlew compileJava -PpaperApiVersion=26.4.1.build.91-beta --rerun-tasks
```

## 权限节点

- `teslaendrod.use`（默认 `true`）：使用避雷针/末地烛、切换模式与主题
- `teslaendrod.place`（默认 `true`）：潜行部署特斯拉避雷针/线圈电塔
- `teslaendrod.admin`（默认 `op`）：执行 `give`、`enchant`、`clear`、`reload`

## 📄 License

MIT License © 2026 lida6666
