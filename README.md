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

- **5 种灯类型**：方块灯、柱状灯、球形灯、壁灯、条状灯
- **16 种颜色**：支持 Minecraft 全部 16 种染料颜色
- **交互式控制**：潜行 + 右键点击切换灯的开关状态
- **故障模式**：模拟故障的灯的随机闪烁效果
- **注意**：灯具为**装饰性照明**，本身不产生真实光照；原版光照引擎只有亮度等级、不支持彩色光。玩家可安装客户端光影让灯具**看起来**发光，但这不影响环境亮度。[LambDynamicLights](https://modrinth.com/mod/lambdynamiclights)（LDL）同样是**客户端模组**，只照亮手持/掉落的发光物品与着火实体等，已放置的灯具通常**不会**因其发光。若要让灯具真正照亮周围，需要基于协议的服务端动态光源方案。

### 📦 安装

1. 确保服务器已安装 [Rebar](https://github.com/pylonmc/rebar)
2. 将 `RebarIllumination.jar` 放入服务器的 `plugins` 目录
3. 重启服务器

### 🎮 使用方法

- **合成灯**：先合成指定颜色的荧光石，再根据配方合成不同种类的灯
- **灯具改色**：将任意颜色的灯（含彩虹灯）与另一种颜色的荧光石粉无序合成，可染成新颜色
- **洗成无色**：将有色灯与水桶无序合成，褪为无色灯（空桶会返还）
- **切换开关状态**：潜行 + 右键点击已放置的灯
- **开启故障模式**：手持燧石右键点击已放置的灯
- **解除故障模式**：手持对应颜色的荧光粉右键点击故障的灯

### 📝 配置

插件配置文件位于 `plugins/Rebar/settings/rebarillumination/` 目录下。

### 📜 许可证

本项目采用 MIT 许可证，详见 [LICENSE](LICENSE) 文件
