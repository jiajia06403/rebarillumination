# Rebar Illumination

![Rebar Illumination](readme-header.png)

[![License](https://img.shields.io/badge/License-MIT-blue.svg)](https://opensource.org/licenses/MIT)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.3-green.svg)](https://www.minecraft.net/)
[![Rebar](https://img.shields.io/badge/Rebar-0.47.0--26.3-orange.svg)](https://github.com/pylonmc/rebar)

[English Version](README.en.md)

---

## 📖 中文

Rebar Illumination 是 Rebar 框架的一个附属组件，为 Minecraft 提供丰富的彩色照明系统。

### ✨ 功能特性

- **5 种灯型**：方块灯、柱状灯、条状灯、球形灯、贴片灯
- **18 种外观**：16 种染料色 + 彩虹灯 + 无色灯
- **可更换灯芯**：23 种灯芯方块 + 无芯外壳状态；新合成的灯默认只有外壳，可随时装芯 / 换芯 / 取芯
- **交互式控制**：潜行 + 右键点击切换开关；被风弹命中也可切换
- **故障模式**：模拟故障的随机闪烁效果，可手动触发或按概率自然发生
- **彩虹灯**：外观按光谱顺序循环变色
- **指南配方页**：在 Rebar 指南中浏览各形状灯具，并查看按形状定制的文字配方说明页
- **可选的资源包图标**：仓库提供程序化生成脚本，为灯具与荧石粉生成 3D 物品图标（不装也不影响游玩）
- **注意**：灯具为**装饰性照明**，本身不产生真实光照；原版光照引擎只有亮度等级、不支持彩色光。玩家可安装客户端光影（如 ComplementaryShader）或模组（如 [LambDynamicLights](https://modrinth.com/mod/lambdynamiclights)）让灯具**看起来**发光，但这不影响环境亮度。

### 📦 安装

1. 确保服务器已安装 [Rebar](https://github.com/pylonmc/rebar)
2. 将 `RebarIllumination.jar` 放入服务器的 `plugins` 目录
3. 重启服务器

### 🧪 可用灯芯

| 分组 | 灯芯方块 |
|---|---|
| 常规光源 | 海晶灯、萤石、南瓜灯、赭黄蛙鸣灯、珠光蛙鸣灯、青翠蛙鸣灯、菌光体、红石灯、铜灯（不同锈蚀程度与打蜡变体都支持） |
| 其它支持 | 红石块、青金石块、绿宝石块、哭泣的黑曜石、岩浆块、紫水晶块、幽匿块 |

不同灯芯熄灭态的样式可通过配置 `core-unlit-block-data` 自定义；整个配置节不存在时回退到内置映射。故障态统一显示红石块。灯具在未装灯芯时只有外壳。

### 🎮 使用方法

- **合成荧石粉**：8 个荧石粉围住任意染料（有序合成）得到该颜色的 8 个荧石粉；红橙黄绿青蓝紫 7 色荧石粉无序合成可得彩虹荧石粉
- **合成灯具**：按形状图案用荧石粉 + 任意金属粒（铁粒 / 金粒 / 铜粒）合成；荧石粉的颜色决定灯色，把荧石粉换成萤石粉即得无色灯
  - 成品为**无芯灯具外壳**，不会自带灯芯，需要自行装芯
- **装芯 / 换芯**
  - 手持任意灯芯方块右键点击已放置的灯
  - 或把灯与任意灯芯方块无序合成
  - 换下的旧灯芯会按方块物品返还；无芯外壳换芯无返还
- **取回灯芯**：把一盏装有灯芯的灯单独放进合成格，得到同色的无芯外壳并返还灯芯方块
- **灯具改色**：任意颜色的灯（含彩虹灯）与另一种颜色的荧石粉无序合成，染成新颜色并**保留原灯芯**；同色不生效
- **洗成无色**：有色灯与水桶无序合成，褪为无色灯并保留原灯芯（空桶返还）
- **切换开关状态**：潜行 + 右键点击已放置的灯，或用风弹（玩家风弹 / 旋风人风弹）命中灯具
- **开启故障模式**：手持燧石右键点击已放置的灯
- **解除故障模式**：手持对应颜色的荧石粉右键点击故障的灯；或空手右键按概率修复
- **查看配方**：在 Rebar 指南的「照明系统」分类下按形状浏览灯具，左键灯具可打开该形状的文字配方说明页（形状合成、装芯/换芯、改色、洗白、取芯）

### 📝 配置

插件配置文件位于 `plugins/Rebar/settings/rebarillumination/` 目录下，当前提供以下配置项（默认值见 `decoration_lamp.yml`）：

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `lamp-fault-tick-interval` | `1` | 故障检测的 tick 间隔（同时作为灯方块统一 tick 间隔），最小 1 |
| `fault-chance` | `0.05` | 每次故障检测自然触发故障的概率（0–1） |
| `min-fault-duration` | `2` | 故障最短持续时间（检测次数） |
| `max-fault-duration` | `10` | 故障最长持续时间（检测次数） |
| `right-click-fix-chance` | `0.05` | 故障状态下空手右键一次性修好的概率（0–1） |
| `rainbow-color-change-interval` | `10` | 彩虹灯换色间隔（tick） |
| `wind-charge-toggle` | `true` | 风弹命中灯具时是否切换开关 |
| `core-unlit-block-data` | 见 `decoration_lamp.yml` | 灯芯熄灭态映射：键为 Minecraft 物品 / 方块 ID（如 `minecraft:sea_lantern`，兼容枚举名），值为 BlockData 字符串（支持 `lit=false` 等方块状态）。整个节不存在时使用内置映射；节存在时严格按条目生效，删除某条目后该灯芯熄灭时不显示 |
| `debug` | `false` | 调试模式：开启后在日志输出 `[DEBUG]` 前缀的临时故障 / 换芯 / 开关切换等调试信息（仅排查问题用） |

配置在启动时读取，修改后需重启或重载服务器生效。

### 🎨 可选资源包

`assets/generate_item_resource_pack.py` 可生成物品图标资源包（需要 Pillow）：

```bash
python assets/generate_item_resource_pack.py
# 产物：assets/build/RebarIlluminationIcons.zip
```

资源包会区分灯具的有芯 / 空壳与彩虹状态，并覆盖荧石粉图标；指南导航图标也会显示为对应形状的灯具。不安装资源包时各图标回退到原版物品，不影响功能。

### 🔄 旧版本兼容

旧版本按「颜色 + 形状」注册的灯具物品与方块仍保留注册；旧物品在玩家加入、打开容器、拾取时自动迁移为新格式，旧方块在读取与破坏掉落时平滑过渡，无需手动处理。

### 📜 许可证

本项目采用 MIT 许可证，详见 [LICENSE](LICENSE) 文件
