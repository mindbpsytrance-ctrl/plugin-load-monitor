# DSP Popup: Per-Plugin Load

A mod for Bitwig Studio on Linux that adds a per-plugin CPU list to the DSP performance popup (click the DSP meter), in the style of the Performance Monitor of Studio One. Bitwig shows one global load figure; this shows which plugin causes it.

*Français plus bas.*

## Features

- **One line per plugin**, under the Deadline / Load / Period jitter row of the popup, sorted by load. The first line, **Bitwig**, is the audio engine itself: Bitwig's native devices, the mixer and the Grid.
- Three figures per line: **DSP**, the CPU time of the plugin's real-time audio threads in % of one CPU core (smoothed, with a bar whose colour goes from green to orange to red); **pic 10 s**, the highest DSP value of the last 10 seconds, also marked on the bar; **total**, every thread of the plugin, GUI and workers included. A plugin whose window is open can be high in *total* and low in *DSP*.
- 12 lines are shown; beyond that the last line sums the rest ("+ N autres plugins").
- **Windows plugins through yabridge** are counted with their bridge: the `yabridge-host` process is added to the plugin it hosts.
- It measures only while the popup is open: one low-priority thread reads `/proc` twice a second and stops 3 seconds after the popup closes.
- The labels in the popup are in French: **Charge par plugin** (load per plugin), **DSP temps réel, % d'un cœur** (real-time DSP, % of one core), **pic 10 s** (10 s peak), **mesure en cours…** (measuring…), **aucun plugin (VST/CLAP) dans ce projet** (no plugin in this project).

How it measures: Bitwig runs each plugin in its own `BitwigPluginHost` process (plugin hosting "Individually" or "By plugin"), and yabridge adds a `yabridge-host` process per Windows plugin. The mod reads the CPU time of their threads (`schedstat` in `/proc`) and tells the real-time ones apart. With plugin hosting "Together" or "Within Bitwig", plugins share a process and cannot be told apart.

## Requirements

