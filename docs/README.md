# DialogAPI documentation

DialogAPI is a 2D dialog UI engine for Paper servers running Minecraft 1.21.11 through 26.4. It ships as a single universal Java 21 JAR and renders custom full-screen menus inside Minecraft's native dialog screen from declarative YAML files, drop-in PNG sprites, and a Java API. Live menus refresh on a tick interval, YAML elements can animate sprite frames and colors, and `PixelCanvas` draws tile grids for map interfaces.

The repository also ships three official addons under `addons/`: DialogAPI-Skript, a Skript 2.17+ addon for authoring DialogAPI menus and assets from scripts; Oathbound, a survival class chooser plugin built on DialogAPI; and Wayfinder, a separate live interactive world map and radar plugin built on DialogAPI. You can install them or use them as references for your own plugins.

## Where to start

- New to DialogAPI? Read [Getting started](GETTING_STARTED.md) to build, install, and test your first menu.
- Creating menus without Java? Read the [YAML menus reference](MENUS_YAML_REFERENCE.md), [Custom assets and sprite atlas](CUSTOM_ASSETS.md), and [Skript addon guide](SKRIPT.md).
- Building a companion plugin? Read the [Java API guide](JAVA_API.md).
- Configuring Nexo, HTTP hosting, or CDN delivery? Read [Nexo and pack hosting](NEXO_AND_PACK_HOSTING.md) and [Multi-version shaders](MULTI_VERSION_SHADERS.md).
- Auditing layout, font, HTTP, or pack guarantees? Read [Formal invariants and proofs](INVARIANTS_AND_PROOFS.md).

## Upcoming features

Upcoming features will be listed here.
