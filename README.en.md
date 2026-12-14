# Rebar Illumination

![Rebar Illumination](readme-header-en.png)

[![License](https://img.shields.io/badge/License-MIT-blue.svg)](https://opensource.org/licenses/MIT)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.3-green.svg)](https://www.minecraft.net/)
[![Rebar](https://img.shields.io/badge/Rebar-0.47.0--26.3-orange.svg)](https://github.com/pylonmc/rebar)

[中文版](README.md)

---

## 📖 English

Rebar Illumination is an addon for the Rebar framework that provides a rich colored lighting system for Minecraft.

### ✨ Features

- **5 Lamp Types**: Block Lamps, Pillar Lamps, Sphere Lamps, Wall Lamps, Bar Lamps
- **16 Colors**: Supports all 16 Minecraft dye colors
- **Interactive Control**: Sneak + Right Click to toggle lamp state
- **Faulty Mode**: Lamps can enter a random blinking state
- **Note**: Lamps are **decorative lighting** and do not emit real light; the vanilla light engine only has light levels and does not support colored light. A client-side shader pack can make lamps *visually* glow, but this does not affect ambient light levels. [LambDynamicLights](https://modrinth.com/mod/lambdynamiclights) (LDL) is likewise a **client-side mod**: it only lights up held/dropped luminous items and burning entities, so placed lamps usually will **not** glow from it. To actually light up the surroundings, a protocol-based server-side dynamic light solution is required.

### 📦 Installation

1. Ensure [Rebar](https://github.com/pylonmc/rebar) is installed on your server
2. Place `RebarIllumination.jar` in your server's `plugins` directory
3. Restart your server

### 🎮 Usage

- **Place**: Synthesize a lamp by first crafting the required Illum Lamp
- **Recolor Lamps**: Craft any lamp (including rainbow) with an Illumar of another color (shapeless) to change its color
- **Wash to Colorless**: Craft a colored lamp with a Water Bucket (shapeless) to strip its color; the empty bucket is returned
- **Toggle Lamp State**: Sneak + Right-click on a placed lamp
- **Fix Faulty Mode**: Right-click a faulty lamp with same-colored Illumar

### 📝 Configuration

Plugin configuration files are located in `plugins/Rebar/settings/rebarillumination/`.

### 📜 License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details
