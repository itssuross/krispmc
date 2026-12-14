# KrispMC Status

## Current Milestone
- **M0 — Repository & Build Bootstrap**: Complete (Gradle 9.9.4, `core/` Java 25 + JUnit 5, `fabric/` Loom 1.20.2 + MC 26.3, `docs/VULKAN_LOAD_MAP.md`).

## Next Milestones
- **M1 — ICD & Native Discovery (`core/`)**: Platform gate (`macOS 26+ arm64`), KosmicKrisp ICD JSON & `libvulkan.1.dylib` resolution, FFM `setenv` / `VK_ICD_FILENAMES` configuration.
- **M2 — Fabric PreLaunch & Backend Hook (`fabric/`)**: `PreLaunchEntrypoint` wiring before `VK.create()`, diagnostic logging, and verification on MC 26.3 / 26.4.
