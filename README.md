# Create: Kinenautics

Rope kinematics for Create Aeronautics (NeoForge 1.21.1): pulleys that turn rope travel into shaft or sub-level rotation, ropes routed through waypoints, and rope/ground fixes.

Work in progress.

## Requirements

- Minecraft 1.21.1, NeoForge 21.1.228+
- Create 6.0.10+
- Create Aeronautics 1.3.2+ (provides Sable and Simulated)

## Building

1. Install JDK 21.
2. Put the compile-time jars in `libs/` (they are not redistributed in this repo). Point the task at a mods folder that has Create and Create Aeronautics installed:

   ```
   ./gradlew importLibs -Pmods_dir="C:/path/to/.minecraft/mods"
   ```

   It copies `create-1.21.1-*.jar` and `sable-neoforge-*.jar`, and extracts the nested Simulated, Aeronautics, Flywheel, Ponder, Registrate, Veil and Sable Companion jars.
3. Build:

   ```
   ./gradlew build
   ```

   The jar is written to `build/libs/`.

## License

MIT
