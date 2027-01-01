# Rebar Illumination

![Rebar Illumination](readme-header-en.png)

[![License](https://img.shields.io/badge/License-MIT-blue.svg)](https://opensource.org/licenses/MIT)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.3-green.svg)](https://www.minecraft.net/)
[![Rebar](https://img.shields.io/badge/Rebar-0.49.0--26.3-orange.svg)](https://github.com/pylonmc/rebar)

[中文版](README.md)

---

## 📖 English

Rebar Illumination is an addon for the Rebar framework that provides a rich colored lighting system for Minecraft.

### ✨ Features

- **5 Lamp Types**: Block Lamps, Pillar Lamps, Bar Lamps, Sphere Lamps, Patch Lamps
- **18 Appearances**: 16 dye colors + Rainbow Lamp + Colorless Lamp
- **Swappable Cores**: 23 core blocks + an empty shell state; newly crafted lamps have no core and can be cored, recored, or uncored at any time
- **Interactive Control**: Sneak + Right Click to toggle lamp state; Wind Charges hitting a lamp also toggle it
- **Faulty Mode**: Triggered by right-clicking with Flint (the core shows a Block of Redstone); fixed with same-colored Illumar or empty-hand right-click by chance
- **Rainbow Lamp**: Cycles through colors in spectral order
- **Guide Recipe Pages**: Browse lamps by shape in the Rebar Guide and open a text-based recipe page tailored to each shape
- **Optional Resource Pack Icons**: A generator script in the repo builds 3D item icons for lamps and Illumar (purely optional)
- **Note**: Lamps are **decorative lighting** and do not emit real light; the vanilla light engine only has light levels and does not support colored light. Players can install a client-side shader pack (e.g. ComplementaryShader) or mod (e.g. [LambDynamicLights](https://modrinth.com/mod/lambdynamiclights)) to make lamps *visually* glow, but this does not affect ambient light levels.

### 📦 Installation

1. Ensure [Rebar](https://github.com/pylonmc/rebar) is installed on your server
2. Place `RebarIllumination.jar` in your server's `plugins` directory
3. Restart your server

### 🧪 Available Cores

| Group | Core Blocks |
|---|---|
| Standard light sources | Sea Lantern, Glowstone, Jack o'Lantern, Ochre Froglight, Pearlescent Froglight, Verdant Froglight, Shroomlight, Redstone Lamp, Copper Bulb (all oxidation and waxed variants supported) |
| Other supported | Block of Redstone, Block of Lapis Lazuli, Block of Emerald, Crying Obsidian, Magma Block, Block of Amethyst, Sculk |

Different cores have different unlit-state appearances, customizable via the `core-unlit-block-data` config option; the built-in mapping is used only when the whole section is absent. Faulty lamps always show a Block of Redstone. A lamp without a core is only an empty shell.

### 🎮 Usage

- **Craft Illumar**: 8 Glowstone Dust surrounding any Dye (shaped recipe) yields 8 Illumar of that color; combining Red, Orange, Yellow, Green, Cyan, Blue and Purple Illumar (shapeless) yields Rainbow Illumar
- **Craft Lamps**: Follow the shape pattern using Illumar + any metal nugget (Iron / Gold / Copper Nugget); the Illumar color sets the lamp color, or use Glowstone Dust instead to get a Colorless Lamp
  - The result is an **empty lamp shell** with no core; install a core yourself
- **Install / Swap Cores**
  - Right-click a placed lamp while holding any core block
  - Or craft a lamp with any core block (shapeless)
  - The old core is returned as a block item; an empty shell has nothing to return
- **Remove Core**: Place a cored lamp alone in a crafting grid to get the same-colored empty shell and get the core block back
- **Recolor Lamps**: Craft any lamp (including Rainbow) with another color's Illumar (shapeless) to change its color while **keeping its core**; same color does nothing
- **Wash to Colorless**: Craft a colored lamp with a Water Bucket (shapeless) to strip its color while keeping its core; the empty bucket is returned
- **Toggle Lamp State**: Sneak + Right-click on a placed lamp, or hit it with a Wind Charge (player or Breeze)
- **Trigger Faulty Mode**: Right-click a placed lamp with Flint
- **Fix Faulty Mode**: Right-click a faulty lamp with same-colored Illumar, or right-click empty-handed for a chance to fix it
- **Recipe Pages**: In the Rebar Guide's "Illumination" category, browse lamps by shape; left-click a lamp to open the text recipe page for that shape (crafting patterns, core install/swap, recolor, wash, core removal)

### 📝 Configuration

Plugin configuration files are located in `plugins/Rebar/settings/rebarillumination/`. Available options (defaults as shipped in `decoration_lamp.yml`):

| Option | Default | Description |
|---|---|---|
| `lamp-fault-tick-interval` | `1` | Shared tick interval for lamp blocks (rainbow lamps use the smaller of this and the color change interval), min 1 |
| `right-click-fix-chance` | `0.05` | Chance an empty-hand right-click instantly fixes a faulty lamp (0–1) |
| `rainbow-color-change-interval` | `10` | Rainbow lamp color change interval (ticks) |
| `wind-charge-toggle` | `true` | Whether Wind Charges toggle lamps in range |
| `wind-charge-toggle-radius` | `2.4` | Sphere radius (blocks, centered on the burst) in which lamps are toggled; default matches the vanilla player Wind Charge burst. Breeze wind charges are scaled by 2.5×; valid range 1–16 |
| `core-unlit-block-data` | See `decoration_lamp.yml` | Core unlit-state mapping: key is a Minecraft item / block ID (e.g. `minecraft:sea_lantern`, enum names also accepted), value is a BlockData string (supports states such as `lit=false`). If the whole section is absent the built-in mapping is used; if present, only listed entries apply and a removed core shows no core when unlit |
| `debug` | `false` | Debug mode: when enabled, logs `[DEBUG]`-prefixed messages (faults, core swaps, toggles, etc.) for troubleshooting only |

Configuration is read at startup; restart or reload the server after changes.

### 🎨 Optional Resource Pack

`assets/generate_item_resource_pack.py` generates an item icon resource pack (requires Pillow):

```bash
python assets/generate_item_resource_pack.py
# Output: assets/build/RebarIlluminationIcons.zip
```

The pack distinguishes cored / empty shells and the rainbow state, overrides Illumar icons, and makes guide navigation icons show the matching lamp shape. Rainbow lamp icons and Rainbow Illumar are animated textures (the icon cycles through the same 16 stained-glass colors as the placed lamp; Rainbow Illumar flows through a shifting hue gradient). Without the pack, icons fall back to vanilla items and all functionality still works.

### 🔄 Legacy Compatibility

Legacy per-color lamp items and blocks remain registered; old items are migrated to the new format when players join, open containers, or pick them up, and old blocks transition smoothly on read and drop. No manual action required.

### 📜 License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details