- Bitwig Studio **6.1.7** on **Linux** only (the mod reads `/proc`). It was built and tested on Linux with 6.1.7 only.
- **Patchbay Mod Loader**, from [its releases](https://github.com/shaboogen-dev/Patchbay/releases). The mod needs no framework mod.
- Plugin hosting set to "Individually" or "By plugin" in Bitwig, to see plugins one by one.

## Install

1. Install Patchbay as its `INSTALL.md` says, and close Bitwig.
2. Add the mod to Patchbay, in one of two ways:
   - Make a ZIP of the `Bitwig-6.1.7/plugin-load-monitor` folder (the folder itself at the top of the ZIP), open **Mods** in the Patchbay window and click **Add Mod…** (or drag the ZIP onto the window).
   - Or copy the `Bitwig-6.1.7/plugin-load-monitor` folder into the `mods` folder of your Patchbay install (the one next to `bml-ui.sh`), then restart Patchbay.
3. In **Mods**, tick **DSP Popup: Per-Plugin Load**, then click **Load** to start Bitwig. Always start Bitwig from the Patchbay window when you want mods.
4. Click the DSP meter in Bitwig: the list is under the stats row.

## Updating

Add the new version the same way: Patchbay asks before replacing the old one, and keeps its tick.

## Build from source

The mod's sources are in [`source/`](source): the Java code (`src/`), the manifest (`mod.json`, `make_manifest.py`) and `build.sh`. Building them gives the same classes as the mod in `Bitwig-6.1.7`.

The build needs, and this repository does not contain:

- Patchbay Mod Loader: its mod kit (`modkit/bml-api.jar`, `modkit/bml-modkit.jar`).
- **Bitwig Studio 6.1.4's own `bitwig.jar` and `libs.jar`** (the mod is written against Bitwig 6.1.4's class names, and Patchbay translates them to your version). They are in `bin/` of a Bitwig 6.1.4 installation; `dpkg-deb -x` unpacks a 6.1.4 `.deb` without installing it. From them the build generates its compile jars, in `source/build/jars`. These jars are Bitwig's property: never commit or share them (`build/` is git-ignored).
- JDK 21 (`javac`, `jar`), Python 3, and a Java 25 launcher (Bitwig's bundled one, `/opt/bitwig-studio/lib/jre/bin/java`, works).

```bash
cd source
BITWIG_614_JAR=/path/to/6.1.4/bitwig.jar BITWIG_614_LIBS=/path/to/6.1.4/libs.jar ./build.sh
```

`build.sh` prints `BUILD_OK` and writes the mod folder to `source/out/plugin-load-monitor`. Set `BML` if your Patchbay folder is not found (`~/BML-*` or the Patchbay Launcher's `installs` folder) and `JAVA25` for another Java 25 launcher. To check the result without starting Bitwig, put the built folder in an empty folder and run `sh <Patchbay>/loader/prepare-mod.sh /opt/bitwig-studio/bin <that folder>`: it must print `PREPARE_OK`.

Contributions are welcome: open an issue or a pull request.

## License

Copyright (C) 2026 MindB.

DSP Popup: Per-Plugin Load (the mod and its sources) is free software: you can redistribute it and/or modify it under the terms of the [GNU General Public License version 3](LICENSE) (GPL-3.0) as published by the Free Software Foundation. It is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the license for details.

Patchbay Mod Loader is by shaboogen (MIT license) and is not part of this repository. This project is not affiliated with or endorsed by Bitwig GmbH. Studio One is a trademark of PreSonus Audio Electronics, Inc., and yabridge, VST and CLAP are names of other projects and of their owners; they are used only to describe what the mod measures and compares with, and this project is not affiliated with or endorsed by any of them.

---

## Français

**DSP Popup: Per-Plugin Load** est un mod pour Bitwig Studio sous Linux qui ajoute au popup de performance DSP (clic sur le compteur DSP) une liste de la charge CPU de chaque plugin, à la manière du Performance Monitor de Studio One. Bitwig n'affiche qu'une charge globale ; ce mod montre quel plugin la cause.

**Colonnes :** **DSP** = temps CPU des threads audio temps réel du plugin, en % d'un cœur ; **pic 10 s** = la valeur DSP la plus haute des 10 dernières secondes ; **total** = tous les threads du plugin (interface, workers). La première ligne, **Bitwig**, est le moteur audio lui-même (devices natifs, mixeur, Grid). Les plugins Windows passés par yabridge sont comptés avec leur pont. Le mod ne mesure que quand le popup est ouvert.

**Prérequis :** Bitwig Studio 6.1.7 sous Linux (testé seulement là) et Patchbay Mod Loader. Aucun autre mod nécessaire. Pour voir les plugins un par un, l'hébergement des plugins doit être sur « Individually » ou « By plugin ».

**Installation :**
1. Installe Patchbay en suivant son `INSTALL.md`, puis ferme Bitwig.
2. Ajoute le mod : crée un ZIP du dossier `Bitwig-6.1.7/plugin-load-monitor` (le dossier à la racine du ZIP) et utilise **Mods → Add Mod…** dans la fenêtre Patchbay, ou copie ce dossier dans le dossier `mods` de ton installation Patchbay puis relance Patchbay.
3. Coche **DSP Popup: Per-Plugin Load** dans **Mods**, puis clique sur **Load**. Lance toujours Bitwig depuis la fenêtre Patchbay pour avoir les mods.

**Mise à jour :** ajoute la nouvelle version de la même façon ; Patchbay demande avant de remplacer l'ancienne.

**Sources :** dans le dossier `source/`. Pour compiler, voir « Build from source » plus haut : il faut le kit de Patchbay et les fichiers `bitwig.jar` et `libs.jar` de ton propre Bitwig Studio 6.1.4, qui ne sont pas dans ce dépôt. Les contributions sont les bienvenues (issues et pull requests).

**Licence :** GNU GPL version 3 (GPL-3.0). Tu peux utiliser, partager, modifier et même vendre ce mod, à condition de garder la même licence, de fournir les sources et de citer MindB.
