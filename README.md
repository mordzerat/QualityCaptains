# Quality Captains

**Unofficial fork** maintained by [mordzerat](https://github.com/mordzerat/QualityCaptains). Original mod by [Dal](https://github.com/Dal-041/QualityCaptains).

Choose skills to suit your fleet and play style. Adjust individual effects, change skill prerequisites and earn optional perks through story milestones.

[Download 1.7.2](https://github.com/mordzerat/QualityCaptains/releases/tag/v1.7.2) · [SHA-256](https://github.com/mordzerat/QualityCaptains/releases/download/v1.7.2/SHA256SUMS.txt) · Starsector 0.98.5a-RC10

## Installation

1. Close Starsector. Move any previous copy of Quality Captains outside `mods`. Keep a copy of custom settings.
2. Extract [Quality.Captains.zip](https://github.com/mordzerat/QualityCaptains/releases/download/v1.7.2/Quality.Captains.zip) into `mods`. Check that `mod_info.json` and `jars/Captains.jar` are in the same mod folder.
3. Enable **Quality Captains** in the launcher. For background calculations, optionally enable [xCORE 2.2.6](https://github.com/mordzerat/xCORE/releases/tag/v2.2.6) (requires Java 28).

## Features

### Player progression

The player can reach **level 30** using Starsector's XP curve. Officer and mercenary level caps, skill points per level and story points per level stay unchanged. To use a different cap, close the game and edit `playerMaxLevel` in the mod's `data/config/settings.json`. The stock cap is 15.

### Skills and milestones

Configure skill effects and milestone perks in LunaLib or edit the defaults in `data/config/LunaSettings.csv` while the game is closed. The speed, maneuvering and missile multipliers have separate controls.

To change skill prerequisites, copy the selected optional folder's `data` directory over the mod's `data` directory. The stock and less restrictive presets in Dal's 1.7.0 source contain identical files. The untiered preset changes point requirements.

### Combat and campaign performance

With xCORE enabled, workers prepare Electronic Warfare penalties and Coordinated Maneuvers bonuses for common whole percentages. Fractional and custom values keep their exact formulas. Unbound gate surveys calculate distances in the background and check current visibility and Intel entries on the campaign thread.

Quality Captains uses local calculations if xCORE is missing, disabled, busy or late. Ship stats, skill changes and Intel updates stay on the game thread.

## Verification

Run `python tools/verify.py` in the checkout with Python 3.9 or later. To check a release, download the ZIP and `SHA256SUMS.txt` into the same folder and pass the ZIP path as the final argument.

## Development

Build with Mikohime's JDK 28 targeting Java 17. Set `STARSECTOR_HOME` to the game directory. The build reads Mikohime's classpath and uses installed LazyLib, LunaLib, Nexerelin and xCORE JARs for compilation. These libraries stay outside the released JAR.

```powershell
python tools/build.py "$env:STARSECTOR_HOME"
python tools/verify.py
python tools/package.py
```

The build runs startup, leveling, combat and campaign tests with and without xCORE. It compiles Starsector's `LevelupPluginImpl.java` for tests only. The package command writes the full ZIP and checksum to `build/`. See the [changelog](changelog.md) for changes.

Work on `main` in [this fork](https://github.com/mordzerat/QualityCaptains). Keep [upstream](https://github.com/Dal-041/QualityCaptains) read-only. Never submit pull requests upstream.

### Credits

Dal designed and coded the original mod. Starsector's artists, Selkie and Dal created the icons. Thanks to Tartiflette and Wisp for MagicLib and Lukas04 for LunaLib. See [LICENSE](LICENSE) for the GNU AGPL v3.
